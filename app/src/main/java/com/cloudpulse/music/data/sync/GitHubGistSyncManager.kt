package com.cloudpulse.music.data.sync

import com.cloudpulse.music.data.local.BlockedFallbackSourceEntity
import com.cloudpulse.music.data.local.FallbackMappingEntity
import com.cloudpulse.music.data.local.LocalLikedTrackEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.local.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class SyncedLocalLikedTrack(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val fee: Int = 0,
    val likedAt: Long = 0L
) {
    fun toEntity() = LocalLikedTrackEntity(
        trackId = trackId,
        title = title,
        artist = artist,
        album = album,
        coverUrl = coverUrl,
        durationMs = durationMs,
        fee = fee,
        likedAt = likedAt
    )

    companion object {
        fun fromEntity(e: LocalLikedTrackEntity) = SyncedLocalLikedTrack(
            trackId = e.trackId,
            title = e.title,
            artist = e.artist,
            album = e.album,
            coverUrl = e.coverUrl,
            durationMs = e.durationMs,
            fee = e.fee,
            likedAt = e.likedAt
        )
    }
}

@Serializable
data class SyncedFallbackMapping(
    val trackId: Long,
    val provider: String = "BILIBILI",
    val externalId: String,
    val cid: Long = 0L,
    val matchedTitle: String = "",
    val matchedAuthor: String = "",
    val durationMs: Long = 0L,
    val isManual: Boolean = true,
    val updatedAt: Long = 0L,
    val trackSignature: String = ""
) {
    fun toEntity() = FallbackMappingEntity(
        trackId = trackId,
        provider = provider,
        externalId = externalId,
        cid = cid,
        matchedTitle = matchedTitle,
        matchedAuthor = matchedAuthor,
        durationMs = durationMs,
        isManual = isManual,
        updatedAt = updatedAt,
        trackSignature = trackSignature
    )

    companion object {
        fun fromEntity(e: FallbackMappingEntity) = SyncedFallbackMapping(
            trackId = e.trackId,
            provider = e.provider,
            externalId = e.externalId,
            cid = e.cid,
            matchedTitle = e.matchedTitle,
            matchedAuthor = e.matchedAuthor,
            durationMs = e.durationMs,
            isManual = e.isManual,
            updatedAt = e.updatedAt,
            trackSignature = e.trackSignature
        )
    }
}

@Serializable
data class SyncedBlockedFallbackSource(
    val externalId: String,
    val trackId: Long = 0L,
    val trackSignature: String = "",
    val title: String = "",
    val author: String = "",
    val blockedAt: Long = 0L
) {
    fun toEntity() = BlockedFallbackSourceEntity(
        externalId = externalId,
        trackId = trackId,
        trackSignature = trackSignature,
        title = title,
        author = author,
        blockedAt = blockedAt
    )

    companion object {
        fun fromEntity(e: BlockedFallbackSourceEntity) = SyncedBlockedFallbackSource(
            externalId = e.externalId,
            trackId = e.trackId,
            trackSignature = e.trackSignature,
            title = e.title,
            author = e.author,
            blockedAt = e.blockedAt
        )
    }
}

@Serializable
data class GistSyncPayload(
    val version: Int = 2,
    val updatedAt: Long = 0L,
    val localLikedTracks: List<SyncedLocalLikedTrack> = emptyList(),
    val deletedLocalLikedIds: Map<Long, Long> = emptyMap(),
    val fallbackMappings: List<SyncedFallbackMapping> = emptyList(),
    val deletedFallbackTrackIds: Map<Long, Long> = emptyMap(),
    val blockedFallbackSources: List<SyncedBlockedFallbackSource> = emptyList(),
    val deletedBlockedExternalIds: Map<String, Long> = emptyMap()
)

data class GistSyncSummary(
    val gistId: String,
    val localLikedCount: Int,
    val syncedAtMs: Long,
    val fallbackMappingCount: Int = 0,
    val blockedSourceCount: Int = 0
)

/**
 * GitHub Gist 私有云同步管理器：
 * 负责将本机「本地红心（下架灰歌）」「手动 B站换源映射」与「已屏蔽 B站音源」无损双向同步到私有 Gist。
 */
