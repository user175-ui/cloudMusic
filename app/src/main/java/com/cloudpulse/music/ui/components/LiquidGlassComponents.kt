package com.cloudpulse.music.ui.components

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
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
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MainTab(val title: String, val icon: ImageVector) {
    HEART("心动", Icons.Rounded.Favorite),
    DISCOVER("发现", Icons.Rounded.Explore),
    SEARCH("搜索", Icons.Rounded.Search),
    LIBRARY("音乐库", Icons.Rounded.LibraryMusic)
}

/**
 * 动态专辑封面流体渐变背景。
 */
@Composable
fun FluidMeshBackground(
    fluidColors: FluidColors,
    scrimColor: Color,
    baseBackground: Color,
    blobAlpha: Float = 0.65f,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "fluidMesh")
    val drift1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift1"
    )
    val drift2 by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift2"
    )

    Box(modifier = modifier.fillMaxSize().background(baseBackground)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fluidColors.primary.copy(alpha = blobAlpha), Color.Transparent),
                    center = Offset(w * (0.2f + drift1 * 0.25f), h * (0.14f + drift2 * 0.12f)),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * (0.2f + drift1 * 0.25f), h * (0.14f + drift2 * 0.12f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fluidColors.secondary.copy(alpha = blobAlpha * 0.9f), Color.Transparent),
                    center = Offset(w * (0.85f - drift1 * 0.22f), h * (0.42f + drift1 * 0.16f)),
                    radius = w * 0.82f
                ),
                radius = w * 0.82f,
                center = Offset(w * (0.85f - drift1 * 0.22f), h * (0.42f + drift1 * 0.16f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fluidColors.accent.copy(alpha = blobAlpha * 0.78f), Color.Transparent),
                    center = Offset(w * (0.35f + drift2 * 0.30f), h * (0.82f - drift2 * 0.14f)),
                    radius = w * 0.9f
                ),
                radius = w * 0.9f,
                center = Offset(w * (0.35f + drift2 * 0.30f), h * (0.82f - drift2 * 0.14f))
            )
        }
        Box(modifier = Modifier.fillMaxSize().background(scrimColor))
    }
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
                model = track.coverUrl,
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
 * WWDC 2025 风格「果冻滑动」Liquid Glass 底部四 Tab 纯图标导航栏（心动 → 发现 → 搜索 → 音乐库）。
 * 纯图案无文字，心动图标与其他三个保持统一单色风格；支持点击果冻弹簧回弹 + 手指按住左右拖动吸附。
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
    val tabs = MainTab.entries
    val barShape = RoundedCornerShape(32.dp)

    val activeIconColor = if (forceDarkStyle) Color.White else colors.fg
    val inactiveIconColor = if (forceDarkStyle) Color.White.copy(alpha = 0.55f) else colors.fgMuted
    val barTint = if (forceDarkStyle) Color(0x4D181B24) else colors.glassSurfaceTint
    val dropTint = if (forceDarkStyle) Color(0x3DFFFFFF) else colors.glassLensTint

    val activeIndex = tabs.indexOf(activeTab).coerceAtLeast(0)
    val blobOffsetFraction = remember { Animatable(activeIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeIndex) {
        if (!isDragging) {
            blobOffsetFraction.animateTo(
                targetValue = activeIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.56f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .liquidGlass(
                backdrop = backdrop,
                shape = barShape,
                surfaceTint = barTint,
                blurRadiusPx = 20f,
                refractionHeightPx = 26f,
                refractionAmountPx = 50f
            )
            .clip(barShape)
            .padding(5.dp)
    ) {
        val tabWidthPx = with(density) { (maxWidth / tabs.size).toPx() }
        val currentSpeed = abs(if (isDragging) dragVelocity else blobOffsetFraction.velocity)
        val stretchX = (1f + (currentSpeed * 0.045f).coerceAtMost(0.28f)) * if (isDragging) 1.06f else 1f
        val squashY = (1f - (currentSpeed * 0.018f).coerceAtMost(0.14f)) * if (isDragging) 1.05f else 1f

        // 独立液态果冻水滴滑块
        Box(
            modifier = Modifier
                .width(maxWidth / tabs.size)
                .fillMaxHeight()
                .offset { IntOffset((blobOffsetFraction.value * tabWidthPx).roundToInt(), 0) }
                .graphicsLayer {
                    scaleX = stretchX
                    scaleY = squashY
                }
                .liquidGlass(
                    backdrop = backdrop,
                    shape = CircleShape,
                    surfaceTint = dropTint,
                    blurRadiusPx = 8f,
                    refractionHeightPx = 18f,
                    refractionAmountPx = 36f
                )
        )

        // 四 Tab 纯图标交互层（点击 + 横向拖拽果冻滑动）
        Row(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(tabWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragCancel = {
                            isDragging = false
                            dragVelocity = 0f
                            val snapped = blobOffsetFraction.value.roundToInt().coerceIn(0, tabs.lastIndex)
                            onSelectTab(tabs[snapped])
                            scope.launch {
                                blobOffsetFraction.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            dragVelocity = 0f
                            val snapped = blobOffsetFraction.value.roundToInt().coerceIn(0, tabs.lastIndex)
                            onSelectTab(tabs[snapped])
                            scope.launch {
                                blobOffsetFraction.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val deltaFrac = dragAmount / tabWidthPx
                            dragVelocity = deltaFrac * 18f
                            scope.launch {
                                val next = (blobOffsetFraction.value + deltaFrac)
                                    .coerceIn(-0.15f, tabs.lastIndex + 0.15f)
                                blobOffsetFraction.snapTo(next)
                            }
                        }
                    )
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                val isSelected = blobOffsetFraction.value.roundToInt().coerceIn(0, tabs.lastIndex) == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { onSelectTab(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = if (isSelected) activeIconColor else inactiveIconColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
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
            model = track.coverUrl,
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
