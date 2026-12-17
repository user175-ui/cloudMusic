package com.cloudpulse.music.data.fallback

import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.Track
import kotlin.math.abs

/**
 * 纯 Kotlin 原唱匹配与打分过滤引擎：
 * 结合歌名归一化、歌手匹配、时长强校验与非原唱黑名单，最大化命中完整原唱、剔除翻唱/伴奏/Live/串烧。
 */
object OriginalTrackMatcher {

    const val AUTO_ACCEPT_THRESHOLD = 55
    private const val HARD_DURATION_DIFF_LIMIT_SEC = 60L

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val PAREN_CONTENT_REGEX = Regex("[（(【\\[][^）)】\\]]*[）)】\\]]")
    private val PUNCT_SPACE_REGEX = Regex("[\\p{Punct}\\p{IsPunctuation}\\s·•—–-]+")
    private val ARTIST_SPLIT_REGEX = Regex("[/、,&，]+")

    /** 若原曲标题本身不含这些词，而候选标题包含，则强判定为非原唱。 */
    private val HARD_REJECT_KEYWORDS = listOf(
        "翻唱", "cover", "翻弹", "翻奏", "翻跳", "翻唱版",
        "女生版", "男生版", "戏腔", "ai翻唱", "ai孙燕姿", "ai翻",
        "伴奏", "消音", "卡拉ok", "ktv版", "纯音乐", "钢琴版", "吉他版", "指弹", "钢琴纯音乐",
        "dj", "remix", "变速", "升调", "降调", "慢放", "0.8x", "0.85x", "1.2x", "spedup", "nightcore",
        "教学", "乐评", "解析", "reaction", "串烧", "合集", "歌单", "循环", "1小时", "一小时", "两小时", "鬼畜", "舞蹈"
    )

    /** 若原曲标题本身不含现场标记，而候选包含，则重度扣分（手动换源可见，自动匹配基本排除）。 */
    private val SOFT_PENALTY_KEYWORDS = listOf(
        "live", "现场", "演唱会", "音乐节", "清唱", "弹唱", "合唱", "剪辑", "混剪", "bgm"
    )

    /** 偏向官方/无损原唱的正向信号词。 */
    private val POSITIVE_ORIGINAL_KEYWORDS = listOf(
        "原唱", "原版", "官方", "官方音源", "音源", "无损", "hires", "hi-res", "flac", "纯享", "cd音质", "高音质", "完整版"
    )

