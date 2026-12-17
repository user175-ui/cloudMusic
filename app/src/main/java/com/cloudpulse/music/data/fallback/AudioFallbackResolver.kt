package com.cloudpulse.music.data.fallback

import com.cloudpulse.music.data.local.FallbackMappingEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.TrackUrlInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * 客户端无感备用音源调度器：
 * 1. 优先复用 Room 记忆的 (trackId -> bvid/cid) 映射与 45 分钟内存直链缓存；
 * 2. 未命中时直连 B站搜索并交由 OriginalTrackMatcher 原唱打分过滤；
 * 3. 为播放页「换源弹窗」提供候选检索、手动绑定与清除重置能力。
 */
class AudioFallbackResolver(
    private val bilibiliClient: BilibiliAudioClient,
    private val dao: MusicDao
) {
    private data class CachedStream(
        val stream: BilibiliAudioStream,
        val fetchedAtMs: Long
    )

    companion object {
        private const val STREAM_CACHE_TTL_MS = 45L * 60L * 1000L
        private const val MANUAL_CANDIDATE_LIMIT = 12
    }

    private val streamCache = ConcurrentHashMap<String, CachedStream>()

    suspend fun resolveFallback(track: Track, forceRefresh: Boolean = false): TrackUrlInfo? {
        // 1. 优先查 Room 已有映射
        val existing = dao.getFallbackMapping(track.id)
        if (existing != null && existing.provider == AudioSourceProvider.BILIBILI.name) {
            val cid = if (existing.cid > 0L) existing.cid else bilibiliClient.fetchPrimaryCid(existing.externalId)
            if (cid > 0L) {
                val stream = fetchStreamWithCache(existing.externalId, cid, forceRefresh)
                if (stream != null) {
                    if (existing.cid != cid) {
                        dao.upsertFallbackMapping(existing.copy(cid = cid, updatedAt = System.currentTimeMillis()))
                    }
                    return toTrackUrlInfo(
                        stream = stream,
                        bvid = existing.externalId,
                        matchedTitle = existing.matchedTitle
                    )
                }
            }
            // 若旧自动映射已失效（视频下架等），自动重新搜索；手动绑定则不擅自覆盖
            if (existing.isManual) return null
        }

        // 2. 搜索 B 站并按原唱打分选取最佳候选
        val keyword = buildSearchKeyword(track)
        val rawCandidates = bilibiliClient.searchCandidates(keyword)
        val best = OriginalTrackMatcher.pickBest(track, rawCandidates) ?: return null
        val cid = bilibiliClient.fetchPrimaryCid(best.externalId)
        if (cid <= 0L) return null
        val stream = fetchStreamWithCache(best.externalId, cid, forceRefresh = true) ?: return null

        dao.upsertFallbackMapping(
            FallbackMappingEntity(
                trackId = track.id,
                provider = AudioSourceProvider.BILIBILI.name,
                externalId = best.externalId,
                cid = cid,
                matchedTitle = best.title,
                matchedAuthor = best.author,
                durationMs = best.durationMs,
                isManual = false,
                updatedAt = System.currentTimeMillis()
            )
        )

        return toTrackUrlInfo(
            stream = stream,
            bvid = best.externalId,
            matchedTitle = best.title
        )
    }

    suspend fun searchCandidates(track: Track): List<FallbackCandidate> {
        val keyword = buildSearchKeyword(track)
        val raw = bilibiliClient.searchCandidates(keyword)
        return OriginalTrackMatcher.rankCandidates(track, raw).take(MANUAL_CANDIDATE_LIMIT)
    }

    suspend fun bindManualCandidate(trackId: Long, candidate: FallbackCandidate): TrackUrlInfo? {
        val cid = if (candidate.cid > 0L) {
            candidate.cid
        } else {
            bilibiliClient.fetchPrimaryCid(candidate.externalId)
        }
        if (cid <= 0L) return null
        val stream = fetchStreamWithCache(candidate.externalId, cid, forceRefresh = true) ?: return null

        dao.upsertFallbackMapping(
            FallbackMappingEntity(
                trackId = trackId,
                provider = AudioSourceProvider.BILIBILI.name,
                externalId = candidate.externalId,
                cid = cid,
                matchedTitle = candidate.title,
                matchedAuthor = candidate.author,
                durationMs = candidate.durationMs,
                isManual = true,
                updatedAt = System.currentTimeMillis()
            )
        )

        return toTrackUrlInfo(
            stream = stream,
            bvid = candidate.externalId,
            matchedTitle = candidate.title
        )
    }

    suspend fun clearMapping(trackId: Long) {
        val existing = dao.getFallbackMapping(trackId)
        if (existing != null) {
            streamCache.remove(streamKey(existing.externalId, existing.cid))
        }
        dao.deleteFallbackMapping(trackId)
    }

    suspend fun getSavedMapping(trackId: Long): FallbackMappingEntity? = dao.getFallbackMapping(trackId)

    private suspend fun fetchStreamWithCache(
        bvid: String,
        cid: Long,
        forceRefresh: Boolean
    ): BilibiliAudioStream? {
        val key = streamKey(bvid, cid)
        if (!forceRefresh) {
            val cached = streamCache[key]
            if (cached != null && (System.currentTimeMillis() - cached.fetchedAtMs) < STREAM_CACHE_TTL_MS) {
                return cached.stream
            }
        }
        val fresh = bilibiliClient.fetchAudioStream(bvid, cid) ?: return null
        streamCache[key] = CachedStream(fresh, System.currentTimeMillis())
        return fresh
    }

    private fun buildSearchKeyword(track: Track): String {
        val coreTitle = OriginalTrackMatcher.extractCoreTitle(track.title)
        val primaryArtist = track.artists.firstOrNull()?.name?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: track.artist.split("/", "、", ",").firstOrNull()?.trim().orEmpty()
        return listOf(coreTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun streamKey(bvid: String, cid: Long): String = "${bvid}_$cid"

    private fun toTrackUrlInfo(
        stream: BilibiliAudioStream,
        bvid: String,
        matchedTitle: String
    ): TrackUrlInfo = TrackUrlInfo(
        url = stream.url,
        isTrial = false,
        br = stream.bitrateBps,
        level = "bilibili_${stream.qualityId}",
        provider = AudioSourceProvider.BILIBILI,
        sourceLabel = AudioSourceProvider.BILIBILI.shortLabel,
        matchedTitle = matchedTitle,
        externalId = bvid
    )
}
