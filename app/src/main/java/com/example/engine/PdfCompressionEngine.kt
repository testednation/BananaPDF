package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.example.model.PdfCompressionAnalysis
import com.example.model.PdfCompressionOptions
import com.example.model.PdfCompressionResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.IdentityHashMap
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Optimizes PDF documents for sharing by downsampling & recompressing oversized
 * embedded images, stripping redundant XMP/Info/PieceInfo/Thumbnail metadata,
 * Flate-compressing raw content streams, and performing a clean non-incremental save.
 */
class PdfCompressionEngine(context: Context) {

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    companion object {
        private val COS_PIECE_INFO = COSName.getPDFName("PieceInfo")
        private val COS_SPIDER_INFO = COSName.getPDFName("SpiderInfo")
        private val COS_LAST_MODIFIED = COSName.getPDFName("LastModified")
        private val COS_BANANA_HIGHLIGHTS = COSName.getPDFName("BananaHighlightMetadata")

        private val REDUNDANT_INFO_KEYS = setOf(
            COSName.AUTHOR,
            COSName.SUBJECT,
            COSName.KEYWORDS,
            COSName.CREATOR,
            COSName.PRODUCER,
            COSName.CREATION_DATE,
            COSName.MOD_DATE,
            COSName.TRAPPED
        )

        fun formatByteSize(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
                safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
                else -> "$safe B"
            }
        }
    }

    suspend fun analyzePdf(pdfFile: File): PdfCompressionAnalysis = withContext(Dispatchers.IO) {
        val originalBytes = pdfFile.length().coerceAtLeast(0L)
        if (!pdfFile.exists() || originalBytes == 0L) {
            return@withContext PdfCompressionAnalysis(
                originalSizeBytes = originalBytes,
                pageCount = 0,
                totalImageCount = 0,
                largeImageCount = 0,
                totalImageBytes = 0L,
                metadataBytes = 0L,
                metadataItemCount = 0,
                hasXmpMetadata = false,
                hasDocumentInfo = false,
                hasPageThumbnails = false,
                hasPieceInfo = false,
                uncompressedStreamCount = 0
            )
        }

        PdfPasswordSession.loadDocument(pdfFile).use { doc ->
            val visitedStreams = IdentityHashMap<COSStream, Boolean>()
            val visitedForms = IdentityHashMap<COSBase, Boolean>()

            var totalImageCount = 0
            var largeImageCount = 0
            var totalImageBytes = 0L
            var metadataBytes = 0L
            var metadataItemCount = 0
            var hasXmpMetadata = false
            var hasDocumentInfo = false
            var hasPageThumbnails = false
            var hasPieceInfo = false
            var uncompressedStreamCount = 0

            // 1. Catalog XMP & PieceInfo
            val catalogDict = doc.documentCatalog.cosObject
            (catalogDict.getDictionaryObject(COSName.METADATA) as? COSStream)?.let { xmpStream ->
                hasXmpMetadata = true
                metadataItemCount++
                metadataBytes += xmpStream.length.coerceAtLeast(0L)
            }
            if (catalogDict.containsKey(COS_PIECE_INFO)) {
                hasPieceInfo = true
                metadataItemCount++
                metadataBytes += estimateCosSize(catalogDict.getDictionaryObject(COS_PIECE_INFO))
            }
            if (catalogDict.containsKey(COS_SPIDER_INFO)) {
                hasPieceInfo = true
                metadataItemCount++
            }

            // 2. Document Information dictionary
            val infoDict = doc.documentInformation?.cosObject
            if (infoDict != null) {
                for (key in infoDict.keySet()) {
                    if (key == COS_BANANA_HIGHLIGHTS) continue
                    val value = infoDict.getDictionaryObject(key)
                    if (value != null) {
                        hasDocumentInfo = true
                        metadataItemCount++
                        metadataBytes += estimateCosSize(value)
                    }
                }
            }

            // 3. Per-page inspection
            fun inspectResources(resources: PDResources?) {
                if (resources == null) return
                for (name in resources.xObjectNames) {
                    val xObj = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
                    when (xObj) {
                        is PDImageXObject -> {
                            val stream = xObj.cosObject
                            if (visitedStreams.put(stream, true) != null) continue
                            if (xObj.isStencil) continue

                            val imgBytes = stream.length.coerceAtLeast(0L) +
                                (runCatching { xObj.softMask?.cosObject?.length ?: 0L }.getOrDefault(0L))
                            totalImageCount++
                            totalImageBytes += imgBytes
                            if (maxOf(xObj.width, xObj.height) > 1024 || imgBytes > 40_000L) {
                                largeImageCount++
                            }
                            (stream.getDictionaryObject(COSName.METADATA) as? COSStream)?.let { imgMeta ->
                                hasXmpMetadata = true
                                metadataItemCount++
                                metadataBytes += imgMeta.length.coerceAtLeast(0L)
                            }
                        }
                        is PDFormXObject -> {
                            if (visitedForms.put(xObj.cosObject, true) != null) continue
                            if (xObj.cosObject.filters == null && xObj.cosObject.length > 128) {
                                uncompressedStreamCount++
                            }
                            (xObj.cosObject.getDictionaryObject(COSName.METADATA) as? COSStream)?.let { fm ->
                                hasXmpMetadata = true
                                metadataItemCount++
                                metadataBytes += fm.length.coerceAtLeast(0L)
                            }
                            if (xObj.cosObject.containsKey(COS_PIECE_INFO)) {
                                hasPieceInfo = true
                                metadataItemCount++
                            }
                            inspectResources(xObj.resources)
                        }
                    }
                }
            }

            for (pageIndex in 0 until doc.numberOfPages) {
                val page = doc.getPage(pageIndex)
                val pageDict = page.cosObject

                (pageDict.getDictionaryObject(COSName.METADATA) as? COSStream)?.let { pageMeta ->
                    hasXmpMetadata = true
                    metadataItemCount++
                    metadataBytes += pageMeta.length.coerceAtLeast(0L)
                }
                (pageDict.getDictionaryObject(COSName.THUMB) as? COSStream)?.let { thumbStream ->
                    hasPageThumbnails = true
                    metadataItemCount++
                    metadataBytes += thumbStream.length.coerceAtLeast(0L)
                }
                if (pageDict.containsKey(COS_PIECE_INFO)) {
                    hasPieceInfo = true
                    metadataItemCount++
                    metadataBytes += estimateCosSize(pageDict.getDictionaryObject(COS_PIECE_INFO))
                }

                for (contentStream in collectContentStreams(pageDict)) {
                    if (contentStream.filters == null && contentStream.length > 128) {
                        uncompressedStreamCount++
                    }
                }

                inspectResources(page.resources)
            }

            PdfCompressionAnalysis(
                originalSizeBytes = originalBytes,
                pageCount = doc.numberOfPages,
                totalImageCount = totalImageCount,
                largeImageCount = largeImageCount,
                totalImageBytes = totalImageBytes,
                metadataBytes = metadataBytes,
                metadataItemCount = metadataItemCount,
                hasXmpMetadata = hasXmpMetadata,
                hasDocumentInfo = hasDocumentInfo,
                hasPageThumbnails = hasPageThumbnails,
                hasPieceInfo = hasPieceInfo,
                uncompressedStreamCount = uncompressedStreamCount
            )
        }
    }

    suspend fun compressPdf(
        sourceFile: File,
        outputFile: File,
        options: PdfCompressionOptions,
        suggestedFileName: String = buildSuggestedName(sourceFile.name),
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<PdfCompressionResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists()) { "Source PDF not found." }
            val startTime = System.currentTimeMillis()
            val originalSizeBytes = sourceFile.length().coerceAtLeast(1L)

            onProgress(0.05f, "Loading PDF structure...")

            var imagesProcessed = 0
            var imagesResized = 0
            var imagesRecompressed = 0
            var imageBytesSaved = 0L
            var metadataEntriesRemoved = 0
            var streamsFlateCompressed = 0

            PdfPasswordSession.loadDocument(sourceFile).use { doc ->
                val pageCount = doc.numberOfPages.coerceAtLeast(1)

                // Deduplicate shared COSStream image objects across pages and nested Form XObjects.
                val replacementCache = IdentityHashMap<COSStream, PDImageXObject?>()
                val visitedForms = IdentityHashMap<COSBase, Boolean>()

                // 1. Strip Catalog & Document-level redundant metadata
                onProgress(0.12f, "Cleaning document metadata...")
                val catalogDict = doc.documentCatalog.cosObject
                if (options.stripXmpMetadata) {
                    if (catalogDict.containsKey(COSName.METADATA)) {
                        catalogDict.removeItem(COSName.METADATA)
                        metadataEntriesRemoved++
                    }
                }
                if (options.stripThumbnailsAndPieceInfo) {
                    if (catalogDict.containsKey(COS_PIECE_INFO)) {
                        catalogDict.removeItem(COS_PIECE_INFO)
                        metadataEntriesRemoved++
                    }
                    if (catalogDict.containsKey(COS_SPIDER_INFO)) {
                        catalogDict.removeItem(COS_SPIDER_INFO)
                        metadataEntriesRemoved++
                    }
                    if (catalogDict.containsKey(COS_LAST_MODIFIED)) {
                        catalogDict.removeItem(COS_LAST_MODIFIED)
                        metadataEntriesRemoved++
                    }
                }
                if (options.stripDocumentInfo) {
                    val infoDict = doc.documentInformation?.cosObject
                    if (infoDict != null) {
                        val keysToRemove = infoDict.keySet().filter { key ->
                            key != COS_BANANA_HIGHLIGHTS && (key in REDUNDANT_INFO_KEYS || key != COSName.TITLE)
                        }
                        for (key in keysToRemove) {
                            infoDict.removeItem(key)
                            metadataEntriesRemoved++
                        }
                        // Also remove Title if blank or redundant so trailer stays minimal when empty
                        val titleVal = infoDict.getString(COSName.TITLE)
                        if (titleVal.isNullOrBlank()) {
                            if (infoDict.containsKey(COSName.TITLE)) {
                                infoDict.removeItem(COSName.TITLE)
                                metadataEntriesRemoved++
                            }
                        }
                        if (infoDict.size() == 0) {
                            doc.document.trailer.removeItem(COSName.INFO)
                        } else {
                            doc.documentInformation = PDDocumentInformation(infoDict)
                        }
                    }
                }

                // 2. Process pages: strip page metadata, compress content streams, resize & recompress images
                fun processResources(resources: PDResources?) {
                    if (resources == null) return
                    val xObjNames = resources.xObjectNames.toList()
                    for (xName in xObjNames) {
                        val xObj = runCatching { resources.getXObject(xName) }.getOrNull() ?: continue
                        when (xObj) {
                            is PDImageXObject -> {
                                val stream = xObj.cosObject
                                if (options.stripXmpMetadata && stream.containsKey(COSName.METADATA)) {
                                    stream.removeItem(COSName.METADATA)
                                    metadataEntriesRemoved++
                                }
                                if (xObj.isStencil) continue

                                if (replacementCache.containsKey(stream)) {
                                    val cachedReplacement = replacementCache[stream]
                                    if (cachedReplacement != null) {
                                        resources.put(xName, cachedReplacement)
                                    }
                                    continue
                                }

                                imagesProcessed++
                                val outcome = optimizeImageXObject(doc, xObj, options)
                                replacementCache[stream] = outcome?.replacement
                                if (outcome != null) {
                                    resources.put(xName, outcome.replacement)
                                    if (outcome.wasResized) imagesResized++
                                    imagesRecompressed++
                                    imageBytesSaved += outcome.bytesSaved.coerceAtLeast(0L)
                                }
                            }
                            is PDFormXObject -> {
                                val formStream = xObj.cosObject
                                if (visitedForms.put(formStream, true) != null) continue
                                if (options.stripXmpMetadata && formStream.containsKey(COSName.METADATA)) {
                                    formStream.removeItem(COSName.METADATA)
                                    metadataEntriesRemoved++
                                }
                                if (options.stripThumbnailsAndPieceInfo && formStream.containsKey(COS_PIECE_INFO)) {
                                    formStream.removeItem(COS_PIECE_INFO)
                                    metadataEntriesRemoved++
                                }
                                if (options.recompressContentStreams && flateCompressIfUncompressed(formStream)) {
                                    streamsFlateCompressed++
                                }
                                processResources(xObj.resources)
                            }
                        }
                    }
                }

                for (pageIndex in 0 until doc.numberOfPages) {
                    val fraction = 0.15f + 0.70f * ((pageIndex + 1).toFloat() / pageCount.toFloat())
                    onProgress(fraction, "Optimizing page ${pageIndex + 1} of $pageCount...")

                    val page = doc.getPage(pageIndex)
                    val pageDict = page.cosObject

                    if (options.stripXmpMetadata && pageDict.containsKey(COSName.METADATA)) {
                        pageDict.removeItem(COSName.METADATA)
                        metadataEntriesRemoved++
                    }
                    if (options.stripThumbnailsAndPieceInfo) {
                        if (pageDict.containsKey(COSName.THUMB)) {
                            pageDict.removeItem(COSName.THUMB)
                            metadataEntriesRemoved++
                        }
                        if (pageDict.containsKey(COS_PIECE_INFO)) {
                            pageDict.removeItem(COS_PIECE_INFO)
                            metadataEntriesRemoved++
                        }
                        if (pageDict.containsKey(COS_LAST_MODIFIED)) {
                            pageDict.removeItem(COS_LAST_MODIFIED)
                            metadataEntriesRemoved++
                        }
                    }

                    if (options.recompressContentStreams) {
                        for (cs in collectContentStreams(pageDict)) {
                            if (flateCompressIfUncompressed(cs)) {
                                streamsFlateCompressed++
                            }
                        }
                    }

                    processResources(page.resources)
                }

                // 3. Atomic full non-incremental save (garbage-collects replaced streams & orphaned metadata)
                onProgress(0.92f, "Rebuilding compact PDF...")
                outputFile.parentFile?.mkdirs()
                val tmpFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
                if (tmpFile.exists()) tmpFile.delete()
                doc.save(tmpFile)
                if (outputFile.exists()) outputFile.delete()
                if (!tmpFile.renameTo(outputFile)) {
                    tmpFile.copyTo(outputFile, overwrite = true)
                    tmpFile.delete()
                }
            }

            val compressedSizeBytes = outputFile.length().coerceAtLeast(1L)
            val savedBytes = (originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L)
            val reductionPercent = if (originalSizeBytes > 0L) {
                ((originalSizeBytes - compressedSizeBytes).toFloat() / originalSizeBytes.toFloat() * 100f)
                    .coerceIn(0f, 99.9f)
            } else {
                0f
            }

            onProgress(1f, "Compression complete")

            PdfCompressionResult(
                outputFilePath = outputFile.absolutePath,
                suggestedFileName = suggestedFileName,
                originalSizeBytes = originalSizeBytes,
                compressedSizeBytes = compressedSizeBytes,
                savedBytes = savedBytes,
                reductionPercent = reductionPercent,
                imagesProcessed = imagesProcessed,
                imagesResized = imagesResized,
                imagesRecompressed = imagesRecompressed,
                imageBytesSaved = imageBytesSaved,
                metadataEntriesRemoved = metadataEntriesRemoved,
                streamsFlateCompressed = streamsFlateCompressed,
                durationMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L),
                wasAlreadyOptimal = compressedSizeBytes >= originalSizeBytes
            )
        }
    }

    private data class ImageOptimizeOutcome(
        val replacement: PDImageXObject,
        val wasResized: Boolean,
        val bytesSaved: Long
    )

    private fun optimizeImageXObject(
        doc: PDDocument,
        xObj: PDImageXObject,
        options: PdfCompressionOptions
    ): ImageOptimizeOutcome? {
        val origStreamBytes = xObj.cosObject.length.coerceAtLeast(0L) +
            runCatching { xObj.softMask?.cosObject?.length ?: 0L }.getOrDefault(0L)

        val maxAllowedDim = options.maxImageDimensionPx.coerceIn(256, 4096)
        val jpegQuality = options.jpegQuality.coerceIn(30, 95)

        val rawBmp = runCatching { xObj.image }.getOrNull() ?: return null
        var scaledBmp: Bitmap? = null
        var processedBmp: Bitmap? = null

        try {
            val origW = rawBmp.width
            val origH = rawBmp.height
            if (origW <= 0 || origH <= 0) return null

            val maxEdge = maxOf(origW, origH)
            val needsResize = maxEdge > maxAllowedDim

            // Skip tiny icons/glyphs when neither resizing nor converting to grayscale
            if (!needsResize && !options.convertImagesToGrayscale && origStreamBytes in 1L..10_240L) {
                return null
            }

            val workingBmp: Bitmap = if (needsResize) {
                val scale = maxAllowedDim.toFloat() / maxEdge.toFloat()
                val newW = (origW * scale).roundToInt().coerceAtLeast(1)
                val newH = (origH * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rawBmp, newW, newH, true).also {
                    if (it !== rawBmp) scaledBmp = it
                }
            } else {
                rawBmp
            }

            val hasAlphaMask = xObj.cosObject.containsKey(COSName.SMASK) ||
                xObj.cosObject.containsKey(COSName.MASK)

            if (hasAlphaMask && !options.convertImagesToGrayscale) {
                // Preserve transparency using downsampled lossless PNG-like Flate image if strictly smaller
                if (!needsResize) return null
                val lossless = runCatching { LosslessFactory.createFromImage(doc, workingBmp) }.getOrNull()
                    ?: return null
                val newLen = lossless.cosObject.length +
                    runCatching { lossless.softMask?.cosObject?.length ?: 0L }.getOrDefault(0L)
                return if (origStreamBytes == 0L || newLen < origStreamBytes) {
                    ImageOptimizeOutcome(
                        replacement = lossless,
                        wasResized = true,
                        bytesSaved = (origStreamBytes - newLen).coerceAtLeast(0L)
                    )
                } else {
                    null
                }
            }

            // Prepare opaque RGB (or grayscale) bitmap for DCTDecode JPEG encoding
            val jpegReadyBmp: Bitmap = if (options.convertImagesToGrayscale || workingBmp.hasAlpha()) {
                val target = Bitmap.createBitmap(workingBmp.width, workingBmp.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(target)
                canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                if (options.convertImagesToGrayscale) {
                    val cm = ColorMatrix().apply { setSaturation(0f) }
                    paint.colorFilter = ColorMatrixColorFilter(cm)
                }
                canvas.drawBitmap(workingBmp, 0f, 0f, paint)
                processedBmp = target
                target
            } else {
                workingBmp
            }

            val baos = ByteArrayOutputStream()
            val encodedOk = jpegReadyBmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
            if (!encodedOk) return null
            val jpegBytes = baos.toByteArray()
            if (jpegBytes.isEmpty()) return null

            val newSize = jpegBytes.size.toLong()
            if (origStreamBytes > 0L && newSize >= origStreamBytes) {
                // If JPEG is somehow larger than a tightly compressed flat-color Flate image,
                // try lossless at the downscaled size when resizing was requested.
                if (needsResize) {
                    val lossless = runCatching { LosslessFactory.createFromImage(doc, jpegReadyBmp) }.getOrNull()
                    if (lossless != null && lossless.cosObject.length < origStreamBytes) {
                        return ImageOptimizeOutcome(
                            replacement = lossless,
                            wasResized = true,
                            bytesSaved = (origStreamBytes - lossless.cosObject.length).coerceAtLeast(0L)
                        )
                    }
                }
                return null
            }

            val compressedImage = JPEGFactory.createFromStream(doc, ByteArrayInputStream(jpegBytes))
            return ImageOptimizeOutcome(
                replacement = compressedImage,
                wasResized = needsResize,
                bytesSaved = (origStreamBytes - newSize).coerceAtLeast(0L)
            )
        } finally {
            if (processedBmp != null && processedBmp !== scaledBmp && processedBmp !== rawBmp) {
                processedBmp?.recycle()
            }
            if (scaledBmp != null && scaledBmp !== rawBmp) {
                scaledBmp?.recycle()
            }
            rawBmp.recycle()
        }
    }

    private fun collectContentStreams(pageDict: COSDictionary): List<COSStream> {
        return when (val contents = pageDict.getDictionaryObject(COSName.CONTENTS)) {
            is COSStream -> listOf(contents)
            is COSArray -> (0 until contents.size()).mapNotNull { idx ->
                contents.getObject(idx) as? COSStream
            }
            else -> emptyList()
        }
    }

    private fun flateCompressIfUncompressed(stream: COSStream): Boolean {
        if (stream.filters != null || stream.length <= 128L) return false
        return runCatching {
            val rawBytes = stream.createInputStream().use { it.readBytes() }
            if (rawBytes.size <= 128) return false
            stream.createOutputStream(COSName.FLATE_DECODE).use { out ->
                out.write(rawBytes)
            }
            true
        }.getOrDefault(false)
    }

    private fun estimateCosSize(base: COSBase?): Long {
        return when (base) {
            is COSStream -> base.length.coerceAtLeast(0L)
            is COSDictionary -> {
                var sum = 16L
                for (k in base.keySet()) {
                    sum += k.name.length + 4L
                    val v = base.getDictionaryObject(k)
                    if (v is COSStream) {
                        sum += v.length.coerceAtLeast(0L)
                    } else if (v != null && v !is COSDictionary) {
                        sum += v.toString().length.coerceAtMost(2048)
                    }
                }
                sum
            }
            null -> 0L
            else -> base.toString().length.toLong().coerceAtMost(2048L)
        }
    }

    private fun buildSuggestedName(rawName: String): String {
        val base = rawName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "document" }
        return "${base}_compressed.pdf"
    }
}
