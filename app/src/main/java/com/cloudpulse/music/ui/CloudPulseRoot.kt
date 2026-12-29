package com.cloudpulse.music.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.cloudpulse.music.AppContainer
import com.cloudpulse.music.data.local.GlassThemeMode
import com.cloudpulse.music.data.model.AlbumSummary
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.data.model.CustomImpulseItem
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.player.HeartSubMode
import com.cloudpulse.music.ui.components.AppBackgroundLayer
import com.cloudpulse.music.ui.components.BottomTabBar
import com.cloudpulse.music.ui.components.CustomBackgroundPositionOverlay
import com.cloudpulse.music.ui.components.LiquidMiniPlayerBar
import com.cloudpulse.music.ui.components.LiquidNavigationRail
import com.cloudpulse.music.ui.components.MainTab
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.screens.AlbumDetailScreen
import com.cloudpulse.music.ui.screens.ArtistDetailScreen
import com.cloudpulse.music.ui.screens.DiscoverScreen
import com.cloudpulse.music.ui.screens.DownloadsScreen
import com.cloudpulse.music.ui.screens.FullPlayerScreen
import com.cloudpulse.music.ui.screens.HeartTabScreen
import com.cloudpulse.music.ui.screens.LibraryScreen
import com.cloudpulse.music.ui.screens.ListeningStatsScreen
import com.cloudpulse.music.ui.screens.LoginSheetContent
import com.cloudpulse.music.ui.screens.PlaylistDetailScreen
import com.cloudpulse.music.ui.screens.RecentPlaysScreen
import com.cloudpulse.music.ui.screens.SearchScreen
import com.cloudpulse.music.ui.screens.SettingsScreen
import com.cloudpulse.music.ui.theme.CloudPulseTheme
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.cloudpulse.music.ui.theme.computeAdaptiveLayout
import com.cloudpulse.music.ui.theme.rememberCoverFluidColors
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface SubRoute {
    data class PlaylistDetail(val playlist: Playlist, val isLiked: Boolean) : SubRoute
    data class ArtistDetail(val artist: ArtistBrief) : SubRoute
    data class AlbumDetail(val album: AlbumSummary) : SubRoute
    data object RecentPlays : SubRoute
    data object Stats : SubRoute
    data object Downloads : SubRoute
    data object Settings : SubRoute
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudPulseRoot(container: AppContainer) {
    val repository = container.repository
    val preferences = container.preferences
    val playerController = container.playerController

    val themeMode by preferences.themeMode.collectAsState(initial = GlassThemeMode.DARK)
    val audioQuality by preferences.audioQuality.collectAsState(initial = AudioQuality.LOSSLESS)
    val showTranslation by preferences.showLyricTranslation.collectAsState(initial = true)
    val equalizerConfig by preferences.equalizerConfig.collectAsState(initial = EqualizerConfig())
    val soundEffectConfig by preferences.soundEffectConfig.collectAsState(initial = SoundEffectConfig())
    val customImpulses by preferences.customImpulses.collectAsState(initial = emptyList())
    val customBackgroundConfig by preferences.customBackgroundConfig.collectAsState(initial = CustomBackgroundConfig())
    val customBackgrounds by preferences.customBackgrounds.collectAsState(initial = emptyList())
    var previewBackgroundConfig by remember { mutableStateOf<CustomBackgroundConfig?>(null) }
    var positioningBackgroundItem by remember { mutableStateOf<CustomBackgroundItem?>(null) }
    var reopenBackgroundSheetNonce by remember { mutableIntStateOf(0) }
    val effectiveBackgroundConfig = previewBackgroundConfig ?: customBackgroundConfig
    val playerState by playerController.uiState.collectAsState()
    val userProfile by repository.userProfile.collectAsState()
    val userPlaylists by repository.userPlaylists.collectAsState()
    val likedIds by repository.likedTrackIds.collectAsState()
    val downloads by repository.observeDownloads().collectAsState(initial = emptyList())
    val downloadingIds by repository.downloadManager.downloadingIds.collectAsState()

    val downloadedIds = remember(downloads) { downloads.map { it.id }.toSet() }
    val fluidColorsState = rememberCoverFluidColors(playerState.currentTrack?.coverUrl)

    var activeTab by remember { mutableStateOf(MainTab.HEART) }
    var displayedTab by remember { mutableStateOf(MainTab.HEART) }
    var mountedTabs by remember { mutableStateOf(setOf(MainTab.HEART)) }
    var tabReady by remember { mutableStateOf(true) }
    var subRouteStack by remember { mutableStateOf<List<SubRoute>>(emptyList()) }
    var displayedSubRoute by remember { mutableStateOf<SubRoute?>(null) }
    var isSubRoutePopping by remember { mutableStateOf(false) }
    var playlistRefreshKey by remember { mutableIntStateOf(0) }
    var searchAutoFocus by remember { mutableStateOf(false) }
    var fullPlayerOpen by remember { mutableStateOf(false) }
    var showLoginSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistSheet by remember { mutableStateOf(false) }
    var pendingTrackForNewPlaylist by remember { mutableStateOf<Track?>(null) }
    var collectTrack by remember { mutableStateOf<Track?>(null) }
    var artistPickerList by remember { mutableStateOf<List<ArtistBrief>?>(null) }
    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var accountReady by remember { mutableStateOf(false) }
    var initialHeartTriggered by remember { mutableStateOf(false) }

    val currentTopSub = subRouteStack.lastOrNull()
    if (currentTopSub != null) {
        displayedSubRoute = currentTopSub
    }

    fun pushSubRoute(route: SubRoute) {
        if (subRouteStack.lastOrNull() == route) return
        isSubRoutePopping = false
        subRouteStack = subRouteStack + route
    }

    fun popSubRoute() {
        if (subRouteStack.isNotEmpty()) {
            isSubRoutePopping = true
            subRouteStack = subRouteStack.dropLast(1)
        }
    }

    fun clearSubRoutes() {
        isSubRoutePopping = true
        subRouteStack = emptyList()
    }

    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                searchAutoFocus = false
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activeTab, subRouteStack.size, fullPlayerOpen) {
        if (activeTab != MainTab.SEARCH || subRouteStack.isNotEmpty() || fullPlayerOpen) {
            searchAutoFocus = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    fun openArtistPage(artist: ArtistBrief) {
        fullPlayerOpen = false
        pushSubRoute(SubRoute.ArtistDetail(artist))
    }

    fun openArtistFromTrack(track: Track) {
        scope.launch {
            val artists = repository.resolveArtistsForTrack(track)
            when {
                artists.isEmpty() -> playerController.emitToast("暂未找到相关歌手")
                artists.size == 1 -> openArtistPage(artists.first())
                else -> artistPickerList = artists
            }
        }
    }

    fun requestCollectToPlaylist(track: Track) {
        if (userProfile == null) {
            showLoginSheet = true
        } else {
            collectTrack = track
        }
    }

    // 仅冷启动首次进入未挂载页面时显示圆圈加载（幕后预热缓存并完成首帧布局后再淡入）；
    // 已缓存挂载过的页面直接跳过加载动画，纯 GPU 淡入淡出秒切
    LaunchedEffect(activeTab) {
        if (displayedTab != activeTab) {
            val isFirstMount = !mountedTabs.contains(activeTab)
            if (isFirstMount) {
                tabReady = false
                delay(140L)
                when (activeTab) {
                    MainTab.DISCOVER -> {
                        val loggedIn = userProfile != null
                        if (repository.peekDiscoverCache(loggedIn) == null) {
                            val disk = repository.loadDiscoverSnapshot(loggedIn)
                            if (disk == null || disk.data.cards.isEmpty()) {
                                repository.refreshDiscoverData(loggedIn, forceRefresh = false)
                            }
                        }
                    }

                    MainTab.SEARCH -> {
                        if (repository.peekHotSearchList() == null) {
                            repository.loadHotSearchSnapshot()
                        }
                    }

                    else -> Unit
                }
                displayedTab = activeTab
                mountedTabs = mountedTabs + activeTab
                withFrameNanos {}
                withFrameNanos {}
                delay(80L)
                tabReady = true
            } else {
                displayedTab = activeTab
                tabReady = true
            }
        } else if (!tabReady) {
            tabReady = true
        }
    }

    // 系统返回键：优先收起全屏播放页，其次按二级页面回退栈逐级向右滑出返回
    BackHandler(enabled = fullPlayerOpen || subRouteStack.isNotEmpty()) {
        if (fullPlayerOpen) {
            fullPlayerOpen = false
        } else {
            popSubRoute()
        }
    }

    LaunchedEffect(Unit) {
        playerController.connectIfNeeded()
        repository.refreshAccountState()
        accountReady = true
    }

    // 首次冷启动：登录态就绪后无缝自动开播心动推歌流
    LaunchedEffect(accountReady) {
        if (accountReady && !initialHeartTriggered) {
            initialHeartTriggered = true
            if (playerController.uiState.value.currentTrack == null) {
                playerController.startInfiniteHeartStream(forceRefresh = false)
            }
        }
    }

    LaunchedEffect(Unit) {
        playerController.toastEvents.collect { msg ->
            toastMsg = msg
            delay(2200L)
            if (toastMsg == msg) toastMsg = null
        }
    }

    CloudPulseTheme(themeMode = themeMode) {
        val colors = LocalCloudPulseColors.current
        val isHeartPageVisible = activeTab == MainTab.HEART && subRouteStack.isEmpty()
        val isDarkScreen = colors.isDark || fullPlayerOpen

        // 动态适配状态栏文字/图标颜色（深色背景、心动页、全屏播放页一律纯白图标）
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDarkScreen
                controller.isAppearanceLightNavigationBars = !isDarkScreen
            }
        }

        val bgBackdrop = rememberLayerBackdrop {
            drawRect(colors.background)
            drawContent()
        }
        val subBgBackdrop = rememberLayerBackdrop {
            drawRect(colors.background)
            drawContent()
        }
        val mainBackdrop = rememberLayerBackdrop {
            drawRect(colors.background)
            drawContent()
        }

        val subOverlayProgress by animateFloatAsState(
            targetValue = if (subRouteStack.isNotEmpty()) 1f else 0f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            label = "subOverlayProgress"
        )
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(LocalDensity.current).toFloat()

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = remember(maxWidth, maxHeight) {
                computeAdaptiveLayout(maxWidth.value, maxHeight.value)
            }
            val railOffset = adaptive.railWidth
            val useRail = adaptive.useNavigationRail

            CompositionLocalProvider(LocalAdaptiveLayout provides adaptive) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 底层背景 + 主页面内容注册为外层悬浮控件的 Liquid Glass 采样源
            Box(
                modifier = Modifier
                    .layerBackdrop(mainBackdrop)
                    .fillMaxSize()
            ) {
                // 仅背景层注册为 bgBackdrop，供页面内部控件安全采样，杜绝 GraphicsLayer 自引用崩溃
                Box(
                    modifier = Modifier
                        .layerBackdrop(bgBackdrop)
                        .fillMaxSize()
                ) {
                    val mainForceFluid = effectiveBackgroundConfig.keepFluidOnPlayer &&
                        displayedTab == MainTab.HEART &&
                        subRouteStack.isEmpty()
                    AppBackgroundLayer(
                        fluidColorsProvider = { fluidColorsState.value },
                        config = effectiveBackgroundConfig,
                        items = customBackgrounds,
                        store = container.customBackgroundStore,
                        forceFluid = mainForceFluid,
                        isActive = !fullPlayerOpen && positioningBackgroundItem == null && subOverlayProgress < 0.98f,
                        blobAlpha = 0.72f
                    )
                }

                // 底层四主 Tab 常驻缓存 + 就绪后淡入淡出：
                // 大屏模式下自动让出左侧导航栏空间，手机端 0dp 偏移保持原样
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = railOffset)
                        .graphicsLayer {
                            translationX = -size.width * 0.16f * subOverlayProgress
                            val scale = 1f - 0.03f * subOverlayProgress
                            scaleX = scale
                            scaleY = scale
                        }
                        .bottomNavFadeMask(
                            navBarBottomPx = navBarBottomPx,
                            enabled = { !useRail },
                            fadeHeightDp = { if (displayedTab == MainTab.HEART) 16f else 58f }
                        )
                ) {
                    MainTab.entries.forEach { tab ->
                        if (mountedTabs.contains(tab)) {
                            val isCurrentDisplayed = displayedTab == tab
                            val targetAlpha = if (isCurrentDisplayed && tabReady) 1f else 0f
                            val tabAlpha by animateFloatAsState(
                                targetValue = targetAlpha,
                                animationSpec = tween(
                                    durationMillis = if (targetAlpha > 0f) 260 else 160,
                                    easing = FastOutSlowInEasing
                                ),
                                label = "tabFade_${tab.name}"
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(if (isCurrentDisplayed) 1f else 0f)
                                    .layout { measurable, constraints ->
                                        val placeable = measurable.measure(constraints)
                                        layout(placeable.width, placeable.height) {
                                            if (isCurrentDisplayed || tabAlpha > 0.005f) {
                                                placeable.placeRelative(0, 0)
                                            }
                                        }
                                    }
                                    .graphicsLayer {
                                        alpha = if (tabAlpha <= 0.005f) 0f else tabAlpha
                                    }
                            ) {
                                when (tab) {
                                    MainTab.HEART -> HeartTabScreen(
                                        backdrop = bgBackdrop,
                                        playerState = playerState,
                                        audioQuality = audioQuality,
                                        showTranslation = showTranslation,
                                        equalizerConfig = equalizerConfig,
                                        soundEffectConfig = soundEffectConfig,
                                        customImpulses = customImpulses,
                                        likedIds = likedIds,
                                        downloadedIds = downloadedIds,
                                        downloadingIds = downloadingIds,
                                        repository = repository,
                                        preferences = preferences,
                                        playerController = playerController,
                                        equalizerProcessor = container.equalizerProcessor,
                                        soundEffectProcessor = container.soundEffectProcessor,
                                        impulseResponseStore = container.impulseResponseStore,
                                        isVisible = isCurrentDisplayed && subRouteStack.isEmpty() && !fullPlayerOpen,
                                        onToggleLike = { trackId ->
                                            val targetTrack = playerState.currentTrack?.takeIf { it.id == trackId }
                                                ?: playerState.queue.firstOrNull { it.id == trackId }
                                            if (userProfile == null) {
                                                showLoginSheet = true
                                            } else if (targetTrack != null) {
                                                scope.launch {
                                                    val res = repository.toggleLike(targetTrack)
                                                    playerController.emitToast(
                                                        res.fold(
                                                            onSuccess = { r ->
                                                                when {
                                                                    r.liked && r.isLocalOnly -> "已加入「我喜欢的音乐」（本地红心）"
                                                                    r.liked -> "已加入「我喜欢的音乐」"
                                                                    else -> "已取消红心"
                                                                }
                                                            },
                                                            onFailure = { err ->
                                                                "收藏失败：${err.message ?: "请稍后重试"}"
                                                            }
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        onOpenTrackArtist = { openArtistFromTrack(it) },
                                        onCollectToPlaylist = { requestCollectToPlaylist(it) }
                                    )

                                    MainTab.DISCOVER -> DiscoverScreen(
                                        backdrop = bgBackdrop,
                                        repository = repository,
                                        isLoggedIn = userProfile != null,
                                        isVisible = isCurrentDisplayed && subRouteStack.isEmpty() && !fullPlayerOpen,
                                        onQuickSearchClick = {
                                            activeTab = MainTab.SEARCH
                                            searchAutoFocus = true
                                        },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onPlaySingleTrack = { track, label -> playerController.playSingleTrack(track, label) },
                                        onStartRoam = {
                                            activeTab = MainTab.HEART
                                            playerController.startInfiniteHeartStream(
                                                subMode = HeartSubMode.PERSONAL_FM,
                                                forceRefresh = true
                                            )
                                        },
                                        onOpenPlaylist = { pushSubRoute(SubRoute.PlaylistDetail(it, false)) },
                                        onOpenArtist = { pushSubRoute(SubRoute.ArtistDetail(it)) },
                                        onOpenAlbum = { pushSubRoute(SubRoute.AlbumDetail(it)) },
                                        onRequireLogin = { showLoginSheet = true }
                                    )

                                    MainTab.SEARCH -> SearchScreen(
                                        backdrop = bgBackdrop,
                                        repository = repository,
                                        isVisible = isCurrentDisplayed && subRouteStack.isEmpty() && !fullPlayerOpen,
                                        autoFocus = searchAutoFocus && isCurrentDisplayed && subRouteStack.isEmpty() && !fullPlayerOpen,
                                        onAutoFocusConsumed = { searchAutoFocus = false },
                                        currentTrackId = playerState.currentTrack?.id,
                                        downloadedIds = downloadedIds,
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onOpenPlaylist = { pushSubRoute(SubRoute.PlaylistDetail(it, false)) },
                                        onOpenArtist = { pushSubRoute(SubRoute.ArtistDetail(it)) },
                                        onTrackMoreClick = { actionTrack = it }
                                    )

                                    MainTab.LIBRARY -> LibraryScreen(
                                        backdrop = bgBackdrop,
                                        repository = repository,
                                        preferredQuality = audioQuality,
                                        onOpenLogin = { showLoginSheet = true },
                                        onOpenRecentPlays = { pushSubRoute(SubRoute.RecentPlays) },
                                        onOpenStats = { pushSubRoute(SubRoute.Stats) },
                                        onOpenDownloads = { pushSubRoute(SubRoute.Downloads) },
                                        onOpenSettings = { pushSubRoute(SubRoute.Settings) },
                                        onOpenLikedPlaylist = { pl -> pushSubRoute(SubRoute.PlaylistDetail(pl, true)) },
                                        onStartHeartMode = {
                                            activeTab = MainTab.HEART
                                            playerController.startHeartMode()
                                        },
                                        onOpenPlaylist = { pl -> pushSubRoute(SubRoute.PlaylistDetail(pl, false)) },
                                        onCreatePlaylistClick = {
                                            pendingTrackForNewPlaylist = null
                                            showCreatePlaylistSheet = true
                                        }
                                    )
                                }
                                // 正在淡出或加载过渡中的页面屏蔽一切手势响应，防止误触
                                if (!isCurrentDisplayed || !tabReady) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                                        event.changes.forEach { it.consume() }
                                                    }
                                                }
                                            }
                                    )
                                }
                            }
                        }
                    }
                }

                // 切页极简圆圈加载动画（旧页淡出时柔和淡入，目标页就绪后平滑淡出）
                AnimatedVisibility(
                    visible = !tabReady && subRouteStack.isEmpty(),
                    enter = fadeIn(animationSpec = tween(durationMillis = 150)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 180)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(start = railOffset)
                ) {
                    CircularProgressIndicator(
                        color = colors.fg.copy(alpha = 0.78f),
                        trackColor = colors.fg.copy(alpha = 0.14f),
                        strokeWidth = 2.4.dp,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // 底层景深柔光压暗遮罩（增强前后页面的立体层级感）
                if (subOverlayProgress > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = railOffset)
                            .background(
                                Color.Black.copy(
                                    alpha = (if (colors.isDark) 0.36f else 0.14f) * subOverlayProgress
                                )
                            )
                    )
                }

                // 二级页面回退栈层（歌单详情、歌手主页、专辑详情、听歌排行、离线下载、设置）：
                // 进入时从右侧滑入，返回时向右滑出；大屏下位于侧边导航栏右侧，随时可切回一级模块
                AnimatedVisibility(
                    visible = subRouteStack.isNotEmpty(),
                    enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                        initialOffsetX = { fullWidth -> fullWidth }
                    ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                    exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                        targetOffsetX = { fullWidth -> fullWidth }
                    ) + fadeOut(animationSpec = tween(durationMillis = 200)),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = railOffset)
                ) {
                    val currentSub = displayedSubRoute
                    if (currentSub != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                )
                        ) {
                            // 独立不透明背景层，防止滑动转场时与底层页面内容重影穿帮
                            Box(
                                modifier = Modifier
                                    .layerBackdrop(subBgBackdrop)
                                    .fillMaxSize()
                            ) {
                                AppBackgroundLayer(
                                    fluidColorsProvider = { fluidColorsState.value },
                                    config = effectiveBackgroundConfig,
                                    items = customBackgrounds,
                                    store = container.customBackgroundStore,
                                    forceFluid = false,
                                    isActive = !fullPlayerOpen && positioningBackgroundItem == null,
                                    blobAlpha = 0.72f
                                )
                            }

                            AnimatedContent(
                                targetState = currentSub,
                                transitionSpec = {
                                    if (isSubRoutePopping) {
                                        (slideInHorizontally(
                                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                            initialOffsetX = { -it / 4 }
                                        ) + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(
                                                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                                targetOffsetX = { it }
                                            ) + fadeOut(tween(180)))
                                    } else {
                                        (slideInHorizontally(
                                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                            initialOffsetX = { it }
                                        ) + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(
                                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                                targetOffsetX = { -it / 4 }
                                            ) + fadeOut(tween(180)))
                                    }
                                },
                                label = "subRouteStackTransition",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .bottomNavFadeMask(
                                        navBarBottomPx = navBarBottomPx,
                                        enabled = { !useRail },
                                        fadeHeightDp = { 58f }
                                    )
                            ) { sub ->
                                when (sub) {
                                    is SubRoute.PlaylistDetail -> PlaylistDetailScreen(
                                        backdrop = subBgBackdrop,
                                        playlist = sub.playlist,
                                        isLikedPlaylist = sub.isLiked,
                                        repository = repository,
                                        isLoggedIn = userProfile != null,
                                        currentTrackId = playerState.currentTrack?.id,
                                        downloadedIds = downloadedIds,
                                        tracksRefreshKey = playlistRefreshKey,
                                        onBack = { popSubRoute() },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onStartHeartMode = {
                                            clearSubRoutes()
                                            activeTab = MainTab.HEART
                                            playerController.startHeartMode()
                                        },
                                        onTrackMoreClick = { actionTrack = it },
                                        onDeletePlaylist = { pl ->
                                            scope.launch {
                                                val res = repository.deletePlaylist(pl.id)
                                                res.onSuccess {
                                                    playerController.emitToast("已删除歌单「${pl.name}」")
                                                    popSubRoute()
                                                }.onFailure { err ->
                                                    playerController.emitToast(err.message ?: "删除失败")
                                                }
                                            }
                                        },
                                        onRequireLogin = { showLoginSheet = true },
                                        onToast = { playerController.emitToast(it) }
                                    )

                                    is SubRoute.ArtistDetail -> ArtistDetailScreen(
                                        backdrop = subBgBackdrop,
                                        artist = sub.artist,
                                        repository = repository,
                                        isLoggedIn = userProfile != null,
                                        currentTrackId = playerState.currentTrack?.id,
                                        downloadedIds = downloadedIds,
                                        onBack = { popSubRoute() },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onOpenAlbum = { album -> pushSubRoute(SubRoute.AlbumDetail(album)) },
                                        onTrackMoreClick = { actionTrack = it },
                                        onRequireLogin = { showLoginSheet = true },
                                        onToast = { playerController.emitToast(it) }
                                    )

                                    is SubRoute.AlbumDetail -> AlbumDetailScreen(
                                        backdrop = subBgBackdrop,
                                        album = sub.album,
                                        repository = repository,
                                        currentTrackId = playerState.currentTrack?.id,
                                        downloadedIds = downloadedIds,
                                        onBack = { popSubRoute() },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onOpenArtist = { artist -> pushSubRoute(SubRoute.ArtistDetail(artist)) },
                                        onTrackMoreClick = { actionTrack = it }
                                    )

                                    SubRoute.RecentPlays -> RecentPlaysScreen(
                                        backdrop = subBgBackdrop,
                                        repository = repository,
                                        currentTrackId = playerState.currentTrack?.id,
                                        downloadedIds = downloadedIds,
                                        onBack = { popSubRoute() },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onTrackMoreClick = { actionTrack = it }
                                    )

                                    SubRoute.Stats -> ListeningStatsScreen(
                                        backdrop = subBgBackdrop,
                                        repository = repository,
                                        currentTrackId = playerState.currentTrack?.id,
                                        downloadedIds = downloadedIds,
                                        onBack = { popSubRoute() },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                                        onTrackMoreClick = { actionTrack = it }
                                    )

                                    SubRoute.Downloads -> DownloadsScreen(
                                        backdrop = subBgBackdrop,
                                        repository = repository,
                                        currentTrackId = playerState.currentTrack?.id,
                                        onBack = { popSubRoute() },
                                        onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) }
                                    )

                                    SubRoute.Settings -> SettingsScreen(
                                        backdrop = subBgBackdrop,
                                        repository = repository,
                                        preferences = preferences,
                                        equalizerProcessor = container.equalizerProcessor,
                                        soundEffectProcessor = container.soundEffectProcessor,
                                        impulseResponseStore = container.impulseResponseStore,
                                        customBackgroundStore = container.customBackgroundStore,
                                        customBackgroundConfig = effectiveBackgroundConfig,
                                        customBackgrounds = customBackgrounds,
                                        fluidColors = fluidColorsState.value,
                                        themeMode = themeMode,
                                        audioQuality = audioQuality,
                                        reopenBackgroundSheetNonce = reopenBackgroundSheetNonce,
                                        onOpenPositionEditor = { item -> positioningBackgroundItem = item },
                                        onPreviewBackgroundConfig = { previewBackgroundConfig = it },
                                        onBack = { popSubRoute() },
                                        onOpenLogin = { showLoginSheet = true },
                                        onToast = { playerController.emitToast(it) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 悬浮迷你播放条：手机贴于底部导航栏上方全宽；大屏在主内容区底部居中限宽悬浮并附带切歌键
            val playingTrack = playerState.currentTrack
            AnimatedVisibility(
                visible = playingTrack != null && !isHeartPageVisible,
                enter = fadeIn(animationSpec = tween(durationMillis = 340, delayMillis = 70)) +
                    slideInVertically(
                        animationSpec = tween(durationMillis = 340, delayMillis = 70, easing = FastOutSlowInEasing),
                        initialOffsetY = { it / 3 }
                    ),
                exit = fadeOut(animationSpec = tween(durationMillis = 250)) +
                    slideOutVertically(
                        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
                        targetOffsetY = { it / 3 }
                    ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(
                        start = if (useRail) railOffset + 20.dp else 16.dp,
                        end = if (useRail) 20.dp else 16.dp,
                        bottom = if (useRail) 14.dp else 60.dp
                    )
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    playingTrack?.let { currentPlaying ->
                        LiquidMiniPlayerBar(
                            backdrop = mainBackdrop,
                            track = currentPlaying,
                            isPlaying = playerState.isPlaying,
                            isLiked = likedIds.contains(currentPlaying.id),
                            playMode = playerState.playMode,
                            positionFlow = playerController.positionMs,
                            durationMs = playerState.durationMs,
                            onClick = { fullPlayerOpen = true },
                            onToggleLike = {
                                if (userProfile == null) {
                                    showLoginSheet = true
                                } else {
                                    scope.launch {
                                        val res = repository.toggleLike(currentPlaying)
                                        playerController.emitToast(
                                            res.fold(
                                                onSuccess = { r ->
                                                    when {
                                                        r.liked && r.isLocalOnly -> "已加入「我喜欢的音乐」（本地红心）"
                                                        r.liked -> "已加入「我喜欢的音乐」"
                                                        else -> "已取消红心"
                                                    }
                                                },
                                                onFailure = { err ->
                                                    "收藏失败：${err.message ?: "请稍后重试"}"
                                                }
                                            )
                                        )
                                    }
                                }
                            },
                            onTogglePlay = { playerController.togglePlayPause() },
                            showTransportControls = useRail,
                            onPrev = { playerController.playPrev() },
                            onNext = { playerController.playNext() },
                            modifier = if (useRail) Modifier.widthIn(max = 560.dp) else Modifier
                        )
                    }
                }
            }

            // 响应式主导航：手机保持极简通栏底部导航，大屏切换为左侧悬浮液态玻璃导航栏
            if (useRail) {
                LiquidNavigationRail(
                    backdrop = mainBackdrop,
                    activeTab = activeTab,
                    expanded = adaptive.useExpandedRail,
                    onSelectTab = { tab ->
                        activeTab = tab
                        clearSubRoutes()
                    },
                    modifier = Modifier.align(Alignment.CenterStart)
                )
            } else {
                BottomTabBar(
                    activeTab = activeTab,
                    onSelectTab = { tab ->
                        activeTab = tab
                        clearSubRoutes()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            // 全屏自定义背景位置与缩放手势调整浮层
            var lastPositioningItem by remember { mutableStateOf<CustomBackgroundItem?>(null) }
            if (positioningBackgroundItem != null) {
                lastPositioningItem = positioningBackgroundItem
            }
            AnimatedVisibility(
                visible = positioningBackgroundItem != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                val editingItem = positioningBackgroundItem ?: lastPositioningItem
                if (editingItem != null) {
                    val latestItem = customBackgrounds.firstOrNull { it.id == editingItem.id } ?: editingItem
                    CustomBackgroundPositionOverlay(
                        item = latestItem,
                        config = effectiveBackgroundConfig,
                        allItems = customBackgrounds,
                        fluidColorsProvider = { fluidColorsState.value },
                        store = container.customBackgroundStore,
                        onCancel = {
                            positioningBackgroundItem = null
                            reopenBackgroundSheetNonce++
                        },
                        onConfirm = { newScale, newOffsetX, newOffsetY ->
                            scope.launch {
                                preferences.updateCustomBackgroundTransform(
                                    backgroundId = latestItem.id,
                                    scale = newScale,
                                    offsetX = newOffsetX,
                                    offsetY = newOffsetY
                                )
                            }
                            positioningBackgroundItem = null
                            reopenBackgroundSheetNonce++
                            playerController.emitToast("已保存背景位置与缩放")
                        }
                    )
                }
            }

            // 全屏沉浸式播放页
            AnimatedVisibility(
                visible = fullPlayerOpen && playerState.currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                val cur = playerState.currentTrack
                if (cur != null) {
                    FullPlayerScreen(
                        playerState = playerState,
                        fluidColorsProvider = { fluidColorsState.value },
                        customBackgroundConfig = effectiveBackgroundConfig,
                        customBackgrounds = customBackgrounds,
                        customBackgroundStore = container.customBackgroundStore,
                        audioQuality = audioQuality,
                        showTranslation = showTranslation,
                        equalizerConfig = equalizerConfig,
                        soundEffectConfig = soundEffectConfig,
                        customImpulses = customImpulses,
                        isLiked = likedIds.contains(cur.id),
                        isDownloaded = downloadedIds.contains(cur.id),
                        isDownloading = downloadingIds.contains(cur.id),
                        repository = repository,
                        preferences = preferences,
                        playerController = playerController,
                        equalizerProcessor = container.equalizerProcessor,
                        soundEffectProcessor = container.soundEffectProcessor,
                        impulseResponseStore = container.impulseResponseStore,
                        onCollapse = { fullPlayerOpen = false },
                        onToggleLike = {
                            if (userProfile == null) {
                                showLoginSheet = true
                            } else {
                                scope.launch {
                                    val res = repository.toggleLike(cur)
                                    playerController.emitToast(
                                        res.fold(
                                            onSuccess = { r ->
                                                when {
                                                    r.liked && r.isLocalOnly -> "已加入「我喜欢的音乐」（本地红心）"
                                                    r.liked -> "已加入「我喜欢的音乐」"
                                                    else -> "已取消红心"
                                                }
                                            },
                                            onFailure = { err ->
                                                "收藏失败：${err.message ?: "请稍后重试"}"
                                            }
                                        )
                                    )
                                }
                            }
                        },
                        onOpenTrackArtist = { openArtistFromTrack(it) },
                        onCollectToPlaylist = { requestCollectToPlaylist(it) }
                    )
                }
            }

            // 顶部 Liquid Glass 轻提示 Toast
            AnimatedVisibility(
                visible = toastMsg != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(start = if (useRail && !fullPlayerOpen) railOffset else 0.dp, top = 12.dp)
            ) {
                toastMsg?.let { msg ->
                    Box(
                        modifier = Modifier
                            .liquidGlass(mainBackdrop, CircleShape, colors.glassSurfaceTint, 18f, 16f, 32f)
                            .clip(CircleShape)
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(msg, color = colors.fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

        }

        // 单曲更多操作弹窗
        actionTrack?.let { t ->
            val currentOwnedPlaylist = (currentTopSub as? SubRoute.PlaylistDetail)
                ?.takeIf { it.playlist.isMine && !it.isLiked }
                ?.playlist
            ModalBottomSheet(
                onDismissRequest = { actionTrack = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                sheetMaxWidth = adaptive.sheetMaxWidth,
                containerColor = Color(0xF2141722),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(t.title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("${t.artist} · ${t.album}", color = Color.White.copy(0.6f), fontSize = 12.5.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionChip("下一首播放", Modifier.weight(1f)) {
                            playerController.enqueueNext(t)
                            actionTrack = null
                        }
                        ActionChip("相似歌曲接力", Modifier.weight(1f)) {
                            scope.launch {
                                val sims = repository.getSimilarSongs(t.id)
                                playerController.playSimilarRelay(t, sims)
                            }
                            actionTrack = null
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionChip("收藏到歌单", Modifier.weight(1f)) {
                            actionTrack = null
                            requestCollectToPlaylist(t)
                        }
                        ActionChip("查看歌手", Modifier.weight(1f)) {
                            actionTrack = null
                            openArtistFromTrack(t)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionChip("离线下载 (${audioQuality.label})", Modifier.weight(1f)) {
                            scope.launch {
                                val res = repository.downloadTrack(t, audioQuality)
                                playerController.emitToast(if (res.isSuccess) "已离线保存「${t.title}」" else "下载失败")
                            }
                            actionTrack = null
                        }
                        ActionChip(if (likedIds.contains(t.id)) "取消红心" else "加入我喜欢", Modifier.weight(1f)) {
                            if (userProfile == null) {
                                showLoginSheet = true
                            } else {
                                scope.launch {
                                    val res = repository.toggleLike(t)
                                    playerController.emitToast(
                                        res.fold(
                                            onSuccess = { r ->
                                                when {
                                                    r.liked && r.isLocalOnly -> "已加入「我喜欢的音乐」（本地红心）"
                                                    r.liked -> "已加入「我喜欢的音乐」"
                                                    else -> "已取消红心"
                                                }
                                            },
                                            onFailure = { err ->
                                                "收藏失败：${err.message ?: "请稍后重试"}"
                                            }
                                        )
                                    )
                                }
                            }
                            actionTrack = null
                        }
                    }
                    if (currentOwnedPlaylist != null) {
                        ActionChip(
                            label = "从「${currentOwnedPlaylist.name}」移除",
                            modifier = Modifier.fillMaxWidth(),
                            textColor = Color(0xFFFB7185)
                        ) {
                            actionTrack = null
                            scope.launch {
                                val res = repository.removeTrackFromPlaylist(currentOwnedPlaylist.id, t.id)
                                res.onSuccess {
                                    playlistRefreshKey++
                                    playerController.emitToast("已从歌单移除「${t.title}」")
                                }.onFailure { err ->
                                    playerController.emitToast(err.message ?: "移除失败")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 收藏到歌单弹窗
        collectTrack?.let { t ->
            val myPlaylists = remember(userPlaylists) { userPlaylists.filter { it.isMine } }
            ModalBottomSheet(
                onDismissRequest = { collectTrack = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                sheetMaxWidth = adaptive.sheetMaxWidth,
                containerColor = Color(0xF5141722),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("收藏到歌单", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${t.title} · ${t.artist}", color = Color.White.copy(0.6f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                collectTrack = null
                                pendingTrackForNewPlaylist = t
                                showCreatePlaylistSheet = true
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("新建歌单并加入", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }

                    if (myPlaylists.isEmpty()) {
                        Text(
                            text = "暂无自建歌单，可点上方直接新建",
                            color = Color.White.copy(0.55f),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 18.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = adaptive.sheetListMaxHeight),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(myPlaylists, key = { it.id }) { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.07f))
                                        .clickable {
                                            collectTrack = null
                                            scope.launch {
                                                val res = repository.addTrackToPlaylist(pl.id, t.id)
                                                res.onSuccess {
                                                    if ((currentTopSub as? SubRoute.PlaylistDetail)?.playlist?.id == pl.id) {
                                                        playlistRefreshKey++
                                                    }
                                                    playerController.emitToast("已加入「${pl.name}」")
                                                }.onFailure { err ->
                                                    playerController.emitToast(err.message ?: "收藏失败")
                                                }
                                            }
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = pl.coverUrl,
                                        contentDescription = pl.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.White.copy(alpha = 0.1f))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${pl.trackCount} 首", color = Color.White.copy(0.55f), fontSize = 12.sp)
                                    }
                                    Text("＋", color = Color.White.copy(0.75f), fontSize = 16.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 新建歌单弹窗（支持可选隐私歌单 & 携带单曲自动加入）
        if (showCreatePlaylistSheet) {
            var playlistName by remember { mutableStateOf("") }
            var isPrivate by remember { mutableStateOf(false) }
            var creating by remember { mutableStateOf(false) }

            fun submitCreate() {
                val trimmed = playlistName.trim()
                if (trimmed.isEmpty() || creating) return
                scope.launch {
                    creating = true
                    val res = repository.createPlaylist(trimmed, isPrivate)
                    res.onSuccess { created ->
                        val pending = pendingTrackForNewPlaylist
                        if (pending != null && created.id > 0L) {
                            val addRes = repository.addTrackToPlaylist(created.id, pending.id)
                            playerController.emitToast(
                                if (addRes.isSuccess) "已创建「${created.name}」并加入歌曲"
                                else "已创建「${created.name}」（加入歌曲失败：${addRes.exceptionOrNull()?.message.orEmpty()}）"
                            )
                        } else {
                            playerController.emitToast("已创建歌单「${created.name}」")
                        }
                        pendingTrackForNewPlaylist = null
                        showCreatePlaylistSheet = false
                    }.onFailure { err ->
                        playerController.emitToast(err.message ?: "创建歌单失败")
                    }
                    creating = false
                }
            }

            ModalBottomSheet(
                onDismissRequest = {
                    if (!creating) {
                        showCreatePlaylistSheet = false
                        pendingTrackForNewPlaylist = null
                    }
                },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                sheetMaxWidth = adaptive.sheetMaxWidth,
                containerColor = Color(0xF5141722),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("新建歌单", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    pendingTrackForNewPlaylist?.let { pending ->
                        Text(
                            text = "创建后将自动加入「${pending.title}」",
                            color = Color.White.copy(0.6f),
                            fontSize = 12.5.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        if (playlistName.isEmpty()) {
                            Text("输入歌单名称（例如：深夜循环）", color = Color.White.copy(0.45f), fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = playlistName,
                            onValueChange = { if (it.length <= 40) playlistName = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(Color.White),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitCreate() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { isPrivate = !isPrivate }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("设为隐私歌单", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("仅自己可见，不同步到公开主页", color = Color.White.copy(0.55f), fontSize = 11.5.sp)
                        }
                        Switch(
                            checked = isPrivate,
                            onCheckedChange = { isPrivate = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = Color(0xFFFB7185)
                            )
                        )
                    }

                    val canSubmit = playlistName.trim().isNotEmpty() && !creating
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(if (canSubmit) Color.White else Color.White.copy(alpha = 0.25f))
                            .clickable(enabled = canSubmit) { submitCreate() }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (creating) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text("创建歌单", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 多歌手合唱选择弹窗
        artistPickerList?.let { artists ->
            ModalBottomSheet(
                onDismissRequest = { artistPickerList = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                sheetMaxWidth = adaptive.sheetMaxWidth,
                containerColor = Color(0xF5141722),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("选择要查看的歌手", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    artists.forEach { artist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    artistPickerList = null
                                    openArtistPage(artist)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (artist.avatarUrl.isNotBlank()) {
                                AsyncImage(
                                    model = artist.avatarUrl,
                                    contentDescription = artist.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Person, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = artist.name,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text("›", color = Color.White.copy(0.6f), fontSize = 18.sp)
                        }
                    }
                }
            }
        }

        // 扫码登录 / Cookie 导入弹窗
        if (showLoginSheet) {
            ModalBottomSheet(
                onDismissRequest = { showLoginSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                sheetMaxWidth = adaptive.sheetMaxWidth,
                containerColor = Color(0xF5141722),
                contentColor = Color.White
            ) {
                LoginSheetContent(
                    repository = repository,
                    onLoginSuccess = { showLoginSheet = false },
                    onToast = { playerController.emitToast(it) }
                )
            }
        }
            }
        }
    }
}

@Composable
private fun ActionChip(
    label: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * 常驻底部渐隐蒙版：离屏合成层永久常驻不反复拆建，避免切入/切出心动页时的管线重建卡顿；
 * 导航栏区域完全透出原生流体背景，仅在 Draw 阶段按页面调整淡化高度（心动页 16dp 避开播控键，列表页 58dp 柔化迷你播放条下方）。
 */
private fun Modifier.bottomNavFadeMask(
    navBarBottomPx: Float,
    enabled: () -> Boolean = { true },
    fadeHeightDp: () -> Float = { 58f }
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (!enabled()) return@drawWithContent
        val h = size.height
        if (h > 1f) {
            val clearY = (h - navBarBottomPx - 52.dp.toPx()).coerceIn(0f, h)
            val fadeStartY = (clearY - fadeHeightDp().dp.toPx()).coerceIn(0f, clearY)
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black,
                    (fadeStartY / h).coerceIn(0f, 1f) to Color.Black,
                    (clearY / h).coerceIn(0f, 1f) to Color.Transparent,
                    1f to Color.Transparent
                ),
                blendMode = BlendMode.DstIn
            )
        }
    }
