package com.cloudpulse.music.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.cloudpulse.music.data.MusicRepository
import com.cloudpulse.music.data.local.GlassThemeMode
import com.cloudpulse.music.data.model.AlbumSummary
import com.cloudpulse.music.data.model.ArtistBrief
import com.cloudpulse.music.data.model.BannerTargetType
import com.cloudpulse.music.data.model.DiscoverBanner
import com.cloudpulse.music.data.model.DiscoverCard
import com.cloudpulse.music.data.model.DiscoverCardKind
import com.cloudpulse.music.data.model.DiscoverSnapshot
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.Playlist
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.components.BottomTabBar
import com.cloudpulse.music.ui.components.FluidMeshBackground
import com.cloudpulse.music.ui.components.LiquidMiniPlayerBar
import com.cloudpulse.music.ui.components.LiquidNavigationRail
import com.cloudpulse.music.ui.components.MainTab
import com.cloudpulse.music.ui.components.liquidGlass
import com.cloudpulse.music.ui.components.sizedImageUrl
import com.cloudpulse.music.ui.theme.AdaptiveCenteredPage
import com.cloudpulse.music.ui.theme.CloudPulseTheme
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.cloudpulse.music.ui.theme.computeAdaptiveLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private val cardPaletteCache = ConcurrentHashMap<String, Int>()

@Composable
fun DiscoverScreen(
    backdrop: Backdrop,
    repository: MusicRepository,
    isLoggedIn: Boolean,
    isVisible: Boolean = true,
    onQuickSearchClick: () -> Unit,
    onPlayTracks: (List<Track>, Int, String) -> Unit,
    onPlaySingleTrack: (Track, String) -> Unit,
    onStartRoam: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenArtist: (ArtistBrief) -> Unit,
    onOpenAlbum: (AlbumSummary) -> Unit,
    onRequireLogin: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val scope = rememberCoroutineScope()
    val initialMem = remember(isLoggedIn) { repository.peekDiscoverCache(isLoggedIn) }
    var snapshot by remember(isLoggedIn) { mutableStateOf(initialMem?.data ?: DiscoverSnapshot()) }
    var loading by remember(isLoggedIn) { mutableStateOf(initialMem == null || initialMem.data.cards.isEmpty()) }
    var manualRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(isLoggedIn) {
        val mem = repository.peekDiscoverCache(isLoggedIn)
        if (mem != null && mem.data.cards.isNotEmpty()) {
            snapshot = mem.data
            loading = false
            if (mem.isFresh) return@LaunchedEffect
        } else {
            val disk = repository.loadDiscoverSnapshot(isLoggedIn)
            if (disk != null && disk.data.cards.isNotEmpty()) {
                snapshot = disk.data
                loading = false
                if (disk.isFresh) return@LaunchedEffect
            }
        }
        snapshot = repository.refreshDiscoverData(isLoggedIn, forceRefresh = true)
        loading = false
    }

    fun handleBannerClick(banner: DiscoverBanner) {
        when (banner.targetType) {
            BannerTargetType.SONG -> {
                val embedded = banner.song
                if (embedded != null) {
                    onPlaySingleTrack(embedded, "正在播放 · 发现精选")
                } else {
                    scope.launch {
                        repository.getSongById(banner.targetId)?.let { fetched ->
                            onPlaySingleTrack(fetched, "正在播放 · 发现精选")
                        }
                    }
                }
            }

            BannerTargetType.ALBUM -> {
                onOpenAlbum(
                    AlbumSummary(
                        id = banner.targetId,
                        name = banner.typeTitle.ifBlank { "新碟首发" },
                        coverUrl = banner.imageUrl,
                        artistName = ""
                    )
                )
            }

            BannerTargetType.PLAYLIST -> {
                scope.launch {
                    val brief = repository.getPlaylistBrief(banner.targetId)
                        ?: Playlist(
                            id = banner.targetId,
                            name = banner.typeTitle.ifBlank { "精选歌单" },
                            coverUrl = banner.imageUrl,
                            creatorName = "网易云精选",
                            trackCount = 0
                        )
                    onOpenPlaylist(brief)
                }
            }
        }
    }

    fun handleCardClick(card: DiscoverCard) {
        when (card.kind) {
            DiscoverCardKind.ROAM -> onStartRoam()
            DiscoverCardKind.DAILY_SONGS -> {
                if (snapshot.dailySongs.isNotEmpty()) {
                    onPlayTracks(snapshot.dailySongs, 0, "正在播放 · 每日推荐")
                } else if (!isLoggedIn) {
                    onRequireLogin()
                }
            }

            DiscoverCardKind.NEW_SONGS -> {
                if (snapshot.newSongs.isNotEmpty()) {
                    onPlayTracks(snapshot.newSongs, 0, "正在播放 · 新歌新碟")
                }
            }

            DiscoverCardKind.PLAYLIST -> card.playlist?.let(onOpenPlaylist)
            DiscoverCardKind.ARTIST -> card.artist?.let(onOpenArtist)
            DiscoverCardKind.ALBUM -> card.album?.let(onOpenAlbum)
        }
    }

    DiscoverContent(
        backdrop = backdrop,
        snapshot = snapshot,
        loading = loading,
        manualRefreshing = manualRefreshing,
        isVisible = isVisible,
        onQuickSearchClick = onQuickSearchClick,
        onManualRefresh = {
            scope.launch {
                manualRefreshing = true
                snapshot = repository.refreshDiscoverData(isLoggedIn, forceRefresh = true)
                loading = false
                manualRefreshing = false
            }
        },
        onBannerClick = ::handleBannerClick,
        onCardClick = ::handleCardClick
    )
}

