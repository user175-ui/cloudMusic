package com.cloudpulse.music.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class AudioQuality(val apiLevel: String, val label: String, val desc: String) {
    JYMASTER("jymaster", "超清母带", "Master 192kHz/24bit · SVIP 专属"),
    SKY("sky", "沉浸环绕声", "Surround Audio 5.1 声道 · SVIP 专属"),
    JYEFFECT("jyeffect", "高清臻音", "Spatial Audio 96kHz/24bit · VIP"),
    HIRES("hires", "Hi-Res", "高解析度无损 · 黑胶 VIP"),
    LOSSLESS("lossless", "无损 SQ", "FLAC 48kHz/16bit · 黑胶 VIP"),
    EXHIGH("exhigh", "极高 HQ", "320 kbps · 近 CD 细节"),
    STANDARD("standard", "标准", "128 kbps · 省流量，所有账号可用");

    companion object {
        fun fromApiLevel(level: String?): AudioQuality? =
            entries.firstOrNull { it.apiLevel.equals(level, ignoreCase = true) }
    }
}

@Serializable
enum class PlayMode(val label: String) {
    LOOP("列表循环"),
    SHUFFLE("随机播放"),
    REPEAT_ONE("单曲循环"),
    HEART("心动模式")
}

@Immutable
@Serializable
data class ArtistBrief(
    val id: Long,
    val name: String,
    val avatarUrl: String = "",
    val alias: String = "",
    val musicSize: Int = 0,
    val albumSize: Int = 0
)

@Immutable
data class ArtistDetail(
    val artist: ArtistBrief,
    val briefDesc: String,
    val hotSongs: List<Track>,
    val followed: Boolean = false
)

@Immutable
@Serializable
data class AlbumSummary(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val artistName: String,
    val artistId: Long = 0L,
    val publishTimeMs: Long = 0L,
    val size: Int = 0
)

@Immutable
data class AlbumDetail(
    val album: AlbumSummary,
    val description: String,
    val tracks: List<Track>
)

@Immutable
@Serializable
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val fee: Int = 0, // 1 = VIP, 4 = 付费专辑
    val isDownloaded: Boolean = false,
    val localPath: String? = null,
    val artists: List<ArtistBrief> = emptyList()
) {
    val isVipOnly: Boolean get() = fee == 1 || fee == 4
}

enum class AudioSourceProvider(val shortLabel: String) {
    NETEASE("网易云"),
    LOCAL("本地"),
    BILIBILI("B站源")
}

@Immutable
data class FallbackCandidate(
    val provider: AudioSourceProvider,
    val externalId: String,
    val cid: Long = 0L,
    val title: String,
    val author: String,
    val durationMs: Long,
    val playCount: Long = 0L,
    val matchScore: Int = 0
)

@Immutable
data class TrackUrlInfo(
    val url: String?,
    val isTrial: Boolean,
    val br: Int,
    val level: String,
    val provider: AudioSourceProvider = AudioSourceProvider.NETEASE,
    val sourceLabel: String = "",
    val matchedTitle: String = "",
    val externalId: String = ""
)

@Immutable
@Serializable
data class Playlist(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val creatorName: String,
    val trackCount: Int,
    val playCount: Long = 0L,
    val isMine: Boolean = false,
    val specialType: Int = 0 // 5 = 我喜欢的音乐
)

@Immutable
data class UserProfile(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val level: Int = 0,
    val listenSongs: Int = 0,
    val vipType: Int = 0,
    val cloudListenSeconds: Long = 0L
)

@Immutable
@Serializable
data class PlayRecordItem(
    val track: Track,
    val playCount: Int,
    val score: Int
)

@Immutable
@Serializable
data class LyricWord(
    val startMs: Long,
    val durationMs: Long,
    val text: String
) {
    val endMs: Long get() = startMs + durationMs.coerceAtLeast(1L)
}

@Immutable
@Serializable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
    val durationMs: Long = 0L,
    val words: List<LyricWord> = emptyList(),
    val romaji: String? = null
) {
    val hasWordTimings: Boolean get() = words.isNotEmpty()
}

@Immutable
@Serializable
data class PlaybackSnapshot(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val playMode: PlayMode = PlayMode.LOOP,
    val sourceLabel: String = "cloudMusic"
)

@Serializable
enum class CommentSortType(val apiSortType: Int, val label: String) {
    HOT(2, "最热"),
    LATEST(3, "最新")
}

@Immutable
@Serializable
data class RepliedCommentRef(
    val commentId: Long = 0L,
    val userName: String = "",
    val content: String = ""
)

@Immutable
@Serializable
data class SongComment(
    val commentId: Long,
    val userName: String,
    val avatarUrl: String,
    val content: String,
    val likedCount: Long,
    val timeStr: String,
    val timeMs: Long = 0L,
    val isHot: Boolean = false,
    val liked: Boolean = false,
    val ipLocation: String = "",
    val replyCount: Int = 0,
    val repliedTo: RepliedCommentRef? = null
)

@Immutable
@Serializable
data class CommentPage(
    val comments: List<SongComment> = emptyList(),
    val totalCount: Long = 0L,
    val hasMore: Boolean = false,
    val cursor: String = "0",
    val nextPageNo: Int = 2
)

@Immutable
@Serializable
data class FloorCommentPage(
    val ownerComment: SongComment? = null,
    val comments: List<SongComment> = emptyList(),
    val totalCount: Long = 0L,
    val hasMore: Boolean = false,
    val cursorTime: Long = -1L
)

@Immutable
@Serializable
data class HotSearchItem(
    val rank: Int,
    val keyword: String,
    val content: String,
    val score: Long,
    val iconType: Int // 1 = HOT, 2 = NEW
)

@Immutable
@Serializable
enum class BannerTargetType {
    SONG,
    ALBUM,
    PLAYLIST
}

@Immutable
@Serializable
data class DiscoverBanner(
    val id: String,
    val imageUrl: String,
    val typeTitle: String = "",
    val targetType: BannerTargetType,
    val targetId: Long,
    val song: Track? = null
)

@Immutable
@Serializable
enum class DiscoverCardKind {
    ROAM,
    DAILY_SONGS,
    NEW_SONGS,
    PLAYLIST,
    ARTIST,
    ALBUM
}

@Immutable
@Serializable
data class DiscoverCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val fallbackColorArgb: Long = 0xFF1A2234L,
    val kind: DiscoverCardKind,
    val playlist: Playlist? = null,
    val artist: ArtistBrief? = null,
    val album: AlbumSummary? = null
)

@Immutable
data class ToplistSummary(
    val playlist: Playlist,
    val firstTrackLine: String = "",
    val updateFrequency: String = ""
)

@Immutable
@Serializable
data class DiscoverSnapshot(
    val searchHint: String = "",
    val banners: List<DiscoverBanner> = emptyList(),
    val cards: List<DiscoverCard> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val dailySongs: List<Track> = emptyList(),
    val newSongs: List<Track> = emptyList()
)

data class QrPollResult(
    val code: Int, // 800 过期, 801 待扫码, 802 待确认, 803 授权成功
    val message: String,
    val nickname: String? = null
)
