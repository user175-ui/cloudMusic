package com.cloudpulse.music.ui.components

import android.graphics.Matrix
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import com.cloudpulse.music.data.local.CustomBackgroundStore
import com.cloudpulse.music.data.model.BackgroundMediaType
import com.cloudpulse.music.data.model.BackgroundTransformMath
import com.cloudpulse.music.data.model.BackgroundTransformOverride
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import com.cloudpulse.music.ui.theme.FluidColors
import com.cloudpulse.music.ui.theme.LocalCloudPulseColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 全局统一背景渲染层：
 * - 当未启用自定义背景、[forceFluid] 为 true 或对应文件丢失时，渲染默认专辑封面动态流体 [FluidMeshBackground]；
 * - 支持本地图片、GIF/动画 WebP 与本地循环视频（独立静音 ExoPlayer + TextureView，绝不抢占音乐音频焦点）；
 * - 统一支持单背景独立的缩放倍率与平移位置（通过 [BackgroundTransformMath] 自动夹紧边界，零黑边）；
 * - 实时叠加 GPU 模糊与跟随深/浅主题的遮罩层，并兼容外层 Liquid Glass `layerBackdrop` 折射采样；
 * - 通过 [isActive] 与应用前后台生命周期联动，非可见或切后台时自动暂停视频/动图以节省电量与硬件解码器。
 */
