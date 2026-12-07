package com.cloudpulse.music.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.cloudpulse.music.data.model.EQUALIZER_BANDS
import com.cloudpulse.music.data.model.EQ_MAX_DB
import com.cloudpulse.music.data.model.EQ_MIN_DB
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.EqualizerPreset
import com.cloudpulse.music.data.model.decodeEqualizerGains
import com.cloudpulse.music.data.model.encodeEqualizerGains
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class EqualizerAudioProcessorTest {

    @Test
    fun `encode and decode gains round-trip and fallback safely`() {
        val gains = listOf(15f, -20f, 3.5f, 0f, -6f)
        val encoded = encodeEqualizerGains(gains)
        val decoded = decodeEqualizerGains(encoded)

        assertEquals(listOf(EQ_MAX_DB, EQ_MIN_DB, 3.5f, 0f, -6f), decoded)
        assertEquals(EqualizerPreset.FLAT.gainsDb, decodeEqualizerGains(null))
        assertEquals(EqualizerPreset.FLAT.gainsDb, decodeEqualizerGains("1,2,3"))
        assertEquals(EqualizerPreset.FLAT.gainsDb, decodeEqualizerGains("1,abc,0,0,0"))
    }

    @Test
    fun `bypass passes pcm16 samples unchanged when disabled or flat`() {
        val processor = EqualizerAudioProcessor()
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush()

        val inputSamples = ShortArray(256) { idx -> ((idx - 128) * 180).toShort() }
        val disabledOut = processPcm16(processor, inputSamples)
        assertEquals(inputSamples.toList(), disabledOut.toList())

        processor.updateConfig(
            EqualizerConfig(enabled = true, preset = EqualizerPreset.FLAT, bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f))
        )
        val flatOut = processPcm16(processor, inputSamples)
        assertEquals(inputSamples.toList(), flatOut.toList())
    }

    @Test
    fun `60hz boost increases rms and cut decreases rms`() {
        val sampleRate = 44100
        val frames = 4410 // 100ms
        val sine60Hz = ShortArray(frames * 2) { idx ->
            val frame = idx / 2
            val value = sin(2.0 * PI * 60.0 * frame / sampleRate) * 6000.0
            value.toInt().toShort()
        }
        val inputRms = rms(sine60Hz)

        val boostProcessor = EqualizerAudioProcessor()
        boostProcessor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        boostProcessor.flush()
        boostProcessor.updateConfig(
            EqualizerConfig(
                enabled = true,
                preset = EqualizerPreset.CUSTOM,
                bandGainsDb = listOf(9f, 0f, 0f, 0f, 0f)
            )
        )
        val boostedOut = processPcm16(boostProcessor, sine60Hz)
        // 取后半段稳态波形计算 RMS
        val boostedSteadyRms = rms(boostedOut.copyOfRange(boostedOut.size / 2, boostedOut.size))
        assertTrue("Expected boosted RMS ($boostedSteadyRms) > input RMS ($inputRms)", boostedSteadyRms > inputRms * 1.4)

        val cutProcessor = EqualizerAudioProcessor()
        cutProcessor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        cutProcessor.flush()
        cutProcessor.updateConfig(
            EqualizerConfig(
                enabled = true,
                preset = EqualizerPreset.CUSTOM,
                bandGainsDb = listOf(-9f, 0f, 0f, 0f, 0f)
            )
        )
        val cutOut = processPcm16(cutProcessor, sine60Hz)
        val cutSteadyRms = rms(cutOut.copyOfRange(cutOut.size / 2, cutOut.size))
        assertTrue("Expected cut RMS ($cutSteadyRms) < input RMS ($inputRms)", cutSteadyRms < inputRms * 0.65)
    }

    @Test
    fun `max boost does not overflow and flush resets state`() {
        val sampleRate = 48000
        val processor = EqualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.updateConfig(
            EqualizerConfig(
                enabled = true,
                preset = EqualizerPreset.CUSTOM,
                bandGainsDb = List(EQUALIZER_BANDS.size) { EQ_MAX_DB }
            )
        )

        val fullScaleInput = ShortArray(2048) { idx ->
            val v = sin(2.0 * PI * 1000.0 * (idx / 2) / sampleRate) * 32000.0
            v.toInt().toShort()
        }
        val out = processPcm16(processor, fullScaleInput)
        assertEquals(fullScaleInput.size, out.size)
        assertTrue(out.any { it != 0.toShort() })

        // flush 后输入静音应立刻输出静音（无残留延迟尾音）
        processor.flush()
        val silence = ShortArray(64) { 0 }
        val silenceOut = processPcm16(processor, silence)
        assertTrue(silenceOut.all { it == 0.toShort() })
    }

    @Test
    fun `pcm float processing produces finite bounded output`() {
        val sampleRate = 44100
        val processor = EqualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_FLOAT))
        processor.flush()
        processor.updateConfig(
            EqualizerConfig(
                enabled = true,
                preset = EqualizerPreset.BASS_BOOST,
                bandGainsDb = EqualizerPreset.BASS_BOOST.gainsDb
            )
        )

        val frames = 1024
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            input.putFloat((sin(2.0 * PI * 80.0 * i / sampleRate) * 0.9).toFloat())
        }
        input.flip()

        processor.queueInput(input)
        val outBuf = processor.getOutput()
        assertEquals(frames * 4, outBuf.remaining())
        for (i in 0 until frames) {
            val sample = outBuf.getFloat()
            assertTrue(sample.isFinite())
            assertTrue("Sample $sample out of soft-clip bounds", sample in -1.0f..1.0f)
        }
    }

    private fun processPcm16(processor: EqualizerAudioProcessor, samples: ShortArray): ShortArray {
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
}
