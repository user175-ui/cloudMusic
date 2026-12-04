package com.cloudpulse.music.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class HeartSubMode(val label: String) {
    HEART("心动"),
    PERSONAL_FM("私人漫游")
}

@Immutable
data class PlayerUiState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.LOOP,
    val sourceLabel: String = "cloudMusic",
    val isTrial: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
    val redCountLabel: String = "",
    val commentCountLabel: String = "",
    val isInfiniteHeartStream: Boolean = false,
    val heartSubMode: HeartSubMode = HeartSubMode.HEART,
    val isLoadingHeartStream: Boolean = false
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

    /** 播放进度单独成流：每 500ms 变化一次，只让进度条/时间/歌词高亮这些小组件重组。 */
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var mediaController: MediaController? = null
    private val controllerMutex = Mutex()
    private var loadJob: Job? = null
    private var refillJob: Job? = null
    private var accumulatedListenSec = 0L
    private var activeScrobbleTrackId = 0L
    private var activeScrobbleDurationSec = 0
    private var activeScrobbleTicks = 0
    private var scrobbleReportedForCurrent = false
    /** 连续取不到播放地址的次数，达到队列长度即停止自动跳歌，防止无限循环。 */
    private var consecutiveFailures = 0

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
                flushScrobbleIfEligible(forceComplete = true)
                onTrackEnded()
            }
        }
    }

    init {
        startProgressAndListenTimer()
    }

    fun connectIfNeeded() {
        if (mediaController != null) return
        scope.launch { ensureController() }
    }

    /** 唯一连接入口：互斥锁保证并发调用也只会建一个 MediaController、只挂一次监听。 */
    private suspend fun ensureController(): MediaController? = controllerMutex.withLock {
        mediaController?.let { return@withLock it }
        try {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val controller = MediaController.Builder(context, token).buildAsync().await()
            controller.addListener(playerListener)
            mediaController = controller
            controller
        } catch (_: Exception) {
            null // 下次播放时再重连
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
                    _positionMs.value = pos
                    // 时长/播放态不变时 StateFlow 自动去重，不会触发重组
                    _uiState.update { it.copy(durationMs = dur, isPlaying = mc.isPlaying) }
                    if (mc.isPlaying) {
                        accumulatedListenSec += 1 // 500ms tick -> 2 ticks = 1s
                        if (activeScrobbleTrackId > 0L) {
                            activeScrobbleTicks += 1
                            // 单曲持续播放满 20 秒即即时上报一次，保证正在听时网易云最近播放也能同步看到
                            if (!scrobbleReportedForCurrent && activeScrobbleTicks >= 40) {
                                scrobbleReportedForCurrent = true
                                val reportId = activeScrobbleTrackId
                                val reportSec = activeScrobbleDurationSec.takeIf { it > 0 } ?: 20
                                scope.launch { repository.scrobbleTrack(reportId, reportSec) }
                            }
                        }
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
        modeOverride: PlayMode? = null,
        infiniteHeartStream: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _uiState.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIdx,
                sourceLabel = sourceLabel,
                playMode = modeOverride ?: if (it.playMode == PlayMode.HEART) PlayMode.LOOP else it.playMode,
                isInfiniteHeartStream = infiniteHeartStream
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
        startInfiniteHeartStream(subMode = HeartSubMode.HEART, forceRefresh = true, seedTrack = seedTrack)
    }

    /**
     * 启动或切换「心动 / 私人漫游」无限推歌流，并自动支持队尾静默续杯。
     */
    fun startInfiniteHeartStream(
        subMode: HeartSubMode = _uiState.value.heartSubMode,
        forceRefresh: Boolean = false,
        seedTrack: Track? = null
    ) {
        val current = _uiState.value
        if (!forceRefresh && current.isInfiniteHeartStream && current.heartSubMode == subMode && current.queue.isNotEmpty()) {
            return
        }
        scope.launch {
            _uiState.update { it.copy(heartSubMode = subMode, isLoadingHeartStream = true) }
            val fetched = fetchHeartStreamBatch(subMode, seedTrack?.id)
            _uiState.update { it.copy(isLoadingHeartStream = false) }
            if (fetched.isEmpty()) {
                emitToast("暂时无法拉取推荐流，请检查网络或登录状态")
                return@launch
            }
            playQueue(
                tracks = fetched,
                startIndex = 0,
                sourceLabel = if (subMode == HeartSubMode.HEART) "心动模式" else "私人漫游",
                modeOverride = PlayMode.HEART,
                infiniteHeartStream = true
            )
        }
    }

    fun dislikeCurrentAndNext() {
        val cur = _uiState.value.currentTrack ?: return
        scope.launch {
            repository.trashFmTrack(cur.id)
        }
        emitToast("已跳过并优化后续推歌")
        playNext()
    }

    private suspend fun fetchHeartStreamBatch(subMode: HeartSubMode, explicitSeedId: Long?): List<Track> {
        val result = LinkedHashMap<Long, Track>()
        val isLoggedIn = repository.isLoggedIn()

        if (isLoggedIn) {
            if (subMode == HeartSubMode.PERSONAL_FM) {
                // 私人漫游每次返回 3 首，连拉 3 轮组成顺滑缓冲池
                repeat(3) {
                    repository.getPersonalFmTracks().forEach { result[it.id] = it }
                }
            } else {
                val seedId = explicitSeedId
                    ?: _uiState.value.currentTrack?.id
                    ?: repository.likedTrackIds.value.randomOrNull()
                if (seedId != null) {
                    repository.getHeartModeTracks(seedId).forEach { result[it.id] = it }
                }
                // 若心动队列不足，无缝补入私人漫游
                if (result.size < 8) {
                    repeat(2) {
                        repository.getPersonalFmTracks().forEach { result[it.id] = it }
                    }
                }
            }
        }

        // 未登录或接口空返回时的兜底无限流：相似歌曲接力 / 精选推荐歌单
        if (result.isEmpty()) {
            val seed = explicitSeedId ?: _uiState.value.currentTrack?.id
            if (seed != null) {
                repository.getSimilarSongs(seed).forEach { result[it.id] = it }
            }
            if (result.isEmpty()) {
                val playlists = repository.getPersonalizedPlaylists()
                val randomPl = playlists.randomOrNull()
                if (randomPl != null) {
                    repository.getPlaylistTracks(randomPl.id).shuffled().take(20)
                        .forEach { result[it.id] = it }
                }
            }
        }
        return result.values.toList()
    }

    private fun maybeRefillInfiniteStream() {
        val st = _uiState.value
        if (!st.isInfiniteHeartStream) return
        val remaining = st.queue.size - 1 - st.currentIndex
        if (remaining > 4 || refillJob?.isActive == true) return

        refillJob = scope.launch {
            val existingIds = _uiState.value.queue.map { it.id }.toSet()
            val batch = fetchHeartStreamBatch(st.heartSubMode, st.currentTrack?.id)
            val fresh = batch.filterNot { existingIds.contains(it.id) }
            val curTrack = st.currentTrack
            if (fresh.isNotEmpty()) {
                _uiState.update { it.copy(queue = it.queue + fresh) }
            } else if (curTrack != null) {
                // 二级相似歌曲续杯，确保真正无限往下推不断流
                val simi = repository.getSimilarSongs(curTrack.id)
                    .filterNot { existingIds.contains(it.id) }
                if (simi.isNotEmpty()) {
                    _uiState.update { it.copy(queue = it.queue + simi) }
                }
            }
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
        _positionMs.value = positionMs.coerceAtLeast(0L)
    }

    fun playNext() = advanceToNext(fromAutoSkip = false)

    private fun advanceToNext(fromAutoSkip: Boolean) {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        val nextIdx = when (state.playMode) {
            PlayMode.SHUFFLE -> state.queue.indices.random()
            else -> (state.currentIndex + 1) % state.queue.size
        }
        _uiState.update { it.copy(currentIndex = nextIdx) }
        loadAndPlayIndex(nextIdx, fromAutoSkip = fromAutoSkip)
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
            PlayMode.REPEAT_ONE, PlayMode.HEART -> PlayMode.LOOP
        }
        _uiState.update { it.copy(playMode = next) }
        emitToast("已切换为：${next.label}")
    }

    fun reloadCurrentForQuality(quality: AudioQuality) {
        val idx = _uiState.value.currentIndex
        if (idx in _uiState.value.queue.indices) {
            val pos = _positionMs.value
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
        qualityOverride: AudioQuality? = null,
        fromAutoSkip: Boolean = false
    ) {
        val track = _uiState.value.queue.getOrNull(index) ?: return
        if (track.id != activeScrobbleTrackId) {
            flushScrobbleIfEligible(forceComplete = false)
            activeScrobbleTrackId = track.id
            activeScrobbleDurationSec = (track.durationMs / 1000L).toInt().coerceAtLeast(0)
            activeScrobbleTicks = 0
            scrobbleReportedForCurrent = false
        }
        if (!fromAutoSkip) consecutiveFailures = 0
        loadJob?.cancel()
        loadJob = scope.launch {
            _positionMs.value = resumePositionMs
            _uiState.update {
                it.copy(
                    isBuffering = true,
                    durationMs = track.durationMs,
                    lyrics = emptyList(),
                    isTrial = false,
                    redCountLabel = "",
                    commentCountLabel = ""
                )
            }

            // 无限心动推歌队尾自动静默续杯
            maybeRefillInfiniteStream()

            // 异步并发拉取：双语歌词 + 全站红心收藏数 + 评论总数
            launch {
                val parsedLyrics = repository.getLyric(track.id)
                if (_uiState.value.currentTrack?.id == track.id) {
                    _uiState.update { it.copy(lyrics = parsedLyrics) }
                }
            }
            launch {
                val redCount = repository.getSongRedCount(track.id).orEmpty()
                if (_uiState.value.currentTrack?.id == track.id) {
                    _uiState.update { it.copy(redCountLabel = redCount) }
                }
            }
            launch {
                val (_, totalComments) = repository.getSongComments(track.id)
                val formatted = formatCompactCount(totalComments)
                if (_uiState.value.currentTrack?.id == track.id) {
                    _uiState.update { it.copy(commentCountLabel = formatted) }
                }
            }

            val quality = qualityOverride ?: preferences.audioQuality.first()
            val urlInfo = repository.resolvePlayableSource(track, quality)
            val audioUrl = urlInfo.url
            if (audioUrl.isNullOrBlank()) {
                _uiState.update { it.copy(isBuffering = false, isPlaying = false) }
                consecutiveFailures++
                val queueSize = _uiState.value.queue.size
                if (queueSize <= 1 || consecutiveFailures >= queueSize) {
                    consecutiveFailures = 0
                    emitToast("当前队列没有可播放的歌曲（均需 VIP 或暂无版权）")
                    return@launch
                }
                emitToast("「${track.title}」暂无版权或需 VIP，自动跳过")
                delay(800L)
                advanceToNext(fromAutoSkip = true)
                return@launch
            }
            consecutiveFailures = 0

            val mc = ensureController() ?: return@launch
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setDisplayTitle(track.title)
                .setArtist(track.artist)
                .setSubtitle(track.artist)
                .setAlbumTitle(track.album)
                .setIsPlayable(true)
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

    private fun flushScrobbleIfEligible(forceComplete: Boolean) {
        val trackId = activeScrobbleTrackId
        if (trackId <= 0L) return
        val alreadyReported = scrobbleReportedForCurrent
        val rawSec = activeScrobbleTicks / 2
        val durSec = activeScrobbleDurationSec
        val playedSec = if (forceComplete && durSec > 0) maxOf(rawSec, durSec) else rawSec
        activeScrobbleTrackId = 0L
        activeScrobbleDurationSec = 0
        activeScrobbleTicks = 0
        scrobbleReportedForCurrent = false
        if (alreadyReported && !forceComplete) return
        val enough = playedSec >= 15 || (durSec > 0 && playedSec * 2 >= durSec)
        if (!enough) return
        scope.launch {
            repository.scrobbleTrack(trackId, playedSec)
        }
    }

    private fun formatCompactCount(count: Long): String = when {
        count >= 100_000L -> "${count / 10_000L}w+"
        count >= 10_000L -> "%.1fw+".format(count / 10_000.0).replace(".0w+", "w+")
        count >= 1_000L -> "999+"
        count > 0L -> count.toString()
        else -> ""
    }
}
