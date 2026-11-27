package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.K2PdfReflowEngine
import com.example.model.ReflowColumnMode
import com.example.model.ReflowReaderTheme
import com.example.model.ReflowSettings
import com.example.ui.components.buildReaderColorFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LivePreviewEngineTest {

    @Test
    fun `k2pdfopt live preview detects two columns, respects theme and scale, and estimates pages`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val engine = K2PdfReflowEngine(app)

        // Create a synthetic 2-column bitmap with crisp dark word blocks and a clear central gutter
        val w = 640
        val h = 800
        val pixels = IntArray(w * h) { Color.WHITE }

        fun fillRect(l: Int, t: Int, r: Int, b: Int, color: Int = Color.BLACK) {
            for (y in t until b) {
                val rowOff = y * w
                for (x in l until r) {
                    pixels[rowOff + x] = color
                }
            }
        }

        // Left column: 12 lines of 3 word blocks each (x in 30..280)
        // Right column: 12 lines of 3 word blocks each (x in 360..610)
        for (line in 0 until 12) {
            val top = 40 + line * 52
            val bottom = top + 18
            // Left col words
            fillRect(30, top, 95, bottom)
            fillRect(115, top, 185, bottom)
            fillRect(205, top, 275, bottom)
            // Right col words
            fillRect(360, top, 425, bottom)
            fillRect(445, top, 515, bottom)
            fillRect(535, top, 605, bottom)
        }

        val srcBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        srcBitmap.setPixels(pixels, 0, w, 0, 0, w, h)

        val basePreview = engine.generateLivePreview(
            srcBitmap = srcBitmap,
            srcPageIndex = 0,
            settings = ReflowSettings(
                columnMode = ReflowColumnMode.AUTO,
                zoomScale = 1.0f,
                contrastBoost = 1.1f,
                lineSpacingPx = 14,
                readerTheme = ReflowReaderTheme.PAPER
            )
        )

        assertNotNull(basePreview.previewBitmap)
        assertEquals(2, basePreview.detectedColumns)
        assertNotNull("Expected normalized gutter X for 2-column page", basePreview.columnSplitNormX)
        assertTrue(basePreview.wordChunkCount >= 40)
        assertTrue(basePreview.estimatedOutputPages >= 1)

        // Increasing zoom scale and line spacing should keep cached chunks and increase estimated pages
        val zoomedPreview = engine.generateLivePreview(
            srcBitmap = srcBitmap,
            srcPageIndex = 0,
            settings = ReflowSettings(
                columnMode = ReflowColumnMode.AUTO,
                zoomScale = 2.1f,
                contrastBoost = 1.5f,
                lineSpacingPx = 40,
                readerTheme = ReflowReaderTheme.NIGHT
            )
        )

        assertNotNull(zoomedPreview.previewBitmap)
        assertEquals(basePreview.wordChunkCount, zoomedPreview.wordChunkCount)
        assertTrue(
            "Expected higher scale + line gap to produce >= estimated pages",
            zoomedPreview.estimatedOutputPages >= basePreview.estimatedOutputPages
        )
        // Verify Night Slate background color is applied to preview canvas corner
        assertEquals(
            ReflowReaderTheme.NIGHT.bgArgb,
            zoomedPreview.previewBitmap!!.getPixel(2, 2)
        )

        // Switching to SINGLE_COLUMN should bypass gutter splitting
        val singleColPreview = engine.generateLivePreview(
            srcBitmap = srcBitmap,
            srcPageIndex = 0,
            settings = ReflowSettings(
                columnMode = ReflowColumnMode.SINGLE_COLUMN,
                zoomScale = 1.2f,
                readerTheme = ReflowReaderTheme.SEPIA
            )
        )
        assertEquals(1, singleColPreview.detectedColumns)
        assertNull(singleColPreview.columnSplitNormX)
        assertEquals(
            ReflowReaderTheme.SEPIA.bgArgb,
            singleColPreview.previewBitmap!!.getPixel(2, 2)
        )
    }

    @Test
    fun `reader display color filter returns null for neutral paper and active filter for themes or contrast`() {
        assertNull(buildReaderColorFilter(ReflowReaderTheme.PAPER, 1.0f))
        assertNotNull(buildReaderColorFilter(ReflowReaderTheme.PAPER, 1.4f))
        assertNotNull(buildReaderColorFilter(ReflowReaderTheme.SEPIA, 1.0f))
        assertNotNull(buildReaderColorFilter(ReflowReaderTheme.EINK, 1.0f))
        assertNotNull(buildReaderColorFilter(ReflowReaderTheme.NIGHT, 1.0f))
    }
}