    fun stripHtml(raw: String): String = raw
        .replace(HTML_TAG_REGEX, "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .trim()

    fun normalizeText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            // 全角 ASCII 转半角
            val converted = when (ch.code) {
                in 0xFF01..0xFF5E -> (ch.code - 0xFEE0).toChar()
                0x3000 -> ' '
                else -> ch
            }
            sb.append(converted.lowercaseChar())
        }
        return sb.toString().replace(PUNCT_SPACE_REGEX, "")
    }

    fun extractCoreTitle(rawTitle: String): String {
        val stripped = rawTitle.replace(PAREN_CONTENT_REGEX, "").trim()
        return if (stripped.isNotEmpty()) stripped else rawTitle.trim()
    }

    fun extractArtistTokens(track: Track): List<String> {
        val tokens = linkedSetOf<String>()
        track.artists.forEach { brief ->
            val norm = normalizeText(brief.name)
            if (norm.length >= 2 || brief.name.trim().length == 1) tokens.add(norm)
        }
        if (tokens.isEmpty() && track.artist.isNotBlank()) {
            track.artist.split(ARTIST_SPLIT_REGEX).forEach { part ->
                val norm = normalizeText(part)
                if (norm.isNotEmpty()) tokens.add(norm)
            }
        }
        return tokens.toList()
    }

    /**
     * 对候选列表逐项打分并按原唱匹配度降序返回（保留所有合法候选供手动换源弹窗使用）。
     */
    fun rankCandidates(track: Track, candidates: List<FallbackCandidate>): List<FallbackCandidate> {
        if (candidates.isEmpty()) return emptyList()
        return candidates
            .map { candidate -> candidate.copy(matchScore = scoreCandidate(track, candidate)) }
            .sortedWith(
                compareByDescending<FallbackCandidate> { it.matchScore }
                    .thenByDescending { it.playCount }
            )
    }

    /**
     * 自动无感替补专用：返回达到录取阈值的最佳原唱候选，未达标返回 null（宁缺毋滥）。
     */
    fun pickBest(track: Track, candidates: List<FallbackCandidate>): FallbackCandidate? {
        val best = rankCandidates(track, candidates).firstOrNull() ?: return null
        return best.takeIf { it.matchScore >= AUTO_ACCEPT_THRESHOLD }
    }

    fun scoreCandidate(track: Track, candidate: FallbackCandidate): Int {
        val cleanTrackTitle = track.title.trim()
        val normTrackTitle = normalizeText(cleanTrackTitle)
        val normCoreTitle = normalizeText(extractCoreTitle(cleanTrackTitle))
        val cleanCandTitle = stripHtml(candidate.title)
        val normCandTitle = normalizeText(cleanCandTitle)
        val normCandAuthor = normalizeText(candidate.author)

        if (normCandTitle.isBlank() || normCoreTitle.isBlank()) return -100

        // 1. 歌名匹配校验
        var score = when {
            normCandTitle.contains(normTrackTitle) -> 42
            normCandTitle.contains(normCoreTitle) -> 34
            else -> return -100 // 连主歌名都不包含，直接淘汰
        }

        // 2. 歌手匹配校验
        val artistTokens = extractArtistTokens(track)
        val artistMatched = artistTokens.any { token ->
            token.isNotEmpty() && (normCandTitle.contains(token) || normCandAuthor.contains(token))
        }
        score += if (artistMatched) 28 else -15

        // 3. 时长强校验（防翻唱/串烧/长剧情 MV）
        if (track.durationMs > 0L && candidate.durationMs > 0L) {
            val diffSec = abs(candidate.durationMs - track.durationMs) / 1000L
            score += when {
                diffSec <= 3L -> 40
                diffSec <= 8L -> 26
                diffSec <= 15L -> 12
                diffSec <= 25L -> -8
                diffSec <= HARD_DURATION_DIFF_LIMIT_SEC -> -38
                else -> -90
            }
        } else if (candidate.durationMs <= 0L) {
            score -= 10
        }

        // 4. 黑名单与现场词惩罚（仅当网易云原曲本身不含对应关键词时生效）
        val lowerTrackRaw = cleanTrackTitle.lowercase()
        val lowerCandRaw = cleanCandTitle.lowercase()
        val hardHit = HARD_REJECT_KEYWORDS.any { kw ->
            val normKw = normalizeText(kw)
            !normTrackTitle.contains(normKw) && !lowerTrackRaw.contains(kw) &&
                (normCandTitle.contains(normKw) || lowerCandRaw.contains(kw))
        }
        if (hardHit) {
            score -= 75
        }

        val softHit = SOFT_PENALTY_KEYWORDS.any { kw ->
            val normKw = normalizeText(kw)
            !normTrackTitle.contains(normKw) && !lowerTrackRaw.contains(kw) &&
                (normCandTitle.contains(normKw) || lowerCandRaw.contains(kw))
        }
        if (softHit) {
            score -= 35
        }

        // 5. 正向原唱/高音质词加分
        val positiveHit = POSITIVE_ORIGINAL_KEYWORDS.any { kw ->
            val normKw = normalizeText(kw)
            normCandTitle.contains(normKw) || lowerCandRaw.contains(kw)
        }
        if (positiveHit && !hardHit) {
            score += 10
        }

        return score
    }

    /**
     * 网易云单曲搜索结果重排（用于双搜索接口合并后）：
     * - 仅当搜索词本身不含翻唱/DJ/伴奏/Live 等词时，将衍生翻唱版压后、原唱精准命中置顶；
     * - 同分段内严格保持原有排序稳定性，不打乱正常热门结果。
     */
    fun rankSearchResults(keyword: String, tracks: List<Track>): List<Track> {
        if (tracks.size <= 1) return tracks
        val cleanKeyword = keyword.trim()
        val normKeyword = normalizeText(cleanKeyword)
        if (normKeyword.isBlank()) return tracks
        val lowerKeyword = cleanKeyword.lowercase()
        val keywordTokens = cleanKeyword.split(Regex("\\s+"))
            .map { normalizeText(it) }
            .filter { it.isNotEmpty() }

        return tracks.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<Track>> { (_, track) ->
                    scoreSearchTrack(track, normKeyword, lowerKeyword, keywordTokens)
                }.thenBy { it.index }
            )
            .map { it.value }
    }

    private fun scoreSearchTrack(
        track: Track,
        normKeyword: String,
        lowerKeyword: String,
        keywordTokens: List<String>
    ): Int {
        val cleanTitle = track.title.trim()
        val normTitle = normalizeText(cleanTitle)
        val normCoreTitle = normalizeText(extractCoreTitle(cleanTitle))
        val lowerTitle = cleanTitle.lowercase()
        val artistTokens = extractArtistTokens(track)

        var score = 0

        // 1. 歌名与歌手精准匹配度
        val titleExact = normTitle == normKeyword || normCoreTitle == normKeyword
        val titleMatchedToken = keywordTokens.any { token ->
            token.length >= 2 && (normTitle == token || normCoreTitle == token)
        }
        val artistMatched = artistTokens.any { artist ->
            artist.isNotEmpty() && (normKeyword.contains(artist) || keywordTokens.any { it == artist })
        }

        when {
            titleExact -> score += 55
            titleMatchedToken && artistMatched -> score += 60
            normTitle.contains(normKeyword) || normCoreTitle.contains(normKeyword) -> score += 32
            keywordTokens.isNotEmpty() && keywordTokens.all { token ->
                normTitle.contains(token) || artistTokens.any { it.contains(token) }
            } -> score += 45
            artistMatched -> score += 15
        }

        // 2. 翻唱 / DJ / 伴奏 / Live 降权（若用户搜索词本身包含对应词则不降权）
        val hardDerivative = HARD_REJECT_KEYWORDS.any { kw ->
            val normKw = normalizeText(kw)
            !normKeyword.contains(normKw) && !lowerKeyword.contains(kw) &&
                (normTitle.contains(normKw) || lowerTitle.contains(kw))
        }
        if (hardDerivative) score -= 70

        val softDerivative = SOFT_PENALTY_KEYWORDS.any { kw ->
            val normKw = normalizeText(kw)
            !normKeyword.contains(normKw) && !lowerKeyword.contains(kw) &&
                (normTitle.contains(normKw) || lowerTitle.contains(kw))
        }
        if (softDerivative) score -= 25

        return score
    }
}
