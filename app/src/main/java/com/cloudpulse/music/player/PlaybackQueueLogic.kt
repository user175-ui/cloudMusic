package com.cloudpulse.music.player

import com.cloudpulse.music.data.model.PlayMode
import kotlin.random.Random

const val MAX_CONSECUTIVE_PLAY_FAILURES = 5

/**
 * 构建基于 Fisher-Yates 算法的真随机洗牌索引序列；若当前索引有效则固定置首，确保切入随机播放后不会立刻重复或跳过当前曲目。
 */
fun buildShuffleOrder(
    size: Int,
    currentIndex: Int,
    random: Random = Random.Default
): List<Int> {
    if (size <= 0) return emptyList()
    val hasValidCurrent = currentIndex in 0 until size
    val pool = MutableList(if (hasValidCurrent) size - 1 else size) { 0 }
    var cursor = 0
    for (idx in 0 until size) {
        if (!hasValidCurrent || idx != currentIndex) {
            pool[cursor++] = idx
        }
    }
    for (i in pool.lastIndex downTo 1) {
        val j = random.nextInt(i + 1)
        val tmp = pool[i]
        pool[i] = pool[j]
        pool[j] = tmp
    }
    return if (hasValidCurrent) listOf(currentIndex) + pool else pool
}

/**
 * 按当前播放模式与洗牌索引表计算下一曲下标。
 */
fun computeNextIndex(
    queueSize: Int,
    currentIndex: Int,
    playMode: PlayMode,
    shuffleOrder: List<Int>
): Int {
    if (queueSize <= 0) return -1
    if (playMode == PlayMode.SHUFFLE && shuffleOrder.size == queueSize) {
        val pos = shuffleOrder.indexOf(currentIndex)
        return if (pos >= 0) shuffleOrder[(pos + 1) % queueSize] else shuffleOrder.first()
    }
    val safeCurrent = if (currentIndex in 0 until queueSize) currentIndex else -1
    return (safeCurrent + 1) % queueSize
}

/**
 * 按当前播放模式与洗牌索引表计算上一曲下标。
 */
fun computePrevIndex(
    queueSize: Int,
    currentIndex: Int,
    playMode: PlayMode,
    shuffleOrder: List<Int>
): Int {
    if (queueSize <= 0) return -1
    if (playMode == PlayMode.SHUFFLE && shuffleOrder.size == queueSize) {
        val pos = shuffleOrder.indexOf(currentIndex)
        return if (pos >= 0) shuffleOrder[(pos - 1 + queueSize) % queueSize] else shuffleOrder.last()
    }
    val safeCurrent = if (currentIndex in 0 until queueSize) currentIndex else 0
    return (safeCurrent - 1 + queueSize) % queueSize
}

/**
 * 连续切歌失败是否应终止自动跳过（单曲队列或达到上限即停）。
 */
fun shouldStopAutoSkip(
    consecutiveFailures: Int,
    queueSize: Int,
    maxFailures: Int = MAX_CONSECUTIVE_PLAY_FAILURES
): Boolean = queueSize <= 1 || consecutiveFailures >= minOf(queueSize, maxFailures)
