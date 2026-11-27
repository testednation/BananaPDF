package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BatchOcrEngine
import com.example.engine.OcrEngine
import com.example.engine.PdfDocumentEngine
import com.example.model.BatchOcrItemStatus
import com.example.model.BatchOcrOptions
import com.example.model.BatchOcrPdfSaveMode
import com.example.model.BatchOcrQuality
import com.example.model.NormalizedRect
import com.example.model.OcrBlockResult
import com.example.model.OcrPageResult
import com.example.model.WorkspaceDocument
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatchOcrEngineTest {

    private lateinit var context: Context
    private lateinit var pdfEngine: PdfDocumentEngine
    private lateinit var ocrEngine: OcrEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        pdfEngine = PdfDocumentEngine(context)
        ocrEngine = OcrEngine()
    }

    @Test
    fun processBatch_processesMultiplePdfs_embedsSearchableLayers_andExportsZipAndTxt() = runBlocking<Unit> {
        val docA = createBlankMultiPageDoc("invoice_alpha.pdf", pageCount = 2)
        val docB = createBlankMultiPageDoc("receipt_beta.pdf", pageCount = 1)

        var callCounter = 0
        val engine = BatchOcrEngine(
            context = context,
            pdfEngine = pdfEngine,
            ocrEngine = ocrEngine,
            pageOcrRunner = { pageIndex, _ ->
                callCounter++
                val text = "Batch OCR Token $callCounter on page ${pageIndex + 1}"
                OcrPageResult(
                    pageIndex = pageIndex,
                    fullText = text,
                    blocks = listOf(
                        OcrBlockResult(
                            text = text,
                            boundsNorm = NormalizedRect(0.1f, 0.1f, 0.8f, 0.2f),
                            lineCount = 1
                        )
                    ),
                    durationMs = 15L
                )
            }
        )

        val options = BatchOcrOptions(
            embedSearchableLayer = true,
            saveMode = BatchOcrPdfSaveMode.SAVE_SEARCHABLE_COPY,
            quality = BatchOcrQuality.FAST
        )

        val observedUpdates = mutableListOf<Int>()
        val results = engine.processBatch(
            documents = listOf(docA, docB),
            options = options
        ) { items, _ ->
            observedUpdates += items.count { it.status == BatchOcrItemStatus.COMPLETED }
        }

        assertEquals(2, results.size)
        assertTrue(results.all { it.status == BatchOcrItemStatus.COMPLETED })
        assertEquals(3, callCounter)
        assertTrue("Progress callbacks should observe completion increments", observedUpdates.last() == 2)

        // Verify SAVE_SEARCHABLE_COPY created separate searchable PDFs with embedded text
        for (item in results) {
            val outDoc = item.outputDocument
            assertNotNull(outDoc)
            assertNotEquals(item.doc.filePath, outDoc!!.filePath)
            assertTrue(outDoc.displayName.endsWith("_ocr.pdf"))
            assertTrue(item.embeddedLines > 0)
            assertTrue(item.totalWords >= 6)

            val extractedEmbedded = PDDocument.load(File(outDoc.filePath)).use { pd ->
                PDFTextStripper().getText(pd)
            }
            assertTrue(
                "Embedded searchable layer should contain recognized token",
                extractedEmbedded.contains("Batch OCR Token")
            )
        }

        // Verify combined TXT report
        val combinedTxt = engine.buildCombinedBatchText(results)
        assertTrue(combinedTxt.contains("BANANA PDF"))
        assertTrue(combinedTxt.contains("invoice_alpha.pdf"))
        assertTrue(combinedTxt.contains("receipt_beta.pdf"))
        assertTrue(combinedTxt.contains("Batch OCR Token 1"))
        assertTrue(combinedTxt.contains("Batch OCR Token 3"))

        // Verify ZIP bundle export contains summary + per-file TXT + searchable PDFs
        val zipBytes = ByteArrayOutputStream()
        val filesWritten = engine.writeBatchZipToStream(results, zipBytes)
        assertEquals(5, filesWritten) // 1 summary + 2 txt + 2 pdf

        val entryNames = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames += entry.name
                entry = zis.nextEntry
            }
        }
        assertTrue(entryNames.contains("batch_ocr_summary.txt"))
        assertTrue(entryNames.any { it.startsWith("text/") && it.endsWith(".txt") })
        assertTrue(entryNames.count { it.startsWith("searchable_pdfs/") && it.endsWith(".pdf") } == 2)
    }

    @Test
    fun processBatch_isolatesPerDocumentFailure_andContinuesBatch() = runBlocking<Unit> {
        val validDoc = createBlankMultiPageDoc("valid_doc.pdf", pageCount = 1)
        val missingDoc = WorkspaceDocument(
            id = "missing_1",
            displayName = "missing_file.pdf",
            filePath = File(context.cacheDir, "does_not_exist_12345.pdf").absolutePath,
            pageCount = 1,
            fileSizeBytes = 0L,
            lastModifiedMillis = 0L
        )

        val engine = BatchOcrEngine(
            context = context,
            pdfEngine = pdfEngine,
            ocrEngine = ocrEngine,
            pageOcrRunner = { pageIndex, _ ->
                OcrPageResult(
                    pageIndex = pageIndex,
                    fullText = "Recovered text",
                    blocks = listOf(
                        OcrBlockResult("Recovered text", NormalizedRect(0.1f, 0.1f, 0.6f, 0.2f), 1)
                    ),
                    durationMs = 10L
                )
            }
        )

        val results = engine.processBatch(
            documents = listOf(missingDoc, validDoc),
            options = BatchOcrOptions(embedSearchableLayer = false, quality = BatchOcrQuality.FAST)
        ) { _, _ -> }

        assertEquals(BatchOcrItemStatus.FAILED, results[0].status)
        assertNotNull(results[0].errorMessage)
        assertEquals(BatchOcrItemStatus.COMPLETED, results[1].status)
        assertEquals(2, results[1].totalWords)
    }

    @Test
    fun processBatch_handlesCooperativeCancellationCleanly() = runBlocking<Unit> {
        val doc1 = createBlankMultiPageDoc("cancel_one.pdf", pageCount = 1)
        val doc2 = createBlankMultiPageDoc("cancel_two.pdf", pageCount = 1)

        var lastSnapshot = emptyList<com.example.model.BatchOcrDocumentItem>()
        var cancelledFlag = false

        val job = launch {
            val engine = BatchOcrEngine(
                context = context,
                pdfEngine = pdfEngine,
                ocrEngine = ocrEngine,
                pageOcrRunner = { pageIndex, _ ->
                    if (lastSnapshot.any { it.status == BatchOcrItemStatus.COMPLETED }) {
                        cancel("User cancelled batch")
                    }
                    OcrPageResult(
                        pageIndex = pageIndex,
                        fullText = "Scanned page",
                        blocks = listOf(
                            OcrBlockResult("Scanned page", NormalizedRect(0.1f, 0.1f, 0.5f, 0.2f), 1)
                        ),
                        durationMs = 8L
                    )
                }
            )
            try {
                engine.processBatch(
                    documents = listOf(doc1, doc2),
                    options = BatchOcrOptions(embedSearchableLayer = false, quality = BatchOcrQuality.FAST)
                ) { items, _ ->
                    lastSnapshot = items
                }
            } catch (_: CancellationException) {
                cancelledFlag = true
            }
        }
        job.join()

        assertTrue("Batch job should catch CancellationException", cancelledFlag)
        assertEquals(BatchOcrItemStatus.COMPLETED, lastSnapshot[0].status)
        assertEquals(BatchOcrItemStatus.CANCELLED, lastSnapshot[1].status)
    }

    private suspend fun createBlankMultiPageDoc(name: String, pageCount: Int): WorkspaceDocument {
        val id = "test_${System.nanoTime()}"
        val file = File(pdfEngine.workspaceDir, "${id}_$name")
        PDDocument().use { pd ->
            repeat(pageCount) {
                pd.addPage(PDPage(PDRectangle.LETTER))
            }
            pd.save(file)
        }
        return pdfEngine.inspectDocumentSummary(id = id, displayName = name, file = file, isSample = false)
    }
}
