package com.cloudpulse.music.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.max

enum class BackgroundMediaType(val badge: String) {
    IMAGE("图片"),
    GIF("动图"),
    VIDEO("视频")
}

@Immutable
data class CustomBackgroundItem(
    val id: String,
    val name: String,
    val fileName: String,
    val thumbnailFileName: String? = null,
    val mediaType: BackgroundMediaType = BackgroundMediaType.IMAGE,
    val fileSizeBytes: Long = 0L,
    val createdAtMs: Long = 0L,
    val mediaWidth: Int = 0,
    val mediaHeight: Int = 0,
    val scale: Float = DEFAULT_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    val hasCustomTransform: Boolean
        get() = scale > DEFAULT_SCALE + 0.005f ||
            kotlin.math.abs(offsetX) > 0.002f ||
            kotlin.math.abs(offsetY) > 0.002f

    fun clampedTransform(): CustomBackgroundItem = copy(
        mediaWidth = mediaWidth.coerceAtLeast(0),
        mediaHeight = mediaHeight.coerceAtLeast(0),
        scale = scale.coerceIn(MIN_SCALE, MAX_SCALE),
        offsetX = offsetX.coerceIn(-MAX_NORMALIZED_OFFSET, MAX_NORMALIZED_OFFSET),
        offsetY = offsetY.coerceIn(-MAX_NORMALIZED_OFFSET, MAX_NORMALIZED_OFFSET)
    )

    companion object {
        const val DEFAULT_SCALE = 1f
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 3f
        const val MAX_NORMALIZED_OFFSET = 2.5f
    }
}

/**
 * 实时拖拽/捏合调整中的临时变换覆盖（仅存于内存，60fps 驱动渲染层；用户点击「完成」后再持久化）。
 */
@Immutable
data class BackgroundTransformOverride(
    val itemId: String,
    val scale: Float = CustomBackgroundItem.DEFAULT_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    fun clamped(): BackgroundTransformOverride = copy(
        scale = scale.coerceIn(CustomBackgroundItem.MIN_SCALE, CustomBackgroundItem.MAX_SCALE),
        offsetX = offsetX.coerceIn(-CustomBackgroundItem.MAX_NORMALIZED_OFFSET, CustomBackgroundItem.MAX_NORMALIZED_OFFSET),
        offsetY = offsetY.coerceIn(-CustomBackgroundItem.MAX_NORMALIZED_OFFSET, CustomBackgroundItem.MAX_NORMALIZED_OFFSET)
    )
}

@Immutable
data class BackgroundLayoutGeometry(
    val baseWidthPx: Float,
    val baseHeightPx: Float,
    val baseScaleX: Float,
    val baseScaleY: Float,
    val userScale: Float,
    val maxTxPx: Float,
    val maxTyPx: Float,
    val clampedTxPx: Float,
    val clampedTyPx: Float,
    val clampedOffsetX: Float,
    val clampedOffsetY: Float
)

/**
 * 静态图 / 动图 / 循环视频共用的纯数学几何与无黑边边界计算：
 * - 先按 CenterCrop 铺满容器计算展开尺寸（横图/竖图在 1.0x 下即可沿裁切富裕方向自由拖动）；
 * - 再叠加用户缩放 [scale]（1.0x..3.0x）与归一化偏移 [offsetX]/[offsetY]（以容器宽/高为单位）；
 * - 始终把平移量严格夹紧到 [-maxTxPx, maxTxPx] 与 [-maxTyPx, maxTyPx]，保证任何屏幕比例下都不露黑边。
 */
