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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.player.HeartSubMode
import com.cloudpulse.music.player.PlayerController
import com.cloudpulse.music.player.PlayerUiState
import com.cloudpulse.music.ui.components.EmbeddedCommentCountIcon
import com.cloudpulse.music.ui.components.EmbeddedHeartCountIcon
import com.cloudpulse.music.ui.components.FluidMeshBackground
import com.cloudpulse.music.ui.components.RoundedPauseIcon
import com.cloudpulse.music.ui.components.RoundedPlayIcon
import com.cloudpulse.music.ui.components.RoundedSkipNextIcon
import com.cloudpulse.music.ui.components.RoundedSkipPreviousIcon
import com.cloudpulse.music.ui.components.SpinningVinylCover
import com.cloudpulse.music.ui.components.ThinNeteaseProgressBar
import com.cloudpulse.music.ui.components.formatDurationMs
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.theme.FluidColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private enum class PlayerSheetModal { NONE, SIMILAR, COMMENTS, QUEUE, QUALITY, MORE }

/**
 * 「心动」独立整页（导航栏第一个 Tab）：
 * 无限往下推歌（心动模式 + 私人漫游双流），与全屏播放页共用 100% 统一的网易云黄金模板。
 */
@Composable
fun HeartTabScreen(
    backdrop: Backdrop,
    playerState: PlayerUiState,
    fluidColors: FluidColors,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    likedIds: Set<Long>,
    downloadedIds: Set<Long>,
    downloadingIds: Set<Long>,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    onToggleLike: (Long) -> Unit
) {
    LaunchedEffect(Unit) {
        if (playerState.currentTrack == null || !playerState.isInfiniteHeartStream) {
            playerController.startInfiniteHeartStream(subMode = playerState.heartSubMode, forceRefresh = false)
        }
    }

    UnifiedNeteasePlayerView(
        isHeartTabPage = true,
        externalBackdrop = backdrop,
        playerState = playerState,
        fluidColors = fluidColors,
        audioQuality = audioQuality,
        showTranslation = showTranslation,
        isLiked = playerState.currentTrack?.let { likedIds.contains(it.id) } ?: false,
        isDownloaded = playerState.currentTrack?.let { downloadedIds.contains(it.id) } ?: false,
        isDownloading = playerState.currentTrack?.let { downloadingIds.contains(it.id) } ?: false,
        repository = repository,
        preferences = preferences,
        playerController = playerController,
        onCollapse = {},
        onToggleLike = { playerState.currentTrack?.let { onToggleLike(it.id) } }
    )
}

/**
 * 全屏沉浸播放页（点击迷你播放条展开）：与心动页 100% 视觉模板统一。
 */
