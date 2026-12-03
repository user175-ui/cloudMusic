package com.cloudpulse.music

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.api.NeteaseApiClient
import com.cloudpulse.music.data.api.PersistentCookieJar
import com.cloudpulse.music.data.local.AppDatabase
import com.cloudpulse.music.data.local.TrackDownloadManager
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.player.PlayerController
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

    val apiClient = NeteaseApiClient(httpClient, cookieJar)
    val database = AppDatabase.create(appContext)
    val downloadManager = TrackDownloadManager(appContext, httpClient, database.musicDao())
    val repository = MusicRepository(apiClient, cookieJar, database.musicDao(), downloadManager)
    val playerController = PlayerController(appContext, repository, preferences)
}
