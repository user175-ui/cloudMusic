package com.cloudpulse.music.data.api

import com.cloudpulse.music.data.model.LyricLine

/**
 * 标准 LRC 歌词解析器：支持单行多时间戳与原文/中文翻译双语精准对齐。
 */
object LyricParser {

    private val TIME_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]""")

    fun parse(lrc: String?, tlyric: String? = null): List<LyricLine> {
        if (lrc.isNullOrBlank()) return emptyList()
        val mainMap = parseSingle(lrc)
        val transMap = if (!tlyric.isNullOrBlank()) parseSingle(tlyric) else emptyMap()

        return mainMap.entries
            .sortedBy { it.key }
            .map { (timeMs, text) ->
                val exactTrans = transMap[timeMs]
                    ?: transMap.entries.firstOrNull { kotlin.math.abs(it.key - timeMs) <= 450L }?.value
                LyricLine(
                    timeMs = timeMs,
                    text = text,
                    translation = exactTrans?.takeIf { it.isNotBlank() && it != text }
                )
            }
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
