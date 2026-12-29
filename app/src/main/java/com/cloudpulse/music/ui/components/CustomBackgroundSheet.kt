package com.cloudpulse.music.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.cloudpulse.music.data.local.CustomBackgroundStore
import com.cloudpulse.music.data.local.UserPreferences
import com.cloudpulse.music.data.model.BackgroundMediaType
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalAdaptiveLayout
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 自定义背景实时预览与管理底部面板：
 * - 使用极浅遮罩以便拖动滑块或切换背景卡片时，上方区域可实时透视底层真实界面变化；
 * - 媒体选择启动器由外层常驻页面持有，通过 [onPickFromGallery]（系统相册 Photo Picker）与 [onPickFromFiles]（系统文件管理器）拉起，彻底避免弹窗重建丢回调；
 * - 内嵌实时状态提示条，确保导入成功或失败原因直接可见而不会被底部弹窗遮挡。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomBackgroundSheet(
    config: CustomBackgroundConfig,
    items: List<CustomBackgroundItem>,
    fluidColors: FluidColors,
    store: CustomBackgroundStore,
    preferences: UserPreferences,
    importing: Boolean,
    statusBanner: Pair<Boolean, String>?,
    onClearStatusBanner: () -> Unit,
    onPickFromGallery: () -> Unit,
    onPickFromFiles: () -> Unit,
    onAdjustPosition: (CustomBackgroundItem) -> Unit,
    onPreviewConfigChange: (CustomBackgroundConfig?) -> Unit,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit
) {
    val colors = LocalCloudPulseColors.current
    val adaptive = LocalAdaptiveLayout.current
    val scope = rememberCoroutineScope()

    var localConfig by remember { mutableStateOf(config) }
    LaunchedEffect(config) {
        localConfig = config
    }
    DisposableEffect(Unit) {
        onDispose { onPreviewConfigChange(null) }
    }

    fun commitConfig(updated: CustomBackgroundConfig) {
        val safe = updated.clamped()
        localConfig = safe
        onPreviewConfigChange(safe)
        scope.launch {
            preferences.saveCustomBackgroundConfig(safe)
        }
    }

    val sheetBg = if (colors.isDark) Color(0xEC121520) else Color(0xF0F5F7FC)
    val cardBg = if (colors.isDark) Color.White.copy(alpha = 0.07f) else colors.fg.copy(alpha = 0.05f)
    val pillBg = if (colors.isDark) Color.White.copy(alpha = 0.14f) else colors.fg.copy(alpha = 0.09f)
    val accent = if (colors.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

    val selectedItem = remember(localConfig.selectedId, items) {
        localConfig.selectedId?.let { id -> items.firstOrNull { it.id == id } }
    }
    val customActive = selectedItem != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = adaptive.sheetMaxWidth,
        containerColor = sheetBg,
        contentColor = colors.fg,
        // 极浅遮罩：保留上方大片真实界面透视，拖动滑块时所见即所得
        scrimColor = Color.Black.copy(alpha = 0.06f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 顶栏：标题 + 当前状态 + 相册/文件导入按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "自定义背景",
                        color = colors.fg,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (selectedItem != null) {
                            "当前：${selectedItem.mediaType.badge} · ${selectedItem.name}"
                        } else {
                            "当前：默认专辑封面流体"
                        },
                        color = colors.fgSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (customActive) {
                        Text(
                            text = "默认",
                            color = colors.fgSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(pillBg)
                                .clickable {
                                    commitConfig(localConfig.copy(selectedId = null))
                                    onToast("已恢复默认专辑封面流体背景")
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillBg)
                            .clickable(enabled = !importing, onClick = onPickFromFiles)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "从文件选择",
                            tint = colors.fg,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "文件",
                            color = colors.fg,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.primaryBtnBg)
                            .clickable(enabled = !importing, onClick = onPickFromGallery)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (importing) {
                            CircularProgressIndicator(
                                color = colors.primaryBtnFg,
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "导入中",
                                color = colors.primaryBtnFg,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "从相册选择",
                                tint = colors.primaryBtnFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "相册",
                                color = colors.primaryBtnFg,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 内嵌导入状态提示条（避免外层 Toast 被 ModalBottomSheet 窗口遮挡）
            AnimatedVisibility(
                visible = statusBanner != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                statusBanner?.let { (isError, msg) ->
                    val bannerBg = if (isError) {
                        colors.accentRose.copy(alpha = 0.16f)
                    } else {
                        accent.copy(alpha = 0.16f)
                    }
                    val bannerFg = if (isError) colors.accentRose else accent
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bannerBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            color = bannerFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭提示",
                            tint = bannerFg,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(onClick = onClearStatusBanner)
                        )
                    }
                }
            }

            // 背景库横向卡片列表
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "我的背景库",
                        color = colors.fg,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "支持图片 / GIF·WebP / 视频 (≤100MB)",
                        color = colors.fgMuted,
                        fontSize = 11.sp
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    // 默认流体卡片
                    item(key = "bg_default_fluid") {
                        DefaultFluidCard(
                            selected = !customActive,
                            fluidColors = fluidColors,
                            accent = accent,
                            onClick = { commitConfig(localConfig.copy(selectedId = null)) }
                        )
                    }

                    // 已导入的自定义背景卡片
                    items(items, key = { it.id }) { item ->
                        CustomBackgroundCard(
                            item = item,
                            store = store,
                            selected = localConfig.selectedId == item.id,
                            accent = accent,
                            onSelect = {
                                commitConfig(localConfig.copy(selectedId = item.id))
                            },
                            onDelete = {
                                scope.launch {
                                    val wasSelected = localConfig.selectedId == item.id
                                    preferences.removeCustomBackground(item.id)
                                    store.deleteItem(item)
                                    if (wasSelected) {
                                        val reset = localConfig.copy(selectedId = null)
                                        localConfig = reset
                                        onPreviewConfigChange(reset)
                                    }
                                    onToast("已删除背景「${item.name}」")
                                }
                            }
                        )
                    }

                    // 快捷导入占位卡片（默认打开相册）
                    item(key = "bg_add_more") {
                        Box(
                            modifier = Modifier
                                .size(width = 86.dp, height = 114.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(
                                    width = 1.dp,
                                    color = colors.fgMuted.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable(enabled = !importing, onClick = onPickFromGallery),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wallpaper,
                                    contentDescription = "从相册添加背景",
                                    tint = colors.fgSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "相册添加",
                                    color = colors.fgSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // 视觉调节卡片：模糊度 & 遮罩浓度
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cardBg)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .alpha(if (customActive) 1f else 0.52f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "实时画质与可读性调节",
                        color = colors.fg,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!customActive) {
                        Text(
                            text = "选中自定义背景后生效",
                            color = colors.fgMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                BackgroundSliderRow(
                    title = "背景模糊度",
                    valueText = "${(localConfig.blurProgress * 100f).roundToInt()}%",
                    value = localConfig.blurProgress,
                    valueRange = 0f..1f,
                    enabled = customActive,
                    accent = accent,
                    onValueChange = { v ->
                        val next = localConfig.copy(blurProgress = v).clamped()
                        localConfig = next
                        onPreviewConfigChange(next)
                    },
                    onValueChangeFinished = { commitConfig(localConfig) }
                )

                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    Text(
                        text = "提示：实时背景模糊需要 Android 12 及以上系统，当前可通过遮罩浓度优化文字清晰度。",
                        color = colors.fgMuted,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp
                    )
                }

                BackgroundSliderRow(
                    title = if (colors.isDark) "深色遮罩压暗" else "浅色遮罩提亮",
                    valueText = "${(localConfig.scrimAlpha * 100f).roundToInt()}%",
                    value = localConfig.scrimAlpha,
                    valueRange = 0f..CustomBackgroundConfig.MAX_SCRIM_ALPHA,
                    enabled = customActive,
                    accent = accent,
                    onValueChange = { v ->
                        val next = localConfig.copy(scrimAlpha = v).clamped()
                        localConfig = next
                        onPreviewConfigChange(next)
                    },
                    onValueChangeFinished = { commitConfig(localConfig) }
                )
            }

            // 位置与缩放调整入口卡片（全屏双指缩放 + 单指拖拽）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cardBg)
                    .alpha(if (customActive) 1f else 0.52f)
                    .clickable(enabled = customActive) {
                        selectedItem?.let(onAdjustPosition)
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (customActive) accent.copy(alpha = 0.16f) else pillBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = null,
                            tint = if (customActive) accent else colors.fgMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "调整位置与缩放",
                            color = colors.fg,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                selectedItem == null -> "选中自定义背景后可双指缩放与拖动"
                                selectedItem.hasCustomTransform ->
                                    "当前：${String.format(java.util.Locale.US, "%.2fx", selectedItem.scale)} · 已自定义构图位置"
                                else -> "当前：1.00x 默认居中（支持拖动与缩放）"
                            },
                            color = colors.fgSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = "调整",
                    color = if (customActive) colors.primaryBtnFg else colors.fgMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (customActive) colors.primaryBtnBg else pillBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // 生效范围开关：播放页 / 心动页是否保持专辑封面流体
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cardBg)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "播放页 / 心动页保持专辑封面流体",
                        color = colors.fg,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (localConfig.keepFluidOnPlayer) {
                            "列表与音乐库用自定义背景，播放页与心动页保留封面动态配色"
                        } else {
                            "全站统一生效（含全屏播放页与心动页）"
                        },
                        color = colors.fgSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
                Switch(
                    checked = localConfig.keepFluidOnPlayer,
                    onCheckedChange = { checked ->
                        commitConfig(localConfig.copy(keepFluidOnPlayer = checked))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.primaryBtnFg,
                        checkedTrackColor = colors.primaryBtnBg,
                        uncheckedThumbColor = colors.fgSecondary,
                        uncheckedTrackColor = pillBg
                    )
                )
            }
        }
    }
}

@Composable
private fun DefaultFluidCard(
    selected: Boolean,
    fluidColors: FluidColors,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .size(width = 86.dp, height = 114.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        fluidColors.primary,
                        fluidColors.secondary,
                        fluidColors.accent
                    )
                )
            )
            .border(
                width = if (selected) 2.2.dp else 0.8.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.22f),
                shape = shape
            )
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                    )
                )
        )

        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 12.dp)
                .size(24.dp)
        )

        Text(
            text = "默认流体",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 8.dp, vertical = 7.dp)
        )

        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "已选中",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun CustomBackgroundCard(
    item: CustomBackgroundItem,
    store: CustomBackgroundStore,
    selected: Boolean,
    accent: Color,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val thumbFile = remember(item) { store.resolveThumbnailFile(item) }
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .size(width = 86.dp, height = 114.dp)
            .clip(shape)
            .background(Color(0xFF1A1E2A))
            .border(
                width = if (selected) 2.2.dp else 0.8.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.18f),
                shape = shape
            )
            .clickable(onClick = onSelect)
    ) {
        if (thumbFile != null) {
            val req = remember(thumbFile.absolutePath, thumbFile.lastModified()) {
                ImageRequest.Builder(context)
                    .data(thumbFile)
                    .allowHardware(false)
                    .size(260)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 底部可读性渐变压暗
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.18f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.68f)
                        )
                    )
                )
        )

        // 左上角类型角标
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.56f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (item.mediaType == BackgroundMediaType.VIDEO) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(10.dp)
                )
            }
            Text(
                text = item.mediaType.badge,
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 右上角删除按钮
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.58f))
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "删除背景",
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(12.dp)
            )
        }

        // 底部标题 + 选中指示
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.name,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Spacer(Modifier.width(3.dp))
                Box(
                    modifier = Modifier
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已选中",
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BackgroundSliderRow(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    accent: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val colors = LocalCloudPulseColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = colors.fg,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueText,
                color = if (enabled) accent else colors.fgMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = if (enabled) accent else colors.fgMuted,
                activeTrackColor = if (enabled) accent else colors.fgMuted,
                inactiveTrackColor = colors.fgMuted.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        )
    }
}
