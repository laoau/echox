package dev.brahmkshatriya.echo.playback.renderer

import android.content.Context
import android.media.AudioFormat
import dev.brahmkshatriya.echo.R
import kotlin.math.roundToInt

/**
 * JamesDSP 原生实例的薄封装（so 名 echojdsp，见 app/src/main/cpp/）。
 *
 * EQ：15 点任意曲线，operatingMode=5 → IIR 12 阶零延迟（避免 FFT 卷积延迟），
 * interpolationMode=0 → pchip。设计域为 jdsp->fs，库内部按采样率自适应。
 * UI 只暴露 8 个锚点频段，按 [BAND_ANCHORS] 线性插值铺满 15 点，
 * 再叠加在预设曲线上 → 既有预设又能在预设上做局部微调。
 * Crossfeed：mode 0/1 走 bs2b，强度（fcut/feed）由桥接直接 BS2BInit，
 * 因此 1..15dB 连续可调；mode≥2 是 HRTF 卷积，延迟大且不可调，不暴露。
 */
object JamesDsp {

    init {
        System.loadLibrary("echojdsp")
    }

    /** 桥接层 blockSizeMax（块变化只触发 convolver refresh，无卷积器时代价小）。 */
    private const val BLOCK_SIZE = 2048

    /** 偏好文件名（每条曲目实时轮询，改动即生效）。 */
    private const val PREFS_NAME = "james_dsp"
    private const val KEY_PRESET = "eq_preset"
    private const val KEY_CROSSFEED = "crossfeed"
    private const val KEY_BANDS = "eq_bands"
    private const val KEY_GAIN = "pre_gain"
    private const val KEY_FEED = "xf_feed"
    private const val KEY_XF_MODE = "xf_mode"
    private const val KEY_VERSION = "config_version"

    /** 开箱默认预设：1 = 哈曼入耳（曲线明显、对耳机友好）。 */
    const val DEFAULT_PRESET = 1

    /** UI 暴露的可调频段数量（15 点轴上取 8 个锚点）。 */
    const val BAND_COUNT = 8

    /** 前置增益范围（dB）。库内限幅器兜底，不怕调高。 */
    const val GAIN_MIN = -12
    const val GAIN_MAX = 12

    /** 交叉馈送强度范围（dB），对应 bs2b 的 feed 1.0-15.0。 */
    const val FEED_MIN = 1
    const val FEED_MAX = 15

    /** 15 点对数频率轴 20Hz … 20kHz（与 AxisInterpolation 的 15 点约定一致）。 */
    val EQ_FREQS: DoubleArray = DoubleArray(15) { i -> 20.0 * Math.pow(1000.0, i / 14.0) }

    /** 8 个可调频段在 15 点轴上的锚点索引。 */
    val BAND_ANCHORS: IntArray = intArrayOf(0, 2, 4, 6, 8, 10, 12, 14)

    /** 8 个可调频段的中心频率（Hz），用于 UI 标签。 */
    val BAND_FREQS: DoubleArray = DoubleArray(BAND_COUNT) { i -> EQ_FREQS[BAND_ANCHORS[i]] }

    /**
     * 一条预设曲线。
     * [gains] 长度 15，对应 [EQ_FREQS]；[trimDb] 是该曲线的整体电平补偿
     * （负值），用来抵消峰值抬升，让切换预设时响度大致不变。
     */
    data class EqPreset(
        val id: Int,
        val nameRes: Int,
        val gains: DoubleArray,
        val trimDb: Double = 0.0
    )

