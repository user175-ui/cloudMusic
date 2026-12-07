package com.cloudpulse.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.cloudpulse.music.data.model.EQUALIZER_BANDS
import com.cloudpulse.music.data.model.EqFilterKind
import com.cloudpulse.music.data.model.EqualizerConfig
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 5 段软件双二阶（Biquad）均衡器音频处理器：
 * 支持 PCM_16BIT 与 PCM_FLOAT，未开启或全 0 dB 时直接旁路透传。
 */
@UnstableApi
class EqualizerAudioProcessor : BaseAudioProcessor() {

    private class BiquadCoeffs(
        var b0: Double = 1.0,
        var b1: Double = 0.0,
        var b2: Double = 0.0,
        var a1: Double = 0.0,
        var a2: Double = 0.0
    ) {
        fun setIdentity() {
            b0 = 1.0
            b1 = 0.0
            b2 = 0.0
            a1 = 0.0
            a2 = 0.0
        }
    }

    @Volatile
    private var pendingConfig = EqualizerConfig()
    private val configVersion = AtomicInteger(0)

    private var appliedVersion = -1
    private var appliedSampleRate = 0
    private val bandCount = EQUALIZER_BANDS.size
    private val coeffs = Array(bandCount) { BiquadCoeffs() }
    private var z1 = DoubleArray(0)
    private var z2 = DoubleArray(0)

    fun updateConfig(config: EqualizerConfig) {
        pendingConfig = config
        configVersion.incrementAndGet()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if ((encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) ||
            inputAudioFormat.sampleRate <= 0 ||
            inputAudioFormat.channelCount <= 0
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val config = pendingConfig
        val version = configVersion.get()
        val sampleRate = inputAudioFormat.sampleRate
        val channelCount = inputAudioFormat.channelCount

        ensureStateCapacity(channelCount)

        if (!config.isEffectivelyActive) {
            if (appliedVersion != version || appliedSampleRate != sampleRate) {
                appliedVersion = version
                appliedSampleRate = sampleRate
                clearFilterStates()
            }
            val output = replaceOutputBuffer(remaining)
            output.put(inputBuffer)
            output.flip()
            return
        }

        if (appliedVersion != version || appliedSampleRate != sampleRate) {
            updateCoefficients(sampleRate, config.normalizedGains())
            appliedVersion = version
            appliedSampleRate = sampleRate
        }

        val output = replaceOutputBuffer(remaining)
        val encoding = inputAudioFormat.encoding
        var channelIndex = 0

        if (encoding == C.ENCODING_PCM_16BIT) {
            val sampleCount = remaining / 2
            for (i in 0 until sampleCount) {
                val raw = inputBuffer.getShort().toDouble() / 32768.0
                val processed = processSample(raw, channelIndex)
                val scaled = (softClip(processed) * 32767.0).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                output.putShort(scaled.toShort())
                channelIndex++
                if (channelIndex == channelCount) channelIndex = 0
            }
            // 若存在不足一个 short 的尾字节则原样搬运，保持位置对齐
            while (inputBuffer.hasRemaining()) {
                output.put(inputBuffer.get())
            }
        } else {
            val sampleCount = remaining / 4
            for (i in 0 until sampleCount) {
                val raw = inputBuffer.getFloat().toDouble()
                val processed = processSample(raw, channelIndex)
                output.putFloat(softClip(processed).toFloat())
                channelIndex++
                if (channelIndex == channelCount) channelIndex = 0
            }
            while (inputBuffer.hasRemaining()) {
                output.put(inputBuffer.get())
            }
        }

        output.flip()
    }

    override fun onFlush() {
        clearFilterStates()
    }

    override fun onReset() {
        z1 = DoubleArray(0)
        z2 = DoubleArray(0)
        appliedVersion = -1
        appliedSampleRate = 0
    }

    private fun ensureStateCapacity(channelCount: Int) {
        val needed = channelCount * bandCount
        if (z1.size != needed) {
            z1 = DoubleArray(needed)
            z2 = DoubleArray(needed)
        }
    }

    private fun clearFilterStates() {
        z1.fill(0.0)
        z2.fill(0.0)
    }

    private fun processSample(input: Double, channelIndex: Int): Double {
        var x = input
        val baseIdx = channelIndex * bandCount
        for (band in 0 until bandCount) {
            val c = coeffs[band]
            val stateIdx = baseIdx + band
            val y = c.b0 * x + z1[stateIdx]
            z1[stateIdx] = c.b1 * x - c.a1 * y + z2[stateIdx]
            z2[stateIdx] = c.b2 * x - c.a2 * y
            x = y
        }
        return x
    }

    private fun softClip(sample: Double): Double {
        val absVal = abs(sample)
        if (absVal <= 0.85) return sample
        val sign = if (sample >= 0.0) 1.0 else -1.0
        val excess = absVal - 0.85
        return sign * (0.85 + 0.15 * tanh(excess / 0.15))
    }

    private fun updateCoefficients(sampleRate: Int, gainsDb: List<Float>) {
        if (sampleRate <= 0) return
        val maxFreq = sampleRate * 0.45

        for (i in 0 until bandCount) {
            val gainDb = gainsDb.getOrElse(i) { 0f }.toDouble()
            if (abs(gainDb) < 0.05) {
                coeffs[i].setIdentity()
                continue
            }

            val spec = EQUALIZER_BANDS[i]
            val freq = spec.frequencyHz.toDouble().coerceIn(20.0, maxFreq)
            val w0 = 2.0 * PI * freq / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val a = 10.0.pow(gainDb / 40.0)

            val b0: Double
            val b1: Double
            val b2: Double
            val a0: Double
            val a1: Double
            val a2: Double

            when (spec.filterKind) {
                EqFilterKind.LOW_SHELF -> {
                    val s = 1.0
                    val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / s - 1.0) + 2.0)
                    val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                    a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
                }

                EqFilterKind.PEAKING -> {
                    val q = 1.1
                    val alpha = sinW0 / (2.0 * q)
                    b0 = 1.0 + alpha * a
                    b1 = -2.0 * cosW0
                    b2 = 1.0 - alpha * a
                    a0 = 1.0 + alpha / a
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha / a
                }

                EqFilterKind.HIGH_SHELF -> {
                    val s = 1.0
                    val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / s - 1.0) + 2.0)
                    val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                    a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
                }
            }

            coeffs[i].b0 = b0 / a0
            coeffs[i].b1 = b1 / a0
            coeffs[i].b2 = b2 / a0
            coeffs[i].a1 = a1 / a0
            coeffs[i].a2 = a2 / a0
        }
    }
}
