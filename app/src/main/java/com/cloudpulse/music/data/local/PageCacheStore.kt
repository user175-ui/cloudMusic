package com.cloudpulse.music.data.local

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 轻量两级页面缓存（内存 ConcurrentHashMap + 磁盘 JSON 快照）：
 * - 切 Tab / 返回页面时可同步读取内存缓存，第一帧零闪烁、不转圈；
 * - 冷启动时优先恢复上次磁盘快照秒显，超期后再由调用方后台静默刷新。
 */
class PageCacheStore(context: Context) {

    @Serializable
    private data class DiskEnvelope<T>(
        val savedAtMs: Long,
        val payload: T
    )

    private data class MemoryEntry(
        val savedAtMs: Long,
        val payload: Any
    )

    data class SnapshotResult<T>(
        val data: T,
        val isFresh: Boolean
    )

    private val cacheDir: File = File(context.filesDir, "page_cache").apply { mkdirs() }
    private val memory = ConcurrentHashMap<String, MemoryEntry>()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> peekMemory(key: String, ttlMs: Long): SnapshotResult<T>? {
        val entry = memory[key] ?: return null
        val fresh = (System.currentTimeMillis() - entry.savedAtMs) < ttlMs
        return SnapshotResult(entry.payload as T, fresh)
    }

    suspend fun <T : Any> loadSnapshot(
        key: String,
        ttlMs: Long,
        serializer: KSerializer<T>
    ): SnapshotResult<T>? {
        peekMemory<T>(key, ttlMs)?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = fileFor(key)
            if (!file.exists()) return@withContext null
            runCatching {
                val raw = file.readText()
                val envelope = json.decodeFromString(DiskEnvelope.serializer(serializer), raw)
                memory[key] = MemoryEntry(envelope.savedAtMs, envelope.payload)
                val fresh = (System.currentTimeMillis() - envelope.savedAtMs) < ttlMs
                SnapshotResult(envelope.payload, fresh)
            }.getOrNull()
        }
    }

    suspend fun <T : Any> put(
        key: String,
        payload: T,
        serializer: KSerializer<T>
    ) {
        val now = System.currentTimeMillis()
        memory[key] = MemoryEntry(now, payload)
        withContext(Dispatchers.IO) {
            runCatching {
                val target = fileFor(key)
                val tmp = File(cacheDir, "${safeFileName(key)}.tmp")
                val encoded = json.encodeToString(
                    DiskEnvelope.serializer(serializer),
                    DiskEnvelope(now, payload)
                )
                tmp.writeText(encoded)
                if (!tmp.renameTo(target)) {
                    target.writeText(encoded)
                    tmp.delete()
                }
            }
        }
    }

    fun clearKeys(vararg keys: String) {
        keys.forEach { key ->
            memory.remove(key)
            runCatching { fileFor(key).delete() }
        }
    }

    fun clearPrefix(prefix: String) {
        memory.keys.filter { it.startsWith(prefix) }.forEach { memory.remove(it) }
        val safePrefix = safeFileName(prefix)
        cacheDir.listFiles()?.forEach { file ->
            if (file.name.startsWith(safePrefix)) {
                runCatching { file.delete() }
            }
        }
    }

    /**
     * 按前缀限制磁盘快照文件数量上限，按最后修改时间淘汰最老的文件。
     */
    suspend fun trimPrefixToLimit(prefix: String, maxFiles: Int) {
        if (maxFiles <= 0) return
        withContext(Dispatchers.IO) {
            runCatching {
                val safePrefix = safeFileName(prefix)
                val files = cacheDir.listFiles()
                    ?.filter { it.isFile && it.name.startsWith(safePrefix) && it.name.endsWith(".json") }
                    .orEmpty()
                if (files.size <= maxFiles) return@runCatching
                files.sortedBy { it.lastModified() }
                    .take(files.size - maxFiles)
                    .forEach { file ->
                        val key = file.name.removeSuffix(".json")
                        memory.remove(key)
                        runCatching { file.delete() }
                    }
            }
        }
    }

    private fun fileFor(key: String): File = File(cacheDir, "${safeFileName(key)}.json")

    private fun safeFileName(key: String): String =
        key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
}
