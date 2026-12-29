package com.cloudpulse.music.data.model

import androidx.compose.runtime.Immutable
import kotlin.math.abs

/** 内置开源真实声学脉冲响应（存放在 assets/ir/，附带完整开源协议署名）。 */
enum class BuiltInImpulse(
    val id: String,
    val label: String,
    val subtitle: String,
    val assetPath: String,
    val defaultWet: Float
) {
    STUDIO_CONTROL_ROOM(
        id = "builtin_studio",
        label = "专业录音棚",
        subtitle = "紧凑吸音 · 细节清晰",
        assetPath = "ir/studio_control_room.wav",
        defaultWet = 0.26f
    ),
    LIVEHOUSE_STAGE(
        id = "builtin_livehouse",
        label = "Livehouse 现场",
        subtitle = "近场剧场 · 氛围饱满",
        assetPath = "ir/livehouse_stage.wav",
        defaultWet = 0.34f
    ),
    CONCERT_HALL(
        id = "builtin_concert_hall",
        label = "交响音乐厅",
        subtitle = "宽广堂音 · 自然空间",
        assetPath = "ir/concert_hall.wav",
        defaultWet = 0.40f
    ),
    CATHEDRAL_SPACE(
        id = "builtin_cathedral",
        label = "空灵大教堂",
        subtitle = "悠长余韵 · 氛围沉浸",
        assetPath = "ir/cathedral_space.wav",
        defaultWet = 0.42f
    ),
    BINAURAL_3D_ROOM(
        id = "builtin_binaural_3d",
        label = "双耳 3D 空间",
        subtitle = "真实双耳采样 · 脱箱环绕",
        assetPath = "ir/binaural_3d_room.wav",
        defaultWet = 0.35f
    );

    companion object {
        fun fromId(id: String?): BuiltInImpulse? = entries.firstOrNull { it.id == id }
    }
}

/** 空间混响引擎模式。 */
enum class ReverbEngineMode(val label: String) {
    OFF("关闭"),
    ALGORITHMIC("算法空间"),
    CONVOLUTION("真实脉冲卷积")
}

/** BS2B（Bauer Stereophonic-to-Binaural）耳机自然交叉馈送档位。 */
enum class CrossfeedLevel(
    val label: String,
    val cutoffHz: Float,
    val feedDb: Float
) {
    OFF("关闭", 0f, 0f),
    DEFAULT("自然监听", 700f, 4.5f),
    CMOY("温暖近场", 700f, 6.0f),
    JMEIER("轻柔护耳", 650f, 9.5f)
}

/** 用户自行导入的本地 .wav / .irs 脉冲响应元信息。 */
@Immutable
data class CustomImpulseItem(
    val id: String,
    val name: String,
    val fileName: String,
    val durationMs: Int = 0,
    val sampleRate: Int = 48000,
    val channels: Int = 2
) {
    val fullImpulseId: String get() = "$CUSTOM_IMPULSE_PREFIX$id"

    companion object {
        const val CUSTOM_IMPULSE_PREFIX = "custom:"
    }
}

