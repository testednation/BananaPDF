package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PdfDocumentEngine
import com.example.model.PdfPageOrganizeEntry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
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
class PageOrganizerTest {

    private fun createLabeledFourPagePdf(context: Context, name: String): File {
        PDFBoxResourceLoader.init(context.applicationContext)
        val outFile = File(context.cacheDir, name)
        val labels = listOf("Page Alpha", "Page Beta", "Page Gamma", "Page Delta")
        PDDocument().use { doc ->
            labels.forEach { label ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText(label)
                    cs.endText()
                }
            }
            doc.save(outFile)
        }
        return outFile
    }

    private fun extractPageTexts(pdfFile: File): List<String> {
        return PDDocument.load(pdfFile).use { doc ->
            val stripper = PDFTextStripper()
            (1..doc.numberOfPages).map { pageNum ->
                stripper.startPage = pageNum
                stripper.endPage = pageNum
                stripper.getText(doc).trim()
            }
        }
    }

    @Test
    fun `reorder pages persists new page order`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfDocumentEngine(context)
        val pdfFile = createLabeledFourPagePdf(context, "organizer_reorder.pdf")

        val entries = listOf(
            PdfPageOrganizeEntry(sourcePageIndex = 3),
            PdfPageOrganizeEntry(sourcePageIndex = 1),
            PdfPageOrganizeEntry(sourcePageIndex = 0),
            PdfPageOrganizeEntry(sourcePageIndex = 2)
        )

        val result = engine.applyPageOrganization(pdfFile, entries)
        assertTrue("Expected reorder success: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(4, result.getOrThrow())

        val texts = extractPageTexts(pdfFile)
        assertEquals(
            listOf("Page Delta", "Page Beta", "Page Alpha", "Page Gamma"),
            texts
        )
    }

    @Test
    fun `rotate pages applies positive and negative rotation deltas accurately`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfDocumentEngine(context)
        val pdfFile = createLabeledFourPagePdf(context, "organizer_rotate.pdf")

        val entries = listOf(
            PdfPageOrganizeEntry(sourcePageIndex = 0, rotationDeltaDegrees = 90),
            PdfPageOrganizeEntry(sourcePageIndex = 1, rotationDeltaDegrees = -90),
            PdfPageOrganizeEntry(sourcePageIndex = 2, rotationDeltaDegrees = 180),
            PdfPageOrganizeEntry(sourcePageIndex = 3, rotationDeltaDegrees = 0)
        )

        val result = engine.applyPageOrganization(pdfFile, entries)
        assertTrue("Expected rotate success: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(4, result.getOrThrow())

        val rotations = PDDocument.load(pdfFile).use { doc ->
            (0 until doc.numberOfPages).map { doc.getPage(it).rotation }
        }
        assertEquals(listOf(90, 270, 180, 0), rotations)
    }

    @Test
    fun `combined delete reorder and rotate updates pdf and renders cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfDocumentEngine(context)
        val pdfFile = createLabeledFourPagePdf(context, "organizer_combined.pdf")

        val entries = listOf(
            PdfPageOrganizeEntry(sourcePageIndex = 2, rotationDeltaDegrees = 90),
            PdfPageOrganizeEntry(sourcePageIndex = 0, rotationDeltaDegrees = 180)
        )

        val result = engine.applyPageOrganization(pdfFile, entries)
        assertTrue("Expected combined organize success: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(2, result.getOrThrow())

        val texts = extractPageTexts(pdfFile).map { it.replace("\r", "").replace("\n", "") }
        assertEquals(listOf("Page Gamma", "Page Alpha"), texts)

        PDDocument.load(pdfFile).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals(90, doc.getPage(0).rotation)
            assertEquals(180, doc.getPage(1).rotation)

            val renderer = PDFRenderer(doc)
            val bmp0 = renderer.renderImageWithDPI(0, 72f)
            val bmp1 = renderer.renderImageWithDPI(1, 72f)
            assertTrue("Rotated page 0 should render landscape", bmp0.width > bmp0.height)
            assertTrue("Rotated page 1 should render portrait", bmp1.height > bmp1.width)
            bmp0.recycle()
            bmp1.recycle()
        }
    }

    @Test
    fun `empty page selection fails safely without corrupting original document`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PdfDocumentEngine(context)
        val pdfFile = createLabeledFourPagePdf(context, "organizer_empty_guard.pdf")

        val result = engine.applyPageOrganization(pdfFile, emptyList())
        assertTrue("Expected failure when deleting all pages", result.isFailure)

        val texts = extractPageTexts(pdfFile)
        assertEquals(4, texts.size)
        assertEquals("Page Alpha", texts.first())
    }
}
