package com.cloudpulse.music.data.api

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.cloudpulse.music.data.model.BannerTargetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class NeteaseDiscoverApiTest {

    private lateinit var server: MockWebServer
    private lateinit var client: NeteaseApiClient

    private class InMemoryPrefsDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val cookieJar = PersistentCookieJar(InMemoryPrefsDataStore())
        val base = server.url("").toString().removeSuffix("/")
        client = NeteaseApiClient(
            httpClient = OkHttpClient(),
            cookieJar = cookieJar,
            baseUrl = base,
            eapiBaseUrl = base
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun getDiscoverBanners_filtersExternalAdsAndMapsMusicTargets() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "banners": [
                    {
                      "bannerId": "b_album",
                      "pic": "http://p1.music.126.net/album.jpg",
                      "targetId": 9901,
                      "targetType": 10,
                      "typeTitle": "新碟首发"
                    },
                    {
                      "bannerId": "b_ad_url",
                      "pic": "https://p1.music.126.net/ad.jpg",
                      "targetId": 9902,
                      "targetType": 1000,
                      "url": "https://music.163.com/m/at/promo",
                      "typeTitle": "活动"
                    },
                    {
                      "bannerId": "b_mall",
                      "pic": "https://p1.music.126.net/mall.jpg",
                      "targetId": 9903,
                      "targetType": 3000,
                      "typeTitle": "数字专辑"
                    },
                    {
                      "bannerId": "b_song",
                      "pic": "https://p1.music.126.net/song.jpg",
                      "targetId": 186016,
                      "targetType": 1,
                      "typeTitle": "新歌首发"
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val banners = client.getDiscoverBanners()
        assertEquals(2, banners.size)
        assertEquals(BannerTargetType.ALBUM, banners[0].targetType)
        assertEquals(9901L, banners[0].targetId)
        assertEquals("https://p1.music.126.net/album.jpg", banners[0].imageUrl)
        assertEquals("新碟首发", banners[0].typeTitle)
        assertEquals(BannerTargetType.SONG, banners[1].targetType)
        assertEquals(186016L, banners[1].targetId)
    }

    @Test
    fun getToplistsSummary_parsesFirstTrackSubtitle() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "list": [
                    {
                      "id": 19723756,
                      "name": "黑胶VIP热歌榜",
                      "coverImgUrl": "http://p2.music.126.net/vip.jpg",
                      "trackCount": 100,
                      "playCount": 5200000,
                      "updateFrequency": "每天更新",
                      "tracks": [
                        { "first": "我不难过", "second": "孙燕姿" }
                      ]
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val lists = client.getToplistsSummary()
        assertEquals(1, lists.size)
        assertEquals("黑胶VIP热歌榜", lists[0].playlist.name)
        assertEquals("我不难过 - 孙燕姿", lists[0].firstTrackLine)
        assertEquals("https://p2.music.126.net/vip.jpg", lists[0].playlist.coverUrl)
    }

    @Test
    fun getCloudTotalListenSeconds_parsesTotalDuration() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"code":200,"data":{"totalDuration":864000}}"""
            )
        )
        assertEquals(864000L, client.getCloudTotalListenSeconds())
    }

    @Test
    fun getCloudRecentSongs_parsesTrackAndPlayTime() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "data": {
                    "list": [
                      {
                        "playTime": 1733300000000,
                        "data": {
                          "id": 209999,
                          "name": "沙龙",
                          "ar": [{ "id": 2116, "name": "陈奕迅" }],
                          "al": { "name": "H3M", "picUrl": "http://p1.music.126.net/h3m.jpg" },
                          "dt": 276000,
                          "fee": 1
                        }
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        val recent = client.getCloudRecentSongs(300)
        assertEquals(1, recent.size)
        assertEquals("沙龙", recent[0].first.title)
        assertEquals("陈奕迅", recent[0].first.artist)
        assertEquals(1733300000000L, recent[0].second)
    }

    @Test
    fun scrobbleTrack_returnsTrueOn200() = runTest {
        server.enqueue(MockResponse().setBody("""{"code":200,"data":"success"}"""))
        assertEquals(true, client.scrobbleTrack(209999L, 123456L, 180))
    }
}
