package com.cloudpulse.music.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.cloudpulse.music.AppContainer
import com.cloudpulse.music.data.local.GlassThemeMode
import com.cloudpulse.music.data.model.AudioQuality
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.components.FluidMeshBackground
import com.cloudpulse.music.ui.components.LiquidJellyBottomNavBar
import com.cloudpulse.music.ui.components.LiquidMiniPlayerBar
import com.cloudpulse.music.ui.components.MainTab
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.screens.DiscoverScreen
import com.cloudpulse.music.ui.screens.DownloadsScreen
import com.cloudpulse.music.ui.screens.FullPlayerScreen
import com.cloudpulse.music.ui.screens.HeartTabScreen
import com.cloudpulse.music.ui.screens.LibraryScreen
import com.cloudpulse.music.ui.screens.ListeningStatsScreen
import com.cloudpulse.music.ui.screens.LoginSheetContent
import com.cloudpulse.music.ui.screens.PlaylistDetailScreen
import com.cloudpulse.music.ui.screens.SearchScreen
import com.cloudpulse.music.ui.screens.SettingsScreen
import com.cloudpulse.music.ui.theme.CloudPulseTheme
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.cloudpulse.music.ui.theme.rememberCoverFluidColors
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface SubRoute {
    data class PlaylistDetail(val playlist: Playlist, val isLiked: Boolean) : SubRoute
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
    val playerState by playerController.uiState.collectAsState()
    val userProfile by repository.userProfile.collectAsState()
    val likedIds by repository.likedTrackIds.collectAsState()
    val downloads by repository.observeDownloads().collectAsState(initial = emptyList())
    val downloadingIds by repository.downloadManager.downloadingIds.collectAsState()

    val downloadedIds = remember(downloads) { downloads.map { it.id }.toSet() }
    val fluidColors = rememberCoverFluidColors(playerState.currentTrack?.coverUrl)

    var activeTab by remember { mutableStateOf(MainTab.HEART) }
    var subRoute by remember { mutableStateOf<SubRoute?>(null) }
    var searchAutoFocus by remember { mutableStateOf(false) }
    var fullPlayerOpen by remember { mutableStateOf(false) }
    var showLoginSheet by remember { mutableStateOf(false) }
    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        playerController.connectIfNeeded()
        repository.refreshAccountState()
        // 首次启动登录态就绪后，若尚无正在播放的歌曲，自动进入心动推歌流并开播
        if (playerController.uiState.value.currentTrack == null) {
            playerController.startInfiniteHeartStream(forceRefresh = false)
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
        val isHeartPageVisible = activeTab == MainTab.HEART && subRoute == null
        val isDarkScreen = colors.isDark || isHeartPageVisible || fullPlayerOpen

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
        val mainBackdrop = rememberLayerBackdrop {
            drawRect(colors.background)
            drawContent()
        }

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
                    FluidMeshBackground(
                        fluidColors = fluidColors,
                        scrimColor = colors.scrim,
                        baseBackground = colors.background,
                        blobAlpha = if (colors.isDark) 0.62f else 0.36f
                    )
                }

                val currentSub = subRoute
                if (currentSub != null) {
                    when (currentSub) {
                        is SubRoute.PlaylistDetail -> PlaylistDetailScreen(
                            backdrop = bgBackdrop,
                            playlist = currentSub.playlist,
                            isLikedPlaylist = currentSub.isLiked,
                            repository = repository,
                            currentTrackId = playerState.currentTrack?.id,
                            downloadedIds = downloadedIds,
                            onBack = { subRoute = null },
                            onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                            onStartHeartMode = {
                                subRoute = null
                                activeTab = MainTab.HEART
                                playerController.startHeartMode()
                            },
                            onTrackMoreClick = { actionTrack = it }
                        )

                        SubRoute.Stats -> ListeningStatsScreen(
                            backdrop = bgBackdrop,
                            repository = repository,
                            currentTrackId = playerState.currentTrack?.id,
                            downloadedIds = downloadedIds,
                            onBack = { subRoute = null },
                            onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                            onTrackMoreClick = { actionTrack = it }
                        )

                        SubRoute.Downloads -> DownloadsScreen(
                            backdrop = bgBackdrop,
                            repository = repository,
                            currentTrackId = playerState.currentTrack?.id,
                            onBack = { subRoute = null },
                            onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) }
                        )

                        SubRoute.Settings -> SettingsScreen(
                            backdrop = bgBackdrop,
                            repository = repository,
                            preferences = preferences,
                            themeMode = themeMode,
                            audioQuality = audioQuality,
                            onBack = { subRoute = null },
                            onOpenLogin = { showLoginSheet = true },
                            onToast = { playerController.emitToast(it) }
                        )
                    }
                } else {
                    when (activeTab) {
                        MainTab.HEART -> HeartTabScreen(
                            backdrop = bgBackdrop,
                            playerState = playerState,
                            fluidColors = fluidColors,
                            audioQuality = audioQuality,
                            showTranslation = showTranslation,
                            likedIds = likedIds,
                            downloadedIds = downloadedIds,
                            downloadingIds = downloadingIds,
                            repository = repository,
                            preferences = preferences,
                            playerController = playerController,
                            onToggleLike = { trackId ->
                                if (userProfile == null) {
                                    showLoginSheet = true
                                } else {
                                    scope.launch {
                                        repository.toggleLike(trackId)
                                        playerController.emitToast(
                                            if (repository.likedTrackIds.value.contains(trackId)) "已加入「我喜欢的音乐」" else "已取消红心"
                                        )
                                    }
                                }
                            }
                        )

                        MainTab.DISCOVER -> DiscoverScreen(
                            backdrop = bgBackdrop,
                            repository = repository,
                            isLoggedIn = userProfile != null,
                            currentTrackId = playerState.currentTrack?.id,
                            downloadedIds = downloadedIds,
                            onQuickSearchClick = {
                                activeTab = MainTab.SEARCH
                                searchAutoFocus = true
                            },
                            onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                            onStartHeartMode = {
                                activeTab = MainTab.HEART
                                playerController.startHeartMode()
                            },
                            onOpenPlaylist = { subRoute = SubRoute.PlaylistDetail(it, false) },
                            onTrackMoreClick = { actionTrack = it },
                            onRequireLogin = { showLoginSheet = true }
                        )

                        MainTab.SEARCH -> SearchScreen(
                            backdrop = bgBackdrop,
                            repository = repository,
                            autoFocus = searchAutoFocus,
                            onAutoFocusConsumed = { searchAutoFocus = false },
                            currentTrackId = playerState.currentTrack?.id,
                            downloadedIds = downloadedIds,
                            onPlayTracks = { list, idx, label -> playerController.playQueue(list, idx, label) },
                            onOpenPlaylist = { subRoute = SubRoute.PlaylistDetail(it, false) },
                            onTrackMoreClick = { actionTrack = it }
                        )

                        MainTab.LIBRARY -> LibraryScreen(
                            backdrop = bgBackdrop,
                            repository = repository,
                            preferredQuality = audioQuality,
                            onOpenLogin = { showLoginSheet = true },
                            onOpenStats = { subRoute = SubRoute.Stats },
                            onOpenDownloads = { subRoute = SubRoute.Downloads },
                            onOpenSettings = { subRoute = SubRoute.Settings },
                            onOpenLikedPlaylist = { pl -> subRoute = SubRoute.PlaylistDetail(pl, true) },
                            onStartHeartMode = {
                                activeTab = MainTab.HEART
                                playerController.startHeartMode()
                            },
                            onOpenPlaylist = { pl -> subRoute = SubRoute.PlaylistDetail(pl, false) }
                        )
                    }
                }
            }

            // 悬浮控制层：分离式 Liquid Glass 双胶囊（心动页隐藏迷你播放条，仅保留四图标果冻导航）
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val playingTrack = playerState.currentTrack
                if (playingTrack != null && !isHeartPageVisible) {
                    LiquidMiniPlayerBar(
                        backdrop = mainBackdrop,
                        track = playingTrack,
                        isPlaying = playerState.isPlaying,
                        isLiked = likedIds.contains(playingTrack.id),
                        playMode = playerState.playMode,
                        positionFlow = playerController.positionMs,
                        durationMs = playerState.durationMs,
                        onClick = { fullPlayerOpen = true },
                        onToggleLike = {
                            if (userProfile == null) {
                                showLoginSheet = true
                            } else {
                                scope.launch {
                                    repository.toggleLike(playingTrack.id)
                                    playerController.emitToast(
                                        if (repository.likedTrackIds.value.contains(playingTrack.id)) "已加入「我喜欢的音乐」" else "已取消红心"
                                    )
                                }
                            }
                        },
                        onTogglePlay = { playerController.togglePlayPause() }
                    )
                }

                LiquidJellyBottomNavBar(
                    backdrop = mainBackdrop,
                    activeTab = activeTab,
                    onSelectTab = { tab ->
                        activeTab = tab
                        subRoute = null
                    },
                    forceDarkStyle = isHeartPageVisible
                )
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
                        fluidColors = fluidColors,
                        audioQuality = audioQuality,
                        showTranslation = showTranslation,
                        isLiked = likedIds.contains(cur.id),
                        isDownloaded = downloadedIds.contains(cur.id),
                        isDownloading = downloadingIds.contains(cur.id),
                        repository = repository,
                        preferences = preferences,
                        playerController = playerController,
                        onCollapse = { fullPlayerOpen = false },
                        onToggleLike = {
                            if (userProfile == null) {
                                showLoginSheet = true
                            } else {
                                scope.launch {
                                    repository.toggleLike(cur.id)
                                    playerController.emitToast(
                                        if (repository.likedTrackIds.value.contains(cur.id)) "已加入「我喜欢的音乐」" else "已取消红心"
                                    )
                                }
                            }
                        }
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
                    .padding(top = 12.dp)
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
            ModalBottomSheet(
                onDismissRequest = { actionTrack = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Color(0xF2141722),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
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
                                    repository.toggleLike(t.id)
                                    playerController.emitToast("已更新红心状态")
                                }
                            }
                            actionTrack = null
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

@Composable
private fun ActionChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
