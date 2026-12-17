package com.cloudpulse.music.data.local

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.TreeSet

/**
 * 支持运行期动态调整容量上限的 LRU 音频缓存淘汰器：
 * 用户切换 512MB / 1G / 3G / 5G 时无需重启应用即可实时生效。
 */
@OptIn(UnstableApi::class)
class DynamicLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {

    @Volatile
    var maxBytes: Long = initialMaxBytes
        private set

    private val lock = Any()
    private val leastRecentlyUsed = TreeSet<CacheSpan> { a, b ->
        val d = a.lastTouchTimestamp - b.lastTouchTimestamp
        if (d == 0L) a.compareTo(b) else if (d < 0L) -1 else 1
    }
    private var currentSize: Long = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        // 无需额外动作，已有 span 会通过 onSpanAdded 注册
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) {
            evictCache(cache, length)
        }
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            leastRecentlyUsed.add(span)
            currentSize += span.length
        }
        evictCache(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            leastRecentlyUsed.remove(span)
            currentSize -= span.length
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        synchronized(lock) {
            leastRecentlyUsed.remove(oldSpan)
            currentSize -= oldSpan.length
            leastRecentlyUsed.add(newSpan)
            currentSize += newSpan.length
        }
        evictCache(cache, 0L)
    }

    fun updateMaxBytes(cache: Cache, newMaxBytes: Long) {
        maxBytes = newMaxBytes
        evictCache(cache, 0L)
    }

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        while (true) {
            val oldest: CacheSpan = synchronized(lock) {
                if (currentSize + requiredSpace <= maxBytes || leastRecentlyUsed.isEmpty()) {
                    return
                }
                leastRecentlyUsed.first()
            }
            // 退出锁后再调用 removeSpan，避免与 SimpleCache 内部锁形成反向加锁
            cache.removeSpan(oldest)
        }
    }
}

/**
 * 全局单例音频边播边存缓存管理器：
 * 供 PlaybackService 与 TrackDownloadManager 共用同一 SimpleCache 实例，
 * 确保容量查询 O(1) 不阻塞主线程、清理不破坏索引，且支持实时修改上限。
 */
@OptIn(UnstableApi::class)
class AudioCacheManager(context: Context) {

    private val cacheDir: File = File(context.cacheDir, "exo_audio_cache").apply { mkdirs() }
    private val evictor = DynamicLruCacheEvictor(AudioCacheLimit.MB_512.maxBytes)

    val simpleCache: SimpleCache by lazy {
        val dbProvider = StandaloneDatabaseProvider(context.applicationContext)
        SimpleCache(cacheDir, evictor, dbProvider)
    }

    fun usedBytes(): Long = simpleCache.cacheSpace

    suspend fun updateMaxBytes(newMaxBytes: Long) = withContext(Dispatchers.IO) {
        evictor.updateMaxBytes(simpleCache, newMaxBytes)
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        val keys = simpleCache.keys.toList()
        keys.forEach { key ->
            runCatching { simpleCache.removeResource(key) }
        }
    }

    suspend fun removeTrackCache(trackId: Long) = withContext(Dispatchers.IO) {
        val prefix = trackKeyPrefix(trackId)
        val keys = simpleCache.keys.filter { it.startsWith(prefix) }
        keys.forEach { key ->
            runCatching { simpleCache.removeResource(key) }
        }
    }

    companion object {
        private const val LIKED_KEY_PREFIX = "liked_"

        fun likedCacheKey(trackId: Long, qualityName: String, sourceTag: String = ""): String =
            if (sourceTag.isBlank()) {
                "${LIKED_KEY_PREFIX}${trackId}_${qualityName}"
            } else {
                "${LIKED_KEY_PREFIX}${trackId}_${sourceTag}"
            }

        fun isLikedCacheKey(key: String?): Boolean =
            key != null && key.startsWith(LIKED_KEY_PREFIX)

        private fun trackKeyPrefix(trackId: Long): String =
            "${LIKED_KEY_PREFIX}${trackId}_"
    }
}
