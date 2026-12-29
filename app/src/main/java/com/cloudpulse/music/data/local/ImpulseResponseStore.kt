package com.cloudpulse.music.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.cloudpulse.music.data.model.BuiltInImpulse
import com.cloudpulse.music.data.model.CustomImpulseItem
import com.cloudpulse.music.player.dsp.DecodedImpulseResponse
import com.cloudpulse.music.player.dsp.WavIrLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * 脉冲响应（IR / IRS）资源仓库：
 * - 从 assets/ir/ 读取内置开源真实声学脉冲；
 * - 通过 SAF 导入用户本地 .wav / .irs 文件到应用私有目录，并在内存缓存已解析结果。
 */
class ImpulseResponseStore(
    private val context: Context
) {
    private val customDir: File = File(context.filesDir, "custom_irs").apply { mkdirs() }
    private val maxImportBytes = 16 * 1024 * 1024 // 上限 16MB，避免 OOM

    /** 同步读取原始字节并解码（供后台协程调用）。 */
    suspend fun loadImpulse(
        impulseId: String,
        targetSampleRate: Int,
        customItems: List<CustomImpulseItem>
    ): DecodedImpulseResponse? = withContext(Dispatchers.IO) {
        val rawBytes = readRawBytes(impulseId, customItems) ?: return@withContext null
        runCatching {
            WavIrLoader.parse(
                bytes = rawBytes,
                targetSampleRate = targetSampleRate,
                maxSeconds = WavIrLoader.DEFAULT_MAX_SECONDS,
                normalizeEnergy = true,
                trimLeadingSilence = true
            )
        }.getOrNull()
    }

    /** 通过系统文档选择器导入本地 .wav / .irs 文件，校验有效后持久化到私有目录。 */
    suspend fun importFromUri(uri: Uri): Result<CustomImpulseItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(uri)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "自定义脉冲.wav"

            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxImportBytes) {
                        error("脉冲文件过大（上限 16MB），请选择标准 WAV / IRS 文件")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: error("无法读取所选脉冲文件")

            // 预解析验证文件合法性并提取时长/采样率/声道数
            val decoded = WavIrLoader.parse(
                bytes = bytes,
                targetSampleRate = 0,
                maxSeconds = WavIrLoader.DEFAULT_MAX_SECONDS,
                normalizeEnergy = false,
                trimLeadingSilence = true
            )

            val id = UUID.randomUUID().toString().replace("-", "").take(12)
            val ext = displayName.substringAfterLast('.', "wav")
                .lowercase()
                .takeIf { it == "wav" || it == "irs" }
                ?: "wav"
            val storedFileName = "ir_$id.$ext"
            if (!customDir.exists()) customDir.mkdirs()
            File(customDir, storedFileName).writeBytes(bytes)

            val cleanName = displayName
                .substringBeforeLast('.')
                .trim()
                .ifBlank { "自定义脉冲" }
                .take(28)

            CustomImpulseItem(
                id = id,
                name = cleanName,
                fileName = storedFileName,
                durationMs = decoded.durationMs,
                sampleRate = decoded.originalSampleRate,
                channels = decoded.originalChannels
            )
        }
    }

    suspend fun deleteCustomImpulse(item: CustomImpulseItem) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(customDir, item.fileName)
            if (file.exists()) file.delete()
        }
    }

    private fun readRawBytes(impulseId: String, customItems: List<CustomImpulseItem>): ByteArray? {
        val builtIn = BuiltInImpulse.fromId(impulseId)
        if (builtIn != null) {
            return runCatching {
                context.assets.open(builtIn.assetPath).use { it.readBytes() }
            }.getOrNull()
        }

        if (impulseId.startsWith(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)) {
            val rawId = impulseId.removePrefix(CustomImpulseItem.CUSTOM_IMPULSE_PREFIX)
            val item = customItems.firstOrNull { it.id == rawId } ?: return null
            val file = File(customDir, item.fileName)
            if (!file.exists()) return null
            return runCatching { file.readBytes() }.getOrNull()
        }

        // 兜底回退到内置录音棚脉冲
        return runCatching {
            context.assets.open(BuiltInImpulse.STUDIO_CONTROL_ROOM.assetPath).use { it.readBytes() }
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
