package com.cloudpulse.music.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricParserTest {

    @Test
    fun parse_alignsMainLyricsWithTranslationsAndMultiTimestamps() {
        val mainLrc = """
            [00:12.50]点亮这束微弱的光
            [00:42.00][01:20.00]我是夜航星
            [02:05.100]终有一天我们会重逢
        """.trimIndent()

        val transLrc = """
            [00:12.50]Light up this faint beam
            [00:42.20]I am the night voyager
        """.trimIndent()

        val lines = LyricParser.parse(mainLrc, transLrc)
        assertEquals(4, lines.size)
        assertEquals(12_500L, lines[0].timeMs)
        assertEquals("点亮这束微弱的光", lines[0].text)
        assertEquals("Light up this faint beam", lines[0].translation)
        assertFalse(lines[0].hasWordTimings)

        assertEquals(42_000L, lines[1].timeMs)
        assertEquals("I am the night voyager", lines[1].translation)

        assertEquals(80_000L, lines[2].timeMs)
        assertEquals("我是夜航星", lines[2].text)
        assertNull(lines[2].translation)

        assertEquals(125_100L, lines[3].timeMs)
    }

    @Test
    fun parse_prefersYrcWordTimingsAndAlignsTranslation() {
        val yrc = """
            {"t":0,"c":[{"tx":"作词: "},{"tx":"测试"}]}
            [12500,2400](12500,400,0)点(12900,500,0)亮(13400,700,0)星(14100,800,0)光
            [16000,1800](16000,600,0)Hello (16600,1200,0)(World)
        """.trimIndent()

        val ytlrc = """
            [00:12.55]Light up the starlight
            [00:16.00]你好世界
        """.trimIndent()

        val fallbackLrc = "[00:12.50]旧版逐行歌词"

        val lines = LyricParser.parse(lrc = fallbackLrc, tlyric = null, yrc = yrc, ytlrc = ytlrc)
        assertEquals(2, lines.size)

        val first = lines[0]
        assertTrue(first.hasWordTimings)
        assertEquals(12_500L, first.timeMs)
        assertEquals(2_400L, first.durationMs)
        assertEquals("点亮星光", first.text)
        assertEquals("Light up the starlight", first.translation)
        assertEquals(4, first.words.size)
        assertEquals("亮", first.words[1].text)
        assertEquals(12_900L, first.words[1].startMs)
        assertEquals(500L, first.words[1].durationMs)

        val second = lines[1]
        assertEquals("Hello (World)", second.text)
        assertEquals(2, second.words.size)
        assertEquals("Hello ", second.words[0].text)
        assertEquals("(World)", second.words[1].text)
        assertEquals("你好世界", second.translation)
    }

    @Test
    fun parse_fallsBackToLrcWhenYrcHasNoValidLines() {
        val invalidYrc = """{"t":0,"c":[{"tx":"纯元数据"}]}"""
        val lrc = "[00:10.00]普通逐行歌词"

        val lines = LyricParser.parse(lrc = lrc, tlyric = null, yrc = invalidYrc, ytlrc = null)
        assertEquals(1, lines.size)
        assertEquals("普通逐行歌词", lines[0].text)
        assertFalse(lines[0].hasWordTimings)
    }

    @Test
    fun parse_alignsRomajiForBothYrcAndLrcAndSkipsDuplicateText() {
        val yrc = "[10000,1500](10000,500,0)夜(10500,500,0)に(11000,500,0)駆ける"
        val ytlrc = "[00:10.00]向夜晚奔去"
        val yromalrc = "[00:10.12]yo ru ni ka ke ru"

        val yrcLines = LyricParser.parse(
            lrc = null,
            tlyric = null,
            yrc = yrc,
            ytlrc = ytlrc,
            yromalrc = yromalrc
        )
        assertEquals(1, yrcLines.size)
        assertEquals("yo ru ni ka ke ru", yrcLines[0].romaji)
        assertEquals("向夜晚奔去", yrcLines[0].translation)

        val lrc = "[00:20.00]Hello\n[00:25.00]夢灯籠"
        val romalrc = "[00:20.00]Hello\n[00:25.20]yu me tou rou"
        val lrcLines = LyricParser.parse(lrc = lrc, romalrc = romalrc)
        assertEquals(2, lrcLines.size)
        assertNull(lrcLines[0].romaji)
        assertEquals("yu me tou rou", lrcLines[1].romaji)
    }
}
