package com.cloudpulse.music.player

import com.cloudpulse.music.data.model.PlayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaybackQueueLogicTest {

    @Test
    fun buildShuffleOrder_putsCurrentFirstAndCoversAllIndicesOnce() {
        val order = buildShuffleOrder(size = 8, currentIndex = 3, random = Random(42))
        assertEquals(8, order.size)
        assertEquals(3, order.first())
        assertEquals((0 until 8).toSet(), order.toSet())
    }

    @Test
    fun computeNextAndPrev_roundTripThroughShuffleOrder() {
        val order = buildShuffleOrder(size = 6, currentIndex = 2, random = Random(7))
        val visited = mutableListOf(order.first())
        var cursor = order.first()
        repeat(5) {
            cursor = computeNextIndex(6, cursor, PlayMode.SHUFFLE, order)
            visited.add(cursor)
        }
        assertEquals(order, visited)
        assertEquals(order.first(), computeNextIndex(6, cursor, PlayMode.SHUFFLE, order))

        val prevFromSecond = computePrevIndex(6, order[1], PlayMode.SHUFFLE, order)
        assertEquals(order[0], prevFromSecond)
        val prevFromFirst = computePrevIndex(6, order[0], PlayMode.SHUFFLE, order)
        assertEquals(order.last(), prevFromFirst)
    }

    @Test
    fun computeNextAndPrev_wrapsAroundInLoopMode() {
        assertEquals(0, computeNextIndex(4, 3, PlayMode.LOOP, emptyList()))
        assertEquals(3, computePrevIndex(4, 0, PlayMode.LOOP, emptyList()))
        assertEquals(-1, computeNextIndex(0, -1, PlayMode.LOOP, emptyList()))
    }

    @Test
    fun shouldStopAutoSkip_capsFailuresAtFiveOrQueueSize() {
        assertTrue(shouldStopAutoSkip(consecutiveFailures = 1, queueSize = 1))
        assertFalse(shouldStopAutoSkip(consecutiveFailures = 2, queueSize = 3))
        assertTrue(shouldStopAutoSkip(consecutiveFailures = 3, queueSize = 3))
        assertFalse(shouldStopAutoSkip(consecutiveFailures = 4, queueSize = 50))
        assertTrue(shouldStopAutoSkip(consecutiveFailures = 5, queueSize = 50))
    }
}
