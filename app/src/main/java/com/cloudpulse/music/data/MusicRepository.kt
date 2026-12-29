package com.cloudpulse.music.data

import com.cloudpulse.music.data.api.NeteaseApiClient
import com.cloudpulse.music.data.api.PersistentCookieJar
import com.cloudpulse.music.data.fallback.AudioFallbackResolver
import com.cloudpulse.music.data.fallback.OriginalTrackMatcher
import com.cloudpulse.music.data.local.BlockedFallbackSourceEntity
import com.cloudpulse.music.data.local.DailyListenStatEntity
import com.cloudpulse.music.data.local.FallbackMappingEntity
import com.cloudpulse.music.data.local.LocalLikedTrackEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.local.PageCacheStore
import com.cloudpulse.music.data.local.RecentPlayEntity
import com.cloudpulse.music.data.local.SearchHistoryEntity
import com.cloudpulse.music.data.local.TrackDownloadManager
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.sync.GistSyncSummary
import com.cloudpulse.music.data.sync.GitHubGistSyncManager
import com.cloudpulse.music.data.model.AlbumDetail
import com.cloudpulse.music.data.model.AlbumSummary
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.ArtistDetail
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.CommentPage
import com.cloudpulse.music.data.model.CommentSortType
import com.cloudpulse.music.data.model.DiscoverCard
import com.cloudpulse.music.data.model.DiscoverCardKind
import com.cloudpulse.music.data.model.DiscoverSnapshot
import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.FloorCommentPage
import com.cloudpulse.music.data.model.HotSearchItem
import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.PlayRecordItem
import com.cloudpulse.music.data.model.PlaybackSnapshot
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.QrPollResult
import com.cloudpulse.music.data.model.RepliedCommentRef
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.ToplistSummary
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.TrackUrlInfo
import com.cloudpulse.music.data.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

