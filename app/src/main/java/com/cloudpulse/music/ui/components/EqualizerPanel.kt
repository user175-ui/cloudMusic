package com.cloudpulse.music.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import com.cloudpulse.music.data.local.ImpulseResponseStore
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.BuiltInImpulse
import com.cloudpulse.music.data.model.CrossfeedLevel
import com.cloudpulse.music.data.model.CustomImpulseItem
import com.cloudpulse.music.data.model.EQUALIZER_BANDS
import com.cloudpulse.music.data.model.EQ_MAX_DB
import com.cloudpulse.music.data.model.EQ_MIN_DB
import com.cloudpulse.music.data.model.EqualizerConfig
import com.cloudpulse.music.data.model.EqualizerPreset
import com.cloudpulse.music.data.model.ReverbEngineMode
import com.cloudpulse.music.data.model.SoundEffectConfig
import com.cloudpulse.music.data.model.SoundEffectScene
import com.cloudpulse.music.player.EqualizerAudioProcessor
import com.cloudpulse.music.player.SoundEffectAudioProcessor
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

private enum class SoundCenterTab(val label: String) {
    SCENES("场景音效"),
    SPATIAL("空间与脉冲"),
    EQUALIZER("均衡器")
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ConnectedEqualizerPanel(
    config: EqualizerConfig,
    soundEffectConfig: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    colors: EqualizerPanelColors,
    preferences: UserPreferences,
    equalizerProcessor: EqualizerAudioProcessor,
    soundEffectProcessor: SoundEffectAudioProcessor,
    impulseResponseStore: ImpulseResponseStore,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(SoundCenterTab.SCENES) }

    fun preloadAndApplyImpulse(impulseId: String, latestCustom: List<CustomImpulseItem>) {
        scope.launch {
            val ir = impulseResponseStore.loadImpulse(
                impulseId = impulseId,
                targetSampleRate = soundEffectProcessor.currentSampleRate(),
                customItems = latestCustom
            )
            if (ir != null) {
                soundEffectProcessor.updateImpulseResponse(impulseId, ir)
            }
        }
    }

    fun applySoundEffect(next: SoundEffectConfig, commit: Boolean, reloadImpulse: Boolean = false) {
        val clamped = next.clamped()
        soundEffectProcessor.updateConfig(clamped)
        if (reloadImpulse && clamped.enabled && clamped.reverbMode == ReverbEngineMode.CONVOLUTION) {
            preloadAndApplyImpulse(clamped.selectedImpulseId, customImpulses)
        }
        if (commit) {
            scope.launch { preferences.saveSoundEffectConfig(clamped) }
        }
    }