class GitHubGistSyncManager(
    private val httpClient: OkHttpClient,
    private val dao: MusicDao,
    private val preferences: UserPreferences
) {
    private val syncMutex = Mutex()

    companion object {
        const val SYNC_FILE_NAME = "cloudmusic_sync.json"
        private const val GIST_DESCRIPTION = "cloudMusic 私有同步备份（本地红心、B站换源与屏蔽记录）"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            prettyPrint = true
            encodeDefaults = true
        }

        /**
         * 纯函数双向无损合并算法：
         * - 本地红心：合并两端删除墓碑（保留最新删除时间）；某首曲目若存在更新的删除墓碑（deletedAt > likedAt），则移除，否则保留较新一条；
         * - B站换源映射：按 trackId 合并，优先保留手动绑定（isManual = true），同级按 updatedAt 取较新。
         */
        fun mergePayloads(
            local: GistSyncPayload,
            remote: GistSyncPayload,
            nowMs: Long = System.currentTimeMillis()
        ): GistSyncPayload {
            val mergedDeleted = LinkedHashMap<Long, Long>()
            (local.deletedLocalLikedIds.keys + remote.deletedLocalLikedIds.keys).forEach { id ->
                val lTs = local.deletedLocalLikedIds[id] ?: 0L
                val rTs = remote.deletedLocalLikedIds[id] ?: 0L
                mergedDeleted[id] = maxOf(lTs, rTs)
            }

            val mergedLikesMap = LinkedHashMap<Long, SyncedLocalLikedTrack>()
            (local.localLikedTracks + remote.localLikedTracks).forEach { item ->
                val existing = mergedLikesMap[item.trackId]
                if (existing == null || item.likedAt >= existing.likedAt) {
                    mergedLikesMap[item.trackId] = item
                }
            }

            // 墓碑晚于收藏时间则视为已取消红心；反之若重新收藏时间晚于墓碑，则清除旧墓碑
            val finalLikes = mutableListOf<SyncedLocalLikedTrack>()
            mergedLikesMap.values.forEach { item ->
                val delTs = mergedDeleted[item.trackId]
                if (delTs != null && delTs > item.likedAt) {
                    // 已被取消，不收录
                } else {
                    if (delTs != null && item.likedAt >= delTs) {
                        mergedDeleted.remove(item.trackId)
                    }
                    finalLikes.add(item)
                }
            }
            finalLikes.sortByDescending { it.likedAt }

            // 2. 已屏蔽 B站音源合并（墓碑晚于屏蔽时间则解除，否则取较新记录）
            val mergedDeletedBlocked = LinkedHashMap<String, Long>()
            (local.deletedBlockedExternalIds.keys + remote.deletedBlockedExternalIds.keys).forEach { id ->
                val lTs = local.deletedBlockedExternalIds[id] ?: 0L
                val rTs = remote.deletedBlockedExternalIds[id] ?: 0L
                mergedDeletedBlocked[id] = maxOf(lTs, rTs)
            }

            val mergedBlockedMap = LinkedHashMap<String, SyncedBlockedFallbackSource>()
            (local.blockedFallbackSources + remote.blockedFallbackSources).forEach { item ->
                if (item.externalId.isBlank()) return@forEach
                val existing = mergedBlockedMap[item.externalId]
                if (existing == null || item.blockedAt >= existing.blockedAt) {
                    mergedBlockedMap[item.externalId] = item
                }
            }

            val finalBlocked = mutableListOf<SyncedBlockedFallbackSource>()
            mergedBlockedMap.values.forEach { item ->
                val delTs = mergedDeletedBlocked[item.externalId]
                if (delTs != null && delTs > item.blockedAt) {
                    // 已解除屏蔽
                } else {
                    if (delTs != null && item.blockedAt >= delTs) {
                        mergedDeletedBlocked.remove(item.externalId)
                    }
                    finalBlocked.add(item)
                }
            }
            finalBlocked.sortByDescending { it.blockedAt }
            val activeBlockedIds = finalBlocked.mapTo(HashSet()) { it.externalId }

            // 3. B站手动换源映射合并（墓碑晚于更新时间则清除；优先保留手动绑定，同级按 updatedAt 取较新）
            val mergedDeletedFallbacks = LinkedHashMap<Long, Long>()
            (local.deletedFallbackTrackIds.keys + remote.deletedFallbackTrackIds.keys).forEach { id ->
                val lTs = local.deletedFallbackTrackIds[id] ?: 0L
                val rTs = remote.deletedFallbackTrackIds[id] ?: 0L
                mergedDeletedFallbacks[id] = maxOf(lTs, rTs)
            }

            val mergedFallbacksMap = LinkedHashMap<Long, SyncedFallbackMapping>()
            (local.fallbackMappings + remote.fallbackMappings).forEach { item ->
                if (item.externalId.isBlank()) return@forEach
                val existing = mergedFallbacksMap[item.trackId]
                val shouldReplace = when {
                    existing == null -> true
                    item.isManual != existing.isManual -> item.isManual
                    else -> item.updatedAt >= existing.updatedAt
                }
                if (shouldReplace) {
                    mergedFallbacksMap[item.trackId] = item
                }
            }

            val finalFallbacks = mutableListOf<SyncedFallbackMapping>()
            mergedFallbacksMap.values.forEach { item ->
                val delTs = mergedDeletedFallbacks[item.trackId]
                if (item.externalId in activeBlockedIds || (delTs != null && delTs > item.updatedAt)) {
                    // 已被清除或目标视频已被屏蔽
                } else {
                    if (delTs != null && item.updatedAt >= delTs) {
                        mergedDeletedFallbacks.remove(item.trackId)
                    }
                    finalFallbacks.add(item)
                }
            }
            finalFallbacks.sortByDescending { it.updatedAt }

            return GistSyncPayload(
                version = 2,
                updatedAt = nowMs,
                localLikedTracks = finalLikes,
                deletedLocalLikedIds = mergedDeleted,
                fallbackMappings = finalFallbacks,
                deletedFallbackTrackIds = mergedDeletedFallbacks,
                blockedFallbackSources = finalBlocked,
                deletedBlockedExternalIds = mergedDeletedBlocked
            )
        }
    }

    /**
     * 执行一次完整的双向同步：拉取云端 -> 双向合并 -> 落盘本机 Room/DataStore -> 推送合并结果至私有 Gist。
     */
    suspend fun syncNow(): Result<GistSyncSummary> = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val config = preferences.gistSyncConfig.first()
            val token = config.token.trim()
            if (token.isBlank()) {
                return@withContext Result.failure(IllegalStateException("请先配置 GitHub Token"))
            }

            val localPayload = readLocalPayload()

            // 1. 定位或自动发现已有同步 Gist
            var gistId = config.gistId.trim()
            if (gistId.isBlank()) {
                val found = findExistingSyncGist(token)
                if (found.isFailure) {
                    return@withContext Result.failure(found.exceptionOrNull() ?: IllegalStateException("GitHub 连接失败"))
                }
                gistId = found.getOrNull().orEmpty()
            }

            // 2. 若尚无 Gist，直接创建新的私有 Gist
            if (gistId.isBlank()) {
                val contentStr = json.encodeToString(localPayload)
                val created = createSyncGist(token, contentStr)
                val newGistId = created.getOrElse { return@withContext Result.failure(it) }
                val now = System.currentTimeMillis()
                preferences.updateGistSyncState(newGistId, now)
                return@withContext Result.success(
                    GistSyncSummary(
                        gistId = newGistId,
                        localLikedCount = localPayload.localLikedTracks.size,
                        syncedAtMs = now,
                        fallbackMappingCount = localPayload.fallbackMappings.size,
                        blockedSourceCount = localPayload.blockedFallbackSources.size
                    )
                )
            }

            // 3. 拉取云端 JSON 并双向合并
            val remoteRes = fetchGistPayload(token, gistId)
            val remotePayload = remoteRes.getOrElse { return@withContext Result.failure(it) }
            val merged = mergePayloads(localPayload, remotePayload)

            // 4. 先推送云端，成功后落盘本机，保证两端一致
            val pushRes = updateGistContent(token, gistId, json.encodeToString(merged))
            if (pushRes.isFailure) {
                return@withContext Result.failure(pushRes.exceptionOrNull() ?: IllegalStateException("推送 Gist 失败"))
            }

            applyMergedToLocal(merged)
            val now = System.currentTimeMillis()
            preferences.updateGistSyncState(gistId, now)

            Result.success(
                GistSyncSummary(
                    gistId = gistId,
                    localLikedCount = merged.localLikedTracks.size,
                    syncedAtMs = now,
                    fallbackMappingCount = merged.fallbackMappings.size,
                    blockedSourceCount = merged.blockedFallbackSources.size
                )
            )
        }
    }

    private suspend fun readLocalPayload(): GistSyncPayload {
        val localLikes = dao.getAllLocalLikedTracks().map { SyncedLocalLikedTrack.fromEntity(it) }
        val deletedLikes = preferences.gistDeletedLocalLikes.first()
        val manualFallbacks = dao.getAllFallbackMappings()
            .filter { it.isManual }
            .map { SyncedFallbackMapping.fromEntity(it) }
        val deletedFallbacks = preferences.gistDeletedFallbacks.first()
        val blockedSources = dao.getAllBlockedFallbackSources()
            .map { SyncedBlockedFallbackSource.fromEntity(it) }
        val deletedBlocked = preferences.gistDeletedBlockedSources.first()
        return GistSyncPayload(
            version = 2,
            updatedAt = System.currentTimeMillis(),
            localLikedTracks = localLikes,
            deletedLocalLikedIds = deletedLikes,
            fallbackMappings = manualFallbacks,
            deletedFallbackTrackIds = deletedFallbacks,
            blockedFallbackSources = blockedSources,
            deletedBlockedExternalIds = deletedBlocked
        )
    }

    private suspend fun applyMergedToLocal(merged: GistSyncPayload) {
        val existingLocalIds = dao.getAllLocalLikedIds().toSet()
        val finalIds = merged.localLikedTracks.mapTo(HashSet()) { it.trackId }
        val toDelete = existingLocalIds - finalIds
        toDelete.forEach { dao.deleteLocalLikedTrack(it) }
        if (merged.localLikedTracks.isNotEmpty()) {
            dao.upsertLocalLikedTracks(merged.localLikedTracks.map { it.toEntity() })
        }
        preferences.replaceDeletedLocalLikes(merged.deletedLocalLikedIds)

        // 同步已屏蔽 B站音源
        val existingBlockedIds = dao.getAllBlockedExternalIds().toSet()
        val finalBlockedIds = merged.blockedFallbackSources.mapTo(HashSet()) { it.externalId }
        (existingBlockedIds - finalBlockedIds).forEach { dao.deleteBlockedFallbackSource(it) }
        if (merged.blockedFallbackSources.isNotEmpty()) {
            dao.upsertBlockedFallbackSources(merged.blockedFallbackSources.map { it.toEntity() })
        }
        preferences.replaceDeletedBlockedSources(merged.deletedBlockedExternalIds)

        // 同步手动 B站换源映射（仅清理已删除的手动绑定与命中屏蔽列表的旧映射）
        val existingMappings = dao.getAllFallbackMappings()
        val finalManualIds = merged.fallbackMappings.mapTo(HashSet()) { it.trackId }
        existingMappings.forEach { mapping ->
            val removedManual = mapping.isManual && mapping.trackId !in finalManualIds
            val hitBlocked = mapping.externalId in finalBlockedIds
            if (removedManual || hitBlocked) {
                dao.deleteFallbackMapping(mapping.trackId)
            }
        }
        if (merged.fallbackMappings.isNotEmpty()) {
            dao.upsertFallbackMappings(merged.fallbackMappings.map { it.toEntity() })
        }
        preferences.replaceDeletedFallbacks(merged.deletedFallbackTrackIds)
    }

    private fun findExistingSyncGist(token: String): Result<String?> {
        val req = baseRequest("https://api.github.com/gists?per_page=30", token).get().build()
        return executeApi(req).mapCatching { body ->
            val arr = json.parseToJsonElement(body) as? JsonArray ?: return@mapCatching null
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val files = obj["files"] as? JsonObject ?: continue
                if (files.containsKey(SYNC_FILE_NAME)) {
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!id.isNullOrBlank()) return@mapCatching id
                }
            }
            null
        }
    }

    private fun createSyncGist(token: String, contentJson: String): Result<String> {
        val bodyObj = buildJsonObject {
            put("description", GIST_DESCRIPTION)
            put("public", false)
            put("files", buildJsonObject {
                put(SYNC_FILE_NAME, buildJsonObject {
                    put("content", contentJson)
                })
            })
        }
        val req = baseRequest("https://api.github.com/gists", token)
            .post(bodyObj.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeApi(req).mapCatching { body ->
            val obj = json.parseToJsonElement(body) as? JsonObject
                ?: error("创建 Gist 返回格式异常")
            obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: error("未获取到新建 Gist ID")
        }
    }

    private fun fetchGistPayload(token: String, gistId: String): Result<GistSyncPayload> {
        val req = baseRequest("https://api.github.com/gists/$gistId", token).get().build()
        return executeApi(req).mapCatching { body ->
            val obj = json.parseToJsonElement(body) as? JsonObject
                ?: error("读取 Gist 返回格式异常")
            val files = obj["files"] as? JsonObject ?: return@mapCatching GistSyncPayload()
            val fileObj = files[SYNC_FILE_NAME] as? JsonObject ?: return@mapCatching GistSyncPayload()
            val content = fileObj["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (content.isBlank()) {
                GistSyncPayload()
            } else {
                json.decodeFromString(GistSyncPayload.serializer(), content)
            }
        }
    }

    private fun updateGistContent(token: String, gistId: String, contentJson: String): Result<Unit> {
        val bodyObj = buildJsonObject {
            put("description", GIST_DESCRIPTION)
            put("files", buildJsonObject {
                put(SYNC_FILE_NAME, buildJsonObject {
                    put("content", contentJson)
                })
            })
        }
        val req = baseRequest("https://api.github.com/gists/$gistId", token)
            .patch(bodyObj.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeApi(req).map { Unit }
    }

    private fun baseRequest(url: String, token: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "cloudMusic-Android")

    private fun executeApi(request: Request): Result<String> = runCatching {
        httpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val hint = when (resp.code) {
                    401 -> "GitHub Token 无效或已过期 (401)"
                    403 -> "Token 缺少 gist 权限或触发限流 (403)"
                    404 -> "指定的 Gist 不存在或无权限访问 (404)"
                    else -> "GitHub API 请求失败 (${resp.code})"
                }
                error(hint)
            }
            body
        }
    }
}
