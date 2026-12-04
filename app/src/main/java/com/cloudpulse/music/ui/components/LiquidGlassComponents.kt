package com.cloudpulse.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudpulse.music.data.model.PlayMode
import com.cloudpulse.music.data.model.Track
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

enum class MainTab(val title: String, val icon: ImageVector) {
    HEART("心动", Icons.Rounded.Favorite),
    DISCOVER("发现", Icons.Rounded.Explore),
    SEARCH("搜索", Icons.Rounded.Search),
    LIBRARY("音乐库", Icons.Rounded.LibraryMusic)
}

/**
 * 专辑封面流体渐变背景（预缓存径向光斑，仅在切歌换色过渡期重绘，静止时 0 帧率重绘，彻底释放 Backdrop 采样开销）。
 */
@Composable
fun FluidMeshBackground(
    fluidColors: FluidColors,
    scrimColor: Color,
    baseBackground: Color,
    blobAlpha: Float = 0.65f,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val c1 = Offset(w * 0.30f, h * 0.18f)
                val r1 = w * 0.85f
                val c2 = Offset(w * 0.78f, h * 0.48f)
                val r2 = w * 0.82f
                val c3 = Offset(w * 0.46f, h * 0.78f)
                val r3 = w * 0.90f
                val b1 = Brush.radialGradient(
                    colors = listOf(fluidColors.primary.copy(alpha = blobAlpha), Color.Transparent),
                    center = c1,
                    radius = r1
                )
                val b2 = Brush.radialGradient(
                    colors = listOf(fluidColors.secondary.copy(alpha = blobAlpha * 0.9f), Color.Transparent),
                    center = c2,
                    radius = r2
                )
                val b3 = Brush.radialGradient(
                    colors = listOf(fluidColors.accent.copy(alpha = blobAlpha * 0.78f), Color.Transparent),
                    center = c3,
                    radius = r3
                )
                onDrawBehind {
                    drawRect(baseBackground)
                    drawCircle(brush = b1, radius = r1, center = c1)
                    drawCircle(brush = b2, radius = r2, center = c2)
                    drawCircle(brush = b3, radius = r3, center = c3)
                    drawRect(scrimColor)
                }
            }
    )
}

/**
 * 为网易云图片直链追加按需裁剪尺寸参数，避免列表小缩略图下载解码数 MB 原图。
 */
fun sizedImageUrl(rawUrl: String, sizePx: Int): String {
    if (rawUrl.isBlank() || sizePx <= 0) return rawUrl
    if (!rawUrl.contains("music.126.net")) return rawUrl
    if (rawUrl.contains("param=")) return rawUrl
    val sep = if (rawUrl.contains('?')) '&' else '?'
    return "${rawUrl}${sep}param=${sizePx}y${sizePx}"
}

/**
 * 基于 Kyant0/AndroidLiquidGlass (backdrop) 的真正 GPU 实时 AGSL 液态玻璃修饰符。
 * Android 13+ 开启完整 AGSL 透镜折射 + 色散；Android 12 降级为模糊；Android 11 及以下平滑回退半透明。
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: Backdrop,
    shape: Shape,
    surfaceTint: Color = LocalCloudPulseColors.current.glassSurfaceTint,
    blurRadiusPx: Float = 16f,
    refractionHeightPx: Float = 24f,
    refractionAmountPx: Float = 44f
): Modifier {
    val sdk = android.os.Build.VERSION.SDK_INT
    return if (sdk >= android.os.Build.VERSION_CODES.S) {
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                if (sdk >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    vibrancy()
                    blur(blurRadiusPx)
                    lens(
                        refractionHeight = refractionHeightPx,
                        refractionAmount = refractionAmountPx,
                        chromaticAberration = true
                    )
                } else {
                    blur(blurRadiusPx)
                }
            },
            onDrawSurface = {
                drawRect(surfaceTint)
            }
        )
    } else {
        this
            .clip(shape)
            .background(surfaceTint.copy(alpha = (surfaceTint.alpha * 1.45f).coerceAtMost(0.92f)))
    }
}

/**
 * 悬浮液态玻璃迷你播放条（位于底部三 Tab 导航胶囊上方）。
 */
