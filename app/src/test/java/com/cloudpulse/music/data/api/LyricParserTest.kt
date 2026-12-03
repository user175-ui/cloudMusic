package com.cloudpulse.music.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

        assertEquals(42_000L, lines[1].timeMs)
        assertEquals("I am the night voyager", lines[1].translation)

        assertEquals(80_000L, lines[2].timeMs)
        assertEquals("我是夜航星", lines[2].text)
        assertNull(lines[2].translation)

        assertEquals(125_100L, lines[3].timeMs)
    }
}
