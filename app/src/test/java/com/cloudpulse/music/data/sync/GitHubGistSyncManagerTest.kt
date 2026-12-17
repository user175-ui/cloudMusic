package com.cloudpulse.music.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubGistSyncManagerTest {

    private fun like(id: Long, title: String, likedAt: Long) = SyncedLocalLikedTrack(
        trackId = id,
        title = title,
        artist = "歌手",
        likedAt = likedAt
    )

    @Test
    fun `mergePayloads unions local and remote likes without data loss`() {
        val local = GistSyncPayload(
            localLikedTracks = listOf(like(1L, "你不知道的事", 1000L))
        )
        val remote = GistSyncPayload(
            localLikedTracks = listOf(like(2L, "晴天", 2000L))
        )

        val merged = GitHubGistSyncManager.mergePayloads(local, remote, nowMs = 3000L)
        assertEquals(listOf(2L, 1L), merged.localLikedTracks.map { it.trackId })
    }

    @Test
    fun `mergePayloads respects newer deletion tombstone and allows later re-like`() {
        val local = GistSyncPayload(
            localLikedTracks = listOf(like(10L, "重新收藏", 5000L)),
            deletedLocalLikedIds = mapOf(20L to 4000L)
        )
        val remote = GistSyncPayload(
            localLikedTracks = listOf(
                like(10L, "旧收藏", 1000L),
                like(20L, "云端未删", 2000L)
            ),
            deletedLocalLikedIds = mapOf(10L to 3000L)
        )

        val merged = GitHubGistSyncManager.mergePayloads(local, remote, nowMs = 6000L)
        val ids = merged.localLikedTracks.map { it.trackId }.toSet()
        // 20L 的删除墓碑 (4000) 晚于云端收藏 (2000)，应当移除
        assertFalse(ids.contains(20L))
        // 10L 重新收藏 (5000) 晚于旧墓碑 (3000)，应当保留并清除旧墓碑
        assertTrue(ids.contains(10L))
        assertFalse(merged.deletedLocalLikedIds.containsKey(10L))
        assertEquals(4000L, merged.deletedLocalLikedIds[20L])
    }
}
