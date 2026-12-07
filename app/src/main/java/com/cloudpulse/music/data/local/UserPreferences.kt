package com.cloudpulse.music.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.EqualizerPreset
import com.cloudpulse.music.data.model.decodeEqualizerGains
import com.cloudpulse.music.data.model.encodeEqualizerGains
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class GlassThemeMode(val label: String) {
    DARK("深色暗夜"),
    LIGHT("浅色冰透")
}

enum class AudioCacheLimit(val maxBytes: Long, val label: String) {
    MB_512(512L * 1024L * 1024L, "512MB"),
    GB_1(1024L * 1024L * 1024L, "1G"),
    GB_3(3L * 1024L * 1024L * 1024L, "3G"),
    GB_5(5L * 1024L * 1024L * 1024L, "5G")
}

class UserPreferences(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        private val KEY_QUALITY = stringPreferencesKey("pref_audio_quality")
        private val KEY_THEME = stringPreferencesKey("pref_glass_theme")
        private val KEY_SHOW_TRANSLATION = booleanPreferencesKey("pref_show_lyric_trans")
        private val KEY_ALLOW_SIMULTANEOUS = booleanPreferencesKey("pref_allow_simultaneous_playback")
        private val KEY_AUDIO_CACHE_LIMIT = stringPreferencesKey("pref_audio_cache_limit")
        private val KEY_EQ_ENABLED = booleanPreferencesKey("pref_eq_enabled")
        private val KEY_EQ_PRESET = stringPreferencesKey("pref_eq_preset")
        private val KEY_EQ_BANDS = stringPreferencesKey("pref_eq_bands")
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

    /** 边播边存缓存上限（默认 512MB，可自定义 1G / 3G / 5G）。 */
    val audioCacheLimit: Flow<AudioCacheLimit> = dataStore.data.map { prefs ->
        val saved = prefs[KEY_AUDIO_CACHE_LIMIT]
        AudioCacheLimit.entries.firstOrNull { it.name == saved } ?: AudioCacheLimit.MB_512
    }

    val equalizerConfig: Flow<EqualizerConfig> = dataStore.data.map { prefs ->
        val enabled = prefs[KEY_EQ_ENABLED] ?: false
        val presetName = prefs[KEY_EQ_PRESET]
        val preset = EqualizerPreset.entries.firstOrNull { it.name == presetName } ?: EqualizerPreset.FLAT
        val gains = if (preset == EqualizerPreset.CUSTOM) {
            decodeEqualizerGains(prefs[KEY_EQ_BANDS])
        } else {
            preset.gainsDb
        }
        EqualizerConfig(
            enabled = enabled,
            preset = preset,
            bandGainsDb = gains
        )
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

    suspend fun setAudioCacheLimit(limit: AudioCacheLimit) {
        dataStore.edit { it[KEY_AUDIO_CACHE_LIMIT] = limit.name }
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_EQ_ENABLED] = enabled }
    }

    suspend fun selectEqualizerPreset(preset: EqualizerPreset) {
        dataStore.edit { prefs ->
            prefs[KEY_EQ_ENABLED] = true
            prefs[KEY_EQ_PRESET] = preset.name
            if (preset != EqualizerPreset.CUSTOM) {
                prefs[KEY_EQ_BANDS] = encodeEqualizerGains(preset.gainsDb)
            }
        }
    }

    suspend fun setEqualizerBandGains(gainsDb: List<Float>, enable: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[KEY_EQ_ENABLED] = enable
            prefs[KEY_EQ_PRESET] = EqualizerPreset.CUSTOM.name
            prefs[KEY_EQ_BANDS] = encodeEqualizerGains(gainsDb)
        }
    }

    suspend fun resetEqualizer() {
        dataStore.edit { prefs ->
            prefs[KEY_EQ_PRESET] = EqualizerPreset.FLAT.name
            prefs[KEY_EQ_BANDS] = encodeEqualizerGains(EqualizerPreset.FLAT.gainsDb)
        }
    }
}
