package com.cloudpulse.music.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import com.cloudpulse.music.data.model.BackgroundMediaType
import com.cloudpulse.music.data.model.CustomBackgroundItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 自定义背景本地存储仓库：
 * - 仅对系统返回的 Content Uri 执行一次流式读取并落盘到私有临时文件，避免部分图库/云相册/PhotoPicker 一次性流重读失败；
 * - 结合 MIME、扩展名、文件头魔数（JPEG/PNG/GIF/WebP/BMP/HEIC/AVIF/MP4/WebM/MKV）及解码器探活识别媒体类型；
 * - 静态图支持 BitmapFactory + API 28+ ImageDecoder 兜底（兼容 HEIC/AVIF/HDR 照片）、EXIF 旋转校正及 2160px 缩放压缩；
 * - 动态图与视频原样保存（上限 100MB）并生成首帧缩略图。
 */
class CustomBackgroundStore(
    private val context: Context
) {
    private val backgroundDir: File = File(context.filesDir, "custom_backgrounds").apply { mkdirs() }

    companion object {
        private const val TAG = "CustomBackgroundStore"
        const val MAX_VIDEO_OR_ANIM_BYTES = 100L * 1024L * 1024L // 100MB
        const val MAX_STATIC_IMAGE_INPUT_BYTES = 50L * 1024L * 1024L // 50MB
        private const val MAX_IMAGE_EDGE_PX = 2160
        private const val THUMBNAIL_EDGE_PX = 420

        private val HEIF_BRANDS = setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "avif", "avis")
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif", "avif", "dng")
        private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "avi", "ts")

        internal fun isAnimatedWebpHeader(header: ByteArray): Boolean {
            if (!isWebpHeader(header)) return false
            val text = String(header, Charsets.ISO_8859_1)
            if (text.contains("ANIM")) return true
            if (header.size >= 21 &&
                header[12] == 'V'.code.toByte() && header[13] == 'P'.code.toByte() &&
                header[14] == '8'.code.toByte() && header[15] == 'X'.code.toByte()
            ) {
                val flags = header[20].toInt() and 0xFF
                return (flags and 0x02) != 0
            }
            return false
        }

        internal fun isWebpHeader(header: ByteArray): Boolean {
            if (header.size < 12) return false
            return header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
                header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        }

        internal fun isGifHeader(header: ByteArray): Boolean {
            if (header.size < 6) return false
            val sig = String(header, 0, 6, Charsets.ISO_8859_1)
            return sig == "GIF87a" || sig == "GIF89a"
        }

        internal fun detectByMagicBytes(header: ByteArray): BackgroundMediaType? {
            if (header.size < 4) return null
            // GIF
            if (isGifHeader(header)) return BackgroundMediaType.GIF
            // WebP（区分动态 WebP 与静态 WebP）
            if (isWebpHeader(header)) {
                return if (isAnimatedWebpHeader(header)) BackgroundMediaType.GIF else BackgroundMediaType.IMAGE
            }
            // JPEG: FF D8 FF
            if ((header[0].toInt() and 0xFF) == 0xFF &&
                (header[1].toInt() and 0xFF) == 0xD8 &&
                (header[2].toInt() and 0xFF) == 0xFF
            ) {
                return BackgroundMediaType.IMAGE
            }
            // PNG: 89 50 4E 47 0D 0A 1A 0A
            if (header.size >= 8 &&
                (header[0].toInt() and 0xFF) == 0x89 &&
                header[1] == 'P'.code.toByte() &&
                header[2] == 'N'.code.toByte() &&
                header[3] == 'G'.code.toByte()
            ) {
                return BackgroundMediaType.IMAGE
            }
            // BMP: 42 4D
            if (header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte()) {
                return BackgroundMediaType.IMAGE
            }
            // EBML (WebM / MKV): 1A 45 DF A3
            if ((header[0].toInt() and 0xFF) == 0x1A &&
                (header[1].toInt() and 0xFF) == 0x45 &&
                (header[2].toInt() and 0xFF) == 0xDF &&
                (header[3].toInt() and 0xFF) == 0xA3
            ) {
                return BackgroundMediaType.VIDEO
            }
            // ISO BMFF (ftyp): 可能是 HEIC/HEIF/AVIF 图片，也可能是 MP4/MOV/M4V/3GP 视频
            if (header.size >= 12 &&
                header[4] == 'f'.code.toByte() &&
                header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() &&
                header[7] == 'p'.code.toByte()
            ) {
                val brand = String(header, 8, 4, Charsets.ISO_8859_1).lowercase()
                return if (brand in HEIF_BRANDS) BackgroundMediaType.IMAGE else BackgroundMediaType.VIDEO
            }
            return null
        }

        internal fun detectMediaType(
            mimeType: String?,
            displayName: String,
            headerBytes: ByteArray
        ): BackgroundMediaType? {
            // 优先信任真实文件头魔数（防止无后缀 PhotoPicker URI 或错误 MIME 误判）
            detectByMagicBytes(headerBytes)?.let { return it }

            val mime = mimeType.orEmpty().lowercase()
            val ext = displayName.substringAfterLast('.', "").lowercase()

            if (mime.startsWith("video/") || ext in VIDEO_EXTENSIONS) {
                return BackgroundMediaType.VIDEO
            }
            if (mime == "image/gif" || ext == "gif") {
                return BackgroundMediaType.GIF
            }
            if (mime.startsWith("image/") || ext in IMAGE_EXTENSIONS) {
                return BackgroundMediaType.IMAGE
            }
            return null
        }

        internal fun computeSampleSize(width: Int, height: Int, maxEdge: Int): Int {
            if (width <= 0 || height <= 0 || maxEdge <= 0) return 1
            var sample = 1
            while ((width / sample) > maxEdge * 2 || (height / sample) > maxEdge * 2) {
                sample *= 2
            }
            return sample.coerceAtLeast(1)
        }
    }

    fun resolveMediaFile(item: CustomBackgroundItem): File? {
        val file = File(backgroundDir, item.fileName)
        return file.takeIf { it.exists() && it.isFile && it.length() > 0L }
    }

    fun resolveThumbnailFile(item: CustomBackgroundItem): File? {
        val thumbName = item.thumbnailFileName
        if (!thumbName.isNullOrBlank()) {
            val thumb = File(backgroundDir, thumbName)
            if (thumb.exists() && thumb.isFile && thumb.length() > 0L) return thumb
        }
        return if (item.mediaType != BackgroundMediaType.VIDEO) resolveMediaFile(item) else null
    }

    /** 探读本地背景文件的显示宽高（用于兼容早期导入时未记录宽高的背景项）。 */
    fun probeMediaDimensions(item: CustomBackgroundItem): Pair<Int, Int> {
        if (item.mediaWidth > 0 && item.mediaHeight > 0) {
            return item.mediaWidth to item.mediaHeight
        }
        val file = resolveMediaFile(item) ?: return 0 to 0
        return when (item.mediaType) {
            BackgroundMediaType.IMAGE, BackgroundMediaType.GIF -> {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else 0 to 0
            }
            BackgroundMediaType.VIDEO -> readVideoDimensions(file)
        }
    }

    private fun readVideoDimensions(file: File): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rawW > 0 && rawH > 0) {
                if (rotation == 90 || rotation == 270) rawH to rawW else rawW to rawH
            } else {
                0 to 0
            }
        } catch (_: Throwable) {
            0 to 0
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun importFromUri(uri: Uri): Result<CustomBackgroundItem> = withContext(Dispatchers.IO) {
        runCatching {
            if (!backgroundDir.exists()) backgroundDir.mkdirs()
            val resolver = context.contentResolver
            val (rawDisplayName, queriedSize) = queryMetadata(uri)
            val fallbackName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val displayName = rawDisplayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: fallbackName
                ?: "自定义背景"
            val mimeType = runCatching { resolver.getType(uri) }.getOrNull()

            if (queriedSize > MAX_VIDEO_OR_ANIM_BYTES) {
                val limitMb = MAX_VIDEO_OR_ANIM_BYTES / (1024L * 1024L)
                error("所选文件过大（上限 ${limitMb}MB），请压缩后再导入")
            }

            val id = UUID.randomUUID().toString().replace("-", "").take(12)
            val tempFile = File(backgroundDir, "tmp_$id.raw")

            try {
                // 对 Content Uri 仅执行 1 次流读取并落盘到私有临时文件，避免部分图库/PhotoPicker 重复打开流失败
                val copiedBytes = copyUriOnceToFile(uri, tempFile, MAX_VIDEO_OR_ANIM_BYTES)
                val headerBytes = readHeaderBytes(tempFile, 128)

                val mediaType = detectMediaType(mimeType, displayName, headerBytes)
                    ?: probeFileTypeWithDecoders(tempFile)
                    ?: error("无法识别所选文件，请选择常见图片（JPG/PNG/WebP/HEIC）、GIF 动图或 MP4/WebM 视频")

                if (mediaType == BackgroundMediaType.IMAGE && copiedBytes > MAX_STATIC_IMAGE_INPUT_BYTES) {
                    val limitMb = MAX_STATIC_IMAGE_INPUT_BYTES / (1024L * 1024L)
                    error("所选图片过大（上限 ${limitMb}MB），请换一张图片")
                }

                val cleanName = displayName
                    .substringBeforeLast('.')
                    .trim()
                    .ifBlank { "自定义${mediaType.badge}" }
                    .take(24)

                when (mediaType) {
                    BackgroundMediaType.IMAGE -> importStaticImageFromFile(tempFile, id, cleanName)
                    BackgroundMediaType.GIF -> importAnimatedImageFromFile(tempFile, id, cleanName, displayName, mimeType, headerBytes)
                    BackgroundMediaType.VIDEO -> importVideoFromFile(tempFile, id, cleanName, displayName, mimeType, headerBytes)
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }.onFailure { err ->
            Log.w(TAG, "importFromUri failed for uri=$uri: ${err.message}", err)
        }
    }

    suspend fun deleteItem(item: CustomBackgroundItem) = withContext(Dispatchers.IO) {
        runCatching {
            File(backgroundDir, item.fileName).takeIf { it.exists() }?.delete()
            item.thumbnailFileName?.let { thumb ->
                File(backgroundDir, thumb).takeIf { it.exists() }?.delete()
            }
        }
    }

    private fun openUriStream(uri: Uri): InputStream? {
        val resolver = context.contentResolver
        runCatching { resolver.openInputStream(uri) }.getOrNull()?.let { return it }
        // 兜底：部分国产图库或文件管理器返回的文件 URI 可通过 ParcelFileDescriptor 打开
        val pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            return object : FileInputStream(pfd.fileDescriptor) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        runCatching { pfd.close() }
                    }
                }
            }
        }
        if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            val f = File(uri.path!!)
            if (f.exists() && f.canRead()) return FileInputStream(f)
        }
        return null
    }

    private fun copyUriOnceToFile(uri: Uri, target: File, maxBytes: Long): Long {
        val stream = openUriStream(uri)
            ?: error("无法读取所选文件（系统未授予该文件读取权限），请尝试从相册重新选择")
        return stream.use { input ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        val limitMb = maxBytes / (1024L * 1024L)
                        error("所选文件过大（上限 ${limitMb}MB），请压缩后再导入")
                    }
                    output.write(buffer, 0, read)
                }
                if (total <= 0L) error("读取到的文件内容为空，请确认文件已下载到本地")
                total
            }
        }
    }

    private fun readHeaderBytes(file: File, maxLen: Int): ByteArray {
        return FileInputStream(file).use { input ->
            val buf = ByteArray(maxLen)
            val read = input.read(buf)
            if (read > 0) buf.copyOf(read) else ByteArray(0)
        }
    }

    private fun probeFileTypeWithDecoders(rawFile: File): BackgroundMediaType? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(rawFile.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            return BackgroundMediaType.IMAGE
        }
        val retriever = MediaMetadataRetriever()
        val isVideo = try {
            retriever.setDataSource(rawFile.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            hasVideo != null || width > 0
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { retriever.release() }
        }
        return if (isVideo) BackgroundMediaType.VIDEO else null
    }

    private fun importStaticImageFromFile(rawFile: File, id: String, cleanName: String): CustomBackgroundItem {
        val scaledBitmap = decodeStaticBitmap(rawFile)
            ?: error("图片解码失败，请确认图片完整且未损坏")

        val finalWidth = scaledBitmap.width
        val finalHeight = scaledBitmap.height
        val mediaFileName = "bg_$id.jpg"
        val mediaFile = File(backgroundDir, mediaFileName)
        val thumbFileName = "thumb_$id.jpg"
        val thumbFile = File(backgroundDir, thumbFileName)

        try {
            FileOutputStream(mediaFile).use { out ->
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            val thumbBitmap = scaleDownIfNeeded(scaledBitmap, THUMBNAIL_EDGE_PX)
            try {
                FileOutputStream(thumbFile).use { out ->
                    thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 84, out)
                }
            } finally {
                if (thumbBitmap !== scaledBitmap) thumbBitmap.recycle()
            }
        } catch (t: Throwable) {
            mediaFile.delete()
            thumbFile.delete()
            throw t
        } finally {
            scaledBitmap.recycle()
        }

        return CustomBackgroundItem(
            id = id,
            name = cleanName,
            fileName = mediaFileName,
            thumbnailFileName = thumbFileName,
            mediaType = BackgroundMediaType.IMAGE,
            fileSizeBytes = mediaFile.length(),
            createdAtMs = System.currentTimeMillis(),
            mediaWidth = finalWidth,
            mediaHeight = finalHeight
        )
    }

    private fun decodeStaticBitmap(rawFile: File): Bitmap? {
        // 路径 1：常规 BitmapFactory（快速且支持采样缩放）
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(rawFile.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_EDGE_PX)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = BitmapFactory.decodeFile(rawFile.absolutePath, decodeOpts)
            if (rawBitmap != null) {
                val orientation = readExifOrientation(rawFile)
                val rotated = applyExifOrientation(rawBitmap, orientation)
                if (rotated !== rawBitmap) rawBitmap.recycle()
                val scaled = scaleDownIfNeeded(rotated, MAX_IMAGE_EDGE_PX)
                if (scaled !== rotated) rotated.recycle()
                return scaled
            }
        }

        // 路径 2：API 28+ ImageDecoder 兜底（兼容 HEIC / HEIF / AVIF / 10-bit HDR 照片且自动处理 EXIF 旋转）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val source = ImageDecoder.createSource(rawFile)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > MAX_IMAGE_EDGE_PX && longest > 0) {
                        val ratio = MAX_IMAGE_EDGE_PX.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * ratio).roundToInt().coerceAtLeast(1),
                            (h * ratio).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
        }
        return null
    }

    private fun importAnimatedImageFromFile(
        rawFile: File,
        id: String,
        cleanName: String,
        displayName: String,
        mimeType: String?,
        headerBytes: ByteArray
    ): CustomBackgroundItem {
        val ext = when {
            isWebpHeader(headerBytes) ||
                mimeType?.contains("webp", ignoreCase = true) == true ||
                displayName.endsWith(".webp", ignoreCase = true) -> "webp"
            else -> "gif"
        }
        val mediaFileName = "bg_$id.$ext"
        val mediaFile = File(backgroundDir, mediaFileName)
        moveOrCopyFile(rawFile, mediaFile)

        val thumbFileName = "thumb_$id.jpg"
        val thumbFile = File(backgroundDir, thumbFileName)
        var animWidth = 0
        var animHeight = 0
        val generatedThumb = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(mediaFile.absolutePath, bounds)
            animWidth = bounds.outWidth.coerceAtLeast(0)
            animHeight = bounds.outHeight.coerceAtLeast(0)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, THUMBNAIL_EDGE_PX)
            }
            val bmp = BitmapFactory.decodeFile(mediaFile.absolutePath, opts) ?: return@runCatching false
            val scaled = scaleDownIfNeeded(bmp, THUMBNAIL_EDGE_PX)
            if (scaled !== bmp) bmp.recycle()
            try {
                FileOutputStream(thumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
                }
                true
            } finally {
                scaled.recycle()
            }
        }.getOrDefault(false)

        if (!generatedThumb) thumbFile.delete()

        return CustomBackgroundItem(
            id = id,
            name = cleanName,
            fileName = mediaFileName,
            thumbnailFileName = if (generatedThumb) thumbFileName else null,
            mediaType = BackgroundMediaType.GIF,
            fileSizeBytes = mediaFile.length(),
            createdAtMs = System.currentTimeMillis(),
            mediaWidth = animWidth,
            mediaHeight = animHeight
        )
    }

    private fun importVideoFromFile(
        rawFile: File,
        id: String,
        cleanName: String,
        displayName: String,
        mimeType: String?,
        headerBytes: ByteArray
    ): CustomBackgroundItem {
        val rawExt = displayName.substringAfterLast('.', "").lowercase()
        val ext = when {
            rawExt in VIDEO_EXTENSIONS -> rawExt
            mimeType?.contains("webm", ignoreCase = true) == true ||
                (headerBytes.size >= 4 && (headerBytes[0].toInt() and 0xFF) == 0x1A) -> "webm"
            else -> "mp4"
        }
        val mediaFileName = "bg_$id.$ext"
        val mediaFile = File(backgroundDir, mediaFileName)
        moveOrCopyFile(rawFile, mediaFile)

        val thumbFileName = "thumb_$id.jpg"
        val thumbFile = File(backgroundDir, thumbFileName)
        var videoWidth = 0
        var videoHeight = 0
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(mediaFile.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rawW > 0 && rawH > 0) {
                if (rotation == 90 || rotation == 270) {
                    videoWidth = rawH
                    videoHeight = rawW
                } else {
                    videoWidth = rawW
                    videoHeight = rawH
                }
            }
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (hasVideo == null && frame == null) {
                error("无法解析该视频，请选择标准 MP4 / WebM 视频文件")
            }
            if (frame != null) {
                if (videoWidth <= 0 || videoHeight <= 0) {
                    videoWidth = frame.width
                    videoHeight = frame.height
                }
                val scaled = scaleDownIfNeeded(frame, THUMBNAIL_EDGE_PX)
                if (scaled !== frame) frame.recycle()
                try {
                    FileOutputStream(thumbFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
                    }
                } finally {
                    scaled.recycle()
                }
            } else {
                error("视频首帧解析失败，请更换标准编码的视频文件")
            }
        } catch (t: Throwable) {
            mediaFile.delete()
            thumbFile.delete()
            throw t
        } finally {
            runCatching { retriever.release() }
        }

        return CustomBackgroundItem(
            id = id,
            name = cleanName,
            fileName = mediaFileName,
            thumbnailFileName = thumbFileName.takeIf { thumbFile.exists() },
            mediaType = BackgroundMediaType.VIDEO,
            fileSizeBytes = mediaFile.length(),
            createdAtMs = System.currentTimeMillis(),
            mediaWidth = videoWidth,
            mediaHeight = videoHeight
        )
    }

    private fun moveOrCopyFile(src: File, dst: File) {
        if (dst.exists()) dst.delete()
        if (!src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
    }

    private fun readExifOrientation(file: File): Int = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdge || longest <= 0) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val dstW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val dstH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
    }

    private fun queryMetadata(uri: Uri): Pair<String?, Long> {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = if (!cursor.isNull(0)) cursor.getString(0) else null
                    val size = if (!cursor.isNull(1)) cursor.getLong(1) else -1L
                    name to size
                } else {
                    null to -1L
                }
            } ?: (null to -1L)
        }.getOrDefault(null to -1L)
    }
}
