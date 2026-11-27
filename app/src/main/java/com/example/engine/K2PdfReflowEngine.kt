package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.example.model.ReflowColumnMode
import com.example.model.ReflowLivePreviewResult
import com.example.model.ReflowReaderTheme
import com.example.model.ReflowSettings
import com.example.model.ReflowedPageOutput
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class K2PdfReflowEngine(private val context: Context) {

    private data class WordChunk(
        val srcRect: Rect,
        val isLineEnd: Boolean,
        val isParagraphEnd: Boolean,
        val isFigure: Boolean
    )

    private data class BandRegion(
        val rect: Rect,
        val detectedColumns: Int
    )

    private data class CachedSegmentation(
        val sourceIdentity: Int,
        val width: Int,
        val height: Int,
        val columnMode: ReflowColumnMode,
        val maxDetectedCols: Int,
        val columnSplitNormX: Float?,
        val chunks: List<WordChunk>
    )

    @Volatile
    private var lastSegmentation: CachedSegmentation? = null

    /**
     * Generates a fast in-memory live preview bitmap of the first reflowed output page
     * plus live layout telemetry (columns, blocks, estimated pages, column gutter X)
     * without writing PNGs to disk. Caches XY-cut segmentation per (sourceBitmap, columnMode)
     * so dragging Scale, Contrast, Line Spacing, or switching Reader Theme updates in <25ms.
     */
    suspend fun generateLivePreview(
        srcBitmap: Bitmap,
        srcPageIndex: Int,
        settings: ReflowSettings,
        previewWidthPx: Int = 540,
        previewHeightPx: Int = 760
    ): ReflowLivePreviewResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        val w = srcBitmap.width.coerceAtLeast(1)
        val h = srcBitmap.height.coerceAtLeast(1)
        val srcIdentity = System.identityHashCode(srcBitmap)
        val inkThreshold = 225

        val cached = lastSegmentation
        val seg = if (
            cached != null &&
            cached.sourceIdentity == srcIdentity &&
            cached.width == w &&
            cached.height == h &&
            cached.columnMode == settings.columnMode
        ) {
            cached
        } else {
            val pixels = IntArray(w * h)
            srcBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val luma = IntArray(w * h)
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                luma[i] = (r * 77 + g * 150 + b * 29) shr 8
            }

            val contentBounds = findInkBounds(luma, w, h, 0, 0, w, h, inkThreshold)
            if (contentBounds == null) {
                CachedSegmentation(
                    sourceIdentity = srcIdentity,
                    width = w,
                    height = h,
                    columnMode = settings.columnMode,
                    maxDetectedCols = 1,
                    columnSplitNormX = null,
                    chunks = emptyList()
                )
            } else {
                val regions = segmentRegionsXYCut(luma, w, contentBounds, settings.columnMode, inkThreshold)
                val maxCols = regions.maxOfOrNull { it.detectedColumns } ?: 1
                var splitNormX: Float? = null
                if (maxCols >= 2) {
                    val firstTwoColIdx = regions.indexOfFirst { it.detectedColumns >= 2 }
                    if (firstTwoColIdx >= 0 && firstTwoColIdx + 1 < regions.size) {
                        val leftR = regions[firstTwoColIdx].rect
                        val rightR = regions[firstTwoColIdx + 1].rect
                        splitNormX = ((leftR.right + rightR.left) * 0.5f / w.toFloat()).coerceIn(0.15f, 0.85f)
                    }
                }
                val chunks = mutableListOf<WordChunk>()
                for (region in regions) {
                    chunks += extractChunksFromRegion(luma, w, region.rect, inkThreshold)
                }
                CachedSegmentation(
                    sourceIdentity = srcIdentity,
                    width = w,
                    height = h,
                    columnMode = settings.columnMode,
                    maxDetectedCols = maxCols,
                    columnSplitNormX = splitNormX,
                    chunks = chunks
                )
            }.also { lastSegmentation = it }
        }

        val outW = previewWidthPx.coerceAtLeast(240)
        val outH = previewHeightPx.coerceAtLeast(320)
        val previewBmp = createThemedPageBitmap(outW, outH, settings.readerTheme)

        if (seg.chunks.isEmpty()) {
            return@withContext ReflowLivePreviewResult(
                sourcePageIndex = srcPageIndex,
                detectedColumns = 1,
                wordChunkCount = 0,
                estimatedOutputPages = 1,
                renderMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                columnSplitNormX = null,
                previewBitmap = previewBmp,
                sourceBitmap = srcBitmap
            )
        }

        // Match full-reflow proportions (source is rendered at ~860px vs 1600px full; target is outW vs targetWidthPx)
        val ratioOut = outW.toFloat() / settings.targetWidthPx.toFloat().coerceAtLeast(1f)
        val srcScaleFactor = (1600f / w.toFloat()).coerceIn(0.5f, 4.0f) * ratioOut
        val marginX = (56f * ratioOut).roundToInt().coerceAtLeast(14)
        val marginY = (64f * ratioOut).roundToInt().coerceAtLeast(16)
        val usableW = (outW - marginX * 2).coerceAtLeast(120)
        val wordSpacePx = (14f * settings.zoomScale * ratioOut).roundToInt().coerceIn(4, 24)
        val lineSpacing = (settings.lineSpacingPx * ratioOut).roundToInt().coerceAtLeast(4)
        val paraGap = (settings.paragraphGapPx * ratioOut).roundToInt().coerceAtLeast(8)

        val themedSrc = applyReaderThemeAndContrast(srcBitmap, settings.contrastBoost, settings.readerTheme)
        val canvas = Canvas(previewBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var cursorX = marginX
        var cursorY = marginY
        var currentLineMaxH = 0
        var estimatedPages = 1
        var drawnOnFirstPage = 0

        for (chunk in seg.chunks) {
            val srcR = chunk.srcRect
            val rawW = srcR.width().coerceAtLeast(1)
            val rawH = srcR.height().coerceAtLeast(1)

            val scale = min(
                settings.zoomScale * srcScaleFactor,
                usableW.toFloat() / rawW.toFloat()
            )
            val drawW = (rawW * scale).roundToInt().coerceAtLeast(1)
            val drawH = (rawH * scale).roundToInt().coerceAtLeast(1)

            if (chunk.isFigure && cursorX > marginX) {
                cursorY += currentLineMaxH + paraGap
                cursorX = marginX
                currentLineMaxH = 0
            }

            if (cursorX > marginX && cursorX + drawW > outW - marginX) {
                cursorY += currentLineMaxH + lineSpacing
                cursorX = marginX
                currentLineMaxH = 0
            }

            if (cursorY + drawH > outH - marginY && (estimatedPages > 1 || drawnOnFirstPage > 0)) {
                estimatedPages++
                cursorX = marginX
                cursorY = marginY
                currentLineMaxH = 0
            }

            if (estimatedPages == 1) {
                val dstR = Rect(cursorX, cursorY, cursorX + drawW, cursorY + drawH)
                canvas.drawBitmap(themedSrc, srcR, dstR, paint)
                drawnOnFirstPage++
            }
            currentLineMaxH = max(currentLineMaxH, drawH)

            if (chunk.isFigure || chunk.isParagraphEnd) {
                cursorY += currentLineMaxH + paraGap
                cursorX = marginX
                currentLineMaxH = 0
            } else {
                cursorX += drawW + wordSpacePx
            }
        }

        themedSrc.recycle()

        ReflowLivePreviewResult(
            sourcePageIndex = srcPageIndex,
            detectedColumns = seg.maxDetectedCols,
            wordChunkCount = seg.chunks.size,
            estimatedOutputPages = estimatedPages,
            renderMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            columnSplitNormX = seg.columnSplitNormX,
            previewBitmap = previewBmp,
            sourceBitmap = srcBitmap
        )
    }

    suspend fun reflowPages(
        docId: String,
        sourcePages: List<Pair<Int, Bitmap>>,
        settings: ReflowSettings,
        onProgress: (Float) -> Unit = {}
    ): List<ReflowedPageOutput> = withContext(Dispatchers.Default) {
        val outDir = File(context.cacheDir, "reflow/$docId").apply {
            if (exists()) listFiles()?.forEach { it.delete() }
            mkdirs()
        }

        val outputs = mutableListOf<ReflowedPageOutput>()
        var outputPageCounter = 0
        val total = sourcePages.size.coerceAtLeast(1)

        for ((idx, pair) in sourcePages.withIndex()) {
            val (srcPageIndex, srcBitmap) = pair
            val pageOutputs = reflowSingleSourcePage(
                srcBitmap = srcBitmap,
                srcPageIndex = srcPageIndex,
                startOutputIndex = outputPageCounter,
                outDir = outDir,
                settings = settings
            )
            outputs += pageOutputs
            outputPageCounter += pageOutputs.size
            onProgress((idx + 1).toFloat() / total.toFloat())
        }
        outputs
    }

    suspend fun exportReflowedPdf(
        outputs: List<ReflowedPageOutput>,
        destFile: File
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument().use { doc ->
                for (outPage in outputs) {
                    val bmp = android.graphics.BitmapFactory.decodeFile(outPage.bitmapPath) ?: continue
                    val ptW = bmp.width * 72f / 160f
                    val ptH = bmp.height * 72f / 160f
                    val pdPage = PDPage(PDRectangle(ptW, ptH))
                    doc.addPage(pdPage)

                    val pdImg = LosslessFactory.createFromImage(doc, bmp)
                    PDPageContentStream(doc, pdPage).use { cs ->
                        cs.drawImage(pdImg, 0f, 0f, ptW, ptH)
                    }
                    bmp.recycle()
                }
                doc.save(destFile)
            }
            Unit
        }
    }

    private fun reflowSingleSourcePage(
        srcBitmap: Bitmap,
        srcPageIndex: Int,
        startOutputIndex: Int,
        outDir: File,
        settings: ReflowSettings
    ): List<ReflowedPageOutput> {
        val w = srcBitmap.width
        val h = srcBitmap.height
        val pixels = IntArray(w * h)
        srcBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val luma = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = (r * 77 + g * 150 + b * 29) shr 8
        }

        val inkThreshold = 225
        val contentBounds = findInkBounds(luma, w, h, 0, 0, w, h, inkThreshold)
            ?: return listOf(
                saveBlankReflowPage(outDir, startOutputIndex, srcPageIndex, settings)
            )

        // Recursive XY-Cut: split horizontal sections, then detect column gutters inside each section
        val regions = segmentRegionsXYCut(luma, w, contentBounds, settings.columnMode, inkThreshold)
        val maxDetectedCols = regions.maxOfOrNull { it.detectedColumns } ?: 1

        val chunks = mutableListOf<WordChunk>()
        for (region in regions) {
            chunks += extractChunksFromRegion(luma, w, region.rect, inkThreshold)
        }

        if (chunks.isEmpty()) {
            return listOf(
                saveBlankReflowPage(outDir, startOutputIndex, srcPageIndex, settings)
            )
        }

        // Compose chunks onto target e-reader / mobile pages
        val outW = settings.targetWidthPx
        val outH = settings.targetHeightPx
        val marginX = 56
        val marginY = 64
        val usableW = (outW - marginX * 2).coerceAtLeast(200)
        val wordSpacePx = (14 * settings.zoomScale).roundToInt().coerceIn(8, 36)

        val themedSrc = applyReaderThemeAndContrast(srcBitmap, settings.contrastBoost, settings.readerTheme)

        val resultPages = mutableListOf<ReflowedPageOutput>()
        var currentPageBmp = createThemedPageBitmap(outW, outH, settings.readerTheme)
        var canvas = Canvas(currentPageBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var cursorX = marginX
        var cursorY = marginY
        var currentLineMaxH = 0
        var pageChunks = 0
        var localOutIdx = startOutputIndex

        fun flushPage() {
            val file = File(outDir, "reflow_p${localOutIdx}.png")
            FileOutputStream(file).use { fos ->
                currentPageBmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
            }
            currentPageBmp.recycle()
            resultPages += ReflowedPageOutput(
                outputPageIndex = localOutIdx,
                sourcePageIndex = srcPageIndex,
                detectedColumns = maxDetectedCols,
                wordChunkCount = pageChunks,
                bitmapPath = file.absolutePath
            )
            localOutIdx++
            pageChunks = 0
        }

        for (chunk in chunks) {
            val srcR = chunk.srcRect
            val rawW = srcR.width().coerceAtLeast(1)
            val rawH = srcR.height().coerceAtLeast(1)

            val scale = min(
                settings.zoomScale,
                usableW.toFloat() / rawW.toFloat()
            )
            val drawW = (rawW * scale).roundToInt().coerceAtLeast(1)
            val drawH = (rawH * scale).roundToInt().coerceAtLeast(1)

            if (chunk.isFigure && cursorX > marginX) {
                cursorY += currentLineMaxH + settings.paragraphGapPx
                cursorX = marginX
                currentLineMaxH = 0
            }

            if (cursorX > marginX && cursorX + drawW > outW - marginX) {
                cursorY += currentLineMaxH + settings.lineSpacingPx
                cursorX = marginX
                currentLineMaxH = 0
            }

            if (cursorY + drawH > outH - marginY && pageChunks > 0) {
                flushPage()
                currentPageBmp = createThemedPageBitmap(outW, outH, settings.readerTheme)
                canvas = Canvas(currentPageBmp)
                cursorX = marginX
                cursorY = marginY
                currentLineMaxH = 0
            }

            val dstR = Rect(cursorX, cursorY, cursorX + drawW, cursorY + drawH)
            canvas.drawBitmap(themedSrc, srcR, dstR, paint)
            pageChunks++
            currentLineMaxH = max(currentLineMaxH, drawH)

            if (chunk.isFigure) {
                cursorY += currentLineMaxH + settings.paragraphGapPx
                cursorX = marginX
                currentLineMaxH = 0
            } else if (chunk.isParagraphEnd) {
                cursorY += currentLineMaxH + settings.paragraphGapPx
                cursorX = marginX
                currentLineMaxH = 0
            } else {
                cursorX += drawW + wordSpacePx
            }
        }

        if (pageChunks > 0 || resultPages.isEmpty()) {
            flushPage()
        } else {
            currentPageBmp.recycle()
        }
        themedSrc.recycle()

        return resultPages
    }

    private fun segmentRegionsXYCut(
        luma: IntArray,
        stride: Int,
        bounds: Rect,
        columnMode: ReflowColumnMode,
        threshold: Int
    ): List<BandRegion> {
        if (columnMode == ReflowColumnMode.SINGLE_COLUMN) {
            return listOf(BandRegion(bounds, 1))
        }

        // First split major horizontal bands separated by >= 26px empty height (e.g. full-width title above 2-col body)
        val bandH = bounds.height()
        val rowCounts = IntArray(bandH)
        for (y in bounds.top until bounds.bottom) {
            var count = 0
            val rowOffset = y * stride
            for (x in bounds.left until bounds.right) {
                if (luma[rowOffset + x] < threshold) count++
            }
            rowCounts[y - bounds.top] = count
        }

        val horizontalBands = mutableListOf<Rect>()
        var inBand = false
        var bandStart = 0
        var blankRun = 0
        val majorGapPx = 48

        for (i in rowCounts.indices) {
            if (rowCounts[i] > 0) {
                if (!inBand) {
                    inBand = true
                    bandStart = i
                }
                blankRun = 0
            } else if (inBand) {
                blankRun++
                if (blankRun >= majorGapPx) {
                    val bTop = bounds.top + bandStart
                    val bBot = bounds.top + i - blankRun + 1
                    findInkBounds(luma, stride, 0, bounds.left, bTop, bounds.right, bBot, threshold)?.let {
                        horizontalBands += it
                    }
                    inBand = false
                    blankRun = 0
                }
            }
        }
        if (inBand) {
            findInkBounds(
                luma,
                stride,
                0,
                bounds.left,
                bounds.top + bandStart,
                bounds.right,
                bounds.bottom,
                threshold
            )?.let { horizontalBands += it }
        }

        if (horizontalBands.isEmpty()) horizontalBands += bounds

        val result = mutableListOf<BandRegion>()
        val minGutterPx = if (columnMode == ReflowColumnMode.TWO_COLUMNS) 10 else 18

        for (band in horizontalBands) {
            val splitX = findColumnGutterX(luma, stride, band, minGutterPx, threshold)
            if (splitX != null) {
                val left = findInkBounds(luma, stride, 0, band.left, band.top, splitX, band.bottom, threshold)
                val right = findInkBounds(luma, stride, 0, splitX, band.top, band.right, band.bottom, threshold)
                if (left != null && right != null) {
                    result += BandRegion(left, 2)
                    result += BandRegion(right, 2)
                } else {
                    result += BandRegion(band, 1)
                }
            } else {
                result += BandRegion(band, 1)
            }
        }
        return result
    }

    private fun findColumnGutterX(
        luma: IntArray,
        stride: Int,
        band: Rect,
        minGutterWidth: Int,
        threshold: Int
    ): Int? {
        val w = band.width()
        val h = band.height()
        if (w < 240 || h < 20) return null

        val colInk = IntArray(w)
        for (y in band.top until band.bottom) {
            val rowOffset = y * stride
            for (x in band.left until band.right) {
                if (luma[rowOffset + x] < threshold) {
                    colInk[x - band.left]++
                }
            }
        }

        // Allow 1-2 stray speckles in tall columns
        val noiseTolerance = (h * 0.004f).toInt().coerceAtMost(2)
        val searchStart = (w * 0.30f).toInt()
        val searchEnd = (w * 0.70f).toInt()

        var bestStart = -1
        var bestLen = 0
        var curStart = -1
        var curLen = 0

        for (x in searchStart until searchEnd) {
            if (colInk[x] <= noiseTolerance) {
                if (curStart == -1) curStart = x
                curLen++
                if (curLen > bestLen) {
                    bestLen = curLen
                    bestStart = curStart
                }
            } else {
                curStart = -1
                curLen = 0
            }
        }

        return if (bestLen >= minGutterWidth && bestStart >= 0) {
            band.left + bestStart + bestLen / 2
        } else {
            null
        }
    }

    private fun extractChunksFromRegion(
        luma: IntArray,
        stride: Int,
        region: Rect,
        threshold: Int
    ): List<WordChunk> {
        val h = region.height()
        val rowInk = IntArray(h)
        for (y in region.top until region.bottom) {
            val rowOffset = y * stride
            var c = 0
            for (x in region.left until region.right) {
                if (luma[rowOffset + x] < threshold) c++
            }
            rowInk[y - region.top] = c
        }

        // Slice into horizontal text lines
        val rawLines = mutableListOf<Rect>()
        var inLine = false
        var lineStart = 0
        var emptyRows = 0
        val minLineGap = 3

        for (i in rowInk.indices) {
            if (rowInk[i] > 0) {
                if (!inLine) {
                    inLine = true
                    lineStart = i
                }
                emptyRows = 0
            } else if (inLine) {
                emptyRows++
                if (emptyRows >= minLineGap) {
                    val y0 = region.top + lineStart
                    val y1 = region.top + i - emptyRows + 1
                    if (y1 - y0 >= 4) {
                        rawLines += Rect(region.left, y0, region.right, y1)
                    }
                    inLine = false
                    emptyRows = 0
                }
            }
        }
        if (inLine) {
            val y0 = region.top + lineStart
            if (region.bottom - y0 >= 4) {
                rawLines += Rect(region.left, y0, region.right, region.bottom)
            }
        }

        if (rawLines.isEmpty()) return emptyList()

        val sortedHeights = rawLines.map { it.height() }.sorted()
        val medianLineH = sortedHeights[sortedHeights.size / 2].coerceAtLeast(12)
        val chunks = mutableListOf<WordChunk>()

        for (idx in rawLines.indices) {
            val line = rawLines[idx]
            val gapAfter = if (idx + 1 < rawLines.size) rawLines[idx + 1].top - line.bottom else medianLineH
            val isParaEnd = gapAfter > (medianLineH * 0.72f)

            // Preserve tall diagrams/charts/tables intact instead of slicing mid-graphic
            if (line.height() > medianLineH * 3.1f) {
                val trimmed = findInkBounds(
                    luma, stride, 0, line.left, line.top, line.right, line.bottom, threshold
                ) ?: line
                chunks += WordChunk(
                    srcRect = trimmed,
                    isLineEnd = true,
                    isParagraphEnd = true,
                    isFigure = true
                )
                continue
            }

            // Segment words horizontally along the line
            val lw = line.width()
            val colInk = IntArray(lw)
            for (y in line.top until line.bottom) {
                val rowOffset = y * stride
                for (x in line.left until line.right) {
                    if (luma[rowOffset + x] < threshold) colInk[x - line.left]++
                }
            }

            val wordGapPx = (line.height() * 0.28f).roundToInt().coerceIn(5, 16)
            val wordRects = mutableListOf<Rect>()
            var inWord = false
            var wordStart = 0
            var gapRun = 0

            for (x in colInk.indices) {
                if (colInk[x] > 0) {
                    if (!inWord) {
                        inWord = true
                        wordStart = x
                    }
                    gapRun = 0
                } else if (inWord) {
                    gapRun++
                    if (gapRun >= wordGapPx) {
                        val x0 = line.left + wordStart
                        val x1 = line.left + x - gapRun + 1
                        findInkBounds(luma, stride, 0, x0, line.top, x1, line.bottom, threshold)?.let {
                            wordRects += it
                        }
                        inWord = false
                        gapRun = 0
                    }
                }
            }
            if (inWord) {
                findInkBounds(
                    luma, stride, 0, line.left + wordStart, line.top, line.right, line.bottom, threshold
                )?.let { wordRects += it }
            }

            wordRects.forEachIndexed { wIdx, wRect ->
                val isLastInLine = wIdx == wordRects.lastIndex
                chunks += WordChunk(
                    srcRect = wRect,
                    isLineEnd = isLastInLine,
                    isParagraphEnd = isLastInLine && isParaEnd,
                    isFigure = false
                )
            }
        }

        return chunks
    }

    private fun findInkBounds(
        luma: IntArray,
        stride: Int,
        pad: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        threshold: Int
    ): Rect? {
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (y in top until bottom) {
            val rowOffset = y * stride
            for (x in left until right) {
                if (luma[rowOffset + x] < threshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (minX == Int.MAX_VALUE) return null
        return Rect(
            (minX - pad).coerceAtLeast(left),
            (minY - pad).coerceAtLeast(top),
            (maxX + 1 + pad).coerceAtMost(right),
            (maxY + 1 + pad).coerceAtMost(bottom)
        )
    }

    private fun createThemedPageBitmap(w: Int, h: Int, theme: ReflowReaderTheme): Bitmap {
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            eraseColor(theme.bgArgb)
        }
    }

    private fun applyReaderThemeAndContrast(
        src: Bitmap,
        contrast: Float,
        theme: ReflowReaderTheme
    ): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint()

        val translate = (-0.5f * contrast + 0.5f) * 255f
        val matrix = if (theme == ReflowReaderTheme.NIGHT) {
            // Contrast + invert for crisp dark slate reading
            ColorMatrix(
                floatArrayOf(
                    -contrast, 0f, 0f, 0f, 255f - translate,
                    0f, -contrast, 0f, 0f, 255f - translate,
                    0f, 0f, -contrast, 0f, 255f - translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        } else {
            val cm = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            if (theme == ReflowReaderTheme.SEPIA) {
                val sepiaTint = ColorMatrix().apply {
                    setScale(0.96f, 0.92f, 0.84f, 1f)
                }
                cm.postConcat(sepiaTint)
            }
            cm
        }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun saveBlankReflowPage(
        outDir: File,
        outputIndex: Int,
        srcPageIndex: Int,
        settings: ReflowSettings
    ): ReflowedPageOutput {
        val bmp = createThemedPageBitmap(settings.targetWidthPx, settings.targetHeightPx, settings.readerTheme)
        val file = File(outDir, "reflow_p${outputIndex}.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        bmp.recycle()
        return ReflowedPageOutput(
            outputPageIndex = outputIndex,
            sourcePageIndex = srcPageIndex,
            detectedColumns = 1,
            wordChunkCount = 0,
            bitmapPath = file.absolutePath
        )
    }
}
