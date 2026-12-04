package com.cloudpulse.music.data

import com.cloudpulse.music.data.api.NeteaseApiClient
import com.cloudpulse.music.data.api.PersistentCookieJar
import com.cloudpulse.music.data.local.DailyListenStatEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.local.PageCacheStore
import com.cloudpulse.music.data.local.RecentPlayEntity
import com.cloudpulse.music.data.local.SearchHistoryEntity
import com.cloudpulse.music.data.local.TrackDownloadManager
import com.cloudpulse.music.data.model.AlbumDetail
import com.cloudpulse.music.data.model.AlbumSummary
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.ArtistDetail
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.DiscoverSnapshot
import com.cloudpulse.music.data.model.HotSearchItem
import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.PlayRecordItem
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.QrPollResult
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.TrackUrlInfo
import com.cloudpulse.music.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.LocalDate

class MusicRepository(
    private val api: NeteaseApiClient,
    private val cookieJar: PersistentCookieJar,
    private val dao: MusicDao,
    val downloadManager: TrackDownloadManager,
    private val pageCache: PageCacheStore
) {
    companion object {
        private const val DISCOVER_TTL_MS = 15L * 60L * 1000L
        private const val HOT_SEARCH_TTL_MS = 15L * 60L * 1000L
        private const val PLAYLIST_TTL_MS = 10L * 60L * 1000L
        private const val PLAY_RECORD_TTL_MS = 10L * 60L * 1000L
        private const val KEY_DISCOVER_USER = "discover_user"
        private const val KEY_DISCOVER_GUEST = "discover_guest"
        private const val KEY_HOT_SEARCH = "hot_search"
    }
    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _likedTrackIds = MutableStateFlow<Set<Long>>(emptySet())
    val likedTrackIds: StateFlow<Set<Long>> = _likedTrackIds.asStateFlow()

    private val _userPlaylists = MutableStateFlow<List<Playlist>>(emptyList())
    val userPlaylists: StateFlow<List<Playlist>> = _userPlaylists.asStateFlow()

    private val _subscribedArtistIds = MutableStateFlow<Set<Long>>(emptySet())
    val subscribedArtistIds: StateFlow<Set<Long>> = _subscribedArtistIds.asStateFlow()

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
        if (!cookieJar.hasMusicU()) {
            _userProfile.value = null
            _likedTrackIds.value = emptySet()
            _userPlaylists.value = emptyList()
            _subscribedArtistIds.value = emptySet()
            return null
        }
        val profile = api.getAccountProfile()
        _userProfile.value = profile
        if (profile != null) {
            _likedTrackIds.value = api.getLikeList(profile.userId)
            _userPlaylists.value = api.getUserPlaylists(profile.userId)
            _subscribedArtistIds.value = api.getSubscribedArtistIds()
        }
        return profile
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
                ?.takeIf { it.isFresh }
                ?.let { return it.data }
        }
        val playlists = api.getPersonalizedPlaylists()
        val dailySongs = if (isLoggedIn) {
            api.getDailyRecommendSongs()
        } else {
            playlists.firstOrNull()?.let { getPlaylistTracks(it.id, forceRefresh = forceRefresh).take(12) }.orEmpty()
        }
        val fallback = pageCache.peekMemory<DiscoverSnapshot>(key, DISCOVER_TTL_MS)?.data
        val merged = DiscoverSnapshot(
            playlists = playlists.ifEmpty { fallback?.playlists.orEmpty() },
            dailySongs = dailySongs.ifEmpty { fallback?.dailySongs.orEmpty() }
        )
        if (merged.playlists.isNotEmpty() || merged.dailySongs.isNotEmpty()) {
            pageCache.put(key, merged, DiscoverSnapshot.serializer())
        }
        return merged
    }

    suspend fun getDailyRecommendSongs(): List<Track> = api.getDailyRecommendSongs()
    suspend fun getPersonalizedPlaylists(): List<Playlist> = api.getPersonalizedPlaylists()

    fun peekPlaylistTracks(playlistId: Long): PageCacheStore.SnapshotResult<List<Track>>? =
        pageCache.peekMemory("playlist_$playlistId", PLAYLIST_TTL_MS)

    suspend fun loadPlaylistTracksSnapshot(playlistId: Long): PageCacheStore.SnapshotResult<List<Track>>? =
        pageCache.loadSnapshot("playlist_$playlistId", PLAYLIST_TTL_MS, ListSerializer(Track.serializer()))

    suspend fun getPlaylistTracks(playlistId: Long, forceRefresh: Boolean = false): List<Track> {
        val key = "playlist_$playlistId"
        if (!forceRefresh) {
            pageCache.peekMemory<List<Track>>(key, PLAYLIST_TTL_MS)
                ?.takeIf { it.isFresh }
                ?.let { return it.data }
        }
        val fresh = api.getPlaylistTracks(playlistId)
        if (fresh.isNotEmpty()) {
            pageCache.put(key, fresh, ListSerializer(Track.serializer()))
            return fresh
        }
        return pageCache.peekMemory<List<Track>>(key, PLAYLIST_TTL_MS)?.data.orEmpty()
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

    suspend fun searchSongs(keyword: String): List<Track> {
        saveSearchHistory(keyword)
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

    suspend fun toggleLike(trackId: Long): Boolean {
        val currentlyLiked = _likedTrackIds.value.contains(trackId)
        val ok = api.likeTrack(trackId, !currentlyLiked)
        if (ok) {
            _likedTrackIds.value = if (currentlyLiked) {
                _likedTrackIds.value - trackId
            } else {
                _likedTrackIds.value + trackId
            }
        }
        return ok
    }

    suspend fun getHeartModeTracks(seedTrackId: Long): List<Track> {
        val likedPid = getLikedPlaylistId() ?: return emptyList()
        return api.getHeartModeTracks(seedTrackId, likedPid)
    }

    suspend fun getPersonalFmTracks(): List<Track> = api.getPersonalFm()

    suspend fun trashFmTrack(trackId: Long): Boolean = api.trashFmTrack(trackId)

    suspend fun getSongRedCount(trackId: Long): String? = api.getSongRedCount(trackId)

    suspend fun getSimilarSongs(trackId: Long): List<Track> = api.getSimilarSongs(trackId)

    suspend fun resolvePlayableSource(track: Track, quality: AudioQuality): TrackUrlInfo {
        val downloaded = dao.getDownload(track.id)
        if (downloaded != null && File(downloaded.localPath).exists()) {
            return TrackUrlInfo(
                url = File(downloaded.localPath).toURI().toString(),
                isTrial = false,
                br = 999000,
                level = downloaded.qualityLabel
            )
        }
        return api.getTrackUrl(track.id, quality)
    }

    suspend fun getLyric(trackId: Long): List<LyricLine> = api.getLyric(trackId)

    suspend fun getSongComments(trackId: Long): Pair<List<SongComment>, Long> =
        api.getSongComments(trackId)

    suspend fun downloadTrack(track: Track, quality: AudioQuality): Result<File> {
        val urlInfo = api.getTrackUrl(track.id, quality)
        val url = urlInfo.url ?: return Result.failure(IllegalStateException("暂无可下载音源（可能受 VIP 限制）"))
        return downloadManager.downloadTrack(track, url, quality)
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
    }

    suspend fun addListenSeconds(deltaSec: Long) {
        if (deltaSec <= 0L) return
        val dayKey = LocalDate.now().toString()
        val prev = dao.getDayListenSeconds(dayKey) ?: 0L
        dao.upsertDayListenStat(DailyListenStatEntity(dayKey, prev + deltaSec))
    }
}
