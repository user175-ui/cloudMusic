package com.cloudpulse.music.player.dsp

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 解析完成后的立体声脉冲响应（已裁剪前导静音、重采样并完成能量归一化）。 */
data class DecodedImpulseResponse(
    val sampleRate: Int,
    val originalChannels: Int,
    val originalSampleRate: Int,
    val left: FloatArray,
    val right: FloatArray
) {
    val frameCount: Int get() = left.size
    val durationMs: Int
        get() = if (sampleRate > 0) ((left.size.toLong() * 1000L) / sampleRate).toInt() else 0
}

/**
 * 标准 RIFF WAV / ViPER4Android & JamesDSP .irs 脉冲响应解析器：
 * - 支持 PCM 8/16/24/32-bit、IEEE Float 32/64-bit 与 WAVE_FORMAT_EXTENSIBLE；
 * - 支持单声道、立体声与 4 声道一阶 Ambisonics (B-Format) 转虚拟 ORTF 立体声；
 * - 自动裁剪前导纯静音、截断过长尾音（默认上限 3 秒并淡出防咔哒）、线性重采样与 RMS 能量归一化。
 */
object WavIrLoader {

    private const val WAVE_FORMAT_PCM = 1
    private const val WAVE_FORMAT_IEEE_FLOAT = 3
    private const val WAVE_FORMAT_EXTENSIBLE = 0xFFFE
    private const val LEADING_SILENCE_THRESHOLD = 0.0005f // 约 -66 dBFS
    private const val FADE_OUT_MS = 30
    const val DEFAULT_MAX_SECONDS = 3.0f

