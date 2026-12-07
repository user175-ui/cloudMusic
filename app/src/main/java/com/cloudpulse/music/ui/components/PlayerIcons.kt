package com.cloudpulse.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 100% 沿用 icon_preview_v2.html 的缺口嵌入式红心收藏图标：
 * 点赞前为右上角开口细描边，点赞后为饱满亮红心形 + 轻柔避让凹弧 + Q 弹缩放。
 */
@Composable
fun EmbeddedHeartCountIcon(
    liked: Boolean,
    countText: String,
    tint: Color = Color(0xFFE4E4EC),
    likedColor: Color = Color(0xFFFA3240),
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val popScale = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(liked) {
        if (initialized) {
            popScale.snapTo(1.18f)
            popScale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
        } else {
            initialized = true
        }
    }

    Box(
        modifier = modifier
            .size(width = 50.dp, height = 34.dp)
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        val badge = rememberBadgeLayout(countText)
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 等比缩放：横纵同一系数，图形不变形，缺口坐标与文字坐标处于同一坐标系
            val sx = size.height / 24f
            val sy = sx

            if (!liked) {
                val outline = Path().apply {
                    moveTo(19.8f * sx, 11.9f * sy)
                    cubicTo(19.15f * sx, 13.85f * sy, 17.5f * sx, 15.7f * sy, 12.6f * sx, 19.55f * sy)
                    cubicTo(12.25f * sx, 19.82f * sy, 11.75f * sx, 19.82f * sy, 11.4f * sx, 19.55f * sy)
                    cubicTo(5.65f * sx, 15.1f * sy, 3.85f * sx, 12.5f * sy, 3.85f * sx, 9.35f * sy)
                    cubicTo(3.85f * sx, 6.5f * sy, 6.0f * sx, 4.55f * sy, 8.6f * sx, 4.55f * sy)
                    cubicTo(10.2f * sx, 4.55f * sy, 11.35f * sx, 5.35f * sy, 12.0f * sx, 6.55f * sy)
                    cubicTo(12.35f * sx, 5.92f * sy, 12.78f * sx, 5.42f * sy, 13.28f * sx, 5.08f * sy)
                }
                drawPath(
                    path = outline,
                    color = tint,
                    style = Stroke(width = 1.65f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            } else {
                val filled = Path().apply {
                    moveTo(12.0f * sx, 6.25f * sy)
                    cubicTo(11.32f * sx, 4.92f * sy, 10.08f * sx, 4.1f * sy, 8.5f * sx, 4.1f * sy)
                    cubicTo(5.7f * sx, 4.1f * sy, 3.45f * sx, 6.32f * sy, 3.45f * sx, 9.25f * sy)
                    cubicTo(3.45f * sx, 12.75f * sy, 5.5f * sx, 15.5f * sy, 11.35f * sx, 19.9f * sy)
                    cubicTo(11.73f * sx, 20.18f * sy, 12.27f * sx, 20.18f * sy, 12.65f * sx, 19.9f * sy)
                    cubicTo(17.45f * sx, 16.3f * sy, 19.75f * sx, 13.85f * sy, 20.35f * sx, 11.15f * sy)
                    cubicTo(19.2f * sx, 11.2f * sy, 17.55f * sx, 11.15f * sy, 16.55f * sx, 10.6f * sy)
                    cubicTo(15.5f * sx, 10.0f * sy, 15.15f * sx, 8.85f * sy, 15.15f * sx, 7.55f * sy)
                    cubicTo(15.15f * sx, 6.45f * sy, 15.3f * sx, 5.55f * sy, 15.65f * sx, 4.85f * sy)
                    cubicTo(15.3f * sx, 4.75f * sy, 14.9f * sx, 4.7f * sy, 14.48f * sx, 4.7f * sy)
                    cubicTo(13.35f * sx, 4.7f * sy, 12.5f * sx, 5.35f * sy, 12.0f * sx, 6.25f * sy)
                    close()
                }
                drawPath(path = filled, color = likedColor)
            }
            drawBadge(badge, if (liked) likedColor else tint, sx, x = 16.0f, baseline = 9.6f)
        }
    }
}

/**
 * 100% 沿用 icon_preview_v2.html 的嵌入式角标评论图标（底边平滑过渡小尾巴）。
 */
@Composable
fun EmbeddedCommentCountIcon(
    countText: String,
    tint: Color = Color(0xFFE4E4EC),
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(width = 46.dp, height = 34.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        val badge = rememberBadgeLayout(countText)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sx = size.height / 24f
            val sy = sx
            val stroke = Stroke(width = 1.65f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)

            val bubble = Path().apply {
                moveTo(13.3f * sx, 4.6f * sy)
                cubicTo(12.8f * sx, 4.5f * sy, 12.3f * sx, 4.45f * sy, 11.8f * sx, 4.45f * sy)
                cubicTo(7.3f * sx, 4.45f * sy, 4.0f * sx, 7.45f * sy, 4.0f * sx, 11.4f * sy)
                cubicTo(4.0f * sx, 12.95f * sy, 4.35f * sx, 14.3f * sy, 4.95f * sx, 15.5f * sy)
                cubicTo(5.1f * sx, 16.25f * sy, 4.75f * sx, 17.0f * sy, 4.25f * sx, 17.75f * sy)
                cubicTo(3.85f * sx, 18.35f * sy, 4.25f * sx, 18.88f * sy, 5.05f * sx, 18.8f * sy)
                cubicTo(7.1f * sx, 18.55f * sy, 9.35f * sx, 18.5f * sy, 11.8f * sx, 18.5f * sy)
                cubicTo(16.25f * sx, 18.5f * sy, 19.55f * sx, 15.85f * sy, 20.05f * sx, 12.05f * sy)
            }
            drawPath(path = bubble, color = tint, style = stroke)

            drawLine(
                color = tint,
                start = Offset(8.3f * sx, 10.2f * sy),
                end = Offset(13.5f * sx, 10.2f * sy),
                strokeWidth = 1.65f * sx,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tint,
                start = Offset(8.3f * sx, 13.2f * sy),
                end = Offset(11.8f * sx, 13.2f * sy),
                strokeWidth = 1.65f * sx,
                cap = StrokeCap.Round
            )
            drawBadge(badge, tint, sx, x = 15.8f, baseline = 9.8f)
        }
    }
}