    // SAF 文档选择器：放开 MIME 限制确保 Android 系统能正常选中 .irs 与 .wav 文件
    val importIrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = impulseResponseStore.importFromUri(uri)
            imported.fold(
                onSuccess = { item ->
                    val updatedList = listOf(item) + customImpulses.filterNot { it.id == item.id }
                    preferences.addCustomImpulse(item)
                    val nextFx = soundEffectConfig.copy(
                        enabled = true,
                        scene = SoundEffectScene.CUSTOM,
                        reverbMode = ReverbEngineMode.CONVOLUTION,
                        reverbWet = soundEffectConfig.reverbWet.coerceAtLeast(0.30f),
                        selectedImpulseId = item.fullImpulseId
                    ).clamped()
                    soundEffectProcessor.updateConfig(nextFx)
                    preloadAndApplyImpulse(item.fullImpulseId, updatedList)
                    preferences.saveSoundEffectConfig(nextFx)
                    onToast("已导入并启用脉冲：${item.name}")
                },
                onFailure = { err ->
                    onToast("导入失败：${err.message ?: "请确认是有效的 WAV / IRS 文件"}")
                }
            )
        }
    }

    val activeCustomName = remember(soundEffectConfig.selectedImpulseId, customImpulses) {
        if (soundEffectConfig.selectedImpulseId.startsWith(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)) {
            val rawId = soundEffectConfig.selectedImpulseId.removePrefix(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)
            customImpulses.firstOrNull { it.id == rawId }?.name
        } else {
            null
        }
    }

    val headerSubtitle = remember(config, soundEffectConfig, activeCustomName) {
        val parts = mutableListOf<String>()
        if (soundEffectConfig.enabled) parts.add(soundEffectConfig.statusSummary(activeCustomName))
        if (config.enabled) parts.add("EQ · ${config.preset.label}")
        if (parts.isEmpty()) "全部直通（原声输出）" else parts.joinToString("  |  ")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶栏：标题 + 实时总览状态 + 重置 + 当前模块总开关
        val isEqTab = selectedTab == SoundCenterTab.EQUALIZER
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "音效中心",
                    color = colors.fg,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = headerSubtitle,
                    color = if (soundEffectConfig.enabled || config.enabled) colors.accent else colors.fgSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            if (isEqTab) {
                                equalizerProcessor.updateConfig(
                                    config.copy(
                                        preset = EqualizerPreset.FLAT,
                                        bandGainsDb = EqualizerPreset.FLAT.gainsDb
                                    )
                                )
                                scope.launch { preferences.resetEqualizer() }
                                onToast("均衡器已重置为原声")
                            } else {
                                val off = SoundEffectConfig(enabled = false, scene = SoundEffectScene.OFF)
                                applySoundEffect(off, commit = true)
                                onToast("空间音效已重置为原声")
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Switch(
                    checked = if (isEqTab) config.enabled else soundEffectConfig.enabled,
                    onCheckedChange = { enabled ->
                        if (isEqTab) {
                            equalizerProcessor.updateConfig(config.copy(enabled = enabled))
                            scope.launch { preferences.setEqualizerEnabled(enabled) }
                        } else {
                            val next = if (enabled && !soundEffectConfig.copy(enabled = true).isEffectivelyActive) {
                                // 若当前参数全为默认，点击开启时默认启用录音棚预设让用户立即感知效果
                                SoundEffectScene.STUDIO.toConfig(soundEffectConfig.selectedImpulseId)
                            } else {
                                soundEffectConfig.copy(enabled = enabled)
                            }
                            applySoundEffect(next, commit = true, reloadImpulse = enabled)
                        }
                    },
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

        // 三段切换胶囊：场景音效 / 空间与脉冲 / 均衡器
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(colors.cardBg)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SoundCenterTab.entries.forEach { tab ->
                val active = selectedTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (active) colors.activeBg else Color.Transparent)
                        .clickable { selectedTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) colors.activeFg else colors.fgSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        when (selectedTab) {
            SoundCenterTab.SCENES -> ScenePresetsTabContent(
                config = soundEffectConfig,
                colors = colors,
                onSelectScene = { scene ->
                    val next = if (scene == SoundEffectScene.OFF) {
                        SoundEffectConfig(enabled = false, scene = SoundEffectScene.OFF)
                    } else {
                        scene.toConfig(soundEffectConfig.selectedImpulseId)
                    }
                    applySoundEffect(next, commit = true, reloadImpulse = true)
                    onToast(if (scene == SoundEffectScene.OFF) "已切回原声直通" else "已开启「${scene.label}」音效")
                }
            )

            SoundCenterTab.SPATIAL -> SpatialAndImpulseTabContent(
                config = soundEffectConfig,
                customImpulses = customImpulses,
                colors = colors,
                onPreview = { next -> applySoundEffect(next, commit = false) },
                onCommit = { next, reloadIr -> applySoundEffect(next, commit = true, reloadImpulse = reloadIr) },
                onImportCustomIr = { importIrLauncher.launch(arrayOf("*/*")) },
                onDeleteCustomIr = { item ->
                    scope.launch {
                        impulseResponseStore.deleteCustomImpulse(item)
                        preferences.removeCustomImpulse(item.id)
                        if (soundEffectConfig.selectedImpulseId == item.fullImpulseId) {
                            val fallback = soundEffectConfig.copy(
                                selectedImpulseId = BuiltInImpulse.STUDIO_CONTROL_ROOM.id
                            )
                            applySoundEffect(fallback, commit = true, reloadImpulse = true)
                        }
                        onToast("已移除脉冲：${item.name}")
                    }
                }
            )

            SoundCenterTab.EQUALIZER -> EqualizerBandEditorContent(
                config = config,
                colors = colors,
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
                }
            )
        }
    }
}

