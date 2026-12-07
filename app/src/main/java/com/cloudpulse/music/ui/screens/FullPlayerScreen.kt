package com.cloudpulse.music.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.player.EqualizerAudioProcessor
import com.cloudpulse.music.player.HeartSubMode
import com.cloudpulse.music.player.PlayerController
import com.cloudpulse.music.player.PlayerUiState
import com.cloudpulse.music.player.SleepTimerState
import com.cloudpulse.music.ui.components.AppleMusicLyricList
import com.cloudpulse.music.ui.components.ConnectedEqualizerPanel
import com.cloudpulse.music.ui.components.EmbeddedCommentCountIcon
import com.cloudpulse.music.ui.components.EmbeddedHeartCountIcon
import com.cloudpulse.music.ui.components.EqualizerPanelColors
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
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private enum class PlayerSheetModal { NONE, SIMILAR, COMMENTS, QUEUE, QUALITY, EQUALIZER, SLEEP_TIMER, MORE }

private data class PlayerSurfacePalette(
    val isDark: Boolean,
    val fg: Color,
    val fgSecondary: Color,
    val fgMuted: Color,
    val iconTint: Color,
    val glassTint: Color,
    val pillBg: Color,
    val ringColor: Color,
    val primaryBtnBg: Color,
    val primaryBtnFg: Color,
    val sheetBg: Color,
    val sheetTileBg: Color,
    val sheetCardBg: Color,
    val accentCyan: Color
)

