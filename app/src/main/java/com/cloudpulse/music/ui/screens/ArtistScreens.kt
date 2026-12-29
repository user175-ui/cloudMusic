package com.cloudpulse.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.model.AlbumDetail
import com.cloudpulse.music.data.model.AlbumSummary
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.components.TrackRowItem
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.components.sizedImageUrl
import com.cloudpulse.music.ui.theme.AdaptiveCenteredPage
import com.cloudpulse.music.ui.theme.CloudPulseColors
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 歌手主页：头部信息（头像/别名/可展开简介/收藏歌手/播放全部）+「歌曲（热门 50 首 + 分页加载更多）」「专辑」双分段。
 */
@Composable
fun ArtistDetailScreen(
    backdrop: Backdrop,
    artist: ArtistBrief,
    repository: MusicRepository,
    isLoggedIn: Boolean,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onOpenAlbum: (AlbumSummary) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    onRequireLogin: () -> Unit,
    onToast: (String) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val scope = rememberCoroutineScope()
    val subscribedIds by repository.subscribedArtistIds.collectAsState()
    val isSubscribed = subscribedIds.contains(artist.id)

    var artistInfo by remember(artist.id) { mutableStateOf(artist) }
    var briefDesc by remember(artist.id) { mutableStateOf("") }
    var descExpanded by remember(artist.id) { mutableStateOf(false) }
    var songs by remember(artist.id) { mutableStateOf<List<Track>>(emptyList()) }
    var songsLoading by remember(artist.id) { mutableStateOf(true) }
    var loadingMoreSongs by remember(artist.id) { mutableStateOf(false) }
    var hasMoreSongs by remember(artist.id) { mutableStateOf(true) }
    var songsOffset by remember(artist.id) { mutableIntStateOf(0) }

    var segment by remember(artist.id) { mutableIntStateOf(0) } // 0 = 歌曲, 1 = 专辑
    var albums by remember(artist.id) { mutableStateOf<List<AlbumSummary>>(emptyList()) }
    var albumsLoaded by remember(artist.id) { mutableStateOf(false) }
    var albumsLoading by remember(artist.id) { mutableStateOf(false) }
    var hasMoreAlbums by remember(artist.id) { mutableStateOf(false) }
    var togglingSub by remember(artist.id) { mutableStateOf(false) }

    var songQuery by remember(artist.id) { mutableStateOf("") }
    var remoteSearchedSongs by remember(artist.id) { mutableStateOf<List<Track>>(emptyList()) }
    var searchingRemoteSongs by remember(artist.id) { mutableStateOf(false) }
    val trimmedSongQuery = songQuery.trim()

    LaunchedEffect(artistInfo.id, artistInfo.name, trimmedSongQuery) {
        if (trimmedSongQuery.isEmpty()) {
            remoteSearchedSongs = emptyList()
            searchingRemoteSongs = false
            return@LaunchedEffect
        }
        searchingRemoteSongs = true
        delay(280L)
        // 优先穿透该歌手自有全量单曲库（绕开网易云全局搜索对无版权录音室原唱的屏蔽）
        val catalogHits = repository.searchSongsInArtistCatalog(
            artistId = artistInfo.id,
            keyword = trimmedSongQuery,
            artistNameHint = artistInfo.name,
            maxPages = 8
        )
        remoteSearchedSongs = catalogHits
        searchingRemoteSongs = false
    }

    val displayedSongs = remember(songs, remoteSearchedSongs, trimmedSongQuery) {
        if (trimmedSongQuery.isEmpty()) {
            songs
        } else {
            val localMatches = songs.filter { t ->
                t.title.contains(trimmedSongQuery, ignoreCase = true) ||
                    t.album.contains(trimmedSongQuery, ignoreCase = true)
            }
            val merged = LinkedHashMap<Long, Track>()
            // 歌手曲库穿透结果已按原唱优先排序，放前面让录音室原唱排在 Live 之前
            remoteSearchedSongs.forEach { merged[it.id] = it }
            localMatches.forEach { merged.putIfAbsent(it.id, it) }
            merged.values.toList()
        }
    }

    LaunchedEffect(artist.id) {
        songsLoading = true
        val home = repository.getArtistHome(artist.id)
        if (home != null) {
            artistInfo = home.artist
            briefDesc = home.briefDesc
            songs = home.hotSongs
            songsOffset = home.hotSongs.size
            hasMoreSongs = home.artist.musicSize > home.hotSongs.size || home.hotSongs.size >= 50
        } else {
            val (firstPage, more) = repository.getArtistSongs(artist.id, offset = 0, limit = 50)
            songs = firstPage
            songsOffset = firstPage.size
            hasMoreSongs = more
        }
        songsLoading = false
    }

    LaunchedEffect(artist.id, segment) {
        if (segment == 1 && !albumsLoaded) {
            albumsLoading = true
            val (firstAlbums, more) = repository.getArtistAlbums(artist.id, offset = 0, limit = 30)
            albums = firstAlbums
            hasMoreAlbums = more
            albumsLoaded = true
            albumsLoading = false
        }
    }

    val metaText = buildList {
        if (artistInfo.musicSize > 0) add("${artistInfo.musicSize} 首单曲")
        if (artistInfo.albumSize > 0) add("${artistInfo.albumSize} 张专辑")
    }.joinToString(" · ")
    val albumColumns = adaptive.artistAlbumColumns

    val handleToggleSubscribe: () -> Unit = {
        if (!isLoggedIn) {
            onRequireLogin()
        } else {
            scope.launch {
                togglingSub = true
                val res = repository.toggleArtistSubscribe(artistInfo.id)
                res.onSuccess { nowSub ->
                    onToast(if (nowSub) "已收藏歌手「${artistInfo.name}」" else "已取消收藏歌手")
                }.onFailure { err ->
                    onToast(err.message ?: "操作失败")
                }
                togglingSub = false
            }
        }
    }

    val handleLoadMoreSongs: () -> Unit = {
        scope.launch {
            loadingMoreSongs = true
            val (nextBatch, more) = repository.getArtistSongs(
                artistId = artistInfo.id,
                offset = songsOffset,
                limit = 50
            )
            val existingIds = songs.mapTo(HashSet()) { it.id }
            val appended = nextBatch.filter { existingIds.add(it.id) }
            songs = songs + appended
            songsOffset += nextBatch.size.coerceAtLeast(50)
            hasMoreSongs = more && nextBatch.isNotEmpty()
            loadingMoreSongs = false
        }
    }

    val handleLoadMoreAlbums: () -> Unit = {
        scope.launch {
            albumsLoading = true
            val (nextBatch, more) = repository.getArtistAlbums(
                artistId = artistInfo.id,
                offset = albums.size,
                limit = 30
            )
            val existingIds = albums.mapTo(HashSet()) { it.id }
            albums = albums + nextBatch.filter { existingIds.add(it.id) }
            hasMoreAlbums = more && nextBatch.isNotEmpty()
            albumsLoading = false
        }
    }

    if (adaptive.useTwoPaneDetail) {
        // 大屏双栏 Master-Detail：左固定歌手资料卡，右独立滚动歌曲/专辑
        AdaptiveCenteredPage(maxWidth = 1160.dp) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = adaptive.screenHorizontalPadding)
            ) {
                Row(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack)
                    if (metaText.isNotEmpty()) {
                        Text(metaText, color = colors.fgMuted, fontSize = 12.sp)
                    }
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
                        ArtistHeaderCard(
                            backdrop = backdrop,
                            artistInfo = artistInfo,
                            briefDesc = briefDesc,
                            descExpanded = descExpanded,
                            isSubscribed = isSubscribed,
                            togglingSub = togglingSub,
                            hasSongs = songs.isNotEmpty(),
                            isSidePane = true,
                            onToggleDesc = { descExpanded = !descExpanded },
                            onPlayAll = { onPlayTracks(songs, 0, "歌手热门 · ${artistInfo.name}") },
                            onToggleSubscribe = handleToggleSubscribe
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = adaptive.listBottomPadding)
                    ) {
                        artistDetailRightContent(
                            segment = segment,
                            onSelectSegment = { segment = it },
                            artistInfo = artistInfo,
                            songs = songs,
                            displayedSongs = displayedSongs,
                            songsLoading = songsLoading,
                            loadingMoreSongs = loadingMoreSongs,
                            hasMoreSongs = hasMoreSongs,
                            songQuery = songQuery,
                            trimmedSongQuery = trimmedSongQuery,
                            searchingRemoteSongs = searchingRemoteSongs,
                            onSongQueryChange = { songQuery = it },
                            onLoadMoreSongs = { handleLoadMoreSongs() },
                            albums = albums,
                            albumsLoading = albumsLoading,
                            hasMoreAlbums = hasMoreAlbums,
                            albumColumns = albumColumns,
                            onLoadMoreAlbums = { handleLoadMoreAlbums() },
                            currentTrackId = currentTrackId,
                            downloadedIds = downloadedIds,
                            colors = colors,
                            onPlayTracks = onPlayTracks,
                            onOpenAlbum = onOpenAlbum,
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
                item(key = "artist_top") {
                    Row(
                        modifier = Modifier.padding(bottom = 18.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack)
                        if (metaText.isNotEmpty()) {
                            Text(metaText, color = colors.fgMuted, fontSize = 12.sp)
                        }
                    }
                }

                item(key = "artist_card") {
                    Box(modifier = Modifier.padding(bottom = 18.dp)) {
                        ArtistHeaderCard(
                            backdrop = backdrop,
                            artistInfo = artistInfo,
                            briefDesc = briefDesc,
                            descExpanded = descExpanded,
                            isSubscribed = isSubscribed,
                            togglingSub = togglingSub,
                            hasSongs = songs.isNotEmpty(),
                            isSidePane = false,
                            onToggleDesc = { descExpanded = !descExpanded },
                            onPlayAll = { onPlayTracks(songs, 0, "歌手热门 · ${artistInfo.name}") },
                            onToggleSubscribe = handleToggleSubscribe
                        )
                    }
                }

                artistDetailRightContent(
                    segment = segment,
                    onSelectSegment = { segment = it },
                    artistInfo = artistInfo,
                    songs = songs,
                    displayedSongs = displayedSongs,
                    songsLoading = songsLoading,
                    loadingMoreSongs = loadingMoreSongs,
                    hasMoreSongs = hasMoreSongs,
                    songQuery = songQuery,
                    trimmedSongQuery = trimmedSongQuery,
                    searchingRemoteSongs = searchingRemoteSongs,
                    onSongQueryChange = { songQuery = it },
                    onLoadMoreSongs = { handleLoadMoreSongs() },
                    albums = albums,
                    albumsLoading = albumsLoading,
                    hasMoreAlbums = hasMoreAlbums,
                    albumColumns = albumColumns,
                    onLoadMoreAlbums = { handleLoadMoreAlbums() },
                    currentTrackId = currentTrackId,
                    downloadedIds = downloadedIds,
                    colors = colors,
                    onPlayTracks = onPlayTracks,
                    onOpenAlbum = onOpenAlbum,
                    onTrackMoreClick = onTrackMoreClick
                )
            }
        }
    }
}

