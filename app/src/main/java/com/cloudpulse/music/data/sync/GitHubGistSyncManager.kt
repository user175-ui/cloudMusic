package com.cloudpulse.music.data.sync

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
data class GistSyncPayload(
    val version: Int = 1,
    val updatedAt: Long = 0L,
    val localLikedTracks: List<SyncedLocalLikedTrack> = emptyList(),
    val deletedLocalLikedIds: Map<Long, Long> = emptyMap()
)

data class GistSyncSummary(
    val gistId: String,
    val localLikedCount: Int,
    val syncedAtMs: Long
)

/**
 * GitHub Gist 私有云同步管理器：
 * 负责将本机「本地红心（下架灰歌）」无损双向同步到用户自己的私有 Gist。
 */
class GitHubGistSyncManager(
    private val httpClient: OkHttpClient,
    private val dao: MusicDao,
    private val preferences: UserPreferences
) {
    private val syncMutex = Mutex()

    companion object {
        const val SYNC_FILE_NAME = "cloudmusic_sync.json"
        private const val GIST_DESCRIPTION = "cloudMusic 私有同步备份（本地红心歌曲）"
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

            return GistSyncPayload(
                version = 1,
                updatedAt = nowMs,
                localLikedTracks = finalLikes,
                deletedLocalLikedIds = mergedDeleted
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
                        syncedAtMs = now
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
                    syncedAtMs = now
                )
            )
        }
    }

    private suspend fun readLocalPayload(): GistSyncPayload {
        val localLikes = dao.getAllLocalLikedTracks().map { SyncedLocalLikedTrack.fromEntity(it) }
        val deletedLikes = preferences.gistDeletedLocalLikes.first()
        return GistSyncPayload(
            version = 1,
            updatedAt = System.currentTimeMillis(),
            localLikedTracks = localLikes,
            deletedLocalLikedIds = deletedLikes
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
