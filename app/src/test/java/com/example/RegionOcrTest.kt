package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.OcrEngine
import com.example.model.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RegionOcrTest {

    @Test
    fun clampRegion_handlesReversedOutOfBoundsAndZeroArea() {
        val reversedAndOverflow = NormalizedRect(
            left = 1.25f,
            top = 0.80f,
            right = -0.15f,
            bottom = 0.20f
        )
        val clamped = OcrEngine.clampRegion(reversedAndOverflow)
        assertEquals(0f, clamped.left, 0.0001f)
        assertEquals(0.20f, clamped.top, 0.0001f)
        assertEquals(1f, clamped.right, 0.0001f)
        assertEquals(0.80f, clamped.bottom, 0.0001f)

        val zeroArea = NormalizedRect(left = 0.5f, top = 0.5f, right = 0.5f, bottom = 0.5f)
        val expanded = OcrEngine.clampRegion(zeroArea, minFraction = 0.04f)
        assertTrue(expanded.width >= 0.0399f)
        assertTrue(expanded.height >= 0.0399f)
        assertTrue(expanded.left >= 0f && expanded.right <= 1f)
        assertTrue(expanded.top >= 0f && expanded.bottom <= 1f)
    }

    @Test
    fun prepareRegionBitmapForOcr_cropsExactPixelsAndUpscalesSmallSelectionWithWhitePadding() {
        val pageBmp = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)

        val prepared = OcrEngine.prepareRegionBitmapForOcr(
            sourceBitmap = pageBmp,
            regionNorm = NormalizedRect(0.20f, 0.30f, 0.40f, 0.50f),
            minEdgeForMlKitPx = 640,
            paddingPx = 18
        )
        try {
            assertEquals(200, prepared.cropWidthPx)
            assertEquals(200, prepared.cropHeightPx)
            assertEquals(0.20f, prepared.clampedRegionNorm.left, 0.0001f)
            assertEquals(0.30f, prepared.clampedRegionNorm.top, 0.0001f)
            assertEquals(0.40f, prepared.clampedRegionNorm.right, 0.0001f)
            assertEquals(0.50f, prepared.clampedRegionNorm.bottom, 0.0001f)
            // 640 / 200 = 3.2, capped at 2.5f
            assertEquals(2.5f, prepared.scaleFactor, 0.001f)
            assertEquals(18, prepared.paddingPx)

            // Final dimensions: (200 * 2.5) + 36 = 536
            assertEquals(536, prepared.bitmap.width)
            assertEquals(536, prepared.bitmap.height)

            // Outer padding pixel must be opaque white
            assertEquals(Color.WHITE, prepared.bitmap.getPixel(2, 2))
        } finally {
            prepared.bitmap.recycle()
            pageBmp.recycle()
        }
    }

    @Test
    fun prepareRegionBitmapForOcr_keepsLargeRegionUnscaled() {
        val pageBmp = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        val prepared = OcrEngine.prepareRegionBitmapForOcr(
            sourceBitmap = pageBmp,
            regionNorm = NormalizedRect(0.10f, 0.10f, 0.90f, 0.70f),
            minEdgeForMlKitPx = 640,
            paddingPx = 12
        )
        try {
            assertEquals(960, prepared.cropWidthPx)
            assertEquals(960, prepared.cropHeightPx)
            assertEquals(1f, prepared.scaleFactor, 0.0001f)
            assertEquals(984, prepared.bitmap.width)
            assertEquals(984, prepared.bitmap.height)
        } finally {
            prepared.bitmap.recycle()
            pageBmp.recycle()
        }
    }

    @Test
    fun mapPreparedBoxToPageNorm_reversesScalingAndPaddingBackToFullPageSpace() {
        val pageBmp = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        val prepared = OcrEngine.prepareRegionBitmapForOcr(
            sourceBitmap = pageBmp,
            regionNorm = NormalizedRect(0.20f, 0.30f, 0.40f, 0.50f),
            minEdgeForMlKitPx = 640,
            paddingPx = 18
        )
        try {
            // crop is 200x200, scaled by 2.5 => 500x500, padded by 18 on each side.
            // A box spanning the exact center 50% of the scaled crop:
            // localLeft = 18 + 125 = 143, localRight = 18 + 375 = 393
            // localTop  = 18 + 125 = 143, localBottom = 18 + 375 = 393
            val mapped = OcrEngine.mapPreparedBoxToPageNorm(
                localLeft = 143f,
                localTop = 143f,
                localRight = 393f,
                localBottom = 393f,
                prepared = prepared
            )
            // Expected full-page coordinates:
            // X: 0.20 + 0.25 * 0.20 = 0.25 .. 0.20 + 0.75 * 0.20 = 0.35
            // Y: 0.30 + 0.25 * 0.20 = 0.35 .. 0.30 + 0.75 * 0.20 = 0.45
            assertEquals(0.25f, mapped.left, 0.002f)
            assertEquals(0.35f, mapped.top, 0.002f)
            assertEquals(0.35f, mapped.right, 0.002f)
            assertEquals(0.45f, mapped.bottom, 0.002f)
        } finally {
            prepared.bitmap.recycle()
            pageBmp.recycle()
        }
    }
}