@Composable
internal fun DiscoverContent(
    backdrop: Backdrop,
    snapshot: DiscoverSnapshot,
    loading: Boolean,
    manualRefreshing: Boolean,
    isVisible: Boolean = true,
    onQuickSearchClick: () -> Unit,
    onManualRefresh: () -> Unit,
    onBannerClick: (DiscoverBanner) -> Unit,
    onCardClick: (DiscoverCard) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val gridColumns = adaptive.discoverGridColumns
    val cardSpacing = if (adaptive.isCompactWidth) 10.dp else 12.dp
    val cardHeight = when (gridColumns) {
        4 -> 116.dp
        3 -> 110.dp
        else -> 102.dp
    }
    val cardRows = remember(snapshot.cards, gridColumns) { snapshot.cards.chunked(gridColumns) }

    AdaptiveCenteredPage(maxWidth = 1120.dp) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = adaptive.discoverHorizontalPadding,
                end = adaptive.discoverHorizontalPadding,
                top = if (adaptive.isCompactWidth) 10.dp else 14.dp,
                bottom = adaptive.discoverBottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(cardSpacing)
        ) {
            // 1. 顶部快捷搜索胶囊栏 + 刷新按钮
            item(key = "discover_search_top") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .liquidGlass(
                                backdrop = backdrop,
                                shape = CircleShape,
                                blurRadiusPx = 14f,
                                refractionHeightPx = 14f,
                                refractionAmountPx = 28f
                            )
                            .clip(CircleShape)
                            .clickable(onClick = onQuickSearchClick)
                            .padding(horizontal = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = colors.fgMuted,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = snapshot.searchHint.ifBlank { "搜索单曲、歌手、歌单" },
                            color = colors.fgMuted,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .liquidGlass(
                                backdrop = backdrop,
                                shape = CircleShape,
                                blurRadiusPx = 14f,
                                refractionHeightPx = 14f,
                                refractionAmountPx = 28f
                            )
                            .clip(CircleShape)
                            .clickable(enabled = !manualRefreshing, onClick = onManualRefresh),
                        contentAlignment = Alignment.Center
                    ) {
                        if (manualRefreshing) {
                            CircularProgressIndicator(
                                color = colors.fg,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(17.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新发现页",
                                tint = colors.fgSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // 2. 顶部焦点轮播横幅 Banner（手机单页全宽，大屏固定舒适比例并预览下一张）
            if (snapshot.banners.isNotEmpty()) {
                item(key = "discover_banner_carousel") {
                    DiscoverBannerCarousel(
                        banners = snapshot.banners,
                        isVisible = isVisible,
                        onBannerClick = onBannerClick,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            // 3. 响应式圆角氛围色卡网格（2 / 3 / 4 列自适应）
            if (loading && cardRows.isEmpty()) {
                item(key = "discover_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = colors.fg, strokeWidth = 2.dp)
                    }
                }
            } else {
                items(
                    items = cardRows,
                    key = { row -> row.joinToString("_") { it.id } }
                ) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(cardSpacing)
                    ) {
                        for (colIdx in 0 until gridColumns) {
                            val card = row.getOrNull(colIdx)
                            if (card != null) {
                                DiscoverGridCard(
                                    card = card,
                                    cardHeight = cardHeight,
                                    onClick = { onCardClick(card) },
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

@Composable
private fun DiscoverBannerCarousel(
    banners: List<DiscoverBanner>,
    isVisible: Boolean = true,
    onBannerClick: (DiscoverBanner) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    val pagerState = rememberPagerState(pageCount = { banners.size })

    LaunchedEffect(banners.size, pagerState.isScrollInProgress, isVisible) {
        if (!isVisible || banners.size <= 1 || pagerState.isScrollInProgress) return@LaunchedEffect
        while (true) {
            delay(4800L)
            val next = (pagerState.currentPage + 1) % banners.size
            runCatching { pagerState.animateScrollToPage(next) }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isWideBanner = maxWidth >= 540.dp
        val shape = RoundedCornerShape(if (isWideBanner) 18.dp else 16.dp)

        if (!isWideBanner) {
            // 手机竖屏原版：全宽 2.48:1 焦点轮播
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.48f)
                    .clip(shape)
                    .background(colors.contentSurface)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    DiscoverBannerSlide(
                        banner = banners[page],
                        onClick = { onBannerClick(banners[page]) }
                    )
                }

                if (banners.size > 1) {
                    BannerDotIndicators(
                        count = banners.size,
                        current = pagerState.currentPage,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, bottom = 10.dp)
                    )
                }
            }
        } else if (banners.size == 1) {
            // 大屏单张 Banner：限宽防拉成巨幅图
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .height(216.dp)
                        .clip(shape)
                        .background(colors.contentSurface)
                ) {
                    DiscoverBannerSlide(
                        banner = banners.first(),
                        onClick = { onBannerClick(banners.first()) }
                    )
                }
            }
        } else {
            // 大屏多张 Banner：舒适高度 + 右侧自然露出下一张卡片预告
            val pageWidth = (maxWidth * 0.64f).coerceIn(380.dp, 540.dp)
            val bannerHeight = (pageWidth / 2.45f).coerceIn(170.dp, 218.dp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalPager(
                    state = pagerState,
                    pageSize = PageSize.Fixed(pageWidth),
                    pageSpacing = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(bannerHeight)
                ) { page ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(shape)
                            .background(colors.contentSurface)
                    ) {
                        DiscoverBannerSlide(
                            banner = banners[page],
                            onClick = { onBannerClick(banners[page]) }
                        )
                    }
                }
                BannerDotIndicators(
                    count = banners.size,
                    current = pagerState.currentPage,
                    activeColor = colors.fg.copy(alpha = 0.85f),
                    inactiveColor = colors.fgMuted.copy(alpha = 0.4f),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun DiscoverBannerSlide(
    banner: DiscoverBanner,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onClick)
    ) {
        if (banner.imageUrl.isNotBlank()) {
            AsyncImage(
                model = bannerImageUrl(banner.imageUrl),
                contentDescription = banner.typeTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFD9A796), Color(0xFFB57B68), Color(0xFF4A312C))
                        )
                    )
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(44.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x52000000))
                    )
                )
        )
        if (banner.typeTitle.isNotBlank()) {
            Text(
                text = banner.typeTitle,
                color = Color(0xFF1E293B),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = 7.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xEBFFFFFF))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun BannerDotIndicators(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White.copy(alpha = 0.95f),
    inactiveColor: Color = Color.White.copy(alpha = 0.42f)
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (idx in 0 until count) {
            val selected = idx == current
            Box(
                modifier = Modifier
                    .size(if (selected) 6.dp else 5.dp)
                    .clip(CircleShape)
                    .background(if (selected) activeColor else inactiveColor)
            )
        }
    }
}

@Composable
private fun DiscoverGridCard(
    card: DiscoverCard,
    cardHeight: Dp = 102.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val baseColor = rememberCardAtmosphereColor(card.coverUrl, card.fallbackColorArgb)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "cardScale_${card.id}"
    )

    val cardShape = RoundedCornerShape(14.dp)
    val titleShadow = remember {
        Shadow(
            color = Color(0x66000000),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f
        )
    }

    Box(
        modifier = modifier
            .height(cardHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(cardShape)
            .background(baseColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        // 右侧封面主体（约占右半侧 62% 宽度，左侧溶入提取的氛围主色）
        if (card.coverUrl.isNotBlank()) {
            AsyncImage(
                model = sizedImageUrl(card.coverUrl, 320),
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.62f)
                    .fillMaxHeight()
            )
        }

        // 水平渐变溶图遮罩：保证左侧纯色平滑过渡融入右侧封面图像
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to baseColor,
                        0.38f to baseColor.copy(alpha = 0.96f),
                        0.66f to baseColor.copy(alpha = 0.58f),
                        1.0f to baseColor.copy(alpha = 0.14f)
                    )
                )
        )

        // 底部轻暗角，确保浅色封面下白字依然清晰锐利
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(54.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x47000000))
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = titleShadow)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = card.subtitle,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = titleShadow)
            )
        }
    }
}

