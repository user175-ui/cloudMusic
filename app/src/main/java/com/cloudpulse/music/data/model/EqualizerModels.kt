package com.cloudpulse.music.data.model

import androidx.compose.runtime.Immutable
import kotlin.math.abs

enum class EqFilterKind {
    LOW_SHELF,
    PEAKING,
    HIGH_SHELF
}

data class EqualizerBandSpec(
    val frequencyHz: Float,
    val label: String,
    val filterKind: EqFilterKind
)

const val EQ_MIN_DB = -12f
const val EQ_MAX_DB = 12f

val EQUALIZER_BANDS: List<EqualizerBandSpec> = listOf(
    EqualizerBandSpec(60f, "60Hz", EqFilterKind.LOW_SHELF),
    EqualizerBandSpec(230f, "230Hz", EqFilterKind.PEAKING),
    EqualizerBandSpec(910f, "910Hz", EqFilterKind.PEAKING),
    EqualizerBandSpec(3600f, "3.6kHz", EqFilterKind.PEAKING),
    EqualizerBandSpec(14000f, "14kHz", EqFilterKind.HIGH_SHELF)
)

enum class EqualizerPreset(
    val label: String,
    val gainsDb: List<Float>
) {
    FLAT("原声", listOf(0f, 0f, 0f, 0f, 0f)),
    POP("流行", listOf(2f, 4f, 2f, 3f, 2f)),
    BASS_BOOST("重低音", listOf(7f, 5f, 1f, 0f, 1f)),
    VOCAL("清晰人声", listOf(-2f, 1f, 5f, 4f, 1f)),
    ROCK("摇滚", listOf(5f, 3f, -1f, 3f, 5f)),
    JAZZ("爵士", listOf(3f, 2f, 1f, 3f, 4f)),
    CLASSICAL("古典", listOf(4f, 2f, 0f, 3f, 5f)),
    ELECTRONIC("电音", listOf(6f, 3f, 0f, 4f, 6f)),
    LIVE("现场", listOf(3f, 1f, 3f, 4f, 3f)),
    CUSTOM("自定义", listOf(0f, 0f, 0f, 0f, 0f))
}

@Immutable
data class EqualizerConfig(
    val enabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.FLAT,
    val bandGainsDb: List<Float> = EqualizerPreset.FLAT.gainsDb
) {
    fun normalizedGains(): List<Float> = List(EQUALIZER_BANDS.size) { index ->
        bandGainsDb.getOrElse(index) { 0f }.coerceIn(EQ_MIN_DB, EQ_MAX_DB)
    }

    val isEffectivelyActive: Boolean
        get() = enabled && normalizedGains().any { abs(it) >= 0.05f }

    val statusSummary: String
        get() = if (!enabled) "已关闭" else "已开启 · ${preset.label}"
}

fun encodeEqualizerGains(gains: List<Float>): String =
    List(EQUALIZER_BANDS.size) { index ->
        gains.getOrElse(index) { 0f }.coerceIn(EQ_MIN_DB, EQ_MAX_DB).toString()
    }.joinToString(",")

fun decodeEqualizerGains(raw: String?): List<Float> {
    if (raw.isNullOrBlank()) return EqualizerPreset.FLAT.gainsDb
    val parts = raw.split(",")
    if (parts.size != EQUALIZER_BANDS.size) return EqualizerPreset.FLAT.gainsDb
    val parsed = parts.map { token ->
        val value = token.trim().toFloatOrNull() ?: return EqualizerPreset.FLAT.gainsDb
        if (!value.isFinite()) return EqualizerPreset.FLAT.gainsDb
        value.coerceIn(EQ_MIN_DB, EQ_MAX_DB)
    }
    return parsed
}
