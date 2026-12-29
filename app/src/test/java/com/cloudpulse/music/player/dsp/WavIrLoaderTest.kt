package com.cloudpulse.music.player.dsp

import com.cloudpulse.music.data.model.BuiltInImpulse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

class WavIrLoaderTest {

    @Test
    fun `parses 16bit pcm stereo wav with extra JUNK chunk and resamples cleanly`() {
        val sampleRate = 44100
        val frames = 2205 // 50ms
        val left = FloatArray(frames) { i -> if (i == 20) 0.8f else if (i == 60) -0.4f else 0f }
        val right = FloatArray(frames) { i -> if (i == 20) 0.5f else if (i == 80) 0.3f else 0f }
        val wavBytes = buildWavBytes(
            sampleRate = sampleRate,
            channels = 2,
            bitsPerSample = 16,
            audioFormat = 1,
            includeJunkChunk = true,
            interleaved = FloatArray(frames * 2) { idx -> if (idx % 2 == 0) left[idx / 2] else right[idx / 2] }
        )

        val decoded = WavIrLoader.parse(
            bytes = wavBytes,
            targetSampleRate = 48000,
            maxSeconds = 3.0f,
            normalizeEnergy = true,
            trimLeadingSilence = true
        )

        assertEquals(48000, decoded.sampleRate)
        assertEquals(44100, decoded.originalSampleRate)
        assertEquals(2, decoded.originalChannels)
        assertTrue(decoded.frameCount > frames) // 前导裁剪后升采样到 48kHz
        assertTrue(decoded.left.all { it.isFinite() })
        assertTrue(decoded.right.all { it.isFinite() })
        val energyL = sqrt(decoded.left.sumOf { (it * it).toDouble() })
        assertTrue("Normalized L2 energy should be bounded, got $energyL", energyL in 0.2..1.05)
    }

    @Test
    fun `parses 24bit pcm and 32bit float wav including 4ch B-format decoding`() {
        val frames = 128
        // 4ch B-format: W=0.8, X=0.2, Y=0.4 -> L = 0.7071*0.8 + 0.5*0.2 + 0.5*0.4 > R
        val interleaved = FloatArray(frames * 4)
        interleaved[0] = 0.8f
        interleaved[1] = 0.2f
        interleaved[2] = 0.4f
        interleaved[3] = 0.0f

        val wav24 = buildWavBytes(
            sampleRate = 48000,
            channels = 4,
            bitsPerSample = 24,
            audioFormat = 1,
            includeJunkChunk = false,
            interleaved = interleaved
        )
        val decoded24 = WavIrLoader.parse(wav24, normalizeEnergy = false, trimLeadingSilence = false)
        assertEquals(4, decoded24.originalChannels)
        assertTrue("Expected L (${decoded24.left[0]}) > R (${decoded24.right[0]})", decoded24.left[0] > decoded24.right[0])

        val wavFloat = buildWavBytes(
            sampleRate = 48000,
            channels = 1,
            bitsPerSample = 32,
            audioFormat = 3,
            includeJunkChunk = false,
            interleaved = FloatArray(frames) { i -> if (i == 0) 0.75f else 0f }
        )
        val decodedFloat = WavIrLoader.parse(wavFloat, normalizeEnergy = false, trimLeadingSilence = false)
        assertEquals(1, decodedFloat.originalChannels)
        assertEquals(decodedFloat.left[0], decodedFloat.right[0], 1e-5f)
        assertEquals(0.75f, decodedFloat.left[0], 1e-5f)
    }

    @Test
    fun `truncates long impulse and rejects invalid files`() {
        val sampleRate = 48000
        val frames = sampleRate * 4 // 4 秒
        val wav = buildWavBytes(
            sampleRate = sampleRate,
            channels = 1,
            bitsPerSample = 16,
            audioFormat = 1,
            includeJunkChunk = false,
            interleaved = FloatArray(frames) { 0.2f }
        )
        val decoded = WavIrLoader.parse(wav, targetSampleRate = 48000, maxSeconds = 1.0f, trimLeadingSilence = false)
        assertEquals(48000, decoded.frameCount)
        assertTrue("Tail fade-out expected near zero", abs(decoded.left.last()) < 0.01f)

        try {
            WavIrLoader.parse("NOT_A_WAV_FILE_DATA_123456789012345678901234567890".toByteArray())
            fail("Expected IllegalArgumentException for non-WAV input")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `all bundled OpenAIR assets parse cleanly without NaN`() {
        val assetsRoot = sequenceOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        ).firstOrNull { it.isDirectory }
            ?: error("Cannot locate app/src/main/assets directory")

        BuiltInImpulse.entries.forEach { ir ->
            val file = File(assetsRoot, ir.assetPath)
            assertTrue("Missing bundled IR asset: ${file.path}", file.exists())
            val decoded = WavIrLoader.parse(file.readBytes(), targetSampleRate = 48000)
            assertEquals(48000, decoded.sampleRate)
            assertTrue("Empty IR frames for ${ir.id}", decoded.frameCount > 1000)
            assertTrue("Non-finite left sample in ${ir.id}", decoded.left.all { it.isFinite() })
            assertTrue("Non-finite right sample in ${ir.id}", decoded.right.all { it.isFinite() })
        }
    }

    private fun buildWavBytes(
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
        audioFormat: Int,
        includeJunkChunk: Boolean,
        interleaved: FloatArray
    ): ByteArray {
        val bps = bitsPerSample / 8
        val dataBytes = ByteArray(interleaved.size * bps)
        val dataBuf = ByteBuffer.wrap(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in interleaved) {
            when {
                audioFormat == 3 && bitsPerSample == 32 -> dataBuf.putFloat(s)
                bitsPerSample == 16 -> dataBuf.putShort((s * 32767f).toInt().coerceIn(-32768, 32767).toShort())
                bitsPerSample == 24 -> {
                    val v = (s * 8388607f).toInt().coerceIn(-8388608, 8388607)
                    dataBuf.put((v and 0xFF).toByte())
                    dataBuf.put(((v shr 8) and 0xFF).toByte())
                    dataBuf.put(((v shr 16) and 0xFF).toByte())
                }
                else -> error("Unsupported test format")
            }
        }

        val body = ByteArrayOutputStream()
        fun writeFourCc(s: String) = body.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLe(v: Int) {
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
            body.write(b)
        }
        fun writeShortLe(v: Int) {
            val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array()
            body.write(b)
        }

        if (includeJunkChunk) {
            writeFourCc("JUNK")
            writeIntLe(6)
            body.write(ByteArray(6))
        }

        writeFourCc("fmt ")
        writeIntLe(16)
        writeShortLe(audioFormat)
        writeShortLe(channels)
        writeIntLe(sampleRate)
        writeIntLe(sampleRate * channels * bps)
        writeShortLe(channels * bps)
        writeShortLe(bitsPerSample)

        writeFourCc("data")
        writeIntLe(dataBytes.size)
        body.write(dataBytes)

        val bodyArr = body.toByteArray()
        val full = ByteArrayOutputStream()
        full.write("RIFF".toByteArray(Charsets.US_ASCII))
        full.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(4 + bodyArr.size).array())
        full.write("WAVE".toByteArray(Charsets.US_ASCII))
        full.write(bodyArr)
        return full.toByteArray()
    }
}
