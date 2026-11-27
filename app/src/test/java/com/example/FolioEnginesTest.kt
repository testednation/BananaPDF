package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BookmarkRepository
import com.example.engine.FormFieldDetectorEngine
import com.example.engine.K2PdfReflowEngine
import com.example.engine.OcrEngine
import com.example.engine.PdfDocumentEngine
import com.example.engine.ResourceExtractorEngine
import com.example.engine.XfaEngine
import com.example.model.AnnotationToolType
import com.example.model.DetectedFieldKind
import com.example.model.DetectedFieldSource
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.OcrBlockResult
import com.example.model.OcrPageResult
import com.example.model.OcrWordToken
import com.example.model.PdfAnnotationItem
import com.example.model.ReflowColumnMode
import com.example.model.ReflowSettings
import com.example.model.XfaPresence
import com.example.ui.components.PdfBoxPageController
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolioEnginesTest {

    @Test
    fun `sample pdf creates XFA, embedded fonts, images, and annotations and supports roundtrip edits`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfEngine = PdfDocumentEngine(context)
        val xfaEngine = XfaEngine()
        val resourceEngine = ResourceExtractorEngine(context)

        val doc = pdfEngine.createSampleWorkshopPdf()
        val pdfFile = File(doc.filePath)
        assertTrue(pdfFile.exists())
        assertEquals(3, doc.pageCount)
        assertEquals(XfaPresence.DYNAMIC_XFA, doc.xfaPresence)

        // 1. Verify XFA inspection + editing roundtrip
        val xfaBefore = xfaEngine.inspectXfa(pdfFile)
        assertTrue(xfaBefore.hasXfa)
        assertEquals(6, xfaBefore.fields.size)
        val updatedFields = xfaBefore.fields.map { f ->
            if (f.name == "reviewerEmail") f.copy(value = "qa@folioprint.org") else f
        }
        val xfaSaveResult = xfaEngine.applyFieldEdits(pdfFile, updatedFields)
        assertTrue(xfaSaveResult.isSuccess)
        val xfaAfter = xfaEngine.inspectXfa(pdfFile)
        val emailAfter = xfaAfter.fields.first { it.name == "reviewerEmail" }.value
        assertEquals("qa@folioprint.org", emailAfter)

        // 2. Verify Font & Image Extraction
        val resources = resourceEngine.extractAllResources(pdfFile, doc.id)
        assertTrue("Expected embedded fonts", resources.fonts.any { it.isEmbedded && it.cachedFilePath != null })
        assertTrue("Expected extracted images", resources.images.any { it.cachedFilePath != null })
        val firstExtractedFont = resources.fonts.first { it.cachedFilePath != null }
        assertTrue(File(firstExtractedFont.cachedFilePath!!).length() > 1024)

        // 3. Verify Annotation Save & Reload
        val newAnn = PdfAnnotationItem(
            id = "test_hl",
            pageIndex = 0,
            type = AnnotationToolType.HIGHLIGHT,
            boundsNorm = NormalizedRect(0.1f, 0.2f, 0.6f, 0.25f),
            colorArgb = 0x88FFE14D.toInt()
        )
        val inkAnn = PdfAnnotationItem(
            id = "test_ink",
            pageIndex = 0,
            type = AnnotationToolType.INK,
            boundsNorm = NormalizedRect(0.1f, 0.3f, 0.4f, 0.4f),
            strokesNorm = listOf(listOf(NormalizedPoint(0.1f, 0.3f), NormalizedPoint(0.4f, 0.4f))),
            colorArgb = 0xFF1E3A5F.toInt()
        )
        assertTrue(pdfEngine.saveAnnotationsToPdf(pdfFile, listOf(newAnn, inkAnn)).isSuccess)
        val reloadedAnns = pdfEngine.loadAnnotations(pdfFile)
        assertTrue("Expected >= 3 annotations after save", reloadedAnns.size >= 3)
    }

    @Test
    fun `k2pdfopt reflow engine detects two columns and generates reflowed pages`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reflowEngine = K2PdfReflowEngine(context)

        // Create synthetic 2-column page bitmap deterministically
        val w = 1200
        val h = 1600
        val pixels = IntArray(w * h) { Color.WHITE }
        fun fillRect(l: Int, t: Int, r: Int, b: Int) {
            for (y in t until b) {
                val off = y * w
                for (x in l until r) pixels[off + x] = Color.BLACK
            }
        }
        for (row in 0 until 12) {
            val y = 120 + row * 72
            // Left column words
            fillRect(80, y, 220, y + 32)
            fillRect(245, y, 420, y + 32)
            fillRect(445, y, 540, y + 32)
            // Right column words (gutter 540..660)
            fillRect(660, y, 810, y + 32)
            fillRect(835, y, 1020, y + 32)
            fillRect(1045, y, 1120, y + 32)
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }

        val outputs = reflowEngine.reflowPages(
            docId = "test_reflow",
            sourcePages = listOf(0 to bmp),
            settings = ReflowSettings(columnMode = ReflowColumnMode.AUTO, zoomScale = 1.5f)
        )
        bmp.recycle()

        assertTrue(outputs.isNotEmpty())
        assertEquals(2, outputs.first().detectedColumns)
        assertTrue(outputs.sumOf { it.wordChunkCount } >= 60)
        assertTrue(File(outputs.first().bitmapPath).exists())
    }

    @Test
    fun `pdfbox page controller opens pdf and navigates between pages`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfEngine = PdfDocumentEngine(context)
        val doc = pdfEngine.createSampleWorkshopPdf()
        val controller = PdfBoxPageController(context, File(doc.filePath))

        try {
            val count = controller.open()
            assertEquals(3, count)

            val (bmp0, meta0) = controller.renderPage(0, dpi = 96f)
            assertTrue(bmp0.width > 0 && bmp0.height > 0)
            assertEquals(0, meta0.pageIndex)

            val (bmp1, meta1) = controller.renderPage(1, dpi = 96f)
            assertTrue(bmp1.width > 0 && bmp1.height > 0)
            assertEquals(1, meta1.pageIndex)

            val ocrBmp = controller.renderPageForOcr(2, dpi = 120f)
            assertTrue(ocrBmp.width > 0 && ocrBmp.height > 0)
            ocrBmp.recycle()

            val thumb0 = controller.renderThumbnail(0)
            assertTrue(thumb0.width in 1 until bmp0.width)
            assertEquals(thumb0, controller.getCachedThumbnail(0))
        } finally {
            controller.close()
        }
    }

    @Test
    fun `extract pages parses ranges and saves selected pages as a new PDF`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfEngine = PdfDocumentEngine(context)
        val sourceDoc = pdfEngine.createSampleWorkshopPdf()
        val sourceFile = File(sourceDoc.filePath)

        val parsed = PdfDocumentEngine.parsePageRangeSpec("1, 3", totalPages = 3).getOrThrow()
        assertEquals(listOf(0, 2), parsed)
        assertEquals("1-3, 5", PdfDocumentEngine.formatPageRangeSpec(listOf(0, 1, 2, 4)))
        assertTrue(PdfDocumentEngine.parsePageRangeSpec("1-5", totalPages = 3).isFailure)

        val extractedDoc = pdfEngine.extractPagesToWorkspace(
            sourcePdf = sourceFile,
            pageIndices = parsed,
            outputTitle = "Workshop_Excerpt.pdf"
        ).getOrThrow()

        val extractedFile = File(extractedDoc.filePath)
        assertTrue(extractedFile.exists())
        assertEquals(2, extractedDoc.pageCount)
        val infos = pdfEngine.getPageInfos(extractedFile)
        assertEquals(2, infos.size)
    }

    @Test
    fun `bookmark repository saves, renames, reloads, and deletes named page bookmarks`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfEngine = PdfDocumentEngine(context)
        val bookmarkRepo = BookmarkRepository(context)
        val doc = pdfEngine.createSampleWorkshopPdf()
        val pdfFile = File(doc.filePath)

        val added = bookmarkRepo.addBookmark(
            pdfFile = pdfFile,
            pageIndex = 1,
            customName = "Two-Column Section",
            zoomScale = 1.75f,
            panX = 12f,
            panY = -24f
        )
        assertEquals(1, added.size)
        val saved = added.first()
        assertEquals(1, saved.pageIndex)
        assertEquals("Two-Column Section", saved.customName)
        assertEquals(1.75f, saved.zoomScale, 0.01f)

        val renamed = bookmarkRepo.renameBookmark(pdfFile, saved.id, "Reflow Benchmark")
        assertEquals("Reflow Benchmark", renamed.first().customName)

        val reloaded = bookmarkRepo.loadBookmarks(pdfFile)
        assertEquals(1, reloaded.size)
        assertEquals("Reflow Benchmark", reloaded.first().customName)

        val afterDelete = bookmarkRepo.deleteBookmark(pdfFile, saved.id)
        assertTrue(afterDelete.isEmpty())
    }

    @Test
    fun `ocr search matches single and multi-line phrases with tight bounding boxes`() {
        val page2Ocr = OcrPageResult(
            pageIndex = 2,
            fullText = "Inspector: Elena Vance\nSenior Archivist",
            blocks = listOf(
                OcrBlockResult(
                    text = "Inspector: Elena Vance\nSenior Archivist",
                    boundsNorm = NormalizedRect(0.1f, 0.2f, 0.8f, 0.3f),
                    lineCount = 2
                )
            ),
            durationMs = 45L,
            words = listOf(
                OcrWordToken("Inspector:", NormalizedRect(0.10f, 0.20f, 0.28f, 0.24f), lineIndex = 0),
                OcrWordToken("Elena", NormalizedRect(0.30f, 0.20f, 0.42f, 0.24f), lineIndex = 0),
                OcrWordToken("Vance", NormalizedRect(0.44f, 0.20f, 0.56f, 0.24f), lineIndex = 0),
                OcrWordToken("Senior", NormalizedRect(0.10f, 0.26f, 0.22f, 0.30f), lineIndex = 1),
                OcrWordToken("Archivist", NormalizedRect(0.24f, 0.26f, 0.42f, 0.30f), lineIndex = 1)
            )
        )

        val sameLineMatches = OcrEngine.searchInOcrResults("elena vance", mapOf(2 to page2Ocr))
        assertEquals(1, sameLineMatches.size)
        assertEquals(2, sameLineMatches.first().pageIndex)
        assertEquals(1, sameLineMatches.first().highlightRects.size)
        val merged = sameLineMatches.first().highlightRects.first()
        assertEquals(0.30f, merged.left, 0.001f)
        assertEquals(0.56f, merged.right, 0.001f)

        val crossLineMatches = OcrEngine.searchInOcrResults("vance senior", mapOf(2 to page2Ocr))
        assertEquals(1, crossLineMatches.size)
        assertEquals(2, crossLineMatches.first().highlightRects.size)
    }

    @Test
    fun `form field detector extracts OCR fields, visual lines, and embeds AcroForm roundtrip`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfEngine = PdfDocumentEngine(context)
        val detector = FormFieldDetectorEngine()

        // 1. Test pure OCR + visual line form field detection
        val ocrPage = OcrPageResult(
            pageIndex = 0,
            fullText = "Date: November 25, 2026\nEmail: elena@archival.org\n[ ] Approved for release\nSignature _________",
            blocks = emptyList(),
            durationMs = 30L,
            words = listOf(
                OcrWordToken("Date:", NormalizedRect(0.08f, 0.14f, 0.17f, 0.18f), lineIndex = 0),
                OcrWordToken("November", NormalizedRect(0.19f, 0.14f, 0.33f, 0.18f), lineIndex = 0),
                OcrWordToken("25,", NormalizedRect(0.35f, 0.14f, 0.40f, 0.18f), lineIndex = 0),
                OcrWordToken("2026", NormalizedRect(0.42f, 0.14f, 0.50f, 0.18f), lineIndex = 0),
                OcrWordToken("Email:", NormalizedRect(0.08f, 0.22f, 0.18f, 0.26f), lineIndex = 1),
                OcrWordToken("elena@archival.org", NormalizedRect(0.20f, 0.22f, 0.48f, 0.26f), lineIndex = 1),
                OcrWordToken("[]", NormalizedRect(0.08f, 0.30f, 0.11f, 0.34f), lineIndex = 2),
                OcrWordToken("Approved", NormalizedRect(0.13f, 0.30f, 0.27f, 0.34f), lineIndex = 2),
                OcrWordToken("for", NormalizedRect(0.29f, 0.30f, 0.34f, 0.34f), lineIndex = 2),
                OcrWordToken("release", NormalizedRect(0.36f, 0.30f, 0.48f, 0.34f), lineIndex = 2),
                OcrWordToken("Signature", NormalizedRect(0.08f, 0.40f, 0.22f, 0.44f), lineIndex = 3),
                OcrWordToken("_________", NormalizedRect(0.24f, 0.40f, 0.56f, 0.44f), lineIndex = 3)
            )
        )

        val detected = FormFieldDetectorEngine.detectFieldsFromOcrAndGeometry(
            pageIndex = 0,
            ocrResult = ocrPage
        )
        assertEquals(4, detected.size)
        assertEquals(DetectedFieldKind.DATE, detected[0].kind)
        assertEquals("November 25, 2026", detected[0].value)
        assertEquals(DetectedFieldKind.EMAIL, detected[1].kind)
        assertEquals("elena@archival.org", detected[1].value)
        assertEquals(DetectedFieldKind.CHECKBOX, detected[2].kind)
        assertEquals(DetectedFieldKind.SIGNATURE, detected[3].kind)

        // 2. Test bitmap horizontal fill line detector (write pixels directly for Robolectric)
        val w = 480
        val h = 640
        val pixels = IntArray(w * h) { Color.WHITE }
        for (yy in 220..221) {
            val rowOff = yy * w
            for (xx in 100..340) pixels[rowOff + xx] = Color.BLACK
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
        val lines = FormFieldDetectorEngine.detectHorizontalFillLines(bmp)
        bmp.recycle()
        assertTrue("Expected at least 1 detected horizontal fill line", lines.isNotEmpty())

        // 3. Test embedding detected fields as real PDF AcroForm widgets and reloading them
        val blankDoc = pdfEngine.createBlankPdf("Form_Roundtrip_Test.pdf")
        val pdfFile = File(blankDoc.filePath)
        val filled = detected.map { f ->
            when (f.kind) {
                DetectedFieldKind.CHECKBOX -> f.copy(isChecked = true, value = "1")
                DetectedFieldKind.SIGNATURE -> f.copy(value = "E. Vance")
                else -> f
            }
        }
        val embedResult = detector.embedDetectedFormFieldsIntoPdf(pdfFile, filled, stampVisualValues = true)
        assertTrue("Expected AcroForm embed success: ${embedResult.exceptionOrNull()}", embedResult.isSuccess)
        assertEquals(4, embedResult.getOrThrow())

        val reloadedAcro = detector.extractAcroFormFieldsForPage(pdfFile, 0)
        assertEquals(4, reloadedAcro.size)
        assertTrue(reloadedAcro.all { it.source == DetectedFieldSource.ACROFORM })
        assertTrue(reloadedAcro.any { it.kind == DetectedFieldKind.CHECKBOX && it.isChecked })
        assertTrue(reloadedAcro.any { it.value == "E. Vance" })
    }

    @Test
    fun `freehand and block highlights persist coordinates in PDF metadata`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfEngine = PdfDocumentEngine(context)
        val blankDoc = pdfEngine.createBlankPdf("Highlight_Metadata_Test.pdf")
        val pdfFile = File(blankDoc.filePath)

        val blockHl = PdfAnnotationItem(
            id = "hl_block_1",
            pageIndex = 0,
            type = AnnotationToolType.HIGHLIGHT,
            boundsNorm = NormalizedRect(0.12f, 0.20f, 0.65f, 0.25f),
            colorArgb = 0x88FFE14D.toInt(),
            textContent = "Key block clause"
        )
        val freehandHl = PdfAnnotationItem(
            id = "hl_free_1",
            pageIndex = 0,
            type = AnnotationToolType.FREEHAND_HIGHLIGHT,
            boundsNorm = NormalizedRect(0.15f, 0.35f, 0.55f, 0.42f),
            strokesNorm = listOf(
                listOf(NormalizedPoint(0.15f, 0.38f), NormalizedPoint(0.35f, 0.39f), NormalizedPoint(0.55f, 0.38f))
            ),
            colorArgb = 0x887EE8C5.toInt(),
            strokeWidthPt = 18f,
            textContent = "Freehand note"
        )

        val saveRes = pdfEngine.saveAnnotationsToPdf(pdfFile, listOf(blockHl, freehandHl))
        assertTrue("Highlight save failed: ${saveRes.exceptionOrNull()}", saveRes.isSuccess)

        val metadata = pdfEngine.loadHighlightMetadata(pdfFile)
        assertEquals(2, metadata.size)
        assertTrue(metadata.any { it.id == "hl_block_1" && it.mode.equals("block", ignoreCase = true) && it.pdfRectPt.size == 4 })
        assertTrue(metadata.any { it.id == "hl_free_1" && it.mode.equals("freehand", ignoreCase = true) && it.strokesNorm.isNotEmpty() })
    }
}