/**
 * 角标数字排版：字号用 dp 换算成 sp，抵消系统字体缩放，保证文字尺寸与 dp 绘制的图形同比例。
 */
@Composable
private fun rememberBadgeLayout(text: String): TextLayoutResult? {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, density) {
        if (text.isBlank()) return@remember null
        measurer.measure(
            text = text,
            style = TextStyle(
                fontSize = with(density) { 9.dp.toSp() },
                fontWeight = FontWeight.SemiBold,
                letterSpacing = with(density) { (-0.2).dp.toSp() }
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * 以图标视框坐标为锚点绘制角标：文字左边缘对齐缺口左侧，基线对齐缺口下沿，
 * 与字体内边距 / 行高无关。
 */
private fun DrawScope.drawBadge(
    layout: TextLayoutResult?,
    color: Color,
    scale: Float,
    x: Float,
    baseline: Float
) {
    layout ?: return
    drawText(layout, color = color, topLeft = Offset(x * scale, baseline * scale - layout.firstBaseline))
}

/**
 * 大圆角饱满柔和播放图标（消除尖锐大角度转折）。
 */
@Composable
fun RoundedPlayIcon(
    tint: Color = Color.White,
    size: Dp = 44.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            // 饱满大圆角三角，三个顶点全部以平滑二次/三次贝塞尔圆弧过渡
            moveTo(w * 0.28f, h * 0.24f)
            cubicTo(w * 0.28f, h * 0.14f, w * 0.38f, h * 0.10f, w * 0.47f, h * 0.15f)
            lineTo(w * 0.80f, h * 0.37f)
            cubicTo(w * 0.89f, h * 0.43f, w * 0.89f, h * 0.57f, w * 0.80f, h * 0.63f)
            lineTo(w * 0.47f, h * 0.85f)
            cubicTo(w * 0.38f, h * 0.90f, w * 0.28f, h * 0.86f, w * 0.28f, h * 0.76f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}

/**
 * 圆润胶囊双竖条暂停图标。
 */
@Composable
fun RoundedPauseIcon(
    tint: Color = Color.White,
    size: Dp = 44.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.20f
        val barH = h * 0.64f
        val topY = (h - barH) / 2f
        val r = CornerRadius(barW / 2f, barW / 2f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, topY),
            size = Size(barW, barH),
            cornerRadius = r
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.56f, topY),
            size = Size(barW, barH),
            cornerRadius = r
        )
    }
}

/**
 * 大圆角柔和「上一首」图标。
 */
@Composable
fun RoundedSkipPreviousIcon(
    tint: Color = Color.White,
    size: Dp = 32.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.11f
        val barH = h * 0.56f
        val topY = (h - barH) / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.18f, topY),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
        )
        val tri = Path().apply {
            moveTo(w * 0.78f, h * 0.27f)
            cubicTo(w * 0.78f, h * 0.19f, w * 0.70f, h * 0.16f, w * 0.63f, h * 0.20f)
            lineTo(w * 0.36f, h * 0.41f)
            cubicTo(w * 0.29f, h * 0.46f, w * 0.29f, h * 0.54f, w * 0.36f, h * 0.59f)
            lineTo(w * 0.63f, h * 0.80f)
            cubicTo(w * 0.70f, h * 0.84f, w * 0.78f, h * 0.81f, w * 0.78f, h * 0.73f)
            close()
        }
        drawPath(path = tri, color = tint)
    }
}

/**
 * 大圆角柔和「下一首」图标。
 */
