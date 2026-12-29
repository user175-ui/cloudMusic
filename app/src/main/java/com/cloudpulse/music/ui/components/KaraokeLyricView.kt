package com.cloudpulse.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudpulse.music.data.model.LyricLine
import com.cloudpulse.music.data.model.LyricWord
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.max

/**
 * Apple Music 风格沉浸式歌词列表：
 * - 有 YRC 逐字时间戳时：文字位置稳定不动，字内从左到右平滑扫色变深/变实（纯绘制帧更新，零整页重组）；
 * - 无 YRC 时：优雅降级为整行平滑变亮；
 * - 视觉黄金位置（约视口上 1/3）自动居中 + 距离景深缩放与渐变透明度；
 * - 智能滚动防打断：手动滑动查看歌词时暂停自动滚回，停顿约 3 秒后自动平滑归位。
 */
@Composable
fun AppleMusicLyricList(
    lyrics: List<LyricLine>,
    activeLyricIndex: Int,
    positionFlow: StateFlow<Long>,
    isPlaying: Boolean,
    isVisible: Boolean,
    showTranslation: Boolean,
    fgColor: Color,
    isDarkSurface: Boolean,
    onSeek: (Long) -> Unit,
    onTapBlank: () -> Unit,
    modifier: Modifier = Modifier,
    lyricFontSize: TextUnit = 22.sp,
    lyricLineHeight: TextUnit = 30.sp
) {
    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var isUserScrolling by remember { mutableStateOf(false) }
    val positionMs by positionFlow.collectAsState()
    val smoothPosState = rememberInterpolatedPositionMs(
        basePositionMs = positionMs,
        isPlaying = isPlaying,
        enabled = isVisible && lyrics.getOrNull(activeLyricIndex)?.hasWordTimings == true
    )

    // 手动拖拽时标记用户正在浏览，松手且惯性停稳 3 秒后恢复自动跟随
    LaunchedEffect(isDragged) {
        if (isDragged) {
            isUserScrolling = true
        }
    }
    LaunchedEffect(isUserScrolling, isDragged, listState.isScrollInProgress) {
        if (isUserScrolling && !isDragged && !listState.isScrollInProgress) {
            delay(3_000L)
            isUserScrolling = false
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val goldenOffsetPx = -(viewportHeightPx * 0.28f).toInt()
        val topPad = (maxHeight * 0.24f).coerceIn(28.dp, 120.dp)
        val bottomPad = (maxHeight * 0.48f).coerceIn(64.dp, 260.dp)

        LaunchedEffect(activeLyricIndex, isUserScrolling, isVisible) {
            if (isVisible && !isUserScrolling && activeLyricIndex in lyrics.indices) {
                listState.animateScrollToItem(
                    index = activeLyricIndex,
                    scrollOffset = goldenOffsetPx
                )
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    if (size.height > 0f) {
                        val topFadeRatio = (44.dp.toPx() / size.height).coerceIn(0f, 0.25f)
                        val bottomFadeRatio = (64.dp.toPx() / size.height).coerceIn(0f, 0.32f)
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                topFadeRatio to Color.Black,
                                (1f - bottomFadeRatio) to Color.Black,
                                1f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { onTapBlank() }
                }
        ) {
            itemsIndexed(
                items = lyrics,
                key = { idx, line -> "${idx}_${line.timeMs}" }
            ) { idx, line ->
                val isActive = idx == activeLyricIndex
                val distance = if (activeLyricIndex >= 0) abs(idx - activeLyricIndex) else 1

                val targetScale = when {
                    isActive -> 1.0f
                    distance == 1 -> 0.93f
                    distance == 2 -> 0.90f
                    else -> 0.88f
                }
                val targetAlpha = when {
                    isActive -> 1.0f
                    isUserScrolling -> when (distance) {
                        1 -> 0.68f
                        2 -> 0.58f
                        else -> 0.50f
                    }
                    distance == 1 -> 0.48f
                    distance == 2 -> 0.34f
                    else -> 0.24f
                }

                val scale by animateFloatAsState(
                    targetValue = targetScale,
                    animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                    label = "lyricScale"
                )
                val rowAlpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = tween(durationMillis = 320),
                    label = "lyricAlpha"
                )
                val transColor by animateColorAsState(
                    targetValue = if (isActive) fgColor.copy(alpha = 0.84f) else fgColor.copy(alpha = 0.58f),
                    animationSpec = tween(durationMillis = 280),
                    label = "lyricTransColor"
                )

                val handleSeek: (Long) -> Unit = { targetMs ->
                    isUserScrolling = false
                    onSeek(targetMs)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = if (isActive) 1f else rowAlpha
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                ) {
                    if (isActive && line.hasWordTimings) {
                        KaraokeWordLineCanvas(
                            words = line.words,
                            lineTimeMs = line.timeMs,
                            positionProvider = { smoothPosState.value },
                            fgColor = fgColor,
                            isDarkSurface = isDarkSurface,
                            fontSize = lyricFontSize,
                            lineHeight = lyricLineHeight,
                            onSeek = handleSeek,
                            onTapBlank = onTapBlank
                        )
                    } else {
                        PlainLyricLineText(
                            text = line.text,
                            timeMs = line.timeMs,
                            color = fgColor,
                            fontSize = lyricFontSize,
                            lineHeight = lyricLineHeight,
                            onSeek = handleSeek,
                            onTapBlank = onTapBlank
                        )
                    }

                    if (showTranslation && !line.translation.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        val transLayout = remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            text = line.translation,
                            color = transColor,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            onTextLayout = { transLayout.value = it },
                            modifier = Modifier
                                .pointerInput(line.timeMs) {
                                    detectTapGestures { offset ->
                                        val layout = transLayout.value
                                        val hitText = if (layout != null && layout.lineCount > 0) {
                                            val y = offset.y.coerceAtLeast(0f)
                                            val lineIdx = layout.getLineForVerticalPosition(y)
                                                .coerceIn(0, layout.lineCount - 1)
                                            offset.x <= layout.getLineRight(lineIdx) + 10.dp.toPx()
                                        } else {
                                            true
                                        }
                                        if (hitText) handleSeek(line.timeMs) else onTapBlank()
                                    }
                                }
                                .padding(top = 1.dp, bottom = 2.dp, end = 8.dp)
                        )
                    }

                    if (showTranslation && !line.romaji.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        val romaLayout = remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            text = line.romaji,
                            color = fgColor.copy(alpha = if (isActive) 0.68f else 0.44f),
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            onTextLayout = { romaLayout.value = it },
                            modifier = Modifier
                                .pointerInput(line.timeMs) {
                                    detectTapGestures { offset ->
                                        val layout = romaLayout.value
                                        val hitText = if (layout != null && layout.lineCount > 0) {
                                            val y = offset.y.coerceAtLeast(0f)
                                            val lineIdx = layout.getLineForVerticalPosition(y)
                                                .coerceIn(0, layout.lineCount - 1)
                                            offset.x <= layout.getLineRight(lineIdx) + 10.dp.toPx()
                                        } else {
                                            true
                                        }
                                        if (hitText) handleSeek(line.timeMs) else onTapBlank()
                                    }
                                }
                                .padding(top = 1.dp, bottom = 2.dp, end = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

private data class PositionedWord(
    val word: LyricWord,
    val layout: TextLayoutResult,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

private data class KaraokeLineLayout(
    val positionedWords: List<PositionedWord>,
    val lineRightBounds: List<Pair<ClosedFloatingPointRange<Float>, Float>>,
    val totalHeightPx: Float
)

/**
 * 当前激活行逐字扫色渲染器（Canvas + TextMeasurer，每帧 0 重组）：
 * 文字位置保持稳定不动，按演唱进度从左到右平滑扫色变深/变实。
 */
@Composable
private fun KaraokeWordLineCanvas(
    words: List<LyricWord>,
    lineTimeMs: Long,
    positionProvider: () -> Long,
    fgColor: Color,
    isDarkSurface: Boolean,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    onSeek: (Long) -> Unit,
    onTapBlank: () -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseStyle = remember(fontSize, lineHeight) {
        TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            lineHeight = lineHeight
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val maxWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val lineSpacingPx = with(density) { 4.dp.toPx() }
        val topPadPx = with(density) { 2.dp.toPx() }

        val lineLayout = remember(words, maxWidthPx, density, baseStyle) {
            val positioned = ArrayList<PositionedWord>(words.size)
            val lineBounds = ArrayList<Pair<ClosedFloatingPointRange<Float>, Float>>()
            var cursorX = 0f
            var cursorY = topPadPx
            var currentRowHeight = 0f
            var currentRowMaxX = 0f

            for (word in words) {
                val measured = textMeasurer.measure(
                    text = word.text,
                    style = baseStyle,
                    constraints = Constraints(maxWidth = maxWidthPx.toInt()),
                    maxLines = 1,
                    softWrap = false
                )
                val w = measured.size.width.toFloat()
                val h = measured.size.height.toFloat()

                if (cursorX > 0f && cursorX + w > maxWidthPx) {
                    lineBounds.add((cursorY..(cursorY + currentRowHeight)) to currentRowMaxX)
                    cursorX = 0f
                    cursorY += currentRowHeight + lineSpacingPx
                    currentRowHeight = 0f
                    currentRowMaxX = 0f
                }

                positioned.add(
                    PositionedWord(
                        word = word,
                        layout = measured,
                        x = cursorX,
                        y = cursorY,
                        width = w,
                        height = h
                    )
                )
                cursorX += w
                currentRowMaxX = max(currentRowMaxX, cursorX)
                currentRowHeight = max(currentRowHeight, h)
            }

            if (currentRowHeight > 0f) {
                lineBounds.add((cursorY..(cursorY + currentRowHeight)) to currentRowMaxX)
            }
            val totalHeight = (cursorY + currentRowHeight + topPadPx)
                .coerceAtLeast(with(density) { 30.dp.toPx() })

            KaraokeLineLayout(
                positionedWords = positioned,
                lineRightBounds = lineBounds,
                totalHeightPx = totalHeight
            )
        }

        val unplayedColor = remember(fgColor, isDarkSurface) {
            fgColor.copy(alpha = if (isDarkSurface) 0.36f else 0.30f)
        }
        val canvasHeightDp = with(density) { lineLayout.totalHeightPx.toDp() }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasHeightDp)
                .pointerInput(lineTimeMs, lineLayout) {
                    detectTapGestures { offset ->
                        val hitText = lineLayout.lineRightBounds.any { (yRange, maxX) ->
                            offset.y in (yRange.start - 6.dp.toPx())..(yRange.endInclusive + 6.dp.toPx()) &&
                                offset.x <= maxX + 10.dp.toPx()
                        }
                        if (hitText) onSeek(lineTimeMs) else onTapBlank()
                    }
                }
        ) {
            val nowMs = positionProvider()
            for (item in lineLayout.positionedWords) {
                val word = item.word
                val durMs = word.durationMs.coerceAtLeast(1L)
                val elapsedMs = nowMs - word.startMs

                when {
                    elapsedMs <= 0L -> {
                        drawText(
                            textLayoutResult = item.layout,
                            color = unplayedColor,
                            topLeft = Offset(item.x, item.y)
                        )
                    }

                    elapsedMs >= durMs -> {
                        drawText(
                            textLayoutResult = item.layout,
                            color = fgColor,
                            topLeft = Offset(item.x, item.y)
                        )
                    }

                    else -> {
                        val progress = (elapsedMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                        val splitX = item.x + item.width * progress
                        val clipTop = item.y - 4f
                        val clipBottom = item.y + item.height + 4f

                        // 左侧已唱部分：与唱完后的纯色完全一致
                        clipRect(
                            left = item.x - 2f,
                            top = clipTop,
                            right = splitX,
                            bottom = clipBottom
                        ) {
                            drawText(
                                textLayoutResult = item.layout,
                                color = fgColor,
                                topLeft = Offset(item.x, item.y)
                            )
                        }

                        // 右侧未唱部分：与未唱到的底色完全一致
                        clipRect(
                            left = splitX,
                            top = clipTop,
                            right = item.x + item.width + 2f,
                            bottom = clipBottom
                        ) {
                            drawText(
                                textLayoutResult = item.layout,
                                color = unplayedColor,
                                topLeft = Offset(item.x, item.y)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 普通逐行歌词（非当前行，或无 YRC 时的降级渲染）
 */
@Composable
private fun PlainLyricLineText(
    text: String,
    timeMs: Long,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    onSeek: (Long) -> Unit,
    onTapBlank: () -> Unit
) {
    val layoutState = remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        lineHeight = lineHeight,
        onTextLayout = { layoutState.value = it },
        modifier = Modifier
            .pointerInput(timeMs) {
                detectTapGestures { offset ->
                    val layout = layoutState.value
                    val hitText = if (layout != null && layout.lineCount > 0) {
                        val y = (offset.y - 2.dp.toPx()).coerceAtLeast(0f)
                        val lineIdx = layout.getLineForVerticalPosition(y)
                            .coerceIn(0, layout.lineCount - 1)
                        offset.x <= layout.getLineRight(lineIdx) + 10.dp.toPx()
                    } else {
                        true
                    }
                    if (hitText) onSeek(timeMs) else onTapBlank()
                }
            }
            .padding(top = 2.dp, bottom = 2.dp, end = 8.dp)
    )
}

/**
 * 60/120fps 本地插值播放进度时钟：
 * 基于 PlayerController 的 500ms 锚点做本地平滑外推，只在歌词页激活且播放中运行时消耗帧回调，
 * 暂停或切走时立即停帧。
 */
@Composable
private fun rememberInterpolatedPositionMs(
    basePositionMs: Long,
    isPlaying: Boolean,
    enabled: Boolean
): State<Long> {
    val result = remember { mutableLongStateOf(basePositionMs) }
    var anchorPosMs by remember { mutableLongStateOf(basePositionMs) }
    var anchorNanos by remember { mutableLongStateOf(System.nanoTime()) }

    LaunchedEffect(basePositionMs, isPlaying) {
        anchorPosMs = basePositionMs
        anchorNanos = System.nanoTime()
        result.longValue = basePositionMs
    }

    LaunchedEffect(isPlaying, enabled) {
        if (!isPlaying || !enabled) return@LaunchedEffect
        while (true) {
            withFrameNanos { frameNanos ->
                val deltaMs = ((frameNanos - anchorNanos) / 1_000_000L).coerceIn(0L, 650L)
                result.longValue = anchorPosMs + deltaMs
            }
        }
    }
    return result
}
