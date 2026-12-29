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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.local.BlockedFallbackSourceEntity
import com.cloudpulse.music.data.local.CustomBackgroundStore
import com.cloudpulse.music.data.local.FallbackMappingEntity
import com.cloudpulse.music.data.local.ImpulseResponseStore
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.AudioSourceProvider
import com.cloudpulse.music.data.model.CommentSortType
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.data.model.CustomImpulseItem
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.FallbackCandidate
import com.cloudpulse.music.data.model.FloorCommentPage
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.SongComment
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.data.model.combinedAudioEffectBadge
import com.cloudpulse.music.player.EqualizerAudioProcessor
import com.cloudpulse.music.player.HeartSubMode
import com.cloudpulse.music.player.PlayerController
import com.cloudpulse.music.player.PlayerUiState
import com.cloudpulse.music.player.SleepTimerState
import com.cloudpulse.music.player.SoundEffectAudioProcessor
import com.cloudpulse.music.ui.components.AppBackgroundLayer
import com.cloudpulse.music.ui.components.AppleMusicLyricList
import com.cloudpulse.music.ui.components.ConnectedEqualizerPanel
import com.cloudpulse.music.ui.components.EmbeddedCommentCountIcon
import com.cloudpulse.music.ui.components.EmbeddedHeartCountIcon
import com.cloudpulse.music.ui.components.EqualizerPanelColors
import com.cloudpulse.music.ui.components.RoundedPauseIcon
import com.cloudpulse.music.ui.components.RoundedPlayIcon
import com.cloudpulse.music.ui.components.RoundedSkipNextIcon
import com.cloudpulse.music.ui.components.RoundedSkipPreviousIcon
import com.cloudpulse.music.ui.components.SpinningVinylCover
import com.cloudpulse.music.ui.components.ThinNeteaseProgressBar
import com.cloudpulse.music.ui.components.formatDurationMs
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private enum class PlayerSheetModal { NONE, SIMILAR, COMMENTS, QUEUE, QUALITY, EQUALIZER, SLEEP_TIMER, FALLBACK_SOURCE, MORE }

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
    soundEffectConfig: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    likedIds: Set<Long>,
    downloadedIds: Set<Long>,
    downloadingIds: Set<Long>,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    equalizerProcessor: EqualizerAudioProcessor,
    soundEffectProcessor: SoundEffectAudioProcessor,
    impulseResponseStore: ImpulseResponseStore,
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
        soundEffectConfig = soundEffectConfig,
        customImpulses = customImpulses,
        isLiked = playerState.currentTrack?.let { likedIds.contains(it.id) } ?: false,
        isDownloaded = playerState.currentTrack?.let { downloadedIds.contains(it.id) } ?: false,
        isDownloading = playerState.currentTrack?.let { downloadingIds.contains(it.id) } ?: false,
        repository = repository,
        preferences = preferences,
        playerController = playerController,
        equalizerProcessor = equalizerProcessor,
        soundEffectProcessor = soundEffectProcessor,
        impulseResponseStore = impulseResponseStore,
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
    customBackgroundConfig: CustomBackgroundConfig,
    customBackgrounds: List<CustomBackgroundItem>,
    customBackgroundStore: CustomBackgroundStore,
    audioQuality: AudioQuality,
    showTranslation: Boolean,
    equalizerConfig: EqualizerConfig,
    soundEffectConfig: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    equalizerProcessor: EqualizerAudioProcessor,
    soundEffectProcessor: SoundEffectAudioProcessor,
    impulseResponseStore: ImpulseResponseStore,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenTrackArtist: (Track) -> Unit = {},
    onCollectToPlaylist: (Track) -> Unit = {}
) {
    val colors = LocalCloudPulseColors.current
    val playerBackdrop = rememberLayerBackdrop {
        drawRect(colors.background)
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
            AppBackgroundLayer(
                fluidColorsProvider = fluidColorsProvider,
                config = customBackgroundConfig,
                items = customBackgrounds,
                store = customBackgroundStore,
                forceFluid = customBackgroundConfig.keepFluidOnPlayer,
                isActive = true,
                blobAlpha = 0.72f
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
            soundEffectConfig = soundEffectConfig,
            customImpulses = customImpulses,
            isLiked = isLiked,
            isDownloaded = isDownloaded,
            isDownloading = isDownloading,
            repository = repository,
            preferences = preferences,
            playerController = playerController,
            equalizerProcessor = equalizerProcessor,
            soundEffectProcessor = soundEffectProcessor,
            impulseResponseStore = impulseResponseStore,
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
    soundEffectConfig: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    repository: MusicRepository,
    preferences: UserPreferences,
    playerController: PlayerController,
    equalizerProcessor: EqualizerAudioProcessor,
    soundEffectProcessor: SoundEffectAudioProcessor,
    impulseResponseStore: ImpulseResponseStore,
    onCollapse: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenTrackArtist: (Track) -> Unit,
    onCollectToPlaylist: (Track) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val isDarkSurface = colors.isDark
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
    val adaptive = LocalAdaptiveLayout.current
    val useDualPane = if (isHeartTabPage) adaptive.useDualPaneHeartPlayer else adaptive.useDualPaneFullPlayer
    val isCompactHeight = adaptive.isCompactHeight
    val horizontalPad = if (adaptive.isCompactWidth) 24.dp else 28.dp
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
                    top = if (isCompactHeight) 6.dp else 10.dp,
                    bottom = when {
                        isHeartTabPage && !adaptive.useNavigationRail -> 68.dp
                        isCompactHeight -> 10.dp
                        else -> 18.dp
                    }
                )
        ) {
            // 1. 顶部栏
            if (isHeartTabPage) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad),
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
                        .padding(horizontal = horizontalPad),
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
                                enabled = !useDualPane && track != null,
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
                        if (!useDualPane) {
                            Text(
                                text = if (lyricsMode) "点击返回封面" else "点击封面看歌词",
                                color = palette.fgMuted,
                                fontSize = 10.sp
                            )
                        }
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

            // 2. 主内容区：无曲目空态 / 宽屏双栏沉浸布局 / 手机及竖屏单栏布局
            if (track == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad),
                    contentAlignment = Alignment.Center
                ) {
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
                }
            } else if (useDualPane) {
                // ==================== 宽屏双栏沉浸布局：左黑胶播控 + 右常驻逐字歌词 ====================
                val paneGap = if (adaptive.windowWidth >= 1040.dp) 44.dp else 28.dp
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(
                            horizontal = horizontalPad,
                            vertical = if (isCompactHeight) 6.dp else 14.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(paneGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 左栏：旋转黑胶唱片 + 曲目信息 + 进度条 + 五键播控
                    Box(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = 440.dp)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                val maxEdge = minOf(maxWidth - 16.dp, maxHeight - 12.dp)
                                val vinylSize = maxEdge.coerceIn(108.dp, 300.dp)
                                SpinningVinylCover(
                                    coverUrl = track.coverUrl,
                                    title = track.title,
                                    isPlaying = playerState.isPlaying && isVisible,
                                    size = vinylSize,
                                    ringColor = palette.ringColor,
                                    onClick = {},
                                    onSwipePrev = { playerController.playPrev() },
                                    onSwipeNext = { playerController.playNext() }
                                )
                            }

                            Spacer(Modifier.height(if (isCompactHeight) 6.dp else 14.dp))

                            PlayerTrackInfoAndControls(
                                track = track,
                                playerState = playerState,
                                audioQuality = audioQuality,
                                equalizerConfig = equalizerConfig,
                                soundEffectConfig = soundEffectConfig,
                                customImpulses = customImpulses,
                                isLiked = isLiked,
                                isHeartTabPage = isHeartTabPage,
                                compactSpacing = isCompactHeight,
                                palette = palette,
                                playerController = playerController,
                                onToggleLike = onToggleLike,
                                onOpenTrackArtist = onOpenTrackArtist,
                                onOpenModal = { activeModal = it }
                            )
                        }
                    }

                    // 右栏：常驻 Apple Music 逐字卡拉 OK 歌词
                    Box(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = 560.dp)
                                .fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = if (isCompactHeight) 4.dp else 8.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "译",
                                    color = if (showTranslation) palette.primaryBtnFg else palette.fg,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (showTranslation) palette.primaryBtnBg else palette.pillBg)
                                        .clickable { scope.launch { preferences.setShowLyricTranslation(!showTranslation) } }
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }

                            if (playerState.lyrics.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "纯音乐或暂无歌词",
                                        color = palette.fgSecondary,
                                        fontSize = 15.sp
                                    )
                                }
                            } else {
                                AppleMusicLyricList(
                                    lyrics = playerState.lyrics,
                                    activeLyricIndex = activeLyricIndex,
                                    positionFlow = playerController.positionMs,
                                    isPlaying = playerState.isPlaying,
                                    isVisible = isVisible,
                                    showTranslation = showTranslation,
                                    fgColor = palette.fg,
                                    isDarkSurface = palette.isDark,
                                    onSeek = { playerController.seekTo(it) },
                                    onTapBlank = {},
                                    lyricFontSize = if (isCompactHeight) 20.sp else 25.sp,
                                    lyricLineHeight = if (isCompactHeight) 28.sp else 35.sp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            } else {
                // ==================== 手机竖屏 / 窄竖屏平板居中限宽单栏布局 ====================
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val singlePaneModifier = if (adaptive.isCompactWidth) {
                        Modifier.fillMaxWidth()
                    } else {
                        Modifier.widthIn(max = 520.dp).fillMaxWidth()
                    }

                    // 中央旋转圆形封面 / 沉浸双语歌词
                    Box(
                        modifier = singlePaneModifier
                            .weight(1f)
                            .then(
                                if (!lyricsMode) {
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
                        AnimatedContent(
                            targetState = lyricsMode,
                            transitionSpec = {
                                if (targetState) {
                                    fadeIn(animationSpec = tween(durationMillis = 280, delayMillis = 60)) togetherWith
                                        (fadeOut(animationSpec = tween(durationMillis = 240)) +
                                            scaleOut(targetScale = 0.94f, animationSpec = tween(durationMillis = 240)))
                                } else {
                                    (fadeIn(animationSpec = tween(durationMillis = 280, delayMillis = 40)) +
                                        scaleIn(initialScale = 0.94f, animationSpec = tween(durationMillis = 280))) togetherWith
                                        fadeOut(animationSpec = tween(durationMillis = 220))
                                }
                            },
                            label = "coverLyricsFade",
                            modifier = Modifier.fillMaxSize()
                        ) { showLyrics ->
                            if (!showLyrics) {
                                BoxWithConstraints(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val preferred = if (isHeartTabPage) 248.dp else 264.dp
                                    val adaptiveSize = minOf(maxWidth - 16.dp, maxHeight - 56.dp)
                                        .coerceIn(136.dp, if (adaptive.isCompactWidth) preferred else 300.dp)
                                    val finalVinylSize = if (adaptive.isCompactWidth) {
                                        minOf(preferred, adaptiveSize)
                                    } else {
                                        adaptiveSize
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        SpinningVinylCover(
                                            coverUrl = track.coverUrl,
                                            title = track.title,
                                            isPlaying = playerState.isPlaying && isVisible,
                                            size = finalVinylSize,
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

                    // 网易云经典信息行 + 进度条 + 五键主控
                    Box(modifier = singlePaneModifier.padding(horizontal = 24.dp)) {
                        PlayerTrackInfoAndControls(
                            track = track,
                            playerState = playerState,
                            audioQuality = audioQuality,
                            equalizerConfig = equalizerConfig,
                            soundEffectConfig = soundEffectConfig,
                            customImpulses = customImpulses,
                            isLiked = isLiked,
                            isHeartTabPage = isHeartTabPage,
                            compactSpacing = isCompactHeight,
                            palette = palette,
                            playerController = playerController,
                            onToggleLike = onToggleLike,
                            onOpenTrackArtist = onOpenTrackArtist,
                            onOpenModal = { activeModal = it }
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
            sheetMaxWidth = adaptive.sheetMaxWidth,
            containerColor = palette.sheetBg,
            contentColor = palette.fg
        ) {
            when (activeModal) {
                PlayerSheetModal.MORE -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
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
                        if (useDualPane) {
                            MoreSheetTile(
                                if (showTranslation) "隐藏歌词译文" else "显示歌词译文",
                                palette,
                                Modifier.weight(1f)
                            ) {
                                scope.launch { preferences.setShowLyricTranslation(!showTranslation) }
                                activeModal = PlayerSheetModal.NONE
                            }
                        } else {
                            MoreSheetTile(if (lyricsMode) "切换为唱片封面" else "切换为双语歌词", palette, Modifier.weight(1f)) {
                                lyricsMode = !lyricsMode
                                activeModal = PlayerSheetModal.NONE
                            }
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
                            label = if (playerState.audioProvider == AudioSourceProvider.BILIBILI) {
                                "⇄ 切换音源 (当前 B站源)"
                            } else {
                                "⇄ 切换音源 / 换版本"
                            },
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            activeModal = PlayerSheetModal.FALLBACK_SOURCE
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        val activeCustomName = remember(soundEffectConfig.selectedImpulseId, customImpulses) {
                            if (soundEffectConfig.selectedImpulseId.startsWith(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)) {
                                val rawId = soundEffectConfig.selectedImpulseId.removePrefix(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)
                                customImpulses.firstOrNull { it.id == rawId }?.name
                            } else {
                                null
                            }
                        }
                        val fxActive = equalizerConfig.enabled || soundEffectConfig.enabled
                        val fxBadge = combinedAudioEffectBadge(equalizerConfig, soundEffectConfig, activeCustomName)
                        MoreSheetTile(
                            label = if (fxActive) "🎛 音效 ($fxBadge)" else "🎛 音效中心 (原声)",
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
                    palette = palette,
                    onToast = { playerController.emitToast(it) },
                    onTotalCountUpdated = { count -> playerController.updateCommentCount(track.id, count) }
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

                PlayerSheetModal.FALLBACK_SOURCE -> FallbackSourceSheetContent(
                    track = track,
                    playerState = playerState,
                    repository = repository,
                    palette = palette,
                    onSelectCandidate = { candidate ->
                        playerController.switchFallbackCandidate(candidate)
                        activeModal = PlayerSheetModal.NONE
                    },
                    onBlockCandidate = { candidate, isCurrent ->
                        playerController.blockFallbackCandidate(candidate, isActiveSource = isCurrent)
                        if (isCurrent) {
                            activeModal = PlayerSheetModal.NONE
                        }
                    },
                    onUnblockSource = { externalId, title ->
                        val label = title.ifBlank { externalId }
                        playerController.emitToast("已恢复 B站音源：$label")
                    },
                    onResetDefault = {
                        playerController.resetFallbackSource()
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
                        soundEffectConfig = soundEffectConfig,
                        customImpulses = customImpulses,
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
                        soundEffectProcessor = soundEffectProcessor,
                        impulseResponseStore = impulseResponseStore,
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
private fun PlayerTrackInfoAndControls(
    track: Track,
    playerState: PlayerUiState,
    audioQuality: AudioQuality,
    equalizerConfig: EqualizerConfig,
    soundEffectConfig: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    isLiked: Boolean,
    isHeartTabPage: Boolean,
    compactSpacing: Boolean,
    palette: PlayerSurfacePalette,
    playerController: PlayerController,
    onToggleLike: () -> Unit,
    onOpenTrackArtist: (Track) -> Unit,
    onOpenModal: (PlayerSheetModal) -> Unit
) {
    val sectionGap = if (compactSpacing) 8.dp else 14.dp
    val titleSize = if (compactSpacing) 18.sp else 21.sp
    val skipBtnSize = if (compactSpacing) 44.dp else 52.dp
    val skipIconSize = if (compactSpacing) 27.dp else 32.dp
    val playBtnSize = if (compactSpacing) 54.dp else 64.dp
    val playIconSize = if (compactSpacing) 36.dp else 44.dp

    Column(modifier = Modifier.fillMaxWidth()) {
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
                        fontSize = titleSize,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (playerState.audioProvider == AudioSourceProvider.BILIBILI) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = playerState.audioSourceLabel.ifBlank { "B站源" },
                            color = palette.accentCyan,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.pillBg)
                                .clickable { onOpenModal(PlayerSheetModal.FALLBACK_SOURCE) }
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    } else if (track.isVipOnly || playerState.isTrial) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (playerState.isTrial) "试听" else "VIP",
                            color = palette.fg.copy(alpha = 0.85f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.pillBg)
                                .clickable { onOpenModal(PlayerSheetModal.FALLBACK_SOURCE) }
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(Modifier.height(if (compactSpacing) 1.dp else 3.dp))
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
                    onClick = { onOpenModal(PlayerSheetModal.COMMENTS) }
                )
                IconButton(
                    onClick = { onOpenModal(PlayerSheetModal.MORE) },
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

        Spacer(Modifier.height(sectionGap))

        PlayerProgressSection(
            positionFlow = playerController.positionMs,
            durationMs = playerState.durationMs,
            qualityLabel = audioQuality.label,
            equalizerConfig = equalizerConfig,
            soundEffectConfig = soundEffectConfig,
            customImpulses = customImpulses,
            fgColor = palette.fg,
            accentColor = palette.accentCyan,
            onSeek = { playerController.seekTo(it) },
            onQualityClick = { onOpenModal(PlayerSheetModal.QUALITY) },
            onEqualizerClick = { onOpenModal(PlayerSheetModal.EQUALIZER) }
        )

        Spacer(Modifier.height(sectionGap))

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

            IconButton(onClick = { playerController.playPrev() }, modifier = Modifier.size(skipBtnSize)) {
                RoundedSkipPreviousIcon(tint = palette.fg, size = skipIconSize)
            }

            Box(
                modifier = Modifier
                    .size(playBtnSize)
                    .clip(CircleShape)
                    .clickable { playerController.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                if (playerState.isBuffering) {
                    CircularProgressIndicator(color = palette.fg, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                } else if (playerState.isPlaying) {
                    RoundedPauseIcon(tint = palette.fg, size = playIconSize)
                } else {
                    RoundedPlayIcon(tint = palette.fg, size = playIconSize)
                }
            }

            IconButton(onClick = { playerController.playNext() }, modifier = Modifier.size(skipBtnSize)) {
                RoundedSkipNextIcon(tint = palette.fg, size = skipIconSize)
            }

            IconButton(onClick = { onOpenModal(PlayerSheetModal.QUEUE) }) {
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
            val adaptive = LocalAdaptiveLayout.current
            LazyColumn(
                modifier = Modifier.heightIn(max = adaptive.sheetListMaxHeight),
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
    palette: PlayerSurfacePalette,
    onToast: (String) -> Unit,
    onTotalCountUpdated: (Long) -> Unit
) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val userProfile by repository.userProfile.collectAsState()
    val isLoggedIn = userProfile != null && repository.isLoggedIn()

    // 主评论状态
    var sortType by remember(track.id) { mutableStateOf(CommentSortType.HOT) }
    val initialPeek = remember(track.id, sortType) { repository.peekCachedComments(track.id, sortType) }
    var comments by remember(track.id, sortType) { mutableStateOf(initialPeek?.first?.comments.orEmpty()) }
    var total by remember(track.id, sortType) { mutableStateOf(initialPeek?.first?.totalCount ?: 0L) }
    var hasMore by remember(track.id, sortType) { mutableStateOf(initialPeek?.first?.hasMore ?: false) }
    var loading by remember(track.id, sortType) { mutableStateOf(initialPeek == null) }
    var refreshing by remember(track.id, sortType) { mutableStateOf(false) }
    var loadingMore by remember(track.id, sortType) { mutableStateOf(false) }
    var loadMoreError by remember(track.id, sortType) { mutableStateOf(false) }

    // 楼中楼子视图状态（非空时进入楼中楼详情页，单弹窗内切换避免嵌套 Sheet 冲突）
    var activeFloorParent by remember(track.id) { mutableStateOf<SongComment?>(null) }
    var floorPage by remember(track.id, activeFloorParent?.commentId) {
        mutableStateOf(
            activeFloorParent?.let { parent ->
                repository.peekCachedFloorComments(track.id, parent.commentId)?.first
            } ?: FloorCommentPage(ownerComment = activeFloorParent)
        )
    }
    var floorLoading by remember(track.id, activeFloorParent?.commentId) {
        mutableStateOf(
            activeFloorParent != null &&
                repository.peekCachedFloorComments(track.id, activeFloorParent!!.commentId) == null
        )
    }
    var floorLoadingMore by remember(track.id, activeFloorParent?.commentId) { mutableStateOf(false) }
    var floorLoadMoreError by remember(track.id, activeFloorParent?.commentId) { mutableStateOf(false) }

    // 交互状态（点赞防连点 + 底部输入/回复目标）
    var likingIds by remember(track.id) { mutableStateOf<Set<Long>>(emptySet()) }
    var replyTarget by remember(track.id) { mutableStateOf<SongComment?>(null) }
    var inputText by remember(track.id) { mutableStateOf("") }
    var submitting by remember(track.id) { mutableStateOf(false) }

    val mainListState = rememberLazyListState()
    val floorListState = rememberLazyListState()

    fun applyMainPage(page: com.cloudpulse.music.data.model.CommentPage) {
        comments = page.comments
        total = page.totalCount
        hasMore = page.hasMore
        if (page.totalCount > 0L) {
            onTotalCountUpdated(page.totalCount)
        }
    }

    // 主评论首屏 SWR 加载（L1 秒显 -> L2 磁盘 -> 网络静默刷新）
    LaunchedEffect(track.id, sortType) {
        loadMoreError = false
        val snapshot = repository.loadCachedCommentsSnapshot(track.id, sortType)
        if (snapshot != null) {
            applyMainPage(snapshot.first)
            loading = false
            if (snapshot.second) return@LaunchedEffect
        } else {
            loading = true
        }
        val fresh = repository.loadCommentsFirstPage(track.id, sortType, forceRefresh = true)
        applyMainPage(fresh)
        loading = false
    }

    // 楼中楼首屏加载
    LaunchedEffect(track.id, activeFloorParent?.commentId) {
        val parent = activeFloorParent ?: return@LaunchedEffect
        floorLoadMoreError = false
        val cached = repository.peekCachedFloorComments(track.id, parent.commentId)
        if (cached != null) {
            floorPage = cached.first.copy(ownerComment = cached.first.ownerComment ?: parent)
            floorLoading = false
            if (cached.second) return@LaunchedEffect
        } else {
            floorLoading = true
        }
        val fresh = repository.loadFloorCommentsFirstPage(track.id, parent.commentId, forceRefresh = true)
        floorPage = fresh.copy(ownerComment = fresh.ownerComment ?: parent)
        floorLoading = false
    }

    // 主评论无限滚动触底触发
    LaunchedEffect(mainListState, track.id, sortType) {
        snapshotFlow {
            val info = mainListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to info.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (activeFloorParent != null) return@collect
            if (totalItems > 0 && lastVisible >= totalItems - 4 &&
                !loading && !loadingMore && hasMore && !loadMoreError
            ) {
                loadingMore = true
                val prevSize = comments.size
                val merged = runCatching { repository.loadMoreComments(track.id, sortType) }.getOrNull()
                if (merged != null) {
                    applyMainPage(merged)
                    loadMoreError = merged.comments.size == prevSize && merged.hasMore
                } else {
                    loadMoreError = true
                }
                loadingMore = false
            }
        }
    }

    // 楼中楼无限滚动触底触发
    LaunchedEffect(floorListState, track.id, activeFloorParent?.commentId) {
        val parent = activeFloorParent ?: return@LaunchedEffect
        snapshotFlow {
            val info = floorListState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to info.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (totalItems > 0 && lastVisible >= totalItems - 4 &&
                !floorLoading && !floorLoadingMore && floorPage.hasMore && !floorLoadMoreError
            ) {
                floorLoadingMore = true
                val merged = runCatching {
                    repository.loadMoreFloorComments(track.id, parent.commentId)
                }.getOrNull()
                if (merged != null) {
                    floorPage = merged.copy(ownerComment = merged.ownerComment ?: parent)
                } else {
                    floorLoadMoreError = true
                }
                floorLoadingMore = false
            }
        }
    }

    // 乐观点赞 / 取消点赞（同时同步主列表与楼中楼 UI 状态，失败回滚）
    fun toggleCommentLike(target: SongComment) {
        if (!isLoggedIn) {
            onToast("请先登录网易云账号后再点赞")
            return
        }
        if (target.commentId in likingIds) return
        val nextLiked = !target.liked
        val delta = if (nextLiked) 1L else -1L

        fun patchList(list: List<SongComment>, liked: Boolean, d: Long): List<SongComment> =
            list.map { c ->
                if (c.commentId == target.commentId) {
                    c.copy(liked = liked, likedCount = (c.likedCount + d).coerceAtLeast(0L))
                } else c
            }

        likingIds = likingIds + target.commentId
        comments = patchList(comments, nextLiked, delta)
        if (activeFloorParent != null) {
            val owner = floorPage.ownerComment
            floorPage = floorPage.copy(
                ownerComment = if (owner?.commentId == target.commentId) {
                    owner.copy(liked = nextLiked, likedCount = (owner.likedCount + delta).coerceAtLeast(0L))
                } else owner,
                comments = patchList(floorPage.comments, nextLiked, delta)
            )
            if (activeFloorParent?.commentId == target.commentId) {
                activeFloorParent = activeFloorParent?.copy(
                    liked = nextLiked,
                    likedCount = (activeFloorParent!!.likedCount + delta).coerceAtLeast(0L)
                )
            }
        }

        scope.launch {
            val res = repository.likeSongComment(track.id, target.commentId, nextLiked)
            if (res.isFailure) {
                // 回滚乐观状态
                comments = patchList(comments, !nextLiked, -delta)
                if (activeFloorParent != null) {
                    val owner = floorPage.ownerComment
                    floorPage = floorPage.copy(
                        ownerComment = if (owner?.commentId == target.commentId) {
                            owner.copy(liked = !nextLiked, likedCount = (owner.likedCount - delta).coerceAtLeast(0L))
                        } else owner,
                        comments = patchList(floorPage.comments, !nextLiked, -delta)
                    )
                    if (activeFloorParent?.commentId == target.commentId) {
                        activeFloorParent = activeFloorParent?.copy(
                            liked = !nextLiked,
                            likedCount = (activeFloorParent!!.likedCount - delta).coerceAtLeast(0L)
                        )
                    }
                }
                onToast(res.exceptionOrNull()?.message ?: "操作失败")
            }
            likingIds = likingIds - target.commentId
        }
    }

    // 提交主评论或楼中楼回复
    fun submitComment() {
        if (submitting) return
        if (!isLoggedIn) {
            onToast("请先登录网易云账号后再发表评论")
            return
        }
        val trimmed = inputText.trim()
        if (trimmed.isEmpty()) {
            onToast("请输入评论内容")
            return
        }
        if (trimmed.length > 140) {
            onToast("评论不能超过 140 字")
            return
        }

        submitting = true
        scope.launch {
            val floorParent = activeFloorParent
            val effectiveReplyTarget = replyTarget ?: floorParent
            if (effectiveReplyTarget != null) {
                val parentId = floorParent?.commentId ?: effectiveReplyTarget.commentId
                val res = repository.replySongComment(
                    trackId = track.id,
                    parentCommentId = parentId,
                    targetComment = effectiveReplyTarget,
                    content = trimmed
                )
                if (res.isSuccess) {
                    val posted = res.getOrThrow()
                    inputText = ""
                    keyboardController?.hide()
                    total += 1L
                    onTotalCountUpdated(total)
                    comments = comments.map { c ->
                        if (c.commentId == parentId) c.copy(replyCount = c.replyCount + 1) else c
                    }
                    if (floorParent != null) {
                        val deduped = floorPage.comments.filterNot { it.commentId == posted.commentId }
                        floorPage = floorPage.copy(
                            comments = listOf(posted) + deduped,
                            totalCount = floorPage.totalCount + 1L
                        )
                        activeFloorParent = floorParent.copy(replyCount = floorParent.replyCount + 1)
                        replyTarget = null
                        floorListState.animateScrollToItem(0)
                    } else {
                        replyTarget = null
                    }
                    onToast("回复成功")
                } else {
                    onToast(res.exceptionOrNull()?.message ?: "回复失败")
                }
            } else {
                val res = repository.postSongComment(track.id, trimmed)
                if (res.isSuccess) {
                    val posted = res.getOrThrow()
                    inputText = ""
                    keyboardController?.hide()
                    total += 1L
                    onTotalCountUpdated(total)
                    if (sortType != CommentSortType.LATEST) {
                        sortType = CommentSortType.LATEST
                    } else {
                        val deduped = comments.filterNot { it.commentId == posted.commentId }
                        comments = listOf(posted) + deduped
                        mainListState.animateScrollToItem(0)
                    }
                    onToast("评论发布成功")
                } else {
                    onToast(res.exceptionOrNull()?.message ?: "发表失败")
                }
            }
            submitting = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val currentFloorParent = activeFloorParent
        if (currentFloorParent == null) {
            // ==================== 主评论顶部栏 ====================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("评论", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.fg)
                    if (total > 0L) {
                        Text(
                            text = total.toString(),
                            color = palette.fgMuted,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 最热 / 最新 分段切换胶囊
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.pillBg)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        CommentSortType.entries.forEach { option ->
                            val selected = sortType == option
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) palette.primaryBtnBg else Color.Transparent)
                                    .clickable {
                                        if (sortType != option) {
                                            sortType = option
                                            replyTarget = null
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = option.label,
                                    color = if (selected) palette.primaryBtnFg else palette.fgSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                    // 手动刷新按钮
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(palette.pillBg)
                            .clickable(enabled = !refreshing && !loading) {
                                refreshing = true
                                scope.launch {
                                    val fresh = repository.loadCommentsFirstPage(
                                        trackId = track.id,
                                        sortType = sortType,
                                        forceRefresh = true
                                    )
                                    applyMainPage(fresh)
                                    loadMoreError = false
                                    refreshing = false
                                    mainListState.scrollToItem(0)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(
                                color = palette.fg,
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新评论",
                                tint = palette.fgSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // ==================== 主评论列表 ====================
            if (loading) {
                Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.fg, strokeWidth = 2.dp)
                }
            } else if (comments.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    Text("还没有评论，快来抢沙发吧", color = palette.fgMuted, fontSize = 13.sp)
                }
            } else {
                val adaptive = LocalAdaptiveLayout.current
                LazyColumn(
                    state = mainListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = adaptive.sheetListMaxHeight),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(comments, key = { it.commentId }) { c ->
                        CommentItemCard(
                            comment = c,
                            palette = palette,
                            showReplyCountEntry = true,
                            isLiking = c.commentId in likingIds,
                            onLikeClick = { toggleCommentLike(c) },
                            onReplyClick = { replyTarget = c },
                            onOpenFloor = {
                                activeFloorParent = c
                                replyTarget = null
                            }
                        )
                    }
                    item(key = "main_footer") {
                        CommentListFooter(
                            loadingMore = loadingMore,
                            loadMoreError = loadMoreError,
                            hasMore = hasMore,
                            palette = palette,
                            onRetry = {
                                if (!loadingMore) {
                                    loadingMore = true
                                    loadMoreError = false
                                    scope.launch {
                                        val merged = runCatching {
                                            repository.loadMoreComments(track.id, sortType)
                                        }.getOrNull()
                                        if (merged != null) applyMainPage(merged) else loadMoreError = true
                                        loadingMore = false
                                    }
                                }
                            }
                        )
                    }
                }
            }
        } else {
            // ==================== 楼中楼子视图顶部栏 ====================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            activeFloorParent = null
                            replyTarget = null
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回全部评论",
                        tint = palette.fg,
                        modifier = Modifier.size(19.dp)
                    )
                    val replyTotal = maxOf(floorPage.totalCount, currentFloorParent.replyCount.toLong())
                    Text(
                        text = if (replyTotal > 0L) "回复详情 · $replyTotal" else "回复详情",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.fg
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.pillBg)
                        .clickable(enabled = !floorLoading) {
                            floorLoading = true
                            scope.launch {
                                val fresh = repository.loadFloorCommentsFirstPage(
                                    trackId = track.id,
                                    parentCommentId = currentFloorParent.commentId,
                                    forceRefresh = true
                                )
                                floorPage = fresh.copy(ownerComment = fresh.ownerComment ?: currentFloorParent)
                                floorLoadMoreError = false
                                floorLoading = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新回复",
                        tint = palette.fgSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // ==================== 楼中楼列表 ====================
            val owner = floorPage.ownerComment ?: currentFloorParent
            val adaptive = LocalAdaptiveLayout.current
            LazyColumn(
                state = floorListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = adaptive.sheetListMaxHeight),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "floor_owner_${owner.commentId}") {
                    CommentItemCard(
                        comment = owner,
                        palette = palette,
                        showReplyCountEntry = false,
                        isLiking = owner.commentId in likingIds,
                        onLikeClick = { toggleCommentLike(owner) },
                        onReplyClick = { replyTarget = null },
                        onOpenFloor = {}
                    )
                }
                item(key = "floor_divider") {
                    Text(
                        text = "全部回复",
                        color = palette.fgMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp, start = 4.dp)
                    )
                }
                if (floorLoading) {
                    item(key = "floor_loading") {
                        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.fg, strokeWidth = 2.dp)
                        }
                    }
                } else if (floorPage.comments.isEmpty()) {
                    item(key = "floor_empty") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            Text("暂无更多回复，快来回复楼主吧", color = palette.fgMuted, fontSize = 12.5.sp)
                        }
                    }
                } else {
                    items(floorPage.comments, key = { "floor_${it.commentId}" }) { reply ->
                        CommentItemCard(
                            comment = reply,
                            palette = palette,
                            showReplyCountEntry = false,
                            hideRepliedRefId = owner.commentId,
                            isLiking = reply.commentId in likingIds,
                            onLikeClick = { toggleCommentLike(reply) },
                            onReplyClick = { replyTarget = reply },
                            onOpenFloor = {}
                        )
                    }
                    item(key = "floor_footer") {
                        CommentListFooter(
                            loadingMore = floorLoadingMore,
                            loadMoreError = floorLoadMoreError,
                            hasMore = floorPage.hasMore,
                            palette = palette,
                            onRetry = {
                                if (!floorLoadingMore) {
                                    floorLoadingMore = true
                                    floorLoadMoreError = false
                                    scope.launch {
                                        val merged = runCatching {
                                            repository.loadMoreFloorComments(track.id, currentFloorParent.commentId)
                                        }.getOrNull()
                                        if (merged != null) {
                                            floorPage = merged.copy(ownerComment = merged.ownerComment ?: currentFloorParent)
                                        } else {
                                            floorLoadMoreError = true
                                        }
                                        floorLoadingMore = false
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // ==================== 底部发表/回复输入栏 ====================
        val activeReplyLabel = when {
            replyTarget != null -> "回复 @${replyTarget!!.userName}"
            currentFloorParent != null -> "回复楼主 @${currentFloorParent.userName}"
            else -> null
        }
        if (activeReplyLabel != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeReplyLabel,
                    color = palette.accentCyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (replyTarget != null) {
                    Text(
                        text = "取消",
                        color = palette.fgMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { replyTarget = null }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(palette.sheetCardBg)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = when {
                            !isLoggedIn -> "登录后即可发表评论…"
                            activeReplyLabel != null -> "$activeReplyLabel…"
                            else -> "写下你的感受…"
                        },
                        color = palette.fgMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = { if (it.length <= 140) inputText = it },
                    enabled = !submitting,
                    textStyle = TextStyle(
                        color = palette.fg,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    cursorBrush = SolidColor(palette.fg),
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitComment() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (inputText.length >= 110) {
                Text(
                    text = "${140 - inputText.length}",
                    color = if (inputText.length >= 135) Color(0xFFFA3240) else palette.fgMuted,
                    fontSize = 11.sp
                )
            }
            val canSend = inputText.trim().isNotEmpty() && !submitting
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (canSend) palette.primaryBtnBg else palette.pillBg)
                    .clickable(enabled = !submitting) { submitComment() },
                contentAlignment = Alignment.Center
            ) {
                if (submitting) {
                    CircularProgressIndicator(
                        color = palette.primaryBtnFg,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "发送评论",
                        tint = if (canSend) palette.primaryBtnFg else palette.fgMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentItemCard(
    comment: SongComment,
    palette: PlayerSurfacePalette,
    showReplyCountEntry: Boolean,
    hideRepliedRefId: Long = 0L,
    isLiking: Boolean,
    onLikeClick: () -> Unit,
    onReplyClick: () -> Unit,
    onOpenFloor: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.sheetCardBg)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (comment.avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = comment.avatarUrl,
                        contentDescription = comment.userName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(palette.pillBg)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(palette.pillBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = comment.userName.take(1).ifBlank { "云" },
                            color = palette.fgSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    text = comment.userName,
                    color = palette.fg.copy(alpha = 0.92f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (comment.isHot) {
                    Text(
                        text = "热评",
                        color = Color(0xFFFA3240),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = !isLiking, onClick = onLikeClick)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = if (comment.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (comment.liked) "取消点赞" else "点赞",
                    tint = if (comment.liked) Color(0xFFFA3240) else palette.fgMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = formatCommentLikeCount(comment.likedCount),
                    color = if (comment.liked) Color(0xFFFA3240) else palette.fgMuted,
                    fontSize = 11.sp,
                    fontWeight = if (comment.liked) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }

        // 被回复引用条（过滤掉直接回复楼主时冗余的引用；适配深浅双色模式）
        val ref = comment.repliedTo?.takeIf {
            it.content.isNotBlank() && (hideRepliedRefId == 0L || it.commentId != hideRepliedRefId)
        }
        if (ref != null) {
            val quoteBg = if (palette.isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f)
            val quoteBar = if (palette.isDark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.20f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(quoteBg)
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(16.dp)
                        .clip(CircleShape)
                        .background(quoteBar)
                )
                Text(
                    text = if (ref.userName.isNotBlank()) "@${ref.userName}：${ref.content}" else ref.content,
                    color = palette.fgSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text(
            text = comment.content,
            color = palette.fg.copy(alpha = 0.90f),
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val metaText = buildString {
                if (comment.timeStr.isNotBlank()) append(comment.timeStr)
                if (comment.ipLocation.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(comment.ipLocation)
                }
            }
            Text(
                text = metaText,
                color = palette.fgMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "回复",
                color = palette.fgSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onReplyClick)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }

        if (showReplyCountEntry && comment.replyCount > 0) {
            Text(
                text = "查看 ${comment.replyCount} 条回复 ›",
                color = palette.accentCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenFloor)
                    .padding(vertical = 2.dp, horizontal = 2.dp)
            )
        }
    }
}

@Composable
private fun CommentListFooter(
    loadingMore: Boolean,
    loadMoreError: Boolean,
    hasMore: Boolean,
    palette: PlayerSurfacePalette,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            loadingMore -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    color = palette.fgMuted,
                    strokeWidth = 1.8.dp,
                    modifier = Modifier.size(14.dp)
                )
                Text("正在加载更多评论…", color = palette.fgMuted, fontSize = 11.5.sp)
            }

            loadMoreError -> Text(
                text = "加载失败，点击重试",
                color = palette.accentCyan,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )

            !hasMore -> Text(
                text = "— 已经到底了 —",
                color = palette.fgMuted.copy(alpha = 0.7f),
                fontSize = 11.sp
            )
        }
    }
}

private fun formatCommentLikeCount(count: Long): String = when {
    count >= 100_000L -> "${count / 10_000L}万"
    count >= 10_000L -> "%.1f万".format(count / 10_000.0).replace(".0万", "万")
    count > 0L -> count.toString()
    else -> "赞"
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
        val adaptive = LocalAdaptiveLayout.current
        LazyColumn(modifier = Modifier.heightIn(max = adaptive.sheetListMaxHeight), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
    soundEffectConfig: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    fgColor: Color,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    onQualityClick: () -> Unit,
    onEqualizerClick: () -> Unit
) {
    val positionMs by positionFlow.collectAsState()
    val duration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val activeCustomName = remember(soundEffectConfig.selectedImpulseId, customImpulses) {
        if (soundEffectConfig.selectedImpulseId.startsWith(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)) {
            val rawId = soundEffectConfig.selectedImpulseId.removePrefix(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)
            customImpulses.firstOrNull { it.id == rawId }?.name
        } else {
            null
        }
    }
    val effectActive = equalizerConfig.enabled || soundEffectConfig.enabled
    val effectLabel = combinedAudioEffectBadge(equalizerConfig, soundEffectConfig, activeCustomName)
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
                text = effectLabel,
                color = if (effectActive) accentColor else fgColor.copy(alpha = 0.65f),
                fontSize = 11.5.sp,
                fontWeight = if (effectActive) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onEqualizerClick)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Text(formatDurationMs(duration), color = fgColor.copy(alpha = 0.55f), fontSize = 11.sp)
    }
}

@Composable
private fun FallbackSourceSheetContent(
    track: Track,
    playerState: PlayerUiState,
    repository: MusicRepository,
    palette: PlayerSurfacePalette,
    onSelectCandidate: (FallbackCandidate) -> Unit,
    onBlockCandidate: (FallbackCandidate, Boolean) -> Unit,
    onUnblockSource: (String, String) -> Unit,
    onResetDefault: () -> Unit
) {
    var isLoading by remember(track.id) { mutableStateOf(true) }
    var candidates by remember(track.id) { mutableStateOf<List<FallbackCandidate>>(emptyList()) }
    var savedMapping by remember(track.id) { mutableStateOf<FallbackMappingEntity?>(null) }
    var blockedSources by remember(track.id) { mutableStateOf<List<BlockedFallbackSourceEntity>>(emptyList()) }
    var showBlockedList by remember(track.id) { mutableStateOf(false) }
    var reloadNonce by remember(track.id) { mutableStateOf(0) }
    val sheetScope = rememberCoroutineScope()

    LaunchedEffect(track.id, reloadNonce) {
        isLoading = true
        val saved = repository.getSavedFallbackMapping(track)
        val rawCandidates = repository.searchFallbackCandidates(track)
        val blocked = repository.getBlockedFallbackSources(track)
        savedMapping = saved
        blockedSources = blocked

        // 将已记住/当前使用的 B站音源置顶，避免因 B站搜索排序波动导致弹窗里找不到已选项
        candidates = if (saved != null && saved.provider == AudioSourceProvider.BILIBILI.name) {
            val matched = rawCandidates.firstOrNull { it.externalId == saved.externalId }
            val pinned = matched ?: FallbackCandidate(
                provider = AudioSourceProvider.BILIBILI,
                externalId = saved.externalId,
                cid = saved.cid,
                title = saved.matchedTitle.ifBlank { saved.externalId },
                author = saved.matchedAuthor,
                durationMs = saved.durationMs,
                matchScore = 100
            )
            listOf(pinned) + rawCandidates.filterNot { it.externalId == saved.externalId }
        } else {
            rawCandidates
        }
        isLoading = false
    }

    val savedExternalId = savedMapping?.externalId.orEmpty()
    val adaptive = LocalAdaptiveLayout.current
    val fallbackMaxHeight = (adaptive.windowHeight * 0.72f).coerceIn(300.dp, 540.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = fallbackMaxHeight)
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("切换音源 / 选择版本", color = palette.fg, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = when {
                        savedMapping != null && savedMapping!!.isManual && savedMapping!!.matchedTitle.isNotBlank() ->
                            "已记住：${savedMapping!!.matchedTitle}"
                        playerState.audioProvider == AudioSourceProvider.BILIBILI && playerState.matchedSourceTitle.isNotBlank() ->
                            "当前：B站源 · ${playerState.matchedSourceTitle}"
                        else -> "目标：${track.title} - ${track.artist}"
                    },
                    color = palette.fgSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (savedExternalId.isNotBlank() || playerState.audioProvider == AudioSourceProvider.BILIBILI) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "恢复默认",
                    color = palette.fg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.pillBg)
                        .clickable(onClick = onResetDefault)
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when {
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = palette.fg, strokeWidth = 2.dp)
                }
            }
            candidates.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (blockedSources.isNotEmpty()) {
                            "当前候选已全部屏蔽，可在下方恢复"
                        } else {
                            "未在 B站检索到匹配音频，请稍后重试"
                        },
                        color = palette.fgSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(candidates, key = { it.externalId }) { item ->
                        val isCurrent = savedExternalId.isNotBlank() && savedExternalId == item.externalId
                        val currentHighlightBg = if (palette.isDark) {
                            Color.White.copy(alpha = 0.16f)
                        } else {
                            Color.Black.copy(alpha = 0.09f)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isCurrent) currentHighlightBg else palette.sheetCardBg)
                                .clickable { onSelectCandidate(item) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = if (isCurrent) palette.accentCyan else palette.fg,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                val durationText = if (item.durationMs > 0L) formatDurationMs(item.durationMs) else "--:--"
                                val scoreHint = when {
                                    isCurrent && savedMapping?.isManual == true -> "手动记住"
                                    item.matchScore >= 80 -> "高度匹配原唱"
                                    item.matchScore >= 55 -> "推荐原唱"
                                    item.matchScore >= 20 -> "可能版本差异"
                                    else -> "翻唱/衍生版"
                                }
                                Text(
                                    text = "UP：${item.author.ifBlank { "未知" }} · $durationText · $scoreHint",
                                    color = palette.fgSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isCurrent) {
                                    Text(
                                        text = if (savedMapping?.isManual == true) "已记住" else "当前",
                                        color = palette.accentCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "屏蔽",
                                    color = palette.fgSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(palette.pillBg)
                                        .clickable {
                                            candidates = candidates.filterNot { it.externalId == item.externalId }
                                            if (blockedSources.none { it.externalId == item.externalId }) {
                                                blockedSources = listOf(
                                                    BlockedFallbackSourceEntity(
                                                        externalId = item.externalId,
                                                        trackId = track.id,
                                                        title = item.title,
                                                        author = item.author,
                                                        blockedAt = System.currentTimeMillis()
                                                    )
                                                ) + blockedSources
                                            }
                                            if (isCurrent) {
                                                savedMapping = null
                                            }
                                            onBlockCandidate(item, isCurrent)
                                        }
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (blockedSources.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.sheetCardBg)
                    .clickable { showBlockedList = !showBlockedList }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "已屏蔽 ${blockedSources.size} 个不想要的 B站音源",
                    color = palette.fgSecondary,
                    fontSize = 12.sp
                )
                Text(
                    text = if (showBlockedList) "收起" else "管理/恢复",
                    color = palette.fg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (showBlockedList) {
                Spacer(Modifier.height(6.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 140.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    blockedSources.forEach { blocked ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.sheetCardBg)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = blocked.title.ifBlank { blocked.externalId },
                                    color = palette.fgSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (blocked.author.isNotBlank()) {
                                    Text(
                                        text = "UP：${blocked.author}",
                                        color = palette.fgMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "恢复",
                                color = palette.accentCyan,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.pillBg)
                                    .clickable {
                                        sheetScope.launch {
                                            repository.unblockFallbackSource(blocked.externalId)
                                            blockedSources = blockedSources.filterNot { it.externalId == blocked.externalId }
                                            onUnblockSource(blocked.externalId, blocked.title)
                                            reloadNonce++
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