@Composable
fun LiquidMiniPlayerBar(
    backdrop: Backdrop,
    track: Track,
    isPlaying: Boolean,
    isLiked: Boolean,
    playMode: PlayMode,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .liquidGlass(
                backdrop = backdrop,
                shape = shape,
                blurRadiusPx = 18f,
                refractionHeightPx = 22f,
                refractionAmountPx = 42f
            )
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = sizedImageUrl(track.coverUrl, 160),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.contentSurface)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track.title,
                        color = colors.fg,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (playMode == PlayMode.HEART) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "心动",
                            color = colors.accentRose,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accentRose.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = "${track.artist} · ${track.album}",
                    color = colors.fgSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "红心喜欢",
                    tint = if (isLiked) colors.accentRose else colors.fgSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.primaryBtnBg)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                if (isPlaying) {
                    RoundedPauseIcon(tint = colors.primaryBtnFg, size = 18.dp)
                } else {
                    RoundedPlayIcon(tint = colors.primaryBtnFg, size = 18.dp)
                }
            }
        }

        // 底部微光细进度条（独立组件收集进度，避免整个迷你播放条每 500ms 重组）
        MiniPlayerProgressLine(
            positionFlow = positionFlow,
            durationMs = durationMs,
            trackColor = colors.hairline,
            fillColor = colors.fg.copy(alpha = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp)
                .height(2.dp)
        )
    }
}

@Composable
private fun MiniPlayerProgressLine(
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    trackColor: Color,
    fillColor: Color,
    modifier: Modifier = Modifier
) {
    val positionMs by positionFlow.collectAsState()
    val fraction = (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .clip(CircleShape)
                .background(fillColor)
        )
    }
}

/**
 * WWDC 2025 / iOS 26 风格「液态水滴放大回弹」Liquid Glass 底部四 Tab 纯图标导航栏（心动 → 发现 → 搜索 → 音乐库）。
 * - 轻点/按住任意按钮：按钮图标、胶囊主体与悬浮液态玻璃透镜水滴同步饱满放大（水滴突破导航栏边界并实时折射放大图标）；
 * - 松手/切换落位：低阻尼果冻弹簧回弹收稳，支持按住左右拖动与边缘橡皮筋吸附。
 */
