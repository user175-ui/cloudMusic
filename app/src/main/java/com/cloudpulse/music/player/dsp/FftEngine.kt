package com.cloudpulse.music.player.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 纯 Kotlin 零分配基 2 原地 Cooley-Tukey FFT / IFFT 引擎。
 * 预先构建位反转表与旋转因子表，运行期在音频线程中完全不分配临时对象。
 */
internal class FftEngine(val size: Int) {

    init {
        require(size >= 2 && (size and (size - 1)) == 0) {
            "FFT size must be a power of 2, got $size"
        }
    }

    private val halfSize = size ushr 1
    private val bitReverse = IntArray(size)
    private val cosTable = FloatArray(halfSize)
    private val sinTable = FloatArray(halfSize)
    private val invSize = 1f / size.toFloat()

    init {
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) {
            bitReverse[i] = Integer.reverse(i) ushr (32 - bits)
        }
        val angleStep = -2.0 * PI / size
        for (i in 0 until halfSize) {
            val angle = angleStep * i
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }
    }

    /** 原地正变换（时域 -> 频域）。 */
    fun forward(re: FloatArray, im: FloatArray) {
        transform(re, im, inverse = false)
    }

    /** 原地逆变换（频域 -> 时域，含 1/N 归一化）。 */
    fun inverse(re: FloatArray, im: FloatArray) {
        transform(re, im, inverse = true)
        for (i in 0 until size) {
            re[i] *= invSize
            im[i] *= invSize
        }
    }

    private fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until size) {
            val j = bitReverse[i]
            if (j > i) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        val sign = if (inverse) -1f else 1f
        var len = 2
        while (len <= size) {
            val halfLen = len ushr 1
            val tableStep = size / len
            var start = 0
            while (start < size) {
                var k = 0
                for (j in 0 until halfLen) {
                    val wr = cosTable[k]
                    val wi = sinTable[k] * sign
                    val evenIdx = start + j
                    val oddIdx = evenIdx + halfLen

                    val or = re[oddIdx]
                    val oi = im[oddIdx]
                    val tr = wr * or - wi * oi
                    val ti = wr * oi + wi * or

                    re[oddIdx] = re[evenIdx] - tr
                    im[oddIdx] = im[evenIdx] - ti
                    re[evenIdx] += tr
                    im[evenIdx] += ti

                    k += tableStep
                }
                start += len
            }
            len = len shl 1
        }
    }
}
