package com.cloudpulse.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.EQUALIZER_BANDS
import com.cloudpulse.music.data.model.EQ_MAX_DB
import com.cloudpulse.music.data.model.EQ_MIN_DB
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.EqualizerPreset
import com.cloudpulse.music.player.EqualizerAudioProcessor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
data class EqualizerPanelColors(
    val fg: Color,
    val fgSecondary: Color,
    val fgMuted: Color,
    val cardBg: Color,
    val pillBg: Color,
    val activeBg: Color,
    val activeFg: Color,
    val accent: Color,
    val trackBg: Color
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ConnectedEqualizerPanel(
    config: EqualizerConfig,
    colors: EqualizerPanelColors,
    preferences: UserPreferences,
    equalizerProcessor: EqualizerAudioProcessor,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    EqualizerPanel(
        config = config,
        colors = colors,
        onToggleEnabled = { enabled ->
            equalizerProcessor.updateConfig(config.copy(enabled = enabled))
            scope.launch { preferences.setEqualizerEnabled(enabled) }
        },
        onSelectPreset = { preset ->
            val nextGains = if (preset == EqualizerPreset.CUSTOM) {
                config.normalizedGains()
            } else {
                preset.gainsDb
            }
            equalizerProcessor.updateConfig(
                EqualizerConfig(enabled = true, preset = preset, bandGainsDb = nextGains)
            )
            scope.launch { preferences.selectEqualizerPreset(preset) }
        },
        onPreviewBandGains = { gains ->
            equalizerProcessor.updateConfig(
                EqualizerConfig(
                    enabled = true,
                    preset = EqualizerPreset.CUSTOM,
                    bandGainsDb = gains
                )
            )
        },
        onCommitBandGains = { gains ->
            equalizerProcessor.updateConfig(
                EqualizerConfig(
                    enabled = true,
                    preset = EqualizerPreset.CUSTOM,
                    bandGainsDb = gains
                )
            )
            scope.launch { preferences.setEqualizerBandGains(gains, enable = true) }
        },
        onReset = {
            equalizerProcessor.updateConfig(
                config.copy(
                    preset = EqualizerPreset.FLAT,
                    bandGainsDb = EqualizerPreset.FLAT.gainsDb
                )
            )
            scope.launch { preferences.resetEqualizer() }
            onToast("均衡器已重置为原声")
        },
        modifier = modifier
    )
}

@Composable
fun EqualizerPanel(
    config: EqualizerConfig,
    colors: EqualizerPanelColors,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onPreviewBandGains: (List<Float>) -> Unit,
    onCommitBandGains: (List<Float>) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    var localGains by remember(config) { mutableStateOf(config.normalizedGains()) }
    val latestGains by rememberUpdatedState(localGains)
    val latestPreview by rememberUpdatedState(onPreviewBandGains)
    val latestCommit by rememberUpdatedState(onCommitBandGains)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶栏：标题 + 状态 + 重置 + 总开关
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "均衡器",
                    color = colors.fg,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = config.statusSummary,
                    color = if (config.enabled) colors.accent else colors.fgSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "重置",
                    color = colors.fg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.pillBg)
                        .clickable {
                            localGains = EqualizerPreset.FLAT.gainsDb
                            onReset()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Switch(
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.activeFg,
                        checkedTrackColor = colors.accent,
                        uncheckedThumbColor = colors.fgSecondary,
                        uncheckedTrackColor = colors.pillBg,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }

        // 预设胶囊横向选择
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(EqualizerPreset.entries, key = { it.name }) { preset ->
                val selected = config.enabled && config.preset == preset
                Text(
                    text = preset.label,
                    color = if (selected) colors.activeFg else colors.fgSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) colors.activeBg else colors.pillBg)
                        .clickable {
                            if (preset != EqualizerPreset.CUSTOM) {
                                localGains = preset.gainsDb
                            }
                            onSelectPreset(preset)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        // 实时频响曲线卡片
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.cardBg)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .alpha(if (config.enabled) 1f else 0.38f)
        ) {
            EqualizerResponseCurve(
                gainsDb = localGains,
                accentColor = colors.accent,
                baselineColor = colors.fgMuted.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
            )
        }

        // 5 段竖向自定义推子
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.cardBg)
                .padding(horizontal = 10.dp, vertical = 14.dp)
                .alpha(if (config.enabled) 1f else 0.62f),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            EQUALIZER_BANDS.forEachIndexed { index, band ->
                val gain = localGains.getOrElse(index) { 0f }
                val gainInt = gain.roundToInt()
                val gainText = when {
                    gainInt > 0 -> "+$gainInt"
                    else -> "$gainInt"
                }
                val shortLabel = when (band.label) {
                    "3.6kHz" -> "3.6k"
                    "14kHz" -> "14k"
                    else -> band.label
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "${gainText}dB",
                        color = if (config.enabled && gainInt != 0) colors.accent else colors.fgSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    VerticalBandFader(
                        gainDb = gain,
                        accentColor = if (config.enabled) colors.accent else colors.fgMuted,
                        trackColor = colors.trackBg,
                        thumbBorderColor = colors.cardBg,
                        onGainChange = { nextGain ->
                            val updated = latestGains.toMutableList().apply {
                                while (size < EQUALIZER_BANDS.size) add(0f)
                                set(index, nextGain)
                            }
                            localGains = updated
                            latestPreview(updated)
                        },
                        onGainCommit = {
                            latestCommit(latestGains)
                        },
                        modifier = Modifier
                            .width(44.dp)
                            .height(152.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = shortLabel,
                        color = colors.fgSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun EqualizerResponseCurve(
    gainsDb: List<Float>,
    accentColor: Color,
    baselineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val padX = 12.dp.toPx()
        val padY = 8.dp.toPx()
        val usableW = (w - padX * 2f).coerceAtLeast(1f)
        val usableH = (h - padY * 2f).coerceAtLeast(1f)
        val midY = padY + usableH / 2f

        // 0 dB 参考中线
        drawLine(
            color = baselineColor,
            start = Offset(padX, midY),
            end = Offset(w - padX, midY),
            strokeWidth = 1.dp.toPx()
        )

        val count = EQUALIZER_BANDS.size
        val points = List(count) { i ->
            val x = if (count <= 1) w / 2f else padX + usableW * (i.toFloat() / (count - 1))
            val norm = ((gainsDb.getOrElse(i) { 0f } - EQ_MIN_DB) / (EQ_MAX_DB - EQ_MIN_DB)).coerceIn(0f, 1f)
            val y = padY + usableH * (1f - norm)
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val cx = (p0.x + p1.x) / 2f
                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.02f)),
                startY = padY,
                endY = h
            )
        )

        drawPath(
            path = linePath,
            color = accentColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )

        points.forEach { pt ->
            drawCircle(
                color = accentColor,
                radius = 3.8.dp.toPx(),
                center = pt
            )
        }
    }
}

