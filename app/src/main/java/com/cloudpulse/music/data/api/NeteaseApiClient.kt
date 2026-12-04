package com.cloudpulse.music.data.api

import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.HotSearchItem
import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.PlayRecordItem
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.QrPollResult
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.TrackUrlInfo
import com.cloudpulse.music.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * 网易云音乐客户端直连 API 封装（基于 weapi / eapi 加密，无需任何后端服务器）。
 */
class NeteaseApiClient(
    private val httpClient: OkHttpClient,
    private val cookieJar: PersistentCookieJar,
    private val baseUrl: String = "https://music.163.com",
    private val eapiBaseUrl: String = "https://interface3.music.163.com"
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }

    // ==================== 扫码登录 ====================

    suspend fun createQrKey(): String? {
        val obj = postWeApi("/weapi/login/qrcode/unikey", buildJsonObject { put("type", 1) })
        return obj?.str("unikey")
    }

    fun buildQrLoginUrl(key: String): String = "https://music.163.com/login?codekey=$key"

    suspend fun checkQrStatus(key: String): QrPollResult {
        val obj = postWeApi(
            "/weapi/login/qrcode/client/login",
            buildJsonObject {
                put("key", key)
                put("type", 1)
            }
        ) ?: return QrPollResult(code = -1, message = "网络连接异常")

        return QrPollResult(
            code = obj.int("code", -1),
            message = obj.str("message").orEmpty(),
            nickname = obj.str("nickname")
        )
    }

    // ==================== 账号与听歌信息 ====================

    suspend fun getAccountProfile(): UserProfile? {
        val accObj = postWeApi("/weapi/nuser/account/get", buildJsonObject {}) ?: return null
        val profileObj = accObj["profile"] as? JsonObject ?: return null
        val uid = profileObj.long("userId")
        if (uid <= 0L) return null

        val detailObj = postWeApi("/weapi/v1/user/detail/$uid", buildJsonObject {})
        val level = detailObj?.int("level") ?: 0
        val listenSongs = detailObj?.int("listenSongs") ?: 0

        return UserProfile(
            userId = uid,
            nickname = profileObj.str("nickname").orEmpty(),
            avatarUrl = normalizeImageUrl(profileObj.str("avatarUrl")),
            level = level,
            listenSongs = listenSongs,
            vipType = profileObj.int("vipType")
        )
    }

    /**
     * type = 1 最近一周；type = 0 所有时间
     */
    suspend fun getUserPlayRecord(uid: Long, type: Int): List<PlayRecordItem> {
        val obj = postWeApi(
            "/weapi/v1/play/record",
            buildJsonObject {
                put("uid", uid)
                put("type", type)
            }
        ) ?: return emptyList()

        val key = if (type == 1) "weekData" else "allData"
        val arr = obj[key] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val song = (item["song"] as? JsonObject)?.let(::parseTrack) ?: return@mapNotNull null
            PlayRecordItem(
                track = song,
                playCount = item.int("playCount"),
                score = item.int("score")
            )
        }
    }

    // ==================== 发现推荐 ====================

    suspend fun getDailyRecommendSongs(): List<Track> {
        val obj = postWeApi("/weapi/v3/discovery/recommend/songs", buildJsonObject {}) ?: return emptyList()
        val data = obj["data"] as? JsonObject ?: return emptyList()
        val arr = data["dailySongs"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
    }

    suspend fun getPersonalizedPlaylists(limit: Int = 12): List<Playlist> {
        val obj = postWeApi(
            "/weapi/personalized/playlist",
            buildJsonObject {
                put("limit", limit)
                put("total", true)
                put("n", 1000)
            }
        ) ?: return emptyList()
        val arr = obj["result"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            Playlist(
                id = p.long("id"),
                name = p.str("name").orEmpty(),
                coverUrl = normalizeImageUrl(p.str("picUrl")),
                creatorName = "网易云精选",
                trackCount = p.int("trackCount"),
                playCount = p.long("playCount")
            )
        }
    }

    // ==================== 歌单、收藏夹与红心 ====================

    suspend fun getUserPlaylists(uid: Long): List<Playlist> {
        val obj = postWeApi(
            "/weapi/user/playlist",
            buildJsonObject {
                put("uid", uid)
                put("limit", 100)
                put("offset", 0)
                put("includeVideo", false)
            }
        ) ?: return emptyList()
        val arr = obj["playlist"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            val creator = p["creator"] as? JsonObject
            val creatorId = creator?.long("userId") ?: 0L
            Playlist(
                id = p.long("id"),
                name = p.str("name").orEmpty(),
                coverUrl = normalizeImageUrl(p.str("coverImgUrl")),
                creatorName = creator?.str("nickname").orEmpty(),
                trackCount = p.int("trackCount"),
                playCount = p.long("playCount"),
                isMine = creatorId == uid,
                specialType = p.int("specialType")
            )
        }
    }

    suspend fun getPlaylistTracks(playlistId: Long, maxTracks: Int = 200): List<Track> {
        val obj = postWeApi(
            "/weapi/v6/playlist/detail",
            buildJsonObject {
                put("id", playlistId)
                put("n", 1000)
                put("s", 0)
            }
        ) ?: return emptyList()

        val pl = obj["playlist"] as? JsonObject ?: return emptyList()
        val trackIds = (pl["trackIds"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.long("id")?.takeIf { id -> id > 0 } }
            ?.take(maxTracks)
            .orEmpty()

        if (trackIds.isNotEmpty()) {
            val fetched = getSongsDetail(trackIds)
            if (fetched.isNotEmpty()) return fetched
        }
        val tracksArr = pl["tracks"] as? JsonArray ?: return emptyList()
        return tracksArr.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
    }

    suspend fun getSongsDetail(ids: List<Long>): List<Track> {
        if (ids.isEmpty()) return emptyList()
        val results = mutableListOf<Track>()
        for (chunk in ids.chunked(100)) {
            val cJson = chunk.joinToString(prefix = "[", postfix = "]") { """{"id":$it}""" }
            val obj = postWeApi(
                "/weapi/v3/song/detail",
                buildJsonObject { put("c", cJson) }
            ) ?: continue
            val songs = obj["songs"] as? JsonArray ?: continue
            results += songs.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
        }
        return results
    }

    suspend fun getLikeList(uid: Long): Set<Long> {
        val obj = postWeApi("/weapi/song/like/get", buildJsonObject { put("uid", uid) }) ?: return emptySet()
        val ids = obj["ids"] as? JsonArray ?: return emptySet()
        return ids.mapNotNull { it.jsonPrimitive.longOrNull }.toSet()
    }

    suspend fun likeTrack(trackId: Long, like: Boolean): Boolean {
        val obj = postWeApi(
            "/weapi/radio/like",
            buildJsonObject {
                put("alg", "itembased")
                put("trackId", trackId)
                put("like", like)
                put("time", 3)
            }
        )
        return obj?.int("code") == 200
    }

    // ==================== 心动模式、私人漫游与相似歌曲 ====================

    suspend fun getHeartModeTracks(songId: Long, likedPlaylistId: Long): List<Track> {
        val obj = postWeApi(
            "/weapi/playmode/intelligence/list",
            buildJsonObject {
                put("songId", songId)
                put("type", "fromPlayOne")
                put("playlistId", likedPlaylistId)
                put("startMusicId", songId)
                put("count", 30)
            }
        ) ?: return emptyList()
        val arr = obj["data"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            (item["songInfo"] as? JsonObject)?.let(::parseTrack)
        }
    }

    /**
     * 网易云私人漫游 / 私人 FM 无限流接口（每次调用返回 3 首全新个性化推荐歌曲）。
     */
    suspend fun getPersonalFm(): List<Track> {
        val obj = postWeApi("/weapi/v1/radio/get", buildJsonObject {}) ?: return emptyList()
        val arr = obj["data"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
    }

    /**
     * 私人漫游不喜欢 / 跳过反馈（优化后续推荐）。
     */
    suspend fun trashFmTrack(songId: Long): Boolean {
        val obj = postWeApi(
            "/weapi/radio/trash/add",
            buildJsonObject {
                put("songId", songId)
                put("alg", "RT")
                put("time", 25)
            }
        )
        return obj?.int("code") == 200
    }

    /**
     * 获取当前歌曲全站红心收藏数（如 350w+ / 800w+）。
     */
    suspend fun getSongRedCount(songId: Long): String? {
        val obj = postWeApi(
            "/weapi/song/red/count",
            buildJsonObject { put("songId", songId) }
        ) ?: return null
        val data = obj["data"] as? JsonObject ?: return null
        val countDesc = data.str("countDesc")?.takeIf { it.isNotBlank() }
        if (countDesc != null) return countDesc
        val count = data.long("count")
        return if (count > 0L) formatBadgeCount(count) else null
    }

    suspend fun getSimilarSongs(songId: Long): List<Track> {
        val obj = postWeApi(
            "/weapi/v1/discovery/simiSong",
            buildJsonObject {
                put("songid", songId)
                put("limit", 15)
                put("offset", 0)
            }
        ) ?: return emptyList()
        val arr = obj["songs"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
    }

    private fun formatBadgeCount(count: Long): String = when {
        count >= 100_000L -> "${count / 10_000L}w+"
        count >= 10_000L -> "%.1fw+".format(count / 10_000.0).replace(".0w+", "w+")
        count >= 1_000L -> "999+"
        count > 0L -> count.toString()
        else -> ""
    }

    // ==================== 音频直链、双语歌词、热评 ====================

    suspend fun getTrackUrl(songId: Long, quality: AudioQuality): TrackUrlInfo {
        val payload = buildJsonObject {
            put("ids", "[$songId]")
            put("level", quality.apiLevel)
            put("encodeType", "flac")
            put("immerseType", "c51")
        }
        val obj = postEApi("/api/song/enhance/player/url/v1", payload)
            ?: postWeApi("/weapi/song/enhance/player/url/v1", payload)
            ?: return TrackUrlInfo(null, false, 0, quality.apiLevel)

        val first = (obj["data"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return TrackUrlInfo(null, false, 0, quality.apiLevel)

        val rawUrl = first.str("url")?.replace("http://", "https://")
        val trialInfo = first["freeTrialInfo"]
        val isTrial = trialInfo != null && trialInfo.toString() != "null"
        return TrackUrlInfo(
            url = rawUrl,
            isTrial = isTrial,
            br = first.int("br"),
            level = first.str("level") ?: quality.apiLevel
        )
    }

    suspend fun getLyric(songId: Long): List<LyricLine> {
        val obj = postWeApi(
            "/weapi/song/lyric",
            buildJsonObject {
                put("id", songId)
                put("lv", -1)
                put("tv", -1)
                put("rv", -1)
            }
        ) ?: return emptyList()
        val lrc = (obj["lrc"] as? JsonObject)?.str("lyric")
        val tlyric = (obj["tlyric"] as? JsonObject)?.str("lyric")
        return LyricParser.parse(lrc, tlyric)
    }

    suspend fun getSongComments(songId: Long, limit: Int = 25): Pair<List<SongComment>, Long> {
        val obj = postWeApi(
            "/weapi/v1/resource/comments/R_SO_4_$songId",
            buildJsonObject {
                put("rid", "R_SO_4_$songId")
                put("limit", limit)
                put("offset", 0)
                put("beforeTime", 0)
            }
        ) ?: return emptyList<SongComment>() to 0L

        val total = obj.long("total")
        val hot = (obj["hotComments"] as? JsonArray)?.mapNotNull { parseComment(it, true) }.orEmpty()
        val latest = (obj["comments"] as? JsonArray)?.mapNotNull { parseComment(it, false) }.orEmpty()
        return (hot + latest) to total
    }

    // ==================== 搜索与网易云热搜榜 ====================

    suspend fun getHotSearchList(): List<HotSearchItem> {
        val obj = postWeApi("/weapi/hotsearchlist/get", buildJsonObject {}) ?: return emptyList()
        val arr = obj["data"] as? JsonArray ?: return emptyList()
        return arr.mapIndexedNotNull { index, el ->
            val item = el as? JsonObject ?: return@mapIndexedNotNull null
            val kw = item.str("searchWord")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            HotSearchItem(
                rank = index + 1,
                keyword = kw,
                content = item.str("content").orEmpty(),
                score = item.long("score"),
                iconType = item.int("iconType")
            )
        }
    }

    suspend fun searchSongs(keyword: String, limit: Int = 30): List<Track> {
        val obj = postWeApi(
            "/weapi/cloudsearch/get/web",
            buildJsonObject {
                put("s", keyword)
                put("type", 1)
                put("limit", limit)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptyList()
        val result = obj["result"] as? JsonObject ?: return emptyList()
        val songs = result["songs"] as? JsonArray ?: return emptyList()
        return songs.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
    }

    suspend fun searchPlaylists(keyword: String, limit: Int = 20): List<Playlist> {
        val obj = postWeApi(
            "/weapi/cloudsearch/get/web",
            buildJsonObject {
                put("s", keyword)
                put("type", 1000)
                put("limit", limit)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptyList()
        val result = obj["result"] as? JsonObject ?: return emptyList()
        val lists = result["playlists"] as? JsonArray ?: return emptyList()
        return lists.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            val creator = p["creator"] as? JsonObject
            Playlist(
                id = p.long("id"),
                name = p.str("name").orEmpty(),
                coverUrl = normalizeImageUrl(p.str("coverImgUrl")),
                creatorName = creator?.str("nickname").orEmpty(),
                trackCount = p.int("trackCount"),
                playCount = p.long("playCount")
            )
        }
    }

    // ==================== 底层加密请求 ====================

    private suspend fun postWeApi(path: String, data: JsonObject): JsonObject? = withContext(Dispatchers.IO) {
        val csrf = cookieJar.getCsrfToken()
        val enriched = buildJsonObject {
            data.forEach { (k, v) -> put(k, v) }
            put("csrf_token", csrf)
        }
        val encrypted = NeteaseCrypto.encryptWeApi(enriched.toString())
        val body = FormBody.Builder()
            .add("params", encrypted.params)
            .add("encSecKey", encrypted.encSecKey)
            .build()

        val url = if (csrf.isNotEmpty()) "$baseUrl$path?csrf_token=$csrf" else "$baseUrl$path"
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com/")
            .header("Origin", "https://music.163.com")
            .build()

        executeJson(request)
    }

    private suspend fun postEApi(apiPath: String, data: JsonObject): JsonObject? = withContext(Dispatchers.IO) {
        val eapiEndpoint = apiPath.replaceFirst("/api/", "/eapi/")
        val headerObj = buildJsonObject {
            put("os", "pc")
            put("appver", "3.0.18.203152")
            put("channel", "netease")
            put("requestId", "${System.currentTimeMillis()}_${(1000..9999).random()}")
        }
        val payload = buildJsonObject {
            data.forEach { (k, v) -> put(k, v) }
            put("header", headerObj.toString())
        }
        val paramsHex = NeteaseCrypto.encryptEApi(apiPath, payload.toString())
        val body = FormBody.Builder().add("params", paramsHex).build()
        val request = Request.Builder()
            .url("$eapiBaseUrl$eapiEndpoint")
            .post(body)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com/")
            .build()

        executeJson(request)
    }

    private fun executeJson(request: Request): JsonObject? {
        return try {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                json.parseToJsonElement(raw).jsonObject
            }
        } catch (_: IOException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    // ==================== 解析辅助 ====================

    private fun parseTrack(obj: JsonObject): Track? {
        val id = obj.long("id")
        if (id <= 0L) return null
        val title = obj.str("name").orEmpty()
        val artistsArr = (obj["ar"] as? JsonArray) ?: (obj["artists"] as? JsonArray)
        val artists = artistsArr
            ?.mapNotNull { (it as? JsonObject)?.str("name") }
            ?.joinToString(" / ")
            .orEmpty()
        val albumObj = (obj["al"] as? JsonObject) ?: (obj["album"] as? JsonObject)
        val albumName = albumObj?.str("name").orEmpty()
        val cover = normalizeImageUrl(albumObj?.str("picUrl"))
        val duration = obj.long("dt").takeIf { it > 0 } ?: obj.long("duration")
        return Track(
            id = id,
            title = title,
            artist = artists.ifBlank { "未知歌手" },
            album = albumName,
            coverUrl = cover,
            durationMs = duration,
            fee = obj.int("fee")
        )
    }

    private fun parseComment(el: JsonElement, isHot: Boolean): SongComment? {
        val obj = el as? JsonObject ?: return null
        val user = obj["user"] as? JsonObject
        return SongComment(
            commentId = obj.long("commentId"),
            userName = user?.str("nickname") ?: "网易云用户",
            avatarUrl = normalizeImageUrl(user?.str("avatarUrl")),
            content = obj.str("content").orEmpty(),
            likedCount = obj.long("likedCount"),
            timeStr = obj.str("timeStr").orEmpty(),
            isHot = isHot
        )
    }

    private fun normalizeImageUrl(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.replace("http://", "https://")
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject.long(key: String, default: Long = 0L): Long =
        (this[key] as? JsonPrimitive)?.longOrNull ?: default
}
