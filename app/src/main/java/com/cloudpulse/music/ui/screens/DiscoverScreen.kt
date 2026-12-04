package com.cloudpulse.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.components.TrackRowItem
import com.cloudpulse.music.ui.components.formatPlayCount
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.components.sizedImageUrl
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun DiscoverScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    isLoggedIn: Boolean,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onQuickSearchClick: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onStartHeartMode: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    onRequireLogin: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val scope = rememberCoroutineScope()
    val initialMem = remember(isLoggedIn) { repository.peekDiscoverCache(isLoggedIn) }
    var dailySongs by remember(isLoggedIn) { mutableStateOf(initialMem?.data?.dailySongs.orEmpty()) }
    var playlists by remember(isLoggedIn) { mutableStateOf(initialMem?.data?.playlists.orEmpty()) }
    var loading by remember(isLoggedIn) { mutableStateOf(initialMem == null) }
    var manualRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(isLoggedIn) {
        val mem = repository.peekDiscoverCache(isLoggedIn)
        if (mem != null) {
            playlists = mem.data.playlists
            dailySongs = mem.data.dailySongs
            loading = false
            if (mem.isFresh) return@LaunchedEffect
        } else {
            val disk = repository.loadDiscoverSnapshot(isLoggedIn)
            if (disk != null) {
                playlists = disk.data.playlists
                dailySongs = disk.data.dailySongs
                loading = false
                if (disk.isFresh) return@LaunchedEffect
            }
        }
        val latest = repository.refreshDiscoverData(isLoggedIn, forceRefresh = true)
        playlists = latest.playlists
        dailySongs = latest.dailySongs
        loading = false
    }

    val todayDay = remember { LocalDate.now().dayOfMonth.toString() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp)
    ) {
        // 顶部栏：极简标题 + 右上角圆形 Liquid Glass 搜索快捷入口（无个人信息头像）
        item(key = "discover_top") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "纯净听歌 · 无社区干扰",
                        color = colors.fgMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "发现",
                        color = colors.fg,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .liquidGlass(
                                backdrop = backdrop,
                                shape = CircleShape,
                                blurRadiusPx = 16f,
                                refractionHeightPx = 18f,
                                refractionAmountPx = 36f
                            )
                            .clip(CircleShape)
                            .clickable(enabled = !manualRefreshing) {
                                scope.launch {
                                    manualRefreshing = true
                                    val latest = repository.refreshDiscoverData(isLoggedIn, forceRefresh = true)
                                    playlists = latest.playlists
                                    dailySongs = latest.dailySongs
                                    loading = false
                                    manualRefreshing = false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (manualRefreshing) {
                            CircularProgressIndicator(
                                color = colors.fg,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新发现页",
                                tint = colors.fg,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .liquidGlass(
                                backdrop = backdrop,
                                shape = CircleShape,
                                blurRadiusPx = 16f,
                                refractionHeightPx = 18f,
                                refractionAmountPx = 36f
                            )
                            .clip(CircleShape)
                            .clickable(onClick = onQuickSearchClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "快捷搜索",
                            tint = colors.fg,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }

        // 每日推荐 + 心动模式 双主卡（内容层无硬边框）
        item(key = "discover_hero") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(148.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.contentSurface)
                        .clickable {
                            if (dailySongs.isNotEmpty()) {
                                onPlayTracks(dailySongs, 0, "正在播放 · 每日推荐")
                            } else if (!isLoggedIn) {
                                onRequireLogin()
                            }
                        }
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = todayDay,
                                color = colors.fg,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "每日更新",
                                color = Color(0xFF38BDF8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0x2638BDF8))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "每日推荐",
                                color = colors.fg,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (isLoggedIn) "网易云专属口味" else "登录后解锁日推",
                                color = colors.fgSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(148.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.contentSurface)
                        .clickable {
                            if (isLoggedIn) onStartHeartMode() else onRequireLogin()
                        }
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.accentRose.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = "心动模式",
                                tint = colors.accentRose,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "心动模式",
                                color = colors.fg,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "红心歌单智能延伸",
                                color = colors.fgSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }
        }

        // 精选歌单横向滑动
        if (playlists.isNotEmpty()) {
            item(key = "discover_playlists") {
                Column(
                    modifier = Modifier.padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "精选歌单",
                            color = colors.fg,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = "无广告推荐", color = colors.fgMuted, fontSize = 12.sp)
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            Column(
                                modifier = Modifier
                                    .width(138.dp)
                                    .clickable { onOpenPlaylist(pl) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(138.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(colors.contentSurface)
                                ) {
                                    AsyncImage(
                                        model = sizedImageUrl(pl.coverUrl, 360),
                                        contentDescription = pl.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (pl.playCount > 0L) {
                                        Text(
                                            text = formatPlayCount(pl.playCount),
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x7A000000))
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = pl.name,
                                    color = colors.fg,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 今日为你精选单曲（真正 LazyColumn 虚拟化懒加载）
        item(key = "discover_songs_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isLoggedIn) "每日推荐单曲" else "热门精选单曲",
                    color = colors.fg,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                if (dailySongs.isNotEmpty()) {
                    Text(
                        text = "全部播放 ›",
                        color = colors.fgSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onPlayTracks(dailySongs, 0, "正在播放 · 每日推荐") }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        val shownDaily = dailySongs.take(15)
        if (loading) {
            item(key = "discover_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                }
            }
        } else if (shownDaily.isNotEmpty()) {
            val lastIdx = shownDaily.lastIndex
            itemsIndexed(
                items = shownDaily,
                key = { idx, t -> "daily_${t.id}_$idx" }
            ) { idx, track ->
                val shape = when {
                    lastIdx == 0 -> RoundedCornerShape(26.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    idx == lastIdx -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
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
                            bottom = if (idx == lastIdx) 8.dp else 1.dp
                        )
                ) {
                    TrackRowItem(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isDownloaded = downloadedIds.contains(track.id),
                        onClick = { onPlayTracks(dailySongs, idx, "正在播放 · 每日推荐") },
                        onMoreClick = { onTrackMoreClick(track) }
                    )
                }
            }
        }
    }
}
