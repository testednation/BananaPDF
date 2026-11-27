package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ReflowBookExportEngine
import com.example.model.ReflowParagraphKind
import com.example.model.ReflowReaderFont
import com.example.model.ReflowReaderPreferences
import com.example.model.ReflowReaderTheme
import com.example.model.ReflowTextAlign
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReflowBookExportTest {

    private lateinit var context: Context
    private lateinit var engine: ReflowBookExportEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        engine = ReflowBookExportEngine(context)
    }

    @Test
    fun reflowRawPageText_rejoinsHyphens_preservesStructure_andStripsRunningHeaders() {
        val page1 = """
            Banana PDF Reader Guide
            CHAPTER 1: INTRODUCTION
            This is a carefully re-
            flowed paragraph that wraps
            across multiple hard lines.

            - First bullet point
            - Second bullet point
            1
        """.trimIndent()
        val page2 = """
            Banana PDF Reader Guide
            CHAPTER 2: TYPOGRAPHY
            Reading long documents on phones becomes comfort-
            able with generous spacing.
            2
        """.trimIndent()
        val page3 = """
            Banana PDF Reader Guide
            CHAPTER 3: EXPORT
            Export clean plain text or EPUB books.
            3
        """.trimIndent()

        val repeatedEdges = ReflowBookExportEngine.detectRepeatedHeaderFooterLines(
            listOf(page1, page2, page3)
        )
        assertTrue(repeatedEdges.contains("Banana PDF Reader Guide"))

        val paragraphs = ReflowBookExportEngine.reflowRawPageText(
            rawText = page1,
            repeatedHeaderFooterPatterns = repeatedEdges,
            stripStandalonePageNumbers = true
        )

        assertEquals(4, paragraphs.size)
        assertEquals(ReflowParagraphKind.HEADING, paragraphs[0].kind)
        assertEquals("CHAPTER 1: INTRODUCTION", paragraphs[0].text)

        assertEquals(ReflowParagraphKind.BODY, paragraphs[1].kind)
        assertEquals(
            "This is a carefully reflowed paragraph that wraps across multiple hard lines.",
            paragraphs[1].text
        )

        assertEquals(ReflowParagraphKind.LIST_ITEM, paragraphs[2].kind)
        assertEquals("- First bullet point", paragraphs[2].text)
        assertEquals(ReflowParagraphKind.LIST_ITEM, paragraphs[3].kind)
        assertEquals("- Second bullet point", paragraphs[3].text)
    }

    @Test
    fun extractReflowBook_buildsTxt_andWritesValidEpub3Archive() = runBlocking<Unit> {
        val pdfFile = File(context.cacheDir, "reflow_book_test.pdf")
        createTwoPageSamplePdf(pdfFile)

        val bookResult = engine.extractReflowBook(
            pdfFile = pdfFile,
            fallbackTitle = "Sample & Guide <v1>",
            pageIndices = listOf(0, 1),
            stripRunningHeaders = true,
            allowOcrFallback = false
        )
        assertTrue("Extraction should succeed: ${bookResult.exceptionOrNull()}", bookResult.isSuccess)
        val book = bookResult.getOrThrow()

        assertEquals("Field Notes & Manual <2026>", book.title)
        assertEquals("Banana Team", book.author)
        assertEquals(2, book.chapters.size)
        assertTrue("Book should contain extracted words", book.totalWords >= 12)
        assertTrue("Estimated reading minutes should be >= 1", book.estimatedMinutes >= 1)

        // Verify TXT conversion
        val txt = engine.buildPlainText(book, includePageHeaders = true)
        assertTrue(txt.contains("Field Notes & Manual <2026>"))
        assertTrue(txt.contains("--- Page 1 ---"))
        assertTrue(txt.contains("--- Page 2 ---"))
        assertTrue(txt.contains("reflowed"))
        assertTrue(txt.contains("A & B < C"))

        // Verify EPUB 3 export
        val epubFile = File(context.cacheDir, "reflow_book_test.epub")
        if (epubFile.exists()) epubFile.delete()
        val prefs = ReflowReaderPreferences(
            font = ReflowReaderFont.ATKINSON,
            fontSizeSp = 20f,
            lineHeightMultiplier = 1.75f,
            textAlign = ReflowTextAlign.JUSTIFY,
            includePageHeadersInExport = true
        )

        val writeResult = engine.writeEpubFile(
            book = book,
            readerPrefs = prefs,
            readerTheme = ReflowReaderTheme.SEPIA,
            outputFile = epubFile
        )
        assertTrue("EPUB write should succeed: ${writeResult.exceptionOrNull()}", writeResult.isSuccess)
        assertTrue(epubFile.exists() && epubFile.length() > 400L)

        // 1. Verify first entry is uncompressed STORED `mimetype` per EPUB spec
        ZipInputStream(epubFile.inputStream()).use { zis ->
            val firstEntry = zis.nextEntry
            assertEquals("mimetype", firstEntry?.name)
            assertEquals(ZipEntry.STORED, firstEntry?.method)
            val mimeContent = zis.readBytes().toString(StandardCharsets.US_ASCII)
            assertEquals("application/epub+zip", mimeContent)
        }

        // 2. Verify required EPUB package files, CSS styling, and XML escaping
        ZipFile(epubFile).use { zip ->
            val names = zip.entries().toList().map { it.name }.toSet()
            assertTrue(names.contains("META-INF/container.xml"))
            assertTrue(names.contains("OEBPS/content.opf"))
            assertTrue(names.contains("OEBPS/nav.xhtml"))
            assertTrue(names.contains("OEBPS/toc.ncx"))
            assertTrue(names.contains("OEBPS/styles/reader.css"))
            assertTrue(names.contains("OEBPS/chapter_001.xhtml"))
            assertTrue(names.contains("OEBPS/chapter_002.xhtml"))

            val css = zip.getInputStream(zip.getEntry("OEBPS/styles/reader.css")).bufferedReader().readText()
            assertTrue(css.contains("'Atkinson Hyperlegible'"))
            assertTrue(css.contains("#F4ECD8"))
            assertTrue(css.contains("line-height: 1.75"))
            assertTrue(css.contains("text-align: justify"))

            val opf = zip.getInputStream(zip.getEntry("OEBPS/content.opf")).bufferedReader().readText()
            assertTrue(opf.contains("Field Notes &amp; Manual &lt;2026&gt;"))
            assertTrue(opf.contains("Banana Team"))
            assertTrue(opf.contains("chapter_001.xhtml"))
            assertTrue(opf.contains("chapter_002.xhtml"))

            val ch2 = zip.getInputStream(zip.getEntry("OEBPS/chapter_002.xhtml")).bufferedReader().readText()
            assertTrue(ch2.contains("A &amp; B &lt; C"))
            assertFalse("Raw unescaped ampersand must not appear", ch2.contains("A & B"))
        }

        pdfFile.delete()
        epubFile.delete()
    }

    private fun createTwoPageSamplePdf(target: File) {
        PDDocument().use { doc ->
            doc.documentInformation.title = "Field Notes & Manual <2026>"
            doc.documentInformation.author = "Banana Team"

            val page1 = PDPage(PDRectangle.LETTER)
            doc.addPage(page1)
            PDPageContentStream(doc, page1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("CHAPTER 1: OVERVIEW")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(72f, 670f)
                cs.showText("Books can be effortlessly re-")
                cs.newLineAtOffset(0f, -16f)
                cs.showText("flowed into readable paragraphs.")
                cs.endText()
            }

            val page2 = PDPage(PDRectangle.LETTER)
            doc.addPage(page2)
            PDPageContentStream(doc, page2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("CHAPTER 2: DETAILS")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(72f, 670f)
                cs.showText("Verify XML escaping for A & B < C safely.")
                cs.endText()
            }

            doc.save(target)
        }
    }
}
