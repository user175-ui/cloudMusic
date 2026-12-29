package com.cloudpulse.music.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.BuiltInImpulse
import com.cloudpulse.music.data.model.CrossfeedLevel
import com.cloudpulse.music.data.model.CustomBackgroundCodec
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.data.model.CustomImpulseItem
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.EqualizerPreset
import com.cloudpulse.music.data.model.ReverbEngineMode
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.data.model.SoundEffectScene
import com.cloudpulse.music.data.model.decodeEqualizerGains
import com.cloudpulse.music.data.model.encodeEqualizerGains
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
        private val KEY_SOUND_EFFECT_JSON = stringPreferencesKey("pref_sound_effect_json")
        private val KEY_CUSTOM_IMPULSES_JSON = stringPreferencesKey("pref_custom_impulses_json")
        private val KEY_CUSTOM_BG_CONFIG_JSON = stringPreferencesKey("pref_custom_bg_config_json")
        private val KEY_CUSTOM_BG_ITEMS_JSON = stringPreferencesKey("pref_custom_bg_items_json")
        private val fxJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val KEY_ENABLE_AUDIO_FALLBACK = booleanPreferencesKey("pref_enable_audio_fallback")
        private val KEY_FALLBACK_ON_TRIAL = booleanPreferencesKey("pref_fallback_on_trial")
        private val KEY_GIST_TOKEN = stringPreferencesKey("pref_gist_token")
        private val KEY_GIST_ID = stringPreferencesKey("pref_gist_id")
        private val KEY_GIST_LAST_SYNC_AT = longPreferencesKey("pref_gist_last_sync_at")
        private val KEY_GIST_DELETED_LIKES = stringPreferencesKey("pref_gist_deleted_likes")
        private val KEY_GIST_DELETED_FALLBACKS = stringPreferencesKey("pref_gist_deleted_fallbacks")
        private val KEY_GIST_DELETED_BLOCKED_SOURCES = stringPreferencesKey("pref_gist_deleted_blocked_sources")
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
        decodeLongTimestampMap(prefs[KEY_GIST_DELETED_LIKES])
    }

    /** B站手动换源删除墓碑（trackId -> deletedAtMs），防止多端同步时复活已重置的映射。 */
    val gistDeletedFallbacks: Flow<Map<Long, Long>> = dataStore.data.map { prefs ->
        decodeLongTimestampMap(prefs[KEY_GIST_DELETED_FALLBACKS])
    }

    /** 已屏蔽 B站音源解除墓碑（externalId -> deletedAtMs），防止多端同步时复活已解除的屏蔽。 */
    val gistDeletedBlockedSources: Flow<Map<String, Long>> = dataStore.data.map { prefs ->
        decodeStringTimestampMap(prefs[KEY_GIST_DELETED_BLOCKED_SOURCES])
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

    val soundEffectConfig: Flow<SoundEffectConfig> = dataStore.data.map { prefs ->
        decodeSoundEffectConfig(prefs[KEY_SOUND_EFFECT_JSON])
    }

    val customImpulses: Flow<List<CustomImpulseItem>> = dataStore.data.map { prefs ->
        decodeCustomImpulses(prefs[KEY_CUSTOM_IMPULSES_JSON])
    }

    val customBackgroundConfig: Flow<CustomBackgroundConfig> = dataStore.data.map { prefs ->
        CustomBackgroundCodec.decodeConfig(prefs[KEY_CUSTOM_BG_CONFIG_JSON])
    }

    val customBackgrounds: Flow<List<CustomBackgroundItem>> = dataStore.data.map { prefs ->
        CustomBackgroundCodec.decodeItems(prefs[KEY_CUSTOM_BG_ITEMS_JSON])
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
            val map = decodeLongTimestampMap(prefs[KEY_GIST_DELETED_LIKES]).toMutableMap()
            map[trackId] = deletedAtMs
            prefs[KEY_GIST_DELETED_LIKES] = encodeLongTimestampMap(map)
        }
    }

    suspend fun unmarkLocalLikeDeleted(trackId: Long) {
        dataStore.edit { prefs ->
            val map = decodeLongTimestampMap(prefs[KEY_GIST_DELETED_LIKES]).toMutableMap()
            if (map.remove(trackId) != null) {
                prefs[KEY_GIST_DELETED_LIKES] = encodeLongTimestampMap(map)
            }
        }
    }

    suspend fun replaceDeletedLocalLikes(map: Map<Long, Long>) {
        dataStore.edit { prefs ->
            prefs[KEY_GIST_DELETED_LIKES] = encodeLongTimestampMap(map)
        }
    }

    suspend fun markFallbackDeleted(trackId: Long, deletedAtMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            val map = decodeLongTimestampMap(prefs[KEY_GIST_DELETED_FALLBACKS]).toMutableMap()
            map[trackId] = deletedAtMs
            prefs[KEY_GIST_DELETED_FALLBACKS] = encodeLongTimestampMap(map)
        }
    }

    suspend fun unmarkFallbackDeleted(trackId: Long) {
        dataStore.edit { prefs ->
            val map = decodeLongTimestampMap(prefs[KEY_GIST_DELETED_FALLBACKS]).toMutableMap()
            if (map.remove(trackId) != null) {
                prefs[KEY_GIST_DELETED_FALLBACKS] = encodeLongTimestampMap(map)
            }
        }
    }

    suspend fun replaceDeletedFallbacks(map: Map<Long, Long>) {
        dataStore.edit { prefs ->
            prefs[KEY_GIST_DELETED_FALLBACKS] = encodeLongTimestampMap(map)
        }
    }

    suspend fun markBlockedSourceDeleted(externalId: String, deletedAtMs: Long = System.currentTimeMillis()) {
        val key = externalId.trim()
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            val map = decodeStringTimestampMap(prefs[KEY_GIST_DELETED_BLOCKED_SOURCES]).toMutableMap()
            map[key] = deletedAtMs
            prefs[KEY_GIST_DELETED_BLOCKED_SOURCES] = encodeStringTimestampMap(map)
        }
    }

    suspend fun unmarkBlockedSourceDeleted(externalId: String) {
        val key = externalId.trim()
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            val map = decodeStringTimestampMap(prefs[KEY_GIST_DELETED_BLOCKED_SOURCES]).toMutableMap()
            if (map.remove(key) != null) {
                prefs[KEY_GIST_DELETED_BLOCKED_SOURCES] = encodeStringTimestampMap(map)
            }
        }
    }

    suspend fun replaceDeletedBlockedSources(map: Map<String, Long>) {
        dataStore.edit { prefs ->
            prefs[KEY_GIST_DELETED_BLOCKED_SOURCES] = encodeStringTimestampMap(map)
        }
    }

    private fun decodeLongTimestampMap(raw: String?): Map<Long, Long> {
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

    private fun encodeLongTimestampMap(map: Map<Long, Long>): String =
        map.entries
            .sortedByDescending { it.value }
            .take(500)
            .joinToString(",") { "${it.key}:${it.value}" }

    private fun decodeStringTimestampMap(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        raw.split(",").forEach { entry ->
            val idx = entry.lastIndexOf(':')
            if (idx > 0 && idx < entry.lastIndex) {
                val id = entry.substring(0, idx).trim()
                val ts = entry.substring(idx + 1).toLongOrNull()
                if (id.isNotEmpty() && ts != null) result[id] = ts
            }
        }
        return result
    }

    private fun encodeStringTimestampMap(map: Map<String, Long>): String =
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

    suspend fun saveSoundEffectConfig(config: SoundEffectConfig) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUND_EFFECT_JSON] = encodeSoundEffectConfig(config.clamped())
        }
    }

    suspend fun addCustomImpulse(item: CustomImpulseItem) {
        dataStore.edit { prefs ->
            val current = decodeCustomImpulses(prefs[KEY_CUSTOM_IMPULSES_JSON])
                .filterNot { it.id == item.id }
            prefs[KEY_CUSTOM_IMPULSES_JSON] = encodeCustomImpulses(listOf(item) + current)
        }
    }

    suspend fun removeCustomImpulse(impulseId: String) {
        dataStore.edit { prefs ->
            val updated = decodeCustomImpulses(prefs[KEY_CUSTOM_IMPULSES_JSON])
                .filterNot { it.id == impulseId }
            prefs[KEY_CUSTOM_IMPULSES_JSON] = encodeCustomImpulses(updated)

            val currentFx = decodeSoundEffectConfig(prefs[KEY_SOUND_EFFECT_JSON])
            if (currentFx.selectedImpulseId == "${CustomImpulseItem.CUSTOM_IMPULSE_PREFIX}$impulseId") {
                prefs[KEY_SOUND_EFFECT_JSON] = encodeSoundEffectConfig(
                    currentFx.copy(selectedImpulseId = BuiltInImpulse.STUDIO_CONTROL_ROOM.id)
                )
            }
        }
    }

    suspend fun saveCustomBackgroundConfig(config: CustomBackgroundConfig) {
        dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_BG_CONFIG_JSON] = CustomBackgroundCodec.encodeConfig(config.clamped())
        }
    }

    suspend fun addCustomBackground(item: CustomBackgroundItem, selectImmediately: Boolean = true) {
        dataStore.edit { prefs ->
            val current = CustomBackgroundCodec.decodeItems(prefs[KEY_CUSTOM_BG_ITEMS_JSON])
                .filterNot { it.id == item.id }
            prefs[KEY_CUSTOM_BG_ITEMS_JSON] = CustomBackgroundCodec.encodeItems(listOf(item) + current)
            if (selectImmediately) {
                val cfg = CustomBackgroundCodec.decodeConfig(prefs[KEY_CUSTOM_BG_CONFIG_JSON])
                prefs[KEY_CUSTOM_BG_CONFIG_JSON] = CustomBackgroundCodec.encodeConfig(
                    cfg.copy(selectedId = item.id)
                )
            }
        }
    }

    suspend fun removeCustomBackground(backgroundId: String) {
        dataStore.edit { prefs ->
            val updated = CustomBackgroundCodec.decodeItems(prefs[KEY_CUSTOM_BG_ITEMS_JSON])
                .filterNot { it.id == backgroundId }
            prefs[KEY_CUSTOM_BG_ITEMS_JSON] = CustomBackgroundCodec.encodeItems(updated)

            val cfg = CustomBackgroundCodec.decodeConfig(prefs[KEY_CUSTOM_BG_CONFIG_JSON])
            if (cfg.selectedId == backgroundId) {
                prefs[KEY_CUSTOM_BG_CONFIG_JSON] = CustomBackgroundCodec.encodeConfig(
                    cfg.copy(selectedId = null)
                )
            }
        }
    }

    suspend fun updateCustomBackgroundTransform(
        backgroundId: String,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ) {
        dataStore.edit { prefs ->
            val current = CustomBackgroundCodec.decodeItems(prefs[KEY_CUSTOM_BG_ITEMS_JSON])
            var changed = false
            val updated = current.map { item ->
                if (item.id == backgroundId) {
                    changed = true
                    item.copy(
                        scale = scale,
                        offsetX = offsetX,
                        offsetY = offsetY
                    ).clampedTransform()
                } else {
                    item
                }
            }
            if (changed) {
                prefs[KEY_CUSTOM_BG_ITEMS_JSON] = CustomBackgroundCodec.encodeItems(updated)
            }
        }
    }

    @Serializable
    private data class StoredSoundEffectConfig(
        val enabled: Boolean = false,
        val scene: String = SoundEffectScene.OFF.name,
        val stereoWidth: Float = 1.0f,
        val bassBoost: Float = 0f,
        val tubeWarmth: Float = 0f,
        val crossfeed: String = CrossfeedLevel.OFF.name,
        val surround3d: Float = 0f,
        val rotate8dEnabled: Boolean = false,
        val rotate8dSpeedHz: Float = 0.12f,
        val reverbMode: String = ReverbEngineMode.OFF.name,
        val reverbWet: Float = 0.30f,
        val reverbRoomSize: Float = 0.55f,
        val reverbDamping: Float = 0.45f,
        val selectedImpulseId: String = BuiltInImpulse.STUDIO_CONTROL_ROOM.id
    )

    @Serializable
    private data class StoredCustomImpulse(
        val id: String,
        val name: String,
        val fileName: String,
        val durationMs: Int = 0,
        val sampleRate: Int = 48000,
        val channels: Int = 2
    )

    private fun encodeSoundEffectConfig(config: SoundEffectConfig): String =
        fxJson.encodeToString(
            StoredSoundEffectConfig(
                enabled = config.enabled,
                scene = config.scene.name,
                stereoWidth = config.stereoWidth,
                bassBoost = config.bassBoost,
                tubeWarmth = config.tubeWarmth,
                crossfeed = config.crossfeed.name,
                surround3d = config.surround3d,
                rotate8dEnabled = config.rotate8dEnabled,
                rotate8dSpeedHz = config.rotate8dSpeedHz,
                reverbMode = config.reverbMode.name,
                reverbWet = config.reverbWet,
                reverbRoomSize = config.reverbRoomSize,
                reverbDamping = config.reverbDamping,
                selectedImpulseId = config.selectedImpulseId
            )
        )

    private fun decodeSoundEffectConfig(raw: String?): SoundEffectConfig {
        if (raw.isNullOrBlank()) return SoundEffectConfig()
        val stored = runCatching { fxJson.decodeFromString<StoredSoundEffectConfig>(raw) }.getOrNull()
            ?: return SoundEffectConfig()
        return SoundEffectConfig(
            enabled = stored.enabled,
            scene = SoundEffectScene.entries.firstOrNull { it.name == stored.scene } ?: SoundEffectScene.OFF,
            stereoWidth = stored.stereoWidth,
            bassBoost = stored.bassBoost,
            tubeWarmth = stored.tubeWarmth,
            crossfeed = CrossfeedLevel.entries.firstOrNull { it.name == stored.crossfeed } ?: CrossfeedLevel.OFF,
            surround3d = stored.surround3d,
            rotate8dEnabled = stored.rotate8dEnabled,
            rotate8dSpeedHz = stored.rotate8dSpeedHz,
            reverbMode = ReverbEngineMode.entries.firstOrNull { it.name == stored.reverbMode } ?: ReverbEngineMode.OFF,
            reverbWet = stored.reverbWet,
            reverbRoomSize = stored.reverbRoomSize,
            reverbDamping = stored.reverbDamping,
            selectedImpulseId = stored.selectedImpulseId.ifBlank { BuiltInImpulse.STUDIO_CONTROL_ROOM.id }
        ).clamped()
    }

    private fun encodeCustomImpulses(items: List<CustomImpulseItem>): String =
        fxJson.encodeToString(
            items.map {
                StoredCustomImpulse(
                    id = it.id,
                    name = it.name,
                    fileName = it.fileName,
                    durationMs = it.durationMs,
                    sampleRate = it.sampleRate,
                    channels = it.channels
                )
            }
        )

    private fun decodeCustomImpulses(raw: String?): List<CustomImpulseItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            fxJson.decodeFromString<List<StoredCustomImpulse>>(raw).map {
                CustomImpulseItem(
                    id = it.id,
                    name = it.name,
                    fileName = it.fileName,
                    durationMs = it.durationMs,
                    sampleRate = it.sampleRate,
                    channels = it.channels
                )
            }
        }.getOrDefault(emptyList())
    }
}
