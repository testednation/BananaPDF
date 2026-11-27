package com.example.engine

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Native Android PrintManager bridge for printing full PDFs, single pinned pages,
 * or freshly generated N-Up / Repeat Photo sheets without requiring storage permissions.
 */
object PdfPrintHelper {

    /**
     * Launches the Android system Print dialog for [pdfFile].
     *
     * @param singlePageIndex Optional 0-based page index. When non-null, a clean single-page
     * PDF is prepared in cache so the print preview targets that exact pinned page.
     */
    fun printPdfFile(
        context: Context,
        pdfFile: File,
        jobName: String,
        singlePageIndex: Int? = null
    ): Result<Unit> {
        return runCatching {
            if (!pdfFile.exists() || !pdfFile.canRead()) {
                error("PDF file is not available for printing.")
            }
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: error("Android Print service is unavailable on this device.")

            val fileToPrint = preparePrintablePdf(
                cacheDir = context.cacheDir,
                sourceFile = pdfFile,
                singlePageIndex = singlePageIndex
            )
            val cleanJobName = jobName.ifBlank { pdfFile.nameWithoutExtension.ifBlank { "Banana PDF" } }
            val adapter = PdfFilePrintDocumentAdapter(
                printableFile = fileToPrint,
                documentName = cleanJobName,
                deleteAfterFinish = fileToPrint.absolutePath != pdfFile.absolutePath
            )
            val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.NA_LETTER)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
            printManager.print(cleanJobName, adapter, attrs)
        }
    }

    /**
     * Prepares a clean printable PDF file. Handles both single-page extraction (for pinned-page
     * favorite printing) and encrypted PDFs that are unlocked in [PdfPasswordSession].
     */
    internal fun preparePrintablePdf(
        cacheDir: File,
        sourceFile: File,
        singlePageIndex: Int?
    ): File {
        val sessionPassword = PdfPasswordSession.getPassword(sourceFile)
        val needsRebuild = singlePageIndex != null || !sessionPassword.isNullOrEmpty()
        if (!needsRebuild) return sourceFile

        val printDir = File(cacheDir, "print_jobs").apply { mkdirs() }
        val outFile = File(printDir, "print_${System.currentTimeMillis()}_${sourceFile.name}")

        PDDocument.load(sourceFile, sessionPassword.orEmpty()).use { srcDoc ->
            val totalPages = srcDoc.numberOfPages
            if (totalPages <= 0) error("PDF has no printable pages.")

            if (singlePageIndex != null) {
                val clamped = singlePageIndex.coerceIn(0, totalPages - 1)
                PDDocument().use { singleDoc ->
                    val imported = singleDoc.importPage(srcDoc.getPage(clamped))
                    imported.rotation = srcDoc.getPage(clamped).rotation
                    singleDoc.save(outFile)
                }
            } else {
                srcDoc.isAllSecurityToBeRemoved = true
                srcDoc.save(outFile)
            }
        }
        return outFile
    }
}

private class PdfFilePrintDocumentAdapter(
    private val printableFile: File,
    private val documentName: String,
    private val deleteAfterFinish: Boolean
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(
            if (documentName.endsWith(".pdf", ignoreCase = true)) documentName else "$documentName.pdf"
        )
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        try {
            FileInputStream(printableFile).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message ?: "Failed to write PDF to print spooler.")
        }
    }

    override fun onFinish() {
        super.onFinish()
        if (deleteAfterFinish) {
            runCatching { printableFile.delete() }
        }
    }
}