@Composable
fun RoundedSkipNextIcon(
    tint: Color = Color.White,
    size: Dp = 32.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.11f
        val barH = h * 0.56f
        val topY = (h - barH) / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.71f, topY),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
        )
        val tri = Path().apply {
            moveTo(w * 0.22f, h * 0.27f)
            cubicTo(w * 0.22f, h * 0.19f, w * 0.30f, h * 0.16f, w * 0.37f, h * 0.20f)
            lineTo(w * 0.64f, h * 0.41f)
            cubicTo(w * 0.71f, h * 0.46f, w * 0.71f, h * 0.54f, w * 0.64f, h * 0.59f)
            lineTo(w * 0.37f, h * 0.80f)
            cubicTo(w * 0.30f, h * 0.84f, w * 0.22f, h * 0.81f, w * 0.22f, h * 0.73f)
            close()
        }
        drawPath(path = tri, color = tint)
    }
}

/**
 * 网易云同款极细精致进度条（2.5dp 细轨 + 发光小白圆点，支持点击与横向拖拽）。
 */
@Composable
fun ThinNeteaseProgressBar(
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val displayFraction = if (dragging) dragFraction else progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeekFraction((offset.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    },
                    onDragCancel = { dragging = false },
                    onDragEnd = {
                        dragging = false
                        onSeekFraction(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
            val cy = size.height / 2f
            val trackH = 2.5.dp.toPx()
            val radius = trackH / 2f
            // 底轨
            drawRoundRect(
                color = tint.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - radius),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(radius, radius)
            )
            // 已播高亮轨
            val fillW = (size.width * displayFraction).coerceIn(0f, size.width)
            drawRoundRect(
                color = tint.copy(alpha = 0.92f),
                topLeft = Offset(0f, cy - radius),
                size = Size(fillW, trackH),
                cornerRadius = CornerRadius(radius, radius)
            )
            // 发光小圆点
            val thumbR = if (dragging) 5.5.dp.toPx() else 4.2.dp.toPx()
            drawCircle(
                color = tint.copy(alpha = 0.30f),
                radius = thumbR * 1.7f,
                center = Offset(fillW, cy)
            )
            drawCircle(
                color = tint,
                radius = thumbR,
                center = Offset(fillW, cy)
            )
        }
    }
}

/**
 * 居中旋转圆形唱片封面（播放时匀速缓慢旋转，暂停时定格当前角度）。
 */
@Composable
fun SpinningVinylCover(
    coverUrl: String,
    title: String,
    isPlaying: Boolean,
    size: Dp = 258.dp,
    ringColor: Color = Color.White.copy(alpha = 0.12f),
    onClick: () -> Unit,
    onSwipePrev: (() -> Unit)? = null,
    onSwipeNext: (() -> Unit)? = null
) {
    val rotation = remember { Animatable(0f) }
    val offsetX = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeEnabled = onSwipePrev != null || onSwipeNext != null
    val thresholdPx = with(density) { 68.dp.toPx() }
    val exitPx = with(density) { 260.dp.toPx() }
    val enterPx = with(density) { 180.dp.toPx() }
    val maxDragPx = with(density) { 220.dp.toPx() }

    LaunchedEffect(isPlaying, isDragging) {
        if (isPlaying && !isDragging) {
            while (isActive) {
                val start = rotation.value % 360f
                rotation.snapTo(start)
                rotation.animateTo(
                    targetValue = start + 360f,
                    animationSpec = tween(durationMillis = 26_000, easing = LinearEasing)
                )
            }
        } else {
            rotation.stop()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (swipeEnabled) {
                    Modifier.pointerInput(onSwipePrev, onSwipeNext) {
                        detectHorizontalDragGestures(
                            onDragStart = { isDragging = true },
                            onDragCancel = {
                                isDragging = false
                                scope.launch {
                                    offsetX.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
                                    )
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                val current = offsetX.value
                                scope.launch {
                                    when {
                                        current <= -thresholdPx && onSwipeNext != null -> {
                                            offsetX.animateTo(-exitPx, tween(150))
                                            onSwipeNext()
                                            offsetX.snapTo(enterPx)
                                            offsetX.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.84f, stiffness = 380f)
                                            )
                                        }
                                        current >= thresholdPx && onSwipePrev != null -> {
                                            offsetX.animateTo(exitPx, tween(150))
                                            onSwipePrev()
                                            offsetX.snapTo(-enterPx)
                                            offsetX.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.84f, stiffness = 380f)
                                            )
                                        }
                                        else -> {
                                            offsetX.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
                                            )
                                        }
                                    }
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch {
                                    offsetX.snapTo((offsetX.value + dragAmount).coerceIn(-maxDragPx, maxDragPx))
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val dx = offsetX.value
                    val progress = (abs(dx) / exitPx).coerceIn(0f, 1f)
                    translationX = dx
                    alpha = (1f - progress * 0.6f).coerceIn(0.2f, 1f)
                    val s = 1f - progress * 0.08f
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(ringColor)
                .clickable(onClick = onClick)
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = sizedImageUrl(coverUrl, 720),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotation.value }
                    .clip(CircleShape)
                    .background(Color(0xFF1F222C))
            )
        }
    }
}
