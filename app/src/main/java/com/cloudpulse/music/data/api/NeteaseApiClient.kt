package com.cloudpulse.music.data.api

import com.cloudpulse.music.data.fallback.OriginalTrackMatcher
import com.cloudpulse.music.data.model.AlbumDetail
import com.cloudpulse.music.data.model.AlbumSummary
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.ArtistDetail
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.BannerTargetType
import com.cloudpulse.music.data.model.CommentPage
import com.cloudpulse.music.data.model.CommentSortType
import com.cloudpulse.music.data.model.DiscoverBanner
import com.cloudpulse.music.data.model.FloorCommentPage
import com.cloudpulse.music.data.model.HotSearchItem
import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.PlayRecordItem
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.QrPollResult
import com.cloudpulse.music.data.model.RepliedCommentRef
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.ToplistSummary
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.TrackUrlInfo
import com.cloudpulse.music.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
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
        val cloudListenSec = getCloudTotalListenSeconds()

        return UserProfile(
            userId = uid,
            nickname = profileObj.str("nickname").orEmpty(),
            avatarUrl = normalizeImageUrl(profileObj.str("avatarUrl")),
            level = level,
            listenSongs = listenSongs,
            vipType = profileObj.int("vipType"),
            cloudListenSeconds = cloudListenSec
        )
    }

    /**
     * 获取网易云账号云端累计听歌总时长（单位：秒）；需登录态，不可用时返回 0。
     */
    suspend fun getCloudTotalListenSeconds(): Long {
        val obj = postEApi("/api/content/activity/listen/data/total", buildJsonObject {})
            ?: postWeApi("/weapi/content/activity/listen/data/total", buildJsonObject {})
            ?: return 0L
        val data = obj["data"] as? JsonObject ?: obj
        val raw = listOf("totalDuration", "listenDuration", "totalPlayDuration", "duration")
            .firstNotNullOfOrNull { k -> data.long(k).takeIf { it > 0L } }
            ?: return 0L
        // 兼容网易云部分版本返回毫秒（> 10_000_000 约合 2.7 小时毫秒，而秒级 10_000_000 为 2777 小时；取 100_000_000 为毫秒安全阈值）
        return if (raw > 100_000_000L) raw / 1000L else raw
    }

    /**
     * 获取网易云账号云端「最近播放 - 单曲」列表（按播放时间倒序），返回 (Track, playTimeMs)。
     */
    suspend fun getCloudRecentSongs(limit: Int = 300): List<Pair<Track, Long>> {
        val payload = buildJsonObject { put("limit", limit.coerceIn(1, 300)) }
        val obj = postWeApi("/weapi/play-record/song/list", payload)
            ?: postEApi("/api/play-record/song/list", payload)
            ?: return emptyList()
        val dataObj = obj["data"] as? JsonObject
        val arr = (dataObj?.get("list") as? JsonArray)
            ?: (obj["list"] as? JsonArray)
            ?: return emptyList()
        val now = System.currentTimeMillis()
        return arr.mapIndexedNotNull { idx, el ->
            val item = el as? JsonObject ?: return@mapIndexedNotNull null
            val songObj = (item["data"] as? JsonObject) ?: (item["song"] as? JsonObject) ?: return@mapIndexedNotNull null
            val track = parseTrack(songObj) ?: return@mapIndexedNotNull null
            val playTime = item.long("playTime").takeIf { it > 0L } ?: (now - idx * 1000L)
            track to playTime
        }
    }

    /**
     * 向网易云上报单曲听歌打卡日志（用于同步最近播放、听歌排行与累计听歌时长）。
     * sourceId 不能为空字符串，否则网易云服务端会静默丢弃不入库。
     */
    suspend fun scrobbleTrack(songId: Long, sourceId: Long, playedSeconds: Int): Boolean {
        if (songId <= 0L || playedSeconds <= 0) return false
        val safeSourceId = if (sourceId > 0L) sourceId.toString() else "0"
        val logsJson = """[{"action":"play","json":{"download":0,"end":"playend","id":$songId,"sourceId":"$safeSourceId","time":$playedSeconds,"type":"song","wifi":0,"source":"list","mainsite":1,"content":""}}]"""
        val payload = buildJsonObject { put("logs", logsJson) }
        val weResp = postWeApi("/weapi/feedback/weblog", payload)
        if (weResp?.int("code") == 200) return true
        val eResp = postEApi("/api/feedback/weblog", payload)
        return eResp?.int("code") == 200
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

    /**
     * 获取顶部搜索栏默认推荐词（如「粤语流行 精选」）。
     */
    suspend fun getDefaultSearchKeyword(): String? {
        val obj = postWeApi("/weapi/search/defaultkeyword/get", buildJsonObject {})
            ?: postEApi("/api/search/defaultkeyword/get", buildJsonObject {})
            ?: return null
        val data = obj["data"] as? JsonObject ?: return null
        val show = data.str("showKeyword")
            ?.removePrefix("大家都在搜")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
        return show ?: data.str("realkeyword")?.trim()?.takeIf { it.isNotBlank() }
    }

    /**
     * 获取发现页轮播 Banner，自动剔除外链网页、直播与商城广告，仅保留单曲 / 新碟专辑 / 歌单。
     */
    suspend fun getDiscoverBanners(): List<DiscoverBanner> {
        val obj = postWeApi(
            "/weapi/v2/banner/get",
            buildJsonObject { put("clientType", "android") }
        ) ?: return emptyList()
        val arr = obj["banners"] as? JsonArray ?: return emptyList()
        return arr.mapIndexedNotNull { idx, el ->
            val b = el as? JsonObject ?: return@mapIndexedNotNull null
            val targetTypeInt = b.int("targetType")
            val targetType = when (targetTypeInt) {
                1 -> BannerTargetType.SONG
                10 -> BannerTargetType.ALBUM
                1000 -> BannerTargetType.PLAYLIST
                else -> return@mapIndexedNotNull null
            }
            val targetId = b.long("targetId").takeIf { it > 0L }
                ?: b.str("encodeId")?.toLongOrNull()?.takeIf { it > 0L }
                ?: return@mapIndexedNotNull null
            // 若携带外链 URL 则属于活动广告，跳过
            if (!b.str("url").isNullOrBlank()) return@mapIndexedNotNull null
            val imageUrl = normalizeImageUrl(
                b.str("pic")?.takeIf { it.isNotBlank() } ?: b.str("imageUrl")
            )
            if (imageUrl.isBlank()) return@mapIndexedNotNull null
            val song = (b["song"] as? JsonObject)?.let(::parseTrack)
            DiscoverBanner(
                id = b.str("bannerId")?.takeIf { it.isNotBlank() } ?: "${targetTypeInt}_${targetId}_$idx",
                imageUrl = imageUrl,
                typeTitle = b.str("typeTitle").orEmpty(),
                targetType = targetType,
                targetId = targetId,
                song = song
            )
        }
    }

    /**
     * 推荐新歌速递（用于发现页「新歌新碟」卡片及直接播放队列）。
     */
    suspend fun getRecommendedNewSongs(limit: Int = 12): List<Track> {
        val obj = postWeApi(
            "/weapi/personalized/newsong",
            buildJsonObject {
                put("type", "recommend")
                put("limit", limit)
                put("areaId", 0)
            }
        ) ?: return emptyList()
        val arr = obj["result"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val songObj = item["song"] as? JsonObject ?: return@mapNotNull null
            val parsed = parseTrack(songObj) ?: return@mapNotNull null
            if (parsed.coverUrl.isNotBlank()) {
                parsed
            } else {
                parsed.copy(coverUrl = normalizeImageUrl(item.str("picUrl")))
            }
        }
    }

    /**
     * 获取所有官方排行榜及前三首曲目摘要（如「我不难过 - 孙燕姿」）。
     */
    suspend fun getToplistsSummary(): List<ToplistSummary> {
        val obj = postWeApi("/weapi/toplist/detail", buildJsonObject {}) ?: return emptyList()
        val arr = obj["list"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            val id = p.long("id")
            val name = p.str("name").orEmpty()
            if (id <= 0L || name.isBlank()) return@mapNotNull null
            val firstTrackObj = (p["tracks"] as? JsonArray)?.firstOrNull() as? JsonObject
            val firstTitle = firstTrackObj?.str("first").orEmpty()
            val firstArtist = firstTrackObj?.str("second").orEmpty()
            val firstLine = when {
                firstTitle.isNotBlank() && firstArtist.isNotBlank() -> "$firstTitle - $firstArtist"
                firstTitle.isNotBlank() -> firstTitle
                else -> ""
            }
            ToplistSummary(
                playlist = Playlist(
                    id = id,
                    name = name,
                    coverUrl = normalizeImageUrl(p.str("coverImgUrl")),
                    creatorName = "网易云官方榜",
                    trackCount = p.int("trackCount"),
                    playCount = p.long("playCount")
                ),
                firstTrackLine = firstLine,
                updateFrequency = p.str("updateFrequency").orEmpty()
            )
        }
    }

    /**
     * 按曲风分类标签（如「华语」「粤语」「纯音乐」）获取热门代表歌单。
     */
    suspend fun getCategoryPlaylists(cat: String, limit: Int = 3): List<Playlist> {
        val obj = postWeApi(
            "/weapi/playlist/list",
            buildJsonObject {
                put("cat", cat)
                put("order", "hot")
                put("limit", limit)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptyList()
        val arr = obj["playlists"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val p = el as? JsonObject ?: return@mapNotNull null
            val id = p.long("id")
            if (id <= 0L) return@mapNotNull null
            val creator = p["creator"] as? JsonObject
            Playlist(
                id = id,
                name = p.str("name").orEmpty(),
                coverUrl = normalizeImageUrl(p.str("coverImgUrl")),
                creatorName = creator?.str("nickname").orEmpty().ifBlank { "$cat · 精选" },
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

    suspend fun getPlaylistBrief(playlistId: Long): Playlist? {
        val obj = postWeApi(
            "/weapi/v6/playlist/detail",
            buildJsonObject {
                put("id", playlistId)
                put("n", 0)
                put("s", 0)
            }
        ) ?: return null
        val pl = obj["playlist"] as? JsonObject ?: return null
        val id = pl.long("id").takeIf { it > 0L } ?: playlistId
        val creator = pl["creator"] as? JsonObject
        return Playlist(
            id = id,
            name = pl.str("name").orEmpty().ifBlank { "精选歌单" },
            coverUrl = normalizeImageUrl(pl.str("coverImgUrl")),
            creatorName = creator?.str("nickname").orEmpty().ifBlank { "网易云精选" },
            trackCount = pl.int("trackCount"),
            playCount = pl.long("playCount")
        )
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

    suspend fun likeTrack(trackId: Long, like: Boolean): Result<Unit> {
        val payload = buildJsonObject {
            put("alg", "itembased")
            put("trackId", trackId)
            put("like", like)
            put("time", 3)
        }
        val weResp = postWeApi("/weapi/radio/like", payload)
        if (weResp?.int("code") == 200) return Result.success(Unit)
        val eResp = postEApi("/api/radio/like", payload)
        if (eResp?.int("code") == 200) return Result.success(Unit)

        val errObj = eResp ?: weResp
        val code = errObj?.int("code", -1) ?: -1
        val msg = errObj?.str("message") ?: errObj?.str("msg") ?: "radio/like 失败($code)"
        return Result.failure(IllegalStateException(msg))
    }

    /**
     * 新建网易云歌单（支持公开 / 隐私）。
     */
    suspend fun createPlaylist(name: String, isPrivate: Boolean = false): Result<Playlist> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("歌单名称不能为空"))
        val payload = buildJsonObject {
            put("name", trimmed)
            put("privacy", if (isPrivate) 10 else 0)
            put("type", "NORMAL")
        }
        val weResp = postWeApi("/weapi/playlist/create", payload)
        val obj = if (weResp != null && weResp.int("code") == 200) {
            weResp
        } else {
            postEApi("/api/playlist/create", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        val code = obj.int("code", -1)
        if (code != 200) {
            val msg = obj.str("message") ?: obj.str("msg") ?: "创建失败（错误码 $code）"
            return Result.failure(IllegalStateException(msg))
        }
        val p = obj["playlist"] as? JsonObject
        val id = p?.long("id")?.takeIf { it > 0L } ?: obj.long("id")
        val creator = p?.get("creator") as? JsonObject
        val created = Playlist(
            id = id,
            name = p?.str("name")?.takeIf { it.isNotBlank() } ?: trimmed,
            coverUrl = normalizeImageUrl(p?.str("coverImgUrl")),
            creatorName = creator?.str("nickname").orEmpty(),
            trackCount = p?.int("trackCount") ?: 0,
            playCount = p?.long("playCount") ?: 0L,
            isMine = true,
            specialType = p?.int("specialType") ?: 0
        )
        return Result.success(created)
    }

    /**
     * 向自建歌单添加或移除单曲。
     */
    suspend fun manipulatePlaylistTracks(playlistId: Long, trackId: Long, add: Boolean): Result<Unit> {
        val payload = buildJsonObject {
            put("op", if (add) "add" else "del")
            put("pid", playlistId)
            put("trackIds", "[$trackId]")
            put("tracks", "[$trackId]")
            put("imme", "true")
        }
        val weResp = postWeApi("/weapi/playlist/manipulate/tracks", payload)
        val weCode = (weResp?.get("body") as? JsonObject)?.int("code", weResp.int("code", -1)) ?: weResp?.int("code", -1) ?: -1
        val obj = if (weCode == 200 || weCode == 502) {
            weResp
        } else {
            postEApi("/api/playlist/manipulate/tracks", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        val outerCode = obj.int("code", -1)
        val body = obj["body"] as? JsonObject
        val code = body?.int("code", outerCode) ?: outerCode
        return when (code) {
            200 -> Result.success(Unit)
            502 -> Result.failure(IllegalStateException("歌曲已在该歌单中"))
            else -> {
                val msg = body?.str("message")
                    ?: obj.str("message")
                    ?: obj.str("msg")
                    ?: "操作失败（错误码 $code）"
                Result.failure(IllegalStateException(msg))
            }
        }
    }

    /**
     * 删除自建歌单。
     */
    suspend fun deletePlaylist(playlistId: Long): Result<Unit> {
        val payload = buildJsonObject {
            put("ids", "[$playlistId]")
        }
        val weResp = postWeApi("/weapi/playlist/remove", payload)
        val obj = if (weResp != null && weResp.int("code") == 200) {
            weResp
        } else {
            postEApi("/api/playlist/remove", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        val code = obj.int("code", -1)
        return if (code == 200) {
            Result.success(Unit)
        } else {
            val msg = obj.str("message") ?: obj.str("msg") ?: "删除失败（错误码 $code）"
            Result.failure(IllegalStateException(msg))
        }
    }

    /**
     * 收藏 / 取消收藏他人歌单，同步至网易云账号。
     */
    suspend fun setPlaylistSubscribed(playlistId: Long, subscribe: Boolean): Result<Unit> {
        val action = if (subscribe) "subscribe" else "unsubscribe"
        val payload = buildJsonObject {
            put("id", playlistId)
        }
        val weResp = postWeApi("/weapi/playlist/$action", payload)
        val obj = if (weResp != null && weResp.int("code") == 200) {
            weResp
        } else {
            postEApi("/api/playlist/$action", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        val code = obj.int("code", -1)
        return if (code == 200) {
            Result.success(Unit)
        } else {
            val defaultMsg = if (subscribe) "收藏歌单失败（错误码 $code）" else "取消收藏失败（错误码 $code）"
            val msg = obj.str("message") ?: obj.str("msg") ?: defaultMsg
            Result.failure(IllegalStateException(msg))
        }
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
     * 获取当前歌曲全站红心收藏数（优先使用精确 count，避免服务端 countDesc 超过 100w 固定截断为 100w+）。
     */
    suspend fun getSongRedCount(songId: Long): String? {
        val obj = postWeApi(
            "/weapi/song/red/count",
            buildJsonObject { put("songId", songId) }
        ) ?: return null
        val data = obj["data"] as? JsonObject ?: return null
        val count = data.long("count")
        if (count > 0L) return formatBadgeCount(count)
        return data.str("countDesc")?.takeIf { it.isNotBlank() }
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
        count >= 100_000_000L -> "${count / 100_000_000L}亿+"
        count >= 10_000_000L -> "${(count / 10_000_000L) * 1000L}w+"
        count >= 1_000_000L -> "${(count / 1_000_000L) * 100L}w+"
        count >= 100_000L -> "${(count / 100_000L) * 10L}w+"
        count >= 10_000L -> "${count / 10_000L}w+"
        count > 0L -> count.toString()
        else -> ""
    }

    // ==================== 音频直链、双语歌词、热评 ====================

    suspend fun getTrackUrl(songId: Long, quality: AudioQuality): TrackUrlInfo {
        val candidates = buildList {
            add(quality)
            if (quality.ordinal < AudioQuality.EXHIGH.ordinal) add(AudioQuality.EXHIGH)
            if (quality.ordinal < AudioQuality.STANDARD.ordinal) add(AudioQuality.STANDARD)
        }
        var lastResult = TrackUrlInfo(null, false, 0, quality.apiLevel)
        for (targetQuality in candidates) {
            val result = fetchTrackUrlOnce(songId, targetQuality)
            if (!result.url.isNullOrBlank()) return result
            lastResult = result
        }
        return lastResult
    }

    private suspend fun fetchTrackUrlOnce(songId: Long, quality: AudioQuality): TrackUrlInfo {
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
        val eapiObj = postEApi(
            "/api/song/lyric/v1",
            buildJsonObject {
                put("id", songId)
                put("cp", false)
                put("tv", 0)
                put("lv", 0)
                put("rv", 0)
                put("kv", 0)
                put("yv", 0)
                put("ytv", 0)
                put("yrv", 0)
            }
        )
        val obj = eapiObj ?: postWeApi(
            "/weapi/song/lyric",
            buildJsonObject {
                put("id", songId)
                put("lv", -1)
                put("tv", -1)
                put("rv", -1)
            }
        ) ?: return emptyList()
        val yrc = (obj["yrc"] as? JsonObject)?.str("lyric")
        val ytlrc = (obj["ytlrc"] as? JsonObject)?.str("lyric")
        val yromalrc = (obj["yromalrc"] as? JsonObject)?.str("lyric")
        val lrc = (obj["lrc"] as? JsonObject)?.str("lyric")
        val tlyric = (obj["tlyric"] as? JsonObject)?.str("lyric")
        val romalrc = (obj["romalrc"] as? JsonObject)?.str("lyric")
        return LyricParser.parse(
            lrc = lrc,
            tlyric = tlyric,
            yrc = yrc,
            ytlrc = ytlrc,
            romalrc = romalrc,
            yromalrc = yromalrc
        )
    }

    suspend fun getSongComments(songId: Long, limit: Int = 25): Pair<List<SongComment>, Long> {
        val page = getSongCommentsPage(
            songId = songId,
            sortType = CommentSortType.HOT,
            pageNo = 1,
            pageSize = limit,
            cursor = "0"
        )
        return page.comments to page.totalCount
    }

    /**
     * 分页获取歌曲评论（支持「最热 / 最新」排序与游标无限翻页）。
     * 优先走网易云新版评论分页接口，异常时自动降级到旧版 v1 分页接口。
     */
    suspend fun getSongCommentsPage(
        songId: Long,
        sortType: CommentSortType,
        pageNo: Int = 1,
        pageSize: Int = 20,
        cursor: String = "0"
    ): CommentPage {
        val safePageNo = pageNo.coerceAtLeast(1)
        val safePageSize = pageSize.coerceIn(1, 50)
        val threadId = "R_SO_4_$songId"
        val effectiveCursor = if (safePageNo == 1) "0" else cursor.ifBlank { "0" }

        val payload = buildJsonObject {
            put("type", 0)
            put("id", songId)
            put("threadId", threadId)
            put("sortType", sortType.apiSortType)
            put("pageNo", safePageNo)
            put("pageSize", safePageSize)
            put("cursor", effectiveCursor)
            put("showInner", true)
        }

        val eResp = postEApi("/api/v2/resource/comments", payload)
        val newResp = if (eResp != null && eResp.int("code") == 200 && eResp["data"] is JsonObject) {
            eResp
        } else {
            postWeApi("/weapi/comment/new", payload)
        }

        val dataObj = newResp?.takeIf { it.int("code") == 200 }?.get("data") as? JsonObject
        if (dataObj != null) {
            val markHot = sortType == CommentSortType.HOT && safePageNo == 1
            val list = (dataObj["comments"] as? JsonArray)
                ?.mapIndexedNotNull { idx, el ->
                    parseComment(el, isHot = markHot && idx < 10)
                }
                .orEmpty()
            val total = dataObj.long("totalCount")
            val hasMore = dataObj.bool("hasMore") && list.isNotEmpty()
            val nextCursor = dataObj.str("cursor")
                ?.takeIf { it.isNotBlank() && it != "0" }
                ?: list.lastOrNull()?.timeMs?.takeIf { it > 0L }?.toString()
                ?: effectiveCursor
            return CommentPage(
                comments = list,
                totalCount = total,
                hasMore = hasMore,
                cursor = nextCursor,
                nextPageNo = safePageNo + 1
            )
        }

        // 降级兜底：旧版 v1 分页接口
        return getSongCommentsPageLegacy(
            songId = songId,
            sortType = sortType,
            pageNo = safePageNo,
            pageSize = safePageSize,
            beforeTime = effectiveCursor.toLongOrNull() ?: 0L
        )
    }

    private suspend fun getSongCommentsPageLegacy(
        songId: Long,
        sortType: CommentSortType,
        pageNo: Int,
        pageSize: Int,
        beforeTime: Long
    ): CommentPage {
        val threadId = "R_SO_4_$songId"
        val offset = (pageNo - 1) * pageSize
        return if (sortType == CommentSortType.HOT) {
            val obj = postWeApi(
                "/weapi/v1/resource/hotcomments/$threadId",
                buildJsonObject {
                    put("rid", threadId)
                    put("limit", pageSize)
                    put("offset", offset)
                    put("beforeTime", beforeTime)
                }
            ) ?: return CommentPage()
            val list = (obj["hotComments"] as? JsonArray)
                ?.mapIndexedNotNull { idx, el -> parseComment(el, isHot = pageNo == 1 && idx < 10) }
                .orEmpty()
            val total = obj.long("total")
            val hasMore = (obj.bool("hasMore") || obj.bool("more")) && list.isNotEmpty()
            val nextCursor = list.lastOrNull()?.timeMs?.takeIf { it > 0L }?.toString() ?: "0"
            CommentPage(
                comments = list,
                totalCount = total,
                hasMore = hasMore,
                cursor = nextCursor,
                nextPageNo = pageNo + 1
            )
        } else {
            val obj = postWeApi(
                "/weapi/v1/resource/comments/$threadId",
                buildJsonObject {
                    put("rid", threadId)
                    put("limit", pageSize)
                    put("offset", offset)
                    put("beforeTime", beforeTime)
                }
            ) ?: return CommentPage()
            val list = (obj["comments"] as? JsonArray)
                ?.mapNotNull { parseComment(it, isHot = false) }
                .orEmpty()
            val total = obj.long("total")
            val hasMore = obj.bool("more") && list.isNotEmpty()
            val nextCursor = list.lastOrNull()?.timeMs?.takeIf { it > 0L }?.toString() ?: "0"
            CommentPage(
                comments = list,
                totalCount = total,
                hasMore = hasMore,
                cursor = nextCursor,
                nextPageNo = pageNo + 1
            )
        }
    }

    /**
     * 分页获取某条评论下的楼中楼回复。
     * 网易云真实端点为 /api/resource/comment/floor/get（weapi 为 /weapi/resource/comment/floor/get），
     * 参数使用 threadId = R_SO_4_<songId>、parentCommentId、time（首页 -1）、limit。
     */
    suspend fun getFloorCommentsPage(
        songId: Long,
        parentCommentId: Long,
        limit: Int = 20,
        cursorTime: Long = -1L
    ): FloorCommentPage {
        val payload = buildJsonObject {
            put("parentCommentId", parentCommentId)
            put("threadId", "R_SO_4_$songId")
            put("time", cursorTime)
            put("limit", limit.coerceIn(1, 50))
        }
        val eResp = postEApi("/api/resource/comment/floor/get", payload)
        val obj = if (eResp != null && eResp.int("code") == 200 && eResp["data"] is JsonObject) {
            eResp
        } else {
            postWeApi("/weapi/resource/comment/floor/get", payload)
        } ?: return FloorCommentPage()

        if (obj.int("code") != 200) return FloorCommentPage()
        val dataObj = obj["data"] as? JsonObject ?: return FloorCommentPage()
        val owner = dataObj["ownerComment"]?.let { parseComment(it, isHot = false) }
        val list = (dataObj["comments"] as? JsonArray)
            ?.mapNotNull { parseComment(it, isHot = false) }
            .orEmpty()
        val total = dataObj.long("totalCount")
        val hasMore = dataObj.bool("hasMore") && list.isNotEmpty()
        val nextTime = dataObj.long("time").takeIf { it > 0L }
            ?: list.lastOrNull()?.timeMs?.takeIf { it > 0L }
            ?: cursorTime
        return FloorCommentPage(
            ownerComment = owner,
            comments = list,
            totalCount = total,
            hasMore = hasMore,
            cursorTime = nextTime
        )
    }

    /**
     * 点赞或取消点赞某条歌曲评论。
     */
    suspend fun likeSongComment(songId: Long, commentId: Long, like: Boolean): Result<Unit> {
        val action = if (like) "like" else "unlike"
        val payload = buildJsonObject {
            put("threadId", "R_SO_4_$songId")
            put("commentId", commentId)
        }
        val weResp = postWeApi("/weapi/v1/comment/$action", payload)
        val obj = if (weResp != null && weResp.int("code") == 200) {
            weResp
        } else {
            postEApi("/api/v1/comment/$action", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        val code = obj.int("code", -1)
        if (code != 200) {
            val msg = obj.str("message") ?: obj.str("msg") ?: "操作失败（错误码 $code）"
            return Result.failure(IllegalStateException(msg))
        }
        return Result.success(Unit)
    }

    /**
     * 发表歌曲主评论。
     */
    suspend fun postSongComment(songId: Long, content: String): Result<SongComment> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("评论内容不能为空"))
        val payload = buildJsonObject {
            put("threadId", "R_SO_4_$songId")
            put("content", trimmed)
        }
        val weResp = postWeApi("/weapi/resource/comments/add", payload)
        val obj = if (weResp != null && weResp.int("code") == 200) {
            weResp
        } else {
            postEApi("/api/resource/comments/add", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        return parsePostedCommentResponse(obj, trimmed)
    }

    /**
     * 回复某条歌曲评论（楼中楼回复）。
     */
    suspend fun replySongComment(
        songId: Long,
        targetCommentId: Long,
        content: String
    ): Result<SongComment> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("回复内容不能为空"))
        val payload = buildJsonObject {
            put("threadId", "R_SO_4_$songId")
            put("commentId", targetCommentId)
            put("content", trimmed)
        }
        val weResp = postWeApi("/weapi/resource/comments/reply", payload)
        val obj = if (weResp != null && weResp.int("code") == 200) {
            weResp
        } else {
            postEApi("/api/resource/comments/reply", payload) ?: weResp
        } ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))

        return parsePostedCommentResponse(obj, trimmed)
    }

    private fun parsePostedCommentResponse(obj: JsonObject, fallbackContent: String): Result<SongComment> {
        val code = obj.int("code", -1)
        if (code != 200) {
            val msg = obj.str("message") ?: obj.str("msg") ?: "发送失败（错误码 $code）"
            return Result.failure(IllegalStateException(msg))
        }
        val commentEl = obj["comment"]
        val parsed = commentEl?.let { parseComment(it, isHot = false) }
        val nowMs = System.currentTimeMillis()
        val result = parsed?.copy(
            content = parsed.content.ifBlank { fallbackContent },
            timeStr = parsed.timeStr.ifBlank { "刚刚" },
            timeMs = parsed.timeMs.takeIf { it > 0L } ?: nowMs
        ) ?: SongComment(
            commentId = nowMs,
            userName = "我",
            avatarUrl = "",
            content = fallbackContent,
            likedCount = 0L,
            timeStr = "刚刚",
            timeMs = nowMs
        )
        return Result.success(result)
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

    /**
     * 双接口并发搜歌：
     * 1. /weapi/cloudsearch/get/web（新接口，元数据全但会屏蔽大量无版权原唱）
     * 2. /weapi/search/get（旧接口，保留被隐藏的无版权原唱灰歌条目）
     * 合并去重后对旧接口捞出的灰歌批量补全高清封面，并按原唱优先重排置顶。
     */
    suspend fun searchSongs(keyword: String, limit: Int = 30): List<Track> = coroutineScope {
        val cloudDeferred = async { searchSongsByPath("/weapi/cloudsearch/get/web", keyword, limit) }
        val legacyDeferred = async { searchSongsByPath("/weapi/search/get", keyword, limit) }
        val cloudTracks = cloudDeferred.await()
        val legacyTracks = legacyDeferred.await()

        if (cloudTracks.isEmpty() && legacyTracks.isEmpty()) return@coroutineScope emptyList()

        val cloudIds = cloudTracks.mapTo(HashSet()) { it.id }
        val needDetailIds = legacyTracks
            .filter { it.id !in cloudIds || it.coverUrl.isBlank() }
            .map { it.id }
            .distinct()
            .take(40)
        val enrichedMap = if (needDetailIds.isNotEmpty()) {
            runCatching { getSongsDetail(needDetailIds) }
                .getOrDefault(emptyList())
                .associateBy { it.id }
        } else {
            emptyMap()
        }

        val merged = LinkedHashMap<Long, Track>(cloudTracks.size + legacyTracks.size)
        cloudTracks.forEach { t ->
            merged[t.id] = if (t.coverUrl.isBlank()) enrichedMap[t.id] ?: t else t
        }
        legacyTracks.forEach { t ->
            if (!merged.containsKey(t.id)) {
                merged[t.id] = enrichedMap[t.id] ?: t
            }
        }

        OriginalTrackMatcher.rankSearchResults(keyword, merged.values.toList())
    }

    private suspend fun searchSongsByPath(path: String, keyword: String, limit: Int): List<Track> {
        val obj = postWeApi(
            path,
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

    // ==================== 歌手搜索、主页、专辑与关注 ====================

    suspend fun searchArtists(keyword: String, limit: Int = 20): List<ArtistBrief> {
        val obj = postWeApi(
            "/weapi/cloudsearch/get/web",
            buildJsonObject {
                put("s", keyword)
                put("type", 100)
                put("limit", limit)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptyList()
        val result = obj["result"] as? JsonObject ?: return emptyList()
        val arr = result["artists"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseArtistBrief) }
    }

    suspend fun getArtistHome(artistId: Long): ArtistDetail? {
        val obj = postWeApi("/weapi/v1/artist/$artistId", buildJsonObject {}) ?: return null
        val artistObj = obj["artist"] as? JsonObject ?: return null
        val brief = parseArtistBrief(artistObj) ?: return null
        val hotSongs = (obj["hotSongs"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
            .orEmpty()
        return ArtistDetail(
            artist = brief,
            briefDesc = artistObj.str("briefDesc").orEmpty(),
            hotSongs = hotSongs,
            followed = artistObj.bool("followed")
        )
    }

    suspend fun getArtistSongsRaw(
        artistId: Long,
        offset: Int = 0,
        limit: Int = 100
    ): Pair<List<Track>, Boolean> {
        val obj = postWeApi(
            "/weapi/v1/artist/songs",
            buildJsonObject {
                put("id", artistId)
                put("private_cloud", "true")
                put("work_type", 1)
                put("order", "hot")
                put("offset", offset)
                put("limit", limit)
            }
        ) ?: return emptyList<Track>() to false
        val songsArr = obj["songs"] as? JsonArray ?: return emptyList<Track>() to false
        val parsed = songsArr.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
        val more = obj.bool("more")
        return parsed to more
    }

    suspend fun getArtistSongs(
        artistId: Long,
        offset: Int = 0,
        limit: Int = 50
    ): Pair<List<Track>, Boolean> {
        val (parsed, more) = getArtistSongsRaw(artistId, offset, limit)
        if (parsed.isEmpty()) return emptyList<Track>() to more
        // 部分歌手全部歌曲接口返回的曲目缺少封面，若发现缺封面则按 ID 批量补全详情
        val needHydrate = parsed.any { it.coverUrl.isBlank() }
        if (!needHydrate) return parsed to more
        val hydrated = getSongsDetail(parsed.map { it.id })
        val result = if (hydrated.isNotEmpty()) hydrated else parsed
        return result to more
    }

    suspend fun getArtistAlbums(
        artistId: Long,
        offset: Int = 0,
        limit: Int = 30
    ): Pair<List<AlbumSummary>, Boolean> {
        val obj = postWeApi(
            "/weapi/artist/albums/$artistId",
            buildJsonObject {
                put("limit", limit)
                put("offset", offset)
                put("total", true)
            }
        ) ?: return emptyList<AlbumSummary>() to false
        val arr = obj["hotAlbums"] as? JsonArray ?: return emptyList<AlbumSummary>() to false
        val list = arr.mapNotNull { (it as? JsonObject)?.let(::parseAlbumSummary) }
        return list to obj.bool("more")
    }

    suspend fun getAlbumDetail(albumId: Long): AlbumDetail? {
        val obj = postWeApi("/weapi/v1/album/$albumId", buildJsonObject {}) ?: return null
        val albumObj = obj["album"] as? JsonObject ?: return null
        val summary = parseAlbumSummary(albumObj) ?: return null
        val songs = (obj["songs"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
            .orEmpty()
        return AlbumDetail(
            album = summary,
            description = albumObj.str("description").orEmpty(),
            tracks = songs
        )
    }

    suspend fun getSubscribedArtists(limit: Int = 20): List<ArtistBrief> {
        val obj = postWeApi(
            "/weapi/artist/sublist",
            buildJsonObject {
                put("limit", limit)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptyList()
        val arr = obj["data"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseArtistBrief) }
    }

    suspend fun getTopArtists(limit: Int = 12): List<ArtistBrief> {
        val obj = postWeApi(
            "/weapi/artist/top",
            buildJsonObject {
                put("limit", limit)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptyList()
        val arr = obj["artists"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseArtistBrief) }
    }

    suspend fun getSubscribedArtistIds(): Set<Long> {
        val obj = postWeApi(
            "/weapi/artist/sublist",
            buildJsonObject {
                put("limit", 100)
                put("offset", 0)
                put("total", true)
            }
        ) ?: return emptySet()
        val arr = obj["data"] as? JsonArray ?: return emptySet()
        return arr.mapNotNull { (it as? JsonObject)?.long("id")?.takeIf { id -> id > 0L } }.toSet()
    }

    suspend fun setArtistSubscribed(artistId: Long, subscribe: Boolean): Result<Unit> {
        val path = if (subscribe) "/weapi/artist/sub" else "/weapi/artist/unsub"
        val obj = postWeApi(
            path,
            buildJsonObject {
                put("artistId", artistId)
                put("artistIds", "[$artistId]")
            }
        ) ?: return Result.failure(IllegalStateException("网络异常，请稍后重试"))
        val code = obj.int("code", -1)
        return if (code == 200) {
            Result.success(Unit)
        } else {
            val msg = obj.str("message") ?: obj.str("msg") ?: "操作失败（错误码 $code）"
            Result.failure(IllegalStateException(msg))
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
                val raw = resp.body?.string() ?: return null
                val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                if (resp.isSuccessful) parsed else parsed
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
        val artistBriefs = artistsArr
            ?.mapNotNull { el ->
                val a = el as? JsonObject ?: return@mapNotNull null
                val name = a.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ArtistBrief(id = a.long("id"), name = name)
            }
            .orEmpty()
        val artists = artistBriefs.joinToString(" / ") { it.name }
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
            fee = obj.int("fee"),
            artists = artistBriefs
        )
    }

    private fun parseArtistBrief(obj: JsonObject): ArtistBrief? {
        val id = obj.long("id")
        if (id <= 0L) return null
        val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return null
        val aliasArr = (obj["alias"] as? JsonArray) ?: (obj["alia"] as? JsonArray)
        val alias = aliasArr
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            ?.joinToString(" / ")
            .orEmpty()
        val avatar = normalizeImageUrl(obj.str("img1v1Url")?.takeIf { it.isNotBlank() } ?: obj.str("picUrl"))
        return ArtistBrief(
            id = id,
            name = name,
            avatarUrl = avatar,
            alias = alias,
            musicSize = obj.int("musicSize"),
            albumSize = obj.int("albumSize")
        )
    }

    private fun parseAlbumSummary(obj: JsonObject): AlbumSummary? {
        val id = obj.long("id")
        if (id <= 0L) return null
        val name = obj.str("name").orEmpty()
        val artistObj = obj["artist"] as? JsonObject
        val artistsArr = obj["artists"] as? JsonArray
        val artistName = artistObj?.str("name")?.takeIf { it.isNotBlank() }
            ?: artistsArr?.mapNotNull { (it as? JsonObject)?.str("name") }?.joinToString(" / ").orEmpty()
        val artistId = artistObj?.long("id")?.takeIf { it > 0L }
            ?: (artistsArr?.firstOrNull() as? JsonObject)?.long("id")
            ?: 0L
        return AlbumSummary(
            id = id,
            name = name,
            coverUrl = normalizeImageUrl(obj.str("picUrl")),
            artistName = artistName.ifBlank { "未知歌手" },
            artistId = artistId,
            publishTimeMs = obj.long("publishTime"),
            size = obj.int("size")
        )
    }

    private fun parseComment(el: JsonElement, isHot: Boolean): SongComment? {
        val obj = el as? JsonObject ?: return null
        val commentId = obj.long("commentId")
        if (commentId <= 0L) return null
        val user = obj["user"] as? JsonObject
        val ipObj = obj["ipLocation"] as? JsonObject
        val floorObj = obj["showFloorComment"] as? JsonObject
        val beRepliedArr = obj["beReplied"] as? JsonArray
        val repliedTo = beRepliedArr?.firstOrNull()?.let { refEl ->
            val refObj = refEl as? JsonObject ?: return@let null
            val refContent = refObj.str("content")?.takeIf { it.isNotBlank() } ?: return@let null
            val refUser = refObj["user"] as? JsonObject
            RepliedCommentRef(
                commentId = refObj.long("beRepliedCommentId"),
                userName = refUser?.str("nickname").orEmpty(),
                content = refContent
            )
        }
        return SongComment(
            commentId = commentId,
            userName = user?.str("nickname") ?: "网易云用户",
            avatarUrl = normalizeImageUrl(user?.str("avatarUrl")),
            content = obj.str("content").orEmpty(),
            likedCount = obj.long("likedCount"),
            timeStr = obj.str("timeStr").orEmpty(),
            timeMs = obj.long("time"),
            isHot = isHot,
            liked = obj.bool("liked"),
            ipLocation = ipObj?.str("location").orEmpty(),
            replyCount = floorObj?.int("replyCount") ?: 0,
            repliedTo = repliedTo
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

    private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: default
}
