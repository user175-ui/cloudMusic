package com.cloudpulse.music.ui.theme

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.cloudpulse.music.data.local.GlassThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class CloudPulseColors(
    val isDark: Boolean,
    val background: Color,
    val scrim: Color,
    val fg: Color,
    val fgSecondary: Color,
    val fgMuted: Color,
    val contentSurface: Color,
    val contentActive: Color,
    val hairline: Color,
    val glassSurfaceTint: Color,
    val glassLensTint: Color,
    val primaryBtnBg: Color,
    val primaryBtnFg: Color,
    val accentRose: Color
)

private val DarkPulseColors = CloudPulseColors(
    isDark = true,
    background = Color(0xFF08090D),
    scrim = Color(0x9E08090E),
    fg = Color(0xFFFFFFFF),
    fgSecondary = Color(0xB3FFFFFF),
    fgMuted = Color(0x70FFFFFF),
    contentSurface = Color(0x0FFFFFFF),
    contentActive = Color(0x1FFFFFFF),
    hairline = Color(0x14FFFFFF),
    glassSurfaceTint = Color(0x4D181B24),
    glassLensTint = Color(0x3DFFFFFF),
    primaryBtnBg = Color(0xFFFFFFFF),
    primaryBtnFg = Color(0xFF0B0D14),
    accentRose = Color(0xFFFB7185)
)

private val LightPulseColors = CloudPulseColors(
    isDark = false,
    background = Color(0xFFF3F5FA),
    scrim = Color(0x3DF5F7FC),
    fg = Color(0xFF0F172A),
    fgSecondary = Color(0xB30F172A),
    fgMuted = Color(0x780F172A),
    contentSurface = Color(0x88FFFFFF),
    contentActive = Color(0xC8FFFFFF),
    hairline = Color(0x180F172A),
    glassSurfaceTint = Color(0x38FFFFFF),
    glassLensTint = Color(0x78FFFFFF),
    primaryBtnBg = Color(0xFF111827),
    primaryBtnFg = Color(0xFFFFFFFF),
    accentRose = Color(0xFFE11D48)
)

val LocalCloudPulseColors = staticCompositionLocalOf { DarkPulseColors }

@Immutable
data class FluidColors(
    val primary: Color = Color(0xFF1E3A8A),
    val secondary: Color = Color(0xFF6D28D9),
    val accent: Color = Color(0xFF38BDF8)
)

@Composable
fun rememberCoverFluidColors(coverUrl: String?): State<FluidColors> {
    val context = LocalContext.current
    var target by remember { mutableStateOf(FluidColors()) }

    LaunchedEffect(coverUrl) {
        if (coverUrl.isNullOrBlank()) {
            target = FluidColors()
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            try {
                val loader = SingletonImageLoader.get(context)
                val req = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .allowHardware(false)
                    .size(160)
                    .build()
                val res = loader.execute(req)
                val bmp: Bitmap? = res.image?.toBitmap()
                if (bmp != null) {
                    val palette = Palette.from(bmp).generate()
                    val c1 = palette.getDarkVibrantColor(palette.getVibrantColor(0xFF1E3A8A.toInt()))
                    val c2 = palette.getVibrantColor(palette.getMutedColor(0xFF6D28D9.toInt()))
                    val c3 = palette.getLightVibrantColor(palette.getDominantColor(0xFF38BDF8.toInt()))
                    FluidColors(Color(c1), Color(c2), Color(c3))
                } else null
            } catch (_: Exception) {
                null
            }
        }
        if (extracted != null) target = extracted
    }

    val anim1 = animateColorAsState(target.primary, tween(900), label = "fluid1")
    val anim2 = animateColorAsState(target.secondary, tween(900), label = "fluid2")
    val anim3 = animateColorAsState(target.accent, tween(900), label = "fluid3")
    return remember(anim1, anim2, anim3) {
        derivedStateOf { FluidColors(anim1.value, anim2.value, anim3.value) }
    }
}

@Composable
fun CloudPulseTheme(
    themeMode: GlassThemeMode,
    content: @Composable () -> Unit
) {
    val colors = if (themeMode == GlassThemeMode.DARK) DarkPulseColors else LightPulseColors
    val m3Scheme = if (colors.isDark) {
        darkColorScheme(
            primary = colors.primaryBtnBg,
            onPrimary = colors.primaryBtnFg,
            background = colors.background,
            surface = Color(0xFF14161F),
            onSurface = colors.fg
        )
    } else {
        lightColorScheme(
            primary = colors.primaryBtnBg,
            onPrimary = colors.primaryBtnFg,
            background = colors.background,
            surface = Color(0xFFFFFFFF),
            onSurface = colors.fg
        )
    }

    CompositionLocalProvider(LocalCloudPulseColors provides colors) {
        MaterialTheme(colorScheme = m3Scheme, content = content)
    }
}
