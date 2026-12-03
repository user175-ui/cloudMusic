package com.cloudpulse.music.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.LOOP,
    val sourceLabel: String = "云澜音乐",
    val isTrial: Boolean = false,
    val lyrics: List<LyricLine> = emptyList()
) {
    val currentTrack: Track? get() = queue.getOrNull(currentIndex)
}

/**
 * 统一播放状态控制器：管理 Media3 连接、队列、心动模式、相似歌曲接力、双语歌词与真实听歌时长统计。
 */
class PlayerController(
    private val context: Context,
    private val repository: MusicRepository,
    private val preferences: UserPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var mediaController: MediaController? = null
    private var loadJob: Job? = null
    private var accumulatedListenSec = 0L

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = mediaController?.duration?.takeIf { d -> d > 0 } ?: it.durationMs
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                onTrackEnded()
            }
        }
    }

    init {
        startProgressAndListenTimer()
    }

    fun connectIfNeeded() {
        if (mediaController != null) return
        scope.launch {
            try {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val controller = MediaController.Builder(context, token).buildAsync().await()
                controller.addListener(playerListener)
                mediaController = controller
            } catch (_: Exception) {
                // 等待播放触发时再重连
            }
        }
    }

    private suspend fun ensureController(): MediaController? {
        mediaController?.let { return it }
        return try {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val controller = MediaController.Builder(context, token).buildAsync().await()
            controller.addListener(playerListener)
            mediaController = controller
            controller
        } catch (_: Exception) {
            null
        }
    }

    private fun startProgressAndListenTimer() {
        scope.launch {
            while (isActive) {
                delay(500L)
                val mc = mediaController
                if (mc != null) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.takeIf { it > 0 } ?: _uiState.value.currentTrack?.durationMs ?: 0L
                    _uiState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = mc.isPlaying
                        )
                    }
                    if (mc.isPlaying) {
                        accumulatedListenSec += 1 // 500ms tick -> 2 ticks = 1s
                        if (accumulatedListenSec >= 10L) {
                            val toFlush = accumulatedListenSec / 2L
                            accumulatedListenSec %= 2L
                            repository.addListenSeconds(toFlush)
                        }
                    }
                }
            }
        }
    }

    fun playQueue(
        tracks: List<Track>,
        startIndex: Int = 0,
        sourceLabel: String = "正在播放",
        modeOverride: PlayMode? = null
    ) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _uiState.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIdx,
                sourceLabel = sourceLabel,
                playMode = modeOverride ?: if (it.playMode == PlayMode.HEART) PlayMode.LOOP else it.playMode
            )
        }
        loadAndPlayIndex(safeIdx)
    }

    fun playSingleTrack(track: Track, sourceLabel: String = "正在播放") {
        val currentQueue = _uiState.value.queue
        val existingIdx = currentQueue.indexOfFirst { it.id == track.id }
        if (existingIdx >= 0) {
            _uiState.update { it.copy(currentIndex = existingIdx, sourceLabel = sourceLabel) }
            loadAndPlayIndex(existingIdx)
        } else {
            val newQueue = listOf(track) + currentQueue
            playQueue(newQueue, 0, sourceLabel)
        }
    }

    fun enqueueNext(track: Track) {
        val cur = _uiState.value
        if (cur.queue.isEmpty()) {
            playSingleTrack(track)
            return
        }
        val filtered = cur.queue.filterNot { it.id == track.id }.toMutableList()
        val insertIdx = (cur.currentIndex + 1).coerceIn(0, filtered.size)
        filtered.add(insertIdx, track)
        val newCurIdx = filtered.indexOfFirst { it.id == cur.currentTrack?.id }.coerceAtLeast(0)
        _uiState.update { it.copy(queue = filtered, currentIndex = newCurIdx) }
        emitToast("已将「${track.title}」设为下一首")
    }

    fun startHeartMode(seedTrack: Track? = null) {
        scope.launch {
            val seed = seedTrack ?: _uiState.value.currentTrack
            val likedPid = repository.getLikedPlaylistId()
            if (likedPid == null) {
                emitToast("请先登录网易云账号以使用心动模式")
                return@launch
            }
            val actualSeedId = seed?.id ?: repository.likedTrackIds.value.firstOrNull()
            if (actualSeedId == null) {
                emitToast("红心歌单为空，先喜欢一首歌吧")
                return@launch
            }
            emitToast("正在为你生成心动模式队列…")
            val heartTracks = repository.getHeartModeTracks(actualSeedId)
            if (heartTracks.isEmpty()) {
                emitToast("暂时无法获取心动队列，请稍后重试")
                return@launch
            }
            playQueue(
                tracks = heartTracks,
                startIndex = 0,
                sourceLabel = "正在播放 · 心动模式",
                modeOverride = PlayMode.HEART
            )
            emitToast("已开启网易云心动模式")
        }
    }

    fun playSimilarRelay(baseTrack: Track, similarTracks: List<Track>) {
        if (similarTracks.isEmpty()) {
            emitToast("未找到相似歌曲")
            return
        }
        val relayQueue = listOf(baseTrack) + similarTracks.filterNot { it.id == baseTrack.id }
        playQueue(
            tracks = relayQueue,
            startIndex = 1.coerceAtMost(relayQueue.lastIndex),
            sourceLabel = "相似电台 · ${baseTrack.title}",
            modeOverride = PlayMode.LOOP
        )
        emitToast("已切换为相似歌曲接力播放")
    }

    fun togglePlayPause() {
        val mc = mediaController ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun seekTo(positionMs: Long) {
        mediaController?.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun playNext() {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        val nextIdx = when (state.playMode) {
            PlayMode.SHUFFLE -> state.queue.indices.random()
            else -> (state.currentIndex + 1) % state.queue.size
        }
        _uiState.update { it.copy(currentIndex = nextIdx) }
        loadAndPlayIndex(nextIdx)
    }

    fun playPrev() {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        val prevIdx = (state.currentIndex - 1 + state.queue.size) % state.queue.size
        _uiState.update { it.copy(currentIndex = prevIdx) }
        loadAndPlayIndex(prevIdx)
    }

    fun playAtIndex(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices) return
        _uiState.update { it.copy(currentIndex = index) }
        loadAndPlayIndex(index)
    }

    fun cyclePlayMode() {
        val next = when (_uiState.value.playMode) {
            PlayMode.LOOP -> PlayMode.SHUFFLE
            PlayMode.SHUFFLE -> PlayMode.REPEAT_ONE
            PlayMode.REPEAT_ONE -> PlayMode.HEART
            PlayMode.HEART -> PlayMode.LOOP
        }
        if (next == PlayMode.HEART) {
            startHeartMode()
        } else {
            _uiState.update { it.copy(playMode = next) }
            emitToast("已切换为：${next.label}")
        }
    }

    fun reloadCurrentForQuality(quality: AudioQuality) {
        val idx = _uiState.value.currentIndex
        if (idx in _uiState.value.queue.indices) {
            val pos = _uiState.value.positionMs
            loadAndPlayIndex(idx, resumePositionMs = pos, qualityOverride = quality)
        }
    }

    private fun onTrackEnded() {
        if (_uiState.value.playMode == PlayMode.REPEAT_ONE) {
            seekTo(0L)
            mediaController?.play()
        } else {
            playNext()
        }
    }

    private fun loadAndPlayIndex(
        index: Int,
        resumePositionMs: Long = 0L,
        qualityOverride: AudioQuality? = null
    ) {
        val track = _uiState.value.queue.getOrNull(index) ?: return
        loadJob?.cancel()
        loadJob = scope.launch {
            _uiState.update {
                it.copy(
                    isBuffering = true,
                    positionMs = resumePositionMs,
                    durationMs = track.durationMs,
                    lyrics = emptyList(),
                    isTrial = false
                )
            }

            // 异步拉取双语歌词
            launch {
                val parsedLyrics = repository.getLyric(track.id)
                if (_uiState.value.currentTrack?.id == track.id) {
                    _uiState.update { it.copy(lyrics = parsedLyrics) }
                }
            }

            val quality = qualityOverride ?: preferences.audioQuality.first()
            val urlInfo = repository.resolvePlayableSource(track, quality)
            val audioUrl = urlInfo.url
            if (audioUrl.isNullOrBlank()) {
                _uiState.update { it.copy(isBuffering = false, isPlaying = false) }
                emitToast("「${track.title}」暂无版权或需 VIP，自动跳过")
                if (_uiState.value.queue.size > 1) {
                    delay(800L)
                    playNext()
                }
                return@launch
            }

            val mc = ensureController() ?: return@launch
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .apply {
                    if (track.coverUrl.isNotBlank()) {
                        setArtworkUri(Uri.parse(track.coverUrl))
                    }
                }
                .build()

            val item = MediaItem.Builder()
                .setMediaId(track.id.toString())
                .setUri(audioUrl)
                .setMediaMetadata(metadata)
                .build()

            mc.setMediaItem(item, resumePositionMs)
            mc.prepare()
            mc.play()

            _uiState.update { it.copy(isTrial = urlInfo.isTrial) }
            if (urlInfo.isTrial) {
                emitToast("当前曲目为网易云 VIP 试听片段")
            }
            repository.recordPlay(track)
        }
    }

    fun emitToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }
}
