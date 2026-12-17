package com.cloudpulse.music.data.local

import android.content.Context
import android.os.Environment
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * 离线音频下载与播放缓存管理。
 */
class TrackDownloadManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val dao: MusicDao,
    private val audioCacheManager: AudioCacheManager
) {
    private val _downloadingIds = MutableStateFlow<Set<Long>>(emptySet())
    val downloadingIds: StateFlow<Set<Long>> = _downloadingIds.asStateFlow()

    private fun downloadDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        return File(base, "offline_tracks").apply { mkdirs() }
    }

    suspend fun downloadTrack(track: Track, url: String, quality: AudioQuality): Result<File> =
        withContext(Dispatchers.IO) {
            if (_downloadingIds.value.contains(track.id)) {
                return@withContext Result.failure(IllegalStateException("正在下载中"))
            }
            _downloadingIds.update { it + track.id }
            try {
                val ext = when {
                    url.contains(".flac", ignoreCase = true) -> "flac"
                    url.contains(".m4s", ignoreCase = true) ||
                        url.contains(".m4a", ignoreCase = true) ||
                        url.contains("bilivideo", ignoreCase = true) -> "m4a"
                    else -> "mp3"
                }
                val targetFile = File(downloadDir(), "${track.id}.$ext")
                val request = Request.Builder().url(url).build()
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("下载失败 (${resp.code})")
                    val body = resp.body ?: error("空音频流")
                    body.byteStream().use { input ->
                        targetFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                dao.upsertDownload(
                    DownloadedTrackEntity(
                        trackId = track.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        coverUrl = track.coverUrl,
                        durationMs = track.durationMs,
                        localPath = targetFile.absolutePath,
                        qualityLabel = quality.label,
                        sizeBytes = targetFile.length(),
                        downloadedAt = System.currentTimeMillis()
                    )
                )
                Result.success(targetFile)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                _downloadingIds.update { it - track.id }
            }
        }

    suspend fun deleteDownload(trackId: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getDownload(trackId)
        if (existing != null) {
            File(existing.localPath).delete()
            dao.deleteDownload(trackId)
        }
    }

    fun computeCacheBytes(): Long = audioCacheManager.usedBytes()

    suspend fun updateCacheLimitBytes(maxBytes: Long) {
        audioCacheManager.updateMaxBytes(maxBytes)
    }

    suspend fun clearAudioCache() {
        audioCacheManager.clearAll()
    }

    suspend fun removeTrackAudioCache(trackId: Long) {
        audioCacheManager.removeTrackCache(trackId)
    }
}