@Composable
fun AppBackgroundLayer(
    fluidColorsProvider: () -> FluidColors,
    config: CustomBackgroundConfig,
    items: List<CustomBackgroundItem>,
    store: CustomBackgroundStore,
    transformOverride: BackgroundTransformOverride? = null,
    forceFluid: Boolean = false,
    isActive: Boolean = true,
    blobAlpha: Float = 0.72f,
    modifier: Modifier = Modifier
) {
    val colors = LocalCloudPulseColors.current
    val selectedItem = remember(config.selectedId, items) {
        val id = config.selectedId ?: return@remember null
        items.firstOrNull { it.id == id }
    }
    val mediaFile = remember(selectedItem) {
        selectedItem?.let { store.resolveMediaFile(it) }
    }
    val thumbnailFile = remember(selectedItem) {
        selectedItem?.let { store.resolveThumbnailFile(it) }
    }

    // 兼容早期导入时尚未记录宽高的历史背景项：在 IO 线程探读一次原始宽高
    var probedSize by remember(selectedItem?.id) {
        mutableStateOf(
            if (selectedItem != null && selectedItem.mediaWidth > 0 && selectedItem.mediaHeight > 0) {
                selectedItem.mediaWidth to selectedItem.mediaHeight
            } else {
                0 to 0
            }
        )
    }
    LaunchedEffect(selectedItem?.id, selectedItem?.mediaWidth, selectedItem?.mediaHeight) {
        val item = selectedItem ?: return@LaunchedEffect
        if (item.mediaWidth > 0 && item.mediaHeight > 0) {
            probedSize = item.mediaWidth to item.mediaHeight
        } else {
            probedSize = withContext(Dispatchers.IO) { store.probeMediaDimensions(item) }
        }
    }

    val shouldShowCustom = !forceFluid && selectedItem != null && mediaFile != null
    val customAlpha by animateFloatAsState(
        targetValue = if (shouldShowCustom) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "customBgAlpha"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 底层始终保留默认流体（或在自定义背景淡入淡出过渡期充当无缝底色）
        if (customAlpha < 0.995f) {
            FluidMeshBackground(
                fluidColorsProvider = fluidColorsProvider,
                scrimColor = colors.scrim,
                baseBackground = colors.background,
                blobAlpha = blobAlpha
            )
        }

        if (customAlpha > 0.005f && selectedItem != null && mediaFile != null) {
            val blurDp = (config.blurProgress.coerceIn(0f, 1f) * CustomBackgroundConfig.MAX_BLUR_DP)
            val scrimBase = if (colors.isDark) Color(0xFF06070B) else Color(0xFFF5F7FC)
            val scrimAlpha = config.scrimAlpha.coerceIn(0f, CustomBackgroundConfig.MAX_SCRIM_ALPHA)
            val mediaActive = isActive && shouldShowCustom

            val activeOverride = transformOverride?.takeIf { it.itemId == selectedItem.id }
            val userScale = activeOverride?.scale ?: selectedItem.scale
            val offsetX = activeOverride?.offsetX ?: selectedItem.offsetX
            val offsetY = activeOverride?.offsetY ?: selectedItem.offsetY
            val mediaW = probedSize.first
            val mediaH = probedSize.second

            // 将 GPU 模糊施加在固定屏幕尺寸的裁剪容器外层，避免放大 3x 时创建超大模糊离屏纹理
            val blurContainerModifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .let { base ->
                    if (blurDp > 0.5f) {
                        base.blur(
                            radius = blurDp.dp,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle
                        )
                    } else {
                        base
                    }
                }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = customAlpha }
                    .background(colors.background)
            ) {
                Box(modifier = blurContainerModifier) {
                    when (selectedItem.mediaType) {
                        BackgroundMediaType.IMAGE -> {
                            CustomTransformableImage(
                                file = mediaFile,
                                mediaWidth = mediaW,
                                mediaHeight = mediaH,
                                userScale = userScale,
                                offsetX = offsetX,
                                offsetY = offsetY,
                                isAnimated = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        BackgroundMediaType.GIF -> {
                            val playAnim = mediaActive || thumbnailFile == null
                            val displayFile = if (playAnim) mediaFile else thumbnailFile
                            CustomTransformableImage(
                                file = displayFile,
                                mediaWidth = mediaW,
                                mediaHeight = mediaH,
                                userScale = userScale,
                                offsetX = offsetX,
                                offsetY = offsetY,
                                isAnimated = playAnim,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        BackgroundMediaType.VIDEO -> {
                            CustomVideoBackground(
                                videoFile = mediaFile,
                                posterFile = thumbnailFile,
                                mediaWidth = mediaW,
                                mediaHeight = mediaH,
                                userScale = userScale,
                                offsetX = offsetX,
                                offsetY = offsetY,
                                isActive = mediaActive,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // 主题自适应遮罩层：确保液态玻璃控件与前景文字清晰可读
                if (scrimAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(scrimBase.copy(alpha = scrimAlpha))
                    )
                }
            }
        }
    }
}

/**
 * 支持精确 CenterCrop 展开、缩放与无黑边平移的图片/动图渲染器。
 */
@Composable
private fun CustomTransformableImage(
    file: File,
    mediaWidth: Int,
    mediaHeight: Int,
    userScale: Float,
    offsetX: Float,
    offsetY: Float,
    isAnimated: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val request = remember(file.absolutePath, file.lastModified(), isAnimated) {
        ImageRequest.Builder(context)
            .data(file)
            // 静态背景图禁用硬件位图，规避部分 GPU 与 AGSL layerBackdrop / RenderEffect 组合时采样黑屏
            .allowHardware(isAnimated)
            .crossfade(220)
            .build()
    }

    BoxWithConstraints(
        modifier = modifier.clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val containerW = constraints.maxWidth.toFloat()
        val containerH = constraints.maxHeight.toFloat()
        val geom = BackgroundTransformMath.computeGeometry(
            containerW = containerW,
            containerH = containerH,
            mediaW = mediaWidth,
            mediaH = mediaHeight,
            scale = userScale,
            offsetX = offsetX,
            offsetY = offsetY
        )
        val baseWidthDp = with(density) { geom.baseWidthPx.toDp() }
        val baseHeightDp = with(density) { geom.baseHeightPx.toDp() }

        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .requiredSize(width = baseWidthDp, height = baseHeightDp)
                .graphicsLayer {
                    scaleX = geom.userScale
                    scaleY = geom.userScale
                    translationX = geom.clampedTxPx
                    translationY = geom.clampedTyPx
                }
        )
    }
}

/**
 * 静音循环视频背景渲染器：
 * - 禁用音轨与音频焦点，完全不影响正在播放的音乐；
 * - 使用 TextureView + Matrix 融合 CenterCrop 铺满、用户缩放与无黑边平移，与图片/首帧垫图 100% 坐标对齐；
 * - 绑定前后台生命周期与 [isActive]，不可见时自动暂停并由首帧缩略图无缝兜底。
 */
@OptIn(UnstableApi::class)
@Composable
private fun CustomVideoBackground(
    videoFile: File,
    posterFile: File?,
    mediaWidth: Int,
    mediaHeight: Int,
    userScale: Float,
    offsetX: Float,
    offsetY: Float,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var firstFrameRendered by remember(videoFile.absolutePath) { mutableStateOf(false) }
    var playerVideoWidth by remember(videoFile.absolutePath) { mutableIntStateOf(mediaWidth) }
    var playerVideoHeight by remember(videoFile.absolutePath) { mutableIntStateOf(mediaHeight) }
    var textureViewRef by remember(videoFile.absolutePath) { mutableStateOf<TextureView?>(null) }

    val effectiveVideoW = if (mediaWidth > 0 && mediaHeight > 0) mediaWidth else playerVideoWidth
    val effectiveVideoH = if (mediaWidth > 0 && mediaHeight > 0) mediaHeight else playerVideoHeight

    val shouldPlay = isActive && isResumed
    val transformState = remember(videoFile.absolutePath) {
        VideoTransformParams(effectiveVideoW, effectiveVideoH, userScale, offsetX, offsetY)
    }.apply {
        width = effectiveVideoW
        height = effectiveVideoH
        scale = userScale
        this.offsetX = offsetX
        this.offsetY = offsetY
    }

    val exoPlayer = remember(videoFile.absolutePath) {
        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setHandleAudioBecomingNoisy(false)
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    playerVideoWidth = videoSize.width
                    playerVideoHeight = videoSize.height
                }
            }

            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            textureViewRef?.let { tv ->
                runCatching { exoPlayer.clearVideoTextureView(tv) }
            }
            textureViewRef = null
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, shouldPlay) {
        exoPlayer.playWhenReady = shouldPlay
    }

    LaunchedEffect(textureViewRef, effectiveVideoW, effectiveVideoH, userScale, offsetX, offsetY) {
        textureViewRef?.let { tv ->
            applyVideoTransform(tv, effectiveVideoW, effectiveVideoH, userScale, offsetX, offsetY)
        }
    }

    Box(modifier = modifier.clipToBounds()) {
        // 视频未就绪或暂停前垫首帧缩略图（与视频完全相同的缩放和平移坐标，过渡 0 错位）
        if (posterFile != null) {
            CustomTransformableImage(
                file = posterFile,
                mediaWidth = effectiveVideoW,
                mediaHeight = effectiveVideoH,
                userScale = userScale,
                offsetX = offsetX,
                offsetY = offsetY,
                isAnimated = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        key(videoFile.absolutePath) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = false
                        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            applyVideoTransform(
                                this,
                                transformState.width,
                                transformState.height,
                                transformState.scale,
                                transformState.offsetX,
                                transformState.offsetY
                            )
                        }
                        exoPlayer.setVideoTextureView(this)
                        textureViewRef = this
                    }
                },
                update = { tv ->
                    if (textureViewRef !== tv) {
                        exoPlayer.setVideoTextureView(tv)
                        textureViewRef = tv
                    }
                    applyVideoTransform(tv, effectiveVideoW, effectiveVideoH, userScale, offsetX, offsetY)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (firstFrameRendered) 1f else 0f }
            )
        }
    }
}

private class VideoTransformParams(
    var width: Int,
    var height: Int,
    var scale: Float,
    var offsetX: Float,
    var offsetY: Float
)

private fun applyVideoTransform(
    textureView: TextureView,
    videoWidth: Int,
    videoHeight: Int,
    userScale: Float,
    offsetX: Float,
    offsetY: Float
) {
    val viewW = textureView.width.toFloat()
    val viewH = textureView.height.toFloat()
    if (viewW <= 0f || viewH <= 0f) return

    val geom = BackgroundTransformMath.computeGeometry(
        containerW = viewW,
        containerH = viewH,
        mediaW = videoWidth,
        mediaH = videoHeight,
        scale = userScale,
        offsetX = offsetX,
        offsetY = offsetY
    )

    val matrix = Matrix().apply {
        setScale(
            geom.baseScaleX * geom.userScale,
            geom.baseScaleY * geom.userScale,
            viewW * 0.5f,
            viewH * 0.5f
        )
        postTranslate(geom.clampedTxPx, geom.clampedTyPx)
    }
    textureView.setTransform(matrix)
}