/**
 * 「心动」独立整页（导航栏第一个 Tab）：
 * 无限往下推歌（心动模式 + 私人漫游双流），与全屏播放页共用 100% 统一的网易云黄金模板。
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun HeartTabScreen(
    backdrop: Backdrop,
    playerState: PlayerUiState,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    equalizerConfig: EqualizerConfig,
    likedIds: Set<Long>,
    downloadedIds: Set<Long>,
    downloadingIds: Set<Long>,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    equalizerProcessor: EqualizerAudioProcessor,
    isVisible: Boolean = true,
    onToggleLike: (Long) -> Unit,
    onOpenTrackArtist: (Track) -> Unit = {},
    onCollectToPlaylist: (Track) -> Unit = {}
) {
    // 不在切回心动 Tab 时强行打断正在播放的普通歌单；首次启动自动播由 CloudPulseRoot 在登录态就绪后统一触发
    UnifiedNeteasePlayerView(
        isHeartTabPage = true,
        isVisible = isVisible,
        externalBackdrop = backdrop,
        playerState = playerState,
        audioQuality = audioQuality,
        showTranslation = showTranslation,
        equalizerConfig = equalizerConfig,
        isLiked = playerState.currentTrack?.let { likedIds.contains(it.id) } ?: false,
        isDownloaded = playerState.currentTrack?.let { downloadedIds.contains(it.id) } ?: false,
        isDownloading = playerState.currentTrack?.let { downloadingIds.contains(it.id) } ?: false,
        repository = repository,
        preferences = preferences,
        playerController = playerController,
        equalizerProcessor = equalizerProcessor,
        onCollapse = {},
        onToggleLike = { playerState.currentTrack?.let { onToggleLike(it.id) } },
        onOpenTrackArtist = onOpenTrackArtist,
        onCollectToPlaylist = onCollectToPlaylist
    )
}

/**
 * 全屏沉浸播放页（点击迷你播放条展开）：与心动页 100% 视觉模板统一。
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun FullPlayerScreen(
    playerState: PlayerUiState,
    fluidColorsProvider: () -> FluidColors,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    equalizerConfig: EqualizerConfig,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    equalizerProcessor: EqualizerAudioProcessor,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenTrackArtist: (Track) -> Unit = {},
    onCollectToPlaylist: (Track) -> Unit = {}
) {
    val playerBackdrop = rememberLayerBackdrop {
        drawRect(Color(0xFF0A0C12))
        drawContent()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 彻底拦截全屏播放页空白处的点击，防止穿透到底层发现页/歌单列表导致误切歌
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        Box(
            modifier = Modifier
                .layerBackdrop(playerBackdrop)
                .fillMaxSize()
        ) {
            FluidMeshBackground(
                fluidColorsProvider = fluidColorsProvider,
                scrimColor = Color(0x6608090F),
                baseBackground = Color(0xFF0A0C12),
                blobAlpha = 0.85f
            )
        }

        UnifiedNeteasePlayerView(
            isHeartTabPage = false,
            isVisible = true,
            externalBackdrop = playerBackdrop,
            playerState = playerState,
            audioQuality = audioQuality,
            showTranslation = showTranslation,
            equalizerConfig = equalizerConfig,
            isLiked = isLiked,
            isDownloaded = isDownloaded,
            isDownloading = isDownloading,
            repository = repository,
            preferences = preferences,
            playerController = playerController,
            equalizerProcessor = equalizerProcessor,
            onCollapse = onCollapse,
            onToggleLike = onToggleLike,
            onOpenTrackArtist = onOpenTrackArtist,
            onCollectToPlaylist = onCollectToPlaylist
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun UnifiedNeteasePlayerView(
    isHeartTabPage: Boolean,
    isVisible: Boolean,
    externalBackdrop: Backdrop,
    playerState: PlayerUiState,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    equalizerConfig: EqualizerConfig,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    equalizerProcessor: EqualizerAudioProcessor,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenTrackArtist: (Track) -> Unit,
    onCollectToPlaylist: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val isDarkSurface = !isHeartTabPage || colors.isDark
    val palette = if (isDarkSurface) {
        PlayerSurfacePalette(
            isDark = true,
            fg = Color.White,
            fgSecondary = Color.White.copy(alpha = 0.65f),
            fgMuted = Color.White.copy(alpha = 0.50f),
            iconTint = Color(0xFFE4E4EC),
            glassTint = Color(0x28FFFFFF),
            pillBg = Color.White.copy(alpha = 0.16f),
            ringColor = Color.White.copy(alpha = 0.12f),
            primaryBtnBg = Color.White,
            primaryBtnFg = Color.Black,
            sheetBg = Color(0xF2141722),
            sheetTileBg = Color.White.copy(alpha = 0.10f),
            sheetCardBg = Color.White.copy(alpha = 0.07f),
            accentCyan = Color(0xFF38BDF8)
        )
    } else {
        PlayerSurfacePalette(
            isDark = false,
            fg = colors.fg,
            fgSecondary = colors.fgSecondary,
            fgMuted = colors.fgMuted,
            iconTint = colors.fg,
            glassTint = colors.glassSurfaceTint,
            pillBg = colors.fg.copy(alpha = 0.10f),
            ringColor = colors.fg.copy(alpha = 0.14f),
            primaryBtnBg = colors.primaryBtnBg,
            primaryBtnFg = colors.primaryBtnFg,
            sheetBg = Color(0xF5F5F7FC),
            sheetTileBg = colors.fg.copy(alpha = 0.07f),
            sheetCardBg = colors.fg.copy(alpha = 0.05f),
            accentCyan = Color(0xFF0284C7)
        )
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 彻底拦截全屏播放页空白处的点击，防止穿透到底层发现页/歌单列表导致误切歌
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        // 心动页直接复用 CloudPulseRoot 的全局专辑封面流体背景与 bgBackdrop，
        // 确保四个主模块背景完全一致且液态玻璃按钮采样精准不泛白。

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    top = 10.dp,
                    bottom = if (isHeartTabPage) 68.dp else 18.dp
                )
        ) {
            // 1. 顶部栏
            if (isHeartTabPage) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HeartSubMode.entries.forEach { mode ->
                            val selected = playerState.isInfiniteHeartStream && playerState.heartSubMode == mode
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable {
                                    playerController.startInfiniteHeartStream(subMode = mode, forceRefresh = true)
                                }
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) palette.fg else palette.fgMuted,
                                    fontSize = 16.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 20.dp else 0.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(palette.fg)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .liquidGlass(externalBackdrop, CircleShape, palette.glassTint, 16f, 16f, 32f)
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
                            tint = palette.fg,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .liquidGlass(externalBackdrop, CircleShape, palette.glassTint, 16f, 16f, 32f)
                            .clip(CircleShape)
                            .clickable(onClick = onCollapse),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "收起", tint = palette.fg, modifier = Modifier.size(23.dp))
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { if (track != null) lyricsMode = !lyricsMode }
                            )
                    ) {
                        Text(
                            text = playerState.sourceLabel,
                            color = palette.fg.copy(alpha = 0.85f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (lyricsMode) "点击返回封面" else "点击封面看歌词",
                            color = palette.fgMuted,
                            fontSize = 10.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .liquidGlass(externalBackdrop, CircleShape, palette.glassTint, 16f, 16f, 32f)
                            .clip(CircleShape)
                            .clickable { activeModal = PlayerSheetModal.SIMILAR },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, "相似歌曲", tint = palette.fg, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // 2. 中央旋转圆形封面 / 沉浸双语歌词（点赞与评论所在行往上的全宽区域，点任意空白/封面均可淡出切换）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (track != null && !lyricsMode) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { lyricsMode = true }
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (track == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (playerState.isLoadingHeartStream) {
                            CircularProgressIndicator(color = palette.fg, strokeWidth = 2.5.dp)
                            Text("正在为你匹配心动曲目…", color = palette.fgSecondary, fontSize = 13.5.sp)
                        } else {
                            Text("点击下方按钮开启心动无限推歌", color = palette.fgSecondary, fontSize = 14.sp)
                            Text(
                                text = "开始推歌",
                                color = palette.primaryBtnFg,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.primaryBtnBg)
                                    .clickable {
                                        playerController.startInfiniteHeartStream(playerState.heartSubMode, true)
                                    }
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = lyricsMode,
                        transitionSpec = {
                            if (targetState) {
                                // 封面淡出微缩 → 歌词柔和淡入
                                fadeIn(animationSpec = tween(durationMillis = 280, delayMillis = 60)) togetherWith
                                    (fadeOut(animationSpec = tween(durationMillis = 240)) +
                                        scaleOut(targetScale = 0.94f, animationSpec = tween(durationMillis = 240)))
                            } else {
                                // 歌词柔和淡出 → 封面淡入展开
                                (fadeIn(animationSpec = tween(durationMillis = 280, delayMillis = 40)) +
                                    scaleIn(initialScale = 0.94f, animationSpec = tween(durationMillis = 280))) togetherWith
                                    fadeOut(animationSpec = tween(durationMillis = 220))
                            }
                        },
                        label = "coverLyricsFade",
                        modifier = Modifier.fillMaxSize()
                    ) { showLyrics ->
                        if (!showLyrics) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                SpinningVinylCover(
                                    coverUrl = track.coverUrl,
                                    title = track.title,
                                    isPlaying = playerState.isPlaying && isVisible,
                                    size = if (isHeartTabPage) 248.dp else 264.dp,
                                    ringColor = palette.ringColor,
                                    onClick = { lyricsMode = true },
                                    onSwipePrev = { playerController.playPrev() },
                                    onSwipeNext = { playerController.playNext() }
                                )
                                Spacer(Modifier.height(22.dp))
                                val previewLine = playerState.lyrics.getOrNull(activeLyricIndex)?.text.orEmpty()
                                if (previewLine.isNotBlank()) {
                                    Text(
                                        text = previewLine,
                                        color = palette.fgSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = 12.dp, bottom = 20.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { lyricsMode = false }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { lyricsMode = false }
                                        )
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
                                        Text(track.title, color = palette.fg, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(track.artist, color = palette.fgSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        text = "译",
                                        color = if (showTranslation) palette.primaryBtnFg else palette.fg,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (showTranslation) palette.primaryBtnBg else palette.pillBg)
                                            .clickable { scope.launch { preferences.setShowLyricTranslation(!showTranslation) } }
                                            .padding(horizontal = 11.dp, vertical = 4.dp)
                                    )
                                }

                                if (playerState.lyrics.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { lyricsMode = false }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("纯音乐或暂无歌词（点击返回封面）", color = palette.fgSecondary, fontSize = 14.sp)
                                    }
                                } else {
                                    AppleMusicLyricList(
                                        lyrics = playerState.lyrics,
                                        activeLyricIndex = activeLyricIndex,
                                        positionFlow = playerController.positionMs,
                                        isPlaying = playerState.isPlaying,
                                        isVisible = isVisible && lyricsMode,
                                        showTranslation = showTranslation,
                                        fgColor = palette.fg,
                                        isDarkSurface = palette.isDark,
                                        onSeek = { playerController.seekTo(it) },
                                        onTapBlank = { lyricsMode = false },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 网易云经典信息行 + 进度条 + 五键主控
            if (track != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track.title,
                                color = palette.fg,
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
                                    color = palette.fg.copy(alpha = 0.85f),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(palette.pillBg)
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onOpenTrackArtist(track) }
                                )
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = track.artist,
                                color = palette.fgSecondary,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("›", color = palette.fgMuted, fontSize = 14.sp)
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        EmbeddedHeartCountIcon(
                            liked = isLiked,
                            countText = playerState.redCountLabel,
                            tint = palette.iconTint,
                            onClick = onToggleLike
                        )
                        EmbeddedCommentCountIcon(
                            countText = playerState.commentCountLabel,
                            tint = palette.iconTint,
                            onClick = { activeModal = PlayerSheetModal.COMMENTS }
                        )
                        IconButton(
                            onClick = { activeModal = PlayerSheetModal.MORE },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多",
                                tint = palette.iconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 4. 极细精致进度条 + 中间音质/均衡器切换（独立组件收集进度，避免整屏重组）
                PlayerProgressSection(
                    positionFlow = playerController.positionMs,
                    durationMs = playerState.durationMs,
                    qualityLabel = audioQuality.label,
                    equalizerConfig = equalizerConfig,
                    fgColor = palette.fg,
                    accentColor = palette.accentCyan,
                    onSeek = { playerController.seekTo(it) },
                    onQualityClick = { activeModal = PlayerSheetModal.QUALITY },
                    onEqualizerClick = { activeModal = PlayerSheetModal.EQUALIZER }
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
                                tint = palette.fgSecondary,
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
                                tint = palette.fg.copy(alpha = 0.8f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    IconButton(onClick = { playerController.playPrev() }, modifier = Modifier.size(52.dp)) {
                        RoundedSkipPreviousIcon(tint = palette.fg, size = 32.dp)
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable { playerController.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (playerState.isBuffering) {
                            CircularProgressIndicator(color = palette.fg, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        } else if (playerState.isPlaying) {
                            RoundedPauseIcon(tint = palette.fg, size = 44.dp)
                        } else {
                            RoundedPlayIcon(tint = palette.fg, size = 44.dp)
                        }
                    }

                    IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(52.dp)) {
                        RoundedSkipNextIcon(tint = palette.fg, size = 32.dp)
                    }

                    IconButton(onClick = { activeModal = PlayerSheetModal.QUEUE }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "播放队列",
                            tint = palette.fg.copy(alpha = 0.82f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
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
            containerColor = palette.sheetBg,
            contentColor = palette.fg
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
                        MoreSheetTile("✦ 相似歌曲接力", palette, Modifier.weight(1f)) {
                            activeModal = PlayerSheetModal.SIMILAR
                        }
                        MoreSheetTile(
                            when {
                                isDownloading -> "下载中…"
                                isDownloaded -> "✓ 已离线保存"
                                else -> "↓ 离线下载 (${audioQuality.label})"
                            },
                            palette,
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
                        MoreSheetTile("♫ 切换音质 (${audioQuality.label})", palette, Modifier.weight(1f)) {
                            activeModal = PlayerSheetModal.QUALITY
                        }
                        MoreSheetTile(if (lyricsMode) "切换为唱片封面" else "切换为双语歌词", palette, Modifier.weight(1f)) {
                            lyricsMode = !lyricsMode
                            activeModal = PlayerSheetModal.NONE
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        MoreSheetTile("＋ 收藏到歌单", palette, Modifier.weight(1f)) {
                            activeModal = PlayerSheetModal.NONE
                            onCollectToPlaylist(track)
                        }
                        MoreSheetTile("查看歌手", palette, Modifier.weight(1f)) {
                            activeModal = PlayerSheetModal.NONE
                            onOpenTrackArtist(track)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        MoreSheetTile(
                            label = if (equalizerConfig.enabled) {
                                "🎛 均衡器 (${equalizerConfig.preset.label})"
                            } else {
                                "🎛 均衡器 (已关闭)"
                            },
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        ) {
                            activeModal = PlayerSheetModal.EQUALIZER
                        }
                        MoreSheetTile(
                            label = if (playerState.sleepTimer.isActive) {
                                "⏱ 定时 (${playerState.sleepTimer.shortLabel})"
                            } else {
                                "⏱ 定时关闭"
                            },
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        ) {
                            activeModal = PlayerSheetModal.SLEEP_TIMER
                        }
                    }
                }

                PlayerSheetModal.SIMILAR -> SimilarSongsSheetContent(
                    baseTrack = track,
                    repository = repository,
                    palette = palette,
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
                    repository = repository,
                    palette = palette
                )

                PlayerSheetModal.QUEUE -> QueueSheetContent(
                    playerState = playerState,
                    palette = palette,
                    onPlayIndex = { idx -> playerController.playAtIndex(idx) },
                    onCycleMode = { playerController.cyclePlayMode() }
                )

                PlayerSheetModal.QUALITY -> QualitySheetContent(
                    current = audioQuality,
                    palette = palette,
                    onSelect = { q ->
                        scope.launch { preferences.setAudioQuality(q) }
                        playerController.reloadCurrentForQuality(q)
                        playerController.emitToast("已切换为：${q.label}")
                        activeModal = PlayerSheetModal.NONE
                    }
                )

                PlayerSheetModal.EQUALIZER -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    ConnectedEqualizerPanel(
                        config = equalizerConfig,
                        colors = EqualizerPanelColors(
                            fg = palette.fg,
                            fgSecondary = palette.fgSecondary,
                            fgMuted = palette.fgMuted,
                            cardBg = palette.sheetCardBg,
                            pillBg = palette.pillBg,
                            activeBg = palette.primaryBtnBg,
                            activeFg = palette.primaryBtnFg,
                            accent = palette.accentCyan,
                            trackBg = palette.ringColor
                        ),
                        preferences = preferences,
                        equalizerProcessor = equalizerProcessor,
                        onToast = { playerController.emitToast(it) }
                    )
                }

                PlayerSheetModal.SLEEP_TIMER -> SleepTimerSheetContent(
                    sleepTimer = playerState.sleepTimer,
                    palette = palette,
                    onSelectMinutes = { mins ->
                        playerController.startSleepTimerMinutes(mins)
                        activeModal = PlayerSheetModal.NONE
                    },
                    onStopAfterTrack = {
                        playerController.enableStopAfterCurrentTrack()
                        activeModal = PlayerSheetModal.NONE
                    },
                    onCancelTimer = {
                        playerController.cancelSleepTimer()
                        activeModal = PlayerSheetModal.NONE
                    }
                )

                PlayerSheetModal.NONE -> Unit
            }
        }
    }
}

@Composable
private fun MoreSheetTile(
    label: String,
    palette: PlayerSurfacePalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.sheetTileBg)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = palette.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SimilarSongsSheetContent(
    baseTrack: Track,
    repository: MusicRepository,
    palette: PlayerSurfacePalette,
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
                Text("基于「${baseTrack.title}」由网易云匹配", color = palette.fgSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (sims.isNotEmpty()) {
                Text(
                    text = "一键接力播放",
                    color = palette.primaryBtnFg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.primaryBtnBg)
                        .clickable { onRelayAll(sims) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        if (loading) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.fg, strokeWidth = 2.dp)
            }
        } else if (sims.isEmpty()) {
            Text("暂无相似歌曲推荐", color = palette.fgSecondary, modifier = Modifier.padding(vertical = 24.dp))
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
                            .background(palette.sheetCardBg)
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
                            Text(s.title, color = palette.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, color = palette.fgSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = "+ 下一首",
                            color = palette.fg,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.pillBg)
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
private fun CommentsSheetContent(
    track: Track,
    repository: MusicRepository,
    palette: PlayerSurfacePalette
) {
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
                CircularProgressIndicator(color = palette.fg, strokeWidth = 2.dp)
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
                            .background(palette.sheetCardBg)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.userName, color = palette.fg.copy(alpha = 0.92f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                if (c.isHot) {
                                    Spacer(Modifier.width(6.dp))
                                    Text("热评", color = Color(0xFFFA3240), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text("♥ ${c.likedCount}", color = palette.fgMuted, fontSize = 11.sp)
                        }
                        Text(c.content, color = palette.fg.copy(alpha = 0.88f), fontSize = 13.sp, lineHeight = 19.sp)
                        if (c.timeStr.isNotBlank()) {
                            Text(c.timeStr, color = palette.fgMuted, fontSize = 10.5.sp)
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
    palette: PlayerSurfacePalette,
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
                color = palette.fg,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.pillBg)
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
                        .background(if (active) palette.pillBg else Color.Transparent)
                        .clickable { onPlayIndex(idx) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${t.title} - ${t.artist}",
                        color = if (active) palette.accentCyan else palette.fg.copy(alpha = 0.88f),
                        fontSize = 13.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (active) Text("播放中", color = palette.accentCyan, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun QualitySheetContent(
    current: AudioQuality,
    palette: PlayerSurfacePalette,
    onSelect: (AudioQuality) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("选择播放音质", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        AudioQuality.entries.forEach { q ->
            val selected = q == current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) palette.pillBg else palette.sheetCardBg)
                    .clickable { onSelect(q) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(q.label, color = palette.fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(q.desc, color = palette.fgSecondary, fontSize = 12.sp)
                }
                if (selected) Text("✓", color = palette.fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SleepTimerSheetContent(
    sleepTimer: SleepTimerState,
    palette: PlayerSurfacePalette,
    onSelectMinutes: (Int) -> Unit,
    onStopAfterTrack: () -> Unit,
    onCancelTimer: () -> Unit
) {
    val minutePresets = listOf(15, 30, 45, 60)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("定时关闭", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (sleepTimer.isActive) {
                Text(
                    text = "当前：${sleepTimer.shortLabel}",
                    color = palette.accentCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        minutePresets.forEach { mins ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.sheetCardBg)
                    .clickable { onSelectMinutes(mins) }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("$mins 分钟后暂停", color = palette.fg, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (sleepTimer.stopAfterCurrentTrack) palette.pillBg else palette.sheetCardBg)
                .clickable(onClick = onStopAfterTrack)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("播完当前歌曲后暂停", color = palette.fg, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            if (sleepTimer.stopAfterCurrentTrack) {
                Text("✓", color = palette.fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (sleepTimer.isActive) {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.pillBg)
                    .clickable(onClick = onCancelTimer)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("取消定时关闭", color = palette.fg, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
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
    equalizerConfig: EqualizerConfig,
    fgColor: Color,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    onQualityClick: () -> Unit,
    onEqualizerClick: () -> Unit
) {
    val positionMs by positionFlow.collectAsState()
    val duration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    ThinNeteaseProgressBar(
        progress = progress,
        tint = fgColor,
        onSeekFraction = { frac -> onSeek((frac * duration).toLong()) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(formatDurationMs(positionMs), color = fgColor.copy(alpha = 0.55f), fontSize = 11.sp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = qualityLabel,
                color = fgColor.copy(alpha = 0.65f),
                fontSize = 11.5.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onQualityClick)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Text("·", color = fgColor.copy(alpha = 0.45f), fontSize = 11.5.sp)
            Text(
                text = if (equalizerConfig.enabled) equalizerConfig.preset.label else "均衡器",
                color = if (equalizerConfig.enabled) accentColor else fgColor.copy(alpha = 0.65f),
                fontSize = 11.5.sp,
                fontWeight = if (equalizerConfig.enabled) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onEqualizerClick)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Text(formatDurationMs(duration), color = fgColor.copy(alpha = 0.55f), fontSize = 11.sp)
    }
}
