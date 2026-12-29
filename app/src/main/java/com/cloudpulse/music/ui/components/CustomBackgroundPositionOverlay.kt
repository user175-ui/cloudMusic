package com.cloudpulse.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudpulse.music.data.local.CustomBackgroundStore
import com.cloudpulse.music.data.model.BackgroundTransformMath
import com.cloudpulse.music.data.model.BackgroundTransformOverride
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * 全屏沉浸式背景位置与缩放调整浮层：
 * - 支持全屏双指捏合缩放（1.0x～3.0x）与单指/双指拖拽平移，0 延迟跟手响应；
 * - 拖拽/缩放期间淡入三分九宫格辅助线（中心对齐时微光提示），松手柔和淡出；
 * - 底部悬浮控制条支持单手滑块缩放微调、原图/实际效果切换、一键重置居中、取消与完成。
 */
@Composable
fun CustomBackgroundPositionOverlay(
    item: CustomBackgroundItem,
    config: CustomBackgroundConfig,
    allItems: List<CustomBackgroundItem>,
    fluidColorsProvider: () -> FluidColors,
    store: CustomBackgroundStore,
    onCancel: () -> Unit,
    onConfirm: (scale: Float, offsetX: Float, offsetY: Float) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val accent = if (colors.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

    var scale by remember(item.id) { mutableFloatStateOf(item.scale.coerceIn(CustomBackgroundItem.MIN_SCALE, CustomBackgroundItem.MAX_SCALE)) }
    var offsetX by remember(item.id) { mutableFloatStateOf(item.offsetX) }
    var offsetY by remember(item.id) { mutableFloatStateOf(item.offsetY) }
    var isGesturing by remember { mutableStateOf(false) }
    var previewClearOriginal by remember { mutableStateOf(false) }

    var mediaSize by remember(item.id) {
        mutableStateOf(
            if (item.mediaWidth > 0 && item.mediaHeight > 0) item.mediaWidth to item.mediaHeight else 0 to 0
        )
    }
    LaunchedEffect(item.id, item.mediaWidth, item.mediaHeight) {
        if (item.mediaWidth > 0 && item.mediaHeight > 0) {
            mediaSize = item.mediaWidth to item.mediaHeight
        } else {
            mediaSize = withContext(Dispatchers.IO) { store.probeMediaDimensions(item) }
        }
    }

    BackHandler(onBack = onCancel)

    val gridAlpha by animateFloatAsState(
        targetValue = if (isGesturing) 1f else 0f,
        animationSpec = tween(durationMillis = if (isGesturing) 140 else 320),
        label = "positionGridAlpha"
    )

    val previewConfig = remember(config, item.id, previewClearOriginal) {
        if (previewClearOriginal) {
            config.copy(selectedId = item.id, blurProgress = 0f, scrimAlpha = 0.08f)
        } else {
            config.copy(selectedId = item.id)
        }
    }

    val liveOverride = BackgroundTransformOverride(
        itemId = item.id,
        scale = scale,
        offsetX = offsetX,
        offsetY = offsetY
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // 实时背景渲染层
        AppBackgroundLayer(
            fluidColorsProvider = fluidColorsProvider,
            config = previewConfig,
            items = allItems,
            store = store,
            transformOverride = liveOverride,
            forceFluid = false,
            isActive = true,
            blobAlpha = 0.72f,
            modifier = Modifier.fillMaxSize()
        )

        // 全屏手势捕获区：支持单指平移 + 双指以指心缩放与平移
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.id, containerW, containerH, mediaSize) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        isGesturing = true
                        try {
                            do {
                                val event = awaitPointerEvent()
                                val anyPressed = event.changes.any { it.pressed }
                                if (anyPressed) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val hasTransform = zoom != 1f || pan != Offset.Zero
                                    if (hasTransform) {
                                        val cx = if (centroid != Offset.Unspecified) centroid.x - containerW * 0.5f else 0f
                                        val cy = if (centroid != Offset.Unspecified) centroid.y - containerH * 0.5f else 0f
                                        val (nextScale, nextOx, nextOy) = BackgroundTransformMath.applyGestureDelta(
                                            containerW = containerW,
                                            containerH = containerH,
                                            mediaW = mediaSize.first,
                                            mediaH = mediaSize.second,
                                            currentScale = scale,
                                            currentOffsetX = offsetX,
                                            currentOffsetY = offsetY,
                                            zoomChange = zoom,
                                            panDeltaXPx = pan.x,
                                            panDeltaYPx = pan.y,
                                            centroidOffsetFromCenterXPx = cx,
                                            centroidOffsetFromCenterYPx = cy
                                        )
                                        scale = nextScale
                                        offsetX = nextOx
                                        offsetY = nextOy
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            isGesturing = false
                        }
                    }
                }
        )

        // 构图三分九宫格辅助线 + 居中十字微光提示
        if (gridAlpha > 0.01f) {
            val nearCenterX = abs(offsetX) < 0.012f
            val nearCenterY = abs(offsetY) < 0.012f
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val lineColor = Color.White.copy(alpha = 0.28f * gridAlpha)
                val strokePx = 1.dp.toPx()

                // 三分线
                drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokePx)
                drawLine(lineColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokePx)
                drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokePx)
                drawLine(lineColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokePx)

                // 居中对齐指示线
                if (nearCenterX) {
                    drawLine(
                        color = accent.copy(alpha = 0.65f * gridAlpha),
                        start = Offset(w * 0.5f, 0f),
                        end = Offset(w * 0.5f, h),
                        strokeWidth = 1.4.dp.toPx()
                    )
                }
                if (nearCenterY) {
                    drawLine(
                        color = accent.copy(alpha = 0.65f * gridAlpha),
                        start = Offset(0f, h * 0.5f),
                        end = Offset(w, h * 0.5f),
                        strokeWidth = 1.4.dp.toPx()
                    )
                }
            }
        }

        // 顶部悬浮引导栏
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xB80E111A))
                .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CenterFocusStrong,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "调整背景位置与缩放",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "单指拖动构图 · 双指捏合缩放",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (previewClearOriginal) accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f))
                    .clickable { previewClearOriginal = !previewClearOriginal }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = if (previewClearOriginal) accent else Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (previewClearOriginal) "看效果" else "看原图",
                    color = if (previewClearOriginal) accent else Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 底部悬浮控制卡片（缩放滑块 + 重置/取消/完成）
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xCC0E111A))
                .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "缩放倍率",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = String.format(Locale.US, "%.2fx", scale),
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Slider(
                value = scale.coerceIn(CustomBackgroundItem.MIN_SCALE, CustomBackgroundItem.MAX_SCALE),
                onValueChange = { nextScale ->
                    val geom = BackgroundTransformMath.computeGeometry(
                        containerW = containerW,
                        containerH = containerH,
                        mediaW = mediaSize.first,
                        mediaH = mediaSize.second,
                        scale = nextScale,
                        offsetX = offsetX,
                        offsetY = offsetY
                    )
                    scale = geom.userScale
                    offsetX = geom.clampedOffsetX
                    offsetY = geom.clampedOffsetY
                },
                valueRange = CustomBackgroundItem.MIN_SCALE..CustomBackgroundItem.MAX_SCALE,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = onCancel)
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " 取消",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable {
                            scale = CustomBackgroundItem.DEFAULT_SCALE
                            offsetX = 0f
                            offsetY = 0f
                        }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " 重置",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1.2f)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            val finalGeom = BackgroundTransformMath.computeGeometry(
                                containerW = containerW,
                                containerH = containerH,
                                mediaW = mediaSize.first,
                                mediaH = mediaSize.second,
                                scale = scale,
                                offsetX = offsetX,
                                offsetY = offsetY
                            )
                            onConfirm(
                                finalGeom.userScale,
                                finalGeom.clampedOffsetX,
                                finalGeom.clampedOffsetY
                            )
                        }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color(0xFF0B0D14),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " 完成",
                        color = Color(0xFF0B0D14),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
