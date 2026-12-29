package com.cloudpulse.music.data.local

import com.cloudpulse.music.data.model.BackgroundMediaType
import com.cloudpulse.music.data.model.BackgroundTransformMath
import com.cloudpulse.music.data.model.CustomBackgroundCodec
import com.cloudpulse.music.data.model.CustomBackgroundConfig
import com.cloudpulse.music.data.model.CustomBackgroundItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomBackgroundTest {

    @Test
    fun configClampedBoundsAndBlankIdNormalized() {
        val raw = CustomBackgroundConfig(
            selectedId = "   ",
            blurProgress = 2.5f,
            scrimAlpha = 1.2f,
            keepFluidOnPlayer = false
        )
        val clamped = raw.clamped()
        assertNull(clamped.selectedId)
        assertFalse(clamped.isCustomActive)
        assertEquals(1f, clamped.blurProgress, 1e-4f)
        assertEquals(CustomBackgroundConfig.MAX_SCRIM_ALPHA, clamped.scrimAlpha, 1e-4f)
        assertFalse(clamped.keepFluidOnPlayer)

        val low = CustomBackgroundConfig(
            selectedId = " abc123 ",
            blurProgress = -0.3f,
            scrimAlpha = -0.5f,
            keepFluidOnPlayer = true
        ).clamped()
        assertEquals("abc123", low.selectedId)
        assertTrue(low.isCustomActive)
        assertEquals(0f, low.blurProgress, 1e-4f)
        assertEquals(0f, low.scrimAlpha, 1e-4f)
    }

    @Test
    fun codecRoundTripAndCorruptJsonFallback() {
        val cfg = CustomBackgroundConfig(
            selectedId = "bg_01",
            blurProgress = 0.42f,
            scrimAlpha = 0.60f,
            keepFluidOnPlayer = false
        )
        val encodedCfg = CustomBackgroundCodec.encodeConfig(cfg)
        assertEquals(cfg, CustomBackgroundCodec.decodeConfig(encodedCfg))
        assertEquals(CustomBackgroundConfig(), CustomBackgroundCodec.decodeConfig("{not valid json"))

        val items = listOf(
            CustomBackgroundItem(
                id = "a1",
                name = "极光静态图",
                fileName = "bg_a1.jpg",
                thumbnailFileName = "thumb_a1.jpg",
                mediaType = BackgroundMediaType.IMAGE,
                fileSizeBytes = 123_456L,
                createdAtMs = 1_700_000_000L
            ),
            CustomBackgroundItem(
                id = "v2",
                name = "雨夜循环视频",
                fileName = "bg_v2.mp4",
                thumbnailFileName = "thumb_v2.jpg",
                mediaType = BackgroundMediaType.VIDEO,
                fileSizeBytes = 12_345_678L,
                createdAtMs = 1_700_000_999L
            )
        )
        val encodedItems = CustomBackgroundCodec.encodeItems(items)
        assertEquals(items, CustomBackgroundCodec.decodeItems(encodedItems))
        assertEquals(emptyList<CustomBackgroundItem>(), CustomBackgroundCodec.decodeItems("invalid"))
    }

    @Test
    fun detectMediaTypeHandlesStaticGifAnimatedWebpAndVideo() {
        val gifHeader = "GIF89a\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
        assertTrue(CustomBackgroundStore.isGifHeader(gifHeader))
        assertEquals(
            BackgroundMediaType.GIF,
            CustomBackgroundStore.detectMediaType("image/gif", "loop.gif", gifHeader)
        )

        // RIFF....WEBPVP8X....<flags=0x02>
        val animWebpHeader = ByteArray(24)
        "RIFF0000WEBPVP8X0000".toByteArray(Charsets.ISO_8859_1).copyInto(animWebpHeader, 0)
        animWebpHeader[20] = 0x02
        assertTrue(CustomBackgroundStore.isAnimatedWebpHeader(animWebpHeader))
        assertEquals(
            BackgroundMediaType.GIF,
            CustomBackgroundStore.detectMediaType("image/webp", "anim.webp", animWebpHeader)
        )

        val staticWebpHeader = "RIFF0000WEBPVP8 0000".toByteArray(Charsets.ISO_8859_1)
        assertFalse(CustomBackgroundStore.isAnimatedWebpHeader(staticWebpHeader))
        assertEquals(
            BackgroundMediaType.IMAGE,
            CustomBackgroundStore.detectMediaType("image/webp", "photo.webp", staticWebpHeader)
        )

        assertEquals(
            BackgroundMediaType.VIDEO,
            CustomBackgroundStore.detectMediaType("video/mp4", "rain.mp4", ByteArray(16))
        )
        assertEquals(
            BackgroundMediaType.IMAGE,
            CustomBackgroundStore.detectMediaType("image/jpeg", "wallpaper.jpg", ByteArray(16))
        )
        // 无扩展名且 MIME 为空（典型 Android PhotoPicker / 部分国产图库 URI）时依赖文件头魔数识别
        val jpegMagic = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertEquals(
            BackgroundMediaType.IMAGE,
            CustomBackgroundStore.detectMediaType(null, "1000012345", jpegMagic)
        )
        val pngMagic = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
        assertEquals(
            BackgroundMediaType.IMAGE,
            CustomBackgroundStore.detectMediaType("application/octet-stream", "photo", pngMagic)
        )
        val heicMagic = "\u0000\u0000\u0000\u0018ftypheic".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            BackgroundMediaType.IMAGE,
            CustomBackgroundStore.detectMediaType(null, "IMG_001", heicMagic)
        )
        val mp4Magic = "\u0000\u0000\u0000\u0020ftypisom".toByteArray(Charsets.ISO_8859_1)
        assertEquals(
            BackgroundMediaType.VIDEO,
            CustomBackgroundStore.detectMediaType(null, "video_item", mp4Magic)
        )
        val webmMagic = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
        assertEquals(
            BackgroundMediaType.VIDEO,
            CustomBackgroundStore.detectMediaType(null, "clip", webmMagic)
        )
        assertNull(
            CustomBackgroundStore.detectMediaType("application/pdf", "doc.pdf", ByteArray(16))
        )
    }

    @Test
    fun computeSampleSizeScalesDownLargeImagesOnly() {
        assertEquals(1, CustomBackgroundStore.computeSampleSize(1920, 1080, 2160))
        assertEquals(1, CustomBackgroundStore.computeSampleSize(4000, 3000, 2160))
        assertEquals(2, CustomBackgroundStore.computeSampleSize(6000, 4000, 2160))
        assertEquals(4, CustomBackgroundStore.computeSampleSize(10000, 8000, 2160))
    }

    @Test
    fun transformCodecRoundTripAndLegacyJsonCompatibility() {
        val item = CustomBackgroundItem(
            id = "pos1",
            name = "构图测试",
            fileName = "bg_pos1.jpg",
            thumbnailFileName = "thumb_pos1.jpg",
            mediaType = BackgroundMediaType.IMAGE,
            fileSizeBytes = 200_000L,
            createdAtMs = 1_700_000_123L,
            mediaWidth = 1920,
            mediaHeight = 1080,
            scale = 1.75f,
            offsetX = -0.35f,
            offsetY = 0.22f
        )
        val decoded = CustomBackgroundCodec.decodeItems(CustomBackgroundCodec.encodeItems(listOf(item)))
        assertEquals(1, decoded.size)
        assertEquals(item, decoded.first())
        assertTrue(decoded.first().hasCustomTransform)

        // 旧版本未包含 scale/offsetX/offsetY/mediaWidth/mediaHeight 字段时应平滑默认
        val legacyJson = """[{"id":"old1","name":"旧壁纸","fileName":"bg_old1.jpg","mediaType":"IMAGE"}]"""
        val legacyDecoded = CustomBackgroundCodec.decodeItems(legacyJson)
        assertEquals(1, legacyDecoded.size)
        assertEquals(1f, legacyDecoded.first().scale, 1e-4f)
        assertEquals(0f, legacyDecoded.first().offsetX, 1e-4f)
        assertEquals(0f, legacyDecoded.first().offsetY, 1e-4f)
        assertFalse(legacyDecoded.first().hasCustomTransform)
    }

    @Test
    fun geometryAllowsHorizontalPanForLandscapeInPortraitAndClampsEdges() {
        // 竖屏 1000x2000 放置 16:9 横图 (1600x900)
        val geom = BackgroundTransformMath.computeGeometry(
            containerW = 1000f,
            containerH = 2000f,
            mediaW = 1600,
            mediaH = 900,
            scale = 1.0f,
            offsetX = 10f, // 故意给超大偏移，验证无黑边夹紧
            offsetY = 10f
        )
        // baseHeight = 2000, baseWidth = 2000 * (16/9) ≈ 3555.56 -> maxTx ≈ (3555.56 - 1000)/2 ≈ 1277.78
        assertEquals(2000f, geom.baseHeightPx, 0.5f)
        assertTrue(geom.maxTxPx > 1270f && geom.maxTxPx < 1285f)
        assertEquals(0f, geom.maxTyPx, 0.01f)
        assertEquals(geom.maxTxPx, geom.clampedTxPx, 0.01f)
        assertEquals(0f, geom.clampedTyPx, 0.01f)
    }

    @Test
    fun gestureDeltaZoomAndPanStayWithinSafeBounds() {
        // 先放大到 2.0x 并平移，再缩回 1.0x 验证自动回收不露黑边
        val (s1, ox1, oy1) = BackgroundTransformMath.applyGestureDelta(
            containerW = 1000f,
            containerH = 2000f,
            mediaW = 1000,
            mediaH = 2000,
            currentScale = 1.0f,
            currentOffsetX = 0f,
            currentOffsetY = 0f,
            zoomChange = 2.0f,
            panDeltaXPx = 400f,
            panDeltaYPx = -600f
        )
        assertEquals(2.0f, s1, 1e-4f)
        assertEquals(0.4f, ox1, 1e-4f)
        assertEquals(-0.3f, oy1, 1e-4f)

        // 缩放回 1.0x（同比例图），maxTx = maxTy = 0，偏移必须自动归零
        val (s2, ox2, oy2) = BackgroundTransformMath.applyGestureDelta(
            containerW = 1000f,
            containerH = 2000f,
            mediaW = 1000,
            mediaH = 2000,
            currentScale = s1,
            currentOffsetX = ox1,
            currentOffsetY = oy1,
            zoomChange = 0.2f, // 低于 MIN_SCALE 应夹紧到 1.0f
            panDeltaXPx = 0f,
            panDeltaYPx = 0f
        )
        assertEquals(1.0f, s2, 1e-4f)
        assertEquals(0f, ox2, 1e-4f)
        assertEquals(0f, oy2, 1e-4f)
    }
}
