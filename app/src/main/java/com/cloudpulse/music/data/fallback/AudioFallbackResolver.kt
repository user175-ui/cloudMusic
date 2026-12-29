package com.cloudpulse.music.data.fallback

import com.cloudpulse.music.data.local.BlockedFallbackSourceEntity
import com.cloudpulse.music.data.local.FallbackMappingEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.TrackUrlInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * 客户端无感备用音源调度器：
 * 1. 优先复用 Room 记忆的 (trackId / 同歌签名 -> bvid/cid) 映射与 45 分钟内存直链缓存；
 * 2. 自动与手动搜索均过滤用户已屏蔽的 B站音源（bvid）；
 * 3. 为播放页「换源弹窗」提供候选检索、手动绑定、一键屏蔽/恢复与清除重置能力。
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

        /**
         * 生成曲目规范化签名（完整歌名 + 主歌手），保留括号内 Live/伴奏/Remix 等版本差异词，
         * 用于同歌不同网易云 trackId 场景复用用户手动选定的 B站播放源。
         */
        fun buildTrackSignature(track: Track): String {
            val normTitle = OriginalTrackMatcher.normalizeText(track.title)
            if (normTitle.isBlank()) return ""
            val primaryArtist = track.artists.firstOrNull()?.name?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: track.artist.split("/", "、", ",").firstOrNull()?.trim().orEmpty()
            val normArtist = OriginalTrackMatcher.normalizeText(primaryArtist)
            return if (normArtist.isNotEmpty()) "$normTitle|$normArtist" else normTitle
        }
    }

    private val streamCache = ConcurrentHashMap<String, CachedStream>()

    suspend fun resolveFallback(track: Track, forceRefresh: Boolean = false): TrackUrlInfo? {
        val blockedIds = dao.getAllBlockedExternalIds().toHashSet()
        val signature = buildTrackSignature(track)

        // 1. 优先查 Room 已有映射（先精确查 trackId，再按同歌签名兜底查手动绑定）
        val existing = findUsableMapping(track, signature, blockedIds)
        if (existing != null && existing.provider == AudioSourceProvider.BILIBILI.name) {
            val resolved = fetchStreamWithCidRecovery(existing.externalId, existing.cid, forceRefresh)
            if (resolved != null) {
                val (resolvedCid, stream) = resolved
                val needPersist = existing.trackId != track.id ||
                    existing.cid != resolvedCid ||
                    (signature.isNotEmpty() && existing.trackSignature != signature)
                if (needPersist) {
                    dao.upsertFallbackMapping(
                        existing.copy(
                            trackId = track.id,
                            cid = resolvedCid,
                            trackSignature = signature.ifEmpty { existing.trackSignature },
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                return toTrackUrlInfo(
                    stream = stream,
                    bvid = existing.externalId,
                    matchedTitle = existing.matchedTitle
                )
            }
            // 若旧自动映射已失效（视频下架等），自动重新搜索；手动绑定则不擅自覆盖
            if (existing.isManual) return null
        }

        // 2. 搜索 B 站，过滤掉已屏蔽视频，按原唱打分选取最佳候选
        val keyword = buildSearchKeyword(track)
        val rawCandidates = bilibiliClient.searchCandidates(keyword)
            .filterNot { it.externalId in blockedIds }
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
                updatedAt = System.currentTimeMillis(),
                trackSignature = signature
            )
        )

        return toTrackUrlInfo(
            stream = stream,
            bvid = best.externalId,
            matchedTitle = best.title
        )
    }

    suspend fun searchCandidates(track: Track): List<FallbackCandidate> {
        val blockedIds = dao.getAllBlockedExternalIds().toHashSet()
        val keyword = buildSearchKeyword(track)
        val raw = bilibiliClient.searchCandidates(keyword)
            .filterNot { it.externalId in blockedIds }
        return OriginalTrackMatcher.rankCandidates(track, raw).take(MANUAL_CANDIDATE_LIMIT)
    }

    suspend fun bindManualCandidate(track: Track, candidate: FallbackCandidate): TrackUrlInfo? {
        val cid = if (candidate.cid > 0L) {
            candidate.cid
        } else {
            bilibiliClient.fetchPrimaryCid(candidate.externalId)
        }
        if (cid <= 0L) return null
        val stream = fetchStreamWithCache(candidate.externalId, cid, forceRefresh = true) ?: return null

        // 若该视频之前被屏蔽过，用户主动点选时自动解除屏蔽
        dao.deleteBlockedFallbackSource(candidate.externalId)

        dao.upsertFallbackMapping(
            FallbackMappingEntity(
                trackId = track.id,
                provider = AudioSourceProvider.BILIBILI.name,
                externalId = candidate.externalId,
                cid = cid,
                matchedTitle = candidate.title,
                matchedAuthor = candidate.author,
                durationMs = candidate.durationMs,
                isManual = true,
                updatedAt = System.currentTimeMillis(),
                trackSignature = buildTrackSignature(track)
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
            removeCachedStreamsForBvid(existing.externalId)
        }
        dao.deleteFallbackMapping(trackId)
    }

    /**
     * 屏蔽不想要的 B站播放源；若当前曲目映射恰好绑定了该视频，一并清除并返回 true。
     */
    suspend fun blockCandidate(track: Track, candidate: FallbackCandidate): Boolean {
        val bvid = candidate.externalId.trim()
        if (bvid.isEmpty()) return false
        val signature = buildTrackSignature(track)
        dao.upsertBlockedFallbackSource(
            BlockedFallbackSourceEntity(
                externalId = bvid,
                trackId = track.id,
                trackSignature = signature,
                title = candidate.title,
                author = candidate.author,
                blockedAt = System.currentTimeMillis()
            )
        )
        removeCachedStreamsForBvid(bvid)

        val existing = dao.getFallbackMapping(track.id)
        if (existing != null && existing.externalId == bvid) {
            dao.deleteFallbackMapping(track.id)
            return true
        }
        return false
    }

    suspend fun unblockSource(externalId: String) {
        val bvid = externalId.trim()
        if (bvid.isNotEmpty()) {
            dao.deleteBlockedFallbackSource(bvid)
        }
    }

    suspend fun getBlockedSourcesForTrack(track: Track): List<BlockedFallbackSourceEntity> =
        dao.getBlockedFallbackSourcesForTrack(track.id, buildTrackSignature(track))

    suspend fun getSavedMapping(track: Track): FallbackMappingEntity? {
        val blockedIds = dao.getAllBlockedExternalIds().toHashSet()
        return findUsableMapping(track, buildTrackSignature(track), blockedIds)
    }

    suspend fun getSavedMapping(trackId: Long): FallbackMappingEntity? {
        val existing = dao.getFallbackMapping(trackId) ?: return null
        val blockedIds = dao.getAllBlockedExternalIds().toHashSet()
        return existing.takeIf { it.externalId !in blockedIds }
    }

    private suspend fun findUsableMapping(
        track: Track,
        signature: String,
        blockedIds: Set<String>
    ): FallbackMappingEntity? {
        val direct = dao.getFallbackMapping(track.id)
        if (direct != null && direct.externalId !in blockedIds) {
            return direct
        }
        if (signature.isNotEmpty()) {
            val bySignature = dao.getManualFallbackMappingBySignature(signature)
            if (bySignature != null && bySignature.externalId !in blockedIds) {
                return bySignature
            }
        }
        return null
    }

    /**
     * 拉取 B站音频流并在旧 cid 失效时自动刷新最新 cid 重试一次。
     */
    private suspend fun fetchStreamWithCidRecovery(
        bvid: String,
        cachedCid: Long,
        forceRefresh: Boolean
    ): Pair<Long, BilibiliAudioStream>? {
        if (cachedCid > 0L) {
            val stream = fetchStreamWithCache(bvid, cachedCid, forceRefresh)
            if (stream != null) return cachedCid to stream
        }
        val freshCid = bilibiliClient.fetchPrimaryCid(bvid)
        if (freshCid <= 0L) return null
        // 若 freshCid 与旧 cid 相同且刚才已经 forceRefresh 失败，避免无意义重复请求
        if (freshCid == cachedCid && forceRefresh) return null
        val stream = fetchStreamWithCache(bvid, freshCid, forceRefresh = true) ?: return null
        return freshCid to stream
    }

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

    private fun removeCachedStreamsForBvid(bvid: String) {
        val prefix = "${bvid}_"
        streamCache.keys.removeIf { it.startsWith(prefix) }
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
