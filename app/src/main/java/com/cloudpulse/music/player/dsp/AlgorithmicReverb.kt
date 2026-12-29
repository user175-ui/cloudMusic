package com.cloudpulse.music.player.dsp

import kotlin.math.roundToInt

/**
 * 纯 Kotlin 零分配立体声算法混响（早期反射 6 抽头 + 经典 Freeverb 8 并联阻尼梳状 + 4 串联全通扩散）。
 * 延迟长度随采样率自动缩放，在 44.1kHz / 48kHz / 96kHz 下保持一致的房间声学比例。
 */
internal class AlgorithmicReverb {

    private class CombFilter(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(1))
        private var index = 0
        private var filterStore = 0f

        fun clear() {
            buffer.fill(0f)
            index = 0
            filterStore = 0f
        }

        fun process(input: Float, feedback: Float, damp1: Float, damp2: Float): Float {
            val output = buffer[index]
            filterStore = output * damp2 + filterStore * damp1
            buffer[index] = input + filterStore * feedback
            index++
            if (index == buffer.size) index = 0
            return output
        }
    }

    private class AllPassFilter(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(1))
        private var index = 0

        fun clear() {
            buffer.fill(0f)
            index = 0
        }

        fun process(input: Float): Float {
            val bufOut = buffer[index]
            val output = -input + bufOut
            buffer[index] = input + bufOut * 0.5f
            index++
            if (index == buffer.size) index = 0
            return output
        }
    }

    companion object {
        // Freeverb 基准延迟（以 44100Hz 标定）
        private val COMB_TUNINGS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        private val ALLPASS_TUNINGS = intArrayOf(556, 441, 341, 225)
        private const val STEREO_SPREAD = 23

        // 早期反射时间（毫秒）与左右声道增益权重
        private val EARLY_TAP_MS_L = floatArrayOf(7.2f, 13.8f, 21.5f, 29.3f, 38.7f, 49.1f)
        private val EARLY_TAP_MS_R = floatArrayOf(8.6f, 15.1f, 23.4f, 31.8f, 41.2f, 52.6f)
        private val EARLY_TAP_GAINS = floatArrayOf(0.42f, 0.34f, 0.28f, 0.22f, 0.17f, 0.12f)
    }

    private var sampleRate = 0
    private var combsL: Array<CombFilter> = emptyArray()
    private var combsR: Array<CombFilter> = emptyArray()
    private var allPassesL: Array<AllPassFilter> = emptyArray()
    private var allPassesR: Array<AllPassFilter> = emptyArray()

    private var earlyBufL = FloatArray(1)
    private var earlyBufR = FloatArray(1)
    private var earlyTapsL = IntArray(EARLY_TAP_MS_L.size)
    private var earlyTapsR = IntArray(EARLY_TAP_MS_R.size)
    private var earlyCursor = 0

    private var feedback = 0.78f
    private var damp1 = 0.25f
    private var damp2 = 0.75f

    fun configure(sampleRate: Int) {
        if (this.sampleRate == sampleRate && combsL.isNotEmpty()) return
        this.sampleRate = sampleRate.coerceAtLeast(8000)
        val scale = this.sampleRate / 44100.0

        combsL = Array(COMB_TUNINGS.size) { i ->
            CombFilter((COMB_TUNINGS[i] * scale).roundToInt())
        }
        combsR = Array(COMB_TUNINGS.size) { i ->
            CombFilter(((COMB_TUNINGS[i] + STEREO_SPREAD) * scale).roundToInt())
        }
        allPassesL = Array(ALLPASS_TUNINGS.size) { i ->
            AllPassFilter((ALLPASS_TUNINGS[i] * scale).roundToInt())
        }
        allPassesR = Array(ALLPASS_TUNINGS.size) { i ->
            AllPassFilter(((ALLPASS_TUNINGS[i] + STEREO_SPREAD) * scale).roundToInt())
        }

        val maxEarlySamples = ((60.0 * this.sampleRate) / 1000.0).roundToInt().coerceAtLeast(64)
        earlyBufL = FloatArray(maxEarlySamples)
        earlyBufR = FloatArray(maxEarlySamples)
        for (i in EARLY_TAP_MS_L.indices) {
            earlyTapsL[i] = ((EARLY_TAP_MS_L[i] * this.sampleRate) / 1000f).roundToInt()
                .coerceIn(1, maxEarlySamples - 1)
            earlyTapsR[i] = ((EARLY_TAP_MS_R[i] * this.sampleRate) / 1000f).roundToInt()
                .coerceIn(1, maxEarlySamples - 1)
        }
        earlyCursor = 0
    }

    fun updateParameters(roomSize: Float, damping: Float) {
        val room = roomSize.coerceIn(0.10f, 0.95f)
        val damp = damping.coerceIn(0.05f, 0.95f)
        feedback = 0.68f + room * 0.27f
        damp1 = damp * 0.55f
        damp2 = 1f - damp1
    }

    fun reset() {
        combsL.forEach { it.clear() }
        combsR.forEach { it.clear() }
        allPassesL.forEach { it.clear() }
        allPassesR.forEach { it.clear() }
        earlyBufL.fill(0f)
        earlyBufR.fill(0f)
        earlyCursor = 0
    }

    /** 仅计算湿声空间信号（存入 [outPair]）。 */
    fun processWet(inL: Float, inR: Float, outPair: FloatArray) {
        if (combsL.isEmpty()) {
            outPair[0] = 0f
            outPair[1] = 0f
            return
        }

        // 1. 早期反射（立体声空间轮廓）
        val bufLen = earlyBufL.size
        earlyBufL[earlyCursor] = inL
        earlyBufR[earlyCursor] = inR
        var earlyL = 0f
        var earlyR = 0f
        for (i in EARLY_TAP_GAINS.indices) {
            val idxL = (earlyCursor - earlyTapsL[i] + bufLen) % bufLen
            val idxR = (earlyCursor - earlyTapsR[i] + bufLen) % bufLen
            val g = EARLY_TAP_GAINS[i]
            earlyL += earlyBufL[idxL] * g
            earlyR += earlyBufR[idxR] * g
        }
        earlyCursor++
        if (earlyCursor == bufLen) earlyCursor = 0

        // 2. 后期扩散混响（Freeverb 架构）
        val monoInput = (inL + inR) * 0.015f
        var lateL = 0f
        var lateR = 0f
        for (i in combsL.indices) {
            lateL += combsL[i].process(monoInput, feedback, damp1, damp2)
            lateR += combsR[i].process(monoInput, feedback, damp1, damp2)
        }
        for (i in allPassesL.indices) {
            lateL = allPassesL[i].process(lateL)
            lateR = allPassesR[i].process(lateR)
        }

        outPair[0] = earlyL * 0.36f + lateL * 0.72f
        outPair[1] = earlyR * 0.36f + lateR * 0.72f
    }
}
