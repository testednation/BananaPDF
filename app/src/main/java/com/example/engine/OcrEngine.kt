package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.model.NormalizedRect
import com.example.model.OcrBlockResult
import com.example.model.OcrPageResult
import com.example.model.OcrRegionExtractionResult
import com.example.model.OcrSearchMatch
import com.example.model.OcrWordToken
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

class OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizePage(
        pageIndex: Int,
        bitmap: Bitmap
    ): OcrPageResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resumeWithException(err)
                }
        }

        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        val wordTokens = mutableListOf<OcrWordToken>()
        var lineCounter = 0

        val blocks = visionText.textBlocks.mapNotNull { block ->
            val box = block.boundingBox ?: return@mapNotNull null
            for (line in block.lines) {
                val currentLineIdx = lineCounter++
                val elements = line.elements
                if (elements.isNotEmpty()) {
                    for (elem in elements) {
                        val eBox = elem.boundingBox ?: continue
                        val tokenText = elem.text.trim()
                        if (tokenText.isNotEmpty()) {
                            wordTokens += OcrWordToken(
                                text = tokenText,
                                boundsNorm = NormalizedRect(
                                    left = (eBox.left / w).coerceIn(0f, 1f),
                                    top = (eBox.top / h).coerceIn(0f, 1f),
                                    right = (eBox.right / w).coerceIn(0f, 1f),
                                    bottom = (eBox.bottom / h).coerceIn(0f, 1f)
                                ),
                                lineIndex = currentLineIdx
                            )
                        }
                    }
                } else {
                    val lBox = line.boundingBox
                    val lineText = line.text.trim()
                    if (lBox != null && lineText.isNotEmpty()) {
                        wordTokens += OcrWordToken(
                            text = lineText,
                            boundsNorm = NormalizedRect(
                                left = (lBox.left / w).coerceIn(0f, 1f),
                                top = (lBox.top / h).coerceIn(0f, 1f),
                                right = (lBox.right / w).coerceIn(0f, 1f),
                                bottom = (lBox.bottom / h).coerceIn(0f, 1f)
                            ),
                            lineIndex = currentLineIdx
                        )
                    }
                }
            }
            OcrBlockResult(
                text = block.text,
                boundsNorm = NormalizedRect(
                    left = (box.left / w).coerceIn(0f, 1f),
                    top = (box.top / h).coerceIn(0f, 1f),
                    right = (box.right / w).coerceIn(0f, 1f),
                    bottom = (box.bottom / h).coerceIn(0f, 1f)
                ),
                lineCount = block.lines.size
            )
        }

        OcrPageResult(
            pageIndex = pageIndex,
            fullText = visionText.text,
            blocks = blocks,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            words = wordTokens
        )
    }

    /**
     * Crops the specified normalized region from [pageBitmap], applies clean upscaling & margin
     * padding for optimal ML Kit Text Recognition accuracy on small selections, runs on-device
     * OCR, and maps detected text block bounds back into full-page normalized [0..1] coordinates.
     */
    suspend fun recognizeRegion(
        pageIndex: Int,
        pageBitmap: Bitmap,
        regionNorm: NormalizedRect
    ): OcrRegionExtractionResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        val prepared = prepareRegionBitmapForOcr(pageBitmap, regionNorm)
        try {
            val image = InputImage.fromBitmap(prepared.bitmap, 0)
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resumeWithException(err)
                    }
            }

            var wordsTotal = 0
            val mappedBlocks = visionText.textBlocks.mapNotNull { block ->
                val box = block.boundingBox ?: return@mapNotNull null
                for (line in block.lines) {
                    wordsTotal += if (line.elements.isNotEmpty()) {
                        line.elements.count { it.text.isNotBlank() }
                    } else {
                        line.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                    }
                }
                OcrBlockResult(
                    text = block.text,
                    boundsNorm = mapPreparedBoxToPageNorm(
                        localLeft = box.left.toFloat(),
                        localTop = box.top.toFloat(),
                        localRight = box.right.toFloat(),
                        localBottom = box.bottom.toFloat(),
                        prepared = prepared
                    ),
                    lineCount = block.lines.size
                )
            }

            val cleanText = visionText.text.trim()
            if (wordsTotal == 0 && cleanText.isNotEmpty()) {
                wordsTotal = cleanText.split(Regex("\\s+")).count { it.isNotBlank() }
            }

            OcrRegionExtractionResult(
                id = UUID.randomUUID().toString().take(8),
                pageIndex = pageIndex,
                regionNorm = prepared.clampedRegionNorm,
                extractedText = cleanText,
                blocks = mappedBlocks,
                wordCount = wordsTotal,
                croppedWidthPx = prepared.cropWidthPx,
                croppedHeightPx = prepared.cropHeightPx,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        } finally {
            prepared.bitmap.recycle()
        }
    }

    /**
     * Writes an invisible searchable PDF text layer using RenderingMode.NEITHER
     * at the normalized OCR block coordinates so scanned pages become searchable.
     */
    suspend fun embedSearchableTextLayer(
        pdfFile: File,
        resultsByPage: Map<Int, OcrPageResult>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var embeddedCount = 0
            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.ocr.tmp")
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val font = PDType1Font.HELVETICA
                for ((pageIdx, ocrResult) in resultsByPage) {
                    if (pageIdx !in 0 until doc.numberOfPages) continue
                    val page = doc.getPage(pageIdx)
                    val mediaBox = page.cropBox ?: page.mediaBox
                    val pageW = mediaBox.width
                    val pageH = mediaBox.height

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        cs.setRenderingMode(RenderingMode.NEITHER)
                        for (block in ocrResult.blocks) {
                            val lines = block.text.lines().filter { it.isNotBlank() }
                            if (lines.isEmpty()) continue
                            val boxH = (block.boundsNorm.height * pageH).coerceAtLeast(8f)
                            val lineStep = (boxH / lines.size.toFloat()).coerceAtLeast(6f)
                            val fontSize = (lineStep * 0.85f).coerceIn(6f, 28f)
                            val startX = mediaBox.lowerLeftX + block.boundsNorm.left * pageW
                            var cursorY = mediaBox.lowerLeftY + (1f - block.boundsNorm.top) * pageH - fontSize

                            cs.setFont(font, fontSize)
                            for (line in lines) {
                                val safeLine = toWinAnsiSafe(line)
                                if (safeLine.isNotEmpty()) {
                                    cs.beginText()
                                    cs.newLineAtOffset(startX, cursorY.coerceAtLeast(mediaBox.lowerLeftY))
                                    cs.showText(safeLine)
                                    cs.endText()
                                    embeddedCount++
                                }
                                cursorY -= lineStep
                            }
                        }
                    }
                }
                doc.save(tempOut)
            }
            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            embeddedCount
        }
    }

    private fun toWinAnsiSafe(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when {
                ch.code in 32..126 -> sb.append(ch)
                ch == '\u2013' || ch == '\u2014' -> sb.append('-')
                ch == '\u2018' || ch == '\u2019' -> sb.append('\'')
                ch == '\u201C' || ch == '\u201D' -> sb.append('"')
                ch.code in 160..255 -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString().trim()
    }

    companion object {
        private data class WordSpan(
            val start: Int,
            val end: Int,
            val token: OcrWordToken
        )

        /**
         * Searches across ML Kit OCR results and returns matches with tight normalized
         * highlight rectangles computed from word/line bounding boxes.
         */
        fun searchInOcrResults(
            query: String,
            ocrResultsByPage: Map<Int, OcrPageResult>
        ): List<OcrSearchMatch> {
            val normalizedQuery = query.trim().replace(Regex("\\s+"), " ")
            if (normalizedQuery.isEmpty() || ocrResultsByPage.isEmpty()) return emptyList()

            val matches = mutableListOf<OcrSearchMatch>()
            val sortedPages = ocrResultsByPage.entries.sortedBy { it.key }

            for ((pageIndex, pageResult) in sortedPages) {
                if (pageResult.words.isNotEmpty()) {
                    val builder = StringBuilder()
                    val spans = ArrayList<WordSpan>(pageResult.words.size)
                    for (token in pageResult.words) {
                        val cleanToken = token.text.trim()
                        if (cleanToken.isEmpty()) continue
                        if (builder.isNotEmpty()) builder.append(' ')
                        val start = builder.length
                        builder.append(cleanToken)
                        val end = builder.length
                        spans += WordSpan(start, end, token)
                    }
                    val corpus = builder.toString()
                    var cursor = 0
                    while (cursor < corpus.length) {
                        val foundAt = corpus.indexOf(normalizedQuery, cursor, ignoreCase = true)
                        if (foundAt < 0) break
                        val foundEnd = foundAt + normalizedQuery.length
                        val overlappingTokens = spans.filter { it.end > foundAt && it.start < foundEnd }
                            .map { it.token }

                        val rects = mergeTokensPerLine(overlappingTokens)
                        if (rects.isNotEmpty()) {
                            val snippetStart = (foundAt - 24).coerceAtLeast(0)
                            val snippetEnd = (foundEnd + 28).coerceAtMost(corpus.length)
                            val prefix = if (snippetStart > 0) "…" else ""
                            val suffix = if (snippetEnd < corpus.length) "…" else ""
                            matches += OcrSearchMatch(
                                matchIndex = matches.size,
                                pageIndex = pageIndex,
                                matchedText = corpus.substring(foundAt, foundEnd),
                                snippet = "$prefix${corpus.substring(snippetStart, snippetEnd)}$suffix",
                                highlightRects = rects
                            )
                        }
                        cursor = foundAt + normalizedQuery.length.coerceAtLeast(1)
                    }
                } else {
                    for (block in pageResult.blocks) {
                        val blockText = block.text.replace(Regex("\\s+"), " ")
                        var cursor = 0
                        while (cursor < blockText.length) {
                            val foundAt = blockText.indexOf(normalizedQuery, cursor, ignoreCase = true)
                            if (foundAt < 0) break
                            val foundEnd = foundAt + normalizedQuery.length
                            val snippetStart = (foundAt - 20).coerceAtLeast(0)
                            val snippetEnd = (foundEnd + 24).coerceAtMost(blockText.length)
                            matches += OcrSearchMatch(
                                matchIndex = matches.size,
                                pageIndex = pageIndex,
                                matchedText = blockText.substring(foundAt, foundEnd),
                                snippet = blockText.substring(snippetStart, snippetEnd),
                                highlightRects = listOf(block.boundsNorm)
                            )
                            cursor = foundAt + normalizedQuery.length.coerceAtLeast(1)
                        }
                    }
                }
            }
            return matches
        }

        private fun mergeTokensPerLine(tokens: List<OcrWordToken>): List<NormalizedRect> {
            if (tokens.isEmpty()) return emptyList()
            return tokens.groupBy { it.lineIndex }
                .toSortedMap()
                .values
                .map { lineTokens ->
                    NormalizedRect(
                        left = lineTokens.minOf { it.boundsNorm.left },
                        top = lineTokens.minOf { it.boundsNorm.top },
                        right = lineTokens.maxOf { it.boundsNorm.right },
                        bottom = lineTokens.maxOf { it.boundsNorm.bottom }
                    )
                }
        }

        /**
         * Returns OCR text tokens whose bounding boxes intersect the given normalized region.
         */
        fun extractTextInNormalizedBounds(
            ocrResult: OcrPageResult?,
            bounds: NormalizedRect
        ): String {
            if (ocrResult == null) return ""
            val matchingWords = ocrResult.words.filter { token ->
                val r = token.boundsNorm
                val centerX = (r.left + r.right) * 0.5f
                val centerY = (r.top + r.bottom) * 0.5f
                val intersects = r.right >= bounds.left && r.left <= bounds.right &&
                    r.bottom >= bounds.top && r.top <= bounds.bottom
                val centerInside = centerX in bounds.left..bounds.right &&
                    centerY in bounds.top..bounds.bottom
                centerInside || (intersects &&
                    (minOf(r.right, bounds.right) - maxOf(r.left, bounds.left)) > r.width * 0.35f &&
                    (minOf(r.bottom, bounds.bottom) - maxOf(r.top, bounds.top)) > r.height * 0.35f)
            }
            if (matchingWords.isNotEmpty()) {
                return matchingWords.joinToString(" ") { it.text }.trim().take(220)
            }
            val matchingBlocks = ocrResult.blocks.filter { block ->
                val r = block.boundsNorm
                r.right >= bounds.left && r.left <= bounds.right &&
                    r.bottom >= bounds.top && r.top <= bounds.bottom
            }
            return matchingBlocks.joinToString(" ") {
                it.text.replace(Regex("\\s+"), " ")
            }.trim().take(220)
        }

        data class PreparedRegionCrop(
            val bitmap: Bitmap,
            val clampedRegionNorm: NormalizedRect,
            val cropWidthPx: Int,
            val cropHeightPx: Int,
            val scaleFactor: Float,
            val paddingPx: Int
        )

        /**
         * Clamps [regionNorm] cleanly within [0..1] with a guaranteed minimum area.
         */
        fun clampRegion(regionNorm: NormalizedRect, minFraction: Float = 0.02f): NormalizedRect {
            val l0 = minOf(regionNorm.left, regionNorm.right).coerceIn(0f, 1f - minFraction)
            val t0 = minOf(regionNorm.top, regionNorm.bottom).coerceIn(0f, 1f - minFraction)
            val r0 = maxOf(regionNorm.left, regionNorm.right).coerceIn(l0 + minFraction, 1f)
            val b0 = maxOf(regionNorm.top, regionNorm.bottom).coerceIn(t0 + minFraction, 1f)
            return NormalizedRect(left = l0, top = t0, right = r0, bottom = b0)
        }

        /**
         * Crops the normalized region from [sourceBitmap], upscales small crops for better ML Kit
         * character recognition, and adds a clean white border padding around the crop.
         */
        fun prepareRegionBitmapForOcr(
            sourceBitmap: Bitmap,
            regionNorm: NormalizedRect,
            minEdgeForMlKitPx: Int = 640,
            paddingPx: Int = 18
        ): PreparedRegionCrop {
            val clamped = clampRegion(regionNorm)
            val srcW = sourceBitmap.width.coerceAtLeast(1)
            val srcH = sourceBitmap.height.coerceAtLeast(1)

            val leftPx = (clamped.left * srcW).roundToInt().coerceIn(0, srcW - 1)
            val topPx = (clamped.top * srcH).roundToInt().coerceIn(0, srcH - 1)
            val rightPx = (clamped.right * srcW).roundToInt().coerceIn(leftPx + 1, srcW)
            val bottomPx = (clamped.bottom * srcH).roundToInt().coerceIn(topPx + 1, srcH)

            val cropW = (rightPx - leftPx).coerceAtLeast(1)
            val cropH = (bottomPx - topPx).coerceAtLeast(1)
            val rawCrop = Bitmap.createBitmap(sourceBitmap, leftPx, topPx, cropW, cropH)

            val maxEdge = maxOf(cropW, cropH)
            val scaleFactor = if (maxEdge < minEdgeForMlKitPx) {
                (minEdgeForMlKitPx.toFloat() / maxEdge.toFloat()).coerceAtMost(2.5f)
            } else {
                1f
            }

            val scaledW = (cropW * scaleFactor).roundToInt().coerceAtLeast(1)
            val scaledH = (cropH * scaleFactor).roundToInt().coerceAtLeast(1)
            val scaledCrop = if (scaleFactor > 1.01f) {
                Bitmap.createScaledBitmap(rawCrop, scaledW, scaledH, true).also {
                    if (it !== rawCrop) rawCrop.recycle()
                }
            } else {
                rawCrop
            }

            val pad = paddingPx.coerceAtLeast(0)
            val finalBmp = Bitmap.createBitmap(
                scaledW + pad * 2,
                scaledH + pad * 2,
                Bitmap.Config.ARGB_8888
            )
            finalBmp.eraseColor(Color.WHITE)
            val canvas = Canvas(finalBmp)
            canvas.drawBitmap(scaledCrop, pad.toFloat(), pad.toFloat(), null)
            scaledCrop.recycle()

            val exactNorm = NormalizedRect(
                left = leftPx.toFloat() / srcW.toFloat(),
                top = topPx.toFloat() / srcH.toFloat(),
                right = rightPx.toFloat() / srcW.toFloat(),
                bottom = bottomPx.toFloat() / srcH.toFloat()
            )
            return PreparedRegionCrop(
                bitmap = finalBmp,
                clampedRegionNorm = exactNorm,
                cropWidthPx = cropW,
                cropHeightPx = cropH,
                scaleFactor = scaleFactor,
                paddingPx = pad
            )
        }

        /**
         * Maps a bounding box from the prepared (scaled & padded) crop back into full-page
         * normalized [0..1] coordinates.
         */
        fun mapPreparedBoxToPageNorm(
            localLeft: Float,
            localTop: Float,
            localRight: Float,
            localBottom: Float,
            prepared: PreparedRegionCrop
        ): NormalizedRect {
            val scaledW = (prepared.cropWidthPx * prepared.scaleFactor).coerceAtLeast(1f)
            val scaledH = (prepared.cropHeightPx * prepared.scaleFactor).coerceAtLeast(1f)
            val pad = prepared.paddingPx.toFloat()

            val relL = ((localLeft - pad) / scaledW).coerceIn(0f, 1f)
            val relT = ((localTop - pad) / scaledH).coerceIn(0f, 1f)
            val relR = ((localRight - pad) / scaledW).coerceIn(relL, 1f)
            val relB = ((localBottom - pad) / scaledH).coerceIn(relT, 1f)

            val reg = prepared.clampedRegionNorm
            return NormalizedRect(
                left = (reg.left + relL * reg.width).coerceIn(0f, 1f),
                top = (reg.top + relT * reg.height).coerceIn(0f, 1f),
                right = (reg.left + relR * reg.width).coerceIn(0f, 1f),
                bottom = (reg.top + relB * reg.height).coerceIn(0f, 1f)
            )
        }
    }
}
