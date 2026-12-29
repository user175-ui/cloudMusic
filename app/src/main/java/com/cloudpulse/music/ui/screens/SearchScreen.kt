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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.fallback.OriginalTrackMatcher
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.HotSearchItem
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.components.TrackRowItem
import com.cloudpulse.music.ui.components.formatPlayCount
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.components.sizedImageUrl
import com.cloudpulse.music.ui.theme.AdaptiveCenteredPage
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    isVisible: Boolean,
    autoFocus: Boolean,
    onAutoFocusConsumed: () -> Unit,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenArtist: (ArtistBrief) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchHistory by repository.observeSearchHistory().collectAsState(initial = emptyList())

    var query by remember { mutableStateOf("") }
    var activeSegment by remember { mutableIntStateOf(0) } // 0 = 单曲, 1 = 歌手, 2 = 歌单
    val initialHot = remember { repository.peekHotSearchList() }
    var hotList by remember { mutableStateOf(initialHot?.data.orEmpty()) }
    var songResults by remember { mutableStateOf<List<Track>>(emptyList()) }
    var songRedCounts by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var artistResults by remember { mutableStateOf<List<ArtistBrief>>(emptyList()) }
    var playlistResults by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    // 搜索结果更新后异步拉取每首单曲的精确收藏数（限制并发防限流，切词自动取消）
    LaunchedEffect(songResults) {
        if (songResults.isEmpty()) {
            songRedCounts = emptyMap()
            return@LaunchedEffect
        }
        val initial = buildMap {
            songResults.forEach { t ->
                repository.peekSongRedCount(t.id)?.let { put(t.id, it) }
            }
        }
        songRedCounts = initial
        val missing = songResults.filter { !initial.containsKey(it.id) }
        if (missing.isEmpty()) return@LaunchedEffect
        val semaphore = Semaphore(6)
        coroutineScope {
            missing.forEach { track ->
                launch {
                    val count = semaphore.withPermit {
                        repository.getSongRedCount(track.id)
                    }
                    if (!count.isNullOrBlank()) {
                        songRedCounts = songRedCounts + (track.id to count)
                    }
                }
            }
        }
    }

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

    fun dismissKeyboard() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    LaunchedEffect(isVisible) {
        if (!isVisible) {
            dismissKeyboard()
        }
    }

    LaunchedEffect(autoFocus, isVisible) {
        if (autoFocus && isVisible) {
            withFrameNanos {}
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
            onAutoFocusConsumed()
        }
    }

    fun triggerSearch(keyword: String) {
        val k = keyword.trim()
        query = k
        if (k.isEmpty()) {
            songResults = emptyList()
            artistResults = emptyList()
            playlistResults = emptyList()
            return
        }
        dismissKeyboard()
        scope.launch {
            searching = true
            var baseSongs: List<Track> = emptyList()
            var foundArtists: List<ArtistBrief> = emptyList()
            coroutineScope {
                val songsJob = async { repository.searchSongs(k) }
                val artistsJob = async { repository.searchArtists(k) }
                val playlistsJob = async { repository.searchPlaylists(k) }
                baseSongs = songsJob.await()
                foundArtists = artistsJob.await()
                songResults = baseSongs
                artistResults = foundArtists
                playlistResults = playlistsJob.await()
            }
            searching = false

            // 若命中高相关歌手（如搜「晴天」命中周杰伦），后台穿透其曲库捞回被网易云隐藏的录音室原唱并置顶
            val topArtist = foundArtists.firstOrNull()
            if (topArtist != null) {
                val catalogHits = repository.searchSongsInArtistCatalog(
                    artistId = topArtist.id,
                    keyword = k,
                    artistNameHint = topArtist.name,
                    maxPages = 4
                )
                if (catalogHits.isNotEmpty() && query.trim() == k) {
                    val merged = LinkedHashMap<Long, Track>(catalogHits.size + baseSongs.size)
                    catalogHits.forEach { merged[it.id] = it }
                    baseSongs.forEach { merged.putIfAbsent(it.id, it) }
                    songResults = OriginalTrackMatcher.rankSearchResults(k, merged.values.toList())
                }
            }
        }
    }

    val cardColumns = adaptive.searchCardColumns
    val useTwoColumnHot = adaptive.useTwoColumnHotSearch

    AdaptiveCenteredPage(maxWidth = 960.dp) {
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
        item(key = "search_title") {
            Text(
                text = "搜索",
                color = colors.fg,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 20.dp)
            )
        }

        // Liquid Glass 悬浮搜索框
        item(key = "search_bar") {
            val boxShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .padding(bottom = 20.dp)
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
                            .focusProperties { canFocus = isVisible }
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
                item(key = "search_history") {
                    Column(
                        modifier = Modifier.padding(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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

            // 网易云实时热搜榜（真正 LazyColumn 虚拟化懒加载）
            item(key = "hot_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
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
            }

            val shownHot = hotList.take(20)
            if (shownHot.isEmpty()) {
                item(key = "hot_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(26.dp))
                            .background(colors.contentSurface)
                            .height(96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                    }
                }
            } else if (useTwoColumnHot) {
                val half = (shownHot.size + 1) / 2
                val hotRows = List(half) { rowIdx ->
                    shownHot[rowIdx] to shownHot.getOrNull(rowIdx + half)
                }
                val lastRow = hotRows.lastIndex
                itemsIndexed(
                    items = hotRows,
                    key = { rowIdx, pair -> "hot_row_${pair.first.rank}_$rowIdx" }
                ) { rowIdx, (left, right) ->
                    val shape = when {
                        lastRow == 0 -> RoundedCornerShape(26.dp)
                        rowIdx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                        rowIdx == lastRow -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                        else -> RoundedCornerShape(0.dp)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(colors.contentSurface)
                            .padding(
                                start = 8.dp,
                                end = 8.dp,
                                top = if (rowIdx == 0) 8.dp else 0.dp,
                                bottom = if (rowIdx == lastRow) 8.dp else 0.dp
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HotSearchRowCell(
                                item = left,
                                onClick = { triggerSearch(left.keyword) },
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .width(0.7.dp)
                                    .height(34.dp)
                                    .background(colors.hairline)
                            )
                            if (right != null) {
                                HotSearchRowCell(
                                    item = right,
                                    onClick = { triggerSearch(right.keyword) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        if (rowIdx < lastRow) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(0.7.dp)
                                    .background(colors.hairline)
                            )
                        }
                    }
                }
            } else {
                val lastHot = shownHot.lastIndex
                itemsIndexed(
                    items = shownHot,
                    key = { idx, item -> "hot_${item.rank}_${item.keyword}_$idx" }
                ) { idx, item ->
                    val shape = when {
                        lastHot == 0 -> RoundedCornerShape(26.dp)
                        idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                        idx == lastHot -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                        else -> RoundedCornerShape(0.dp)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(colors.contentSurface)
                            .padding(
                                start = 8.dp,
                                end = 8.dp,
                                top = if (idx == 0) 8.dp else 0.dp,
                                bottom = if (idx == lastHot) 8.dp else 0.dp
                            )
                    ) {
                        HotSearchRowCell(
                            item = item,
                            onClick = { triggerSearch(item.keyword) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (idx < lastHot) {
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
        } else {
            // 搜索结果分段：单曲 / 歌手 / 歌单
            item(key = "search_segments") {
                Row(
                    modifier = Modifier.padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("单曲", "歌手", "歌单").forEachIndexed { idx, label ->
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

            if (searching) {
                item(key = "searching_spinner") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                    }
                }
            } else if (activeSegment == 0) {
                // 最佳匹配歌手直达卡片
                artistResults.firstOrNull()?.let { topArtist ->
                    item(key = "top_artist_${topArtist.id}") {
                        Box(modifier = Modifier.padding(bottom = 12.dp)) {
                            ArtistResultCard(
                                artist = topArtist,
                                badgeLabel = "歌手主页 ›",
                                onClick = {
                                    dismissKeyboard()
                                    onOpenArtist(topArtist)
                                }
                            )
                        }
                    }
                }

                if (songResults.isEmpty()) {
                    item(key = "empty_songs") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(colors.contentSurface)
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("未找到匹配单曲", color = colors.fgMuted, fontSize = 13.sp)
                        }
                    }
                } else {
                    val lastSong = songResults.lastIndex
                    itemsIndexed(
                        items = songResults,
                        key = { idx, t -> "song_${t.id}_$idx" }
                    ) { idx, track ->
                        val shape = when {
                            lastSong == 0 -> RoundedCornerShape(26.dp)
                            idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                            idx == lastSong -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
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
                                    bottom = if (idx == lastSong) 8.dp else 1.dp
                                )
                        ) {
                            TrackRowItem(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isDownloaded = downloadedIds.contains(track.id),
                                redCountText = songRedCounts[track.id],
                                onClick = {
                                    dismissKeyboard()
                                    onPlayTracks(songResults, idx, "搜索 · $query")
                                },
                                onMoreClick = { onTrackMoreClick(track) }
                            )
                        }
                    }
                }
            } else if (activeSegment == 1) {
                if (artistResults.isEmpty()) {
                    item(key = "empty_artists") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(colors.contentSurface)
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("未找到匹配歌手", color = colors.fgMuted, fontSize = 13.sp)
                        }
                    }
                } else if (cardColumns <= 1) {
                    items(
                        items = artistResults,
                        key = { "artist_${it.id}" }
                    ) { artist ->
                        Box(modifier = Modifier.padding(bottom = 10.dp)) {
                            ArtistResultCard(
                                artist = artist,
                                badgeLabel = "›",
                                onClick = {
                                    dismissKeyboard()
                                    onOpenArtist(artist)
                                }
                            )
                        }
                    }
                } else {
                    val artistRows = artistResults.chunked(cardColumns)
                    items(
                        items = artistRows,
                        key = { row -> "artist_row_${row.joinToString("_") { it.id.toString() }}" }
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (col in 0 until cardColumns) {
                                val artist = row.getOrNull(col)
                                if (artist != null) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        ArtistResultCard(
                                            artist = artist,
                                            badgeLabel = "›",
                                            onClick = {
                                                dismissKeyboard()
                                                onOpenArtist(artist)
                                            }
                                        )
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                if (playlistResults.isEmpty()) {
                    item(key = "empty_playlists") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(colors.contentSurface)
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("未找到匹配歌单", color = colors.fgMuted, fontSize = 13.sp)
                        }
                    }
                } else if (cardColumns <= 1) {
                    items(
                        items = playlistResults,
                        key = { "pl_${it.id}" }
                    ) { pl ->
                        SearchPlaylistCard(
                            playlist = pl,
                            onClick = {
                                dismissKeyboard()
                                onOpenPlaylist(pl)
                            },
                            modifier = Modifier
                                .padding(bottom = 10.dp)
                                .fillMaxWidth()
                        )
                    }
                } else {
                    val playlistRows = playlistResults.chunked(cardColumns)
                    items(
                        items = playlistRows,
                        key = { row -> "pl_row_${row.joinToString("_") { it.id.toString() }}" }
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (col in 0 until cardColumns) {
                                val pl = row.getOrNull(col)
                                if (pl != null) {
                                    SearchPlaylistCard(
                                        playlist = pl,
                                        onClick = {
                                            dismissKeyboard()
                                            onOpenPlaylist(pl)
                                        },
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
    }
}

@Composable
private fun HotSearchRowCell(
    item: HotSearchItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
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
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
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
            Spacer(Modifier.width(6.dp))
            Text(
                text = formatPlayCount(item.score),
                color = colors.fgMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun SearchPlaylistCard(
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
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${playlist.trackCount} 首 · by ${playlist.creatorName}",
                color = colors.fgSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ArtistResultCard(
    artist: ArtistBrief,
    badgeLabel: String,
    onClick: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.contentSurface)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = sizedImageUrl(artist.avatarUrl, 240),
            contentDescription = artist.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(colors.contentActive)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = artist.name,
                    color = colors.fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (artist.alias.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = artist.alias,
                        color = colors.fgMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            val sub = buildList {
                if (artist.musicSize > 0) add("${artist.musicSize} 首单曲")
                if (artist.albumSize > 0) add("${artist.albumSize} 张专辑")
            }.joinToString(" · ")
            Text(
                text = sub.ifEmpty { "查看歌手主页与专辑" },
                color = colors.fgSecondary,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = badgeLabel,
            color = colors.fgSecondary,
            fontSize = if (badgeLabel.length == 1) 18.sp else 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