@Composable
fun LiquidJellyBottomNavBar(
    backdrop: Backdrop,
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    forceDarkStyle: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val sdk = android.os.Build.VERSION.SDK_INT

    val tabs = MainTab.entries
    val barHeight = 60.dp
    val innerPad = 5.dp
    val pillHeight = barHeight - innerPad * 2
    val barShape = RoundedCornerShape(32.dp)

    val activeIconColor = if (forceDarkStyle) Color.White else colors.fg
    val inactiveIconColor = if (forceDarkStyle) Color.White.copy(alpha = 0.55f) else colors.fgMuted
    val barTint = if (forceDarkStyle) Color(0x4D181B24) else colors.glassSurfaceTint
    val restPillTint = if (forceDarkStyle) Color(0x36FFFFFF) else colors.glassLensTint

    val activeIndex = tabs.indexOf(activeTab).coerceAtLeast(0)
    val currentActiveIndex by rememberUpdatedState(activeIndex)
    val currentOnSelectTab by rememberUpdatedState(onSelectTab)

    val blobOffsetFraction = remember { Animatable(activeIndex.toFloat()) }
    // 0f = 静止态，1f = 按压/点击膨胀态（松手时使用低阻尼弹簧回弹，产生明显果冻过冲感）
    val pressAnim = remember { Animatable(0f) }
    val iconScales = remember(tabs.size) { List(tabs.size) { Animatable(1f) } }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var hoveredIndex by remember { mutableIntStateOf(-1) }
    var pressJob by remember { mutableStateOf<Job?>(null) }

    // 导航栏本体 + 图标录制到独立 Backdrop，供外部同级悬浮水滴透镜安全采样（杜绝自引用）
    val tabsBackdrop = rememberLayerBackdrop()
    val lensBackdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop)

    // 外部程序切换 Tab（非手指交互）时也平滑弹簧滑过
    LaunchedEffect(activeIndex) {
        if (!isDragging) {
            blobOffsetFraction.animateTo(
                targetValue = activeIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.54f,
                    stiffness = 380f
                )
            )
        }
    }

    fun bounceIcon(index: Int, target: Float, bouncy: Boolean = false) {
        if (index !in iconScales.indices) return
        scope.launch {
            iconScales[index].animateTo(
                targetValue = target,
                animationSpec = if (bouncy) {
                    spring(dampingRatio = 0.36f, stiffness = 360f)
                } else {
                    spring(dampingRatio = 0.55f, stiffness = 680f)
                }
            )
        }
    }

    fun releaseAllIconsExcept(keepIndex: Int = -1) {
        iconScales.forEachIndexed { i, anim ->
            if (i != keepIndex && (anim.value != 1f || anim.isRunning)) {
                scope.launch {
                    anim.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 360f))
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
    ) {
        val innerPadPx = with(density) { innerPad.toPx() }
        val maxHeight14Px = with(density) { 14.dp.toPx() }
        val maxAmount28Px = with(density) { 28.dp.toPx() }
        val innerWidth = maxWidth - innerPad * 2
        val tabWidth = innerWidth / tabs.size
        val tabWidthPx = with(density) { tabWidth.toPx() }.coerceAtLeast(1f)
        val isDarkLens = colors.isDark || forceDarkStyle

        // 仅在真正跨越 Tab 索引边界时才重组图标颜色，滑动中间帧 0 重组
        val selectedIdx by remember(tabs.size) {
            derivedStateOf {
                if (hoveredIndex in tabs.indices) {
                    hoveredIndex
                } else {
                    blobOffsetFraction.value.roundToInt().coerceIn(0, tabs.lastIndex)
                }
            }
        }

        // 1. 导航栏底壳 + 静止选中底衬 + 四图标（录制进 tabsBackdrop，不裁切外部悬浮水滴）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val barScale = (1f + pressAnim.value * 0.032f).coerceIn(0.96f, 1.06f)
                    scaleX = barScale
                    scaleY = barScale
                }
                .layerBackdrop(tabsBackdrop)
                .liquidGlass(
                    backdrop = backdrop,
                    shape = barShape,
                    surfaceTint = barTint,
                    blurRadiusPx = 20f,
                    refractionHeightPx = 24f,
                    refractionAmountPx = 46f
                )
                .clip(barShape)
                .padding(innerPad)
        ) {
            // 静止态柔和玻璃药丸底衬（常驻节点，位移与透明度全在 Draw/Layer 阶段计算，零重组）
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .fillMaxHeight()
                    .offset { IntOffset((blobOffsetFraction.value * tabWidthPx).roundToInt(), 0) }
                    .graphicsLayer {
                        val rawP = pressAnim.value
                        val visP = rawP.coerceIn(0f, 1.35f)
                        alpha = (1f - visP * 0.92f).coerceIn(0f, 1f)
                        scaleX = (1f + rawP * 0.14f).coerceAtLeast(0.9f)
                        scaleY = (1f + rawP * 0.18f).coerceAtLeast(0.9f)
                    }
                    .clip(CircleShape)
                    .background(restPillTint)
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = if (isDarkLens) 0.22f else 0.55f),
                        shape = CircleShape
                    )
            )

            // 四 Tab 图标层 + 统一点击/长按/拖动果冻手势
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tabWidthPx, tabs.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downX = down.position.x
                            val downIdx = (downX / tabWidthPx).toInt().coerceIn(0, tabs.lastIndex)
                            val startBlob = blobOffsetFraction.value

                            var dragged = false
                            var totalDx = 0f
                            var currentTargetIdx = downIdx
                            hoveredIndex = downIdx

                            // 按下瞬间：按钮图标立即放大 + 液态水滴澎湃膨胀
                            pressJob?.cancel()
                            pressJob = scope.launch {
                                pressAnim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 780f)
                                )
                            }
                            bounceIcon(downIdx, target = 1.22f)

                            // 如果按在非当前 Tab 上，水滴即刻随按压滑向目标，让点击反馈极度跟手
                            if (downIdx != currentActiveIndex) {
                                scope.launch {
                                    blobOffsetFraction.animateTo(
                                        targetValue = downIdx.toFloat(),
                                        animationSpec = spring(dampingRatio = 0.54f, stiffness = 420f)
                                    )
                                }
                            }

                            var cancelled = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                if (change.changedToUpIgnoreConsumed()) {
                                    break
                                }
                                val delta = change.positionChange()
                                totalDx += delta.x
                                if (!dragged && abs(totalDx) > touchSlop) {
                                    dragged = true
                                    isDragging = true
                                }
                                if (dragged) {
                                    change.consume()
                                    val rawTarget = if (downIdx == currentActiveIndex) {
                                        startBlob + totalDx / tabWidthPx
                                    } else {
                                        (change.position.x / tabWidthPx - 0.5f)
                                    }
                                    val minB = 0f
                                    val maxB = tabs.lastIndex.toFloat()
                                    val damped = when {
                                        rawTarget < minB -> {
                                            val over = rawTarget - minB
                                            minB + sign(over) * (abs(over) / (1f + abs(over) * 2.5f)) * 0.35f
                                        }
                                        rawTarget > maxB -> {
                                            val over = rawTarget - maxB
                                            maxB + sign(over) * (abs(over) / (1f + abs(over) * 2.5f)) * 0.35f
                                        }
                                        else -> rawTarget
                                    }
                                    dragVelocity = (delta.x / tabWidthPx) * 20f
                                    scope.launch { blobOffsetFraction.snapTo(damped) }

                                    val nowIdx = damped.roundToInt().coerceIn(0, tabs.lastIndex)
                                    if (nowIdx != currentTargetIdx) {
                                        bounceIcon(currentTargetIdx, target = 1f, bouncy = true)
                                        currentTargetIdx = nowIdx
                                        hoveredIndex = nowIdx
                                        bounceIcon(nowIdx, target = 1.22f)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }

                            isDragging = false
                            dragVelocity = 0f
                            hoveredIndex = -1

                            if (cancelled) {
                                val snapBack = currentActiveIndex.toFloat()
                                releaseAllIconsExcept()
                                pressJob?.cancel()
                                pressJob = scope.launch {
                                    pressAnim.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 340f))
                                }
                                scope.launch {
                                    blobOffsetFraction.animateTo(
                                        snapBack,
                                        spring(dampingRatio = 0.52f, stiffness = 380f)
                                    )
                                }
                            } else if (dragged) {
                                val snapped = blobOffsetFraction.value.roundToInt().coerceIn(0, tabs.lastIndex)
                                currentOnSelectTab(tabs[snapped])
                                releaseAllIconsExcept()
                                scope.launch {
                                    blobOffsetFraction.animateTo(
                                        snapped.toFloat(),
                                        spring(dampingRatio = 0.48f, stiffness = 360f)
                                    )
                                }
                                pressJob?.cancel()
                                pressJob = scope.launch {
                                    pressAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.42f, stiffness = 320f)
                                    )
                                }
                            } else {
                                // 轻点脉冲：即使极快点击也完整呈现「饱满放大 → 低阻尼果冻回弹」
                                currentOnSelectTab(tabs[downIdx])
                                scope.launch {
                                    blobOffsetFraction.animateTo(
                                        downIdx.toFloat(),
                                        spring(dampingRatio = 0.48f, stiffness = 360f)
                                    )
                                }
                                releaseAllIconsExcept(keepIndex = downIdx)
                                scope.launch {
                                    if (iconScales[downIdx].value < 1.16f) {
                                        iconScales[downIdx].animateTo(
                                            targetValue = 1.24f,
                                            animationSpec = spring(dampingRatio = 0.65f, stiffness = 980f)
                                        )
                                    }
                                    iconScales[downIdx].animateTo(
                                        targetValue = 1f,
                                        animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f)
                                    )
                                }
                                pressJob?.cancel()
                                pressJob = scope.launch {
                                    if (pressAnim.value < 0.88f) {
                                        pressAnim.animateTo(
                                            targetValue = 1f,
                                            animationSpec = spring(dampingRatio = 0.68f, stiffness = 1000f)
                                        )
                                    } else {
                                        delay(55L)
                                    }
                                    pressAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.40f, stiffness = 310f)
                                    )
                                }
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val isSelected = selectedIdx == idx
                    val iconTint by animateColorAsState(
                        targetValue = if (isSelected) activeIconColor else inactiveIconColor,
                        animationSpec = tween(durationMillis = 160),
                        label = "tabIconTint_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = iconTint,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer {
                                    val s = iconScales[idx].value
                                    scaleX = s
                                    scaleY = s
                                }
                        )
                    }
                }
            }
        }

        // 2. 悬浮液态玻璃透镜水滴层（常驻节点：避免按压第 1 帧动态创建/销毁 AGSL 管线，所有形变在 Layer/Draw 阶段完成）
        if (sdk >= android.os.Build.VERSION_CODES.TIRAMISU) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(tabWidth)
                    .height(pillHeight)
                    .drawBackdrop(
                        backdrop = lensBackdrop,
                        shape = { CircleShape },
                        effects = {
                            val p = pressAnim.value.coerceIn(0f, 1f)
                            if (p > 0.005f) {
                                vibrancy()
                                blur(2f)
                                lens(
                                    refractionHeight = (maxHeight14Px * p).coerceAtLeast(1f),
                                    refractionAmount = (maxAmount28Px * p).coerceAtLeast(1f),
                                    depthEffect = true,
                                    chromaticAberration = true
                                )
                            }
                        },
                        highlight = {
                            val p = pressAnim.value.coerceIn(0f, 1f)
                            Highlight.Default.copy(alpha = (0.95f * p).coerceIn(0f, 1f))
                        },
                        shadow = {
                            val p = pressAnim.value.coerceIn(0f, 1f)
                            Shadow.Default.copy(alpha = (0.55f * p).coerceIn(0f, 1f))
                        },
                        layerBlock = {
                            val rawP = pressAnim.value
                            val visP = rawP.coerceIn(0f, 1.35f)
                            val speed = abs(if (isDragging) dragVelocity else blobOffsetFraction.velocity)
                            val velX = 1f + (speed * 0.042f).coerceAtMost(0.24f)
                            val velY = 1f - (speed * 0.018f).coerceAtMost(0.13f)
                            translationX = innerPadPx + blobOffsetFraction.value * tabWidthPx
                            scaleX = ((1f + rawP * 0.22f) * velX).coerceIn(0.84f, 1.48f)
                            scaleY = ((1f + rawP * 0.36f) * velY).coerceIn(0.84f, 1.52f)
                            alpha = (visP * 2.6f).coerceIn(0f, 1f)
                        },
                        onDrawSurface = {
                            val visP = pressAnim.value.coerceIn(0f, 1f)
                            if (visP > 0.005f) {
                                val a = (if (isDarkLens) 0.11f else 0.16f) * visP
                                drawRect(Color.White.copy(alpha = a))
                            }
                        }
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(tabWidth)
                    .height(pillHeight)
                    .graphicsLayer {
                        val rawP = pressAnim.value
                        val visP = rawP.coerceIn(0f, 1.35f)
                        val speed = abs(if (isDragging) dragVelocity else blobOffsetFraction.velocity)
                        val velX = 1f + (speed * 0.042f).coerceAtMost(0.24f)
                        val velY = 1f - (speed * 0.018f).coerceAtMost(0.13f)
                        translationX = innerPadPx + blobOffsetFraction.value * tabWidthPx
                        scaleX = ((1f + rawP * 0.22f) * velX).coerceIn(0.84f, 1.48f)
                        scaleY = ((1f + rawP * 0.36f) * velY).coerceIn(0.84f, 1.52f)
                        alpha = (visP * 2.6f).coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.28f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        )
                    )
                    .border(
                        width = 1.2.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.22f)
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }
    }
}

/**
 * 干净无硬框单曲行组件。
 */
@Composable
fun TrackRowItem(
    track: Track,
    isCurrent: Boolean,
    isDownloaded: Boolean,
    subtitle: String? = null,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) colors.contentActive else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = sizedImageUrl(track.coverUrl, 160),
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.contentSurface)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    color = colors.fg,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isDownloaded) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "离线",
                        color = Color(0xFF34D399),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0x2E10B981))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                if (track.isVipOnly) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "VIP",
                        color = Color(0xFFF59E0B),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0x2BF59E0B))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle ?: "${track.artist} · ${track.album}",
                color = colors.fgSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onMoreClick, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "更多操作",
                tint = colors.fgMuted,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}

fun formatListenDurationSec(totalSec: Long): String {
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "${h}小时${m}分" else "${m}分${"%02d".format(s)}秒"
}

fun formatPlayCount(count: Long): String = when {
    count >= 100_000_000L -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000L -> "${count / 10_000L}万"
    else -> count.toString()
}
