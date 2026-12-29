package com.cloudpulse.music.data.fallback

import com.cloudpulse.music.data.local.BlockedFallbackSourceEntity
import com.cloudpulse.music.data.local.DailyListenStatEntity
import com.cloudpulse.music.data.local.DownloadedTrackEntity
import com.cloudpulse.music.data.local.FallbackMappingEntity
import com.cloudpulse.music.data.local.LocalLikedTrackEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.local.RecentPlayEntity
import com.cloudpulse.music.data.local.SearchHistoryEntity
import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFallbackResolverTest {

    private class FakeMusicDao : MusicDao {
        val mappings = LinkedHashMap<Long, FallbackMappingEntity>()
        val blocked = LinkedHashMap<String, BlockedFallbackSourceEntity>()

        override fun observeRecentPlays(): Flow<List<RecentPlayEntity>> = emptyFlow()
        override suspend fun getAllRecentPlays(limit: Int): List<RecentPlayEntity> = emptyList()
        override suspend fun getRecentPlay(id: Long): RecentPlayEntity? = null
        override suspend fun upsertRecentPlay(entity: RecentPlayEntity) {}
        override suspend fun upsertRecentPlays(entities: List<RecentPlayEntity>) {}
        override suspend fun trimRecentPlaysToLimit(limit: Int) {}
        override fun observeDayListenSeconds(dayKey: String): Flow<Long?> = emptyFlow()
        override fun observeTotalListenSeconds(): Flow<Long> = emptyFlow()
        override suspend fun getDayListenSeconds(dayKey: String): Long? = null
        override suspend fun upsertDayListenStat(entity: DailyListenStatEntity) {}
        override fun observeDownloads(): Flow<List<DownloadedTrackEntity>> = emptyFlow()
        override suspend fun getDownload(trackId: Long): DownloadedTrackEntity? = null
        override suspend fun upsertDownload(entity: DownloadedTrackEntity) {}
        override suspend fun deleteDownload(trackId: Long) {}
        override fun observeSearchHistory(): Flow<List<String>> = emptyFlow()
        override suspend fun upsertSearchHistory(entity: SearchHistoryEntity) {}
        override suspend fun clearSearchHistory() {}

        override suspend fun getAllFallbackMappings(): List<FallbackMappingEntity> =
            mappings.values.sortedByDescending { it.updatedAt }

        override suspend fun getFallbackMapping(trackId: Long): FallbackMappingEntity? = mappings[trackId]

        override suspend fun getManualFallbackMappingBySignature(signature: String): FallbackMappingEntity? =
            mappings.values
                .filter { it.isManual && it.trackSignature == signature }
                .maxByOrNull { it.updatedAt }

        override suspend fun upsertFallbackMapping(entity: FallbackMappingEntity) {
            mappings[entity.trackId] = entity
        }

        override suspend fun upsertFallbackMappings(entities: List<FallbackMappingEntity>) {
            entities.forEach { mappings[it.trackId] = it }
        }

        override suspend fun deleteFallbackMapping(trackId: Long) {
            mappings.remove(trackId)
        }

        override suspend fun getAllBlockedFallbackSources(): List<BlockedFallbackSourceEntity> =
            blocked.values.sortedByDescending { it.blockedAt }

        override suspend fun getAllBlockedExternalIds(): List<String> = blocked.keys.toList()

        override suspend fun getBlockedFallbackSourcesForTrack(
            trackId: Long,
            signature: String
        ): List<BlockedFallbackSourceEntity> = blocked.values
            .filter { it.trackId == trackId || (signature.isNotEmpty() && it.trackSignature == signature) }
            .sortedByDescending { it.blockedAt }

        override suspend fun upsertBlockedFallbackSource(entity: BlockedFallbackSourceEntity) {
            blocked[entity.externalId] = entity
        }

        override suspend fun upsertBlockedFallbackSources(entities: List<BlockedFallbackSourceEntity>) {
            entities.forEach { blocked[it.externalId] = it }
        }

        override suspend fun deleteBlockedFallbackSource(externalId: String) {
            blocked.remove(externalId)
        }

        override suspend fun getAllLocalLikedTracks(): List<LocalLikedTrackEntity> = emptyList()
        override suspend fun getAllLocalLikedIds(): List<Long> = emptyList()
        override suspend fun getLocalLikedTrack(trackId: Long): LocalLikedTrackEntity? = null
        override suspend fun upsertLocalLikedTrack(entity: LocalLikedTrackEntity) {}
        override suspend fun upsertLocalLikedTracks(entities: List<LocalLikedTrackEntity>) {}
        override suspend fun deleteLocalLikedTrack(trackId: Long) {}
    }

    private fun buildStubClient(
        searchItemsJson: String,
        cidByBvid: Map<String, Long>,
        validCidByBvid: Map<String, Long> = cidByBvid
    ): Pair<BilibiliAudioClient, MutableList<String>> {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url
                requests.add(url.encodedPath)
                val body = when (url.encodedPath) {
                    "/x/frontend/finger/spi" -> """{"code":0,"data":{"b_3":"stub3","b_4":"stub4"}}"""
                    "/x/web-interface/search/type" -> """{"code":0,"data":{"result":[$searchItemsJson]}}"""
                    "/x/player/pagelist" -> {
                        val bvid = url.queryParameter("bvid").orEmpty()
                        val cid = cidByBvid[bvid] ?: 0L
                        """{"code":0,"data":[{"cid":$cid}]}"""
                    }
                    "/x/player/playurl" -> {
                        val bvid = url.queryParameter("bvid").orEmpty()
                        val cid = url.queryParameter("cid")?.toLongOrNull() ?: 0L
                        if (validCidByBvid[bvid] == cid && cid > 0L) {
                            """{"code":0,"data":{"dash":{"audio":[{"id":30280,"bandwidth":192000,"baseUrl":"https://cdn.bilivideo.com/$bvid/$cid.m4s"}]}}}"""
                        } else {
                            """{"code":-404,"message":"not found"}"""
                        }
                    }
                    else -> """{"code":-1}"""
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return BilibiliAudioClient(client) to requests
    }

    private val sunnyTrackA = Track(
        id = 1001L,
        title = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        coverUrl = "",
        durationMs = 269_000L
    )

    private val sunnyTrackDuplicateId = sunnyTrackA.copy(id = 9001L)

    private val sunnyTrackLive = sunnyTrackA.copy(id = 9002L, title = "晴天 (Live)")

    @Test
    fun `manual selection is remembered across same trackId and duplicate trackId but not live variant`() = runTest {
        val dao = FakeMusicDao()
        val (client, requests) = buildStubClient(
            searchItemsJson = "",
            cidByBvid = mapOf("BV1CHOSEN" to 888L)
        )
        val resolver = AudioFallbackResolver(client, dao)

        val chosen = FallbackCandidate(
            provider = AudioSourceProvider.BILIBILI,
            externalId = "BV1CHOSEN",
            title = "周杰伦 - 晴天 Hi-Res 无损原唱",
            author = "官方音频",
            durationMs = 269_000L
        )
        val bound = resolver.bindManualCandidate(sunnyTrackA, chosen)
        assertNotNull(bound)
        assertEquals("BV1CHOSEN", bound?.externalId)

        // 下次播放同 trackId，直接命中已记住的源，不再发起 B站搜索
        requests.clear()
        val replay = resolver.resolveFallback(sunnyTrackA)
        assertEquals("BV1CHOSEN", replay?.externalId)
        assertTrue(requests.none { it.contains("search/type") })

        // 同歌不同网易云 trackId，通过 trackSignature 复用手动选源并补写当前 trackId 映射
        val replayDup = resolver.resolveFallback(sunnyTrackDuplicateId)
        assertEquals("BV1CHOSEN", replayDup?.externalId)
        assertEquals("BV1CHOSEN", dao.getFallbackMapping(sunnyTrackDuplicateId.id)?.externalId)

        // 不同版本（Live）签名不同，不会误复用录音室手动源
        assertNull(resolver.getSavedMapping(sunnyTrackLive))
    }

    @Test
    fun `stale cid refreshes automatically and persists updated cid`() = runTest {
        val dao = FakeMusicDao()
        dao.upsertFallbackMapping(
            FallbackMappingEntity(
                trackId = sunnyTrackA.id,
                provider = AudioSourceProvider.BILIBILI.name,
                externalId = "BV1REFRESH",
                cid = 111L, // 旧 cid 已失效
                matchedTitle = "晴天 原唱",
                matchedAuthor = "UP",
                durationMs = 269_000L,
                isManual = true,
                updatedAt = 1000L,
                trackSignature = AudioFallbackResolver.buildTrackSignature(sunnyTrackA)
            )
        )
        val (client, _) = buildStubClient(
            searchItemsJson = "",
            cidByBvid = mapOf("BV1REFRESH" to 222L),
            validCidByBvid = mapOf("BV1REFRESH" to 222L)
        )
        val resolver = AudioFallbackResolver(client, dao)

        val resolved = resolver.resolveFallback(sunnyTrackA)
        assertNotNull(resolved)
        assertEquals("https://cdn.bilivideo.com/BV1REFRESH/222.m4s", resolved?.url)
        assertEquals(222L, dao.getFallbackMapping(sunnyTrackA.id)?.cid)
    }

    @Test
    fun `blocking unwanted bilibili source filters search and auto-switches to next best candidate`() = runTest {
        val dao = FakeMusicDao()
        val searchJson = """
            {"bvid":"BV1BAD","title":"周杰伦 晴天 原唱 无损","author":"A","duration":"04:29","play":500000},
            {"bvid":"BV1GOOD","title":"周杰伦 晴天 原唱","author":"B","duration":"04:29","play":100000}
        """.trimIndent()
        val (client, _) = buildStubClient(
            searchItemsJson = searchJson,
            cidByBvid = mapOf("BV1BAD" to 101L, "BV1GOOD" to 202L)
        )
        val resolver = AudioFallbackResolver(client, dao)

        // 首次自动匹配会选中分数更高的 BV1BAD
        val first = resolver.resolveFallback(sunnyTrackA)
        assertEquals("BV1BAD", first?.externalId)

        // 用户屏蔽 BV1BAD 后，当前映射被清除，再次解析自动改选 BV1GOOD，且候选搜索不再包含 BV1BAD
        val cleared = resolver.blockCandidate(
            sunnyTrackA,
            FallbackCandidate(
                provider = AudioSourceProvider.BILIBILI,
                externalId = "BV1BAD",
                title = "周杰伦 晴天 原唱 无损",
                author = "A",
                durationMs = 269_000L
            )
        )
        assertTrue(cleared)
        assertNull(dao.getFallbackMapping(sunnyTrackA.id))

        val candidatesAfterBlock = resolver.searchCandidates(sunnyTrackA)
        assertEquals(listOf("BV1GOOD"), candidatesAfterBlock.map { it.externalId })

        val second = resolver.resolveFallback(sunnyTrackA)
        assertEquals("BV1GOOD", second?.externalId)

        // 解除屏蔽后 BV1BAD 重新出现在候选列表
        resolver.unblockSource("BV1BAD")
        val candidatesAfterUnblock = resolver.searchCandidates(sunnyTrackA)
        assertTrue(candidatesAfterUnblock.any { it.externalId == "BV1BAD" })
    }
}
