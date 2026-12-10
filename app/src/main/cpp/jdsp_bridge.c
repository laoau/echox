/*
 * JamesDSP JNI 桥接层（Echo 音乐播放器 HiFi 音质处理）
 *
 * 封装 libjamesdsp（https://github.com/james34602/JamesDSPManager，GPLv2）：
 *  - nativeCreate/destroy：DSP 实例生命周期（全局内存由 jamesdsp.c 的
 *    constructor 自动分配）
 *  - nativeSetEq：15 点任意曲线 EQ（operatingMode=5 → IIR 12 阶，零延迟）
 *  - nativeSetCrossfeed：耳机交叉馈送，强度可调（fcut/feed 直接喂 BS2BInit）
 *  - nativeProcess：对交错立体 PCM 就地处理。
 *    各格式处理器先把整段读入 tmpBuffer 再写回（jdspController.c），
 *    因此输入输出同一缓冲区是安全的。
 */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include "jdsp_header.h"

/* 这几个 API 在各自 .c 中定义但未在 jdsp_header.h 中声明 */
extern void MultimodalEqualizerEnable(JamesDSPLib *jdsp, char enable);
extern void MultimodalEqualizerDisable(JamesDSPLib *jdsp);
extern void CrossfeedChangeMode(JamesDSPLib *jdsp, int nMode);
extern void CrossfeedDisable(JamesDSPLib *jdsp);

JNIEXPORT jlong JNICALL
Java_dev_brahmkshatriya_echo_playback_renderer_JamesDsp_nativeCreate(
    JNIEnv *env, jobject thiz, jint blockSize, jfloat sampleRate)
{
    (void)env; (void)thiz;
    if (blockSize <= 0 || sampleRate <= 0.0f) return 0;
    JamesDSPLib *dsp = (JamesDSPLib *)malloc(sizeof(JamesDSPLib));
    if (!dsp) return 0;
    JamesDSPInit(dsp, blockSize, sampleRate);
    if (!JamesDSPGetMutexStatus(dsp)) {
        JamesDSPFree(dsp);
        free(dsp);
        return 0;
    }
    return (jlong)(intptr_t)dsp;
}

JNIEXPORT void JNICALL
Java_dev_brahmkshatriya_echo_playback_renderer_JamesDsp_nativeDestroy(
    JNIEnv *env, jobject thiz, jlong handle)
{
    (void)env; (void)thiz;
    JamesDSPLib *dsp = (JamesDSPLib *)(intptr_t)handle;
    if (!dsp) return;
    JamesDSPFree(dsp); /* 只释放内部缓冲，不释放结构体本身 */
    free(dsp);
}

JNIEXPORT void JNICALL
Java_dev_brahmkshatriya_echo_playback_renderer_JamesDsp_nativeSetEq(
    JNIEnv *env, jobject thiz, jlong handle, jdoubleArray freqs,
    jdoubleArray gains, jint interpolationMode, jint operatingMode,
    jboolean enable)
{
    (void)thiz;
    JamesDSPLib *dsp = (JamesDSPLib *)(intptr_t)handle;
    if (!dsp) return;
    if (enable) {
        jdouble *f = (*env)->GetDoubleArrayElements(env, freqs, NULL);
        jdouble *g = (*env)->GetDoubleArrayElements(env, gains, NULL);
        if (f && g) {
            MultimodalEqualizerAxisInterpolation(
                dsp, interpolationMode, operatingMode, f, g);
            MultimodalEqualizerEnable(dsp, 1);
        }
        if (f) (*env)->ReleaseDoubleArrayElements(env, freqs, f, JNI_ABORT);
        if (g) (*env)->ReleaseDoubleArrayElements(env, gains, g, JNI_ABORT);
    } else {
        MultimodalEqualizerDisable(dsp);
    }
}

JNIEXPORT void JNICALL
Java_dev_brahmkshatriya_echo_playback_renderer_JamesDsp_nativeSetCrossfeed(
    JNIEnv *env, jobject thiz, jlong handle, jboolean enable, jint mode,
    jint fcut, jint feed)
{
    (void)env; (void)thiz;
    JamesDSPLib *dsp = (JamesDSPLib *)(intptr_t)handle;
    if (!dsp) return;
    int m = mode < 0 ? 0 : (mode > 5 ? 5 : mode);
    CrossfeedChangeMode(dsp, m);
    if (!enable) {
        CrossfeedDisable(dsp);
        return;
    }
    CrossfeedEnable(dsp, 1);
    /*
     * 顺序不能反：CrossfeedEnable 在 mode<2 时会 memset 整个 bs2b[] 并重新
     * BS2BInit 成库里的固定档位（DEFAULT/JMEIER）。要自定义强度，必须在其
     * 之后覆盖 bs2b[m]（CrossfeedProcess 用 bs2b[advXF.mode]）。
     * dsp->fs 是 ASRC 之后的实际处理采样率（float），用它算系数才与
     * CrossfeedProcess 的处理域一致。
     */
    if (m < 2) {
        int flevel = BS2BCalculateflevel(
            (unsigned int)(fcut > 0 ? fcut : 650),
            (unsigned int)(feed < BS2B_MINFEED ? BS2B_MINFEED
                             : (feed > BS2B_MAXFEED ? BS2B_MAXFEED : feed)));
        BS2BInit(&dsp->advXF.bs2b[m], (unsigned int)dsp->fs, flevel);
    }
}

JNIEXPORT void JNICALL
Java_dev_brahmkshatriya_echo_playback_renderer_JamesDsp_nativeSetPostGain(
    JNIEnv *env, jobject thiz, jlong handle, jdouble gainDb)
{
    (void)env; (void)thiz;
    JamesDSPLib *dsp = (JamesDSPLib *)(intptr_t)handle;
    if (!dsp) return;
    JamesDSPSetPostGain(dsp, gainDb);
}

/*
 * 就地处理 direct ByteBuffer 中的交错立体 PCM。
 * pcmType：2=s16le 3=s24packed 4=s32le 5=f32le（其余不处理）
 * n 以帧（frame）为单位；块大小变化时库内部自动扩容 tmpBuffer。
 */
JNIEXPORT void JNICALL
Java_dev_brahmkshatriya_echo_playback_renderer_JamesDsp_nativeProcess(
    JNIEnv *env, jobject thiz, jlong handle, jobject buffer, jint frames,
    jint pcmType)
{
    (void)thiz;
    JamesDSPLib *dsp = (JamesDSPLib *)(intptr_t)handle;
    if (!dsp || frames <= 0) return;
    void *addr = (*env)->GetDirectBufferAddress(env, buffer);
    if (!addr) return;
    size_t n = (size_t)frames;
    switch (pcmType) {
    case 2:
        dsp->processInt16Multiplexd(dsp, (int16_t *)addr, (int16_t *)addr, n);
        break;
    case 3:
        dsp->processInt24PackedMultiplexd(dsp, (uint8_t *)addr, (uint8_t *)addr, n);
        break;
    case 4:
        dsp->processInt32Multiplexd(dsp, (int32_t *)addr, (int32_t *)addr, n);
        break;
    case 5:
        dsp->processFloatMultiplexd(dsp, (float *)addr, (float *)addr, n);
        break;
    default:
        break;
    }
}