@Composable
fun FullPlayerScreen(
    playerState: PlayerUiState,
    fluidColors: FluidColors,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit
) {
    val playerBackdrop = rememberLayerBackdrop {
        drawRect(Color(0xFF0A0C12))
        drawContent()
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .layerBackdrop(playerBackdrop)
                .fillMaxSize()
        ) {
            FluidMeshBackground(
                fluidColors = fluidColors,
                scrimColor = Color(0x6608090F),
                baseBackground = Color(0xFF0A0C12),
                blobAlpha = 0.85f
            )
        }

        UnifiedNeteasePlayerView(
            isHeartTabPage = false,
            externalBackdrop = playerBackdrop,
            playerState = playerState,
            fluidColors = fluidColors,
            audioQuality = audioQuality,
            showTranslation = showTranslation,
            isLiked = isLiked,
            isDownloaded = isDownloaded,
            isDownloading = isDownloading,
            repository = repository,
            preferences = preferences,
            playerController = playerController,
            onCollapse = onCollapse,
            onToggleLike = onToggleLike
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedNeteasePlayerView(
    isHeartTabPage: Boolean,
    externalBackdrop: Backdrop,
    playerState: PlayerUiState,
    fluidColors: FluidColors,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val track = playerState.currentTrack
    var lyricsMode by remember { mutableStateOf(false) }
    var activeModal by remember { mutableStateOf(PlayerSheetModal.NONE) }

    // 只在 derivedStateOf 内读取进度：歌词行号真正变化时才重组，而不是每 500ms 整屏重组
    val positionState = playerController.positionMs.collectAsState()
    val lyrics = playerState.lyrics
    val activeLyricIndex by remember(lyrics) {
        derivedStateOf {
            if (lyrics.isEmpty()) -1
            else lyrics.indexOfLast { it.timeMs <= positionState.value + 200L }.coerceAtLeast(0)
        }
    }

    val lyricsListState = rememberLazyListState()
    LaunchedEffect(activeLyricIndex, lyricsMode) {
        if (lyricsMode && activeLyricIndex >= 0) {
            lyricsListState.animateScrollToItem((activeLyricIndex - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 心动独立页自身渲染深色氛围底，确保无论全局浅色还是深色主题都呈现纯净网易云沉浸感
        if (isHeartTabPage) {
            FluidMeshBackground(
                fluidColors = fluidColors,
                scrimColor = Color(0x6608090F),
                baseBackground = Color(0xFF0A0C12),
                blobAlpha = 0.85f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    start = 24.dp,
                    end = 24.dp,
                    top = 10.dp,
                    bottom = if (isHeartTabPage) 92.dp else 18.dp
                )
        ) {
            // 1. 顶部栏
            if (isHeartTabPage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HeartSubMode.entries.forEach { mode ->
                            val selected = playerState.heartSubMode == mode
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable {
                                    playerController.startInfiniteHeartStream(subMode = mode, forceRefresh = true)
                                }
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.55f),
                                    fontSize = 16.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 20.dp else 0.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .liquidGlass(externalBackdrop, CircleShape, Color(0x28FFFFFF), 16f, 16f, 32f)
                            .clip(CircleShape)
                            .clickable {
                                playerController.startInfiniteHeartStream(
                                    subMode = playerState.heartSubMode,
                                    forceRefresh = true
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "换一批",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .liquidGlass(externalBackdrop, CircleShape, Color(0x28FFFFFF), 16f, 16f, 32f)
                            .clip(CircleShape)
                            .clickable(onClick = onCollapse),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "收起", tint = Color.White, modifier = Modifier.size(23.dp))
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = playerState.sourceLabel,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (lyricsMode) "点击返回封面" else "点击封面看歌词",
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 10.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .liquidGlass(externalBackdrop, CircleShape, Color(0x28FFFFFF), 16f, 16f, 32f)
                            .clip(CircleShape)
                            .clickable { activeModal = PlayerSheetModal.SIMILAR },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, "相似歌曲", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // 2. 中央旋转圆形封面 / 沉浸双语歌词
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (track == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (playerState.isLoadingHeartStream) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                            Text("正在为你匹配心动曲目…", color = Color.White.copy(0.75f), fontSize = 13.5.sp)
                        } else {
                            Text("点击下方按钮开启心动无限推歌", color = Color.White.copy(0.72f), fontSize = 14.sp)
                            Text(
                                text = "开始推歌",
                                color = Color.Black,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable {
                                        playerController.startInfiniteHeartStream(playerState.heartSubMode, true)
                                    }
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                            )
                        }
                    }
                } else if (!lyricsMode) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        SpinningVinylCover(
                            coverUrl = track.coverUrl,
                            title = track.title,
                            isPlaying = playerState.isPlaying,
                            size = if (isHeartTabPage) 248.dp else 264.dp,
                            onClick = { lyricsMode = true }
                        )
                        Spacer(Modifier.height(22.dp))
                        val previewLine = playerState.lyrics.getOrNull(activeLyricIndex)?.text.orEmpty()
                        if (previewLine.isNotBlank()) {
                            Text(
                                text = previewLine,
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { lyricsMode = true }
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { lyricsMode = false }
                                .padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = track.coverUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(42.dp).clip(CircleShape)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = Color.White.copy(0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "译",
                                color = if (showTranslation) Color.Black else Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (showTranslation) Color.White else Color.White.copy(0.18f))
                                    .clickable { scope.launch { preferences.setShowLyricTranslation(!showTranslation) } }
                                    .padding(horizontal = 11.dp, vertical = 4.dp)
                            )
                        }

                        if (playerState.lyrics.isEmpty()) {
                            Box(Modifier.fillMaxSize().clickable { lyricsMode = false }, contentAlignment = Alignment.Center) {
                                Text("纯音乐或暂无歌词（点击返回封面）", color = Color.White.copy(0.6f), fontSize = 14.sp)
                            }
                        } else {
                            LazyColumn(
                                state = lyricsListState,
                                contentPadding = PaddingValues(vertical = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(playerState.lyrics) { idx, line ->
                                    val isActive = idx == activeLyricIndex
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { playerController.seekTo(line.timeMs) }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = line.text,
                                            color = if (isActive) Color.White else Color.White.copy(0.42f),
                                            fontSize = if (isActive) 22.sp else 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 29.sp
                                        )
                                        if (showTranslation && !line.translation.isNullOrBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = line.translation,
                                                color = if (isActive) Color.White.copy(0.84f) else Color.White.copy(0.34f),
                                                fontSize = 13.5.sp,
                                                lineHeight = 19.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. 网易云经典信息行：歌名/VIP/歌手 | 缺口红心(收藏数) + 缺口评论(评论数) + 更多 ⋮
            if (track != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (track.isVipOnly || playerState.isTrial) {
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = if (playerState.isTrial) "试听" else "VIP",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White.copy(alpha = 0.16f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        EmbeddedHeartCountIcon(
                            liked = isLiked,
                            countText = playerState.redCountLabel,
                            onClick = onToggleLike
                        )
                        EmbeddedCommentCountIcon(
                            countText = playerState.commentCountLabel,
                            onClick = { activeModal = PlayerSheetModal.COMMENTS }
                        )
                        IconButton(
                            onClick = { activeModal = PlayerSheetModal.MORE },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多",
                                tint = Color(0xFFE4E4EC),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 4. 极细精致进度条 + 中间音质切换（独立组件收集进度，避免整屏重组）
                PlayerProgressSection(
                    positionFlow = playerController.positionMs,
                    durationMs = playerState.durationMs,
                    qualityLabel = audioQuality.label,
                    onSeek = { playerController.seekTo(it) },
                    onQualityClick = { activeModal = PlayerSheetModal.QUALITY }
                )

                Spacer(Modifier.height(14.dp))

                // 5. 大圆角柔和五键主控（方案 A：最右侧统一为播放队列）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isHeartTabPage) {
                        IconButton(onClick = { playerController.dislikeCurrentAndNext() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "不喜欢并跳过",
                                tint = Color.White.copy(0.62f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        IconButton(onClick = { playerController.cyclePlayMode() }) {
                            val modeIcon = when (playerState.playMode) {
                                PlayMode.LOOP -> Icons.Rounded.Repeat
                                PlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                                PlayMode.REPEAT_ONE -> Icons.Rounded.RepeatOne
                                PlayMode.HEART -> Icons.Rounded.Favorite
                            }
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = "播放模式",
                                tint = Color.White.copy(0.8f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    IconButton(onClick = { playerController.playPrev() }, modifier = Modifier.size(52.dp)) {
                        RoundedSkipPreviousIcon(tint = Color.White, size = 32.dp)
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable { playerController.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (playerState.isBuffering) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        } else if (playerState.isPlaying) {
                            RoundedPauseIcon(tint = Color.White, size = 44.dp)
                        } else {
                            RoundedPlayIcon(tint = Color.White, size = 44.dp)
                        }
                    }

                    IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(52.dp)) {
                        RoundedSkipNextIcon(tint = Color.White, size = 32.dp)
                    }

                    IconButton(onClick = { activeModal = PlayerSheetModal.QUEUE }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "播放队列",
                            tint = Color.White.copy(0.82f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }

    // 底部弹窗体系
    if (activeModal != PlayerSheetModal.NONE && track != null) {
        ModalBottomSheet(
            onDismissRequest = { activeModal = PlayerSheetModal.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xF2141722),
            contentColor = Color.White
        ) {
            when (activeModal) {
                PlayerSheetModal.MORE -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("${track.title} · ${track.artist}", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        MoreSheetTile("✦ 相似歌曲接力", Modifier.weight(1f)) {
                            activeModal = PlayerSheetModal.SIMILAR
                        }
                        MoreSheetTile(
                            when {
                                isDownloading -> "下载中…"
                                isDownloaded -> "✓ 已离线保存"
                                else -> "↓ 离线下载 (${audioQuality.label})"
                            },
                            Modifier.weight(1f)
                        ) {
                            if (isDownloaded) {
                                playerController.emitToast("该曲目已离线保存")
                            } else {
                                scope.launch {
                                    val res = repository.downloadTrack(track, audioQuality)
                                    playerController.emitToast(
                                        if (res.isSuccess) "已离线保存「${track.title}」" else (res.exceptionOrNull()?.message ?: "下载失败")
                                    )
                                }
                            }
                            activeModal = PlayerSheetModal.NONE
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        MoreSheetTile("♫ 切换音质 (${audioQuality.label})", Modifier.weight(1f)) {
                            activeModal = PlayerSheetModal.QUALITY
                        }
                        MoreSheetTile(if (lyricsMode) "切换为唱片封面" else "切换为双语歌词", Modifier.weight(1f)) {
                            lyricsMode = !lyricsMode
                            activeModal = PlayerSheetModal.NONE
                        }
                    }
                }

                PlayerSheetModal.SIMILAR -> SimilarSongsSheetContent(
                    baseTrack = track,
                    repository = repository,
                    onPlaySingle = { t ->
                        playerController.playSingleTrack(t, "相似歌曲 · ${track.title}")
                        activeModal = PlayerSheetModal.NONE
                    },
                    onEnqueueNext = { t -> playerController.enqueueNext(t) },
                    onRelayAll = { sims ->
                        playerController.playSimilarRelay(track, sims)
                        activeModal = PlayerSheetModal.NONE
                    }
                )

                PlayerSheetModal.COMMENTS -> CommentsSheetContent(
                    track = track,
                    repository = repository
                )

                PlayerSheetModal.QUEUE -> QueueSheetContent(
                    playerState = playerState,
                    onPlayIndex = { idx -> playerController.playAtIndex(idx) },
                    onCycleMode = { playerController.cyclePlayMode() }
                )

                PlayerSheetModal.QUALITY -> QualitySheetContent(
                    current = audioQuality,
                    onSelect = { q ->
                        scope.launch { preferences.setAudioQuality(q) }
                        playerController.reloadCurrentForQuality(q)
                        playerController.emitToast("已切换为：${q.label}")
                        activeModal = PlayerSheetModal.NONE
                    }
                )

                PlayerSheetModal.NONE -> Unit
            }
        }
    }
}

@Composable
private fun MoreSheetTile(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SimilarSongsSheetContent(
    baseTrack: Track,
    repository: MusicRepository,
    onPlaySingle: (Track) -> Unit,
    onEnqueueNext: (Track) -> Unit,
    onRelayAll: (List<Track>) -> Unit
) {
    var sims by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(baseTrack.id) {
        loading = true
        sims = repository.getSimilarSongs(baseTrack.id)
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("相似歌曲推荐", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("基于「${baseTrack.title}」由网易云匹配", color = Color.White.copy(0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (sims.isNotEmpty()) {
                Text(
                    text = "一键接力播放",
                    color = Color.Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { onRelayAll(sims) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        if (loading) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
        } else if (sims.isEmpty()) {
            Text("暂无相似歌曲推荐", color = Color.White.copy(0.6f), modifier = Modifier.padding(vertical = 24.dp))
        } else {
            LazyColumn(
                modifier = Modifier.height(340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(sims) { _, s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .clickable { onPlaySingle(s) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = s.coverUrl,
                            contentDescription = s.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, color = Color.White.copy(0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = "+ 下一首",
                            color = Color.White,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable { onEnqueueNext(s) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentsSheetContent(track: Track, repository: MusicRepository) {
    var comments by remember { mutableStateOf<List<SongComment>>(emptyList()) }
    var total by remember { mutableStateOf(0L) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(track.id) {
        loading = true
        val (list, count) = repository.getSongComments(track.id)
        comments = list
        total = count
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("网易云热评 · $total 条", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (loading) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.height(380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(comments) { _, c ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.userName, color = Color.White.copy(0.92f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                if (c.isHot) {
                                    Spacer(Modifier.width(6.dp))
                                    Text("热评", color = Color(0xFFFA3240), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text("♥ ${c.likedCount}", color = Color.White.copy(0.55f), fontSize = 11.sp)
                        }
                        Text(c.content, color = Color.White.copy(0.88f), fontSize = 13.sp, lineHeight = 19.sp)
                        if (c.timeStr.isNotBlank()) {
                            Text(c.timeStr, color = Color.White.copy(0.42f), fontSize = 10.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueSheetContent(
    playerState: PlayerUiState,
    onPlayIndex: (Int) -> Unit,
    onCycleMode: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("播放队列 (${playerState.queue.size})", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "模式：${playerState.playMode.label}",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable(onClick = onCycleMode)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(playerState.queue) { idx, t ->
                val active = idx == playerState.currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) Color.White.copy(alpha = 0.15f) else Color.Transparent)
                        .clickable { onPlayIndex(idx) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${t.title} - ${t.artist}",
                        color = if (active) Color(0xFF38BDF8) else Color.White.copy(0.88f),
                        fontSize = 13.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (active) Text("播放中", color = Color(0xFF38BDF8), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun QualitySheetContent(
    current: AudioQuality,
    onSelect: (AudioQuality) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("选择播放音质", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        AudioQuality.entries.forEach { q ->
            val selected = q == current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                    .clickable { onSelect(q) }
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(q.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(q.desc, color = Color.White.copy(0.6f), fontSize = 12.sp)
                }
                if (selected) Text("✓", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * 独立进度条与时间展示区：只在此小组件内收集高频变化的播放进度，避免触发整个播放页重组。
 */
@Composable
private fun PlayerProgressSection(
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    qualityLabel: String,
    onSeek: (Long) -> Unit,
    onQualityClick: () -> Unit
) {
    val positionMs by positionFlow.collectAsState()
    val duration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    ThinNeteaseProgressBar(
        progress = progress,
        onSeekFraction = { frac -> onSeek((frac * duration).toLong()) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(formatDurationMs(positionMs), color = Color.White.copy(0.55f), fontSize = 11.sp)
        Text(
            text = "${qualityLabel}音质 · 点击切换",
            color = Color.White.copy(0.65f),
            fontSize = 11.5.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onQualityClick)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
        Text(formatDurationMs(duration), color = Color.White.copy(0.55f), fontSize = 11.sp)
    }
}