/** 一键场景音效预设。 */
enum class SoundEffectScene(
    val label: String,
    val subtitle: String,
    val badge: String
) {
    OFF("原声", "无额外染色，直通输出", "直通"),
    STUDIO("录音棚", "控制室真实脉冲 · 人声细腻靠前", "卷积"),
    SURROUND_3D("3D 环绕", "宽广声场 + 双耳 3D 空间脉冲", "3D"),
    ROTATE_8D("8D 律动", "双耳时间差绕头旋转 · 建议耳机", "8D"),
    LIVEHOUSE("Livehouse", "剧场现场脉冲 · 温暖沉浸临场", "现场"),
    CONCERT_HALL("交响音乐厅", "交响厅堂音脉冲 · 宽阔纵深", "厅堂"),
    CATHEDRAL("空灵大堂", "教堂长尾音脉冲 · 氛围感拉满", "空灵"),
    VINYL_TUBE("黑胶电子管", "偶次谐波胆味温暖 · 顺滑耐听", "复古"),
    EAR_CARE("深夜护耳", "BS2B 自然交叉馈送 · 久听不累", "护耳"),
    SUPER_BASS("超重低音", "动态谐波低频激励 · 弹性不糊", "低音"),
    CUSTOM("自定义", "自由调校声场、混响与脉冲文件", "自定");

    fun toConfig(currentImpulseId: String = BuiltInImpulse.STUDIO_CONTROL_ROOM.id): SoundEffectConfig =
        when (this) {
            OFF -> SoundEffectConfig(enabled = false, scene = OFF)
            STUDIO -> SoundEffectConfig(
                enabled = true,
                scene = STUDIO,
                stereoWidth = 0.96f,
                bassBoost = 0.08f,
                tubeWarmth = 0.12f,
                crossfeed = CrossfeedLevel.DEFAULT,
                surround3d = 0.10f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.CONVOLUTION,
                reverbWet = BuiltInImpulse.STUDIO_CONTROL_ROOM.defaultWet,
                reverbRoomSize = 0.35f,
                reverbDamping = 0.65f,
                selectedImpulseId = BuiltInImpulse.STUDIO_CONTROL_ROOM.id
            )
            SURROUND_3D -> SoundEffectConfig(
                enabled = true,
                scene = SURROUND_3D,
                stereoWidth = 1.55f,
                bassBoost = 0.16f,
                tubeWarmth = 0.08f,
                crossfeed = CrossfeedLevel.OFF,
                surround3d = 0.68f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.CONVOLUTION,
                reverbWet = BuiltInImpulse.BINAURAL_3D_ROOM.defaultWet,
                reverbRoomSize = 0.65f,
                reverbDamping = 0.40f,
                selectedImpulseId = BuiltInImpulse.BINAURAL_3D_ROOM.id
            )
            ROTATE_8D -> SoundEffectConfig(
                enabled = true,
                scene = ROTATE_8D,
                stereoWidth = 1.45f,
                bassBoost = 0.12f,
                tubeWarmth = 0.05f,
                crossfeed = CrossfeedLevel.OFF,
                surround3d = 0.60f,
                rotate8dEnabled = true,
                rotate8dSpeedHz = 0.12f,
                reverbMode = ReverbEngineMode.CONVOLUTION,
                reverbWet = 0.32f,
                reverbRoomSize = 0.60f,
                reverbDamping = 0.42f,
                selectedImpulseId = BuiltInImpulse.BINAURAL_3D_ROOM.id
            )
            LIVEHOUSE -> SoundEffectConfig(
                enabled = true,
                scene = LIVEHOUSE,
                stereoWidth = 1.24f,
                bassBoost = 0.28f,
                tubeWarmth = 0.18f,
                crossfeed = CrossfeedLevel.OFF,
                surround3d = 0.25f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.CONVOLUTION,
                reverbWet = BuiltInImpulse.LIVEHOUSE_STAGE.defaultWet,
                reverbRoomSize = 0.58f,
                reverbDamping = 0.48f,
                selectedImpulseId = BuiltInImpulse.LIVEHOUSE_STAGE.id
            )
            CONCERT_HALL -> SoundEffectConfig(
                enabled = true,
                scene = CONCERT_HALL,
                stereoWidth = 1.32f,
                bassBoost = 0.10f,
                tubeWarmth = 0.10f,
                crossfeed = CrossfeedLevel.OFF,
                surround3d = 0.32f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.CONVOLUTION,
                reverbWet = BuiltInImpulse.CONCERT_HALL.defaultWet,
                reverbRoomSize = 0.78f,
                reverbDamping = 0.36f,
                selectedImpulseId = BuiltInImpulse.CONCERT_HALL.id
            )
            CATHEDRAL -> SoundEffectConfig(
                enabled = true,
                scene = CATHEDRAL,
                stereoWidth = 1.38f,
                bassBoost = 0.06f,
                tubeWarmth = 0.12f,
                crossfeed = CrossfeedLevel.OFF,
                surround3d = 0.40f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.CONVOLUTION,
                reverbWet = BuiltInImpulse.CATHEDRAL_SPACE.defaultWet,
                reverbRoomSize = 0.88f,
                reverbDamping = 0.30f,
                selectedImpulseId = BuiltInImpulse.CATHEDRAL_SPACE.id
            )
            VINYL_TUBE -> SoundEffectConfig(
                enabled = true,
                scene = VINYL_TUBE,
                stereoWidth = 1.06f,
                bassBoost = 0.24f,
                tubeWarmth = 0.72f,
                crossfeed = CrossfeedLevel.CMOY,
                surround3d = 0.12f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.ALGORITHMIC,
                reverbWet = 0.16f,
                reverbRoomSize = 0.36f,
                reverbDamping = 0.72f,
                selectedImpulseId = currentImpulseId
            )
            EAR_CARE -> SoundEffectConfig(
                enabled = true,
                scene = EAR_CARE,
                stereoWidth = 0.92f,
                bassBoost = 0.08f,
                tubeWarmth = 0.26f,
                crossfeed = CrossfeedLevel.JMEIER,
                surround3d = 0f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.OFF,
                reverbWet = 0f,
                reverbRoomSize = 0.35f,
                reverbDamping = 0.65f,
                selectedImpulseId = currentImpulseId
            )
            SUPER_BASS -> SoundEffectConfig(
                enabled = true,
                scene = SUPER_BASS,
                stereoWidth = 1.18f,
                bassBoost = 0.78f,
                tubeWarmth = 0.22f,
                crossfeed = CrossfeedLevel.OFF,
                surround3d = 0.20f,
                rotate8dEnabled = false,
                reverbMode = ReverbEngineMode.ALGORITHMIC,
                reverbWet = 0.14f,
                reverbRoomSize = 0.42f,
                reverbDamping = 0.60f,
                selectedImpulseId = currentImpulseId
            )
            CUSTOM -> SoundEffectConfig(
                enabled = true,
                scene = CUSTOM,
                selectedImpulseId = currentImpulseId
            )
        }
}

