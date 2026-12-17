package com.cloudpulse.music.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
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

data class GistSyncConfig(
    val token: String = "",
    val gistId: String = "",
    val lastSyncAtMs: Long = 0L
) {
    val isConfigured: Boolean get() = token.isNotBlank()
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
        private val KEY_ENABLE_AUDIO_FALLBACK = booleanPreferencesKey("pref_enable_audio_fallback")
        private val KEY_FALLBACK_ON_TRIAL = booleanPreferencesKey("pref_fallback_on_trial")
        private val KEY_GIST_TOKEN = stringPreferencesKey("pref_gist_token")
        private val KEY_GIST_ID = stringPreferencesKey("pref_gist_id")
        private val KEY_GIST_LAST_SYNC_AT = longPreferencesKey("pref_gist_last_sync_at")
        private val KEY_GIST_DELETED_LIKES = stringPreferencesKey("pref_gist_deleted_likes")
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

    /** 无版权灰歌是否自动通过备用音源（B站）无感播放。 */
    val enableAudioFallback: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_ENABLE_AUDIO_FALLBACK] ?: true
    }

    /** 网易云仅返回 VIP 试听片段时是否自动切换备用音源播放完整原唱。 */
    val fallbackOnTrial: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_FALLBACK_ON_TRIAL] ?: true
    }

    /** GitHub Gist 私有云同步配置（用于同步本地红心与 B站换源映射）。 */
    val gistSyncConfig: Flow<GistSyncConfig> = dataStore.data.map { prefs ->
        GistSyncConfig(
            token = prefs[KEY_GIST_TOKEN].orEmpty(),
            gistId = prefs[KEY_GIST_ID].orEmpty(),
            lastSyncAtMs = prefs[KEY_GIST_LAST_SYNC_AT] ?: 0L
        )
    }

    /** 本地红心取消墓碑（trackId -> deletedAtMs），防止多端同步时复活已取消的红心。 */
    val gistDeletedLocalLikes: Flow<Map<Long, Long>> = dataStore.data.map { prefs ->
        decodeDeletedLikes(prefs[KEY_GIST_DELETED_LIKES])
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

    suspend fun setEnableAudioFallback(enabled: Boolean) {
        dataStore.edit { it[KEY_ENABLE_AUDIO_FALLBACK] = enabled }
    }

    suspend fun setFallbackOnTrial(enabled: Boolean) {
        dataStore.edit { it[KEY_FALLBACK_ON_TRIAL] = enabled }
    }

    suspend fun setGistConfig(token: String, gistId: String = "") {
        dataStore.edit { prefs ->
            prefs[KEY_GIST_TOKEN] = token.trim()
            prefs[KEY_GIST_ID] = gistId.trim()
        }
    }

    suspend fun updateGistSyncState(gistId: String, syncedAtMs: Long) {
        dataStore.edit { prefs ->
            if (gistId.isNotBlank()) prefs[KEY_GIST_ID] = gistId.trim()
            prefs[KEY_GIST_LAST_SYNC_AT] = syncedAtMs
        }
    }

    suspend fun clearGistConfig() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_GIST_TOKEN)
            prefs.remove(KEY_GIST_ID)
            prefs.remove(KEY_GIST_LAST_SYNC_AT)
        }
    }

    suspend fun markLocalLikeDeleted(trackId: Long, deletedAtMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            val map = decodeDeletedLikes(prefs[KEY_GIST_DELETED_LIKES]).toMutableMap()
            map[trackId] = deletedAtMs
            prefs[KEY_GIST_DELETED_LIKES] = encodeDeletedLikes(map)
        }
    }

    suspend fun unmarkLocalLikeDeleted(trackId: Long) {
        dataStore.edit { prefs ->
            val map = decodeDeletedLikes(prefs[KEY_GIST_DELETED_LIKES]).toMutableMap()
            if (map.remove(trackId) != null) {
                prefs[KEY_GIST_DELETED_LIKES] = encodeDeletedLikes(map)
            }
        }
    }

    suspend fun replaceDeletedLocalLikes(map: Map<Long, Long>) {
        dataStore.edit { prefs ->
            prefs[KEY_GIST_DELETED_LIKES] = encodeDeletedLikes(map)
        }
    }

    private fun decodeDeletedLikes(raw: String?): Map<Long, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<Long, Long>()
        raw.split(",").forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val id = parts[0].toLongOrNull()
                val ts = parts[1].toLongOrNull()
                if (id != null && ts != null) result[id] = ts
            }
        }
        return result
    }

    private fun encodeDeletedLikes(map: Map<Long, Long>): String =
        map.entries
            .sortedByDescending { it.value }
            .take(500)
            .joinToString(",") { "${it.key}:${it.value}" }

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
