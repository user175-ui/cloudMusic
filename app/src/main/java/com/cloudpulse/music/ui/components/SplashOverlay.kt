package com.cloudpulse.music.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val LOGICAL_W = 430f
private const val LOGICAL_H = 932f
private const val TOTAL_DURATION_MS = 6810f

/**
 * CloudPulse 专属原生启动动画（Apple hello 风格手写「Welcome Cloud」+ 流光引导丝带 + 古典高音谱号「𝄞」）。
 * 采用 Jetpack Compose 原生 Canvas + PathMeasure 120Hz 矢量绘制，纯黑 OLED 底色，零外部依赖；
 * 支持任意时刻轻点屏幕丝滑跳过。
 */
@Composable
fun CloudPulseSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val assets = remember { SplashVectorAssets() }
    val overlayAlpha = remember { Animatable(1f) }
    var elapsedMs by remember { mutableFloatStateOf(0f) }
    var exiting by remember { mutableStateOf(false) }

    fun finishSmoothly() {
        if (exiting) return
        exiting = true
        scope.launch {
            overlayAlpha.animateTo(0f, tween(durationMillis = 520))
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        var firstFrameNanos = 0L
        while (!exiting) {
            withFrameNanos { frameNanos ->
                if (firstFrameNanos == 0L) {
                    firstFrameNanos = frameNanos
                }
                val t = (frameNanos - firstFrameNanos) / 1_000_000f
                elapsedMs = t.coerceAtMost(TOTAL_DURATION_MS)
            }
            if (elapsedMs >= TOTAL_DURATION_MS) {
                finishSmoothly()
                break
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                finishSmoothly()
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = min(size.width / LOGICAL_W, size.height / LOGICAL_H)
            val offsetX = (size.width - LOGICAL_W * scale) / 2f
            val offsetY = (size.height - LOGICAL_H * scale) / 2f
            val t = elapsedMs

            // 1. 第一段：竖屏两行 Welcome / Cloud
            val pW = easeInOutSine(clamp01((t - 180f) / 520f))
            val pElcome = easeInOutSine(clamp01((t - 740f) / 1440f))
            val pC = easeInOutCubic(clamp01((t - 2260f) / 460f))
            val pLoud = easeInOutSine(clamp01((t - 2770f) / 1050f))

            // 2. 文字轻柔上浮淡出
            val pTextOut = easeOutCubic(clamp01((t - 3820f) / 860f))
            val textAlpha = (1f - pTextOut).coerceIn(0f, 1f)
            val textTranslateY = -28f * pTextOut
            val textScale = 1f - 0.03f * pTextOut

            // 3. d 尾笔大圆弧流光引导丝带
            val pRibHead = easeInOutCubic(clamp01((t - 3790f) / 690f))
            val pRibTail = easeInOutCubic(clamp01((t - 4100f) / 740f))

            // 4. 第二段：居中一笔画高音谱号 𝄞 + 呼吸定格
            val pClef = easeInOutSine(clamp01((t - 4450f) / 1630f))
            val clefFloatT = clamp01((t - 5860f) / 950f)
            val clefLiftY = if (t > 5860f) -8f * easeOutCubic(clefFloatT) else 0f
            val clefBreathScale = if (t > 5860f) 1f + 0.024f * sin(clefFloatT * PI).toFloat() else 1f

            // 流光梯度缓慢平滑往复移动
            val textWave = sin((t / 5800f) * 2.0 * PI).toFloat()
            val clefWave = sin((t / 5400f) * 2.0 * PI).toFloat()
            assets.updateShaders(textWave, clefWave)

            val native = drawContext.canvas.nativeCanvas
            native.save()
            native.translate(offsetX, offsetY)
            native.scale(scale, scale)

            // 绘制 Welcome / Cloud 文本层
            if (textAlpha > 0.004f) {
                native.save()
                native.translate(215f, 466f + textTranslateY)
                native.scale(textScale, textScale)
                native.translate(-215f, -466f)

                assets.drawStrokeSegment(native, assets.w, 0f, pW, 8.4f, 11.5f, textAlpha, assets.textShader)
                assets.drawStrokeSegment(native, assets.elcome, 0f, pElcome, 8.4f, 11.5f, textAlpha, assets.textShader)
                assets.drawStrokeSegment(native, assets.c, 0f, pC, 8.6f, 11.8f, textAlpha, assets.textShader)
                assets.drawStrokeSegment(native, assets.loud, 0f, pLoud, 8.6f, 11.8f, textAlpha, assets.textShader)

                native.restore()
            }

            // 绘制尾笔流光丝带
            if (pRibHead - pRibTail > 0.002f) {
                assets.drawStrokeSegment(native, assets.ribbon, pRibTail, pRibHead, 5.8f, 9.5f, 0.96f, assets.ribbonShader)
            }

            // 绘制居中高音谱号 𝄞
            if (pClef > 0.001f) {
                native.save()
                native.translate(215f, 466f + clefLiftY)
                native.scale(clefBreathScale, clefBreathScale)
                native.translate(-215f, -466f)

                assets.drawStrokeSegment(native, assets.clef, 0f, pClef, 9.4f, 13.5f, 1f, assets.clefShader)

                native.restore()
            }

            // 绘制笔尖极光微光点
            val tipResult = when {
                t in 180f..700f -> assets.sampleTip(assets.w, pW, 0.85f)
                t in 740f..2180f -> assets.sampleTip(assets.elcome, pElcome, 0.85f)
                t in 2260f..2720f -> assets.sampleTip(assets.c, pC, 0.85f)
                t in 2770f..3820f -> assets.sampleTip(assets.loud, pLoud, 0.90f)
                t in 3790f..4480f -> assets.sampleTip(assets.ribbon, pRibHead, 0.95f)
                t in 4450f..6080f -> {
                    val fade = 1f - clamp01((t - 5880f) / 200f)
                    assets.sampleTip(assets.clef, pClef, 0.92f * fade)
                }
                else -> false
            }
            if (tipResult) {
                assets.drawPenTip(native)
            }

            native.restore()
        }
    }
}

private class MeasuredStroke(val path: Path) {
    val measure = PathMeasure(path, false)
    val length = measure.length
}

private class SplashVectorAssets {
    private val auroraColors = intArrayOf(
        0xFF38BDF8.toInt(), // 天青蓝
        0xFFA855F7.toInt(), // 紫罗兰
        0xFFFB7185.toInt(), // 玫瑰红
        0xFFFBBF24.toInt()  // 暖琥珀
    )
    private val auroraStops = floatArrayOf(0f, 0.35f, 0.70f, 1f)

    private val ribbonColors = intArrayOf(
        0xFFFBBF24.toInt(),
        0xFFFB7185.toInt(),
        0xFFA855F7.toInt(),
        0xFF38BDF8.toInt()
    )

    val textShader = LinearGradient(
        35f, 330f, 395f, 610f,
        auroraColors, auroraStops,
        Shader.TileMode.MIRROR
    )
    val ribbonShader = LinearGradient(
        210f, 470f, 385f, 580f,
        ribbonColors, auroraStops,
        Shader.TileMode.CLAMP
    )
    val clefShader = LinearGradient(
        145f, 270f, 285f, 660f,
        auroraColors, auroraStops,
        Shader.TileMode.MIRROR
    )

    private val textMatrix = Matrix()
    private val clefMatrix = Matrix()

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        maskFilter = BlurMaskFilter(9.5f, BlurMaskFilter.Blur.NORMAL)
    }

    private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tipShader = RadialGradient(
        0f, 0f, 10.5f,
        intArrayOf(0xF5FFFFFF.toInt(), 0x94C4B5FD.toInt(), 0x0038BDF8),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    private val tipMatrix = Matrix()
    private val tipPos = FloatArray(2)
    private var tipAlpha = 0f

    private val segmentPath = Path()

    val w = MeasuredStroke(Path().apply {
        moveTo(45.0f, 362.7f)
        cubicTo(49.1f, 352.3f, 56.4f, 352.3f, 59.5f, 363.8f)
        cubicTo(64.7f, 382.5f, 64.7f, 413.7f, 73.0f, 421.0f)
        cubicTo(80.3f, 427.2f, 89.7f, 403.3f, 97.0f, 377.3f)
        cubicTo(99.6f, 367.9f, 102.7f, 367.9f, 102.7f, 377.3f)
        cubicTo(102.7f, 396.0f, 104.2f, 417.8f, 112.6f, 421.5f)
        cubicTo(121.9f, 425.6f, 131.3f, 399.1f, 138.6f, 360.6f)
    })

    val elcome = MeasuredStroke(Path().apply {
        moveTo(145.8f, 406.4f)
        cubicTo(156.2f, 403.8f, 169.8f, 395.5f, 169.8f, 387.7f)
        cubicTo(169.8f, 379.9f, 159.4f, 379.4f, 152.1f, 387.7f)
        cubicTo(144.8f, 396.0f, 145.8f, 417.3f, 158.3f, 422.0f)
        cubicTo(169.8f, 426.2f, 182.2f, 412.6f, 191.6f, 391.8f)
        cubicTo(201.0f, 371.0f, 206.2f, 348.2f, 198.9f, 344.0f)
        cubicTo(191.6f, 339.8f, 183.3f, 361.7f, 182.2f, 391.8f)
        cubicTo(181.2f, 413.7f, 186.4f, 423.0f, 195.8f, 422.5f)
        cubicTo(205.1f, 422.0f, 213.4f, 410.6f, 220.7f, 393.9f)
        cubicTo(225.9f, 383.5f, 234.2f, 381.4f, 238.4f, 386.6f)
        cubicTo(232.2f, 380.4f, 218.6f, 384.6f, 215.5f, 399.1f)
        cubicTo(212.4f, 413.7f, 219.7f, 423.0f, 231.1f, 422.0f)
        cubicTo(240.5f, 421.0f, 247.8f, 411.6f, 253.0f, 398.1f)
        cubicTo(257.1f, 387.7f, 266.5f, 381.4f, 272.7f, 386.6f)
        cubicTo(266.5f, 380.4f, 253.0f, 385.6f, 249.8f, 401.2f)
        cubicTo(246.7f, 415.8f, 256.1f, 424.1f, 266.5f, 421.0f)
        cubicTo(275.8f, 417.8f, 279.0f, 400.2f, 273.8f, 387.7f)
        cubicTo(275.8f, 392.9f, 283.1f, 395.0f, 289.4f, 389.8f)
        cubicTo(292.5f, 386.6f, 294.6f, 384.6f, 294.6f, 390.8f)
        cubicTo(294.6f, 402.2f, 290.4f, 416.8f, 289.4f, 421.5f)
        cubicTo(292.5f, 405.4f, 300.8f, 384.6f, 309.1f, 384.6f)
        cubicTo(315.4f, 384.6f, 313.3f, 405.4f, 310.2f, 421.5f)
        cubicTo(314.3f, 405.4f, 322.6f, 384.6f, 331.0f, 384.6f)
        cubicTo(338.2f, 384.6f, 334.1f, 407.4f, 335.1f, 416.8f)
        cubicTo(336.2f, 423.0f, 344.5f, 423.0f, 351.8f, 413.7f)
        cubicTo(360.1f, 405.4f, 373.6f, 396.0f, 373.6f, 387.7f)
        cubicTo(373.6f, 379.9f, 363.2f, 379.4f, 355.9f, 387.7f)
        cubicTo(348.6f, 396.0f, 349.7f, 417.8f, 362.2f, 422.0f)
        cubicTo(371.5f, 425.1f, 379.8f, 417.8f, 385.0f, 410.6f)
    })

    // 第二行手写大写 C（精准居中于 Welcome 下方）
    val c = MeasuredStroke(Path().apply {
        moveTo(162.0f, 486.0f)
        cubicTo(156.0f, 470.0f, 134.0f, 466.0f, 120.0f, 482.0f)
        cubicTo(104.0f, 500.0f, 106.0f, 534.0f, 128.0f, 545.0f)
        cubicTo(144.0f, 552.0f, 158.0f, 544.0f, 168.0f, 531.0f)
    })

    // 第二行手写连笔 loud（l-o-u-d 一气呵成，收笔顺接流光丝带）
    val loud = MeasuredStroke(Path().apply {
        // l
        moveTo(168.0f, 528.0f)
        cubicTo(180.0f, 508.0f, 198.0f, 472.0f, 190.0f, 466.0f)
        cubicTo(182.0f, 461.0f, 173.0f, 488.0f, 173.0f, 518.0f)
        cubicTo(173.0f, 539.0f, 179.0f, 547.0f, 189.0f, 546.0f)
        cubicTo(199.0f, 545.0f, 206.0f, 533.0f, 212.0f, 519.0f)
        // o
        cubicTo(216.0f, 509.0f, 225.0f, 504.0f, 231.0f, 509.0f)
        cubicTo(224.0f, 503.0f, 210.0f, 508.0f, 207.0f, 524.0f)
        cubicTo(204.0f, 539.0f, 214.0f, 548.0f, 224.0f, 545.0f)
        cubicTo(234.0f, 542.0f, 237.0f, 524.0f, 232.0f, 511.0f)
        cubicTo(235.0f, 517.0f, 243.0f, 518.0f, 249.0f, 511.0f)
        // u
        cubicTo(246.0f, 525.0f, 244.0f, 546.0f, 255.0f, 546.0f)
        cubicTo(263.0f, 546.0f, 268.0f, 528.0f, 272.0f, 510.0f)
        cubicTo(269.0f, 526.0f, 267.0f, 543.0f, 273.0f, 546.0f)
        cubicTo(278.0f, 548.0f, 285.0f, 539.0f, 290.0f, 525.0f)
        // d
        cubicTo(295.0f, 511.0f, 304.0f, 505.0f, 310.0f, 511.0f)
        cubicTo(303.0f, 504.0f, 290.0f, 509.0f, 287.0f, 525.0f)
        cubicTo(284.0f, 540.0f, 293.0f, 548.0f, 303.0f, 545.0f)
        cubicTo(311.0f, 542.0f, 316.0f, 516.0f, 322.0f, 468.0f)
        cubicTo(318.0f, 496.0f, 311.0f, 536.0f, 316.0f, 545.0f)
        cubicTo(320.0f, 550.0f, 329.0f, 545.0f, 338.0f, 536.0f)
    })

    // 精修大圆弧极光引导丝带，自 d 尾笔 (338, 536) G1 切线圆润汇入高音谱号螺旋眼 (218, 528)
    val ribbon = MeasuredStroke(Path().apply {
        moveTo(338.0f, 536.0f)
        cubicTo(356.0f, 518.0f, 378.0f, 512.0f, 384.0f, 534.0f)
        cubicTo(390.0f, 558.0f, 368.0f, 582.0f, 334.0f, 582.0f)
        cubicTo(294.0f, 582.0f, 254.0f, 533.0f, 218.0f, 528.0f)
    })

    // 古典一笔画高音谱号 𝄞（精准居中于 215, 466）
    val clef = MeasuredStroke(Path().apply {
        moveTo(218.0f, 528.0f)
        cubicTo(200.0f, 526.0f, 194.0f, 504.0f, 210.0f, 490.0f)
        cubicTo(226.0f, 476.0f, 256.0f, 484.0f, 266.0f, 510.0f)
        cubicTo(278.0f, 540.0f, 256.0f, 578.0f, 218.0f, 582.0f)
        cubicTo(172.0f, 586.0f, 140.0f, 546.0f, 150.0f, 496.0f)
        cubicTo(160.0f, 446.0f, 212.0f, 416.0f, 240.0f, 376.0f)
        cubicTo(262.0f, 344.0f, 264.0f, 300.0f, 240.0f, 284.0f)
        cubicTo(222.0f, 272.0f, 204.0f, 292.0f, 203.0f, 330.0f)
        cubicTo(201.0f, 382.0f, 215.0f, 466.0f, 223.0f, 546.0f)
        cubicTo(229.0f, 602.0f, 226.0f, 636.0f, 202.0f, 648.0f)
        cubicTo(180.0f, 658.0f, 158.0f, 640.0f, 166.0f, 620.0f)
        cubicTo(172.0f, 606.0f, 190.0f, 606.0f, 193.0f, 620.0f)
    })

    fun updateShaders(textWave: Float, clefWave: Float) {
        textMatrix.setTranslate(70f * textWave, 30f * textWave)
        textShader.setLocalMatrix(textMatrix)

        clefMatrix.setTranslate(0f, 48f * clefWave)
        clefShader.setLocalMatrix(clefMatrix)
    }

    fun drawStrokeSegment(
        canvas: android.graphics.Canvas,
        stroke: MeasuredStroke,
        startFrac: Float,
        endFrac: Float,
        mainWidth: Float,
        glowWidth: Float,
        alpha: Float,
        shader: Shader
    ) {
        val s = clamp01(startFrac)
        val e = clamp01(endFrac)
        if (e - s <= 0.001f || alpha <= 0.004f) return

        segmentPath.reset()
        stroke.measure.getSegment(stroke.length * s, stroke.length * e, segmentPath, true)

        // 克制的边缘淡淡柔光层
        glowPaint.shader = shader
        glowPaint.strokeWidth = glowWidth
        glowPaint.alpha = (alpha * 0.42f * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(segmentPath, glowPaint)

        // 清晰饱满的主笔画层
        mainPaint.shader = shader
        mainPaint.strokeWidth = mainWidth
        mainPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(segmentPath, mainPaint)
    }

    fun sampleTip(stroke: MeasuredStroke, frac: Float, alpha: Float): Boolean {
        if (alpha <= 0.01f) return false
        val dist = stroke.length * clamp01(frac)
        val ok = stroke.measure.getPosTan(dist, tipPos, null)
        if (ok) tipAlpha = alpha
        return ok
    }

    fun drawPenTip(canvas: android.graphics.Canvas) {
        tipMatrix.setTranslate(tipPos[0], tipPos[1])
        tipShader.setLocalMatrix(tipMatrix)
        tipPaint.shader = tipShader
        tipPaint.alpha = (tipAlpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(tipPos[0], tipPos[1], 10.5f, tipPaint)
    }
}

private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

private fun easeInOutSine(t: Float): Float = (-(cos(PI * t) - 1.0) / 2.0).toFloat()

private fun easeInOutCubic(t: Float): Float =
    if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f

private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)
