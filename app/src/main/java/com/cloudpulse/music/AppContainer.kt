package com.cloudpulse.music

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.api.NeteaseApiClient
import com.cloudpulse.music.data.api.PersistentCookieJar
import com.cloudpulse.music.data.fallback.AudioFallbackResolver
import com.cloudpulse.music.data.fallback.BilibiliAudioClient
import com.cloudpulse.music.data.local.AppDatabase
import com.cloudpulse.music.data.local.AudioCacheManager
import com.cloudpulse.music.data.local.CustomBackgroundStore
import com.cloudpulse.music.data.local.ImpulseResponseStore
import com.cloudpulse.music.data.local.PageCacheStore
import com.cloudpulse.music.data.local.TrackDownloadManager
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.sync.GitHubGistSyncManager
import com.cloudpulse.music.player.EqualizerAudioProcessor
import com.cloudpulse.music.player.PlayerController
import com.cloudpulse.music.player.SoundEffectAudioProcessor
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

    /** 专用于音频流与离线下载的客户端：复用连接池但不携带任何登录 Cookie，并自动为 B站 CDN 注入防盗链头。 */
    val mediaHttpClient: OkHttpClient = httpClient.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .addInterceptor { chain ->
            val req = chain.request()
            if (BilibiliAudioClient.isBilibiliMediaHost(req.url.host)) {
                val patched = req.newBuilder()
                    .header("Referer", BilibiliAudioClient.BILIBILI_REFERER)
                    .header("User-Agent", BilibiliAudioClient.DESKTOP_USER_AGENT)
                    .build()
                chain.proceed(patched)
            } else {
                chain.proceed(req)
            }
        }
        .build()

    val apiClient = NeteaseApiClient(httpClient, cookieJar)
    val database = AppDatabase.create(appContext)
    val bilibiliAudioClient = BilibiliAudioClient(mediaHttpClient)
    val fallbackResolver = AudioFallbackResolver(bilibiliAudioClient, database.musicDao())
    val gistSyncManager = GitHubGistSyncManager(mediaHttpClient, database.musicDao(), preferences)
    val pageCacheStore = PageCacheStore(appContext)
    val audioCacheManager = AudioCacheManager(appContext)
    val downloadManager = TrackDownloadManager(appContext, mediaHttpClient, database.musicDao(), audioCacheManager)
    val repository = MusicRepository(
        api = apiClient,
        cookieJar = cookieJar,
        dao = database.musicDao(),
        downloadManager = downloadManager,
        pageCache = pageCacheStore,
        fallbackResolver = fallbackResolver,
        preferences = preferences,
        gistSyncManager = gistSyncManager
    )
    val impulseResponseStore = ImpulseResponseStore(appContext)
    val customBackgroundStore = CustomBackgroundStore(appContext)
    @OptIn(UnstableApi::class)
    val equalizerProcessor = EqualizerAudioProcessor()
    @OptIn(UnstableApi::class)
    val soundEffectProcessor = SoundEffectAudioProcessor()
    val playerController = PlayerController(appContext, repository, preferences)
}
