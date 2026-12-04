package com.cloudpulse.music.data.model

import kotlinx.serialization.Serializable

enum class AudioQuality(val apiLevel: String, val label: String, val desc: String) {
    STANDARD("standard", "标准", "128 kbps · 省流量，所有账号可用"),
    EXHIGH("exhigh", "极高", "320 kbps · 均衡清晰"),
    LOSSLESS("lossless", "无损", "FLAC 16bit · 黑胶 VIP 优先直出")
}

enum class PlayMode(val label: String) {
    LOOP("列表循环"),
    SHUFFLE("随机播放"),
    REPEAT_ONE("单曲循环"),
    HEART("心动模式")
}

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
    val localPath: String? = null
) {
    val isVipOnly: Boolean get() = fee == 1 || fee == 4
}

data class TrackUrlInfo(
    val url: String?,
    val isTrial: Boolean,
    val br: Int,
    val level: String
)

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

data class UserProfile(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val level: Int = 0,
    val listenSongs: Int = 0,
    val vipType: Int = 0
)

@Serializable
data class PlayRecordItem(
    val track: Track,
    val playCount: Int,
    val score: Int
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null
)

data class SongComment(
    val commentId: Long,
    val userName: String,
    val avatarUrl: String,
    val content: String,
    val likedCount: Long,
    val timeStr: String,
    val isHot: Boolean = false
)

@Serializable
data class HotSearchItem(
    val rank: Int,
    val keyword: String,
    val content: String,
    val score: Long,
    val iconType: Int // 1 = HOT, 2 = NEW
)

@Serializable
data class DiscoverSnapshot(
    val playlists: List<Playlist> = emptyList(),
    val dailySongs: List<Track> = emptyList()
)

data class QrPollResult(
    val code: Int, // 800 过期, 801 待扫码, 802 待确认, 803 授权成功
    val message: String,
    val nickname: String? = null
)
