package com.cloudpulse.music.player.dsp

import kotlin.math.min

/**
 * 均匀分区重叠相加（Uniform Partitioned Overlap-Add）实时立体声 FFT 卷积器。
 *
 * - 块长默认 512 样本（48kHz 下固定延迟仅 10.7ms），FFT 长度 1024；
 * - 所有频域脉冲分区与延迟线在加载 IR 时预分配，逐帧音频处理期间 0 对象分配。
 */
internal class PartitionedConvolver(
    val blockSize: Int = 512
) {
    private val fftSize = blockSize * 2
    private val spectrumBins = blockSize + 1 // 实数信号共轭对称，仅需计算 0..N/2 频点
    private val fft = FftEngine(fftSize)

    private var partitionCount = 0
    private var irLeftRe: Array<FloatArray> = emptyArray()
    private var irLeftIm: Array<FloatArray> = emptyArray()
    private var irRightRe: Array<FloatArray> = emptyArray()
    private var irRightIm: Array<FloatArray> = emptyArray()

    // 频域输入延迟线（Frequency-Domain Delay Line）
    private var fdlLeftRe: Array<FloatArray> = emptyArray()
    private var fdlLeftIm: Array<FloatArray> = emptyArray()
    private var fdlRightRe: Array<FloatArray> = emptyArray()
    private var fdlRightIm: Array<FloatArray> = emptyArray()
    private var fdlCursor = 0

    // 预分配工作缓冲区
    private val inLeft = FloatArray(blockSize)
    private val inRight = FloatArray(blockSize)
    private val outLeft = FloatArray(blockSize)
    private val outRight = FloatArray(blockSize)
    private val overlapLeft = FloatArray(blockSize)
    private val overlapRight = FloatArray(blockSize)
    private val workRe = FloatArray(fftSize)
    private val workIm = FloatArray(fftSize)

    private var ioPos = 0

    val isReady: Boolean get() = partitionCount > 0

    fun setImpulse(leftIr: FloatArray, rightIr: FloatArray) {
        val len = min(leftIr.size, rightIr.size)
        if (len <= 0) {
            clearImpulse()
            return
        }
        val parts = (len + blockSize - 1) / blockSize
        val nextIrLRe = Array(parts) { FloatArray(spectrumBins) }
        val nextIrLIm = Array(parts) { FloatArray(spectrumBins) }
        val nextIrRRe = Array(parts) { FloatArray(spectrumBins) }
        val nextIrRIm = Array(parts) { FloatArray(spectrumBins) }

        val tmpRe = FloatArray(fftSize)
        val tmpIm = FloatArray(fftSize)

        for (p in 0 until parts) {
            val offset = p * blockSize
            val copyLen = min(blockSize, len - offset)

            tmpRe.fill(0f)
            tmpIm.fill(0f)
            leftIr.copyInto(tmpRe, destinationOffset = 0, startIndex = offset, endIndex = offset + copyLen)
            fft.forward(tmpRe, tmpIm)
            tmpRe.copyInto(nextIrLRe[p], 0, 0, spectrumBins)
            tmpIm.copyInto(nextIrLIm[p], 0, 0, spectrumBins)

            tmpRe.fill(0f)
            tmpIm.fill(0f)
            rightIr.copyInto(tmpRe, destinationOffset = 0, startIndex = offset, endIndex = offset + copyLen)
            fft.forward(tmpRe, tmpIm)
            tmpRe.copyInto(nextIrRRe[p], 0, 0, spectrumBins)
            tmpIm.copyInto(nextIrRIm[p], 0, 0, spectrumBins)
        }

        irLeftRe = nextIrLRe
        irLeftIm = nextIrLIm
        irRightRe = nextIrRRe
        irRightIm = nextIrRIm
        fdlLeftRe = Array(parts) { FloatArray(spectrumBins) }
        fdlLeftIm = Array(parts) { FloatArray(spectrumBins) }
        fdlRightRe = Array(parts) { FloatArray(spectrumBins) }
        fdlRightIm = Array(parts) { FloatArray(spectrumBins) }
        partitionCount = parts
        resetState()
    }

    fun clearImpulse() {
        partitionCount = 0
        irLeftRe = emptyArray()
        irLeftIm = emptyArray()
        irRightRe = emptyArray()
        irRightIm = emptyArray()
        fdlLeftRe = emptyArray()
        fdlLeftIm = emptyArray()
        fdlRightRe = emptyArray()
        fdlRightIm = emptyArray()
        resetState()
    }

    fun resetState() {
        fdlCursor = 0
        ioPos = 0
        inLeft.fill(0f)
        inRight.fill(0f)
        outLeft.fill(0f)
        outRight.fill(0f)
        overlapLeft.fill(0f)
        overlapRight.fill(0f)
        for (p in 0 until partitionCount) {
            fdlLeftRe[p].fill(0f)
            fdlLeftIm[p].fill(0f)
            fdlRightRe[p].fill(0f)
            fdlRightIm[p].fill(0f)
        }
    }

    /**
     * 逐帧实时处理接口：写入当前双声道样本，同时读出已卷积完成的湿声样本（存入 [outPair]）。
     * 固定延迟为 [blockSize] 帧。
     */
    fun processFrame(inL: Float, inR: Float, outPair: FloatArray) {
        if (partitionCount == 0) {
            outPair[0] = 0f
            outPair[1] = 0f
            return
        }
        val wetL = outLeft[ioPos]
        val wetR = outRight[ioPos]
        inLeft[ioPos] = inL
        inRight[ioPos] = inR
        ioPos++
        if (ioPos == blockSize) {
            processPartitionedBlock()
            ioPos = 0
        }
        outPair[0] = wetL
        outPair[1] = wetR
    }

    private fun processPartitionedBlock() {
        val parts = partitionCount
        val curSlot = fdlCursor

        // 左声道：输入块补零 FFT -> 存入 FDL -> 频域乘累加 -> IFFT 重叠相加
        convolveChannel(
            inputBlock = inLeft,
            fdlRe = fdlLeftRe,
            fdlIm = fdlLeftIm,
            irRe = irLeftRe,
            irIm = irLeftIm,
            overlap = overlapLeft,
            outputBlock = outLeft,
            curSlot = curSlot,
            parts = parts
        )

        // 右声道
        convolveChannel(
            inputBlock = inRight,
            fdlRe = fdlRightRe,
            fdlIm = fdlRightIm,
            irRe = irRightRe,
            irIm = irRightIm,
            overlap = overlapRight,
            outputBlock = outRight,
            curSlot = curSlot,
            parts = parts
        )

        fdlCursor = if (curSlot + 1 >= parts) 0 else curSlot + 1
    }

    private fun convolveChannel(
        inputBlock: FloatArray,
        fdlRe: Array<FloatArray>,
        fdlIm: Array<FloatArray>,
        irRe: Array<FloatArray>,
        irIm: Array<FloatArray>,
        overlap: FloatArray,
        outputBlock: FloatArray,
        curSlot: Int,
        parts: Int
    ) {
        // 1. 补零并执行 FFT
        inputBlock.copyInto(workRe, 0, 0, blockSize)
        workRe.fill(0f, blockSize, fftSize)
        workIm.fill(0f)
        fft.forward(workRe, workIm)

        val slotRe = fdlRe[curSlot]
        val slotIm = fdlIm[curSlot]
        workRe.copyInto(slotRe, 0, 0, spectrumBins)
        workIm.copyInto(slotIm, 0, 0, spectrumBins)

        // 2. 频域乘累加（仅算前 N/2 + 1 点，后半由共轭对称还原）
        workRe.fill(0f, 0, spectrumBins)
        workIm.fill(0f, 0, spectrumBins)

        var slot = curSlot
        for (p in 0 until parts) {
            val xRe = fdlRe[slot]
            val xIm = fdlIm[slot]
            val hRe = irRe[p]
            val hIm = irIm[p]
            for (k in 0 until spectrumBins) {
                val xr = xRe[k]
                val xi = xIm[k]
                val hr = hRe[k]
                val hi = hIm[k]
                workRe[k] += xr * hr - xi * hi
                workIm[k] += xr * hi + xi * hr
            }
            slot = if (slot == 0) parts - 1 else slot - 1
        }

        // 利用实数信号 Hermitian 共轭对称补齐后半频谱
        for (k in 1 until blockSize) {
            val mirror = fftSize - k
            workRe[mirror] = workRe[k]
            workIm[mirror] = -workIm[k]
        }

        // 3. 逆 FFT 并叠加历史 overlap
        fft.inverse(workRe, workIm)
        for (i in 0 until blockSize) {
            outputBlock[i] = workRe[i] + overlap[i]
            overlap[i] = workRe[i + blockSize]
        }
    }
}
