package com.cloudpulse.music

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.api.NeteaseApiClient
import com.cloudpulse.music.data.api.PersistentCookieJar
import com.cloudpulse.music.data.local.AppDatabase
import com.cloudpulse.music.data.local.AudioCacheManager
import com.cloudpulse.music.data.local.PageCacheStore
import com.cloudpulse.music.data.local.TrackDownloadManager
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.player.EqualizerAudioProcessor
import com.cloudpulse.music.player.PlayerController
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private val Context.appDataStore by preferencesDataStore(name = "cloudpulse_prefs")

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.appDataStore

    val preferences = UserPreferences(dataStore)
    val cookieJar = PersistentCookieJar(dataStore)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** 专用于音频流与离线下载的客户端：复用连接池但不携带任何登录 Cookie。 */
    val mediaHttpClient: OkHttpClient = httpClient.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .build()

    val apiClient = NeteaseApiClient(httpClient, cookieJar)
    val database = AppDatabase.create(appContext)
    val pageCacheStore = PageCacheStore(appContext)
    val audioCacheManager = AudioCacheManager(appContext)
    val downloadManager = TrackDownloadManager(appContext, mediaHttpClient, database.musicDao(), audioCacheManager)
    val repository = MusicRepository(apiClient, cookieJar, database.musicDao(), downloadManager, pageCacheStore)
    @OptIn(UnstableApi::class)
    val equalizerProcessor = EqualizerAudioProcessor()
    val playerController = PlayerController(appContext, repository, preferences)
}
