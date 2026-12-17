package com.cloudpulse.music.data.fallback

import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginalTrackMatcherTest {

    private fun sampleJayTrack(title: String = "晴天", durationMs: Long = 269_000L): Track = Track(
        id = 186016L,
        title = title,
        artist = "周杰伦",
        album = "叶惠美",
        coverUrl = "",
        durationMs = durationMs,
        artists = listOf(ArtistBrief(id = 6452L, name = "周杰伦"))
    )

    private fun cand(
        bvid: String,
        title: String,
        author: String = "音乐搬运君",
        durationMs: Long = 269_000L,
        playCount: Long = 100_000L
    ) = FallbackCandidate(
        provider = AudioSourceProvider.BILIBILI,
        externalId = bvid,
        title = title,
        author = author,
        durationMs = durationMs,
        playCount = playCount
    )

    @Test
    fun `pickBest prefers exact original over cover piano live and compilation`() {
        val track = sampleJayTrack()
        val candidates = listOf(
            cand("BV1cover", "【女生翻唱】周杰伦《晴天》温柔 Cover", durationMs = 270_000L, playCount = 900_000L),
            cand("BV1piano", "周杰伦 晴天 钢琴版 纯音乐", durationMs = 268_000L, playCount = 500_000L),
            cand("BV1live", "周杰伦 晴天 2024演唱会 Live 现场版", durationMs = 271_000L, playCount = 800_000L),
            cand("BV1hour", "周杰伦 晴天 1小时单曲循环", durationMs = 3_600_000L, playCount = 600_000L),
            cand("BV1orig", "<em class=\"keyword\">周杰伦</em> - <em class=\"keyword\">晴天</em> [Hi-Res无损原唱]", durationMs = 269_000L, playCount = 50_000L)
        )

        val best = OriginalTrackMatcher.pickBest(track, candidates)
        assertNotNull(best)
        assertEquals("BV1orig", best?.externalId)
        assertTrue((best?.matchScore ?: 0) >= OriginalTrackMatcher.AUTO_ACCEPT_THRESHOLD)
    }

    @Test
    fun `pickBest returns null when only covers or unrelated long videos exist`() {
        val track = sampleJayTrack()
        val candidates = listOf(
            cand("BV1a", "晴天 翻唱 Cover", durationMs = 269_000L),
            cand("BV1b", "周杰伦 晴天 伴奏 KTV版", durationMs = 269_000L),
            cand("BV1c", "周杰伦 晴天 超长剧情版MV合集", durationMs = 420_000L)
        )

        assertNull(OriginalTrackMatcher.pickBest(track, candidates))
    }

    @Test
    fun `live original track does not penalize live candidate`() {
        val liveTrack = sampleJayTrack(title = "晴天 (Live)", durationMs = 285_000L)
        val candidate = cand("BV1liveOk", "周杰伦 - 晴天 (Live) 官方音源", durationMs = 286_000L)

        val best = OriginalTrackMatcher.pickBest(liveTrack, listOf(candidate))
        assertNotNull(best)
        assertEquals("BV1liveOk", best?.externalId)
    }

    @Test
    fun `stripHtml and normalizeText handle fullwidth and punctuation`() {
        val stripped = OriginalTrackMatcher.stripHtml("<em class=\"keyword\">晴天</em> &amp; 七里香")
        assertEquals("晴天 & 七里香", stripped)
        assertEquals("jaychou晴天", OriginalTrackMatcher.normalizeText("ＪＡＹ　Ｃｈｏｕ - 《晴天》"))
    }

    @Test
    fun `rankSearchResults pins original track above covers and dj remixes`() {
        val cover = Track(1L, "晴天 (翻唱版)", "某翻唱歌手", "", "", 260_000L)
        val dj = Track(2L, "晴天 (DJ版)", "DJ阿伟", "", "", 240_000L)
        val original = sampleJayTrack(title = "晴天")

        val ranked = OriginalTrackMatcher.rankSearchResults("周杰伦 晴天", listOf(cover, dj, original))
        assertEquals(original.id, ranked.first().id)
    }

    @Test
    fun `rankSearchResults keeps derivative version when explicitly searched`() {
        val piano = Track(3L, "晴天 (钢琴版)", "钢琴演奏", "", "", 260_000L)
        val original = sampleJayTrack(title = "晴天")

        val ranked = OriginalTrackMatcher.rankSearchResults("晴天 钢琴版", listOf(original, piano))
        assertEquals(piano.id, ranked.first().id)
    }
}
