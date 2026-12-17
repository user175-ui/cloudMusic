package com.cloudpulse.music.data.fallback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliAudioClientTest {

    @Test
    fun `parseDurationMs parses mm_ss and hh_mm_ss accurately`() {
        assertEquals(269_000L, BilibiliAudioClient.parseDurationMs("04:29"))
        assertEquals(3_735_000L, BilibiliAudioClient.parseDurationMs("1:02:15"))
        assertEquals(0L, BilibiliAudioClient.parseDurationMs(""))
        assertEquals(0L, BilibiliAudioClient.parseDurationMs("invalid"))
    }

    @Test
    fun `parseSearchCandidates extracts cleaned candidates from bilibili response`() {
        val sampleJson = """
            {
              "code": 0,
              "data": {
                "result": [
                  {
                    "bvid": "BV1xx411c7mD",
                    "title": "<em class=\"keyword\">周杰伦</em> 晴天 无损原唱",
                    "author": "官方音源站",
                    "duration": "4:29",
                    "play": 123456
                  },
                  {
                    "bvid": "",
                    "title": "无效项",
                    "author": "nobody",
                    "duration": "3:00",
                    "play": 10
                  }
                ]
              }
            }
        """.trimIndent()

        val list = BilibiliAudioClient.parseSearchCandidates(sampleJson)
        assertEquals(1, list.size)
        assertEquals("BV1xx411c7mD", list[0].externalId)
        assertEquals("周杰伦 晴天 无损原唱", list[0].title)
        assertEquals("官方音源站", list[0].author)
        assertEquals(269_000L, list[0].durationMs)
        assertEquals(123456L, list[0].playCount)
    }

    @Test
    fun `parseDashAudioStream prefers 30280 high bitrate audio stream`() {
        val playUrlJson = """
            {
              "code": 0,
              "data": {
                "dash": {
                  "audio": [
                    {
                      "id": 30216,
                      "baseUrl": "https://upos-sz.bilivideo.com/low.m4s",
                      "bandwidth": 65000
                    },
                    {
                      "id": 30280,
                      "baseUrl": "https://upos-sz.bilivideo.com/high.m4s",
                      "backupUrl": ["https://upos-hz.bilivideo.com/high.m4s"],
                      "bandwidth": 196000
                    },
                    {
                      "id": 30232,
                      "baseUrl": "https://upos-sz.bilivideo.com/mid.m4s",
                      "bandwidth": 132000
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val stream = BilibiliAudioClient.parseDashAudioStream(playUrlJson)
        assertNotNull(stream)
        assertEquals(30280, stream?.qualityId)
        assertEquals("https://upos-sz.bilivideo.com/high.m4s", stream?.url)
        assertEquals(196000, stream?.bitrateBps)
        assertEquals(1, stream?.backupUrls?.size)
    }

    @Test
    fun `parseDashAudioStream returns null on error code`() {
        assertNull(BilibiliAudioClient.parseDashAudioStream("""{"code":-404,"message":"nothing"}"""))
    }

    @Test
    fun `isBilibiliMediaHost matches bilivideo cdn domains`() {
        assertTrue(BilibiliAudioClient.isBilibiliMediaHost("upos-sz-mirrorcos.bilivideo.com"))
        assertTrue(BilibiliAudioClient.isBilibiliMediaHost("cn-gdgz-ct-01-02.bilivideo.cn"))
        assertTrue(!BilibiliAudioClient.isBilibiliMediaHost("m801.music.126.net"))
    }
}
