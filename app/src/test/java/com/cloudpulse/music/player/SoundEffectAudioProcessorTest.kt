package com.cloudpulse.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.cloudpulse.music.data.model.CrossfeedLevel
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.EqualizerPreset
import com.cloudpulse.music.data.model.ReverbEngineMode
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.data.model.SoundEffectScene
import com.cloudpulse.music.data.model.combinedAudioEffectBadge
import com.cloudpulse.music.player.dsp.DecodedImpulseResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class SoundEffectAudioProcessorTest {

    @Test
    fun `disabled or flat config passes pcm16 unchanged`() {
        val processor = SoundEffectAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val input = ShortArray(512) { idx -> ((idx - 256) * 90).toShort() }
        val disabledOut = processPcm16(processor, input)
        assertEquals(input.toList(), disabledOut.toList())

        processor.updateConfig(SoundEffectConfig(enabled = true, scene = SoundEffectScene.OFF))
        val flatOut = processPcm16(processor, input)
        assertEquals(input.toList(), flatOut.toList())
    }

    @Test
    fun `bs2b crossfeed feeds opposite ear on pure left channel signal`() {
        val sampleRate = 48000
        val processor = SoundEffectAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.updateConfig(
            SoundEffectConfig(
                enabled = true,
                scene = SoundEffectScene.EAR_CARE,
                crossfeed = CrossfeedLevel.DEFAULT,
                stereoWidth = 1.0f,
                tubeWarmth = 0f,
                bassBoost = 0f,
                reverbMode = ReverbEngineMode.OFF
            )
        )

        val frames = 2048
        val stereo = ShortArray(frames * 2) { idx ->
            if (idx % 2 == 0) {
                (sin(2.0 * PI * 300.0 * (idx / 2) / sampleRate) * 14000.0).toInt().toShort()
            } else {
                0
            }
        }
        val out = processPcm16(processor, stereo)
        val rightSamples = ShortArray(frames) { i -> out[i * 2 + 1] }
        val rightRms = rms(rightSamples.copyOfRange(frames / 2, frames))
        assertTrue("BS2B crossfeed should bleed low freq into right ear, got RMS=$rightRms", rightRms > 500.0)
    }

    @Test
    fun `convolution reverb and 8d rotation produce stereo movement and bounded output`() {
        val sampleRate = 48000
        val processor = SoundEffectAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val irLen = 1024
        val irL = FloatArray(irLen) { i -> if (i == 0) 0.5f else if (i == 240) 0.25f else 0f }
        val irR = FloatArray(irLen) { i -> if (i == 0) 0.4f else if (i == 310) 0.30f else 0f }
        processor.updateImpulseResponse(
            "test_ir",
            DecodedImpulseResponse(sampleRate, 2, sampleRate, irL, irR)
        )
        processor.updateConfig(
            SoundEffectScene.ROTATE_8D.toConfig("test_ir").copy(rotate8dSpeedHz = 0.25f)
        )

        // 2 秒双声道等幅正弦波，应出现明显的左右能量差变化（绕头旋转）
        val frames = sampleRate * 2
        val stereo = ShortArray(frames * 2) { idx ->
            val v = (sin(2.0 * PI * 440.0 * (idx / 2) / sampleRate) * 16000.0).toInt().toShort()
            v
        }
        val out = processPcm16(processor, stereo)

        // 取 1/4 周期（~0.25 圈，pan=+1 偏右）与 3/4 周期（pan=-1 偏左）对比左右能量
        val q1Start = (sampleRate * 0.85).toInt()
        val q1End = (sampleRate * 1.15).toInt()
        val q3Start = (sampleRate * 1.85).toInt()
        val q3End = (sampleRate * 1.98).toInt()
        val diffQ1 = channelEnergyDiff(out, q1Start, q1End)
        val diffQ3 = channelEnergyDiff(out, q3Start, q3End)
        assertTrue("8D rotation should pan between left and right (q1=$diffQ1, q3=$diffQ3)",
            diffQ1 * diffQ3 < 0.0 || abs(diffQ1 - diffQ3) > 1000.0)

        // flush 后输入静音立刻归零
        processor.flush()
        val silence = ShortArray(1024) { 0 }
        val silenceOut = processPcm16(processor, silence)
        assertTrue("Expected silence after flush", silenceOut.all { it == 0.toShort() })
    }

    @Test
    fun `extreme stacked effects in pcm float stay finite and within soft limiter`() {
        val sampleRate = 44100
        val processor = SoundEffectAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.updateConfig(
            SoundEffectConfig(
                enabled = true,
                scene = SoundEffectScene.CUSTOM,
                stereoWidth = 2.0f,
                bassBoost = 1.0f,
                tubeWarmth = 1.0f,
                crossfeed = CrossfeedLevel.CMOY,
                surround3d = 1.0f,
                rotate8dEnabled = true,
                rotate8dSpeedHz = 0.35f,
                reverbMode = ReverbEngineMode.ALGORITHMIC,
                reverbWet = 0.85f,
                reverbRoomSize = 0.95f,
                reverbDamping = 0.1f
            )
        )

        val frames = 2048
        val input = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val l = (sin(2.0 * PI * 75.0 * i / sampleRate) * 0.98).toFloat()
            val r = (sin(2.0 * PI * 520.0 * i / sampleRate) * 0.98).toFloat()
            input.putFloat(l)
            input.putFloat(r)
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.getOutput()
        assertEquals(frames * 8, out.remaining())
        for (i in 0 until frames * 2) {
            val s = out.getFloat()
            assertTrue("Non-finite output sample", s.isFinite())
            assertTrue("Sample $s exceeded limiter bounds [-1, 1]", s in -1.0f..1.0f)
        }
    }

    @Test
    fun `combined badge summarizes eq and sound effect states cleanly`() {
        val eqOff = EqualizerConfig(enabled = false)
        val eqPop = EqualizerConfig(enabled = true, preset = EqualizerPreset.POP, bandGainsDb = EqualizerPreset.POP.gainsDb)
        val fxOff = SoundEffectConfig(enabled = false)
        val fxStudio = SoundEffectScene.STUDIO.toConfig()

        assertEquals("音效", combinedAudioEffectBadge(eqOff, fxOff))
        assertEquals("流行", combinedAudioEffectBadge(eqPop, fxOff))
        assertEquals("录音棚", combinedAudioEffectBadge(eqOff, fxStudio))
        assertEquals("录音棚 + EQ", combinedAudioEffectBadge(eqPop, fxStudio))
    }

    private fun processPcm16(processor: SoundEffectAudioProcessor, samples: ShortArray): ShortArray {
        val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach { input.putShort(it) }
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput()
        val result = ShortArray(output.remaining() / 2)
        for (i in result.indices) {
            result[i] = output.getShort()
        }
        return result
    }

    private fun rms(samples: ShortArray): Double {
        if (samples.isEmpty()) return 0.0
        var sumSq = 0.0
        for (s in samples) {
            val v = s.toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / samples.size)
    }

    private fun channelEnergyDiff(interleaved: ShortArray, startFrame: Int, endFrame: Int): Double {
        var sqL = 0.0
        var sqR = 0.0
        val count = (endFrame - startFrame).coerceAtLeast(1)
        for (f in startFrame until endFrame) {
            val l = interleaved[f * 2].toDouble()
            val r = interleaved[f * 2 + 1].toDouble()
            sqL += l * l
            sqR += r * r
        }
        return sqrt(sqR / count) - sqrt(sqL / count)
    }
}