    /**
     * 预设共 10 组，全部是发烧/监听圈的目标曲线，不算音乐流派音染：
     * Studio 平直、Harman IE / OE 目标、扩散场、人声、低频、暖声、
     * 亮声、等响补偿、高频削减。gains 长度 15，对应 [EQ_FREQS]。
     */
    val EQ_PRESETS: List<EqPreset> = listOf(
        EqPreset(
            0, R.string.eq_preset_studio,
            doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
            0.0
        ),
        EqPreset(
            1, R.string.eq_preset_harman_ie,
            doubleArrayOf(6.0, 6.0, 7.0, 6.0, 3.0, -1.0, -5.0, -6.0, -3.0, 2.0, 6.0, 3.0, -1.0, -3.0, -3.0),
            -7.0
        ),
        EqPreset(
            2, R.string.eq_preset_harman_oe,
            doubleArrayOf(5.0, 5.0, 6.0, 5.0, 2.0, -2.0, -4.0, -4.0, -2.0, 2.0, 4.0, 1.0, -2.0, -4.0, -5.0),
            -6.0
        ),
        EqPreset(
            3, R.string.eq_preset_diffuse,
            doubleArrayOf(0.0, 0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 5.0, 4.0, 2.0, -1.0, -4.0, -8.0, -11.0, -12.0),
            -5.0
        ),
        EqPreset(
            4, R.string.eq_preset_vocal,
            doubleArrayOf(-6.0, -6.0, -5.0, -3.0, 0.0, 4.0, 7.0, 8.0, 6.0, 3.0, 0.0, -2.0, -3.0, -3.0, -3.0),
            -8.0
        ),
        EqPreset(
            5, R.string.eq_preset_bass,
            doubleArrayOf(8.0, 8.0, 9.0, 9.0, 8.0, 6.0, 2.0, -2.0, -5.0, -5.0, -5.0, -5.0, -5.0, -5.0, -5.0),
            -9.0
        ),
        EqPreset(
            6, R.string.eq_preset_warm,
            doubleArrayOf(7.0, 7.0, 8.0, 7.0, 5.0, 2.0, -2.0, -5.0, -8.0, -10.0, -12.0, -13.0, -13.0, -13.0, -13.0),
            -8.0
        ),
        EqPreset(
            7, R.string.eq_preset_bright,
            doubleArrayOf(-6.0, -6.0, -5.0, -4.0, -2.0, 0.0, 2.0, 5.0, 8.0, 11.0, 12.0, 12.0, 10.0, 8.0, 6.0),
            -10.0
        ),
        EqPreset(
            8, R.string.eq_preset_loudness,
            doubleArrayOf(8.0, 8.0, 8.0, 6.0, 2.0, -3.0, -6.0, -7.0, -6.0, -2.0, 3.0, 6.0, 8.0, 8.0, 7.0),
            -8.0
        ),
        EqPreset(
            9, R.string.eq_preset_treble_cut,
            doubleArrayOf(5.0, 5.0, 6.0, 6.0, 5.0, 3.0, 0.0, -4.0, -8.0, -12.0, -15.0, -16.0, -16.0, -16.0, -16.0),
            -6.0
        )
    )

    /** 交叉馈送模式：0=CMOY(700Hz)，1=JMEIER(650Hz)。都是 bs2b 路径，强度可调。 */
    const val XF_MODE_CMOY = 0
    const val XF_MODE_JMEIER = 1

    /**
     * 一份完整的 DSP 配置。用 List<Int> 而非 IntArray 以保证 data class 的
     * equals 按内容比较（Sink 每个 buffer 靠它判断"是否需要重新下发"）。
     */
    data class DspConfig(
        val presetId: Int = DEFAULT_PRESET,
        val bands: List<Int> = List(BAND_COUNT) { 0 },
        val gainDb: Int = 0,
        val crossfeed: Boolean = false,
        val feedDb: Int = 6,
        val xfMode: Int = XF_MODE_JMEIER
    ) {
        /** 是否有任何非零偏移（决定要不要真正 enable EQ）。 */
        val eqActive: Boolean get() = presetId != 0 || bands.any { it != 0 }

        /** 用户是否在预设之上动过频段（UI 显示"已调整"）。 */
        val adjusted: Boolean get() = bands.any { it != 0 }
    }

