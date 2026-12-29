package com.cloudpulse.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.cloudpulse.music.data.model.CrossfeedLevel
import com.cloudpulse.music.data.model.ReverbEngineMode
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.player.dsp.AlgorithmicReverb
import com.cloudpulse.music.player.dsp.DecodedImpulseResponse
import com.cloudpulse.music.player.dsp.PartitionedConvolver
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * 全套纯 Kotlin 零 GC 软件音效处理器（Media3 AudioProcessor）：
 * 支持 PCM_16BIT 与 PCM_FLOAT，未开启或全默认参数时直接零拷贝透传。
 *
 * 处理链顺序：
 * 1. 动态裕量补偿（Headroom）
 * 2. 动态谐波低音增强（Bass Exciter）+ 电子管温暖染色（Tube Warmth）
 * 3. BS2B 耳机自然交叉馈送（Headphone Crossfeed）
 * 4. M/S 声场宽度（低中频居中保护）+ 全通 3D 扩散 + 8D 双耳 ITD/ILD/头影环绕
 * 5. 声学空间引擎（分区 FFT 真实脉冲卷积 / 早期反射+Freeverb 算法混响）
 * 6. 末级软限幅防爆音（Soft Limiter）
 */
@UnstableApi
class SoundEffectAudioProcessor : BaseAudioProcessor() {

    private class SimpleAllPass(size: Int, private val gain: Float) {
        private val buffer = FloatArray(size.coerceAtLeast(1))
        private var idx = 0

        fun clear() {
            buffer.fill(0f)
            idx = 0
        }

        fun process(input: Float): Float {
            val delayed = buffer[idx]
            val out = -gain * input + delayed
            buffer[idx] = input + gain * out
            idx++
            if (idx == buffer.size) idx = 0
            return out
        }
    }

    private data class PendingImpulse(
        val id: String,
        val ir: DecodedImpulseResponse
    )

    @Volatile
    private var pendingConfig = SoundEffectConfig()
    private val configVersion = AtomicInteger(0)

    private val pendingImpulseRef = AtomicReference<PendingImpulse?>(null)
    private val impulseVersion = AtomicInteger(0)

    @Volatile
    private var activeSampleRate: Int = 48000
    @Volatile
    private var sampleRateListener: ((Int) -> Unit)? = null

    private var appliedConfigVersion = -1
    private var appliedImpulseVersion = -1
    private var appliedSampleRate = 0

    // 低音增强 & 电子管滤波器状态
    private var bassAlpha = 0.014f
    private var bassLpL = 0f
    private var bassLpR = 0f
    private var tubeDcInL = 0f
    private var tubeDcOutL = 0f
    private var tubeDcInR = 0f
    private var tubeDcOutR = 0f
    private var tubeDcR = 0.997f
    private var tubeLpL = 0f
    private var tubeLpR = 0f
    private var tubeLpAlpha = 0.6f

    // BS2B 耳机交叉馈送系数与状态
    private var bs2bA0Lo = 0f
    private var bs2bB1Lo = 0f
    private var bs2bA0Hi = 1f
    private var bs2bA1Hi = 0f
    private var bs2bB1Hi = 0f
    private var bs2bLoL = 0f
    private var bs2bLoR = 0f
    private var bs2bHiL = 0f
    private var bs2bHiR = 0f
    private var bs2bPrevInL = 0f
    private var bs2bPrevInR = 0f

    // M/S 声场低频保护滤波器与 3D 全通扩散器
    private var sideLowAlpha = 0.03f
    private var sideLowState = 0f
    private var diffuserL1 = SimpleAllPass(179, 0.45f)
    private var diffuserL2 = SimpleAllPass(373, 0.38f)
    private var diffuserR1 = SimpleAllPass(211, 0.45f)
    private var diffuserR2 = SimpleAllPass(409, 0.38f)

    // 8D 绕头环绕状态（双耳时间差 ITD 延迟线 + 头影效应一阶低通）
    private var rotatePhase = 0.0
    private var itdBufL = FloatArray(64)
    private var itdBufR = FloatArray(64)
    private var itdCursor = 0
    private var maxItdSamples = 24f
    private var headShadowL = 0f
    private var headShadowR = 0f