object BackgroundTransformMath {
    fun computeGeometry(
        containerW: Float,
        containerH: Float,
        mediaW: Int,
        mediaH: Int,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ): BackgroundLayoutGeometry {
        val safeW = containerW.coerceAtLeast(1f)
        val safeH = containerH.coerceAtLeast(1f)
        val viewRatio = safeW / safeH
        val mediaRatio = if (mediaW > 0 && mediaH > 0) {
            mediaW.toFloat() / mediaH.toFloat()
        } else {
            viewRatio
        }

        val baseWidthPx: Float
        val baseHeightPx: Float
        val baseScaleX: Float
        val baseScaleY: Float
        if (mediaRatio > viewRatio) {
            baseScaleX = mediaRatio / viewRatio
            baseScaleY = 1f
            baseWidthPx = safeH * mediaRatio
            baseHeightPx = safeH
        } else {
            baseScaleX = 1f
            baseScaleY = viewRatio / mediaRatio
            baseWidthPx = safeW
            baseHeightPx = safeW / mediaRatio
        }

        val safeScale = scale.coerceIn(CustomBackgroundItem.MIN_SCALE, CustomBackgroundItem.MAX_SCALE)
        val maxTxPx = max(0f, (baseWidthPx * safeScale - safeW) * 0.5f)
        val maxTyPx = max(0f, (baseHeightPx * safeScale - safeH) * 0.5f)

        val clampedTxPx = (offsetX * safeW).coerceIn(-maxTxPx, maxTxPx)
        val clampedTyPx = (offsetY * safeH).coerceIn(-maxTyPx, maxTyPx)
        val clampedOffsetX = clampedTxPx / safeW
        val clampedOffsetY = clampedTyPx / safeH

        return BackgroundLayoutGeometry(
            baseWidthPx = baseWidthPx,
            baseHeightPx = baseHeightPx,
            baseScaleX = baseScaleX,
            baseScaleY = baseScaleY,
            userScale = safeScale,
            maxTxPx = maxTxPx,
            maxTyPx = maxTyPx,
            clampedTxPx = clampedTxPx,
            clampedTyPx = clampedTyPx,
            clampedOffsetX = clampedOffsetX,
            clampedOffsetY = clampedOffsetY
        )
    }

    /**
     * 处理双指缩放 + 平移手势的增量更新，返回夹紧后的新 (scale, offsetX, offsetY)。
     * 缩放时按双指中心（若传入相对容器中心的焦点偏移）保持画面焦点稳定。
     */
    fun applyGestureDelta(
        containerW: Float,
        containerH: Float,
        mediaW: Int,
        mediaH: Int,
        currentScale: Float,
        currentOffsetX: Float,
        currentOffsetY: Float,
        zoomChange: Float,
        panDeltaXPx: Float,
        panDeltaYPx: Float,
        centroidOffsetFromCenterXPx: Float = 0f,
        centroidOffsetFromCenterYPx: Float = 0f
    ): Triple<Float, Float, Float> {
        val safeW = containerW.coerceAtLeast(1f)
        val safeH = containerH.coerceAtLeast(1f)
        val oldScale = currentScale.coerceIn(CustomBackgroundItem.MIN_SCALE, CustomBackgroundItem.MAX_SCALE)
        val newScale = (oldScale * zoomChange).coerceIn(CustomBackgroundItem.MIN_SCALE, CustomBackgroundItem.MAX_SCALE)
        val actualZoom = newScale / oldScale

        val curGeom = computeGeometry(safeW, safeH, mediaW, mediaH, oldScale, currentOffsetX, currentOffsetY)
        val nextTxPx = curGeom.clampedTxPx * actualZoom +
            centroidOffsetFromCenterXPx * (1f - actualZoom) +
            panDeltaXPx
        val nextTyPx = curGeom.clampedTyPx * actualZoom +
            centroidOffsetFromCenterYPx * (1f - actualZoom) +
            panDeltaYPx

        val clampedGeom = computeGeometry(
            containerW = safeW,
            containerH = safeH,
            mediaW = mediaW,
            mediaH = mediaH,
            scale = newScale,
            offsetX = nextTxPx / safeW,
            offsetY = nextTyPx / safeH
        )
        return Triple(clampedGeom.userScale, clampedGeom.clampedOffsetX, clampedGeom.clampedOffsetY)
    }
}

/**
 * 自定义背景全局配置：
 * - [selectedId] 为 null 时使用默认的专辑封面动态流体渐变背景；
 * - [blurProgress] 范围 0f..1f，对应 0dp..32dp 的实时背景模糊强度；
 * - [scrimAlpha] 范围 0f..0.85f，对应跟随深/浅色主题的遮罩压暗或提亮浓度；
 * - [keepFluidOnPlayer] 为 true 时，全屏播放页与心动页继续保留专辑封面动态流体。
 */