    /** AudioFormat 编码 → 桥接 pcmType；0 = 不处理（8bit 等旁路）。 */
    fun pcmTypeOf(encoding: Int): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 2
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_32BIT -> 4
        AudioFormat.ENCODING_PCM_FLOAT -> 5
        else -> 0
    }

    fun presetOf(id: Int): EqPreset = EQ_PRESETS.firstOrNull { it.id == id } ?: EQ_PRESETS[0]

    /** 音效面板上的一行摘要，例如「摇滚 · +3dB · 交叉馈送」。 */
    fun summaryOf(context: Context, config: DspConfig): String {
        val parts = mutableListOf<String>()
        if (config.presetId != 0) parts.add(context.getString(presetOf(config.presetId).nameRes))
        if (config.presetId == 0 && config.bands.any { it != 0 })
            parts.add(context.getString(R.string.hifi_bands))
        if (config.gainDb != 0)
            parts.add((if (config.gainDb > 0) "+" else "") + config.gainDb + "dB")
        if (config.crossfeed) parts.add(context.getString(R.string.crossfeed))
        if (parts.isEmpty()) parts.add(context.getString(R.string.eq_preset_studio))
        return parts.joinToString(" · ")
    }

    /** 频率标签：20Hz / 54Hz / 1.0kHz / 7.5kHz。 */
    fun formatFreq(hz: Double): String =
        if (hz < 1000.0) "${hz.roundToInt()}Hz"
        else "${(hz / 100.0).roundToInt() / 10.0}kHz"

    /**
     * 把 8 个锚点偏移按线性插值铺到 15 点，叠加在预设曲线上。
     * 锚点之间插值、两端外推端点值，得到连续曲线（避免段间台阶）。
     */
    fun gainsOf(config: DspConfig): DoubleArray {
        val preset = presetOf(config.presetId).gains
        val bands = config.bands
        val out = DoubleArray(15)
        for (j in 0..14) {
            var k = 0
            while (k < BAND_ANCHORS.size - 1 && BAND_ANCHORS[k + 1] < j) k++
            val next = minOf(k + 1, BAND_ANCHORS.size - 1)
            val a = BAND_ANCHORS[k]
            val b = BAND_ANCHORS[next]
            val aValue = bands.getOrElse(k) { 0 }.toDouble()
            val bValue = bands.getOrElse(next) { 0 }.toDouble()
            val offset = if (b == a) aValue
            else aValue + (bValue - aValue) * (j - a).toDouble() / (b - a).toDouble()
            out[j] = preset.getOrElse(j) { 0.0 } + offset
        }
        return out
    }

    /** 读当前配置（Sink 每 buffer 轮询，变更即应用）。 */
    fun readPrefs(context: Context): DspConfig {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val bands = p.getString(KEY_BANDS, null)
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
        // 首次运行（从未写过任何配置）时给出默认的哈曼入耳曲线，
        // 否则新装的 App 里 DSP 处于全平直状态，用户会以为"没效果"。
        val untouched = !p.contains(KEY_VERSION)
        return DspConfig(
            presetId = if (untouched) DEFAULT_PRESET else p.getInt(KEY_PRESET, DEFAULT_PRESET),
            bands = if (bands != null && bands.size == BAND_COUNT) bands
            else List(BAND_COUNT) { 0 },
            gainDb = p.getInt(KEY_GAIN, 0).coerceIn(GAIN_MIN, GAIN_MAX),
            crossfeed = p.getBoolean(KEY_CROSSFEED, false),
            feedDb = p.getInt(KEY_FEED, 6).coerceIn(FEED_MIN, FEED_MAX),
            xfMode = p.getInt(KEY_XF_MODE, XF_MODE_JMEIER)
        )
    }

    fun writePrefs(context: Context, config: DspConfig) {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        p.edit()
            .putInt(KEY_PRESET, config.presetId)
            .putString(KEY_BANDS, config.bands.joinToString(","))
            .putInt(KEY_GAIN, config.gainDb)
            .putBoolean(KEY_CROSSFEED, config.crossfeed)
            .putInt(KEY_FEED, config.feedDb)
            .putInt(KEY_XF_MODE, config.xfMode)
            .putInt(KEY_VERSION, p.getInt(KEY_VERSION, 0) + 1)
            .apply()
    }

    /**
     * 配置版本号。Sink 在每个 buffer 上只读这一个 int 判断要不要重新下发，
     * 避免每 10ms 解析一次整份配置（拖动滑块时开关立刻响应，稳态零分配）。
     */
    fun versionOf(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_VERSION, 0)

    fun create(sampleRate: Float): Long =
        if (sampleRate <= 0f) 0 else nativeCreate(BLOCK_SIZE, sampleRate)

    fun destroy(handle: Long) {
        if (handle != 0L) nativeDestroy(handle)
    }

    fun setEq(handle: Long, config: DspConfig) {
        if (handle == 0L) return
        nativeSetEq(handle, EQ_FREQS, gainsOf(config), 0, 5, config.eqActive)
    }

    /** 交叉馈送：mode 0=CMOY(700Hz) / 1=JMEIER(650Hz)，强度 feed 1..15dB。 */
    fun setCrossfeed(handle: Long, config: DspConfig) {
        if (handle == 0L) return
        val fcut = if (config.xfMode == XF_MODE_CMOY) 700 else 650
        nativeSetCrossfeed(
            handle, config.crossfeed, config.xfMode,
            fcut, config.feedDb * 10
        )
    }

    /** 前置增益 = 用户手动值 + 预设自带的电平补偿（trim 为负，抵消曲线峰值）。 */
    fun setPostGain(handle: Long, config: DspConfig) {
        if (handle == 0L) return
        val total = config.gainDb + presetOf(config.presetId).trimDb
        nativeSetPostGain(handle, total)
    }

    fun process(handle: Long, buffer: java.nio.ByteBuffer, frames: Int, pcmType: Int) {
        if (handle == 0L || frames <= 0 || pcmType == 0) return
        nativeProcess(handle, buffer, frames, pcmType)
    }

    private external fun nativeCreate(blockSize: Int, sampleRate: Float): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeSetEq(
        handle: Long,
        freqs: DoubleArray,
        gains: DoubleArray,
        interpolationMode: Int,
        operatingMode: Int,
        enable: Boolean
    )

    private external fun nativeSetCrossfeed(
        handle: Long,
        enable: Boolean,
        mode: Int,
        fcut: Int,
        feed: Int
    )

    private external fun nativeSetPostGain(handle: Long, gainDb: Double)
    private external fun nativeProcess(handle: Long, buffer: java.nio.ByteBuffer, frames: Int, pcmType: Int)
}
