package com.cloudpulse.music.data.fallback

import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.FallbackCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class BilibiliAudioStream(
    val url: String,
    val backupUrls: List<String>,
    val bitrateBps: Int,
    val qualityId: Int
)

/**
 * B站公开音频流客户端（游客直连、无需登录）：
 * 1. 通过 /x/frontend/finger/spi 获取 buvid3/buvid4 规避搜索 -412 风控；
 * 2. 搜索视频并提取候选列表；
 * 3. 通过 pagelist + playurl (fnval=16 DASH) 提取最高兼容音质的纯音频流。
 */
class BilibiliAudioClient(
    private val httpClient: OkHttpClient
) {
    private val buvidMutex = Mutex()
    @Volatile private var buvidCookieHeader: String? = null

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        const val BILIBILI_REFERER = "https://www.bilibili.com/"
        const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        /** 游客态稳定可用的音频流 ID 优先级：192kbps -> 132kbps -> 64kbps。 */
        private val PREFERRED_AUDIO_IDS = listOf(30280, 30232, 30216)

        fun isBilibiliMediaHost(host: String): Boolean {
            val h = host.lowercase()
            return h.endsWith("bilivideo.com") ||
                h.endsWith("bilivideo.cn") ||
                h.endsWith("hdslb.com") ||
                h.contains("bilivideo")
        }

        /** 解析 B 站时长字符串，如 "04:29" 或 "1:02:15" -> 毫秒。 */
        fun parseDurationMs(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            val parts = raw.trim().split(":").mapNotNull { it.trim().toLongOrNull() }
            if (parts.isEmpty()) return 0L
            val seconds = when (parts.size) {
                1 -> parts[0]
                2 -> parts[0] * 60L + parts[1]
                3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
                else -> return 0L
            }
            return (seconds * 1000L).coerceAtLeast(0L)
        }

        fun parseSearchCandidates(rawJson: String): List<FallbackCandidate> {
            val root = runCatching {
                json.parseToJsonElement(rawJson) as? JsonObject
            }.getOrNull() ?: return emptyList()
            if (root.intOrDefault("code", -1) != 0) return emptyList()
            val data = root["data"] as? JsonObject ?: return emptyList()
            val results = data["result"] as? JsonArray ?: return emptyList()

            return results.mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val bvid = item.str("bvid").orEmpty().trim()
                if (bvid.isBlank()) return@mapNotNull null
                val title = OriginalTrackMatcher.stripHtml(item.str("title").orEmpty())
                if (title.isBlank()) return@mapNotNull null
                val author = item.str("author").orEmpty().trim()
                val durationMs = parseDurationMs(item.str("duration"))
                val playCount = item.longOrDefault("play", 0L)
                FallbackCandidate(
                    provider = AudioSourceProvider.BILIBILI,
                    externalId = bvid,
                    cid = 0L,
                    title = title,
                    author = author,
                    durationMs = durationMs,
                    playCount = playCount
                )
            }
        }

        fun parseDashAudioStream(rawJson: String): BilibiliAudioStream? {
            val root = runCatching {
                json.parseToJsonElement(rawJson) as? JsonObject
            }.getOrNull() ?: return null
            if (root.intOrDefault("code", -1) != 0) return null
            val data = root["data"] as? JsonObject ?: return null
            val dash = data["dash"] as? JsonObject ?: return null
            val audioList = (dash["audio"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                .orEmpty()
            if (audioList.isEmpty()) return null

            val chosen = PREFERRED_AUDIO_IDS.firstNotNullOfOrNull { targetId ->
                audioList.firstOrNull { it.intOrDefault("id", 0) == targetId }
            } ?: audioList.maxByOrNull { it.intOrDefault("bandwidth", 0) }
                ?: return null

            val primaryUrl = (chosen.str("baseUrl") ?: chosen.str("base_url"))
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val backups = ((chosen["backupUrl"] as? JsonArray) ?: (chosen["backup_url"] as? JsonArray))
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
                .orEmpty()

            return BilibiliAudioStream(
                url = primaryUrl,
                backupUrls = backups,
                bitrateBps = chosen.intOrDefault("bandwidth", 192_000),
                qualityId = chosen.intOrDefault("id", 30280)
            )
        }

        private fun JsonObject.str(key: String): String? =
            runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

        private fun JsonObject.intOrDefault(key: String, default: Int): Int =
            runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull() ?: default

        private fun JsonObject.longOrDefault(key: String, default: Long): Long =
            runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull() ?: default
    }

    suspend fun searchCandidates(keyword: String, pageSize: Int = 20): List<FallbackCandidate> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank()) return@withContext emptyList()
            val cookie = ensureBuvidCookie()
            val url = "https://api.bilibili.com/x/web-interface/search/type".toHttpUrl().newBuilder()
                .addQueryParameter("search_type", "video")
                .addQueryParameter("keyword", keyword)
                .addQueryParameter("page", "1")
                .addQueryParameter("page_size", pageSize.coerceIn(5, 30).toString())
                .build()
            val body = executeGet(url.toString(), cookie) ?: return@withContext emptyList()
            parseSearchCandidates(body)
        }

    suspend fun fetchPrimaryCid(bvid: String): Long = withContext(Dispatchers.IO) {
        if (bvid.isBlank()) return@withContext 0L
        val cookie = ensureBuvidCookie()
        val url = "https://api.bilibili.com/x/player/pagelist".toHttpUrl().newBuilder()
            .addQueryParameter("bvid", bvid)
            .build()
        val body = executeGet(url.toString(), cookie) ?: return@withContext 0L
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return@withContext 0L
        if (root.intOrDefault("code", -1) != 0) return@withContext 0L
        val first = (root["data"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@withContext 0L
        first.longOrDefault("cid", 0L)
    }

    suspend fun fetchAudioStream(bvid: String, cid: Long): BilibiliAudioStream? =
        withContext(Dispatchers.IO) {
            if (bvid.isBlank() || cid <= 0L) return@withContext null
            val cookie = ensureBuvidCookie()
            val url = "https://api.bilibili.com/x/player/playurl".toHttpUrl().newBuilder()
                .addQueryParameter("bvid", bvid)
                .addQueryParameter("cid", cid.toString())
                .addQueryParameter("fnval", "16")
                .addQueryParameter("fourk", "0")
                .build()
            val body = executeGet(url.toString(), cookie) ?: return@withContext null
            parseDashAudioStream(body)
        }

    private suspend fun ensureBuvidCookie(): String {
        buvidCookieHeader?.let { return it }
        return buvidMutex.withLock {
            buvidCookieHeader?.let { return@withLock it }
            val body = executeGet("https://api.bilibili.com/x/frontend/finger/spi", cookie = null)
            val parsed = body?.let { raw ->
                runCatching {
                    val root = json.parseToJsonElement(raw) as? JsonObject
                    val data = root?.get("data") as? JsonObject
                    val b3 = data?.str("b_3").orEmpty()
                    val b4 = data?.str("b_4").orEmpty()
                    buildList {
                        if (b3.isNotBlank()) add("buvid3=$b3")
                        if (b4.isNotBlank()) add("buvid4=$b4")
                    }.joinToString("; ")
                }.getOrNull()
            }.orEmpty()
            val finalCookie = parsed.ifBlank { "buvid3=0" }
            buvidCookieHeader = finalCookie
            finalCookie
        }
    }

    private fun executeGet(url: String, cookie: String?): String? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Referer", BILIBILI_REFERER)
            .header("Accept", "application/json, text/plain, */*")
            .get()
        if (!cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
        }
        return runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }
}
