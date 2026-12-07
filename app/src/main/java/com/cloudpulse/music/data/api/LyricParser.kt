package com.cloudpulse.music.data.api

import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.LyricWord

/**
 * 歌词解析器：
 * 1. 优先解析网易云官方 YRC 逐字歌词（[lineStart,lineDur](wordStart,wordDur,0)字...），
 *    并自动对齐中文翻译（ytlrc / tlyric）；
 * 2. 若无有效 YRC 数据，优雅降级为标准 LRC 逐行解析，支持单行多时间戳与双语对齐。
 */
object LyricParser {

    private val TIME_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_WORD_TAG_REGEX = Regex("""\((\d+),(\d+)(?:,\d+)?\)""")

    fun parse(
        lrc: String?,
        tlyric: String? = null,
        yrc: String? = null,
        ytlrc: String? = null,
        romalrc: String? = null,
        yromalrc: String? = null
    ): List<LyricLine> {
        val transMap = parseAuxiliaryMap(ytlrc, tlyric)
        val romaMap = parseAuxiliaryMap(yromalrc, romalrc)
        if (!yrc.isNullOrBlank()) {
            val yrcLines = parseYrc(yrc, transMap, romaMap)
            if (yrcLines.isNotEmpty()) return yrcLines
        }
        if (lrc.isNullOrBlank()) return emptyList()
        val mainMap = parseSingle(lrc)

        return mainMap.entries
            .sortedBy { it.key }
            .map { (timeMs, text) ->
                val exactTrans = findAlignedText(transMap, timeMs)
                    ?.takeIf { it.isNotBlank() && it != text }
                val exactRoma = findAlignedText(romaMap, timeMs)
                    ?.takeIf { it.isNotBlank() && it != text && it != exactTrans }
                LyricLine(
                    timeMs = timeMs,
                    text = text,
                    translation = exactTrans,
                    romaji = exactRoma
                )
            }
    }

    private fun parseYrc(
        raw: String,
        transMap: Map<Long, String>,
        romaMap: Map<Long, String>
    ): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        raw.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) return@forEach
            val lineMatch = YRC_LINE_REGEX.matchEntire(trimmed) ?: return@forEach
            val lineStartMs = lineMatch.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDurMs = lineMatch.groupValues[2].toLongOrNull() ?: 0L
            val body = lineMatch.groupValues[3]
            if (body.isBlank()) return@forEach

            val tagMatches = YRC_WORD_TAG_REGEX.findAll(body).toList()
            if (tagMatches.isEmpty()) return@forEach

            val words = ArrayList<LyricWord>(tagMatches.size)
            val textBuilder = StringBuilder()
            for (i in tagMatches.indices) {
                val m = tagMatches[i]
                val wStart = m.groupValues[1].toLongOrNull() ?: continue
                val wDur = m.groupValues[2].toLongOrNull() ?: 0L
                val textStart = m.range.last + 1
                val textEnd = if (i + 1 < tagMatches.size) tagMatches[i + 1].range.first else body.length
                if (textStart >= textEnd) continue
                val wordText = body.substring(textStart, textEnd)
                if (wordText.isEmpty()) continue
                words.add(LyricWord(startMs = wStart, durationMs = wDur, text = wordText))
                textBuilder.append(wordText)
            }

            val fullText = textBuilder.toString().trim()
            if (fullText.isEmpty() || words.isEmpty()) return@forEach

            val exactTrans = findAlignedText(transMap, lineStartMs)
                ?.takeIf { it.isNotBlank() && it != fullText }
            val exactRoma = findAlignedText(romaMap, lineStartMs)
                ?.takeIf { it.isNotBlank() && it != fullText && it != exactTrans }
            lines.add(
                LyricLine(
                    timeMs = lineStartMs,
                    text = fullText,
                    translation = exactTrans,
                    durationMs = lineDurMs,
                    words = words,
                    romaji = exactRoma
                )
            )
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun parseAuxiliaryMap(primary: String?, fallback: String?): Map<Long, String> {
        val raw = when {
            !primary.isNullOrBlank() -> primary
            !fallback.isNullOrBlank() -> fallback
            else -> return emptyMap()
        }
        return parseSingle(raw)
    }

    private fun findAlignedText(auxMap: Map<Long, String>, timeMs: Long): String? {
        if (auxMap.isEmpty()) return null
        return auxMap[timeMs]
            ?: auxMap.entries
                .asSequence()
                .map { it.value to kotlin.math.abs(it.key - timeMs) }
                .filter { it.second <= 450L }
                .minByOrNull { it.second }
                ?.first
    }

    private fun parseSingle(raw: String): Map<Long, String> {
        val result = LinkedHashMap<Long, String>()
        raw.lineSequence().forEach { line ->
            val matches = TIME_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = line.replace(TIME_REGEX, "").trim()
            if (text.isEmpty()) return@forEach
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val millis = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                val totalMs = min * 60_000L + sec * 1_000L + millis
                result[totalMs] = text
            }
        }
        return result
    }
}
