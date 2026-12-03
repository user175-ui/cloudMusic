package com.cloudpulse.music.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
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
import com.cloudpulse.music.player.PlayerController
import com.cloudpulse.music.player.PlayerUiState
import com.cloudpulse.music.ui.components.FluidMeshBackground
import com.cloudpulse.music.ui.components.formatDurationMs
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.theme.FluidColors
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

private enum class PlayerSheetModal { NONE, SIMILAR, COMMENTS, QUEUE, QUALITY }

@OptIn(ExperimentalMaterial3Api::class)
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
    val track = playerState.currentTrack ?: return
    val scope = rememberCoroutineScope()
    var lyricsMode by remember { mutableStateOf(false) }
    var activeModal by remember { mutableStateOf(PlayerSheetModal.NONE) }

    val playerBackdrop = rememberLayerBackdrop {
        drawRect(Color(0xFF0A0C12))
        drawContent()
    }

    val coverScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1f else 0.87f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "coverScale"
    )

    val activeLyricIndex = remember(playerState.positionMs, playerState.lyrics) {
        if (playerState.lyrics.isEmpty()) -1
        else playerState.lyrics.indexOfLast { it.timeMs <= playerState.positionMs + 200L }.coerceAtLeast(0)
    }

    val lyricsListState = rememberLazyListState()
    LaunchedEffect(activeLyricIndex, lyricsMode) {
        if (lyricsMode && activeLyricIndex >= 0) {
            lyricsListState.animateScrollToItem((activeLyricIndex - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 播放页背景层（注册为 Liquid Glass 采样源）
        Box(
            modifier = Modifier
                .layerBackdrop(playerBackdrop)
                .fillMaxSize()
        ) {
            FluidMeshBackground(
                fluidColors = fluidColors,
                scrimColor = Color(0x5C07080D),
                baseBackground = Color(0xFF0A0C12),
                blobAlpha = 0.85f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            // 顶部 Liquid Glass 胶囊栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .liquidGlass(playerBackdrop, CircleShape, Color(0x28FFFFFF), 18f, 18f, 36f)
                        .clip(CircleShape)
                        .clickable(onClick = onCollapse),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "收起", tint = Color.White, modifier = Modifier.size(24.dp))
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = playerState.sourceLabel,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            Modifier
                                .width(if (!lyricsMode) 20.dp else 6.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(if (!lyricsMode) Color.White else Color.White.copy(0.35f))
                        )
                        Box(
                            Modifier
                                .width(if (lyricsMode) 20.dp else 6.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(if (lyricsMode) Color.White else Color.White.copy(0.35f))
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .liquidGlass(playerBackdrop, CircleShape, Color(0x28FFFFFF), 18f, 16f, 32f)
                        .clip(CircleShape)
                        .clickable { activeModal = PlayerSheetModal.QUALITY }
                        .padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Text(audioQuality.label, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // 中央主视图 / 沉浸双语歌词视图
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (!lyricsMode) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .aspectRatio(1f)
                                .align(Alignment.CenterHorizontally)
                                .graphicsLayer {
                                    scaleX = coverScale
                                    scaleY = coverScale
                                }
                                .clip(RoundedCornerShape(30.dp))
                                .clickable { lyricsMode = true }
                        ) {
                            AsyncImage(
                                model = track.coverUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(Modifier.height(28.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = track.title,
                                        color = Color.White,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (playerState.isTrial) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "VIP试听",
                                            color = Color(0xFFFDE68A),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0x40F59E0B))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${track.artist} · ${track.album}",
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .liquidGlass(playerBackdrop, CircleShape, Color(0x28FFFFFF), 18f, 16f, 34f)
                                    .clip(CircleShape)
                                    .clickable(onClick = onToggleLike),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "红心",
                                    tint = if (isLiked) Color(0xFFFB7185) else Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // 单行歌词预览液态玻璃条
                        val previewLine = playerState.lyrics.getOrNull(activeLyricIndex)?.text ?: "点击进入沉浸式双语歌词"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidGlass(playerBackdrop, RoundedCornerShape(18.dp), Color(0x20FFFFFF), 18f, 16f, 32f)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { lyricsMode = true }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = previewLine,
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("歌词 ›", color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp)
                        }
                    }
                } else {
                    // 沉浸双语歌词态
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
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "译",
                                color = if (showTranslation) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (showTranslation) Color.White else Color.White.copy(alpha = 0.18f))
                                    .clickable { scope.launch { preferences.setShowLyricTranslation(!showTranslation) } }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }

                        if (playerState.lyrics.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("纯音乐或暂无歌词", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                            }
                        } else {
                            LazyColumn(
                                state = lyricsListState,
                                contentPadding = PaddingValues(vertical = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(22.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(playerState.lyrics) { idx, line ->
                                    val isActive = idx == activeLyricIndex
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { playerController.seekTo(line.timeMs) }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = line.text,
                                            color = if (isActive) Color.White else Color.White.copy(alpha = 0.42f),
                                            fontSize = if (isActive) 23.sp else 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 30.sp
                                        )
                                        if (showTranslation && !line.translation.isNullOrBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = line.translation,
                                                color = if (isActive) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.34f),
                                                fontSize = 14.sp,
                                                lineHeight = 20.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 进度条
            val duration = playerState.durationMs.coerceAtLeast(1L)
            val progress = (playerState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            Slider(
                value = progress,
                onValueChange = { frac -> playerController.seekTo((frac * duration).toLong()) },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatDurationMs(playerState.positionMs), color = Color.White.copy(0.65f), fontSize = 11.5.sp)
                Text(playerState.playMode.label, color = Color.White.copy(0.55f), fontSize = 11.5.sp)
                Text(formatDurationMs(duration), color = Color.White.copy(0.65f), fontSize = 11.5.sp)
            }

            Spacer(Modifier.height(10.dp))

            // 苹果式轻盈浮光中央播控
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                        tint = if (playerState.playMode == PlayMode.HEART) Color(0xFFFB7185) else Color.White.copy(0.85f),
                        modifier = Modifier.size(23.dp)
                    )
                }
                IconButton(onClick = { playerController.playPrev() }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "上一首", tint = Color.White, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { playerController.togglePlayPause() }, modifier = Modifier.size(64.dp)) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "播放/暂停",
                            tint = Color.White,
                            modifier = Modifier.size(46.dp)
                        )
                    }
                }
                IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipNext, "下一首", tint = Color.White, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { activeModal = PlayerSheetModal.QUEUE }) {
                    Icon(Icons.Rounded.QueueMusic, "播放队列", tint = Color.White.copy(0.85f), modifier = Modifier.size(24.dp))
                }
            }

            Spacer(Modifier.height(14.dp))

            // 底部统一 Liquid Glass 功能胶囊坞（歌词 / 相似歌曲 / 热评 / 下载）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(playerBackdrop, RoundedCornerShape(28.dp), Color(0x24FFFFFF), 20f, 22f, 44f)
                    .clip(RoundedCornerShape(28.dp))
                    .padding(6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                PlayerDockAction(Icons.Rounded.FormatAlignLeft, "歌词", Modifier.weight(1f)) {
                    lyricsMode = !lyricsMode
                }
                PlayerDockAction(Icons.Rounded.AutoAwesome, "相似歌曲", Modifier.weight(1f)) {
                    activeModal = PlayerSheetModal.SIMILAR
                }
                PlayerDockAction(Icons.Rounded.ChatBubbleOutline, "热评", Modifier.weight(1f)) {
                    activeModal = PlayerSheetModal.COMMENTS
                }
                PlayerDockAction(
                    icon = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                    label = when {
                        isDownloading -> "下载中…"
                        isDownloaded -> "已离线"
                        else -> "下载"
                    },
                    modifier = Modifier.weight(1f)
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
                }
            }
        }
    }

    // 底部弹窗（相似歌曲 / 网易云热评 / 播放队列 / 音质切换）
    if (activeModal != PlayerSheetModal.NONE) {
        ModalBottomSheet(
            onDismissRequest = { activeModal = PlayerSheetModal.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xF2141722),
            contentColor = Color.White
        ) {
            when (activeModal) {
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
private fun PlayerDockAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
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
                                    Text("热评", color = Color(0xFFFB7185), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