@Composable
private fun ScenePresetsTabContent(
    config: SoundEffectConfig,
    colors: EqualizerPanelColors,
    onSelectScene: (SoundEffectScene) -> Unit
) {
    val displayScenes = remember {
        SoundEffectScene.entries.filter { it != SoundEffectScene.CUSTOM }
    }
    val rows = remember(displayScenes) { displayScenes.chunked(2) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { scene ->
                    val selected = if (scene == SoundEffectScene.OFF) {
                        !config.enabled || config.scene == SoundEffectScene.OFF
                    } else {
                        config.enabled && config.scene == scene
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) colors.accent.copy(alpha = 0.18f) else colors.cardBg)
                            .border(
                                width = if (selected) 1.2.dp else 0.7.dp,
                                color = if (selected) colors.accent.copy(alpha = 0.75f) else colors.trackBg,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectScene(scene) }
                            .padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = scene.label,
                                color = if (selected) colors.accent else colors.fg,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = scene.badge,
                                color = if (selected) colors.activeFg else colors.fgSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) colors.accent else colors.pillBg)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = scene.subtitle,
                            color = colors.fgSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        Text(
            text = "内置 5 组 OpenAIR 真实物理空间脉冲（CC BY 4.0），可在「空间与脉冲」微调或导入外部 .wav / .irs",
            color = colors.fgMuted,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpatialAndImpulseTabContent(
    config: SoundEffectConfig,
    customImpulses: List<CustomImpulseItem>,
    colors: EqualizerPanelColors,
    onPreview: (SoundEffectConfig) -> Unit,
    onCommit: (SoundEffectConfig, Boolean) -> Unit,
    onImportCustomIr: () -> Unit,
    onDeleteCustomIr: (CustomImpulseItem) -> Unit
) {
    var localConfig by remember(config) { mutableStateOf(config) }
    val latest by rememberUpdatedState(localConfig)

    fun mutatePreview(transform: (SoundEffectConfig) -> SoundEffectConfig) {
        val next = transform(latest).copy(enabled = true, scene = SoundEffectScene.CUSTOM).clamped()
        localConfig = next
        onPreview(next)
    }

    fun mutateCommit(reloadIr: Boolean = false, transform: (SoundEffectConfig) -> SoundEffectConfig) {
        val next = transform(latest).copy(enabled = true, scene = SoundEffectScene.CUSTOM).clamped()
        localConfig = next
        onCommit(next, reloadIr)
    }

    Column(
        modifier = Modifier.alpha(if (localConfig.enabled) 1f else 0.72f),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 卡片 1：声学空间与脉冲响应卷积
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.cardBg)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("声学空间引擎", color = colors.fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = localConfig.reverbMode.label,
                    color = colors.accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReverbEngineMode.entries.forEach { mode ->
                    val act = localConfig.reverbMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (act) colors.activeBg else colors.pillBg)
                            .clickable {
                                mutateCommit(reloadIr = mode == ReverbEngineMode.CONVOLUTION) {
                                    it.copy(
                                        reverbMode = mode,
                                        reverbWet = if (mode != ReverbEngineMode.OFF && it.reverbWet < 0.05f) 0.30f else it.reverbWet
                                    )
                                }
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            color = if (act) colors.activeFg else colors.fgSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            if (localConfig.reverbMode == ReverbEngineMode.CONVOLUTION) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("真实脉冲响应 (IR / IRS)", color = colors.fgSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.16f))
                            .clickable(onClick = onImportCustomIr)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "导入脉冲",
                            tint = colors.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "导入 .wav / .irs",
                            color = colors.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BuiltInImpulse.entries.forEach { ir ->
                        val selected = localConfig.selectedImpulseId == ir.id
                        Text(
                            text = ir.label,
                            color = if (selected) colors.activeFg else colors.fgSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) colors.activeBg else colors.pillBg)
                                .clickable {
                                    mutateCommit(reloadIr = true) {
                                        it.copy(
                                            reverbMode = ReverbEngineMode.CONVOLUTION,
                                            selectedImpulseId = ir.id,
                                            reverbWet = ir.defaultWet
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (customImpulses.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("已导入脉冲", color = colors.fgMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        customImpulses.forEach { item ->
                            val selected = localConfig.selectedImpulseId == item.fullImpulseId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.pillBg.copy(alpha = 0.65f))
                                    .clickable {
                                        mutateCommit(reloadIr = true) {
                                            it.copy(
                                                reverbMode = ReverbEngineMode.CONVOLUTION,
                                                selectedImpulseId = item.fullImpulseId
                                            )
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = item.name,
                                        color = if (selected) colors.accent else colors.fg,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.sampleRate / 1000}kHz · ${item.channels}ch · ${"%.2f".format(item.durationMs / 1000f)}s",
                                        color = colors.fgMuted,
                                        fontSize = 10.5.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "删除脉冲",
                                    tint = colors.fgSecondary,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .clickable { onDeleteCustomIr(item) }
                                        .padding(2.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (localConfig.reverbMode != ReverbEngineMode.OFF) {
                EffectParamSlider(
                    title = "空间混合度",
                    valueText = "${(localConfig.reverbWet * 100).roundToInt()}%",
                    value = localConfig.reverbWet,
                    valueRange = 0f..0.85f,
                    colors = colors,
                    onValueChange = { v -> mutatePreview { it.copy(reverbWet = v) } },
                    onValueChangeFinished = { onCommit(latest, false) }
                )
            }

            if (localConfig.reverbMode == ReverbEngineMode.ALGORITHMIC) {
                EffectParamSlider(
                    title = "房间大小",
                    valueText = "${(localConfig.reverbRoomSize * 100).roundToInt()}%",
                    value = localConfig.reverbRoomSize,
                    valueRange = 0.10f..0.95f,
                    colors = colors,
                    onValueChange = { v -> mutatePreview { it.copy(reverbRoomSize = v) } },
                    onValueChangeFinished = { onCommit(latest, false) }
                )
                EffectParamSlider(
                    title = "吸音阻尼",
                    valueText = "${(localConfig.reverbDamping * 100).roundToInt()}%",
                    value = localConfig.reverbDamping,
                    valueRange = 0.05f..0.95f,
                    colors = colors,
                    onValueChange = { v -> mutatePreview { it.copy(reverbDamping = v) } },
                    onValueChangeFinished = { onCommit(latest, false) }
                )
            }
        }

        // 卡片 2：3D 环绕与 8D 律动旋转
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.cardBg)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("3D 声场与环绕", color = colors.fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            EffectParamSlider(
                title = "立体声声场宽度",
                valueText = "${(localConfig.stereoWidth * 100).roundToInt()}%",
                value = localConfig.stereoWidth,
                valueRange = 0.50f..2.00f,
                colors = colors,
                onValueChange = { v -> mutatePreview { it.copy(stereoWidth = v) } },
                onValueChangeFinished = { onCommit(latest, false) }
            )
            EffectParamSlider(
                title = "3D 空间扩散",
                valueText = "${(localConfig.surround3d * 100).roundToInt()}%",
                value = localConfig.surround3d,
                valueRange = 0f..1.0f,
                colors = colors,
                onValueChange = { v -> mutatePreview { it.copy(surround3d = v) } },
                onValueChangeFinished = { onCommit(latest, false) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("8D 双耳绕头环绕", color = colors.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("含真实人头绕射延迟（ITD）与头影滤波", color = colors.fgMuted, fontSize = 11.sp)
                }
                Switch(
                    checked = localConfig.rotate8dEnabled,
                    onCheckedChange = { checked ->
                        mutateCommit { it.copy(rotate8dEnabled = checked) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.activeFg,
                        checkedTrackColor = colors.accent,
                        uncheckedThumbColor = colors.fgSecondary,
                        uncheckedTrackColor = colors.pillBg,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
            if (localConfig.rotate8dEnabled) {
                val periodSec = 1f / localConfig.rotate8dSpeedHz.coerceAtLeast(0.05f)
                EffectParamSlider(
                    title = "环绕旋转速度",
                    valueText = "${"%.1f".format(periodSec)}秒/圈",
                    value = localConfig.rotate8dSpeedHz,
                    valueRange = 0.05f..0.40f,
                    colors = colors,
                    onValueChange = { v -> mutatePreview { it.copy(rotate8dSpeedHz = v) } },
                    onValueChangeFinished = { onCommit(latest, false) }
                )
            }
        }

        // 卡片 3：音色染色与耳机自然听感
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.cardBg)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("音色染色与耳机监听", color = colors.fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            EffectParamSlider(
                title = "动态谐波低音",
                valueText = "${(localConfig.bassBoost * 100).roundToInt()}%",
                value = localConfig.bassBoost,
                valueRange = 0f..1.0f,
                colors = colors,
                onValueChange = { v -> mutatePreview { it.copy(bassBoost = v) } },
                onValueChangeFinished = { onCommit(latest, false) }
            )
            EffectParamSlider(
                title = "电子管温暖染色",
                valueText = "${(localConfig.tubeWarmth * 100).roundToInt()}%",
                value = localConfig.tubeWarmth,
                valueRange = 0f..1.0f,
                colors = colors,
                onValueChange = { v -> mutatePreview { it.copy(tubeWarmth = v) } },
                onValueChangeFinished = { onCommit(latest, false) }
            )
            Text("BS2B 耳机自然交叉馈送", color = colors.fgSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CrossfeedLevel.entries.forEach { level ->
                    val act = localConfig.crossfeed == level
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (act) colors.activeBg else colors.pillBg)
                            .clickable { mutateCommit { it.copy(crossfeed = level) } }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = level.label,
                            color = if (act) colors.activeFg else colors.fgSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectParamSlider(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    colors: EqualizerPanelColors,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = colors.fgSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.trackBg
            ),
            modifier = Modifier.height(32.dp)
        )
    }
}

@Composable
private fun EqualizerBandEditorContent(
    config: EqualizerConfig,
    colors: EqualizerPanelColors,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onPreviewBandGains: (List<Float>) -> Unit,
    onCommitBandGains: (List<Float>) -> Unit
) {
    var localGains by remember(config) { mutableStateOf(config.normalizedGains()) }
    val latestGains by rememberUpdatedState(localGains)
    val latestPreview by rememberUpdatedState(onPreviewBandGains)
    val latestCommit by rememberUpdatedState(onCommitBandGains)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                val gainText = if (gainInt > 0) "+$gainInt" else "$gainInt"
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

        drawRoundRect(
            color = trackColor,
            topLeft = Offset(centerX - trackWidth / 2f, trackTop),
            size = Size(trackWidth, trackHeight),
            cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
        )

        val midY = trackTop + trackHeight / 2f
        val norm = ((gainDb - EQ_MIN_DB) / (EQ_MAX_DB - EQ_MIN_DB)).coerceIn(0f, 1f)
        val thumbY = trackTop + trackHeight * (1f - norm)

        val activeTop = minOf(midY, thumbY)
        val activeHeight = kotlin.math.abs(thumbY - midY).coerceAtLeast(2.dp.toPx())
        drawRoundRect(
            color = accentColor.copy(alpha = 0.85f),
            topLeft = Offset(centerX - trackWidth / 2f, activeTop),
            size = Size(trackWidth, activeHeight),
            cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
        )

        drawLine(
            color = trackColor.copy(alpha = 0.9f),
            start = Offset(centerX - 8.dp.toPx(), midY),
            end = Offset(centerX + 8.dp.toPx(), midY),
            strokeWidth = 1.2.dp.toPx()
        )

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