@Composable
private fun rememberCardAtmosphereColor(coverUrl: String, fallbackArgb: Long): Color {
    val context = LocalContext.current
    val fallbackInt = fallbackArgb.toInt()
    val cached = remember(coverUrl) {
        if (coverUrl.isBlank()) null else cardPaletteCache[coverUrl]
    }
    var targetArgb by remember(coverUrl, fallbackInt) {
        mutableStateOf(cached ?: fallbackInt)
    }

    LaunchedEffect(coverUrl) {
        if (coverUrl.isBlank()) return@LaunchedEffect
        cardPaletteCache[coverUrl]?.let {
            targetArgb = it
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val req = ImageRequest.Builder(context)
                    .data(sizedImageUrl(coverUrl, 120))
                    .allowHardware(false)
                    .size(96)
                    .build()
                val bmp: Bitmap = loader.execute(req).image?.toBitmap() ?: return@runCatching null
                val palette = Palette.from(bmp).maximumColorCount(12).generate()
                val raw = palette.getDarkVibrantColor(
                    palette.getMutedColor(
                        palette.getDominantColor(fallbackInt)
                    )
                )
                clampCardColorLuminance(raw)
            }.getOrNull()
        }
        if (extracted != null) {
            cardPaletteCache[coverUrl] = extracted
            targetArgb = extracted
        }
    }

    val animated by animateColorAsState(
        targetValue = Color(targetArgb),
        animationSpec = tween(durationMillis = 360),
        label = "cardTint"
    )
    return animated
}

