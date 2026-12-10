package dev.brahmkshatriya.echo.playback.renderer

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 包装任意 AudioSink，在 PCM 进入下游之前用 JamesDSP 做处理
 * （15 点任意曲线 EQ + 耳机交叉馈送）。
 *
 * 设计要点（含一次真实崩溃的教训）：
 * - ExoPlayer 交给 AudioSink 的 buffer 是**只读视图**，往里写会抛
 *   ReadOnlyBufferException。因此不能用"就地处理"：改走双缓冲——
 *   [inBuf] 只做 JNI 输入（position 恒为 0，避免 GetDirectBufferAddress
 *   与 position 语义的歧义），处理完拷进 [outBuf]，outBuf 才是交给
 *   delegate 的 PCM；delegate 消费推进的是 outBuf，每轮把位置同步回原 buffer。
 * - 只处理 AUDIO_RAW / 立体声输入；passthrough（编码直通）与 8bit 等
 *   不支持的编码完全旁路，行为与未包装一致。尾部不足一帧的残字节原样透传。
 * - 同一个输入 buffer 未被下游吃完时会以同一对象重入：此时不重复拷贝与处理，
 *   只同步 outBuf 的位置再交给下游（listener 高水位标记）。
 * - DSP 参数在每个 buffer 前轮询一次偏好（JamesDsp.readPrefs），
 *   EQ 预设/交叉馈送切换即时生效，无需重启播放。
 * - 输出 float/int16 由 DefaultAudioSink 内部决定（configure 时的
 *   shouldUseFloatOutput），本包装只处理输入 PCM，两者互不干扰。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class JamesDspSink(
    private val context: Context,
    private val delegate: AudioSink
) : AudioSink by delegate {

    private var handle = 0L
    private var pcmType = 0
    private var frameBytes = 0
    private var warnedBypass = false

    /** JNI 输入缓冲：调用 native 时 position 恒为 0、limit 为本块字节数。 */
    private var inBuf: ByteBuffer? = null

    /** 处理后的 PCM，交给 delegate；索引 0 对应输入 buffer 的 shadowBase。 */
    private var outBuf: ByteBuffer? = null
    private var copyArr: ByteArray = ByteArray(0)

    private var shadowBase = 0
    private var shadowBytes = 0

    /** 已下发的配置版本号；与偏好里的版本号一致时整段跳过（稳态只读一个 int）。 */
    private var appliedVersion = UNSET_VERSION

    /** 上一次实际下发的配置，用来只重设真正变化的那一段。 */
    private var appliedConfig: JamesDsp.DspConfig? = null
    private var lastBuffer: ByteBuffer? = null
    private var lastLimit = -1
    private var lastConsumed = true

    /**
     * 关键：必须在这里拒绝 offload。
     *
     * PlayerService 默认把 offload 设为 ENABLED（MORE_BRAIN_CAPACITY 默认 false），
     * 一旦走 offload，MediaCodec 直接把**编码数据**交给 Sink、解码在 DSP 之外的
     * 硬件通路完成，configure 收到的就不是 AUDIO_RAW，本类会整条旁路，
     * DSP 完全不运行 —— 这就是「选了预设也没变化」的根因。
     * 返回 DEFAULT_UNSUPPORTED 后 MediaCodecAudioRenderer.getAudioOffloadSupport
     * 会判定 AUDIO_OFFLOAD_NOT_SUPPORTED，解码改回 PCM 交给 Sink。
     */
    /**
     * 关键二：拒绝一切非 PCM 直通。
     *
     * FLAC / ALAC / DSD 等在部分机器上会被 MediaCodecAudioRenderer.shouldUseBypass()
     * 判为「Sink 直接支持」——那意味着解码交给 AudioTrack 原生通路，Sink 收到的
     * 是**压缩数据**，DSP 依旧旁路。这里只对 audio/raw 放行，其余一律交给解码器
     * 软解，确保流经本类的永远是 PCM。
     */
    override fun getFormatSupport(format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) delegate.getFormatSupport(format)
        else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
        AudioOffloadSupport.DEFAULT_UNSUPPORTED

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?
    ) {
        releaseEngine()
        warnedBypass = false
        // 新采样率意味着引擎重建，配置必须整份重下发
        appliedConfig = null
        appliedVersion = UNSET_VERSION

        pcmType = if (
            inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            inputFormat.channelCount == 2 &&
            inputFormat.sampleRate > 0
        ) {
            JamesDsp.pcmTypeOf(inputFormat.pcmEncoding)
        } else {
            0
        }
        frameBytes = when (pcmType) {
            2 -> 4 // s16le, 2ch
            3 -> 6 // s24packed, 2ch
            else -> 8 // s32le / f32le, 2ch
        }
        if (pcmType != 0) {
            Log.i(
                "JamesDspSink",
                "dsp on: rate=" + inputFormat.sampleRate + " ch=" + inputFormat.channelCount +
                    " enc=" + inputFormat.pcmEncoding + " -> pcmType=" + pcmType
            )
            handle = JamesDsp.create(inputFormat.sampleRate.toFloat())
            if (handle == 0L) pcmType = 0
        }
        delegate.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        if (handle == 0L || pcmType == 0 || frameBytes == 0) {
            if (!warnedBypass) {
                warnedBypass = true
                Log.w("JamesDspSink", "dsp bypassed: handle=" + handle + " pcmType=" + pcmType)
            }
            return delegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        applyPrefs()

        val start = buffer.position()
        val limit = buffer.limit()
        val avail = limit - start

        val fresh = lastBuffer !== buffer || lastLimit != limit || lastConsumed
        if (fresh && avail > 0) {
            fillAndProcess(buffer, start, avail)
            lastBuffer = buffer
            lastLimit = limit
        }
        // 一旦给下游递过影子缓冲，后续重入必须继续递同一个对象：
        // DefaultAudioSink 断言 inputBuffer == null || buffer == inputBuffer。
        val out = outBuf ?: return delegate.handleBuffer(
            buffer, presentationTimeUs, encodedAccessUnitCount
        )
        val rel = (start - shadowBase).coerceIn(0, shadowBytes)
        if (out.position() > shadowBytes) out.position(shadowBytes)
        out.limit(shadowBytes)
        out.position(rel)

        val consumed = delegate.handleBuffer(out, presentationTimeUs, encodedAccessUnitCount)
        // 下游推进的是 outBuffer 的位置，同步回原 buffer
        buffer.position(shadowBase + out.position())
        lastConsumed = consumed
        return consumed
    }

    override fun flush() {
        // flush 不改变格式：DSP 实例与参数保留，仅重置高水位标记
        resetMark()
        delegate.flush()
    }

    override fun reset() {
        releaseEngine()
        appliedConfig = null
        delegate.reset()
    }

    override fun release() {
        releaseEngine()
        delegate.release()
    }

    /** 把输入 [start, start+avail) 分块过 DSP，结果写进 outBuf（尾部残帧原样保留）。 */
    private fun fillAndProcess(buffer: ByteBuffer, start: Int, avail: Int) {
        val blockBytes = BLOCK_FRAMES * frameBytes
        var ib = inBuf
        if (ib == null || ib.capacity() < blockBytes) {
            ib = ByteBuffer.allocateDirect(blockBytes).order(ByteOrder.LITTLE_ENDIAN)
            inBuf = ib
            copyArr = ByteArray(blockBytes)
        }
        var ob = outBuf
        if (ob == null || ob.capacity() < avail) {
            var cap = MIN_SHADOW
            while (cap < avail) cap = cap shl 1
            ob = ByteBuffer.allocateDirect(cap).order(ByteOrder.LITTLE_ENDIAN)
            outBuf = ob
        }
        ob.clear()

        val arr = copyArr
        buffer.position(start)
        var off = 0
        while (off < avail) {
            val n = minOf(avail - off, blockBytes)
            buffer.get(arr, 0, n)
            ib.clear()
            ib.put(arr, 0, n)
            // GetDirectBufferAddress 返回缓冲区基址（与 position 无关），
            // 因此调用前把窗口固定在 [0, n)，native 按基址连续读 n 字节
            ib.position(0)
            ib.limit(n)
            val frames = n / frameBytes
            if (frames > 0) JamesDsp.process(handle, ib, frames, pcmType)
            ib.position(0)
            ib.limit(n)
            ob.put(ib)
            off += n
        }
        buffer.position(start)

        shadowBase = start
        shadowBytes = avail
    }

    /**
     * 每 buffer 先读一次版本号（单个 int），版本变了才解析整份配置并下发：
     * 稳态零分配零解析；EQ 与 postGain 独立下发，交叉馈送也独立——
     * 改一个不会扰动另一个的状态。
     */
    private fun applyPrefs() {
        val version = JamesDsp.versionOf(context)
        if (version == appliedVersion) return
        val prev = appliedConfig
        val config = JamesDsp.readPrefs(context)
        if (config == prev) {
            appliedVersion = version
            return
        }
        // 预设自带电平补偿（trim），所以换预设时 postGain 也必须重下发
        val presetChanged = prev == null || config.presetId != prev.presetId
        if (presetChanged || config.bands != prev?.bands) {
            JamesDsp.setEq(handle, config)
        }
        if (presetChanged || config.gainDb != prev?.gainDb) {
            JamesDsp.setPostGain(handle, config)
        }
        if (prev == null || config.crossfeed != prev.crossfeed ||
            config.feedDb != prev.feedDb || config.xfMode != prev.xfMode
        ) {
            JamesDsp.setCrossfeed(handle, config)
        }
        appliedConfig = config
        appliedVersion = version
    }

    private fun resetMark() {
        lastBuffer = null
        lastLimit = -1
        lastConsumed = true
        shadowBase = 0
        shadowBytes = 0
    }

    private fun releaseEngine() {
        JamesDsp.destroy(handle)
        handle = 0L
        pcmType = 0
        inBuf = null
        outBuf = null
        copyArr = ByteArray(0)
        resetMark()
    }

    companion object {
        /** 与 JamesDsp 桥接 blockSizeMax 一致；单块上限 2048 帧（不大于它就不会 realloc）。 */
        private const val BLOCK_FRAMES = 2048

        /** outBuf 初始容量。 */
        private const val MIN_SHADOW = 65536

        /** 尚未下发过任何配置的哨兵版本号。 */
        private const val UNSET_VERSION = -1
    }
}
