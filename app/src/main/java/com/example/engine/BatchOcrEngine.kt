package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import com.example.model.BatchOcrDocumentItem
import com.example.model.BatchOcrItemStatus
import com.example.model.BatchOcrOptions
import com.example.model.BatchOcrPdfSaveMode
import com.example.model.OcrPageResult
import com.example.model.WorkspaceDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Coordinates multi-document on-device OCR using the existing ML Kit [OcrEngine],
 * [PdfDocumentEngine] rendering, searchable PDF text layer embedding, and batch export
 * (combined .txt transcript or .zip bundle containing searchable PDFs + .txt files).
 */
class BatchOcrEngine(
    private val context: Context,
    private val pdfEngine: PdfDocumentEngine,
    private val ocrEngine: OcrEngine,
    private val pageOcrRunner: suspend (pageIndex: Int, bitmap: Bitmap) -> OcrPageResult = { pageIdx, bmp ->
        ocrEngine.recognizePage(pageIdx, bmp)
    }
) {

    /**
     * Runs ML Kit OCR across every page of a single [doc] and optionally embeds an invisible
     * searchable PDF text layer (either into a new `*_ocr.pdf` workspace copy or in-place).
     */
    suspend fun processSingleDocument(
        doc: WorkspaceDocument,
        options: BatchOcrOptions,
        onItemProgress: (BatchOcrDocumentItem) -> Unit
    ): BatchOcrDocumentItem = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val sourceFile = File(doc.filePath)
        if (!sourceFile.exists()) {
            return@withContext BatchOcrDocumentItem(
                doc = doc,
                status = BatchOcrItemStatus.FAILED,
                errorMessage = "Source PDF file is missing."
            ).also(onItemProgress)
        }

        if (doc.isPasswordProtected && !doc.isUnlockedInSession && !PdfPasswordSession.hasPassword(sourceFile)) {
            return@withContext BatchOcrDocumentItem(
                doc = doc,
                status = BatchOcrItemStatus.FAILED,
                errorMessage = "PDF is password-locked. Unlock it in Library first."
            ).also(onItemProgress)
        }

        val pageCount = runCatching {
            PdfPasswordSession.loadDocument(sourceFile).use { it.numberOfPages }
        }.getOrElse { err ->
            return@withContext BatchOcrDocumentItem(
                doc = doc,
                status = BatchOcrItemStatus.FAILED,
                errorMessage = err.message ?: "Unable to read PDF document."
            ).also(onItemProgress)
        }

        if (pageCount <= 0) {
            return@withContext BatchOcrDocumentItem(
                doc = doc,
                status = BatchOcrItemStatus.FAILED,
                errorMessage = "PDF contains no pages."
            ).also(onItemProgress)
        }

        var workingItem = BatchOcrDocumentItem(
            doc = doc,
            status = BatchOcrItemStatus.SCANNING,
            currentPage = 0,
            totalPages = pageCount
        )
        onItemProgress(workingItem)

        val pageResults = linkedMapOf<Int, OcrPageResult>()
        try {
            for (pageIndex in 0 until pageCount) {
                currentCoroutineContext().ensureActive()

                val renderedBitmap = pdfEngine.renderPageBitmap(
                    pdfFile = sourceFile,
                    pageIndex = pageIndex,
                    targetWidthPx = options.quality.targetWidthPx
                )
                val ocrResult = try {
                    pageOcrRunner(pageIndex, renderedBitmap)
                } finally {
                    if (!renderedBitmap.isRecycled) renderedBitmap.recycle()
                }

                pageResults[pageIndex] = ocrResult

                val runningBlocks = pageResults.values.sumOf { it.blocks.size }
                val runningWords = pageResults.values.sumOf { countWords(it.fullText) }
                workingItem = workingItem.copy(
                    status = BatchOcrItemStatus.SCANNING,
                    currentPage = pageIndex + 1,
                    pageResults = pageResults.toMap(),
                    totalBlocks = runningBlocks,
                    totalWords = runningWords,
                    durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                )
                onItemProgress(workingItem)
            }

            currentCoroutineContext().ensureActive()

            var embeddedLines = 0
            var outputDoc: WorkspaceDocument? = doc
            if (options.embedSearchableLayer) {
                workingItem = workingItem.copy(status = BatchOcrItemStatus.EMBEDDING)
                onItemProgress(workingItem)

                val targetFile: File
                val targetId: String
                val targetDisplayName: String

                if (options.saveMode == BatchOcrPdfSaveMode.SAVE_SEARCHABLE_COPY) {
                    val base = doc.displayName.removeSuffix(".pdf").ifBlank { "Document" }
                    targetDisplayName = "${base}_ocr.pdf"
                    val safeName = targetDisplayName.replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                    targetId = UUID.randomUUID().toString().take(8)
                    targetFile = File(pdfEngine.workspaceDir, "${targetId}_$safeName")
                    sourceFile.copyTo(targetFile, overwrite = true)
                    PdfPasswordSession.getPassword(sourceFile)?.let { pwd ->
                        PdfPasswordSession.setPassword(targetFile, pwd)
                    }
                } else {
                    targetFile = sourceFile
                    targetId = doc.id
                    targetDisplayName = doc.displayName
                }

                embeddedLines = ocrEngine.embedSearchableTextLayer(targetFile, pageResults)
                    .getOrThrow()

                outputDoc = pdfEngine.inspectDocumentSummary(
                    id = targetId,
                    displayName = targetDisplayName,
                    file = targetFile,
                    isSample = doc.isSample && options.saveMode == BatchOcrPdfSaveMode.UPDATE_IN_PLACE
                )
            }

            val fullDocText = formatDocumentOcrText(doc.displayName, pageResults)
            val totalBlocks = pageResults.values.sumOf { it.blocks.size }
            val totalWords = pageResults.values.sumOf { countWords(it.fullText) }

            workingItem.copy(
                status = BatchOcrItemStatus.COMPLETED,
                currentPage = pageCount,
                totalPages = pageCount,
                pageResults = pageResults.toMap(),
                extractedText = fullDocText,
                totalBlocks = totalBlocks,
                totalWords = totalWords,
                embeddedLines = embeddedLines,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                outputDocument = outputDoc,
                errorMessage = null
            ).also(onItemProgress)
        } catch (cancelled: CancellationException) {
            val cancelledItem = workingItem.copy(
                status = BatchOcrItemStatus.CANCELLED,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                errorMessage = "Cancelled by user."
            )
            onItemProgress(cancelledItem)
            throw cancelled
        } catch (err: Throwable) {
            workingItem.copy(
                status = BatchOcrItemStatus.FAILED,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                errorMessage = err.message ?: "OCR processing failed."
            ).also(onItemProgress)
        }
    }

    /**
     * Runs Batch OCR sequentially across [documents], updating progress per page and per document.
     * Failures on one PDF do not stop subsequent PDFs; coroutine cancellation stops cleanly.
     */
    suspend fun processBatch(
        documents: List<WorkspaceDocument>,
        options: BatchOcrOptions,
        onStateUpdate: (items: List<BatchOcrDocumentItem>, activeDocId: String?) -> Unit
    ): List<BatchOcrDocumentItem> {
        val mutableItems = documents.map { doc ->
            BatchOcrDocumentItem(
                doc = doc,
                status = BatchOcrItemStatus.QUEUED,
                totalPages = doc.pageCount
            )
        }.toMutableList()

        onStateUpdate(mutableItems.toList(), null)

        for (index in mutableItems.indices) {
            try {
                currentCoroutineContext().ensureActive()
            } catch (cancelled: CancellationException) {
                for (rem in index until mutableItems.size) {
                    if (mutableItems[rem].status == BatchOcrItemStatus.QUEUED) {
                        mutableItems[rem] = mutableItems[rem].copy(
                            status = BatchOcrItemStatus.CANCELLED,
                            errorMessage = "Cancelled by user."
                        )
                    }
                }
                onStateUpdate(mutableItems.toList(), null)
                throw cancelled
            }

            val currentDoc = mutableItems[index].doc
            onStateUpdate(mutableItems.toList(), currentDoc.id)

            try {
                val finalItem = processSingleDocument(
                    doc = currentDoc,
                    options = options,
                    onItemProgress = { updated ->
                        mutableItems[index] = updated
                        onStateUpdate(mutableItems.toList(), currentDoc.id)
                    }
                )
                mutableItems[index] = finalItem
                onStateUpdate(mutableItems.toList(), currentDoc.id)
            } catch (cancelled: CancellationException) {
                for (rem in index until mutableItems.size) {
                    if (mutableItems[rem].status == BatchOcrItemStatus.QUEUED ||
                        mutableItems[rem].status == BatchOcrItemStatus.SCANNING ||
                        mutableItems[rem].status == BatchOcrItemStatus.EMBEDDING
                    ) {
                        mutableItems[rem] = mutableItems[rem].copy(
                            status = BatchOcrItemStatus.CANCELLED,
                            errorMessage = "Cancelled by user."
                        )
                    }
                }
                onStateUpdate(mutableItems.toList(), null)
                throw cancelled
            }
        }

        onStateUpdate(mutableItems.toList(), null)
        return mutableItems.toList()
    }

    /**
     * Combines all completed batch OCR transcripts into a clean multi-document plain text report.
     */
    fun buildCombinedBatchText(items: List<BatchOcrDocumentItem>): String {
        val completed = items.filter { it.status == BatchOcrItemStatus.COMPLETED }
        if (completed.isEmpty()) return ""

        val sb = StringBuilder()
        sb.appendLine("BANANA PDF — BATCH OCR REPORT")
        sb.appendLine("Documents processed: ${completed.size} / ${items.size}")
        sb.appendLine("Total words recognized: ${completed.sumOf { it.totalWords }}")
        sb.appendLine("=".repeat(48))
        sb.appendLine()

        completed.forEachIndexed { idx, item ->
            if (idx > 0) sb.appendLine("\n" + "=".repeat(48) + "\n")
            sb.appendLine(item.extractedText.ifBlank {
                formatDocumentOcrText(item.doc.displayName, item.pageResults)
            })
        }
        return sb.toString().trim() + "\n"
    }

    /**
     * Bundles all completed searchable PDFs, per-document `.txt` files, and a combined
     * `batch_ocr_summary.txt` into a single ZIP archive written to [outputStream].
     */
    suspend fun writeBatchZipToStream(
        items: List<BatchOcrDocumentItem>,
        outputStream: OutputStream
    ): Int = withContext(Dispatchers.IO) {
        val completed = items.filter { it.status == BatchOcrItemStatus.COMPLETED }
        val usedNames = mutableSetOf<String>()
        var filesWritten = 0

        ZipOutputStream(outputStream).use { zip ->
            val summaryText = buildCombinedBatchText(items)
            if (summaryText.isNotBlank()) {
                writeUtf8Entry(zip, "batch_ocr_summary.txt", summaryText)
                usedNames += "batch_ocr_summary.txt"
                filesWritten++
            }

            for (item in completed) {
                val baseName = sanitizeEntryBase(item.doc.displayName.removeSuffix(".pdf"))

                // 1. Add individual .txt transcript
                val txtEntryName = uniqueZipName("text/${baseName}_ocr.txt", usedNames)
                writeUtf8Entry(zip, txtEntryName, item.extractedText)
                filesWritten++

                // 2. Add searchable PDF output (if file exists)
                val outPdfPath = item.outputDocument?.filePath ?: item.doc.filePath
                val outPdfFile = File(outPdfPath)
                if (outPdfFile.exists() && outPdfFile.length() > 0L) {
                    val pdfBase = sanitizeEntryBase(
                        (item.outputDocument?.displayName ?: "${baseName}_ocr.pdf").removeSuffix(".pdf")
                    )
                    val pdfEntryName = uniqueZipName("searchable_pdfs/${pdfBase}.pdf", usedNames)
                    zip.putNextEntry(ZipEntry(pdfEntryName))
                    FileInputStream(outPdfFile).use { fis -> fis.copyTo(zip) }
                    zip.closeEntry()
                    filesWritten++
                }
            }
        }
        filesWritten
    }

    private fun writeUtf8Entry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun sanitizeEntryBase(raw: String): String {
        return raw.replace(Regex("[^A-Za-z0-9._\\- ]"), "_").trim().ifBlank { "document" }
    }

    private fun uniqueZipName(candidate: String, used: MutableSet<String>): String {
        if (used.add(candidate)) return candidate
        val dot = candidate.lastIndexOf('.')
        val prefix = if (dot > 0) candidate.substring(0, dot) else candidate
        val ext = if (dot > 0) candidate.substring(dot) else ""
        var suffix = 2
        while (true) {
            val next = "${prefix}_$suffix$ext"
            if (used.add(next)) return next
            suffix++
        }
    }

    companion object {
        fun formatDocumentOcrText(
            displayName: String,
            resultsByPage: Map<Int, OcrPageResult>
        ): String {
            val sb = StringBuilder()
            sb.appendLine("Document: $displayName")
            sb.appendLine("-".repeat((displayName.length + 10).coerceIn(18, 60)))
            resultsByPage.entries.sortedBy { it.key }.forEach { (pageIdx, res) ->
                sb.appendLine()
                sb.appendLine("--- Page ${pageIdx + 1} ---")
                sb.appendLine(res.fullText.trim().ifBlank { "[No text recognized on this page]" })
            }
            return sb.toString().trim()
        }

        fun countWords(text: String): Int {
            return text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }
    }
}
