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

    @Test
    fun `mergePayloads merges manual fallback mappings and respects tombstones`() {
        val local = GistSyncPayload(
            fallbackMappings = listOf(
                SyncedFallbackMapping(
                    trackId = 100L,
                    externalId = "BV1LOCAL",
                    matchedTitle = "本地手动选源",
                    isManual = true,
                    updatedAt = 2000L
                ),
                SyncedFallbackMapping(
                    trackId = 200L,
                    externalId = "BV1OLD",
                    matchedTitle = "即将被重置",
                    isManual = true,
                    updatedAt = 1000L
                )
            )
        )
        val remote = GistSyncPayload(
            fallbackMappings = listOf(
                SyncedFallbackMapping(
                    trackId = 100L,
                    externalId = "BV1REMOTE_AUTO",
                    matchedTitle = "云端自动匹配",
                    isManual = false,
                    updatedAt = 5000L
                ),
                SyncedFallbackMapping(
                    trackId = 300L,
                    externalId = "BV1NEW",
                    matchedTitle = "另一台设备选的源",
                    isManual = true,
                    updatedAt = 3000L
                )
            ),
            deletedFallbackTrackIds = mapOf(200L to 4000L)
        )

        val merged = GitHubGistSyncManager.mergePayloads(local, remote, nowMs = 6000L)
        val byTrack = merged.fallbackMappings.associateBy { it.trackId }
        // 100L 本地手动绑定优先于云端自动匹配
        assertEquals("BV1LOCAL", byTrack[100L]?.externalId)
        // 200L 删除墓碑 (4000) 晚于更新时间 (1000)，应当移除
        assertFalse(byTrack.containsKey(200L))
        // 300L 来自另一台设备的手动绑定应当保留
        assertEquals("BV1NEW", byTrack[300L]?.externalId)
    }

    @Test
    fun `mergePayloads syncs blocked sources and drops mappings pointing to blocked bvid`() {
        val local = GistSyncPayload(
            fallbackMappings = listOf(
                SyncedFallbackMapping(
                    trackId = 500L,
                    externalId = "BV1BAD",
                    matchedTitle = "不想要的版本",
                    isManual = true,
                    updatedAt = 2000L
                )
            ),
            deletedBlockedExternalIds = mapOf("BV1UNBLOCK" to 5000L)
        )
        val remote = GistSyncPayload(
            blockedFallbackSources = listOf(
                SyncedBlockedFallbackSource(
                    externalId = "BV1BAD",
                    trackId = 500L,
                    title = "不想要的版本",
                    blockedAt = 3000L
                ),
                SyncedBlockedFallbackSource(
                    externalId = "BV1UNBLOCK",
                    trackId = 501L,
                    title = "已恢复版本",
                    blockedAt = 2000L
                )
            )
        )

        val merged = GitHubGistSyncManager.mergePayloads(local, remote, nowMs = 6000L)
        val blockedIds = merged.blockedFallbackSources.map { it.externalId }.toSet()
        assertTrue(blockedIds.contains("BV1BAD"))
        assertFalse(blockedIds.contains("BV1UNBLOCK"))
        // 指向被屏蔽 BV1BAD 的换源映射应当自动剔除
        assertTrue(merged.fallbackMappings.none { it.externalId == "BV1BAD" })
    }
}
