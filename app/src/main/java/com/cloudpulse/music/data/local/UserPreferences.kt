package com.cloudpulse.music.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cloudpulse.music.data.model.AudioQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class GlassThemeMode(val label: String) {
    DARK("深色暗夜"),
    LIGHT("浅色冰透")
}

class UserPreferences(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        private val KEY_QUALITY = stringPreferencesKey("pref_audio_quality")
        private val KEY_THEME = stringPreferencesKey("pref_glass_theme")
        private val KEY_SHOW_TRANSLATION = booleanPreferencesKey("pref_show_lyric_trans")
        private val KEY_ALLOW_SIMULTANEOUS = booleanPreferencesKey("pref_allow_simultaneous_playback")
    }

    val audioQuality: Flow<AudioQuality> = dataStore.data.map { prefs ->
        val saved = prefs[KEY_QUALITY]
        AudioQuality.entries.firstOrNull { it.name == saved } ?: AudioQuality.LOSSLESS
    }

    val themeMode: Flow<GlassThemeMode> = dataStore.data.map { prefs ->
        val saved = prefs[KEY_THEME]
        GlassThemeMode.entries.firstOrNull { it.name == saved } ?: GlassThemeMode.DARK
    }

    val showLyricTranslation: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_SHOW_TRANSLATION] ?: true
    }

    /** 是否允许与其他应用同时播放（true = 不抢占音频焦点，可与游戏/视频/其他音频同时发声）。 */
    val allowSimultaneousPlayback: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ALLOW_SIMULTANEOUS] ?: true
    }

    suspend fun setAudioQuality(quality: AudioQuality) {
        dataStore.edit { it[KEY_QUALITY] = quality.name }
    }

    suspend fun setThemeMode(mode: GlassThemeMode) {
        dataStore.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setShowLyricTranslation(show: Boolean) {
        dataStore.edit { it[KEY_SHOW_TRANSLATION] = show }
    }

    suspend fun setAllowSimultaneousPlayback(allow: Boolean) {
        dataStore.edit { it[KEY_ALLOW_SIMULTANEOUS] = allow }
    }
}
