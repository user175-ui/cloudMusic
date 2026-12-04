package com.cloudpulse.music.data

import com.cloudpulse.music.data.api.NeteaseApiClient
import com.cloudpulse.music.data.api.PersistentCookieJar
import com.cloudpulse.music.data.local.DailyListenStatEntity
import com.cloudpulse.music.data.local.MusicDao
import com.cloudpulse.music.data.local.RecentPlayEntity
import com.cloudpulse.music.data.local.SearchHistoryEntity
import com.cloudpulse.music.data.local.TrackDownloadManager
import com.cloudpulse.music.data.model.AudioQuality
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
import java.io.File
import java.time.LocalDate

class MusicRepository(
    private val api: NeteaseApiClient,
    private val cookieJar: PersistentCookieJar,
    private val dao: MusicDao,
    val downloadManager: TrackDownloadManager
) {
    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _likedTrackIds = MutableStateFlow<Set<Long>>(emptySet())
    val likedTrackIds: StateFlow<Set<Long>> = _likedTrackIds.asStateFlow()

    private val _userPlaylists = MutableStateFlow<List<Playlist>>(emptyList())
    val userPlaylists: StateFlow<List<Playlist>> = _userPlaylists.asStateFlow()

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
            return null
        }
        val profile = api.getAccountProfile()
        _userProfile.value = profile
        if (profile != null) {
            _likedTrackIds.value = api.getLikeList(profile.userId)
            _userPlaylists.value = api.getUserPlaylists(profile.userId)
        }
        return profile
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
    }

    fun getLikedPlaylistId(): Long? =
        _userPlaylists.value.firstOrNull { it.specialType == 5 }?.id
            ?: _userPlaylists.value.firstOrNull { it.isMine }?.id

    suspend fun getDailyRecommendSongs(): List<Track> = api.getDailyRecommendSongs()
    suspend fun getPersonalizedPlaylists(): List<Playlist> = api.getPersonalizedPlaylists()
    suspend fun getPlaylistTracks(playlistId: Long): List<Track> = api.getPlaylistTracks(playlistId)
    suspend fun getHotSearchList(): List<HotSearchItem> = api.getHotSearchList()

    suspend fun searchSongs(keyword: String): List<Track> {
        saveSearchHistory(keyword)
        return api.searchSongs(keyword)
    }

    suspend fun searchPlaylists(keyword: String): List<Playlist> {
        saveSearchHistory(keyword)
        return api.searchPlaylists(keyword)
    }

    suspend fun saveSearchHistory(keyword: String) {
        val k = keyword.trim()
        if (k.isNotEmpty()) {
            dao.upsertSearchHistory(SearchHistoryEntity(k, System.currentTimeMillis()))
        }
    }

    suspend fun clearSearchHistory() = dao.clearSearchHistory()

    suspend fun getUserPlayRecord(type: Int): List<PlayRecordItem> {
        val uid = _userProfile.value?.userId ?: return emptyList()
        return api.getUserPlayRecord(uid, type)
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