class MusicRepository(
    private val api: NeteaseApiClient,
    private val cookieJar: PersistentCookieJar,
    private val dao: MusicDao,
    val downloadManager: TrackDownloadManager,
    private val pageCache: PageCacheStore,
    private val fallbackResolver: AudioFallbackResolver? = null,
    private val preferences: UserPreferences? = null,
    private val gistSyncManager: GitHubGistSyncManager? = null
) {
    private val bgSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    companion object {
        private const val DISCOVER_TTL_MS = 15L * 60L * 1000L
        private const val HOT_SEARCH_TTL_MS = 15L * 60L * 1000L
        private const val PLAYLIST_TTL_MS = 10L * 60L * 1000L
        private const val PLAY_RECORD_TTL_MS = 10L * 60L * 1000L
        private const val LYRIC_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val PLAYBACK_SNAPSHOT_TTL_MS = 365L * 24L * 60L * 60L * 1000L
        private const val COMMENT_HOT_TTL_MS = 10L * 60L * 1000L
        private const val COMMENT_LATEST_TTL_MS = 2L * 60L * 1000L
        private const val COMMENT_FLOOR_TTL_MS = 3L * 60L * 1000L
        private const val COMMENT_CACHE_PREFIX = "comments_"
        private const val COMMENT_DISK_MAX_FILES = 30
        private const val COMMENT_DISK_FIRST_PAGE_LIMIT = 40
        private const val COMMENT_L1_MAX_ENTRIES = 20
        private const val FLOOR_L1_MAX_ENTRIES = 15
        private const val KEY_DISCOVER_USER = "discover_v2_user"
        private const val KEY_DISCOVER_GUEST = "discover_v2_guest"
        private const val KEY_HOT_SEARCH = "hot_search"
        private const val KEY_PLAYBACK_SNAPSHOT = "playback_snapshot"
    }

    private data class CommentCacheKey(val trackId: Long, val sortType: CommentSortType)
    private data class CachedCommentPage(val page: CommentPage, val savedAtMs: Long)
    private data class FloorCacheKey(val trackId: Long, val parentCommentId: Long)
    private data class CachedFloorPage(val page: FloorCommentPage, val savedAtMs: Long)

    private val commentCacheLock = Any()
    private val commentMemoryCache = object : LinkedHashMap<CommentCacheKey, CachedCommentPage>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CommentCacheKey, CachedCommentPage>?): Boolean =
            size > COMMENT_L1_MAX_ENTRIES
    }
    private val floorMemoryCache = object : LinkedHashMap<FloorCacheKey, CachedFloorPage>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FloorCacheKey, CachedFloorPage>?): Boolean =
            size > FLOOR_L1_MAX_ENTRIES
    }
    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _likedTrackIds = MutableStateFlow<Set<Long>>(emptySet())
    val likedTrackIds: StateFlow<Set<Long>> = _likedTrackIds.asStateFlow()

    @Volatile private var cachedLocalLikedTracks: List<Track> = emptyList()

    data class LikeToggleResult(
        val liked: Boolean,
        val isLocalOnly: Boolean = false
    )

    private val _userPlaylists = MutableStateFlow<List<Playlist>>(emptyList())
    val userPlaylists: StateFlow<List<Playlist>> = _userPlaylists.asStateFlow()

    private val _subscribedArtistIds = MutableStateFlow<Set<Long>>(emptySet())
    val subscribedArtistIds: StateFlow<Set<Long>> = _subscribedArtistIds.asStateFlow()

    private val redCountCache = ConcurrentHashMap<Long, String>()
    private data class CachedArtistCatalog(val tracks: List<Track>, val exhausted: Boolean)
    private val artistCatalogCache = ConcurrentHashMap<Long, CachedArtistCatalog>()

    fun isLoggedIn(): Boolean = cookieJar.hasMusicU() && _userProfile.value != null

    private val totalListenSecondsFlow: Flow<Long> = dao.observeTotalListenSeconds()
    private val recentPlaysFlow: Flow<List<RecentPlayEntity>> = dao.observeRecentPlays()
    private val downloadsFlow: Flow<List<Track>> =
        dao.observeDownloads().map { list -> list.map { it.toTrack() } }
    private val searchHistoryFlow: Flow<List<String>> = dao.observeSearchHistory()
    @Volatile private var cachedTodayKey: String? = null
    @Volatile private var cachedTodayFlow: Flow<Long>? = null

    fun observeTodayListenSeconds(): Flow<Long> {
        val today = LocalDate.now().toString()
        val existing = cachedTodayFlow
        if (cachedTodayKey == today && existing != null) return existing
        val flow = dao.observeDayListenSeconds(today).map { it ?: 0L }
        cachedTodayKey = today
        cachedTodayFlow = flow
        return flow
    }

    fun observeTotalListenSeconds(): Flow<Long> = totalListenSecondsFlow

    fun observeRecentPlays(): Flow<List<RecentPlayEntity>> = recentPlaysFlow

    fun observeDownloads(): Flow<List<Track>> = downloadsFlow

    fun observeSearchHistory(): Flow<List<String>> = searchHistoryFlow

    suspend fun refreshAccountState(): UserProfile? {
        val prevUid = _userProfile.value?.userId
        val localLiked = dao.getAllLocalLikedTracks().map { it.toTrack() }
        cachedLocalLikedTracks = localLiked
        val localLikedIds = localLiked.mapTo(HashSet()) { it.id }

        if (!cookieJar.hasMusicU()) {
            _userProfile.value = null
            _likedTrackIds.value = localLikedIds
            _userPlaylists.value = emptyList()
            _subscribedArtistIds.value = emptySet()
            if (prevUid != null) clearCommentCaches()
            return null
        }
        val profile = api.getAccountProfile()
        _userProfile.value = profile
        if (prevUid != profile?.userId) {
            clearCommentCaches()
        }
        if (profile != null) {
            _likedTrackIds.value = api.getLikeList(profile.userId) + localLikedIds
            _userPlaylists.value = api.getUserPlaylists(profile.userId)
            _subscribedArtistIds.value = api.getSubscribedArtistIds()
        }
        triggerSilentGistSync()
        return profile
    }

    /** 主动执行一次 GitHub Gist 双向同步，并刷新本机红心内存态与歌单缓存。 */
    suspend fun syncWithGist(): Result<GistSyncSummary> {
        val manager = gistSyncManager
            ?: return Result.failure(IllegalStateException("同步服务未初始化"))
        val res = manager.syncNow()
        if (res.isSuccess) {
            refreshLocalLikedMemoryState()
        }
        return res
    }

    private fun triggerSilentGistSync() {
        val manager = gistSyncManager ?: return
        val prefs = preferences ?: return
        bgSyncScope.launch {
            val cfg = runCatching { prefs.gistSyncConfig.first() }.getOrNull() ?: return@launch
            if (!cfg.isConfigured) return@launch
            val res = runCatching { manager.syncNow() }.getOrNull()
            if (res?.isSuccess == true) {
                refreshLocalLikedMemoryState()
            }
        }
    }

    private suspend fun refreshLocalLikedMemoryState() {
        val prevLocalIds = cachedLocalLikedTracks.mapTo(HashSet()) { it.id }
        val freshLocal = dao.getAllLocalLikedTracks().map { it.toTrack() }
        cachedLocalLikedTracks = freshLocal
        val freshLocalIds = freshLocal.mapTo(HashSet()) { it.id }
        val cloudOnly = _likedTrackIds.value - prevLocalIds
        _likedTrackIds.value = cloudOnly + freshLocalIds
        getLikedPlaylistId()?.let { pageCache.clearKeys("playlist_$it") }
    }

    suspend fun refreshUserPlaylists() {
        val uid = _userProfile.value?.userId ?: return
        val fresh = api.getUserPlaylists(uid)
        if (fresh.isNotEmpty()) {
            _userPlaylists.value = fresh
        }
    }

    suspend fun createQrKey(): String? = api.createQrKey()
    fun buildQrLoginUrl(key: String): String = api.buildQrLoginUrl(key)
    suspend fun checkQrStatus(key: String): QrPollResult = api.checkQrStatus(key)

    suspend fun importCookieAndLogin(raw: String): UserProfile? {
        cookieJar.importRawCookie(raw)
        return refreshAccountState()
    }

    fun logout() {
        cookieJar.clearAuthCookies()
        _userProfile.value = null
        _likedTrackIds.value = emptySet()
        _userPlaylists.value = emptyList()
        _subscribedArtistIds.value = emptySet()
        pageCache.clearKeys(KEY_DISCOVER_USER)
        pageCache.clearPrefix("play_record_")
        clearCommentCaches()
    }

    fun getLikedPlaylistId(): Long? =
        _userPlaylists.value.firstOrNull { it.specialType == 5 }?.id
            ?: _userPlaylists.value.firstOrNull { it.isMine }?.id

    private fun discoverCacheKey(isLoggedIn: Boolean): String =
        if (isLoggedIn) KEY_DISCOVER_USER else KEY_DISCOVER_GUEST

    /** 同步读取发现页内存缓存（切 Tab 返回时首帧零延迟渲染）。 */
    fun peekDiscoverCache(isLoggedIn: Boolean): PageCacheStore.SnapshotResult<DiscoverSnapshot>? =
        pageCache.peekMemory(discoverCacheKey(isLoggedIn), DISCOVER_TTL_MS)

    /** 优先内存、其次磁盘快照恢复发现页（冷启动秒开）。 */
    suspend fun loadDiscoverSnapshot(isLoggedIn: Boolean): PageCacheStore.SnapshotResult<DiscoverSnapshot>? =
        pageCache.loadSnapshot(discoverCacheKey(isLoggedIn), DISCOVER_TTL_MS, DiscoverSnapshot.serializer())

    /** 拉取发现页最新数据并写回内存 + 磁盘缓存；断网返回空时不冲掉旧缓存。 */
    suspend fun refreshDiscoverData(isLoggedIn: Boolean, forceRefresh: Boolean = false): DiscoverSnapshot {
        val key = discoverCacheKey(isLoggedIn)
        if (!forceRefresh) {
            pageCache.peekMemory<DiscoverSnapshot>(key, DISCOVER_TTL_MS)
                ?.takeIf { it.isFresh && it.data.cards.isNotEmpty() }
                ?.let { return it.data }
        }

        val fallback = pageCache.peekMemory<DiscoverSnapshot>(key, DISCOVER_TTL_MS)?.data
        return coroutineScope {
            val hintJob = async { api.getDefaultSearchKeyword() }
            val bannersJob = async { api.getDiscoverBanners() }
            val playlistsJob = async { api.getPersonalizedPlaylists(limit = 10) }
            val newSongsJob = async { api.getRecommendedNewSongs(limit = 15) }
            val toplistsJob = async { api.getToplistsSummary() }
            val dailyJob = async { if (isLoggedIn) api.getDailyRecommendSongs() else emptyList() }
            val artistsJob = async {
                if (isLoggedIn) {
                    api.getSubscribedArtists(limit = 8).ifEmpty { api.getTopArtists(limit = 8) }
                } else {
                    api.getTopArtists(limit = 8)
                }
            }
            val mandopopJob = async { api.getCategoryPlaylists("华语", limit = 2) }
            val cantopopJob = async { api.getCategoryPlaylists("粤语", limit = 2) }
            val pureMusicJob = async { api.getCategoryPlaylists("轻音乐", limit = 2) }

            val playlists = playlistsJob.await().ifEmpty { fallback?.playlists.orEmpty() }
            val newSongs = newSongsJob.await().ifEmpty { fallback?.newSongs.orEmpty() }
            val toplists = toplistsJob.await()
            val dailySongs = dailyJob.await().ifEmpty { fallback?.dailySongs.orEmpty() }
            val artists = artistsJob.await()
            val mandopop = mandopopJob.await()
            val cantopop = cantopopJob.await()
            val pureMusic = pureMusicJob.await()
            val banners = bannersJob.await().ifEmpty { fallback?.banners.orEmpty() }
            val searchHint = hintJob.await()
                ?: peekHotSearchList()?.data?.firstOrNull()?.keyword
                ?: fallback?.searchHint
                ?: "搜索单曲、歌手、歌单"

            val builtCards = buildDiscoverCards(
                isLoggedIn = isLoggedIn,
                playlists = playlists,
                dailySongs = dailySongs,
                newSongs = newSongs,
                toplists = toplists,
                artists = artists,
                mandopop = mandopop.firstOrNull(),
                cantopop = cantopop.firstOrNull(),
                pureMusic = pureMusic.firstOrNull()
            ).ifEmpty { fallback?.cards.orEmpty() }

            val merged = DiscoverSnapshot(
                searchHint = searchHint,
                banners = banners,
                cards = builtCards,
                playlists = playlists,
                dailySongs = dailySongs,
                newSongs = newSongs
            )
            if (merged.cards.isNotEmpty() || merged.banners.isNotEmpty()) {
                pageCache.put(key, merged, DiscoverSnapshot.serializer())
            }
            merged
        }
    }

    private fun buildDiscoverCards(
        isLoggedIn: Boolean,
        playlists: List<Playlist>,
        dailySongs: List<Track>,
        newSongs: List<Track>,
        toplists: List<ToplistSummary>,
        artists: List<ArtistBrief>,
        mandopop: Playlist?,
        cantopop: Playlist?,
        pureMusic: Playlist?
    ): List<DiscoverCard> {
        val cards = mutableListOf<DiscoverCard>()
        val usedPlaylistIds = mutableSetOf<Long>()

        // 1. 漫游（固定首卡，复刻截图左上角「漫游 · 多样频道无限畅听」）
        val roamCover = dailySongs.firstOrNull()?.coverUrl
            ?: playlists.lastOrNull()?.coverUrl
            ?: newSongs.lastOrNull()?.coverUrl
            .orEmpty()
        cards += DiscoverCard(
            id = "roam",
            title = "漫游",
            subtitle = "多样频道无限畅听",
            coverUrl = roamCover,
            fallbackColorArgb = 0xFF0C4A6EL,
            kind = DiscoverCardKind.ROAM
        )

        // 2. 每日推荐（登录态优先）或首张精选氛围歌单
        var plCursor = 0
        fun nextPersonalizedPlaylist(): Playlist? {
            while (plCursor < playlists.size) {
                val candidate = playlists[plCursor++]
                if (usedPlaylistIds.add(candidate.id)) return candidate
            }
            return null
        }

        if (isLoggedIn && dailySongs.isNotEmpty()) {
            val firstSong = dailySongs.first()
            cards += DiscoverCard(
                id = "daily_recommend",
                title = "每日推荐",
                subtitle = "从${firstSong.title}听起",
                coverUrl = dailySongs.getOrNull(1)?.coverUrl ?: firstSong.coverUrl,
                fallbackColorArgb = 0xFF6B5839L,
                kind = DiscoverCardKind.DAILY_SONGS
            )
        } else {
            nextPersonalizedPlaylist()?.let { pl ->
                cards += DiscoverCard(
                    id = "pl_${pl.id}",
                    title = pl.name,
                    subtitle = "网易云精选推荐",
                    coverUrl = pl.coverUrl,
                    fallbackColorArgb = 0xFF6B5839L,
                    kind = DiscoverCardKind.PLAYLIST,
                    playlist = pl
                )
            }
        }

        // 3. 新歌新碟（复刻截图「新歌新碟 · 从 xxx 开始听」）
        if (newSongs.isNotEmpty()) {
            val leadArtist = newSongs.first().artist.split(" / ").firstOrNull().orEmpty().ifBlank { newSongs.first().title }
            cards += DiscoverCard(
                id = "new_songs",
                title = "新歌新碟",
                subtitle = "从${leadArtist}开始听",
                coverUrl = newSongs.first().coverUrl,
                fallbackColorArgb = 0xFF14161DL,
                kind = DiscoverCardKind.NEW_SONGS
            )
        }

        // 4. 核心热歌榜（优先 VIP 热歌榜 / 热歌榜）
        val usedChartIds = mutableSetOf<Long>()
        fun pickChart(predicate: (String) -> Boolean): ToplistSummary? {
            val hit = toplists.firstOrNull { !usedChartIds.contains(it.playlist.id) && predicate(it.playlist.name) }
                ?: toplists.firstOrNull { !usedChartIds.contains(it.playlist.id) }
            if (hit != null) {
                usedChartIds += hit.playlist.id
                usedPlaylistIds += hit.playlist.id
            }
            return hit
        }

        pickChart { it.contains("VIP", ignoreCase = true) || it.contains("热歌") }?.let { chart ->
            cards += DiscoverCard(
                id = "chart_${chart.playlist.id}",
                title = chart.playlist.name.removePrefix("云音乐"),
                subtitle = chart.firstTrackLine.ifBlank { chart.updateFrequency.ifBlank { "全站热度实时更新" } },
                coverUrl = chart.playlist.coverUrl,
                fallbackColorArgb = 0xFF18181BL,
                kind = DiscoverCardKind.PLAYLIST,
                playlist = chart.playlist
            )
        }

        // 5. 偏好艺人 #1
        artists.getOrNull(0)?.let { ar ->
            cards += DiscoverCard(
                id = "artist_${ar.id}",
                title = ar.name,
                subtitle = if (ar.alias.isNotBlank()) ar.alias else "热门神曲收割机",
                coverUrl = ar.avatarUrl,
                fallbackColorArgb = 0xFF8C5E4CL,
                kind = DiscoverCardKind.ARTIST,
                artist = ar
            )
        }

        // 6. 华语音乐坐标
        mandopop?.takeIf { usedPlaylistIds.add(it.id) }?.let { pl ->
            cards += DiscoverCard(
                id = "cat_mandopop_${pl.id}",
                title = "华语",
                subtitle = "华语流行 音乐坐标",
                coverUrl = pl.coverUrl,
                fallbackColorArgb = 0xFF475569L,
                kind = DiscoverCardKind.PLAYLIST,
                playlist = pl
            )
        }

        // 7. 偏好艺人 #2
        artists.getOrNull(1)?.let { ar ->
            cards += DiscoverCard(
                id = "artist_${ar.id}",
                title = ar.name,
                subtitle = if (isLoggedIn) "从你喜欢的艺人开始听" else "高人气音乐人精选",
                coverUrl = ar.avatarUrl,
                fallbackColorArgb = 0xFF1F1B24L,
                kind = DiscoverCardKind.ARTIST,
                artist = ar
            )
        }

        // 8. 国风榜 / 特色榜单
        pickChart { it.contains("国风") || it.contains("古风") || it.contains("新歌") }?.let { chart ->
            cards += DiscoverCard(
                id = "chart_${chart.playlist.id}",
                title = chart.playlist.name.removePrefix("云音乐"),
                subtitle = chart.firstTrackLine.ifBlank { chart.updateFrequency.ifBlank { "潮流趋势精选" } },
                coverUrl = chart.playlist.coverUrl,
                fallbackColorArgb = 0xFF78350FL,
                kind = DiscoverCardKind.PLAYLIST,
                playlist = chart.playlist
            )
        }

        // 9. 粤语 & 纯音乐专区
        cantopop?.takeIf { usedPlaylistIds.add(it.id) }?.let { pl ->
            cards += DiscoverCard(
                id = "cat_cantopop_${pl.id}",
                title = "粤语",
                subtitle = "港乐经典 黄金年代",
                coverUrl = pl.coverUrl,
                fallbackColorArgb = 0xFF1E3A5FL,
                kind = DiscoverCardKind.PLAYLIST,
                playlist = pl
            )
        }
        pureMusic?.takeIf { usedPlaylistIds.add(it.id) }?.let { pl ->
            cards += DiscoverCard(
                id = "cat_pure_${pl.id}",
                title = "纯音乐",
                subtitle = "沉浸氛围 放空思绪",
                coverUrl = pl.coverUrl,
                fallbackColorArgb = 0xFF3F4E4FL,
                kind = DiscoverCardKind.PLAYLIST,
                playlist = pl
            )
        }

        // 10. 飙升榜 + 精选氛围歌单补齐至 12 张（确保双列平齐）
        pickChart { it.contains("飙升") }?.let { chart ->
            cards += DiscoverCard(
                id = "chart_${chart.playlist.id}",
                title = chart.playlist.name.removePrefix("云音乐"),
                subtitle = chart.firstTrackLine.ifBlank { chart.updateFrequency.ifBlank { "每日飙升热曲" } },
                coverUrl = chart.playlist.coverUrl,
                fallbackColorArgb = 0xFF4C1D4BL,
                kind = DiscoverCardKind.PLAYLIST,
                playlist = chart.playlist
            )
        }

        val paletteFallbacks = longArrayOf(0xFF2D3A4BL, 0xFF4A3B32L, 0xFF233D4DL, 0xFF3D2C4EL)
        var fallbackIdx = 0
        while (cards.size < 12) {
            val pl = nextPersonalizedPlaylist() ?: break
            cards += DiscoverCard(
                id = "pl_${pl.id}",
                title = pl.name,
                subtitle = "精选氛围歌单",
                coverUrl = pl.coverUrl,
                fallbackColorArgb = paletteFallbacks[fallbackIdx++ % paletteFallbacks.size],
                kind = DiscoverCardKind.PLAYLIST,
                playlist = pl
            )
        }
        // 若总数大于 2 且为奇数，截齐为偶数保证双列收尾工整
        return if (cards.size > 2 && cards.size % 2 != 0) cards.dropLast(1) else cards
    }

    suspend fun getSongById(songId: Long): Track? = api.getSongsDetail(listOf(songId)).firstOrNull()
    suspend fun getPlaylistBrief(playlistId: Long): Playlist? = api.getPlaylistBrief(playlistId)

    suspend fun getDailyRecommendSongs(): List<Track> = api.getDailyRecommendSongs()
    suspend fun getPersonalizedPlaylists(): List<Playlist> = api.getPersonalizedPlaylists()

    private fun mergeWithLocalLikedIfNeeded(playlistId: Long, tracks: List<Track>): List<Track> {
        if (playlistId != getLikedPlaylistId() || cachedLocalLikedTracks.isEmpty()) return tracks
        val merged = LinkedHashMap<Long, Track>(cachedLocalLikedTracks.size + tracks.size)
        cachedLocalLikedTracks.forEach { merged[it.id] = it }
        tracks.forEach { merged.putIfAbsent(it.id, it) }
        return merged.values.toList()
    }

    fun peekPlaylistTracks(playlistId: Long): PageCacheStore.SnapshotResult<List<Track>>? =
        pageCache.peekMemory<List<Track>>("playlist_$playlistId", PLAYLIST_TTL_MS)?.let { snap ->
            snap.copy(data = mergeWithLocalLikedIfNeeded(playlistId, snap.data))
        }

    suspend fun loadPlaylistTracksSnapshot(playlistId: Long): PageCacheStore.SnapshotResult<List<Track>>? {
        if (playlistId == getLikedPlaylistId()) {
            cachedLocalLikedTracks = dao.getAllLocalLikedTracks().map { it.toTrack() }
        }
        return pageCache.loadSnapshot("playlist_$playlistId", PLAYLIST_TTL_MS, ListSerializer(Track.serializer()))?.let { snap ->
            snap.copy(data = mergeWithLocalLikedIfNeeded(playlistId, snap.data))
        }
    }

    suspend fun getPlaylistTracks(playlistId: Long, forceRefresh: Boolean = false): List<Track> {
        val key = "playlist_$playlistId"
        if (playlistId == getLikedPlaylistId()) {
            cachedLocalLikedTracks = dao.getAllLocalLikedTracks().map { it.toTrack() }
        }
        if (!forceRefresh) {
            pageCache.peekMemory<List<Track>>(key, PLAYLIST_TTL_MS)
                ?.takeIf { it.isFresh }
                ?.let { return mergeWithLocalLikedIfNeeded(playlistId, it.data) }
        }
        val fresh = api.getPlaylistTracks(playlistId)
        if (fresh.isNotEmpty()) {
            pageCache.put(key, fresh, ListSerializer(Track.serializer()))
            return mergeWithLocalLikedIfNeeded(playlistId, fresh)
        }
        val fallback = pageCache.peekMemory<List<Track>>(key, PLAYLIST_TTL_MS)?.data.orEmpty()
        return mergeWithLocalLikedIfNeeded(playlistId, fallback)
    }

    fun peekHotSearchList(): PageCacheStore.SnapshotResult<List<HotSearchItem>>? =
        pageCache.peekMemory(KEY_HOT_SEARCH, HOT_SEARCH_TTL_MS)

    suspend fun loadHotSearchSnapshot(): PageCacheStore.SnapshotResult<List<HotSearchItem>>? =
        pageCache.loadSnapshot(KEY_HOT_SEARCH, HOT_SEARCH_TTL_MS, ListSerializer(HotSearchItem.serializer()))

    suspend fun getHotSearchList(forceRefresh: Boolean = false): List<HotSearchItem> {
        if (!forceRefresh) {
            pageCache.peekMemory<List<HotSearchItem>>(KEY_HOT_SEARCH, HOT_SEARCH_TTL_MS)
                ?.takeIf { it.isFresh }
                ?.let { return it.data }
        }
        val fresh = api.getHotSearchList()
        if (fresh.isNotEmpty()) {
            pageCache.put(KEY_HOT_SEARCH, fresh, ListSerializer(HotSearchItem.serializer()))
            return fresh
        }
        return pageCache.peekMemory<List<HotSearchItem>>(KEY_HOT_SEARCH, HOT_SEARCH_TTL_MS)?.data.orEmpty()
    }

    suspend fun searchSongs(keyword: String, recordHistory: Boolean = true): List<Track> {
        if (recordHistory) saveSearchHistory(keyword)
        return api.searchSongs(keyword)
    }

    suspend fun searchPlaylists(keyword: String): List<Playlist> {
        saveSearchHistory(keyword)
        return api.searchPlaylists(keyword)
    }

    suspend fun searchArtists(keyword: String, recordHistory: Boolean = false): List<ArtistBrief> {
        if (recordHistory) saveSearchHistory(keyword)
        return api.searchArtists(keyword)
    }

    // ==================== 歌单管理（新建 / 增删曲目 / 删除） ====================

    suspend fun createPlaylist(name: String, isPrivate: Boolean = false): Result<Playlist> {
        val res = api.createPlaylist(name, isPrivate)
        res.onSuccess { created ->
            val withCreator = if (created.creatorName.isBlank()) {
                created.copy(creatorName = _userProfile.value?.nickname.orEmpty())
            } else {
                created
            }
            val current = _userPlaylists.value
            if (current.none { it.id == withCreator.id }) {
                val liked = current.firstOrNull { it.specialType == 5 }
                _userPlaylists.value = if (liked != null) {
                    listOf(liked, withCreator) + current.filterNot { it.id == liked.id }
                } else {
                    listOf(withCreator) + current
                }
            }
            refreshUserPlaylists()
        }
        return res
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long): Result<Unit> {
        val res = api.manipulatePlaylistTracks(playlistId, trackId, add = true)
        res.onSuccess {
            pageCache.clearKeys("playlist_$playlistId")
            _userPlaylists.value = _userPlaylists.value.map {
                if (it.id == playlistId) it.copy(trackCount = it.trackCount + 1) else it
            }
            refreshUserPlaylists()
        }
        return res
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long): Result<Unit> {
        val res = api.manipulatePlaylistTracks(playlistId, trackId, add = false)
        res.onSuccess {
            pageCache.clearKeys("playlist_$playlistId")
            _userPlaylists.value = _userPlaylists.value.map {
                if (it.id == playlistId) it.copy(trackCount = (it.trackCount - 1).coerceAtLeast(0)) else it
            }
            refreshUserPlaylists()
        }
        return res
    }

    suspend fun deletePlaylist(playlistId: Long): Result<Unit> {
        val res = api.deletePlaylist(playlistId)
        res.onSuccess {
            pageCache.clearKeys("playlist_$playlistId")
            _userPlaylists.value = _userPlaylists.value.filterNot { it.id == playlistId }
            refreshUserPlaylists()
        }
        return res
    }

    suspend fun togglePlaylistSubscribe(playlist: Playlist): Result<Boolean> {
        val currentlySub = _userPlaylists.value.any { it.id == playlist.id && !it.isMine }
        val targetSub = !currentlySub
        val res = api.setPlaylistSubscribed(playlist.id, targetSub)
        return res.map {
            _userPlaylists.value = if (targetSub) {
                val item = playlist.copy(isMine = false)
                if (_userPlaylists.value.any { it.id == playlist.id }) {
                    _userPlaylists.value
                } else {
                    _userPlaylists.value + item
                }
            } else {
                _userPlaylists.value.filterNot { it.id == playlist.id && !it.isMine }
            }
            refreshUserPlaylists()
            targetSub
        }
    }

    // ==================== 歌手主页、专辑详情与关注 ====================

    suspend fun getArtistHome(artistId: Long): ArtistDetail? {
        val detail = api.getArtistHome(artistId) ?: return null
        if (detail.followed && !_subscribedArtistIds.value.contains(artistId)) {
            _subscribedArtistIds.value = _subscribedArtistIds.value + artistId
        }
        return detail
    }

    suspend fun getArtistSongs(
        artistId: Long,
        offset: Int = 0,
        limit: Int = 50
    ): Pair<List<Track>, Boolean> = api.getArtistSongs(artistId, offset, limit)

    /**
     * 穿透歌手自有曲库检索歌曲（绕过网易云搜索接口对无版权录音室原唱的屏蔽）：
     * 按每页 100 首扫描并缓存于内存，仅对命中的歌曲批量补全高清封面，并按原唱优先排序。
     */
    suspend fun searchSongsInArtistCatalog(
        artistId: Long,
        keyword: String,
        artistNameHint: String = "",
        maxPages: Int = 5
    ): List<Track> {
        val cleanKw = keyword.trim()
        if (artistId <= 0L || cleanKw.isEmpty()) return emptyList()
        val kwTokens = cleanKw.split(Regex("\\s+"))
            .map { OriginalTrackMatcher.normalizeText(it) }
            .filter { it.isNotEmpty() }
            .filterNot { token ->
                artistNameHint.isNotBlank() &&
                    OriginalTrackMatcher.normalizeText(artistNameHint) == token
            }
        val effectiveTokens = if (kwTokens.isNotEmpty()) kwTokens else listOf(OriginalTrackMatcher.normalizeText(cleanKw))

        fun matches(track: Track): Boolean {
            val normTitle = OriginalTrackMatcher.normalizeText(track.title)
            val normAlbum = OriginalTrackMatcher.normalizeText(track.album)
            return effectiveTokens.all { token ->
                normTitle.contains(token) || normAlbum.contains(token)
            }
        }

        val existing = artistCatalogCache[artistId]
        val accumulated = LinkedHashMap<Long, Track>()
        existing?.tracks?.forEach { accumulated[it.id] = it }
        var exhausted = existing?.exhausted == true

        var pagesFetched = 0
        var offset = accumulated.size
        while (!exhausted && pagesFetched < maxPages) {
            // 若已有缓存且已命中精确原唱（非 Live/翻唱），提前结束不继续扫后页
            if (pagesFetched > 0 || existing != null) {
                val quickHits = accumulated.values.filter(::matches)
                val hasCleanOriginal = quickHits.any { t ->
                    val lt = t.title.lowercase()
                    !lt.contains("live") && !lt.contains("现场") && !lt.contains("翻唱") && !lt.contains("伴奏")
                }
                if (hasCleanOriginal) break
            }
            val (batch, more) = api.getArtistSongsRaw(artistId, offset = offset, limit = 100)
            pagesFetched++
            if (batch.isEmpty()) {
                exhausted = true
                break
            }
            val beforeSize = accumulated.size
            batch.forEach { accumulated.putIfAbsent(it.id, it) }
            offset += batch.size
            if (!more || accumulated.size == beforeSize) {
                exhausted = true
            }
        }
        artistCatalogCache[artistId] = CachedArtistCatalog(accumulated.values.toList(), exhausted)

        val rawHits = accumulated.values.filter(::matches)
        if (rawHits.isEmpty()) return emptyList()

        // 仅对命中的歌曲批量补全高清封面与完整元数据
        val missingCoverIds = rawHits.filter { it.coverUrl.isBlank() }.map { it.id }.distinct().take(40)
        val detailMap = if (missingCoverIds.isNotEmpty()) {
            runCatching { api.getSongsDetail(missingCoverIds) }
                .getOrDefault(emptyList())
                .associateBy { it.id }
        } else {
            emptyMap()
        }
        val hydrated = rawHits.map { detailMap[it.id] ?: it }
        val rankKeyword = if (artistNameHint.isNotBlank() && !cleanKw.contains(artistNameHint, ignoreCase = true)) {
            "$artistNameHint $cleanKw"
        } else {
            cleanKw
        }
        return OriginalTrackMatcher.rankSearchResults(rankKeyword, hydrated)
    }

    suspend fun getArtistAlbums(
        artistId: Long,
        offset: Int = 0,
        limit: Int = 30
    ): Pair<List<AlbumSummary>, Boolean> = api.getArtistAlbums(artistId, offset, limit)

    suspend fun getAlbumDetail(albumId: Long): AlbumDetail? = api.getAlbumDetail(albumId)

    suspend fun toggleArtistSubscribe(artistId: Long): Result<Boolean> {
        val currentlySub = _subscribedArtistIds.value.contains(artistId)
        val targetSub = !currentlySub
        val res = api.setArtistSubscribed(artistId, targetSub)
        return res.map {
            _subscribedArtistIds.value = if (targetSub) {
                _subscribedArtistIds.value + artistId
            } else {
                _subscribedArtistIds.value - artistId
            }
            targetSub
        }
    }

    /**
     * 解析曲目关联的歌手列表：优先直接返回 Track 中精确保存的歌手 ID；
     * 若旧缓存/离线下载缺少 ID，则按歌手名实时搜索兜底匹配。
     */
    suspend fun resolveArtistsForTrack(track: Track): List<ArtistBrief> {
        val direct = track.artists.filter { it.id > 0L }
        if (direct.isNotEmpty()) return direct
        val names = track.artist
            .split("/", "、")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "未知歌手" }
        val resolved = mutableListOf<ArtistBrief>()
        for (name in names) {
            val found = api.searchArtists(name, limit = 5)
                .firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: api.searchArtists(name, limit = 3).firstOrNull()
            if (found != null && resolved.none { it.id == found.id }) {
                resolved += found
            }
        }
        return resolved
    }

    suspend fun saveSearchHistory(keyword: String) {
        val k = keyword.trim()
        if (k.isNotEmpty()) {
            dao.upsertSearchHistory(SearchHistoryEntity(k, System.currentTimeMillis()))
        }
    }

    suspend fun clearSearchHistory() = dao.clearSearchHistory()

    fun peekUserPlayRecord(type: Int): PageCacheStore.SnapshotResult<List<PlayRecordItem>>? {
        val uid = _userProfile.value?.userId ?: return null
        return pageCache.peekMemory("play_record_${uid}_$type", PLAY_RECORD_TTL_MS)
    }

    suspend fun loadUserPlayRecordSnapshot(type: Int): PageCacheStore.SnapshotResult<List<PlayRecordItem>>? {
        val uid = _userProfile.value?.userId ?: return null
        return pageCache.loadSnapshot(
            "play_record_${uid}_$type",
            PLAY_RECORD_TTL_MS,
            ListSerializer(PlayRecordItem.serializer())
        )
    }

    suspend fun getUserPlayRecord(type: Int, forceRefresh: Boolean = false): List<PlayRecordItem> {
        val uid = _userProfile.value?.userId ?: return emptyList()
        val key = "play_record_${uid}_$type"
        if (!forceRefresh) {
            pageCache.peekMemory<List<PlayRecordItem>>(key, PLAY_RECORD_TTL_MS)
                ?.takeIf { it.isFresh }
                ?.let { return it.data }
        }
        val fresh = api.getUserPlayRecord(uid, type)
        if (fresh.isNotEmpty()) {
            pageCache.put(key, fresh, ListSerializer(PlayRecordItem.serializer()))
            return fresh
        }
        return pageCache.peekMemory<List<PlayRecordItem>>(key, PLAY_RECORD_TTL_MS)?.data.orEmpty()
    }

    suspend fun toggleLike(track: Track): Result<LikeToggleResult> {
        val trackId = track.id
        val currentlyLiked = _likedTrackIds.value.contains(trackId)
        val targetLike = !currentlyLiked
        val existedLocally = dao.getLocalLikedTrack(trackId) != null

        // 若该曲目原本是本地红心，取消红心时直接删本地记录（并顺手尝试同步云端，不阻塞）
        if (!targetLike && existedLocally) {
            dao.deleteLocalLikedTrack(trackId)
            preferences?.markLocalLikeDeleted(trackId)
            cachedLocalLikedTracks = cachedLocalLikedTracks.filterNot { it.id == trackId }
            downloadManager.removeTrackAudioCache(trackId)
            _likedTrackIds.value = _likedTrackIds.value - trackId
            runCatching { api.likeTrack(trackId, false) }
            getLikedPlaylistId()?.let { pageCache.clearKeys("playlist_$it") }
            triggerSilentGistSync()
            return Result.success(LikeToggleResult(liked = false, isLocalOnly = true))
        }

        val radioRes = api.likeTrack(trackId, targetLike)
        var ok = radioRes.isSuccess
        var lastError = radioRes.exceptionOrNull()?.message

        val likedPid = getLikedPlaylistId() ?: run {
            refreshUserPlaylists()
            getLikedPlaylistId()
        }
        if (!ok && likedPid != null) {
            val fallbackRes = api.manipulatePlaylistTracks(likedPid, trackId, add = targetLike)
            val alreadyIn = targetLike && fallbackRes.exceptionOrNull()?.message?.contains("已在") == true
            ok = fallbackRes.isSuccess || alreadyIn
            if (!ok) {
                lastError = fallbackRes.exceptionOrNull()?.message ?: lastError
            }
        }

        if (ok) {
            _likedTrackIds.value = if (currentlyLiked) {
                downloadManager.removeTrackAudioCache(trackId)
                _likedTrackIds.value - trackId
            } else {
                _likedTrackIds.value + trackId
            }
            if (likedPid != null) {
                pageCache.clearKeys("playlist_$likedPid")
            }
            return Result.success(LikeToggleResult(liked = targetLike, isLocalOnly = false))
        }

        // 网易云服务端硬性拒收的下架/无版权歌曲：无缝转存本地红心并融合进「我喜欢的音乐」
        val isUnavailableOnCloud = targetLike && (
            lastError?.contains("下架") == true ||
                lastError?.contains("无版权") == true ||
                lastError?.contains("无法收藏") == true ||
                lastError?.contains("版权") == true
            )
        if (isUnavailableOnCloud) {
            dao.upsertLocalLikedTrack(
                LocalLikedTrackEntity(
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    coverUrl = track.coverUrl,
                    durationMs = track.durationMs,
                    fee = track.fee,
                    likedAt = System.currentTimeMillis()
                )
            )
            preferences?.unmarkLocalLikeDeleted(track.id)
            cachedLocalLikedTracks = listOf(track) + cachedLocalLikedTracks.filterNot { it.id == track.id }
            _likedTrackIds.value = _likedTrackIds.value + trackId
            if (likedPid != null) {
                pageCache.clearKeys("playlist_$likedPid")
            }
            triggerSilentGistSync()
            return Result.success(LikeToggleResult(liked = true, isLocalOnly = true))
        }

        return Result.failure(IllegalStateException(lastError ?: "收藏操作失败"))
    }

    suspend fun getHeartModeTracks(seedTrackId: Long): List<Track> {
        val likedPid = getLikedPlaylistId() ?: return emptyList()
        return api.getHeartModeTracks(seedTrackId, likedPid)
    }

    suspend fun getPersonalFmTracks(): List<Track> = api.getPersonalFm()

    suspend fun trashFmTrack(trackId: Long): Boolean = api.trashFmTrack(trackId)

    fun peekSongRedCount(trackId: Long): String? = redCountCache[trackId]

    suspend fun getSongRedCount(trackId: Long): String? {
        redCountCache[trackId]?.let { return it }
        val fresh = api.getSongRedCount(trackId)?.takeIf { it.isNotBlank() } ?: return null
        redCountCache[trackId] = fresh
        return fresh
    }

    suspend fun getSimilarSongs(trackId: Long): List<Track> = api.getSimilarSongs(trackId)

    suspend fun resolvePlayableSource(
        track: Track,
        quality: AudioQuality,
        enableFallback: Boolean = true,
        fallbackOnTrial: Boolean = true,
        forceRefreshFallback: Boolean = false
    ): TrackUrlInfo {
        val downloaded = dao.getDownload(track.id)?.takeIf { File(it.localPath).exists() }
        // 若用户对该曲目（或同歌签名）手动绑定了备用音源，优先尊重手动绑定（不受自动换源开关限制；晚于旧下载时也优先）
        val savedManual = fallbackResolver?.getSavedMapping(track)?.takeIf { it.isManual }
        val preferManualOverDownload = savedManual != null &&
            (downloaded == null || savedManual.updatedAt > downloaded.downloadedAt)
        var manualFallbackFailed = false
        if (preferManualOverDownload) {
            val manualInfo = fallbackResolver.resolveFallback(track, forceRefresh = forceRefreshFallback)
            if (manualInfo != null && !manualInfo.url.isNullOrBlank()) {
                return manualInfo
            }
            manualFallbackFailed = true
        }

        if (downloaded != null) {
            return TrackUrlInfo(
                url = File(downloaded.localPath).toURI().toString(),
                isTrial = false,
                br = 999000,
                level = downloaded.qualityLabel,
                provider = AudioSourceProvider.LOCAL,
                sourceLabel = AudioSourceProvider.LOCAL.shortLabel
            )
        }

        val netease = api.getTrackUrl(track.id, quality)
        val needFallback = netease.url.isNullOrBlank() || (netease.isTrial && fallbackOnTrial)
        if (enableFallback && needFallback && !manualFallbackFailed && fallbackResolver != null) {
            val fallback = fallbackResolver.resolveFallback(track, forceRefresh = forceRefreshFallback)
            if (fallback != null && !fallback.url.isNullOrBlank()) {
                return fallback
            }
        }
        return netease
    }

    suspend fun searchFallbackCandidates(track: Track): List<FallbackCandidate> =
        fallbackResolver?.searchCandidates(track).orEmpty()

    suspend fun selectFallbackCandidate(track: Track, candidate: FallbackCandidate): TrackUrlInfo? {
        val wasBlocked = dao.getAllBlockedExternalIds().contains(candidate.externalId)
        val bound = fallbackResolver?.bindManualCandidate(track, candidate) ?: return null
        preferences?.unmarkFallbackDeleted(track.id)
        if (wasBlocked) {
            preferences?.markBlockedSourceDeleted(candidate.externalId)
        }
        triggerSilentGistSync()
        return bound
    }

    suspend fun clearFallbackMapping(trackId: Long) {
        fallbackResolver?.clearMapping(trackId)
        preferences?.markFallbackDeleted(trackId)
        triggerSilentGistSync()
    }

    /** 屏蔽不想要的 B站音源；若清除了当前曲目的已绑定映射则返回 true。 */
    suspend fun blockFallbackCandidate(track: Track, candidate: FallbackCandidate): Boolean {
        val clearedCurrent = fallbackResolver?.blockCandidate(track, candidate) == true
        preferences?.unmarkBlockedSourceDeleted(candidate.externalId)
        if (clearedCurrent) {
            preferences?.markFallbackDeleted(track.id)
        }
        triggerSilentGistSync()
        return clearedCurrent
    }

    suspend fun unblockFallbackSource(externalId: String) {
        fallbackResolver?.unblockSource(externalId)
        preferences?.markBlockedSourceDeleted(externalId)
        triggerSilentGistSync()
    }

    suspend fun getBlockedFallbackSources(track: Track): List<BlockedFallbackSourceEntity> =
        fallbackResolver?.getBlockedSourcesForTrack(track).orEmpty()

    suspend fun getSavedFallbackMapping(track: Track): FallbackMappingEntity? =
        fallbackResolver?.getSavedMapping(track)

    suspend fun getSavedFallbackMapping(trackId: Long): FallbackMappingEntity? =
        fallbackResolver?.getSavedMapping(trackId)

    suspend fun getLyric(trackId: Long): List<LyricLine> {
        val key = "lyric_$trackId"
        val cached = pageCache.loadSnapshot(key, LYRIC_TTL_MS, ListSerializer(LyricLine.serializer()))
        if (cached != null && cached.isFresh && cached.data.isNotEmpty()) {
            return cached.data
        }
        val fresh = api.getLyric(trackId)
        if (fresh.isNotEmpty()) {
            pageCache.put(key, fresh, ListSerializer(LyricLine.serializer()))
            return fresh
        }
        return cached?.data.orEmpty()
    }

    suspend fun loadPlaybackSnapshot(): PlaybackSnapshot? =
        pageCache.loadSnapshot(KEY_PLAYBACK_SNAPSHOT, PLAYBACK_SNAPSHOT_TTL_MS, PlaybackSnapshot.serializer())
            ?.data

    suspend fun savePlaybackSnapshot(snapshot: PlaybackSnapshot) {
        if (snapshot.queue.isEmpty()) {
            pageCache.clearKeys(KEY_PLAYBACK_SNAPSHOT)
            return
        }
        pageCache.put(KEY_PLAYBACK_SNAPSHOT, snapshot, PlaybackSnapshot.serializer())
    }

    /**
     * 兼容调用方（如切歌预取评论数）：默认预热「最热」第 1 页并自动写入 L1/L2 缓存。
     */
    suspend fun getSongComments(trackId: Long): Pair<List<SongComment>, Long> {
        val page = loadCommentsFirstPage(trackId, CommentSortType.HOT, forceRefresh = false)
        return page.comments to page.totalCount
    }

    private fun commentTtlMs(sortType: CommentSortType): Long = when (sortType) {
        CommentSortType.HOT -> COMMENT_HOT_TTL_MS
        CommentSortType.LATEST -> COMMENT_LATEST_TTL_MS
    }

    private fun commentDiskKey(trackId: Long, sortType: CommentSortType): String =
        "${COMMENT_CACHE_PREFIX}${trackId}_${sortType.name.lowercase()}"

    fun clearCommentCaches() {
        synchronized(commentCacheLock) {
            commentMemoryCache.clear()
            floorMemoryCache.clear()
        }
        pageCache.clearPrefix(COMMENT_CACHE_PREFIX)
    }

    /** 同步读取 L1 内存中的评论分页进度（含是否新鲜），打开弹窗或切换 Tab 时首帧零闪烁。 */
    fun peekCachedComments(trackId: Long, sortType: CommentSortType): Pair<CommentPage, Boolean>? {
        val key = CommentCacheKey(trackId, sortType)
        val entry = synchronized(commentCacheLock) { commentMemoryCache[key] } ?: return null
        val isFresh = (System.currentTimeMillis() - entry.savedAtMs) < commentTtlMs(sortType)
        return entry.page to isFresh
    }

    /** 优先 L1、其次 L2 磁盘首屏快照读取评论（SWR 立即渲染用）。 */
    suspend fun loadCachedCommentsSnapshot(
        trackId: Long,
        sortType: CommentSortType
    ): Pair<CommentPage, Boolean>? {
        peekCachedComments(trackId, sortType)?.let { return it }
        val ttl = commentTtlMs(sortType)
        val disk = pageCache.loadSnapshot(
            key = commentDiskKey(trackId, sortType),
            ttlMs = ttl,
            serializer = CommentPage.serializer()
        ) ?: return null
        val savedAt = if (disk.isFresh) System.currentTimeMillis() else 0L
        synchronized(commentCacheLock) {
            commentMemoryCache[CommentCacheKey(trackId, sortType)] = CachedCommentPage(disk.data, savedAt)
        }
        return disk.data to disk.isFresh
    }

    /** 加载指定排序的第 1 页评论（命中新鲜缓存免请求；刷新成功自动写入 L1 + L2）。 */
    suspend fun loadCommentsFirstPage(
        trackId: Long,
        sortType: CommentSortType,
        forceRefresh: Boolean = false
    ): CommentPage {
        if (!forceRefresh) {
            val cached = loadCachedCommentsSnapshot(trackId, sortType)
            if (cached != null && cached.second && (cached.first.comments.isNotEmpty() || cached.first.totalCount == 0L)) {
                return cached.first
            }
        }
        val fresh = api.getSongCommentsPage(
            songId = trackId,
            sortType = sortType,
            pageNo = 1,
            pageSize = 20,
            cursor = "0"
        )
        if (fresh.comments.isNotEmpty() || fresh.totalCount > 0L) {
            putCommentPageCache(trackId, sortType, fresh, persistDisk = true)
            return fresh
        }
        return peekCachedComments(trackId, sortType)?.first ?: fresh
    }

    /** 无限滚动加载下一页评论并按 commentId 去重合并回 L1 缓存。 */
    suspend fun loadMoreComments(trackId: Long, sortType: CommentSortType): CommentPage {
        val current = peekCachedComments(trackId, sortType)?.first
            ?: return loadCommentsFirstPage(trackId, sortType, forceRefresh = false)
        if (!current.hasMore) return current

        val next = api.getSongCommentsPage(
            songId = trackId,
            sortType = sortType,
            pageNo = current.nextPageNo,
            pageSize = 20,
            cursor = current.cursor
        )
        val existingIds = current.comments.mapTo(HashSet(current.comments.size)) { it.commentId }
        val appended = next.comments.filter { it.commentId !in existingIds }
        val merged = CommentPage(
            comments = current.comments + appended,
            totalCount = maxOf(current.totalCount, next.totalCount),
            hasMore = next.hasMore && appended.isNotEmpty(),
            cursor = next.cursor.ifBlank { current.cursor },
            nextPageNo = next.nextPageNo
        )
        putCommentPageCache(trackId, sortType, merged, persistDisk = false)
        return merged
    }

    private suspend fun putCommentPageCache(
        trackId: Long,
        sortType: CommentSortType,
        page: CommentPage,
        persistDisk: Boolean
    ) {
        val now = System.currentTimeMillis()
        synchronized(commentCacheLock) {
            commentMemoryCache[CommentCacheKey(trackId, sortType)] = CachedCommentPage(page, now)
        }
        if (persistDisk) {
            val diskPayload = page.copy(comments = page.comments.take(COMMENT_DISK_FIRST_PAGE_LIMIT))
            pageCache.put(commentDiskKey(trackId, sortType), diskPayload, CommentPage.serializer())
            pageCache.trimPrefixToLimit(COMMENT_CACHE_PREFIX, COMMENT_DISK_MAX_FILES)
        }
    }

    /** 同步读取 L1 楼中楼缓存。 */
    fun peekCachedFloorComments(trackId: Long, parentCommentId: Long): Pair<FloorCommentPage, Boolean>? {
        val entry = synchronized(commentCacheLock) {
            floorMemoryCache[FloorCacheKey(trackId, parentCommentId)]
        } ?: return null
        val isFresh = (System.currentTimeMillis() - entry.savedAtMs) < COMMENT_FLOOR_TTL_MS
        return entry.page to isFresh
    }

    /** 加载某条主评论的楼中楼第 1 页。 */
    suspend fun loadFloorCommentsFirstPage(
        trackId: Long,
        parentCommentId: Long,
        forceRefresh: Boolean = false
    ): FloorCommentPage {
        if (!forceRefresh) {
            val cached = peekCachedFloorComments(trackId, parentCommentId)
            if (cached != null && cached.second) return cached.first
        }
        val fresh = api.getFloorCommentsPage(
            songId = trackId,
            parentCommentId = parentCommentId,
            limit = 20,
            cursorTime = -1L
        )
        if (fresh.comments.isNotEmpty() || fresh.ownerComment != null || fresh.totalCount == 0L) {
            synchronized(commentCacheLock) {
                floorMemoryCache[FloorCacheKey(trackId, parentCommentId)] =
                    CachedFloorPage(fresh, System.currentTimeMillis())
            }
            return fresh
        }
        return peekCachedFloorComments(trackId, parentCommentId)?.first ?: fresh
    }

    /** 楼中楼触底加载更多回复并去重合并。 */
    suspend fun loadMoreFloorComments(trackId: Long, parentCommentId: Long): FloorCommentPage {
        val current = peekCachedFloorComments(trackId, parentCommentId)?.first
            ?: return loadFloorCommentsFirstPage(trackId, parentCommentId, forceRefresh = false)
        if (!current.hasMore) return current

        val next = api.getFloorCommentsPage(
            songId = trackId,
            parentCommentId = parentCommentId,
            limit = 20,
            cursorTime = current.cursorTime
        )
        val existingIds = current.comments.mapTo(HashSet(current.comments.size)) { it.commentId }
        val appended = next.comments.filter { it.commentId !in existingIds }
        val merged = FloorCommentPage(
            ownerComment = current.ownerComment ?: next.ownerComment,
            comments = current.comments + appended,
            totalCount = maxOf(current.totalCount, next.totalCount),
            hasMore = next.hasMore && appended.isNotEmpty(),
            cursorTime = next.cursorTime
        )
        synchronized(commentCacheLock) {
            floorMemoryCache[FloorCacheKey(trackId, parentCommentId)] =
                CachedFloorPage(merged, System.currentTimeMillis())
        }
        return merged
    }

    /** 点赞或取消点赞歌曲评论，成功后同步更新 L1/L2 所有相关缓存。 */
    suspend fun likeSongComment(trackId: Long, commentId: Long, like: Boolean): Result<Unit> {
        if (!isLoggedIn()) {
            return Result.failure(IllegalStateException("请先登录网易云账号后再点赞"))
        }
        val res = api.likeSongComment(trackId, commentId, like)
        if (res.isSuccess) {
            syncCommentLikeInCaches(trackId, commentId, like)
        }
        return res
    }

    private suspend fun syncCommentLikeInCaches(trackId: Long, commentId: Long, like: Boolean) {
        fun updateItem(c: SongComment): SongComment {
            if (c.commentId != commentId || c.liked == like) return c
            val nextCount = (c.likedCount + if (like) 1L else -1L).coerceAtLeast(0L)
            return c.copy(liked = like, likedCount = nextCount)
        }

        val updatedMainPages = mutableListOf<Pair<CommentSortType, CommentPage>>()
        synchronized(commentCacheLock) {
            CommentSortType.entries.forEach { sort ->
                val key = CommentCacheKey(trackId, sort)
                val entry = commentMemoryCache[key] ?: return@forEach
                var changed = false
                val newList = entry.page.comments.map { item ->
                    val updated = updateItem(item)
                    if (updated !== item) changed = true
                    updated
                }
                if (changed) {
                    val newPage = entry.page.copy(comments = newList)
                    commentMemoryCache[key] = entry.copy(page = newPage)
                    updatedMainPages += sort to newPage
                }
            }
            floorMemoryCache.entries.forEach { (key, entry) ->
                if (key.trackId != trackId) return@forEach
                val newOwner = entry.page.ownerComment?.let(::updateItem)
                val newComments = entry.page.comments.map(::updateItem)
                if (newOwner != entry.page.ownerComment || newComments != entry.page.comments) {
                    floorMemoryCache[key] = entry.copy(
                        page = entry.page.copy(ownerComment = newOwner, comments = newComments)
                    )
                }
            }
        }
        updatedMainPages.forEach { (sort, page) ->
            val diskPayload = page.copy(comments = page.comments.take(COMMENT_DISK_FIRST_PAGE_LIMIT))
            pageCache.put(commentDiskKey(trackId, sort), diskPayload, CommentPage.serializer())
        }
    }

    /** 发表歌曲主评论，成功后置顶写入 LATEST 缓存并递增评论总数。 */
    suspend fun postSongComment(trackId: Long, content: String): Result<SongComment> {
        if (!isLoggedIn()) {
            return Result.failure(IllegalStateException("请先登录网易云账号后再发表评论"))
        }
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("评论内容不能为空"))
        }
        if (trimmed.length > 140) {
            return Result.failure(IllegalArgumentException("评论不能超过 140 字"))
        }
        val res = api.postSongComment(trackId, trimmed)
        val rawComment = res.getOrNull() ?: return res
        val profile = _userProfile.value
        val enriched = rawComment.copy(
            userName = if (rawComment.userName == "我" || rawComment.userName == "网易云用户") {
                profile?.nickname?.takeIf { it.isNotBlank() } ?: rawComment.userName
            } else rawComment.userName,
            avatarUrl = rawComment.avatarUrl.ifBlank { profile?.avatarUrl.orEmpty() }
        )
        val diskUpdates = mutableListOf<Pair<CommentSortType, CommentPage>>()
        synchronized(commentCacheLock) {
            val latestKey = CommentCacheKey(trackId, CommentSortType.LATEST)
            val latestEntry = commentMemoryCache[latestKey]
            if (latestEntry != null) {
                val filtered = latestEntry.page.comments.filterNot { it.commentId == enriched.commentId }
                val newPage = latestEntry.page.copy(
                    comments = listOf(enriched) + filtered,
                    totalCount = latestEntry.page.totalCount + 1L
                )
                commentMemoryCache[latestKey] = CachedCommentPage(newPage, System.currentTimeMillis())
                diskUpdates += CommentSortType.LATEST to newPage
            }
            val hotKey = CommentCacheKey(trackId, CommentSortType.HOT)
            val hotEntry = commentMemoryCache[hotKey]
            if (hotEntry != null) {
                val newHot = hotEntry.page.copy(totalCount = hotEntry.page.totalCount + 1L)
                commentMemoryCache[hotKey] = hotEntry.copy(page = newHot)
                diskUpdates += CommentSortType.HOT to newHot
            }
        }
        diskUpdates.forEach { (sort, page) ->
            val diskPayload = page.copy(comments = page.comments.take(COMMENT_DISK_FIRST_PAGE_LIMIT))
            pageCache.put(commentDiskKey(trackId, sort), diskPayload, CommentPage.serializer())
        }
        return Result.success(enriched)
    }

    /** 回复某条评论（楼中楼），成功后置顶写入楼中楼缓存并同步递增主评论回复数与总评论数。 */
    suspend fun replySongComment(
        trackId: Long,
        parentCommentId: Long,
        targetComment: SongComment,
        content: String
    ): Result<SongComment> {
        if (!isLoggedIn()) {
            return Result.failure(IllegalStateException("请先登录网易云账号后再回复"))
        }
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("回复内容不能为空"))
        }
        if (trimmed.length > 140) {
            return Result.failure(IllegalArgumentException("回复不能超过 140 字"))
        }
        val res = api.replySongComment(trackId, targetComment.commentId, trimmed)
        val rawReply = res.getOrNull() ?: return res
        val profile = _userProfile.value
        val fallbackRef = if (targetComment.commentId != parentCommentId) {
            RepliedCommentRef(
                commentId = targetComment.commentId,
                userName = targetComment.userName,
                content = targetComment.content
            )
        } else null
        val enriched = rawReply.copy(
            userName = if (rawReply.userName == "我" || rawReply.userName == "网易云用户") {
                profile?.nickname?.takeIf { it.isNotBlank() } ?: rawReply.userName
            } else rawReply.userName,
            avatarUrl = rawReply.avatarUrl.ifBlank { profile?.avatarUrl.orEmpty() },
            repliedTo = rawReply.repliedTo ?: fallbackRef
        )

        val diskUpdates = mutableListOf<Pair<CommentSortType, CommentPage>>()
        synchronized(commentCacheLock) {
            val floorKey = FloorCacheKey(trackId, parentCommentId)
            val floorEntry = floorMemoryCache[floorKey]
            if (floorEntry != null) {
                val filtered = floorEntry.page.comments.filterNot { it.commentId == enriched.commentId }
                val newFloor = floorEntry.page.copy(
                    comments = listOf(enriched) + filtered,
                    totalCount = floorEntry.page.totalCount + 1L
                )
                floorMemoryCache[floorKey] = CachedFloorPage(newFloor, System.currentTimeMillis())
            }
            CommentSortType.entries.forEach { sort ->
                val key = CommentCacheKey(trackId, sort)
                val entry = commentMemoryCache[key] ?: return@forEach
                val updatedComments = entry.page.comments.map { c ->
                    if (c.commentId == parentCommentId) c.copy(replyCount = c.replyCount + 1) else c
                }
                val newPage = entry.page.copy(
                    comments = updatedComments,
                    totalCount = entry.page.totalCount + 1L
                )
                commentMemoryCache[key] = entry.copy(page = newPage)
                diskUpdates += sort to newPage
            }
        }
        diskUpdates.forEach { (sort, page) ->
            val diskPayload = page.copy(comments = page.comments.take(COMMENT_DISK_FIRST_PAGE_LIMIT))
            pageCache.put(commentDiskKey(trackId, sort), diskPayload, CommentPage.serializer())
        }
        return Result.success(enriched)
    }

    suspend fun downloadTrack(
        track: Track,
        quality: AudioQuality,
        enableFallback: Boolean = true,
        fallbackOnTrial: Boolean = true
    ): Result<File> {
        val existing = dao.getDownload(track.id)
        if (existing != null && File(existing.localPath).exists()) {
            return Result.success(File(existing.localPath))
        }
        val urlInfo = resolvePlayableSource(
            track = track,
            quality = quality,
            enableFallback = enableFallback,
            fallbackOnTrial = fallbackOnTrial
        )
        val url = urlInfo.url ?: return Result.failure(IllegalStateException("暂无可下载音源（可能受 VIP 限制）"))
        val result = downloadManager.downloadTrack(track, url, quality)
        if (result.isSuccess) {
            runCatching { getLyric(track.id) }
        }
        return result
    }

    suspend fun recordPlay(track: Track) {
        val existing = dao.getRecentPlay(track.id)
        dao.upsertRecentPlay(
            RecentPlayEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                coverUrl = track.coverUrl,
                durationMs = track.durationMs,
                fee = track.fee,
                playCount = (existing?.playCount ?: 0) + 1,
                lastPlayedAt = System.currentTimeMillis()
            )
        )
        dao.trimRecentPlaysToLimit(300)
    }

    /**
     * 登录态下拉取网易云云端最近播放（最多 300 首）与本机记录按时间戳去重融合，保持上限 300 首。
     */
    suspend fun syncCloudRecentPlays(): Int {
        if (!isLoggedIn()) return 0
        val cloud = api.getCloudRecentSongs(limit = 300)
        if (cloud.isEmpty()) return 0
        val localMap = dao.getAllRecentPlays(limit = 300).associateBy { it.trackId }
        val merged = cloud.map { (track, cloudTime) ->
            val local = localMap[track.id]
            RecentPlayEntity(
                trackId = track.id,
                title = track.title.ifBlank { local?.title.orEmpty() },
                artist = track.artist.ifBlank { local?.artist.orEmpty() },
                album = track.album.ifBlank { local?.album.orEmpty() },
                coverUrl = track.coverUrl.ifBlank { local?.coverUrl.orEmpty() },
                durationMs = track.durationMs.takeIf { it > 0L } ?: (local?.durationMs ?: 0L),
                fee = track.fee,
                playCount = (local?.playCount ?: 0).coerceAtLeast(1),
                lastPlayedAt = maxOf(local?.lastPlayedAt ?: 0L, cloudTime)
            )
        }
        dao.upsertRecentPlays(merged)
        dao.trimRecentPlaysToLimit(300)
        return merged.size
    }

    /**
     * 后台静默向网易云上报单曲听歌打卡日志（自动附带有效歌单 sourceId，防止被服务端静默丢弃）。
     */
    suspend fun scrobbleTrack(trackId: Long, playedSeconds: Int): Boolean {
        if (!isLoggedIn() || trackId <= 0L || playedSeconds <= 0) return false
        val sourceId = getLikedPlaylistId() ?: 0L
        return api.scrobbleTrack(trackId, sourceId, playedSeconds)
    }

    suspend fun addListenSeconds(deltaSec: Long) {
        if (deltaSec <= 0L) return
        val dayKey = LocalDate.now().toString()
        val prev = dao.getDayListenSeconds(dayKey) ?: 0L
        dao.upsertDayListenStat(DailyListenStatEntity(dayKey, prev + deltaSec))
    }
}