    // 空间混响与分区 FFT 卷积器
    private val algorithmicReverb = AlgorithmicReverb()
    private val convolver = PartitionedConvolver(blockSize = 512)
    private var loadedImpulseSampleRate = 0
    private var loadedImpulseId: String? = null
    private val wetPair = FloatArray(2)
    private val frameOut = FloatArray(2)

    fun updateConfig(config: SoundEffectConfig) {
        pendingConfig = config.clamped()
        configVersion.incrementAndGet()
    }

    /** 注入已解析并重采样好的立体声脉冲响应（线程安全，在音频线程无锁生效）。 */
    fun updateImpulseResponse(impulseId: String, ir: DecodedImpulseResponse) {
        pendingImpulseRef.set(PendingImpulse(impulseId, ir))
        impulseVersion.incrementAndGet()
    }

    fun clearImpulseResponse() {
        pendingImpulseRef.set(null)
        impulseVersion.incrementAndGet()
    }

    fun currentSampleRate(): Int = activeSampleRate

    fun setOnSampleRateChangedListener(listener: ((Int) -> Unit)?) {
        sampleRateListener = listener
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if ((encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) ||
            inputAudioFormat.sampleRate <= 0 ||
            inputAudioFormat.channelCount <= 0
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        val prevRate = activeSampleRate
        activeSampleRate = inputAudioFormat.sampleRate
        if (prevRate != inputAudioFormat.sampleRate) {
            sampleRateListener?.invoke(inputAudioFormat.sampleRate)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val config = pendingConfig
        val cfgVer = configVersion.get()
        val irVer = impulseVersion.get()
        val sampleRate = inputAudioFormat.sampleRate
        val channelCount = inputAudioFormat.channelCount

        if (appliedSampleRate != sampleRate) {
            configureForSampleRate(sampleRate)
            appliedSampleRate = sampleRate
            appliedConfigVersion = -1
        }

        if (appliedImpulseVersion != irVer) {
            applyPendingImpulse(sampleRate)
            appliedImpulseVersion = irVer
        }

        if (!config.isEffectivelyActive) {
            if (appliedConfigVersion != cfgVer) {
                appliedConfigVersion = cfgVer
                clearProcessingStates()
            }
            val output = replaceOutputBuffer(remaining)
            output.put(inputBuffer)
            output.flip()
            return
        }

        if (appliedConfigVersion != cfgVer) {
            updateEffectParameters(sampleRate, config)
            appliedConfigVersion = cfgVer
        }

        val output = replaceOutputBuffer(remaining)
        val encoding = inputAudioFormat.encoding

        if (encoding == C.ENCODING_PCM_16BIT) {
            val frameBytes = channelCount * 2
            val frameCount = remaining / frameBytes
            for (f in 0 until frameCount) {
                when (channelCount) {
                    1 -> {
                        val s = inputBuffer.getShort() / 32768f
                        processStereoFrame(s, s, config, sampleRate, frameOut)
                        val mono = (frameOut[0] + frameOut[1]) * 0.5f
                        output.putShort(floatToPcm16(mono))
                    }
                    2 -> {
                        val l = inputBuffer.getShort() / 32768f
                        val r = inputBuffer.getShort() / 32768f
                        processStereoFrame(l, r, config, sampleRate, frameOut)
                        output.putShort(floatToPcm16(frameOut[0]))
                        output.putShort(floatToPcm16(frameOut[1]))
                    }
                    else -> {
                        val l = inputBuffer.getShort() / 32768f
                        val r = inputBuffer.getShort() / 32768f
                        processStereoFrame(l, r, config, sampleRate, frameOut)
                        output.putShort(floatToPcm16(frameOut[0]))
                        output.putShort(floatToPcm16(frameOut[1]))
                        for (c in 2 until channelCount) {
                            output.putShort(inputBuffer.getShort())
                        }
                    }
                }
            }
            while (inputBuffer.hasRemaining()) {
                output.put(inputBuffer.get())
            }
        } else {
            val frameBytes = channelCount * 4
            val frameCount = remaining / frameBytes
            for (f in 0 until frameCount) {
                when (channelCount) {
                    1 -> {
                        val s = inputBuffer.getFloat()
                        processStereoFrame(s, s, config, sampleRate, frameOut)
                        output.putFloat((frameOut[0] + frameOut[1]) * 0.5f)
                    }
                    2 -> {
                        val l = inputBuffer.getFloat()
                        val r = inputBuffer.getFloat()
                        processStereoFrame(l, r, config, sampleRate, frameOut)
                        output.putFloat(frameOut[0])
                        output.putFloat(frameOut[1])
                    }
                    else -> {
                        val l = inputBuffer.getFloat()
                        val r = inputBuffer.getFloat()
                        processStereoFrame(l, r, config, sampleRate, frameOut)
                        output.putFloat(frameOut[0])
                        output.putFloat(frameOut[1])
                        for (c in 2 until channelCount) {
                            output.putFloat(inputBuffer.getFloat())
                        }
                    }
                }
            }
            while (inputBuffer.hasRemaining()) {
                output.put(inputBuffer.get())
            }
        }

        output.flip()
    }

    override fun onFlush() {
        clearProcessingStates()
    }

    override fun onReset() {
        clearProcessingStates()
        appliedConfigVersion = -1
        appliedSampleRate = 0
    }

    private fun configureForSampleRate(sampleRate: Int) {
        val sr = sampleRate.coerceAtLeast(8000).toDouble()
        bassAlpha = onePoleAlpha(110.0, sr)
        sideLowAlpha = onePoleAlpha(220.0, sr)
        tubeDcR = exp(-2.0 * PI * 20.0 / sr).toFloat()

        // 按采样率缩放全通扩散器延迟（以 48kHz 为基准）
        val scale = sr / 48000.0
        diffuserL1 = SimpleAllPass((179 * scale).roundToInt(), 0.45f)
        diffuserL2 = SimpleAllPass((373 * scale).roundToInt(), 0.38f)
        diffuserR1 = SimpleAllPass((211 * scale).roundToInt(), 0.45f)
        diffuserR2 = SimpleAllPass((409 * scale).roundToInt(), 0.38f)

        // 8D 绕头最大双耳时间差 ~0.52ms
        maxItdSamples = (0.00052 * sr).toFloat().coerceAtLeast(2f)
        val itdSize = (maxItdSamples.roundToInt() + 8).coerceAtLeast(32)
        if (itdBufL.size != itdSize) {
            itdBufL = FloatArray(itdSize)
            itdBufR = FloatArray(itdSize)
        }
        itdCursor = 0

        algorithmicReverb.configure(sampleRate)
        if (loadedImpulseSampleRate != 0 && loadedImpulseSampleRate != sampleRate) {
            // 等待外部按新采样率重新加载并重采样 IR
            convolver.resetState()
        }
    }

    private fun applyPendingImpulse(sampleRate: Int) {
        val pending = pendingImpulseRef.get()
        if (pending == null) {
            convolver.clearImpulse()
            loadedImpulseId = null
            loadedImpulseSampleRate = 0
            return
        }
        val ir = pending.ir
        if (loadedImpulseId == pending.id && loadedImpulseSampleRate == ir.sampleRate && convolver.isReady) {
            return
        }
        convolver.setImpulse(ir.left, ir.right)
        loadedImpulseId = pending.id
        loadedImpulseSampleRate = ir.sampleRate
        if (ir.sampleRate != sampleRate) {
            sampleRateListener?.invoke(sampleRate)
        }
    }

    private fun updateEffectParameters(sampleRate: Int, config: SoundEffectConfig) {
        val sr = sampleRate.coerceAtLeast(8000).toDouble()
        // 电子管高频柔和滚降（随温暖度在 16kHz -> 10kHz 间平滑下降）
        val tubeCutoff = 16000.0 - config.tubeWarmth * 6000.0
        tubeLpAlpha = onePoleAlpha(tubeCutoff, sr)

        // BS2B 交叉馈送滤波器参数
        updateBs2bCoeffs(sr, config.crossfeed)

        // 算法混响参数
        algorithmicReverb.updateParameters(
            roomSize = config.reverbRoomSize,
            damping = config.reverbDamping
        )
    }

    /** 按 BS2B 经典双单极点滤波器公式计算同侧高架与交叉低通系数。 */
    private fun updateBs2bCoeffs(sampleRate: Double, level: CrossfeedLevel) {
        if (level == CrossfeedLevel.OFF) {
            bs2bA0Lo = 0f
            bs2bB1Lo = 0f
            bs2bA0Hi = 1f
            bs2bA1Hi = 0f
            bs2bB1Hi = 0f
            return
        }
        val fcut = level.cutoffHz.toDouble().coerceIn(300.0, 2000.0)
        val feedDb = level.feedDb.toDouble().coerceIn(1.0, 15.0)
        val gLo = 10.0.pow(-feedDb / 20.0)
        val gHi = 1.0 - gLo / 2.0

        val xLo = exp(-2.0 * PI * fcut / sampleRate)
        bs2bB1Lo = xLo.toFloat()
        bs2bA0Lo = (gLo * (1.0 - xLo)).toFloat()

        // 高频一阶高架滤波器，补偿交叉馈送带来的低频叠加，保持全频响度平直
        val fHi = fcut * 1.15
        val xHi = exp(-2.0 * PI * fHi / sampleRate)
        bs2bB1Hi = xHi.toFloat()
        bs2bA0Hi = (1.0 - (1.0 - gHi) * (1.0 - xHi)).toFloat()
        bs2bA1Hi = (-xHi + (1.0 - gHi) * (1.0 - xHi) * 0.5).toFloat()
    }

    private fun clearProcessingStates() {
        bassLpL = 0f
        bassLpR = 0f
        tubeDcInL = 0f
        tubeDcOutL = 0f
        tubeDcInR = 0f
        tubeDcOutR = 0f
        tubeLpL = 0f
        tubeLpR = 0f
        bs2bLoL = 0f
        bs2bLoR = 0f
        bs2bHiL = 0f
        bs2bHiR = 0f
        bs2bPrevInL = 0f
        bs2bPrevInR = 0f
        sideLowState = 0f
        diffuserL1.clear()
        diffuserL2.clear()
        diffuserR1.clear()
        diffuserR2.clear()
        itdBufL.fill(0f)
        itdBufR.fill(0f)
        itdCursor = 0
        headShadowL = 0f
        headShadowR = 0f
        rotatePhase = 0.0
        algorithmicReverb.reset()
        convolver.resetState()
    }

    private fun processStereoFrame(
        rawL: Float,
        rawR: Float,
        config: SoundEffectConfig,
        sampleRate: Int,
        out: FloatArray
    ) {
        // 1. 前置动态裕量，避免重低音/电子管/大混响叠加过载
        val headroom = (1.0f - config.bassBoost * 0.14f - config.tubeWarmth * 0.08f -
            (if (config.reverbMode != ReverbEngineMode.OFF) config.reverbWet * 0.12f else 0f))
            .coerceIn(0.72f, 1.0f)
        var l = rawL * headroom
        var r = rawR * headroom

        // 2. 动态谐波低音增强（低频提取 + 温暖二/三次谐波激励）
        if (config.bassBoost >= 0.02f) {
            bassLpL += bassAlpha * (l - bassLpL)
            bassLpR += bassAlpha * (r - bassLpR)
            val amt = config.bassBoost
            val drive = 1.6f + amt * 2.2f
            val subHarmL = tanh((bassLpL * drive).toDouble()).toFloat()
            val subHarmR = tanh((bassLpR * drive).toDouble()).toFloat()
            l += bassLpL * (amt * 0.62f) + subHarmL * (amt * 0.24f)
            r += bassLpR * (amt * 0.62f) + subHarmR * (amt * 0.24f)
        }

        // 3. 电子管温暖染色（非对称偶次谐波软饱和 + DC 隔直 + 柔和极高频滚降）
        if (config.tubeWarmth >= 0.02f) {
            val w = config.tubeWarmth
            val drive = 1.0f + w * 2.1f
            val bias = 0.12f * w
            val biasOffset = tanh(bias.toDouble()).toFloat()

            val satL = tanh((l * drive + bias).toDouble()).toFloat() - biasOffset
            val satR = tanh((r * drive + bias).toDouble()).toFloat() - biasOffset

            // 一阶 20Hz 隔直滤波器消除偶次谐波引入的极微弱直流偏移
            val cleanL = satL - tubeDcInL + tubeDcR * tubeDcOutL
            tubeDcInL = satL
            tubeDcOutL = cleanL
            val cleanR = satR - tubeDcInR + tubeDcR * tubeDcOutR
            tubeDcInR = satR
            tubeDcOutR = cleanR

            val normGain = 1.0f / (1.0f + w * 0.85f)
            val warmL = l * (1f - w * 0.65f) + (cleanL * normGain) * (w * 0.65f)
            val warmR = r * (1f - w * 0.65f) + (cleanR * normGain) * (w * 0.65f)

            tubeLpL += tubeLpAlpha * (warmL - tubeLpL)
            tubeLpR += tubeLpAlpha * (warmR - tubeLpR)
            l = warmL * (1f - w * 0.30f) + tubeLpL * (w * 0.30f)
            r = warmR * (1f - w * 0.30f) + tubeLpR * (w * 0.30f)
        }

        // 4. BS2B 耳机自然交叉馈送
        if (config.crossfeed != CrossfeedLevel.OFF) {
            val loL = bs2bA0Lo * l + bs2bB1Lo * bs2bLoL
            val loR = bs2bA0Lo * r + bs2bB1Lo * bs2bLoR
            bs2bLoL = loL
            bs2bLoR = loR

            val hiL = bs2bA0Hi * l + bs2bA1Hi * bs2bPrevInL + bs2bB1Hi * bs2bHiL
            val hiR = bs2bA0Hi * r + bs2bA1Hi * bs2bPrevInR + bs2bB1Hi * bs2bHiR
            bs2bPrevInL = l
            bs2bPrevInR = r
            bs2bHiL = hiL
            bs2bHiR = hiR

            l = hiL + loR
            r = hiR + loL
        }

        // 5. M/S 声场拓展（低频保护居中）+ 3D 全通空间扩散
        val widthActive = abs(config.stereoWidth - 1.0f) >= 0.02f
        val surroundActive = config.surround3d >= 0.02f
        if (widthActive || surroundActive) {
            val mid = (l + r) * 0.5f
            val side = (l - r) * 0.5f

            // 保护 220Hz 以下低频不过度拉宽，避免相位抵消与低音发散
            sideLowState += sideLowAlpha * (side - sideLowState)
            val sideHigh = side - sideLowState
            val expandedSide = sideLowState + sideHigh * config.stereoWidth

            var widenedL = mid + expandedSide
            var widenedR = mid - expandedSide

            if (surroundActive) {
                val s3d = config.surround3d
                val diffL = diffuserL2.process(diffuserL1.process(widenedL))
                val diffR = diffuserR2.process(diffuserR1.process(widenedR))
                // 侧向空间扩散 + 轻微对侧空间互渗，营造耳机外放环绕包围感
                val spreadAmt = s3d * 0.32f
                val crossAmb = s3d * 0.14f
                widenedL = widenedL * (1f - spreadAmt * 0.28f) + diffL * spreadAmt - diffR * crossAmb
                widenedR = widenedR * (1f - spreadAmt * 0.28f) + diffR * spreadAmt - diffL * crossAmb
            }
            l = widenedL
            r = widenedR
        }

        // 6. 8D 绕头环绕（双耳强度差 ILD + 真实人头绕射时间差 ITD + 头影效应）
        if (config.rotate8dEnabled) {
            val bufLen = itdBufL.size
            itdBufL[itdCursor] = l
            itdBufR[itdCursor] = r

            val pan = sin(rotatePhase).toFloat() // -1 左 -> +1 右
            val frontBack = cos(rotatePhase).toFloat() // +1 前方 -> -1 脑后

            // 远侧耳施加真实 ITD 延迟（0 ~ 0.52ms）
            val delayL = max(0f, pan) * maxItdSamples
            val delayR = max(0f, -pan) * maxItdSamples
            val itdL = readFracDelay(itdBufL, itdCursor, delayL, bufLen)
            val itdR = readFracDelay(itdBufR, itdCursor, delayR, bufLen)

            // 头影效应：远侧耳与声源在脑后时轻微柔化极高频
            val backFactor = (1f - frontBack) * 0.5f // 0(前) -> 1(后)
            val shadowAmtL = (max(0f, pan) * 0.55f + backFactor * 0.28f).coerceIn(0f, 0.78f)
            val shadowAmtR = (max(0f, -pan) * 0.55f + backFactor * 0.28f).coerceIn(0f, 0.78f)
            headShadowL += 0.24f * (itdL - headShadowL)
            headShadowR += 0.24f * (itdR - headShadowR)
            val shapedL = itdL * (1f - shadowAmtL) + headShadowL * shadowAmtL
            val shapedR = itdR * (1f - shadowAmtR) + headShadowR * shadowAmtR

            // 平滑声像增益（保留底限 0.34 避免单耳全空造成眩晕）
            val gainL = 0.68f - pan * 0.34f
            val gainR = 0.68f + pan * 0.34f
            val depthScale = 0.92f + frontBack * 0.08f
            l = shapedL * gainL * depthScale
            r = shapedR * gainR * depthScale

            itdCursor++
            if (itdCursor == bufLen) itdCursor = 0
            rotatePhase += (2.0 * PI * config.rotate8dSpeedHz) / sampleRate.coerceAtLeast(8000)
            if (rotatePhase >= 2.0 * PI) rotatePhase -= 2.0 * PI
        }

        // 7. 声学空间引擎（真实脉冲 FFT 卷积 / 算法混响）
        if (config.reverbMode != ReverbEngineMode.OFF && config.reverbWet >= 0.02f) {
            val wet = config.reverbWet
            val useConvolution = config.reverbMode == ReverbEngineMode.CONVOLUTION && convolver.isReady
            if (useConvolution) {
                convolver.processFrame(l, r, wetPair)
            } else {
                algorithmicReverb.processWet(l, r, wetPair)
            }
            val dryGain = 1.0f - wet * 0.35f
            val wetGain = wet * (if (useConvolution) 1.15f else 1.05f)
            l = l * dryGain + wetPair[0] * wetGain
            r = r * dryGain + wetPair[1] * wetGain
        }

        // 8. 末级软限幅防爆音
        out[0] = softLimit(l)
        out[1] = softLimit(r)
    }

    private fun readFracDelay(buf: FloatArray, cursor: Int, delaySamples: Float, len: Int): Float {
        val intDelay = delaySamples.toInt()
        val frac = delaySamples - intDelay
        var idx0 = cursor - intDelay
        if (idx0 < 0) idx0 += len
        var idx1 = idx0 - 1
        if (idx1 < 0) idx1 += len
        return buf[idx0] + (buf[idx1] - buf[idx0]) * frac
    }

    private fun onePoleAlpha(cutoffHz: Double, sampleRate: Double): Float {
        val clamped = cutoffHz.coerceIn(10.0, sampleRate * 0.45)
        return (1.0 - exp(-2.0 * PI * clamped / sampleRate)).toFloat()
    }

    private fun softLimit(sample: Float): Float {
        if (!sample.isFinite()) return 0f
        val absVal = abs(sample)
        if (absVal <= 0.86f) return sample
        val sign = if (sample >= 0f) 1f else -1f
        val excess = (absVal - 0.86f).toDouble()
        return (sign * (0.86 + 0.14 * tanh(excess / 0.14))).toFloat()
    }

    private fun floatToPcm16(sample: Float): Short {
        return (sample * 32767f).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }
}