    fun parse(
        bytes: ByteArray,
        targetSampleRate: Int = 0,
        maxSeconds: Float = DEFAULT_MAX_SECONDS,
        normalizeEnergy: Boolean = true,
        trimLeadingSilence: Boolean = true
    ): DecodedImpulseResponse {
        require(bytes.size >= 44) { "无效的 WAV/IRS 文件：文件过短" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val riff = readFourCc(buf, 0)
        val wave = readFourCc(buf, 8)
        require(riff == "RIFF" && wave == "WAVE") { "不支持的脉冲文件格式：仅支持标准 WAV / IRS（RIFF WAVE）" }

        var audioFormat = -1
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0

        var offset = 12
        while (offset + 8 <= bytes.size) {
            val chunkId = readFourCc(buf, offset)
            val chunkSize = buf.getInt(offset + 4)
            if (chunkSize < 0) break
            val payloadStart = offset + 8
            val available = min(chunkSize, bytes.size - payloadStart)

            if (chunkId == "fmt " && available >= 16) {
                var fmtTag = buf.getShort(payloadStart).toInt() and 0xFFFF
                channels = buf.getShort(payloadStart + 2).toInt() and 0xFFFF
                sampleRate = buf.getInt(payloadStart + 4)
                bitsPerSample = buf.getShort(payloadStart + 14).toInt() and 0xFFFF
                if (fmtTag == WAVE_FORMAT_EXTENSIBLE && available >= 40) {
                    fmtTag = buf.getShort(payloadStart + 24).toInt() and 0xFFFF
                }
                audioFormat = fmtTag
            } else if (chunkId == "data" && available > 0) {
                dataOffset = payloadStart
                dataSize = available
            }

            // RIFF 块长度按偶数字节对齐
            val paddedSize = chunkSize + (chunkSize and 1)
            val next = payloadStart + paddedSize
            if (next <= offset) break
            offset = next
        }

        require(audioFormat == WAVE_FORMAT_PCM || audioFormat == WAVE_FORMAT_IEEE_FLOAT) {
            "不支持的 WAV 编码类型：$audioFormat（仅支持 PCM 与 IEEE Float）"
        }
        require(channels in 1..8) { "不支持的声道数：$channels" }
        require(sampleRate in 8000..192000) { "不支持的采样率：$sampleRate Hz" }
        require(dataOffset >= 0 && dataSize > 0) { "脉冲文件缺少音频数据段" }

        val bytesPerSample = bitsPerSample / 8
        val validSampleWidth = when (audioFormat) {
            WAVE_FORMAT_PCM -> bitsPerSample == 8 || bitsPerSample == 16 || bitsPerSample == 24 || bitsPerSample == 32
            WAVE_FORMAT_IEEE_FLOAT -> bitsPerSample == 32 || bitsPerSample == 64
            else -> false
        }
        require(validSampleWidth) { "不支持的位深：$bitsPerSample-bit" }

        val frameStride = bytesPerSample * channels
        val totalFrames = dataSize / frameStride
        require(totalFrames > 0) { "脉冲文件不包含有效音频帧" }

        val rawLeft = FloatArray(totalFrames)
        val rawRight = FloatArray(totalFrames)

        var pos = dataOffset
        for (frame in 0 until totalFrames) {
            when {
                channels == 1 -> {
                    val s = readSample(buf, pos, audioFormat, bitsPerSample)
                    rawLeft[frame] = s
                    rawRight[frame] = s
                }
                channels == 4 -> {
                    // 4 声道 B-Format (W, X, Y, Z) 按虚拟 ORTF 立体声拾音解码
                    val w = readSample(buf, pos, audioFormat, bitsPerSample)
                    val x = readSample(buf, pos + bytesPerSample, audioFormat, bitsPerSample)
                    val y = readSample(buf, pos + bytesPerSample * 2, audioFormat, bitsPerSample)
                    rawLeft[frame] = 0.7071f * w + 0.5f * x + 0.5f * y
                    rawRight[frame] = 0.7071f * w + 0.5f * x - 0.5f * y
                }
                else -> {
                    rawLeft[frame] = readSample(buf, pos, audioFormat, bitsPerSample)
                    rawRight[frame] = readSample(buf, pos + bytesPerSample, audioFormat, bitsPerSample)
                }
            }
            pos += frameStride
        }

        // 1. 裁剪前导纯静音，减少脉冲固有延迟
        val startIdx = if (trimLeadingSilence) findLeadingStart(rawLeft, rawRight) else 0
        val effectiveLen = (totalFrames - startIdx).coerceAtLeast(1)
        var left = if (startIdx > 0) rawLeft.copyOfRange(startIdx, totalFrames) else rawLeft
        var right = if (startIdx > 0) rawRight.copyOfRange(startIdx, totalFrames) else rawRight

        // 2. 重采样至目标采样率
        val outRate = if (targetSampleRate > 0) targetSampleRate else sampleRate
        if (outRate != sampleRate && effectiveLen > 1) {
            left = resampleLinear(left, sampleRate, outRate)
            right = resampleLinear(right, sampleRate, outRate)
        }

        // 3. 限制最大时长并做末尾淡出，防止超长文件拖慢实时卷积
        val maxFrames = (outRate * maxSeconds.coerceAtLeast(0.1f)).roundToInt().coerceAtLeast(1)
        if (left.size > maxFrames) {
            left = left.copyOf(maxFrames)
            right = right.copyOf(maxFrames)
            val fadeFrames = min((outRate * FADE_OUT_MS) / 1000, maxFrames / 4)
            for (i in 0 until fadeFrames) {
                val gain = (fadeFrames - i).toFloat() / fadeFrames.toFloat()
                val idx = maxFrames - fadeFrames + i
                left[idx] *= gain
                right[idx] *= gain
            }
        }

        // 4. 能量归一化：保持不同真实 IR 的响度一致且不削波
        if (normalizeEnergy) {
            normalizeStereoIr(left, right)
        }

        return DecodedImpulseResponse(
            sampleRate = outRate,
            originalChannels = channels,
            originalSampleRate = sampleRate,
            left = left,
            right = right
        )
    }

    private fun readFourCc(buf: ByteBuffer, offset: Int): String =
        buildString(4) {
            for (i in 0 until 4) {
                append((buf.get(offset + i).toInt() and 0xFF).toChar())
            }
        }

    private fun readSample(buf: ByteBuffer, pos: Int, audioFormat: Int, bitsPerSample: Int): Float {
        val raw = when {
            audioFormat == WAVE_FORMAT_IEEE_FLOAT && bitsPerSample == 32 -> buf.getFloat(pos)
            audioFormat == WAVE_FORMAT_IEEE_FLOAT && bitsPerSample == 64 -> buf.getDouble(pos).toFloat()
            bitsPerSample == 8 -> ((buf.get(pos).toInt() and 0xFF) - 128) / 128f
            bitsPerSample == 16 -> buf.getShort(pos) / 32768f
            bitsPerSample == 24 -> {
                val b0 = buf.get(pos).toInt() and 0xFF
                val b1 = buf.get(pos + 1).toInt() and 0xFF
                val b2 = buf.get(pos + 2).toInt() // 保留符号位
                val signed = (b2 shl 16) or (b1 shl 8) or b0
                signed / 8388608f
            }
            bitsPerSample == 32 -> buf.getInt(pos) / 2147483648f
            else -> 0f
        }
        return if (raw.isFinite()) raw else 0f
    }

    private fun findLeadingStart(left: FloatArray, right: FloatArray): Int {
        var peak = 0f
        for (i in left.indices) {
            val m = max(abs(left[i]), abs(right[i]))
            if (m > peak) peak = m
        }
        if (peak <= 1e-7f) return 0
        val threshold = peak * LEADING_SILENCE_THRESHOLD
        for (i in left.indices) {
            if (abs(left[i]) >= threshold || abs(right[i]) >= threshold) {
                return (i - 4).coerceAtLeast(0)
            }
        }
        return 0
    }

    private fun resampleLinear(input: FloatArray, fromRate: Int, toRate: Int): FloatArray {
        val ratio = fromRate.toDouble() / toRate.toDouble()
        val outLen = max(1, (input.size / ratio).roundToInt())
        val out = FloatArray(outLen)
        val lastIdx = input.lastIndex
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
            val idx1 = min(idx0 + 1, lastIdx)
            val frac = (srcPos - idx0).toFloat()
            out[i] = input[idx0] + (input[idx1] - input[idx0]) * frac
        }
        return out
    }

    private fun normalizeStereoIr(left: FloatArray, right: FloatArray) {
        var energyL = 0.0
        var energyR = 0.0
        var peak = 0f
        for (i in left.indices) {
            val l = left[i]
            val r = right[i]
            energyL += l * l
            energyR += r * r
            val m = max(abs(l), abs(r))
            if (m > peak) peak = m
        }
        val rmsEnergy = sqrt(max(energyL, energyR))
        if (rmsEnergy <= 1e-7 || peak <= 1e-7f) return

        // 以单位能量（L2 范数 = 0.92）为目标，同时保证峰值不至于过度放大
        val targetByEnergy = (0.92 / rmsEnergy).toFloat()
        val maxByPeak = 1.8f / peak
        val scale = min(targetByEnergy, maxByPeak)
        for (i in left.indices) {
            left[i] *= scale
            right[i] *= scale
        }
    }
}