@Composable
private fun ArtistHeaderCard(
    backdrop: Backdrop,
    artistInfo: ArtistBrief,
    briefDesc: String,
    descExpanded: Boolean,
    isSubscribed: Boolean,
    togglingSub: Boolean,
    hasSongs: Boolean,
    isSidePane: Boolean,
    onToggleDesc: () -> Unit,
    onPlayAll: () -> Unit,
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
            AsyncImage(
                model = sizedImageUrl(artistInfo.avatarUrl, 400),
                contentDescription = artistInfo.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(126.dp)
                    .clip(CircleShape)
                    .background(colors.contentActive)
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = artistInfo.name,
                    color = colors.fg,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (artistInfo.alias.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = artistInfo.alias,
                        color = colors.fgSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = sizedImageUrl(artistInfo.avatarUrl, 320),
                    contentDescription = artistInfo.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(82.dp)
                        .clip(CircleShape)
                        .background(colors.contentActive)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artistInfo.name,
                        color = colors.fg,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (artistInfo.alias.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = artistInfo.alias,
                            color = colors.fgSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (briefDesc.isNotBlank()) {
            Text(
                text = briefDesc,
                color = colors.fgSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                maxLines = if (descExpanded) Int.MAX_VALUE else if (isSidePane) 5 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleDesc)
                    .padding(vertical = 2.dp)
            )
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
                    .clickable(enabled = hasSongs, onClick = onPlayAll)
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = colors.primaryBtnFg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("播放全部", color = colors.primaryBtnFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .liquidGlass(
                        backdrop = backdrop,
                        shape = CircleShape,
                        blurRadiusPx = 14f,
                        refractionHeightPx = 14f,
                        refractionAmountPx = 28f
                    )
                    .clip(CircleShape)
                    .clickable(enabled = !togglingSub, onClick = onToggleSubscribe)
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isSubscribed) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (isSubscribed) colors.accentRose else colors.fg,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isSubscribed) "已收藏" else "收藏歌手",
                    color = if (isSubscribed) colors.accentRose else colors.fg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ArtistAlbumCard(
    album: AlbumSummary,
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
            model = sizedImageUrl(album.coverUrl, 240),
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.contentActive)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name,
                color = colors.fg,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            val dateStr = formatPublishDate(album.publishTimeMs)
            val sub = buildList {
                if (dateStr.isNotEmpty()) add(dateStr)
                if (album.size > 0) add("${album.size} 首")
            }.joinToString(" · ")
            Text(
                text = sub.ifEmpty { album.artistName },
                color = colors.fgSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text("›", color = colors.fgMuted, fontSize = 18.sp)
    }
}

private fun LazyListScope.artistDetailRightContent(
    segment: Int,
    onSelectSegment: (Int) -> Unit,
    artistInfo: ArtistBrief,
    songs: List<Track>,
    displayedSongs: List<Track>,
    songsLoading: Boolean,
    loadingMoreSongs: Boolean,
    hasMoreSongs: Boolean,
    songQuery: String,
    trimmedSongQuery: String,
    searchingRemoteSongs: Boolean,
    onSongQueryChange: (String) -> Unit,
    onLoadMoreSongs: () -> Unit,
    albums: List<AlbumSummary>,
    albumsLoading: Boolean,
    hasMoreAlbums: Boolean,
    albumColumns: Int,
    onLoadMoreAlbums: () -> Unit,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    colors: CloudPulseColors,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onOpenAlbum: (AlbumSummary) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    // 歌曲 / 专辑 双分段
    item(key = "artist_segments") {
        Row(
            modifier = Modifier.padding(bottom = 18.dp).fillMaxWidth(),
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
                listOf("歌曲", "专辑").forEachIndexed { idx, label ->
                    val act = segment == idx
                    Text(
                        text = label,
                        color = if (act) colors.primaryBtnFg else colors.fgSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (act) colors.primaryBtnBg else Color.Transparent)
                            .clickable { onSelectSegment(idx) }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
            Text(
                text = if (segment == 0) "已加载 ${songs.size} 首" else "${albums.size} 张专辑",
                color = colors.fgMuted,
                fontSize = 12.sp
            )
        }
    }

    if (segment == 0) {
        if (!songsLoading && songs.isNotEmpty()) {
            item(key = "artist_song_search_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .clip(CircleShape)
                        .background(colors.contentSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "搜索歌手歌曲",
                        tint = colors.fgMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (songQuery.isEmpty()) {
                            Text(
                                text = "搜索 ${artistInfo.name} 的歌曲或专辑",
                                color = colors.fgMuted,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = songQuery,
                            onValueChange = onSongQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(color = colors.fg, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(colors.fg),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchingRemoteSongs) {
                        Spacer(Modifier.width(6.dp))
                        CircularProgressIndicator(
                            color = colors.fgMuted,
                            strokeWidth = 1.6.dp,
                            modifier = Modifier.size(14.dp)
                        )
                    } else if (trimmedSongQuery.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${displayedSongs.size} 首",
                            color = colors.fgMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    if (songQuery.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清除搜索",
                            tint = colors.fgSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .clickable { onSongQueryChange("") }
                        )
                    }
                }
            }
        }

        if (songsLoading) {
            item(key = "artist_songs_loading") {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                }
            }
        } else if (songs.isEmpty()) {
            item(key = "artist_songs_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.contentSurface)
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无可展示歌曲", color = colors.fgMuted, fontSize = 13.sp)
                }
            }
        } else if (displayedSongs.isEmpty()) {
            item(key = "artist_songs_filter_empty") {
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
                        text = if (searchingRemoteSongs) "正在搜索 ${artistInfo.name} 的全部歌曲…" else "未找到「$trimmedSongQuery」相关歌曲",
                        color = colors.fgMuted,
                        fontSize = 13.sp
                    )
                    if (!searchingRemoteSongs) {
                        Text(
                            text = "清空搜索",
                            color = colors.fg,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.contentActive)
                                .clickable { onSongQueryChange("") }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        } else {
            val lastSong = displayedSongs.lastIndex
            itemsIndexed(
                items = displayedSongs,
                key = { idx, t -> "artist_song_${t.id}_$idx" }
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
                        onClick = {
                            val playQueue = if (trimmedSongQuery.isEmpty()) songs else displayedSongs
                            onPlayTracks(playQueue, idx, "歌手 · ${artistInfo.name}")
                        },
                        onMoreClick = { onTrackMoreClick(track) }
                    )
                }
            }

            if (hasMoreSongs && trimmedSongQuery.isEmpty()) {
                item(key = "artist_load_more_songs") {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(colors.contentSurface)
                            .clickable(enabled = !loadingMoreSongs, onClick = onLoadMoreSongs)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (loadingMoreSongs) {
                            CircularProgressIndicator(
                                color = colors.fg,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text("加载更多歌曲", color = colors.fgSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    } else {
        if (albumsLoading && albums.isEmpty()) {
            item(key = "artist_albums_loading") {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                }
            }
        } else if (albums.isEmpty()) {
            item(key = "artist_albums_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.contentSurface)
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无专辑", color = colors.fgMuted, fontSize = 13.sp)
                }
            }
        } else {
            if (albumColumns <= 1) {
                items(
                    items = albums,
                    key = { album -> "artist_album_${album.id}" }
                ) { album ->
                    ArtistAlbumCard(
                        album = album,
                        onClick = { onOpenAlbum(album) },
                        modifier = Modifier
                            .padding(bottom = 10.dp)
                            .fillMaxWidth()
                    )
                }
            } else {
                val albumRows = albums.chunked(albumColumns)
                items(
                    items = albumRows,
                    key = { row -> "artist_album_row_${row.joinToString("_") { it.id.toString() }}" }
                ) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (col in 0 until albumColumns) {
                            val album = row.getOrNull(col)
                            if (album != null) {
                                ArtistAlbumCard(
                                    album = album,
                                    onClick = { onOpenAlbum(album) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (hasMoreAlbums) {
                item(key = "artist_load_more_albums") {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(colors.contentSurface)
                            .clickable(enabled = !albumsLoading, onClick = onLoadMoreAlbums)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (albumsLoading) {
                            CircularProgressIndicator(
                                color = colors.fg,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text("加载更多专辑", color = colors.fgSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 专辑详情页：封面、发行时间、简介、播放全部及专辑内完整曲目列表。
 */
@Composable
fun AlbumDetailScreen(
    backdrop: Backdrop,
    album: AlbumSummary,
    repository: MusicRepository,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onOpenArtist: (ArtistBrief) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    var detail by remember(album.id) { mutableStateOf<AlbumDetail?>(null) }
    var loading by remember(album.id) { mutableStateOf(true) }
    var descExpanded by remember(album.id) { mutableStateOf(false) }

    LaunchedEffect(album.id) {
        loading = true
        detail = repository.getAlbumDetail(album.id)
        loading = false
    }

    val shownAlbum = detail?.album ?: album
    val tracks = detail?.tracks.orEmpty()
    val description = detail?.description.orEmpty()

    if (adaptive.useTwoPaneDetail) {
        AdaptiveCenteredPage(maxWidth = 1160.dp) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = adaptive.screenHorizontalPadding)
            ) {
                Row(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack)
                    Text(
                        text = "共 ${tracks.size.takeIf { it > 0 } ?: shownAlbum.size} 首",
                        color = colors.fgMuted,
                        fontSize = 12.sp
                    )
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
                        AlbumHeaderCard(
                            shownAlbum = shownAlbum,
                            description = description,
                            descExpanded = descExpanded,
                            hasTracks = tracks.isNotEmpty(),
                            isSidePane = true,
                            onToggleDesc = { descExpanded = !descExpanded },
                            onOpenArtist = onOpenArtist,
                            onPlayAll = { onPlayTracks(tracks, 0, "专辑 · ${shownAlbum.name}") }
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = adaptive.listBottomPadding)
                    ) {
                        albumTrackListItems(
                            loading = loading,
                            tracks = tracks,
                            albumName = shownAlbum.name,
                            currentTrackId = currentTrackId,
                            downloadedIds = downloadedIds,
                            colors = colors,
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
                item(key = "album_top") {
                    Row(
                        modifier = Modifier.padding(bottom = 18.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BackGlassButton(backdrop = backdrop, label = "返回", onClick = onBack)
                        Text(
                            text = "共 ${tracks.size.takeIf { it > 0 } ?: shownAlbum.size} 首",
                            color = colors.fgMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                item(key = "album_card") {
                    Box(modifier = Modifier.padding(bottom = 18.dp)) {
                        AlbumHeaderCard(
                            shownAlbum = shownAlbum,
                            description = description,
                            descExpanded = descExpanded,
                            hasTracks = tracks.isNotEmpty(),
                            isSidePane = false,
                            onToggleDesc = { descExpanded = !descExpanded },
                            onOpenArtist = onOpenArtist,
                            onPlayAll = { onPlayTracks(tracks, 0, "专辑 · ${shownAlbum.name}") }
                        )
                    }
                }

                albumTrackListItems(
                    loading = loading,
                    tracks = tracks,
                    albumName = shownAlbum.name,
                    currentTrackId = currentTrackId,
                    downloadedIds = downloadedIds,
                    colors = colors,
                    onPlayTracks = onPlayTracks,
                    onTrackMoreClick = onTrackMoreClick
                )
            }
        }
    }
}

@Composable
private fun AlbumHeaderCard(
    shownAlbum: AlbumSummary,
    description: String,
    descExpanded: Boolean,
    hasTracks: Boolean,
    isSidePane: Boolean,
    onToggleDesc: () -> Unit,
    onOpenArtist: (ArtistBrief) -> Unit,
    onPlayAll: () -> Unit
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
            AsyncImage(
                model = sizedImageUrl(shownAlbum.coverUrl, 480),
                contentDescription = shownAlbum.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(164.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.contentActive)
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = shownAlbum.name,
                    color = colors.fg,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "${shownAlbum.artistName} ›",
                    color = colors.fgSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = shownAlbum.artistId > 0L) {
                            onOpenArtist(
                                ArtistBrief(
                                    id = shownAlbum.artistId,
                                    name = shownAlbum.artistName
                                )
                            )
                        }
                        .padding(vertical = 2.dp, horizontal = 4.dp)
                )
                val dateStr = formatPublishDate(shownAlbum.publishTimeMs)
                if (dateStr.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("发行于 $dateStr", color = colors.fgMuted, fontSize = 11.5.sp)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = sizedImageUrl(shownAlbum.coverUrl, 360),
                    contentDescription = shownAlbum.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(94.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.contentActive)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shownAlbum.name,
                        color = colors.fg,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "${shownAlbum.artistName} ›",
                        color = colors.fgSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = shownAlbum.artistId > 0L) {
                                onOpenArtist(
                                    ArtistBrief(
                                        id = shownAlbum.artistId,
                                        name = shownAlbum.artistName
                                    )
                                )
                            }
                            .padding(vertical = 2.dp)
                    )
                    val dateStr = formatPublishDate(shownAlbum.publishTimeMs)
                    if (dateStr.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text("发行于 $dateStr", color = colors.fgMuted, fontSize = 11.5.sp)
                    }
                }
            }
        }

        if (description.isNotBlank()) {
            Text(
                text = description,
                color = colors.fgSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                maxLines = if (descExpanded) Int.MAX_VALUE else if (isSidePane) 5 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleDesc)
                    .padding(vertical = 2.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(colors.primaryBtnBg)
                .clickable(enabled = hasTracks, onClick = onPlayAll)
                .padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.PlayArrow, null, tint = colors.primaryBtnFg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("播放整张专辑", color = colors.primaryBtnFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun LazyListScope.albumTrackListItems(
    loading: Boolean,
    tracks: List<Track>,
    albumName: String,
    currentTrackId: Long?,
    downloadedIds: Set<Long>,
    colors: CloudPulseColors,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onTrackMoreClick: (Track) -> Unit
) {
    if (loading) {
        item(key = "album_loading") {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
            }
        }
    } else if (tracks.isEmpty()) {
        item(key = "album_empty") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.contentSurface)
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("暂无专辑曲目", color = colors.fgMuted, fontSize = 13.sp)
            }
        }
    } else {
        val lastTrack = tracks.lastIndex
        itemsIndexed(
            items = tracks,
            key = { idx, t -> "album_track_${t.id}_$idx" }
        ) { idx, track ->
            val shape = when {
                lastTrack == 0 -> RoundedCornerShape(26.dp)
                idx == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                idx == lastTrack -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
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
                        bottom = if (idx == lastTrack) 8.dp else 1.dp
                    )
            ) {
                TrackRowItem(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isDownloaded = downloadedIds.contains(track.id),
                    subtitle = "${idx + 1}. ${track.artist}",
                    onClick = { onPlayTracks(tracks, idx, "专辑 · $albumName") },
                    onMoreClick = { onTrackMoreClick(track) }
                )
            }
        }
    }
}

private val publishDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

private fun formatPublishDate(publishTimeMs: Long): String {
    if (publishTimeMs <= 0L) return ""
    return runCatching {
        Instant.ofEpochMilli(publishTimeMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(publishDateFormatter)
    }.getOrDefault("")
}