@Composable
private fun VerticalBandFader(
    gainDb: Float,
    accentColor: Color,
    trackColor: Color,
    thumbBorderColor: Color,
    onGainChange: (Float) -> Unit,
    onGainCommit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var heightPx by remember { mutableStateOf(0) }
    val thumbRadiusPx = with(LocalDensity.current) { 8.5.dp.toPx() }
    val latestOnGainChange by rememberUpdatedState(onGainChange)
    val latestOnGainCommit by rememberUpdatedState(onGainCommit)

    fun mapYToGainDb(y: Float): Float {
        if (heightPx <= 0) return 0f
        val top = thumbRadiusPx
        val bottom = (heightPx - thumbRadiusPx).coerceAtLeast(top + 1f)
        val fraction = (1f - ((y - top) / (bottom - top))).coerceIn(0f, 1f)
        val rawDb = EQ_MIN_DB + fraction * (EQ_MAX_DB - EQ_MIN_DB)
        return rawDb.roundToInt().toFloat().coerceIn(EQ_MIN_DB, EQ_MAX_DB)
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { heightPx = it.height }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    latestOnGainChange(mapYToGainDb(offset.y))
                    latestOnGainCommit()
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        latestOnGainChange(mapYToGainDb(offset.y))
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        latestOnGainChange(mapYToGainDb(change.position.y))
                    },
                    onDragEnd = {
                        latestOnGainCommit()
                    },
                    onDragCancel = {
                        latestOnGainCommit()
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val centerX = w / 2f
        val thumbRadius = 8.5.dp.toPx()
        val trackTop = thumbRadius
        val trackBottom = (h - thumbRadius).coerceAtLeast(trackTop + 1f)
        val trackHeight = trackBottom - trackTop
        val trackWidth = 4.5.dp.toPx()

        // 背景轨道
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(centerX - trackWidth / 2f, trackTop),
            size = Size(trackWidth, trackHeight),
            cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
        )

        val midY = trackTop + trackHeight / 2f
        val norm = ((gainDb - EQ_MIN_DB) / (EQ_MAX_DB - EQ_MIN_DB)).coerceIn(0f, 1f)
        val thumbY = trackTop + trackHeight * (1f - norm)

        // 从 0 dB 中线到当前滑块的激活填充条
        val activeTop = minOf(midY, thumbY)
        val activeHeight = kotlin.math.abs(thumbY - midY).coerceAtLeast(2.dp.toPx())
        drawRoundRect(
            color = accentColor.copy(alpha = 0.85f),
            topLeft = Offset(centerX - trackWidth / 2f, activeTop),
            size = Size(trackWidth, activeHeight),
            cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
        )

        // 0 dB 中线刻度
        drawLine(
            color = trackColor.copy(alpha = 0.9f),
            start = Offset(centerX - 8.dp.toPx(), midY),
            end = Offset(centerX + 8.dp.toPx(), midY),
            strokeWidth = 1.2.dp.toPx()
        )

        // 推子圆钮
        drawCircle(
            color = thumbBorderColor,
            radius = thumbRadius + 2.dp.toPx(),
            center = Offset(centerX, thumbY)
        )
        drawCircle(
            color = accentColor,
            radius = thumbRadius,
            center = Offset(centerX, thumbY)
        )
        drawCircle(
            color = Color.White,
            radius = 3.2.dp.toPx(),
            center = Offset(centerX, thumbY)
        )
    }
}
