package com.cloudpulse.music.player.dsp

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PartitionedConvolverTest {

    @Test
    fun `partitioned fft convolution matches direct time-domain convolution across multiple blocks`() {
        val blockSize = 128
        val convolver = PartitionedConvolver(blockSize = blockSize)

        // 跨越 4 个分区（430 样本）的立体声不对称脉冲响应
        val irLen = 430
        val irL = FloatArray(irLen) { k ->
            (sin(0.17 * k + 0.3) * Math.exp(-k / 110.0)).toFloat() * 0.25f
        }
        val irR = FloatArray(irLen) { k ->
            (sin(0.29 * k + 1.1) * Math.exp(-k / 95.0)).toFloat() * 0.25f
        }
        convolver.setImpulse(irL, irR)

        val signalLen = 1024
        val inL = FloatArray(signalLen) { n ->
            (sin(2.0 * PI * 440.0 * n / 48000.0) * 0.5 + sin(2.0 * PI * 1730.0 * n / 48000.0) * 0.3).toFloat()
        }
        val inR = FloatArray(signalLen) { n ->
            (sin(2.0 * PI * 660.0 * n / 48000.0) * 0.4 + sin(2.0 * PI * 2100.0 * n / 48000.0) * 0.25).toFloat()
        }

        val totalFrames = signalLen + blockSize
        val actualL = FloatArray(totalFrames)
        val actualR = FloatArray(totalFrames)
        val pair = FloatArray(2)
        for (n in 0 until totalFrames) {
            val xl = if (n < signalLen) inL[n] else 0f
            val xr = if (n < signalLen) inR[n] else 0f
            convolver.processFrame(xl, xr, pair)
            actualL[n] = pair[0]
            actualR[n] = pair[1]
        }

        // PartitionedConvolver 固定延迟为 blockSize 帧：actual[n + blockSize] == (in * ir)[n]
        var maxErr = 0f
        for (n in 0 until signalLen) {
            var expectedL = 0.0
            var expectedR = 0.0
            val kMax = minOf(n, irLen - 1)
            for (k in 0..kMax) {
                expectedL += inL[n - k].toDouble() * irL[k].toDouble()
                expectedR += inR[n - k].toDouble() * irR[k].toDouble()
            }
            val errL = abs(actualL[n + blockSize] - expectedL.toFloat())
            val errR = abs(actualR[n + blockSize] - expectedR.toFloat())
            if (errL > maxErr) maxErr = errL
            if (errR > maxErr) maxErr = errR
        }

        assertTrue("Max FFT convolution error ($maxErr) exceeded 1e-4", maxErr < 1e-4f)
    }

    @Test
    fun `resetState clears residual reverb tail immediately`() {
        val convolver = PartitionedConvolver(blockSize = 128)
        val ir = FloatArray(300) { i -> if (i == 0) 0.5f else 0.2f }
        convolver.setImpulse(ir, ir)

        val pair = FloatArray(2)
        repeat(256) { convolver.processFrame(0.8f, 0.8f, pair) }

        convolver.resetState()
        repeat(256) {
            convolver.processFrame(0f, 0f, pair)
            assertTrue("Expected silence after resetState, got ${pair[0]} / ${pair[1]}",
                pair[0] == 0f && pair[1] == 0f)
        }
    }
}
