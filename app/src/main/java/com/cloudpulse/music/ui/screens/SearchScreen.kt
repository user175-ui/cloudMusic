package com.cloudpulse.music.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.model.HotSearchItem
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.components.TrackRowItem
import com.cloudpulse.music.ui.components.formatPlayCount
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    autoFocus: Boolean,
    onAutoFocusConsumed: () -> Unit,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val searchHistory by repository.observeSearchHistory().collectAsState(initial = emptyList())

    var query by remember { mutableStateOf("") }
    var activeSegment by remember { mutableIntStateOf(0) } // 0 = 单曲, 1 = 歌单
    val initialHot = remember { repository.peekHotSearchList() }
    var hotList by remember { mutableStateOf(initialHot?.data.orEmpty()) }
    var songResults by remember { mutableStateOf<List<Track>>(emptyList()) }
    var playlistResults by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val mem = repository.peekHotSearchList()
        if (mem != null) {
            hotList = mem.data
            if (mem.isFresh) return@LaunchedEffect
        } else {
            val disk = repository.loadHotSearchSnapshot()
            if (disk != null) {
                hotList = disk.data
                if (disk.isFresh) return@LaunchedEffect
            }
        }
        hotList = repository.getHotSearchList(forceRefresh = true)
    }

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            runCatching { focusRequester.requestFocus() }
            onAutoFocusConsumed()
        }
    }

    fun triggerSearch(keyword: String) {
        val k = keyword.trim()
        query = k
        if (k.isEmpty()) {
            songResults = emptyList()
            playlistResults = emptyList()
            return
        }
        scope.launch {
            searching = true
            songResults = repository.searchSongs(k)
            playlistResults = repository.searchPlaylists(k)
            searching = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text(
                text = "搜索",
                color = colors.fg,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Liquid Glass 悬浮搜索框
        item {
            val boxShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .liquidGlass(
                        backdrop = backdrop,
                        shape = boxShape,
                        blurRadiusPx = 16f,
                        refractionHeightPx = 18f,
                        refractionAmountPx = 36f
                    )
                    .clip(boxShape)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.fgMuted,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "搜索歌曲、歌手、歌单或热搜词…",
                            color = colors.fgMuted,
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.fg, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.fg),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { triggerSearch(query) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空",
                        tint = colors.fgSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { triggerSearch("") }
                    )
                }
            }
        }

        if (query.isBlank()) {
            // 搜索历史
            if (searchHistory.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("搜索历史", color = colors.fgMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = "清空",
                                color = colors.fgMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.clickable { scope.launch { repository.clearSearchHistory() } }
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            searchHistory.forEach { tag ->
                                Text(
                                    text = tag,
                                    color = colors.fg,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.contentSurface)
                                        .clickable { triggerSearch(tag) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 网易云实时热搜榜（干净无弧形白线，极细内缩直线分隔）
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("热搜榜", color = colors.fg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "网易云实时",
                                color = colors.accentRose,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.accentRose.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text("点击即搜", color = colors.fgMuted, fontSize = 12.sp)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(26.dp))
                            .background(colors.contentSurface)
                            .padding(8.dp)
                    ) {
                        if (hotList.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(96.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                            }
                        } else {
                            hotList.take(20).forEachIndexed { idx, item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { triggerSearch(item.keyword) }
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.rank.toString(),
                                        color = if (item.rank <= 3) colors.accentRose else colors.fgMuted,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(28.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = item.keyword,
                                                color = colors.fg,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (item.iconType == 1) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "HOT",
                                                    color = colors.accentRose,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(colors.accentRose.copy(alpha = 0.2f))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            } else if (item.iconType == 2) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "NEW",
                                                    color = Color(0xFF34D399),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x2B10B981))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        if (item.content.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.content,
                                                color = colors.fgMuted,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (item.score > 0L) {
                                        Text(
                                            text = formatPlayCount(item.score),
                                            color = colors.fgMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                if (idx < hotList.take(20).lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .height(0.7.dp)
                                            .background(colors.hairline)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // 搜索结果分段
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("单曲", "歌单").forEachIndexed { idx, label ->
                        val active = activeSegment == idx
                        Text(
                            text = label,
                            color = if (active) colors.primaryBtnFg else colors.fgSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) colors.primaryBtnBg else colors.contentSurface)
                                .clickable { activeSegment = idx }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            item {
                if (searching) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                    }
                } else if (activeSegment == 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(26.dp))
                            .background(colors.contentSurface)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (songResults.isEmpty()) {
                            Text(
                                text = "未找到匹配单曲",
                                color = colors.fgMuted,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(vertical = 32.dp)
                            )
                        } else {
                            songResults.forEachIndexed { idx, track ->
                                TrackRowItem(
                                    track = track,
                                    isCurrent = track.id == currentTrackId,
                                    isDownloaded = downloadedIds.contains(track.id),
                                    onClick = { onPlayTracks(songResults, idx, "搜索 · $query") },
                                    onMoreClick = { onTrackMoreClick(track) }
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        playlistResults.forEach { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(colors.contentSurface)
                                    .clickable { onOpenPlaylist(pl) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = pl.coverUrl,
                                    contentDescription = pl.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        color = colors.fg,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "${pl.trackCount} 首 · by ${pl.creatorName}",
                                        color = colors.fgSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
