package com.cloudpulse.music.ui.components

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.kyant.backdrop.highlight.Highlight
import kotlinx.coroutines.flow.StateFlow

enum class MainTab(val title: String, val icon: ImageVector) {
    HEART("心动", Icons.Rounded.Favorite),
    DISCOVER("发现", Icons.Rounded.Explore),
    SEARCH("搜索", Icons.Rounded.Search),
    LIBRARY("音乐库", Icons.Rounded.LibraryMusic)
}

/**
 * 专辑封面流体渐变背景（颜色状态读取下沉到 drawBehind 绘制阶段，切歌换色 0 顶层重组，静止时 0 帧率重绘）。
 */
@Composable
fun FluidMeshBackground(
    fluidColorsProvider: () -> FluidColors,
    scrimColor: Color,
    baseBackground: Color,
    blobAlpha: Float = 0.65f,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val fluidColors = fluidColorsProvider()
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
                drawRect(baseBackground)
                drawCircle(brush = b1, radius = r1, center = c1)
                drawCircle(brush = b2, radius = r2, center = c2)
                drawCircle(brush = b3, radius = r3, center = c3)
                drawRect(scrimColor)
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
                        chromaticAberration = false
                    )
                } else {
                    blur(blurRadiusPx)
                }
            },
            highlight = {
                Highlight.Default.copy(alpha = 0.22f)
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
 * 悬浮液态玻璃迷你播放条（手机位于底部导航栏上方；大屏居中悬浮并附带上一首/下一首控制）。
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
    modifier: Modifier = Modifier,
    showTransportControls: Boolean = false,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null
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
            if (showTransportControls && onPrev != null) {
                IconButton(onClick = onPrev, modifier = Modifier.size(36.dp)) {
                    RoundedSkipPreviousIcon(tint = colors.fg, size = 19.dp)
                }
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
            if (showTransportControls && onNext != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                    RoundedSkipNextIcon(tint = colors.fg, size = 19.dp)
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
 * 极简无边框四图标底部导航栏（心动 → 发现 → 搜索 → 音乐库）：
 * 无底框、无分割线、无液态滑块，纯透明直接呈现四个可点击图标。
 */
@Composable
fun BottomTabBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(52.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MainTab.entries.forEach { tab ->
            val isSelected = tab == activeTab
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val iconTint by animateColorAsState(
                targetValue = if (isSelected) colors.fg else colors.fgMuted,
                animationSpec = tween(durationMillis = 150),
                label = "tabTint_${tab.name}"
            )
            val scale by animateFloatAsState(
                targetValue = when {
                    isPressed -> 0.88f
                    isSelected -> 1.08f
                    else -> 1.0f
                },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "tabScale_${tab.name}"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onSelectTab(tab) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.title,
                    tint = iconTint,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                )
            }
        }
    }
}

/**
 * 大屏（折叠屏展开态 / 平板 / 自由窗口）左侧液态玻璃悬浮导航栏：
 * - Medium（compact rail, 76dp）：图标 + 精简小字标签垂直居中；
 * - Expanded（expanded rail, 156dp）：图标 + 横向文字标签与柔和激活底色胶囊；
 * 严格遵循深/浅双主题高对比度规范。
 */
@Composable
fun LiquidNavigationRail(
    backdrop: Backdrop,
    activeTab: MainTab,
    expanded: Boolean,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    val railWidth = if (expanded) 156.dp else 76.dp
    val capsuleShape = RoundedCornerShape(if (expanded) 28.dp else 26.dp)
    val selectedItemBg = if (colors.isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.Black.copy(alpha = 0.085f)
    }

    Box(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(
                start = if (expanded) 14.dp else 10.dp,
                end = if (expanded) 8.dp else 6.dp,
                top = 12.dp,
                bottom = 12.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(
                    backdrop = backdrop,
                    shape = capsuleShape,
                    blurRadiusPx = 18f,
                    refractionHeightPx = 18f,
                    refractionAmountPx = 34f
                )
                .clip(capsuleShape)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = if (expanded) 8.dp else 6.dp,
                    vertical = if (expanded) 10.dp else 8.dp
                ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MainTab.entries.forEach { tab ->
                val isSelected = tab == activeTab
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val contentTint by animateColorAsState(
                    targetValue = if (isSelected) colors.fg else colors.fgMuted,
                    animationSpec = tween(durationMillis = 150),
                    label = "railTint_${tab.name}"
                )
                val itemBg by animateColorAsState(
                    targetValue = if (isSelected) selectedItemBg else Color.Transparent,
                    animationSpec = tween(durationMillis = 180),
                    label = "railBg_${tab.name}"
                )
                val scale by animateFloatAsState(
                    targetValue = when {
                        isPressed -> 0.92f
                        isSelected -> 1.02f
                        else -> 1.0f
                    },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "railScale_${tab.name}"
                )

                if (expanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(18.dp))
                            .background(itemBg)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            )
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = contentTint,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = tab.title,
                            color = contentTint,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(18.dp))
                            .background(itemBg)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            ),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = contentTint,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.title,
                            color = contentTint,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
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
    redCountText: String? = null,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val showDurationOnWide = adaptive.contentWidth >= 680.dp && track.durationMs > 0L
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
        if (!redCountText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier.width(64.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.Start)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = "收藏数",
                    tint = colors.accentRose.copy(alpha = 0.78f),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = redCountText,
                    color = colors.fgMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        if (showDurationOnWide) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatDurationMs(track.durationMs),
                color = colors.fgMuted,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false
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