private fun clampCardColorLuminance(argb: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(argb, hsl)
    // 适度保留色相与饱和度，压制过高的明度以确保白色文字高对比可读
    hsl[1] = hsl[1].coerceIn(0.18f, 0.72f)
    hsl[2] = hsl[2].coerceIn(0.14f, 0.36f)
    return ColorUtils.HSLToColor(hsl) or (0xFF shl 24)
}

private fun bannerImageUrl(rawUrl: String): String {
    if (rawUrl.isBlank() || !rawUrl.contains("music.126.net") || rawUrl.contains("param=")) {
        return rawUrl
    }
    val sep = if (rawUrl.contains('?')) '&' else '?'
    return "${rawUrl}${sep}param=1080y435"
}

@Composable
private fun DiscoverScreenPreviewScaffold(themeMode: GlassThemeMode) {
    val sampleSnapshot = remember {
        DiscoverSnapshot(
            searchHint = "粤语流行 精选",
            banners = listOf(
                DiscoverBanner("b1", "", "新碟首发", BannerTargetType.ALBUM, 1L),
                DiscoverBanner("b2", "", "新歌首发", BannerTargetType.SONG, 2L),
                DiscoverBanner("b3", "", "编辑精选", BannerTargetType.PLAYLIST, 3L)
            ),
            cards = listOf(
                DiscoverCard("c1", "漫游", "多样频道无限畅听", "", 0xFF0C4A6EL, DiscoverCardKind.ROAM),
                DiscoverCard("c2", "每日推荐", "从いのちの名前听起", "", 0xFF7A6848L, DiscoverCardKind.DAILY_SONGS),
                DiscoverCard("c3", "新歌新碟", "从Lil Tjay开始听", "", 0xFF14161DL, DiscoverCardKind.NEW_SONGS),
                DiscoverCard("c4", "黑胶VIP热歌榜", "我不难过 - 孙燕姿", "", 0xFF1E1A18L, DiscoverCardKind.PLAYLIST),
                DiscoverCard("c5", "孙燕姿", "冷门神曲收割机", "", 0xFF9E6F5CL, DiscoverCardKind.ARTIST),
                DiscoverCard("c6", "华语", "华语流行 音乐坐标", "", 0xFF64748BL, DiscoverCardKind.PLAYLIST),
                DiscoverCard("c7", "郭采洁", "从你喜欢的艺人开始听", "", 0xFF1F1B24L, DiscoverCardKind.ARTIST),
                DiscoverCard("c8", "国风榜", "天龙八部之宿敌 - 许嵩", "", 0xFF78350FL, DiscoverCardKind.PLAYLIST)
            )
        )
    }
    val sampleTrack = remember {
        Track(id = 1L, title = "沙龙", artist = "陈奕迅", album = "H3M", coverUrl = "", durationMs = 276_000L)
    }
    val posFlow = remember { MutableStateFlow(112_000L) }

    CloudPulseTheme(themeMode = themeMode) {
        val colors = LocalCloudPulseColors.current
        val bgBackdrop = rememberLayerBackdrop {
            drawRect(colors.background)
            drawContent()
        }
        val mainBackdrop = rememberLayerBackdrop {
            drawRect(colors.background)
            drawContent()
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = remember(maxWidth, maxHeight) {
                computeAdaptiveLayout(maxWidth.value, maxHeight.value)
            }
            CompositionLocalProvider(LocalAdaptiveLayout provides adaptive) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .layerBackdrop(mainBackdrop)
                            .fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .layerBackdrop(bgBackdrop)
                                .fillMaxSize()
                        ) {
                            FluidMeshBackground(
                                fluidColorsProvider = { FluidColors() },
                                scrimColor = colors.scrim,
                                baseBackground = colors.background,
                                blobAlpha = 0.65f
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = adaptive.railWidth)
                        ) {
                            DiscoverContent(
                                backdrop = bgBackdrop,
                                snapshot = sampleSnapshot,
                                loading = false,
                                manualRefreshing = false,
                                onQuickSearchClick = {},
                                onManualRefresh = {},
                                onBannerClick = {},
                                onCardClick = {}
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(
                                start = if (adaptive.useNavigationRail) adaptive.railWidth + 20.dp else 16.dp,
                                end = if (adaptive.useNavigationRail) 20.dp else 16.dp,
                                bottom = if (adaptive.useNavigationRail) 14.dp else 60.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        LiquidMiniPlayerBar(
                            backdrop = mainBackdrop,
                            track = sampleTrack,
                            isPlaying = false,
                            isLiked = true,
                            playMode = PlayMode.LOOP,
                            positionFlow = posFlow,
                            durationMs = sampleTrack.durationMs,
                            onClick = {},
                            onToggleLike = {},
                            onTogglePlay = {},
                            showTransportControls = adaptive.useNavigationRail,
                            onPrev = {},
                            onNext = {},
                            modifier = if (adaptive.useNavigationRail) Modifier.widthIn(max = 560.dp) else Modifier
                        )
                    }
                    if (adaptive.useNavigationRail) {
                        LiquidNavigationRail(
                            backdrop = mainBackdrop,
                            activeTab = MainTab.DISCOVER,
                            expanded = adaptive.useExpandedRail,
                            onSelectTab = {},
                            modifier = Modifier.align(Alignment.CenterStart)
                        )
                    } else {
                        BottomTabBar(
                            activeTab = MainTab.DISCOVER,
                            onSelectTab = {},
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "发现页 · 浅色", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DiscoverScreenLightPreview() {
    DiscoverScreenPreviewScaffold(GlassThemeMode.LIGHT)
}

@Preview(name = "发现页 · 深色", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DiscoverScreenDarkPreview() {
    DiscoverScreenPreviewScaffold(GlassThemeMode.DARK)
}

@Preview(name = "发现页 · 折叠屏展开", showBackground = true, widthDp = 720, heightDp = 840)
@Composable
private fun DiscoverScreenFoldablePreview() {
    DiscoverScreenPreviewScaffold(GlassThemeMode.DARK)
}

@Preview(name = "发现页 · 平板横屏深色", showBackground = true, widthDp = 1280, heightDp = 800)
@Composable
private fun DiscoverScreenTabletDarkPreview() {
    DiscoverScreenPreviewScaffold(GlassThemeMode.DARK)
}

@Preview(name = "发现页 · 平板横屏浅色", showBackground = true, widthDp = 1280, heightDp = 800)
@Composable
private fun DiscoverScreenTabletLightPreview() {
    DiscoverScreenPreviewScaffold(GlassThemeMode.LIGHT)
}