@Immutable
data class CustomBackgroundConfig(
    val selectedId: String? = null,
    val blurProgress: Float = 0.15f,
    val scrimAlpha: Float = 0.45f,
    val keepFluidOnPlayer: Boolean = true
) {
    val isCustomActive: Boolean
        get() = !selectedId.isNullOrBlank()

    fun clamped(): CustomBackgroundConfig = copy(
        selectedId = selectedId?.trim()?.takeIf { it.isNotEmpty() },
        blurProgress = blurProgress.coerceIn(0f, 1f),
        scrimAlpha = scrimAlpha.coerceIn(0f, MAX_SCRIM_ALPHA)
    )

    companion object {
        const val MAX_SCRIM_ALPHA = 0.85f
        const val MAX_BLUR_DP = 32f
    }
}

object CustomBackgroundCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class StoredConfig(
        val selectedId: String? = null,
        val blurProgress: Float = 0.15f,
        val scrimAlpha: Float = 0.45f,
        val keepFluidOnPlayer: Boolean = true
    )

    @Serializable
    private data class StoredItem(
        val id: String,
        val name: String,
        val fileName: String,
        val thumbnailFileName: String? = null,
        val mediaType: String = BackgroundMediaType.IMAGE.name,
        val fileSizeBytes: Long = 0L,
        val createdAtMs: Long = 0L,
        val mediaWidth: Int = 0,
        val mediaHeight: Int = 0,
        val scale: Float = CustomBackgroundItem.DEFAULT_SCALE,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f
    )

    fun encodeConfig(config: CustomBackgroundConfig): String {
        val safe = config.clamped()
        return json.encodeToString(
            StoredConfig(
                selectedId = safe.selectedId,
                blurProgress = safe.blurProgress,
                scrimAlpha = safe.scrimAlpha,
                keepFluidOnPlayer = safe.keepFluidOnPlayer
            )
        )
    }

    fun decodeConfig(raw: String?): CustomBackgroundConfig {
        if (raw.isNullOrBlank()) return CustomBackgroundConfig()
        val stored = runCatching { json.decodeFromString<StoredConfig>(raw) }.getOrNull()
            ?: return CustomBackgroundConfig()
        return CustomBackgroundConfig(
            selectedId = stored.selectedId,
            blurProgress = stored.blurProgress,
            scrimAlpha = stored.scrimAlpha,
            keepFluidOnPlayer = stored.keepFluidOnPlayer
        ).clamped()
    }

    fun encodeItems(items: List<CustomBackgroundItem>): String =
        json.encodeToString(
            items.map { item ->
                val safe = item.clampedTransform()
                StoredItem(
                    id = safe.id,
                    name = safe.name,
                    fileName = safe.fileName,
                    thumbnailFileName = safe.thumbnailFileName,
                    mediaType = safe.mediaType.name,
                    fileSizeBytes = safe.fileSizeBytes,
                    createdAtMs = safe.createdAtMs,
                    mediaWidth = safe.mediaWidth,
                    mediaHeight = safe.mediaHeight,
                    scale = safe.scale,
                    offsetX = safe.offsetX,
                    offsetY = safe.offsetY
                )
            }
        )

    fun decodeItems(raw: String?): List<CustomBackgroundItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredItem>>(raw).mapNotNull { stored ->
                if (stored.id.isBlank() || stored.fileName.isBlank()) return@mapNotNull null
                CustomBackgroundItem(
                    id = stored.id,
                    name = stored.name.ifBlank { "自定义背景" },
                    fileName = stored.fileName,
                    thumbnailFileName = stored.thumbnailFileName?.takeIf { it.isNotBlank() },
                    mediaType = BackgroundMediaType.entries.firstOrNull { it.name == stored.mediaType }
                        ?: BackgroundMediaType.IMAGE,
                    fileSizeBytes = stored.fileSizeBytes.coerceAtLeast(0L),
                    createdAtMs = stored.createdAtMs.coerceAtLeast(0L),
                    mediaWidth = stored.mediaWidth,
                    mediaHeight = stored.mediaHeight,
                    scale = stored.scale,
                    offsetX = stored.offsetX,
                    offsetY = stored.offsetY
                ).clampedTransform()
            }
        }.getOrDefault(emptyList())
    }
}
