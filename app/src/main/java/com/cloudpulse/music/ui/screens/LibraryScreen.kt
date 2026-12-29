package com.cloudpulse.music.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.local.AudioCacheLimit
import com.cloudpulse.music.data.local.CustomBackgroundStore
import com.cloudpulse.music.data.local.GistSyncConfig
import com.cloudpulse.music.data.local.GlassThemeMode
import com.cloudpulse.music.data.local.ImpulseResponseStore
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.data.model.CustomImpulseItem
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.PlayRecordItem
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.ReverbEngineMode
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.data.model.SoundEffectScene
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.UserProfile
import com.cloudpulse.music.player.EqualizerAudioProcessor
import com.cloudpulse.music.player.SoundEffectAudioProcessor
import com.cloudpulse.music.ui.components.ConnectedEqualizerPanel
import com.cloudpulse.music.ui.components.CustomBackgroundSheet
import com.cloudpulse.music.ui.components.EqualizerPanelColors
import com.cloudpulse.music.ui.components.TrackRowItem
import com.cloudpulse.music.ui.components.formatListenDurationSec
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.components.sizedImageUrl
import com.cloudpulse.music.ui.theme.AdaptiveCenteredPage
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    preferredQuality: AudioQuality,
    onOpenLogin: () -> Unit,
    onOpenRecentPlays: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLikedPlaylist: (Playlist) -> Unit,
    onStartHeartMode: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylistClick: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val profile by repository.userProfile.collectAsState()
    val playlists by repository.userPlaylists.collectAsState()
    val likedIds by repository.likedTrackIds.collectAsState()
    val todayListenSec by repository.observeTodayListenSeconds().collectAsState(initial = 0L)
    val totalListenSec by repository.observeTotalListenSeconds().collectAsState(initial = 0L)
    val downloads by repository.observeDownloads().collectAsState(initial = emptyList())
    val recentPlays by repository.observeRecentPlays().collectAsState(initial = emptyList())

    var segment by remember { mutableIntStateOf(0) } // 0 = 自建歌单, 1 = 收藏歌单
    val likedPlaylist = remember(playlists) {
        playlists.firstOrNull { it.specialType == 5 } ?: playlists.firstOrNull { it.isMine }
    }
    val createdPlaylists = remember(playlists, likedPlaylist) {
        playlists.filter { it.isMine && it.id != likedPlaylist?.id }
    }
    val collectedPlaylists = remember(playlists) {
        playlists.filter { !it.isMine }
    }
    val shownPlaylists = if (segment == 0) createdPlaylists else collectedPlaylists
    val playlistColumns = adaptive.libraryPlaylistColumns
    val useTwoColDashboard = adaptive.useLibraryDashboardTwoColumn

    AdaptiveCenteredPage(maxWidth = 1120.dp) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = adaptive.screenHorizontalPadding,
            end = adaptive.screenHorizontalPadding,
            top = 12.dp,
            bottom = adaptive.listBottomPadding
        )
    ) {
        // 顶栏
        item(key = "lib_top") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("音乐库", color = colors.fg, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .liquidGlass(
                            backdrop = backdrop,
                            shape = CircleShape,
                            blurRadiusPx = 16f,
                            refractionHeightPx = 18f,
                            refractionAmountPx = 36f
                        )
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "设置",
                        tint = colors.fg,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (useTwoColDashboard) {
            // 宽屏双列仪表盘：左账号听歌统计，右「我喜欢的音乐」+ 三快捷入口
            item(key = "lib_wide_dashboard") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    LibraryAccountCard(
                        profile = profile,
                        todayListenSec = todayListenSec,
                        totalListenSec = totalListenSec,
                        onOpenStats = onOpenStats,
                        onOpenLogin = onOpenLogin,
                        modifier = Modifier.weight(1f)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LibraryLikedCard(
                            backdrop = backdrop,
                            profile = profile,
                            likedCount = likedIds.size,
                            likedPlaylist = likedPlaylist,
                            onOpenLikedPlaylist = onOpenLikedPlaylist,
                            onStartHeartMode = onStartHeartMode,
                            onOpenLogin = onOpenLogin,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickTile("最近播放", "${recentPlays.size} 首记录", Modifier.weight(1f), onOpenRecentPlays)
                            QuickTile("听歌排行", "最近 & 周榜", Modifier.weight(1f), onOpenStats)
                            QuickTile("离线下载", "${downloads.size} 首已保存", Modifier.weight(1f), onOpenDownloads)
                        }
                    }
                }
            }
        } else {
            // 手机与窄屏：原样单列排布
            item(key = "lib_account") {
                LibraryAccountCard(
                    profile = profile,
                    todayListenSec = todayListenSec,
                    totalListenSec = totalListenSec,
                    onOpenStats = onOpenStats,
                    onOpenLogin = onOpenLogin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 20.dp)
                )
            }

            item(key = "lib_liked") {
                LibraryLikedCard(
                    backdrop = backdrop,
                    profile = profile,
                    likedCount = likedIds.size,
                    likedPlaylist = likedPlaylist,
                    onOpenLikedPlaylist = onOpenLikedPlaylist,
                    onStartHeartMode = onStartHeartMode,
                    onOpenLogin = onOpenLogin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 20.dp)
                )
            }

            item(key = "lib_quick_tiles") {
                Row(
                    modifier = Modifier
                        .padding(bottom = 20.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickTile("最近播放", "${recentPlays.size} 首记录", Modifier.weight(1f), onOpenRecentPlays)
                    QuickTile("听歌排行", "最近 & 周榜", Modifier.weight(1f), onOpenStats)
                    QuickTile("离线下载", "${downloads.size} 首已保存", Modifier.weight(1f), onOpenDownloads)
                }
            }
        }

        // 收藏夹分段头
        item(key = "lib_segment_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.contentSurface)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("自建歌单", "收藏歌单").forEachIndexed { idx, label ->
                        val act = segment == idx
                        Text(
                            text = label,
                            color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                .clickable { segment = idx }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${shownPlaylists.size} 个", color = colors.fgMuted, fontSize = 12.sp)
                    Row(
                        modifier = Modifier
                            .liquidGlass(
                                backdrop = backdrop,
                                shape = CircleShape,
                                blurRadiusPx = 14f,
                                refractionHeightPx = 14f,
                                refractionAmountPx = 28f
                            )
                            .clip(CircleShape)
                            .clickable {
                                if (profile == null) onOpenLogin() else onCreatePlaylistClick()
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "新建歌单",
                            tint = colors.fg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text("新建", color = colors.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 歌单虚拟化列表 / 大屏 2-3 列网格
        if (shownPlaylists.isEmpty()) {
            item(key = "lib_empty_playlists") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.contentSurface)
                        .clickable(enabled = segment == 0) {
                            if (profile == null) onOpenLogin() else onCreatePlaylistClick()
                        }
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            profile == null -> "登录网易云后同步或新建你的歌单"
                            segment == 0 -> "暂无自建歌单，点此或右上角「+ 新建」"
                            else -> "暂无收藏歌单"
                        },
                        color = colors.fgMuted,
                        fontSize = 13.sp
                    )
                }
            }
        } else if (playlistColumns <= 1) {
            items(
                items = shownPlaylists,
                key = { pl -> "lib_pl_${pl.id}" }
            ) { pl ->
                LibraryPlaylistCard(
                    playlist = pl,
                    onClick = { onOpenPlaylist(pl) },
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .fillMaxWidth()
                )
            }
        } else {
            val playlistRows = shownPlaylists.chunked(playlistColumns)
            items(
                items = playlistRows,
                key = { row -> "lib_pl_row_${row.joinToString("_") { it.id.toString() }}" }
            ) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (col in 0 until playlistColumns) {
                        val pl = row.getOrNull(col)
                        if (pl != null) {
                            LibraryPlaylistCard(
                                playlist = pl,
                                onClick = { onOpenPlaylist(pl) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun LibraryAccountCard(
    profile: UserProfile?,
    todayListenSec: Long,
    totalListenSec: Long,
    onOpenStats: () -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    Box(modifier = modifier) {
        if (profile != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.contentSurface)
                    .clickable(onClick = onOpenStats)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = sizedImageUrl(profile.avatarUrl, 200),
                        contentDescription = profile.nickname,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.contentActive)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = profile.nickname,
                                color = colors.fg,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Lv.${profile.level}",
                                color = colors.fg,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.contentActive)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text("查看网易云听歌排行与本机时长 ›", color = colors.fgSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Row(modifier = Modifier.fillMaxWidth()) {
                    StatCell("累计听歌(首)", profile.listenSongs.toString(), Modifier.weight(1f))
                    StatCell("今日听歌时长", formatListenDurationSec(todayListenSec), Modifier.weight(1f))
                    if (profile.cloudListenSeconds > 0L) {
                        val cloudHours = profile.cloudListenSeconds / 3600L
                        val cloudLabel = if (cloudHours > 0L) "${cloudHours}h" else "${(profile.cloudListenSeconds / 60L).coerceAtLeast(1L)}m"
                        StatCell("云端听歌时长", cloudLabel, Modifier.weight(1f))
                    } else {
                        StatCell("本机总时长", "${totalListenSec / 3600L}h ${(totalListenSec % 3600L) / 60L}m", Modifier.weight(1f))
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.contentSurface)
                    .clickable(onClick = onOpenLogin)
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("登录网易云音乐账号", color = colors.fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("同步红心歌单、收藏夹、心动模式与听歌记录", color = colors.fgSecondary, fontSize = 12.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "去登录",
                    color = colors.primaryBtnFg,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primaryBtnBg)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun LibraryLikedCard(
    backdrop: Backdrop,
    profile: UserProfile?,
    likedCount: Int,
    likedPlaylist: Playlist?,
    onOpenLikedPlaylist: (Playlist) -> Unit,
    onStartHeartMode: () -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(colors.contentSurface)
            .clickable {
                if (likedPlaylist != null) onOpenLikedPlaylist(likedPlaylist) else onOpenLogin()
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFFDB2777)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("我喜欢的音乐", color = colors.fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (profile != null) "$likedCount 首红心单曲 · 查看歌单 ›" else "登录后查看红心歌单 ›",
                color = colors.fgSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .liquidGlass(
                    backdrop = backdrop,
                    shape = CircleShape,
                    blurRadiusPx = 14f,
                    refractionHeightPx = 14f,
                    refractionAmountPx = 28f
                )
                .clip(CircleShape)
                .clickable {
                    if (profile != null) onStartHeartMode() else onOpenLogin()
                }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text("心动模式", color = colors.accentRose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LibraryPlaylistCard(
    playlist: Playlist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(colors.contentSurface)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = sizedImageUrl(playlist.coverUrl, 240),
            contentDescription = playlist.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = colors.fg,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${playlist.trackCount} 首 · by ${playlist.creatorName}",
                color = colors.fgSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text("›", color = colors.fgMuted, fontSize = 18.sp)
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalCloudPulseColors.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(label, color = colors.fgMuted, fontSize = 11.sp)
    }
}

@Composable
private fun QuickTile(title: String, sub: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalCloudPulseColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(colors.contentSurface)
            .clickable(onClick = onClick)
            .padding(13.dp)
    ) {
        Text(title, color = colors.fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(sub, color = colors.fgMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 歌单详情页（含「我喜欢的音乐」专属双按钮头部）。
 */
@Composable
fun PlaylistDetailScreen(
    backdrop: Backdrop,
    playlist: Playlist,
    isLikedPlaylist: Boolean,
    repository: MusicRepository,
    isLoggedIn: Boolean = false,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    tracksRefreshKey: Int = 0,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onStartHeartMode: () -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit = {},
    onRequireLogin: () -> Unit = {},
    onToast: (String) -> Unit = {}
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val scope = rememberCoroutineScope()
    val userPlaylists by repository.userPlaylists.collectAsState()
    val isMinePlaylist = playlist.isMine || userPlaylists.any { it.id == playlist.id && it.isMine }
    val isSubscribedPlaylist = !isMinePlaylist && userPlaylists.any { it.id == playlist.id }
    val initialTracks = remember(playlist.id) { repository.peekPlaylistTracks(playlist.id) }
    var tracks by remember(playlist.id) { mutableStateOf(initialTracks?.data.orEmpty()) }
    var loading by remember(playlist.id) { mutableStateOf(initialTracks == null) }
    var showDeleteConfirm by remember(playlist.id) { mutableStateOf(false) }
    var togglingSubscribe by remember(playlist.id) { mutableStateOf(false) }
    var filterQuery by remember(playlist.id) { mutableStateOf("") }

    val trimmedQuery = filterQuery.trim()
    val displayedEntries = remember(tracks, trimmedQuery, isLikedPlaylist) {
        if (!isLikedPlaylist || trimmedQuery.isEmpty()) {
            tracks.mapIndexed { idx, track -> idx to track }
        } else {
            tracks.mapIndexedNotNull { idx, track ->
                val matched = track.title.contains(trimmedQuery, ignoreCase = true) ||
                    track.artist.contains(trimmedQuery, ignoreCase = true) ||
                    track.album.contains(trimmedQuery, ignoreCase = true) ||
                    track.artists.any { it.name.contains(trimmedQuery, ignoreCase = true) }
                if (matched) idx to track else null
            }
        }
    }

    LaunchedEffect(playlist.id, tracksRefreshKey) {
        if (tracksRefreshKey > 0) {
            tracks = repository.getPlaylistTracks(playlist.id, forceRefresh = true)
            loading = false
            return@LaunchedEffect
        }
        val mem = repository.peekPlaylistTracks(playlist.id)
        if (mem != null) {
            tracks = mem.data
            loading = false
            if (mem.isFresh) return@LaunchedEffect
        } else {
            val disk = repository.loadPlaylistTracksSnapshot(playlist.id)
            if (disk != null) {
                tracks = disk.data
                loading = false
                if (disk.isFresh) return@LaunchedEffect
            }
        }
        tracks = repository.getPlaylistTracks(playlist.id, forceRefresh = true)
        loading = false
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除歌单", fontWeight = FontWeight.Bold) },
            text = { Text("确定要删除自建歌单「${playlist.name}」吗？该操作将同步到网易云账号且无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDeletePlaylist(playlist)
                }) {
                    Text("确认删除", color = colors.accentRose, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (adaptive.useTwoPaneDetail) {
        // 大屏双栏 Master-Detail：左固定歌单封面与操作，右独立滚动曲目列表
        AdaptiveCenteredPage(maxWidth = 1160.dp) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = adaptive.screenHorizontalPadding)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack)
                    Text("共 ${tracks.size.takeIf { it > 0 } ?: playlist.trackCount} 首", color = colors.fgMuted, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .width(adaptive.detailSidePaneWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = adaptive.listBottomPadding)
                    ) {
                        PlaylistHeaderCard(
                            backdrop = backdrop,
                            playlist = playlist,
                            isLikedPlaylist = isLikedPlaylist,
                            isMinePlaylist = isMinePlaylist,
                            isSubscribedPlaylist = isSubscribedPlaylist,
                            togglingSubscribe = togglingSubscribe,
                            hasTracks = tracks.isNotEmpty(),
                            isSidePane = true,
                            onPlayAll = { onPlayTracks(tracks, 0, "正在播放 · ${playlist.name}") },
                            onStartHeartMode = onStartHeartMode,
                            onDeleteClick = { showDeleteConfirm = true },
                            onToggleSubscribe = {
                                if (!isLoggedIn) {
                                    onRequireLogin()
                                } else {
                                    togglingSubscribe = true
                                    scope.launch {
                                        val res = repository.togglePlaylistSubscribe(playlist)
                                        togglingSubscribe = false
                                        res.onSuccess { subNow ->
                                            onToast(if (subNow) "已收藏歌单「${playlist.name}」" else "已取消收藏歌单")
                                        }.onFailure { err ->
                                            onToast(err.message ?: "操作失败，请稍后重试")
                                        }
                                    }
                                }
                            }
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = adaptive.listBottomPadding)
                    ) {
                        if (isLikedPlaylist && !loading && tracks.isNotEmpty()) {
                            item(key = "liked_search_bar") {
                                LikedPlaylistSearchBar(
                                    filterQuery = filterQuery,
                                    onQueryChange = { filterQuery = it },
                                    matchedCount = displayedEntries.size,
                                    totalCount = tracks.size,
                                    modifier = Modifier.padding(bottom = 14.dp)
                                )
                            }
                        }
                        playlistTrackListItems(
                            loading = loading,
                            tracks = tracks,
                            displayedEntries = displayedEntries,
                            isMinePlaylist = isMinePlaylist,
                            trimmedQuery = trimmedQuery,
                            playlistName = playlist.name,
                            currentTrackId = currentTrackId,
                            downloadedIds = downloadedIds,
                            colors = colors,
                            onClearQuery = { filterQuery = "" },
                            onPlayTracks = onPlayTracks,
                            onTrackMoreClick = onTrackMoreClick
                        )
                    }
                }
            }
        }
    } else {
        AdaptiveCenteredPage(maxWidth = 820.dp) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    start = adaptive.screenHorizontalPadding,
                    end = adaptive.screenHorizontalPadding,
                    top = 10.dp,
                    bottom = adaptive.listBottomPadding
                )
            ) {
                item(key = "header_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack)
                        Text("共 ${tracks.size.takeIf { it > 0 } ?: playlist.trackCount} 首", color = colors.fgMuted, fontSize = 12.sp)
                    }
                }

                item(key = "playlist_card") {
                    Box(modifier = Modifier.padding(bottom = 18.dp)) {
                        PlaylistHeaderCard(
                            backdrop = backdrop,
                            playlist = playlist,
                            isLikedPlaylist = isLikedPlaylist,
                            isMinePlaylist = isMinePlaylist,
                            isSubscribedPlaylist = isSubscribedPlaylist,
                            togglingSubscribe = togglingSubscribe,
                            hasTracks = tracks.isNotEmpty(),
                            isSidePane = false,
                            onPlayAll = { onPlayTracks(tracks, 0, "正在播放 · ${playlist.name}") },
                            onStartHeartMode = onStartHeartMode,
                            onDeleteClick = { showDeleteConfirm = true },
                            onToggleSubscribe = {
                                if (!isLoggedIn) {
                                    onRequireLogin()
                                } else {
                                    togglingSubscribe = true
                                    scope.launch {
                                        val res = repository.togglePlaylistSubscribe(playlist)
                                        togglingSubscribe = false
                                        res.onSuccess { subNow ->
                                            onToast(if (subNow) "已收藏歌单「${playlist.name}」" else "已取消收藏歌单")
                                        }.onFailure { err ->
                                            onToast(err.message ?: "操作失败，请稍后重试")
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                if (isLikedPlaylist && !loading && tracks.isNotEmpty()) {
                    item(key = "liked_search_bar") {
                        LikedPlaylistSearchBar(
                            filterQuery = filterQuery,
                            onQueryChange = { filterQuery = it },
                            matchedCount = displayedEntries.size,
                            totalCount = tracks.size,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                    }
                }

                playlistTrackListItems(
                    loading = loading,
                    tracks = tracks,
                    displayedEntries = displayedEntries,
                    isMinePlaylist = isMinePlaylist,
                    trimmedQuery = trimmedQuery,
                    playlistName = playlist.name,
                    currentTrackId = currentTrackId,
                    downloadedIds = downloadedIds,
                    colors = colors,
                    onClearQuery = { filterQuery = "" },
                    onPlayTracks = onPlayTracks,
                    onTrackMoreClick = onTrackMoreClick
                )
            }
        }
    }
}

@Composable
private fun PlaylistHeaderCard(
    backdrop: Backdrop,
    playlist: Playlist,
    isLikedPlaylist: Boolean,
    isMinePlaylist: Boolean,
    isSubscribedPlaylist: Boolean,
    togglingSubscribe: Boolean,
    hasTracks: Boolean,
    isSidePane: Boolean,
    onPlayAll: () -> Unit,
    onStartHeartMode: () -> Unit,
    onDeleteClick: () -> Unit,
    onToggleSubscribe: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.contentSurface)
            .padding(if (isSidePane) 20.dp else 16.dp),
        horizontalAlignment = if (isSidePane) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isSidePane) {
            if (isLikedPlaylist) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFF9333EA)))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(64.dp))
                }
            } else {
                AsyncImage(
                    model = sizedImageUrl(playlist.coverUrl, 480),
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(28.dp))
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isLikedPlaylist) "我喜欢的音乐" else playlist.name,
                    color = colors.fg,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text("by ${playlist.creatorName}", color = colors.fgSecondary, fontSize = 12.5.sp)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isLikedPlaylist) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFF9333EA)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(42.dp))
                    }
                } else {
                    AsyncImage(
                        model = sizedImageUrl(playlist.coverUrl, 360),
                        contentDescription = playlist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(22.dp))
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLikedPlaylist) "我喜欢的音乐" else playlist.name,
                        color = colors.fg,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("by ${playlist.creatorName}", color = colors.fgSecondary, fontSize = 12.5.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(colors.primaryBtnBg)
                    .clickable(enabled = hasTracks, onClick = onPlayAll)
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = colors.primaryBtnFg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("播放全部", color = colors.primaryBtnFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            if (isLikedPlaylist) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .liquidGlass(backdrop = backdrop, shape = CircleShape, blurRadiusPx = 14f, refractionHeightPx = 14f, refractionAmountPx = 28f)
                        .clip(CircleShape)
                        .clickable(onClick = onStartHeartMode)
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Favorite, null, tint = colors.accentRose, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("开启心动模式", color = colors.accentRose, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            } else if (isMinePlaylist) {
                Row(
                    modifier = Modifier
                        .liquidGlass(backdrop = backdrop, shape = CircleShape, blurRadiusPx = 14f, refractionHeightPx = 14f, refractionAmountPx = 28f)
                        .clip(CircleShape)
                        .clickable(onClick = onDeleteClick)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = colors.accentRose, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("删除歌单", color = colors.accentRose, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    modifier = Modifier
                        .liquidGlass(backdrop = backdrop, shape = CircleShape, blurRadiusPx = 14f, refractionHeightPx = 14f, refractionAmountPx = 28f)
                        .clip(CircleShape)
                        .clickable(enabled = !togglingSubscribe, onClick = onToggleSubscribe)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val subTint = if (isSubscribedPlaylist) colors.accentRose else colors.fg
                    Icon(
                        imageVector = if (isSubscribedPlaylist) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = null,
                        tint = subTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isSubscribedPlaylist) "已收藏" else "收藏歌单",
                        color = subTint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun LikedPlaylistSearchBar(
    filterQuery: String,
    onQueryChange: (String) -> Unit,
    matchedCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    val trimmedQuery = filterQuery.trim()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.contentSurface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "搜索",
            tint = colors.fgMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (filterQuery.isEmpty()) {
                Text(
                    text = "搜索我喜欢的歌名、歌手或专辑",
                    color = colors.fgMuted,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = filterQuery,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.fg, fontSize = 13.5.sp),
                cursorBrush = SolidColor(colors.fg),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (trimmedQuery.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = "$matchedCount/$totalCount",
                color = colors.fgMuted,
                fontSize = 11.5.sp
            )
        }
        if (filterQuery.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "清除搜索",
                tint = colors.fgSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.playlistTrackListItems(
    loading: Boolean,
    tracks: List<Track>,
    displayedEntries: List<Pair<Int, Track>>,
    isMinePlaylist: Boolean,
    trimmedQuery: String,
    playlistName: String,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    colors: com.cloudpulse.music.ui.theme.CloudPulseColors,
    onClearQuery: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    if (loading) {
        item(key = "loading") {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
            }
        }
    } else if (tracks.isEmpty()) {
        item(key = "empty") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.contentSurface)
                    .padding(vertical = 36.dp, horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isMinePlaylist) "歌单还没有歌曲，可在任意单曲「更多」中收藏进来" else "暂无曲目",
                    color = colors.fgMuted,
                    fontSize = 13.sp
                )
            }
        }
    } else if (displayedEntries.isEmpty()) {
        item(key = "filter_empty") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.contentSurface)
                    .padding(vertical = 32.dp, horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "未找到包含「$trimmedQuery」的歌曲",
                    color = colors.fgMuted,
                    fontSize = 13.sp
                )
                Text(
                    text = "清空筛选",
                    color = colors.fg,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.contentActive)
                        .clickable(onClick = onClearQuery)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    } else {
        val lastIdx = displayedEntries.lastIndex
        itemsIndexed(
            items = displayedEntries,
            key = { _, entry -> "${entry.second.id}_${entry.first}" }
        ) { idx, (originalIdx, track) ->
            val itemShape = when {
                lastIdx == 0 -> RoundedCornerShape(26.dp)
                idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                idx == lastIdx -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                else -> RoundedCornerShape(0.dp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(itemShape)
                    .background(colors.contentSurface)
                    .padding(
                        start = 8.dp,
                        end = 8.dp,
                        top = if (idx == 0) 8.dp else 1.dp,
                        bottom = if (idx == lastIdx) 8.dp else 1.dp
                    )
            ) {
                TrackRowItem(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isDownloaded = downloadedIds.contains(track.id),
                    onClick = { onPlayTracks(tracks, originalIdx, "正在播放 · $playlistName") },
                    onMoreClick = { onTrackMoreClick(track) }
                )
            }
        }
    }
}

/**
 * 听歌统计、排行与最近播放页。
 */
@Composable
fun ListeningStatsScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val profile by repository.userProfile.collectAsState()
    val todaySec by repository.observeTodayListenSeconds().collectAsState(initial = 0L)
    val recentPlays by repository.observeRecentPlays().collectAsState(initial = emptyList())

    var period by remember { mutableIntStateOf(1) } // 1 = 最近一周, 0 = 所有时间
    val initialRecords = remember(period, profile?.userId) { repository.peekUserPlayRecord(period) }
    var records by remember(period, profile?.userId) { mutableStateOf(initialRecords?.data.orEmpty()) }
    var loading by remember(period, profile?.userId) { mutableStateOf(initialRecords == null) }

    LaunchedEffect(period, profile?.userId) {
        val mem = repository.peekUserPlayRecord(period)
        if (mem != null) {
            records = mem.data
            loading = false
            if (mem.isFresh) return@LaunchedEffect
        } else {
            val disk = repository.loadUserPlayRecordSnapshot(period)
            if (disk != null) {
                records = disk.data
                loading = false
                if (disk.isFresh) return@LaunchedEffect
            }
        }
        records = repository.getUserPlayRecord(period, forceRefresh = true)
        loading = false
    }

    val trackList = remember(records, recentPlays) {
        if (records.isNotEmpty()) records.map { it.track } else recentPlays.map { it.toTrack() }
    }
    val shownRanks = remember(trackList) { trackList.take(30) }

    AdaptiveCenteredPage(maxWidth = 840.dp) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(
            start = adaptive.screenHorizontalPadding,
            end = adaptive.screenHorizontalPadding,
            top = 10.dp,
            bottom = adaptive.listBottomPadding
        )
    ) {
        item(key = "stats_back") { Box(Modifier.padding(bottom = 18.dp)) { BackGlassButton(backdrop = backdrop, label = "音乐库", onClick = onBack) } }
        item(key = "stats_title") { Text("听歌信息与时长", color = colors.fg, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 18.dp)) }
        item(key = "stats_cards") {
            Row(modifier = Modifier.padding(bottom = 18.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(colors.contentSurface).padding(16.dp)
                ) {
                    Text("今日听歌时长", color = colors.fgMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(formatListenDurationSec(todaySec), color = colors.fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("● 播放时实时累计", color = Color(0xFF34D399), fontSize = 11.sp)
                }
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(colors.contentSurface).padding(16.dp)
                ) {
                    Text("网易云累计听歌", color = colors.fgMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("${profile?.listenSongs ?: 0} 首", color = colors.fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Lv.${profile?.level ?: 0}", color = colors.fgSecondary, fontSize = 11.sp)
                }
            }
        }

        item(key = "stats_segment") {
            Row(
                modifier = Modifier.padding(bottom = 18.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("云端听歌排行", color = colors.fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.clip(CircleShape).background(colors.contentSurface).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(1 to "最近一周", 0 to "所有时间").forEach { (k, label) ->
                        val act = period == k
                        Text(
                            text = label,
                            color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                .clickable { period = k }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        if (loading) {
            item(key = "stats_loading") {
                Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                }
            }
        } else if (shownRanks.isEmpty()) {
            item(key = "stats_empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(colors.contentSurface).padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无听歌记录", color = colors.fgMuted, fontSize = 13.sp)
                }
            }
        } else {
            val lastRank = shownRanks.lastIndex
            itemsIndexed(
                items = shownRanks,
                key = { idx, t -> "rank_${t.id}_$idx" }
            ) { idx, track ->
                val sub = if (records.isNotEmpty() && idx < records.size) {
                    "NO.${idx + 1} · ${track.artist} · 热度 ${records[idx].score}"
                } else {
                    "最近播放 · ${track.artist}"
                }
                val shape = when {
                    lastRank == 0 -> RoundedCornerShape(26.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    idx == lastRank -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.contentSurface)
                        .padding(
                            start = 8.dp,
                            end = 8.dp,
                            top = if (idx == 0) 8.dp else 1.dp,
                            bottom = if (idx == lastRank) 8.dp else 1.dp
                        )
                ) {
                    TrackRowItem(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isDownloaded = downloadedIds.contains(track.id),
                        subtitle = sub,
                        onClick = { onPlayTracks(trackList, idx, "正在播放 · 听歌排行") },
                        onMoreClick = { onTrackMoreClick(track) }
                    )
                }
            }
        }
    }
    }
}

/**
 * 最近播放列表页（上限 300 首，云端 + 本机融合，纯文字极简行不显示专辑封面）。
 */
@Composable
fun RecentPlaysScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val scope = rememberCoroutineScope()
    val profile by repository.userProfile.collectAsState()
    val recentEntities by repository.observeRecentPlays().collectAsState(initial = emptyList())
    val tracks = remember(recentEntities) { recentEntities.map { it.toTrack() } }
    var syncing by remember { mutableStateOf(false) }

    LaunchedEffect(profile?.userId) {
        if (profile != null) {
            syncing = true
            repository.syncCloudRecentPlays()
            syncing = false
        }
    }

    AdaptiveCenteredPage(maxWidth = 840.dp) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = adaptive.screenHorizontalPadding,
            end = adaptive.screenHorizontalPadding,
            top = 10.dp,
            bottom = adaptive.listBottomPadding
        )
    ) {
        item(key = "recent_top") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BackGlassButton(backdrop = backdrop, label = "音乐库", onClick = onBack)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${tracks.size} / 300 首",
                        color = colors.fgMuted,
                        fontSize = 12.sp
                    )
                    if (profile != null) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .liquidGlass(backdrop = backdrop, shape = CircleShape, blurRadiusPx = 14f, refractionHeightPx = 14f, refractionAmountPx = 28f)
                                .clip(CircleShape)
                                .clickable(enabled = !syncing) {
                                    scope.launch {
                                        syncing = true
                                        repository.syncCloudRecentPlays()
                                        syncing = false
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (syncing) {
                                CircularProgressIndicator(color = colors.fg, strokeWidth = 1.8.dp, modifier = Modifier.size(14.dp))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = "同步网易云最近播放", tint = colors.fg, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        item(key = "recent_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("最近播放", color = colors.fg, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (profile != null) "已融合网易云云端与本机记录" else "本机播放记录（登录后同步云端）",
                        color = colors.fgMuted,
                        fontSize = 12.sp
                    )
                }
                if (tracks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.primaryBtnBg)
                            .clickable { onPlayTracks(tracks, 0, "正在播放 · 最近播放") }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = colors.primaryBtnFg, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("播放全部", color = colors.primaryBtnFg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "recent_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (syncing) {
                        CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                    } else {
                        Text("暂无最近播放记录，去听首歌吧", color = colors.fgMuted, fontSize = 14.sp)
                    }
                }
            }
        } else {
            val lastIdx = tracks.lastIndex
            itemsIndexed(tracks, key = { idx, t -> "recent_${t.id}_$idx" }) { idx, track ->
                val isCurrent = track.id == currentTrackId
                val isDownloaded = downloadedIds.contains(track.id)
                val shape = when {
                    lastIdx == 0 -> RoundedCornerShape(24.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    idx == lastIdx -> RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (isCurrent) colors.contentActive else colors.contentSurface)
                        .clickable { onPlayTracks(tracks, idx, "正在播放 · 最近播放") }
                        .padding(
                            start = 14.dp,
                            end = 6.dp,
                            top = if (idx == 0) 13.dp else 10.dp,
                            bottom = if (idx == lastIdx) 13.dp else 10.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${idx + 1}",
                        color = if (isCurrent) colors.accentRose else colors.fgMuted,
                        fontSize = 12.5.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.width(30.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track.title,
                                color = if (isCurrent) colors.accentRose else colors.fg,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isDownloaded) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "离线",
                                    color = Color(0xFF34D399),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0x2E10B981))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            if (track.isVipOnly) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "VIP",
                                    color = Color(0xFFF59E0B),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0x2BF59E0B))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (track.album.isNotBlank()) "${track.artist} · ${track.album}" else track.artist,
                            color = colors.fgSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onTrackMoreClick(track) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "更多操作",
                            tint = colors.fgMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
    }
}

/**
 * 离线下载列表页。
 */
@Composable
fun DownloadsScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    currentTrackId: Long?,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val scope = rememberCoroutineScope()
    val downloads by repository.observeDownloads().collectAsState(initial = emptyList())

    AdaptiveCenteredPage(maxWidth = 840.dp) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(
            start = adaptive.screenHorizontalPadding,
            end = adaptive.screenHorizontalPadding,
            top = 10.dp,
            bottom = adaptive.listBottomPadding
        )
    ) {
        item(key = "dl_back") { Box(Modifier.padding(bottom = 18.dp)) { BackGlassButton(backdrop = backdrop, label = "音乐库", onClick = onBack) } }
        item(key = "dl_title") { Text("已下载 · 离线音乐", color = colors.fg, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 18.dp)) }
        if (downloads.isEmpty()) {
            item(key = "dl_empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(colors.contentSurface).padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无离线歌曲，可在播放页点击「下载」", color = colors.fgMuted, fontSize = 13.sp)
                }
            }
        } else {
            val lastDl = downloads.lastIndex
            itemsIndexed(
                items = downloads,
                key = { idx, t -> "dl_${t.id}_$idx" }
            ) { idx, track ->
                val shape = when {
                    lastDl == 0 -> RoundedCornerShape(26.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    idx == lastDl -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.contentSurface)
                        .padding(
                            start = 8.dp,
                            end = 8.dp,
                            top = if (idx == 0) 8.dp else 1.dp,
                            bottom = if (idx == lastDl) 8.dp else 1.dp
                        )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .clickable { onPlayTracks(downloads, idx, "离线音乐") }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = sizedImageUrl(track.coverUrl, 160),
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = if (track.id == currentTrackId) colors.accentRose else colors.fg, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${track.artist} · 离线可用", color = colors.fgSecondary, fontSize = 12.sp)
                        }
                        IconButton(onClick = { scope.launch { repository.downloadManager.deleteDownload(track.id) } }) {
                            Icon(Icons.Rounded.DeleteOutline, "删除", tint = colors.fgMuted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * 设置与外观页（深浅液态玻璃切换、音质选择、缓存管理、退出登录）。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SettingsScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    preferences: UserPreferences,
    equalizerProcessor: EqualizerAudioProcessor,
    soundEffectProcessor: SoundEffectAudioProcessor,
    impulseResponseStore: ImpulseResponseStore,
    customBackgroundStore: CustomBackgroundStore,
    customBackgroundConfig: CustomBackgroundConfig,
    customBackgrounds: List<CustomBackgroundItem>,
    fluidColors: FluidColors,
    themeMode: GlassThemeMode,
    audioQuality: AudioQuality,
    reopenBackgroundSheetNonce: Int = 0,
    onOpenPositionEditor: (CustomBackgroundItem) -> Unit = {},
    onPreviewBackgroundConfig: (CustomBackgroundConfig?) -> Unit,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onToast: (String) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by repository.userProfile.collectAsState()
    val allowSimultaneous by preferences.allowSimultaneousPlayback.collectAsState(initial = true)
    val cacheLimit by preferences.audioCacheLimit.collectAsState(initial = AudioCacheLimit.MB_512)
    val enableAudioFallback by preferences.enableAudioFallback.collectAsState(initial = true)
    val fallbackOnTrial by preferences.fallbackOnTrial.collectAsState(initial = true)
    val gistConfig by preferences.gistSyncConfig.collectAsState(initial = GistSyncConfig())
    var showGistDialog by remember { mutableStateOf(false) }
    var syncingGist by remember { mutableStateOf(false) }
    val eqConfig by preferences.equalizerConfig.collectAsState(initial = EqualizerConfig())
    val soundEffectConfig by preferences.soundEffectConfig.collectAsState(initial = SoundEffectConfig())
    val customImpulses by preferences.customImpulses.collectAsState(initial = emptyList())
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showBackgroundSheet by rememberSaveable { mutableStateOf(false) }
    var importingBackground by remember { mutableStateOf(false) }
    var backgroundStatusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(reopenBackgroundSheetNonce) {
        if (reopenBackgroundSheetNonce > 0) {
            showBackgroundSheet = true
        }
    }

    fun handlePickedBackgroundUri(uri: Uri?) {
        if (uri == null) return
        importingBackground = true
        backgroundStatusBanner = false to "正在导入并处理所选背景…"
        scope.launch {
            val res = customBackgroundStore.importFromUri(uri)
            importingBackground = false
            res.onSuccess { item ->
                preferences.addCustomBackground(item, selectImmediately = true)
                onPreviewBackgroundConfig(customBackgroundConfig.copy(selectedId = item.id))
                val okMsg = "已导入并应用「${item.name}」"
                backgroundStatusBanner = false to okMsg
                onToast(okMsg)
            }.onFailure { err ->
                val errMsg = err.message ?: "导入背景失败，请更换图片或视频重试"
                backgroundStatusBanner = true to errMsg
                onToast(errMsg)
            }
        }
    }

    val openBackgroundDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        handlePickedBackgroundUri(uri)
    }

    val getBackgroundContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        handlePickedBackgroundUri(uri)
    }

    val pickVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        handlePickedBackgroundUri(uri)
    }

    fun launchGalleryBackgroundPicker() {
        runCatching {
            pickVisualMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        }.onFailure {
            runCatching { getBackgroundContentLauncher.launch("image/*") }
                .onFailure {
                    runCatching { openBackgroundDocumentLauncher.launch(arrayOf("*/*")) }
                        .onFailure { err ->
                            val msg = "无法打开系统相册：${err.message ?: "请尝试点击「文件」导入"}"
                            backgroundStatusBanner = true to msg
                            onToast(msg)
                        }
                }
        }
    }

    fun launchFileBackgroundPicker() {
        runCatching {
            // 放开 MIME 限制为 */*，避免部分国产文件管理器过滤隐藏相册图片或动图
            openBackgroundDocumentLauncher.launch(arrayOf("*/*"))
        }.onFailure {
            runCatching { getBackgroundContentLauncher.launch("*/*") }
                .onFailure { err ->
                    val msg = "无法打开系统文件选择器：${err.message ?: "请稍后重试"}"
                    backgroundStatusBanner = true to msg
                    onToast(msg)
                }
        }
    }

    val activeCustomBg = remember(customBackgroundConfig.selectedId, customBackgrounds) {
        customBackgroundConfig.selectedId?.let { id -> customBackgrounds.firstOrNull { it.id == id } }
    }
    val activeCustomBgThumb = remember(activeCustomBg) {
        activeCustomBg?.let { customBackgroundStore.resolveThumbnailFile(it) }
    }
    var cacheBytes by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { repository.downloadManager.computeCacheBytes() }
    }

    AdaptiveCenteredPage(maxWidth = 840.dp) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(
            start = adaptive.screenHorizontalPadding,
            end = adaptive.screenHorizontalPadding,
            top = 10.dp,
            bottom = adaptive.listBottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item { BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack) }
        item { Text("设置与外观", color = colors.fg, fontSize = 26.sp, fontWeight = FontWeight.Bold) }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(colors.contentSurface).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("液态玻璃外观", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("深色暗夜 / 浅色冰透双主题", color = colors.fgSecondary, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.clip(CircleShape).background(colors.contentActive).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        GlassThemeMode.entries.forEach { m ->
                            val act = m == themeMode
                            Text(
                                text = if (m == GlassThemeMode.DARK) "深色" else "浅色",
                                color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                    .clickable { scope.launch { preferences.setThemeMode(m) } }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showBackgroundSheet = true }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("自定义背景", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (activeCustomBg != null) {
                                "${activeCustomBg.mediaType.badge} · ${activeCustomBg.name}（模糊 ${(customBackgroundConfig.blurProgress * 100).toInt()}%）"
                            } else {
                                "默认专辑封面流体（支持图片 / 动图 / 视频）"
                            },
                            color = colors.fgSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(fluidColors.primary, fluidColors.secondary, fluidColors.accent)
                                    )
                                )
                        ) {
                            if (activeCustomBgThumb != null) {
                                AsyncImage(
                                    model = activeCustomBgThumb,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Text(
                            text = if (activeCustomBg != null) "调整" else "设置",
                            color = colors.primaryBtnFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.primaryBtnBg)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("默认播放与下载音质", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AudioQuality.entries.forEach { q ->
                            val act = q == audioQuality
                            Text(
                                text = q.label,
                                color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (act) colors.primaryBtnBg else colors.contentActive)
                                    .clickable {
                                        scope.launch { preferences.setAudioQuality(q) }
                                        onToast("默认音质已设为：${q.label}")
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val activeCustomName = remember(soundEffectConfig.selectedImpulseId, customImpulses) {
                        if (soundEffectConfig.selectedImpulseId.startsWith(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)) {
                            val rawId = soundEffectConfig.selectedImpulseId.removePrefix(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)
                            customImpulses.firstOrNull { it.id == rawId }?.name
                        } else {
                            null
                        }
                    }
                    val combinedSummary = buildList {
                        if (soundEffectConfig.enabled) add(soundEffectConfig.statusSummary(activeCustomName))
                        if (eqConfig.enabled) add("EQ · ${eqConfig.preset.label}")
                    }.ifEmpty { listOf("已关闭（原声直通）") }.joinToString(" · ")

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("音效与均衡器", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(combinedSummary, color = colors.fgSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(
                            modifier = Modifier.clip(CircleShape).background(colors.contentActive).padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(true to "开启", false to "关闭").forEach { (enabled, label) ->
                                val act = soundEffectConfig.enabled == enabled
                                Text(
                                    text = label,
                                    color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                        .clickable {
                                            val next = if (enabled && !soundEffectConfig.copy(enabled = true).isEffectivelyActive) {
                                                SoundEffectScene.STUDIO.toConfig(soundEffectConfig.selectedImpulseId)
                                            } else {
                                                soundEffectConfig.copy(enabled = enabled)
                                            }
                                            soundEffectProcessor.updateConfig(next)
                                            scope.launch {
                                                if (next.enabled && next.reverbMode == ReverbEngineMode.CONVOLUTION) {
                                                    impulseResponseStore.loadImpulse(
                                                        impulseId = next.selectedImpulseId,
                                                        targetSampleRate = soundEffectProcessor.currentSampleRate(),
                                                        customItems = customImpulses
                                                    )?.let { soundEffectProcessor.updateImpulseResponse(next.selectedImpulseId, it) }
                                                }
                                                preferences.saveSoundEffectConfig(next)
                                            }
                                            onToast(if (enabled) "空间音效已开启（${next.shortLabel(activeCustomName)}）" else "空间音效已关闭")
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            SoundEffectScene.STUDIO,
                            SoundEffectScene.SURROUND_3D,
                            SoundEffectScene.ROTATE_8D,
                            SoundEffectScene.LIVEHOUSE,
                            SoundEffectScene.CONCERT_HALL,
                            SoundEffectScene.VINYL_TUBE,
                            SoundEffectScene.EAR_CARE,
                            SoundEffectScene.SUPER_BASS
                        ).forEach { scene ->
                            val act = soundEffectConfig.enabled && soundEffectConfig.scene == scene
                            Text(
                                text = scene.label,
                                color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (act) colors.primaryBtnBg else colors.contentActive)
                                    .clickable {
                                        val next = scene.toConfig(soundEffectConfig.selectedImpulseId)
                                        soundEffectProcessor.updateConfig(next)
                                        scope.launch {
                                            if (next.reverbMode == ReverbEngineMode.CONVOLUTION) {
                                                impulseResponseStore.loadImpulse(
                                                    impulseId = next.selectedImpulseId,
                                                    targetSampleRate = soundEffectProcessor.currentSampleRate(),
                                                    customItems = customImpulses
                                                )?.let { soundEffectProcessor.updateImpulseResponse(next.selectedImpulseId, it) }
                                            }
                                            preferences.saveSoundEffectConfig(next)
                                        }
                                        onToast("音效已切换为：${scene.label}")
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.contentActive)
                            .clickable { showEqualizerSheet = true }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("打开音效中心（脉冲卷积 / 3D / EQ）", color = colors.fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("进入调校 ›", color = colors.fgSecondary, fontSize = 12.sp)
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("与其他应用同时播放", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("开启后不抢占音频焦点，可与视频、游戏等同时发声", color = colors.fgSecondary, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.clip(CircleShape).background(colors.contentActive).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(true to "开启", false to "关闭").forEach { (enabled, label) ->
                            val act = allowSimultaneous == enabled
                            Text(
                                text = label,
                                color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                    .clickable {
                                        scope.launch { preferences.setAllowSimultaneousPlayback(enabled) }
                                        onToast(if (enabled) "已开启多音源同时播放" else "已恢复独占音频焦点")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("无版权歌曲自动换源", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("网易云灰歌无感匹配 B站原唱音频流，保留原歌词与评论", color = colors.fgSecondary, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.clip(CircleShape).background(colors.contentActive).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(true to "开启", false to "关闭").forEach { (enabled, label) ->
                            val act = enableAudioFallback == enabled
                            Text(
                                text = label,
                                color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                    .clickable {
                                        scope.launch { preferences.setEnableAudioFallback(enabled) }
                                        onToast(if (enabled) "已开启无版权自动换源" else "已关闭自动换源")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                if (enableAudioFallback) {
                    Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("VIP 试听自动切完整版", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("网易云仅返回 30 秒试听时，自动切换 B站完整原唱", color = colors.fgSecondary, fontSize = 12.sp)
                        }
                        Row(
                            modifier = Modifier.clip(CircleShape).background(colors.contentActive).padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(true to "开启", false to "关闭").forEach { (enabled, label) ->
                                val act = fallbackOnTrial == enabled
                                Text(
                                    text = label,
                                    color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (act) colors.primaryBtnBg else Color.Transparent)
                                        .clickable {
                                            scope.launch { preferences.setFallbackOnTrial(enabled) }
                                            onToast(if (enabled) "VIP 试听将自动切换完整原唱" else "将保留网易云原试听片段")
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("GitHub Gist 云同步", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            val statusText = when {
                                !gistConfig.isConfigured -> "同步本地红心、B站换源与屏蔽记录，换机不丢"
                                gistConfig.lastSyncAtMs > 0L -> {
                                    val shortId = gistConfig.gistId.take(8).ifBlank { "自动分配" }
                                    "已绑定 ($shortId) · 上次同步 ${formatSyncTimestamp(gistConfig.lastSyncAtMs)}"
                                }
                                else -> "已配置 Token · 点击右侧立即同步"
                            }
                            Text(statusText, color = colors.fgSecondary, fontSize = 12.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (gistConfig.isConfigured) {
                                Text(
                                    text = if (syncingGist) "同步中…" else "同步",
                                    color = colors.primaryBtnFg,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.primaryBtnBg)
                                        .clickable(enabled = !syncingGist) {
                                            syncingGist = true
                                            scope.launch {
                                                val res = repository.syncWithGist()
                                                syncingGist = false
                                                res.onSuccess { s ->
                                                    onToast("Gist 同步完成：${s.localLikedCount} 首红心 · ${s.fallbackMappingCount} 条换源 · ${s.blockedSourceCount} 条屏蔽")
                                                }.onFailure { err ->
                                                    onToast("同步失败：${err.message ?: "请检查网络或 Token"}")
                                                }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            Text(
                                text = if (gistConfig.isConfigured) "配置" else "绑定",
                                color = colors.fg,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.contentActive)
                                    .clickable { showGistDialog = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("通知栏与锁屏播放控制", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("如锁屏未显示播放卡片，请在系统通知中允许锁屏显示", color = colors.fgSecondary, fontSize = 12.sp)
                    }
                    Text(
                        text = "去设置",
                        color = colors.fg,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.contentActive)
                            .clickable {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }

                Box(Modifier.fillMaxWidth().height(0.7.dp).background(colors.hairline))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("边播边存缓存", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "仅缓存我喜欢的歌 · 已占用 ${formatCacheSize(cacheBytes)} / ${cacheLimit.label}",
                                color = colors.fgSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            text = "清理",
                            color = colors.fg,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.contentActive)
                                .clickable {
                                    scope.launch {
                                        repository.downloadManager.clearAudioCache()
                                        cacheBytes = repository.downloadManager.computeCacheBytes()
                                        onToast("已清理播放缓存")
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioCacheLimit.entries.forEach { limit ->
                            val act = limit == cacheLimit
                            Text(
                                text = limit.label,
                                color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (act) colors.primaryBtnBg else colors.contentActive)
                                    .clickable {
                                        scope.launch {
                                            preferences.setAudioCacheLimit(limit)
                                            repository.downloadManager.updateCacheLimitBytes(limit.maxBytes)
                                            cacheBytes = repository.downloadManager.computeCacheBytes()
                                        }
                                        onToast("边播边存上限已设为：${limit.label}")
                                    }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(colors.contentSurface).padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(profile?.nickname ?: "未登录（游客模式）", color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (profile != null) "网易云直连已认证" else "扫码或导入 Cookie 同步歌单",
                        color = colors.fgSecondary,
                        fontSize = 12.sp
                    )
                }
                Text(
                    text = if (profile != null) "退出登录" else "去登录",
                    color = if (profile != null) colors.accentRose else colors.primaryBtnFg,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (profile != null) colors.accentRose.copy(alpha = 0.16f) else colors.primaryBtnBg)
                        .clickable {
                            if (profile != null) {
                                repository.logout()
                                onToast("已退出网易云账号")
                            } else {
                                onOpenLogin()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
    }

    if (showGistDialog) {
        var tokenInput by remember(gistConfig.token) { mutableStateOf(gistConfig.token) }
        var gistIdInput by remember(gistConfig.gistId) { mutableStateOf(gistConfig.gistId) }
        AlertDialog(
            onDismissRequest = { if (!syncingGist) showGistDialog = false },
            title = { Text("GitHub Gist 云同步", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "在 GitHub → Settings → Developer settings → Personal access tokens (classic) 生成勾选 gist 权限的 Token 填入即可；Gist ID 留空会自动查找或新建私有 Gist。",
                        color = colors.fgSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("GitHub Token（必填）", color = colors.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.contentActive)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (tokenInput.isEmpty()) {
                                Text("ghp_xxxxxxxxxxxxxxxxxxxx", color = colors.fgMuted, fontSize = 13.sp)
                            }
                            BasicTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = colors.fg, fontSize = 13.sp),
                                cursorBrush = SolidColor(colors.fg),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Gist ID（选填，留空自动识别）", color = colors.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.contentActive)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (gistIdInput.isEmpty()) {
                                Text("留空自动查找/新建私有 Gist", color = colors.fgMuted, fontSize = 13.sp)
                            }
                            BasicTextField(
                                value = gistIdInput,
                                onValueChange = { gistIdInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = colors.fg, fontSize = 13.sp),
                                cursorBrush = SolidColor(colors.fg),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (gistConfig.isConfigured) {
                        Text(
                            text = "解除绑定（不删除云端 Gist 与本地数据）",
                            color = colors.accentRose,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !syncingGist) {
                                    scope.launch {
                                        preferences.clearGistConfig()
                                        showGistDialog = false
                                        onToast("已解除 GitHub Gist 绑定")
                                    }
                                }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !syncingGist && tokenInput.trim().isNotEmpty(),
                    onClick = {
                        syncingGist = true
                        scope.launch {
                            preferences.setGistConfig(tokenInput, gistIdInput)
                            val res = repository.syncWithGist()
                            syncingGist = false
                            res.onSuccess { s ->
                                showGistDialog = false
                                onToast("已绑定并同步：${s.localLikedCount} 首红心 · ${s.fallbackMappingCount} 条换源 · ${s.blockedSourceCount} 条屏蔽")
                            }.onFailure { err ->
                                onToast("同步失败：${err.message ?: "请检查 Token 权限"}")
                            }
                        }
                    }
                ) {
                    Text(if (syncingGist) "同步中…" else "保存并同步", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(enabled = !syncingGist, onClick = { showGistDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (showEqualizerSheet) {
        val sheetBg = if (colors.isDark) Color(0xF2141722) else Color(0xF5F5F7FC)
        val sheetCardBg = if (colors.isDark) Color.White.copy(alpha = 0.07f) else colors.fg.copy(alpha = 0.05f)
        val sheetPillBg = if (colors.isDark) Color.White.copy(alpha = 0.16f) else colors.fg.copy(alpha = 0.10f)
        val accent = if (colors.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

        ModalBottomSheet(
            onDismissRequest = { showEqualizerSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = adaptive.sheetMaxWidth,
            containerColor = sheetBg,
            contentColor = colors.fg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                ConnectedEqualizerPanel(
                    config = eqConfig,
                    soundEffectConfig = soundEffectConfig,
                    customImpulses = customImpulses,
                    colors = EqualizerPanelColors(
                        fg = colors.fg,
                        fgSecondary = colors.fgSecondary,
                        fgMuted = colors.fgMuted,
                        cardBg = sheetCardBg,
                        pillBg = sheetPillBg,
                        activeBg = colors.primaryBtnBg,
                        activeFg = colors.primaryBtnFg,
                        accent = accent,
                        trackBg = colors.hairline
                    ),
                    preferences = preferences,
                    equalizerProcessor = equalizerProcessor,
                    soundEffectProcessor = soundEffectProcessor,
                    impulseResponseStore = impulseResponseStore,
                    onToast = onToast
                )
            }
        }
    }

    if (showBackgroundSheet) {
        CustomBackgroundSheet(
            config = customBackgroundConfig,
            items = customBackgrounds,
            fluidColors = fluidColors,
            store = customBackgroundStore,
            preferences = preferences,
            importing = importingBackground,
            statusBanner = backgroundStatusBanner,
            onClearStatusBanner = { backgroundStatusBanner = null },
            onPickFromGallery = { launchGalleryBackgroundPicker() },
            onPickFromFiles = { launchFileBackgroundPicker() },
            onAdjustPosition = { item ->
                showBackgroundSheet = false
                onOpenPositionEditor(item)
            },
            onPreviewConfigChange = onPreviewBackgroundConfig,
            onDismiss = {
                showBackgroundSheet = false
                backgroundStatusBanner = null
            },
            onToast = onToast
        )
    }
}

@Composable
internal fun BackGlassButton(backdrop: Backdrop, label: String, onClick: () -> Unit) {
    val colors = LocalCloudPulseColors.current
    Row(
        modifier = Modifier
            .liquidGlass(backdrop = backdrop, shape = CircleShape, blurRadiusPx = 14f, refractionHeightPx = 14f, refractionAmountPx = 28f)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.ArrowBackIosNew, null, tint = colors.fg, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = colors.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatCacheSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format("%.2f GB", mb / 1024.0)
    } else {
        "${mb.toLong()} MB"
    }
}

private fun formatSyncTimestamp(tsMs: Long): String {
    val sdf = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return sdf.format(java.util.Date(tsMs))
}
