package com.cloudpulse.music.data.api

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.cloudpulse.music.data.model.CommentSortType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NeteaseCommentApiTest {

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
    fun getSongCommentsPage_parsesNewApiHotAndLatestWithCursorAndFloorMeta() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "data": {
                    "totalCount": 12345,
                    "hasMore": true,
                    "cursor": "1700000000000",
                    "comments": [
                      {
                        "commentId": 1001,
                        "content": "副歌一响直接起鸡皮疙瘩",
                        "likedCount": 888,
                        "liked": true,
                        "time": 1700000005000,
                        "timeStr": "昨天 21:30",
                        "user": {
                          "nickname": "云村乐迷",
                          "avatarUrl": "http://p1.music.126.net/a.jpg"
                        },
                        "ipLocation": { "location": "北京" },
                        "showFloorComment": { "replyCount": 14 }
                      },
                      {
                        "commentId": 1002,
                        "content": "同意楼上！",
                        "likedCount": 23,
                        "liked": false,
                        "time": 1700000000000,
                        "timeStr": "1小时前",
                        "user": {
                          "nickname": "听歌人",
                          "avatarUrl": "https://p1.music.126.net/b.jpg"
                        },
                        "beReplied": [
                          {
                            "beRepliedCommentId": 1001,
                            "content": "副歌一响直接起鸡皮疙瘩",
                            "user": { "nickname": "云村乐迷" }
                          }
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val page = client.getSongCommentsPage(
            songId = 186016L,
            sortType = CommentSortType.HOT,
            pageNo = 1,
            pageSize = 20,
            cursor = "0"
        )

        assertEquals(12345L, page.totalCount)
        assertTrue(page.hasMore)
        assertEquals("1700000000000", page.cursor)
        assertEquals(2, page.nextPageNo)
        assertEquals(2, page.comments.size)

        val first = page.comments[0]
        assertEquals(1001L, first.commentId)
        assertEquals("云村乐迷", first.userName)
        assertEquals("https://p1.music.126.net/a.jpg", first.avatarUrl)
        assertTrue(first.liked)
        assertTrue(first.isHot)
        assertEquals("北京", first.ipLocation)
        assertEquals(14, first.replyCount)

        val second = page.comments[1]
        assertNotNull(second.repliedTo)
        assertEquals(1001L, second.repliedTo?.commentId)
        assertEquals("云村乐迷", second.repliedTo?.userName)
    }

    @Test
    fun getSongCommentsPage_fallsBackToLegacyLatestApiWhenNewApiFails() = runTest {
        // 1. eapi 新版失败
        server.enqueue(MockResponse().setResponseCode(500))
        // 2. weapi 新版失败
        server.enqueue(MockResponse().setBody("""{"code": 404}"""))
        // 3. 降级旧版 /weapi/v1/resource/comments/R_SO_4_...
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "total": 560,
                  "more": true,
                  "comments": [
                    {
                      "commentId": 2001,
                      "content": "最新评论测试",
                      "likedCount": 2,
                      "liked": false,
                      "time": 1700000123456,
                      "timeStr": "刚刚",
                      "user": { "nickname": "小张", "avatarUrl": "" }
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val page = client.getSongCommentsPage(
            songId = 186016L,
            sortType = CommentSortType.LATEST,
            pageNo = 2,
            pageSize = 20,
            cursor = "1700000999999"
        )

        assertEquals(560L, page.totalCount)
        assertTrue(page.hasMore)
        assertEquals("1700000123456", page.cursor)
        assertEquals(3, page.nextPageNo)
        assertEquals(1, page.comments.size)
        assertFalse(page.comments[0].isHot)
    }

    @Test
    fun getFloorCommentsPage_parsesOwnerAndPaginatedReplies() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "data": {
                    "totalCount": 3,
                    "hasMore": true,
                    "time": 1700000500000,
                    "ownerComment": {
                      "commentId": 3000,
                      "content": "主楼评论",
                      "likedCount": 99,
                      "liked": false,
                      "time": 1700000100000,
                      "timeStr": "2天前",
                      "user": { "nickname": "楼主", "avatarUrl": "" }
                    },
                    "comments": [
                      {
                        "commentId": 3001,
                        "content": "楼中回复1",
                        "likedCount": 5,
                        "liked": true,
                        "time": 1700000500000,
                        "timeStr": "1天前",
                        "user": { "nickname": "层主A", "avatarUrl": "" }
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val floor = client.getFloorCommentsPage(
            songId = 186016L,
            parentCommentId = 3000L,
            limit = 20,
            cursorTime = -1L
        )

        val recorded = server.takeRequest()
        assertEquals("/eapi/resource/comment/floor/get", recorded.path)
        assertEquals(3L, floor.totalCount)
        assertTrue(floor.hasMore)
        assertEquals(1700000500000L, floor.cursorTime)
        assertEquals(3000L, floor.ownerComment?.commentId)
        assertEquals(1, floor.comments.size)
        assertEquals("楼中回复1", floor.comments[0].content)
        assertTrue(floor.comments[0].liked)
    }

    @Test
    fun likePostAndReplyComment_handleSuccessAndErrorCodes() = runTest {
        // 点赞成功
        server.enqueue(MockResponse().setBody("""{"code": 200}"""))
        assertTrue(client.likeSongComment(186016L, 1001L, true).isSuccess)

        // 发表主评论成功
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "code": 200,
                  "comment": {
                    "commentId": 9001,
                    "content": "非常好听的一首歌",
                    "time": 1700000900000,
                    "user": { "nickname": "张佳瑞", "avatarUrl": "" }
                  }
                }
                """.trimIndent()
            )
        )
        val postRes = client.postSongComment(186016L, "非常好听的一首歌")
        assertTrue(postRes.isSuccess)
        assertEquals(9001L, postRes.getOrThrow().commentId)
        assertEquals("刚刚", postRes.getOrThrow().timeStr)

        // 回复评论返回风控错误码（weapi + eapi 回退都失败）
        server.enqueue(MockResponse().setBody("""{"code": 405, "msg": "发送太频繁，请稍后再试"}"""))
        server.enqueue(MockResponse().setBody("""{"code": 405, "msg": "发送太频繁，请稍后再试"}"""))
        val replyRes = client.replySongComment(186016L, 1001L, "你好")
        assertTrue(replyRes.isFailure)
        assertEquals("发送太频繁，请稍后再试", replyRes.exceptionOrNull()?.message)
    }
}