@Immutable
data class SoundEffectConfig(
    val enabled: Boolean = false,
    val scene: SoundEffectScene = SoundEffectScene.OFF,
    val stereoWidth: Float = 1.0f,
    val bassBoost: Float = 0f,
    val tubeWarmth: Float = 0f,
    val crossfeed: CrossfeedLevel = CrossfeedLevel.OFF,
    val surround3d: Float = 0f,
    val rotate8dEnabled: Boolean = false,
    val rotate8dSpeedHz: Float = 0.12f,
    val reverbMode: ReverbEngineMode = ReverbEngineMode.OFF,
    val reverbWet: Float = 0.30f,
    val reverbRoomSize: Float = 0.55f,
    val reverbDamping: Float = 0.45f,
    val selectedImpulseId: String = BuiltInImpulse.STUDIO_CONTROL_ROOM.id
) {
    fun clamped(): SoundEffectConfig = copy(
        stereoWidth = stereoWidth.coerceIn(0.5f, 2.0f),
        bassBoost = bassBoost.coerceIn(0f, 1f),
        tubeWarmth = tubeWarmth.coerceIn(0f, 1f),
        surround3d = surround3d.coerceIn(0f, 1f),
        rotate8dSpeedHz = rotate8dSpeedHz.coerceIn(0.05f, 0.40f),
        reverbWet = reverbWet.coerceIn(0f, 0.85f),
        reverbRoomSize = reverbRoomSize.coerceIn(0.10f, 0.95f),
        reverbDamping = reverbDamping.coerceIn(0.05f, 0.95f)
    )

    val isEffectivelyActive: Boolean
        get() = enabled && (
            abs(stereoWidth - 1.0f) >= 0.02f ||
                bassBoost >= 0.02f ||
                tubeWarmth >= 0.02f ||
                crossfeed != CrossfeedLevel.OFF ||
                surround3d >= 0.02f ||
                rotate8dEnabled ||
                (reverbMode != ReverbEngineMode.OFF && reverbWet >= 0.02f)
            )

    fun shortLabel(customImpulseName: String? = null): String {
        if (!enabled) return "音效"
        if (scene != SoundEffectScene.CUSTOM && scene != SoundEffectScene.OFF) {
            return scene.label
        }
        if (reverbMode == ReverbEngineMode.CONVOLUTION && reverbWet >= 0.02f) {
            val irName = BuiltInImpulse.fromId(selectedImpulseId)?.label
                ?: customImpulseName?.takeIf { it.isNotBlank() }
            if (!irName.isNullOrBlank()) return irName
        }
        return if (rotate8dEnabled) "8D 环绕" else "自定义音效"
    }

    fun statusSummary(customImpulseName: String? = null): String {
        if (!enabled) return "音效已关闭"
        val base = shortLabel(customImpulseName)
        val detail = when {
            reverbMode == ReverbEngineMode.CONVOLUTION && reverbWet >= 0.02f -> "脉冲卷积"
            reverbMode == ReverbEngineMode.ALGORITHMIC && reverbWet >= 0.02f -> "算法空间"
            rotate8dEnabled -> "8D 环绕"
            crossfeed != CrossfeedLevel.OFF -> crossfeed.label
            else -> "空间增强"
        }
        return "$base · $detail"
    }
}

/** 汇总均衡器与空间音效在播放器入口的简短展示文案。 */
fun combinedAudioEffectBadge(
    eqConfig: EqualizerConfig,
    fxConfig: SoundEffectConfig,
    customImpulseName: String? = null
): String = when {
    fxConfig.enabled && eqConfig.enabled -> "${fxConfig.shortLabel(customImpulseName)} + EQ"
    fxConfig.enabled -> fxConfig.shortLabel(customImpulseName)
    eqConfig.enabled -> eqConfig.preset.label
    else -> "音效"
}
