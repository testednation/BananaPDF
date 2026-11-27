package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import com.example.model.NUpCellRect
import com.example.model.NUpConfig
import com.example.model.NUpFlowOrder
import com.example.model.NUpMode
import com.example.model.NUpOrientation
import com.example.model.PhotoScaleMode
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Engine for N-Up PDF page imposition and Repeat-Photo-Across-Page sheet generation,
 * paired with a fast, geometry-accurate live preview bitmap renderer.
 */
class PdfNUpEngine(private val context: Context) {

    /**
     * Copies a picked image URI into app-private storage so both the live preview and
     * saved repeatable actions can reload it reliably in the future without storage permissions.
     */
    suspend fun importPhotoToLocalCache(uri: Uri, targetDir: File): File = withContext(Dispatchers.IO) {
        targetDir.mkdirs()
        val destFile = File(targetDir, "photo_${System.currentTimeMillis()}.jpg")
        val decoded = decodeSampledBitmapFromUri(uri, maxDimensionPx = 2048)
            ?: error("Could not decode selected photo.")
        try {
            FileOutputStream(destFile).use { fos ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
        } finally {
            decoded.recycle()
        }
        destFile
    }

    suspend fun loadPreviewPhotoBitmap(filePath: String, maxDimensionPx: Int = 900): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = File(filePath)
            if (!file.exists()) return@withContext null
            decodeSampledBitmapFromFile(file, maxDimensionPx)
        }

    /**
     * Renders a crisp live preview bitmap representing sheet 1 of the configured N-Up or
     * Repeat Photo layout, including margins, gutters, cell borders, cut marks, rotation,
     * and fit/fill scaling.
     */
    suspend fun renderLivePreviewBitmap(
        config: NUpConfig,
        pdfPageThumbnails: List<Bitmap>,
        currentPdfPageIndex: Int,
        photoBitmap: Bitmap?,
        previewMaxEdgePx: Int = 900
    ): Bitmap = withContext(Dispatchers.Default) {
        val (sheetW, sheetH) = resolveSheetDimensionsPt(config)
        val scale = previewMaxEdgePx.toFloat() / max(sheetW, sheetH).coerceAtLeast(1f)
        val bmpW = (sheetW * scale).roundToInt().coerceAtLeast(160)
        val bmpH = (sheetH * scale).roundToInt().coerceAtLeast(160)

        val out = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.WHITE)
        val canvas = Canvas(out)

        val cells = computeCellRects(config)
        val activeSlotCount = when (config.mode) {
            NUpMode.REPEAT_PHOTO -> config.effectiveRepeatCount
            NUpMode.PDF_PAGES_NUP -> {
                if (config.repeatSinglePdfPage) {
                    config.effectiveRepeatCount
                } else {
                    val available = pdfPageThumbnails.size.coerceAtLeast(1)
                    min(config.cellsPerSheet, available)
                }
            }
        }

        // Subtle printable margin guide
        val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 30, 58, 95)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
        val mPx = config.marginPt.coerceAtLeast(0f) * scale
        if (mPx > 1f) {
            canvas.drawRect(mPx, mPx, bmpW - mPx, bmpH - mPx, marginPaint)
        }

        val rotatedPhoto = if (config.mode == NUpMode.REPEAT_PHOTO && photoBitmap != null) {
            rotateBitmapIfNeeded(photoBitmap, config.photoRotationDegrees)
        } else {
            null
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 45, 58, 75)
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        val emptyCellFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(24, 30, 58, 95)
            style = Paint.Style.FILL
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 20, 34, 54)
            style = Paint.Style.FILL
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (bmpW * 0.028f).coerceIn(14f, 24f)
            textAlign = Paint.Align.CENTER
        }
        val cutMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(195, 192, 57, 43)
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        try {
            for ((idx, cell) in cells.withIndex()) {
                val destRect = RectF(
                    cell.leftPt * scale,
                    cell.topPt * scale,
                    (cell.leftPt + cell.widthPt) * scale,
                    (cell.topPt + cell.heightPt) * scale
                )

                val isPopulated = idx < activeSlotCount
                if (!isPopulated) {
                    canvas.drawRect(destRect, emptyCellFill)
                    if (config.drawCellBorders) {
                        canvas.drawRect(destRect, borderPaint)
                    }
                    continue
                }

                when (config.mode) {
                    NUpMode.REPEAT_PHOTO -> {
                        if (rotatedPhoto != null && !rotatedPhoto.isRecycled) {
                            drawBitmapIntoCell(
                                canvas = canvas,
                                bitmap = rotatedPhoto,
                                destRect = destRect,
                                scaleMode = config.photoScaleMode,
                                paint = bitmapPaint
                            )
                        } else {
                            canvas.drawRect(destRect, emptyCellFill)
                            canvas.drawText(
                                "Photo #${idx + 1}",
                                destRect.centerX(),
                                destRect.centerY() + badgeTextPaint.textSize * 0.35f,
                                Paint(badgeTextPaint).apply { color = Color.rgb(74, 92, 114) }
                            )
                        }
                    }
                    NUpMode.PDF_PAGES_NUP -> {
                        val pageIdx = if (config.repeatSinglePdfPage) {
                            currentPdfPageIndex.coerceIn(0, (pdfPageThumbnails.size - 1).coerceAtLeast(0))
                        } else {
                            idx
                        }
                        val pageBmp = pdfPageThumbnails.getOrNull(pageIdx)
                        if (pageBmp != null && !pageBmp.isRecycled) {
                            drawBitmapIntoCell(
                                canvas = canvas,
                                bitmap = pageBmp,
                                destRect = destRect,
                                scaleMode = PhotoScaleMode.FIT,
                                paint = bitmapPaint
                            )
                        } else {
                            canvas.drawRect(destRect, emptyCellFill)
                        }

                        // Small page label pill in top-left corner of cell
                        val label = "P${pageIdx + 1}"
                        val pillW = badgeTextPaint.measureText(label) + 14f
                        val pillH = badgeTextPaint.textSize + 8f
                        val pillRect = RectF(
                            destRect.left + 6f,
                            destRect.top + 6f,
                            (destRect.left + 6f + pillW).coerceAtMost(destRect.right - 4f),
                            (destRect.top + 6f + pillH).coerceAtMost(destRect.bottom - 4f)
                        )
                        canvas.drawRoundRect(pillRect, 6f, 6f, badgeBgPaint)
                        canvas.drawText(
                            label,
                            pillRect.centerX(),
                            pillRect.centerY() + badgeTextPaint.textSize * 0.34f,
                            badgeTextPaint
                        )
                    }
                }

                if (config.drawCellBorders) {
                    canvas.drawRect(destRect, borderPaint)
                }
                if (config.drawCutMarks) {
                    drawPreviewCutMarks(canvas, destRect, cutMarkPaint, markLen = (8f * scale).coerceIn(6f, 16f))
                }
            }
        } finally {
            if (rotatedPhoto != null && rotatedPhoto !== photoBitmap && !rotatedPhoto.isRecycled) {
                rotatedPhoto.recycle()
            }
        }

        out
    }

    /**
     * Generates a real N-Up PDF document from [sourcePdfFile] and writes it to [outputFile].
     * Supports both multi-page N-Up imposition (arranging sequential pages onto fewer sheets)
     * and single-page repeat mode (tiling [selectedPageIndex] across one sheet).
     */
    suspend fun generateNUpPdf(
        sourcePdfFile: File,
        config: NUpConfig,
        selectedPageIndex: Int,
        outputFile: File,
        onProgress: (Float) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val (sheetW, sheetH) = resolveSheetDimensionsPt(config)
            val cells = computeCellRects(config)
            val cellsPerSheet = cells.size.coerceAtLeast(1)

            PdfPasswordSession.loadDocument(sourcePdfFile).use { srcDoc ->
                val srcPageCount = srcDoc.numberOfPages
                if (srcPageCount <= 0) error("Source PDF has no pages.")
                val renderer = PDFRenderer(srcDoc)

                val renderDpi = when {
                    cellsPerSheet >= 9 -> 130f
                    cellsPerSheet >= 4 -> 160f
                    else -> 200f
                }

                val outDoc = PDDocument()
                try {
                    if (config.repeatSinglePdfPage) {
                        val safePageIdx = selectedPageIndex.coerceIn(0, srcPageCount - 1)
                        val count = config.effectiveRepeatCount
                        val pageBmp = renderer.renderImageWithDPI(safePageIdx, renderDpi, ImageType.RGB)
                        val pdImage = try {
                            JPEGFactory.createFromImage(outDoc, pageBmp, 0.90f)
                        } finally {
                            pageBmp.recycle()
                        }

                        val outPage = PDPage(PDRectangle(sheetW, sheetH))
                        outDoc.addPage(outPage)
                        PDPageContentStream(outDoc, outPage).use { cs ->
                            for (slotIdx in 0 until count) {
                                val cell = cells[slotIdx]
                                drawPdImageFitInCell(cs, pdImage, cell, sheetH)
                                drawPdfCellDecorations(cs, cell, sheetH, config)
                            }
                        }
                        onProgress(1f)
                    } else {
                        val totalSheets = ceil(srcPageCount.toDouble() / cellsPerSheet.toDouble()).toInt().coerceAtLeast(1)
                        for (sheetIdx in 0 until totalSheets) {
                            val outPage = PDPage(PDRectangle(sheetW, sheetH))
                            outDoc.addPage(outPage)
                            val startPage = sheetIdx * cellsPerSheet
                            val endPage = min(startPage + cellsPerSheet, srcPageCount)

                            PDPageContentStream(outDoc, outPage).use { cs ->
                                for (srcIdx in startPage until endPage) {
                                    val cell = cells[srcIdx - startPage]
                                    val pageBmp = renderer.renderImageWithDPI(srcIdx, renderDpi, ImageType.RGB)
                                    val pdImage = try {
                                        JPEGFactory.createFromImage(outDoc, pageBmp, 0.88f)
                                    } finally {
                                        pageBmp.recycle()
                                    }
                                    drawPdImageFitInCell(cs, pdImage, cell, sheetH)
                                    drawPdfCellDecorations(cs, cell, sheetH, config)
                                }
                            }
                            onProgress((sheetIdx + 1).toFloat() / totalSheets.toFloat())
                        }
                    }

                    outputFile.parentFile?.mkdirs()
                    outDoc.save(outputFile)
                    outDoc.numberOfPages
                } finally {
                    outDoc.close()
                }
            }
        }
    }

    /**
     * Generates a single-sheet PDF repeating the photo at [photoFile] across the configured
     * N-Up grid with Fit or Fill-Crop scaling, rotation, margins, gutters, borders, and cut marks.
     */
    suspend fun generateRepeatedPhotoPdf(
        photoFile: File,
        config: NUpConfig,
        outputFile: File
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!photoFile.exists()) error("Selected photo file is unavailable.")
            val rawBmp = decodeSampledBitmapFromFile(photoFile, maxDimensionPx = 2200)
                ?: error("Could not decode photo for PDF export.")

            val rotated = rotateBitmapIfNeeded(rawBmp, config.photoRotationDegrees)
            if (rotated !== rawBmp) rawBmp.recycle()

            val (sheetW, sheetH) = resolveSheetDimensionsPt(config)
            val cells = computeCellRects(config)
            val repeatCount = config.effectiveRepeatCount
            val sampleCell = cells.first()

            val preparedBmp = if (config.photoScaleMode == PhotoScaleMode.FILL_CROP) {
                centerCropBitmapToAspect(rotated, sampleCell.widthPt / sampleCell.heightPt.coerceAtLeast(1f)).also {
                    if (it !== rotated) rotated.recycle()
                }
            } else {
                rotated
            }

            val outDoc = PDDocument()
            try {
                // Embed image once and reuse XObject across every repeated cell for tiny, fast PDFs!
                val pdImage = try {
                    JPEGFactory.createFromImage(outDoc, preparedBmp, 0.92f)
                } finally {
                    if (!preparedBmp.isRecycled) preparedBmp.recycle()
                }

                val outPage = PDPage(PDRectangle(sheetW, sheetH))
                outDoc.addPage(outPage)
                PDPageContentStream(outDoc, outPage).use { cs ->
                    for (slotIdx in 0 until repeatCount) {
                        val cell = cells[slotIdx]
                        if (config.photoScaleMode == PhotoScaleMode.FILL_CROP) {
                            val pdfBottomY = sheetH - (cell.topPt + cell.heightPt)
                            cs.drawImage(pdImage, cell.leftPt, pdfBottomY, cell.widthPt, cell.heightPt)
                        } else {
                            drawPdImageFitInCell(cs, pdImage, cell, sheetH)
                        }
                        drawPdfCellDecorations(cs, cell, sheetH, config)
                    }
                }
                outputFile.parentFile?.mkdirs()
                outDoc.save(outputFile)
                1
            } finally {
                outDoc.close()
            }
        }
    }

    private fun drawPdImageFitInCell(
        cs: PDPageContentStream,
        image: com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject,
        cell: NUpCellRect,
        sheetHeightPt: Float
    ) {
        val imgW = image.width.toFloat().coerceAtLeast(1f)
        val imgH = image.height.toFloat().coerceAtLeast(1f)
        val scale = min(cell.widthPt / imgW, cell.heightPt / imgH)
        val drawW = imgW * scale
        val drawH = imgH * scale
        val drawX = cell.leftPt + (cell.widthPt - drawW) * 0.5f
        val pdfCellBottom = sheetHeightPt - (cell.topPt + cell.heightPt)
        val drawY = pdfCellBottom + (cell.heightPt - drawH) * 0.5f
        cs.drawImage(image, drawX, drawY, drawW, drawH)
    }

    private fun drawPdfCellDecorations(
        cs: PDPageContentStream,
        cell: NUpCellRect,
        sheetHeightPt: Float,
        config: NUpConfig
    ) {
        val pdfBottom = sheetHeightPt - (cell.topPt + cell.heightPt)
        val pdfTop = sheetHeightPt - cell.topPt
        val pdfLeft = cell.leftPt
        val pdfRight = cell.leftPt + cell.widthPt

        if (config.drawCellBorders) {
            cs.saveGraphicsState()
            cs.setStrokingColor(0.75f, 0.78f, 0.82f)
            cs.setLineWidth(0.6f)
            cs.addRect(pdfLeft, pdfBottom, cell.widthPt, cell.heightPt)
            cs.stroke()
            cs.restoreGraphicsState()
        }

        if (config.drawCutMarks) {
            val mark = 6f
            cs.saveGraphicsState()
            cs.setStrokingColor(0.72f, 0.22f, 0.18f)
            cs.setLineWidth(0.55f)
            // Top-left
            cs.moveTo(pdfLeft - mark, pdfTop); cs.lineTo(pdfLeft, pdfTop)
            cs.moveTo(pdfLeft, pdfTop); cs.lineTo(pdfLeft, pdfTop + mark)
            // Top-right
            cs.moveTo(pdfRight, pdfTop); cs.lineTo(pdfRight + mark, pdfTop)
            cs.moveTo(pdfRight, pdfTop); cs.lineTo(pdfRight, pdfTop + mark)
            // Bottom-left
            cs.moveTo(pdfLeft - mark, pdfBottom); cs.lineTo(pdfLeft, pdfBottom)
            cs.moveTo(pdfLeft, pdfBottom - mark); cs.lineTo(pdfLeft, pdfBottom)
            // Bottom-right
            cs.moveTo(pdfRight, pdfBottom); cs.lineTo(pdfRight + mark, pdfBottom)
            cs.moveTo(pdfRight, pdfBottom - mark); cs.lineTo(pdfRight, pdfBottom)
            cs.stroke()
            cs.restoreGraphicsState()
        }
    }

    private fun drawBitmapIntoCell(
        canvas: Canvas,
        bitmap: Bitmap,
        destRect: RectF,
        scaleMode: PhotoScaleMode,
        paint: Paint
    ) {
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        if (scaleMode == PhotoScaleMode.FILL_CROP) {
            val cellAspect = destRect.width() / destRect.height().coerceAtLeast(1f)
            val bmpAspect = bw / bh
            val srcRect = if (bmpAspect > cellAspect) {
                val cropW = (bh * cellAspect).roundToInt().coerceIn(1, bitmap.width)
                val left = ((bitmap.width - cropW) / 2).coerceAtLeast(0)
                Rect(left, 0, left + cropW, bitmap.height)
            } else {
                val cropH = (bw / cellAspect).roundToInt().coerceIn(1, bitmap.height)
                val top = ((bitmap.height - cropH) / 2).coerceAtLeast(0)
                Rect(0, top, bitmap.width, top + cropH)
            }
            canvas.drawBitmap(bitmap, srcRect, destRect, paint)
        } else {
            val scale = min(destRect.width() / bw, destRect.height() / bh)
            val dw = bw * scale
            val dh = bh * scale
            val dl = destRect.left + (destRect.width() - dw) * 0.5f
            val dt = destRect.top + (destRect.height() - dh) * 0.5f
            canvas.drawBitmap(bitmap, null, RectF(dl, dt, dl + dw, dt + dh), paint)
        }
    }

    private fun drawPreviewCutMarks(canvas: Canvas, r: RectF, paint: Paint, markLen: Float) {
        // Top-left
        canvas.drawLine(r.left - markLen, r.top, r.left, r.top, paint)
        canvas.drawLine(r.left, r.top - markLen, r.left, r.top, paint)
        // Top-right
        canvas.drawLine(r.right, r.top, r.right + markLen, r.top, paint)
        canvas.drawLine(r.right, r.top - markLen, r.right, r.top, paint)
        // Bottom-left
        canvas.drawLine(r.left - markLen, r.bottom, r.left, r.bottom, paint)
        canvas.drawLine(r.left, r.bottom, r.left, r.bottom + markLen, paint)
        // Bottom-right
        canvas.drawLine(r.right, r.bottom, r.right + markLen, r.bottom, paint)
        canvas.drawLine(r.right, r.bottom, r.right, r.bottom + markLen, paint)
    }

    private fun rotateBitmapIfNeeded(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val m = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    private fun centerCropBitmapToAspect(source: Bitmap, targetAspect: Float): Bitmap {
        val bw = source.width.toFloat().coerceAtLeast(1f)
        val bh = source.height.toFloat().coerceAtLeast(1f)
        val bmpAspect = bw / bh
        if (kotlin.math.abs(bmpAspect - targetAspect) < 0.01f) return source
        val cropW: Int
        val cropH: Int
        val left: Int
        val top: Int
        if (bmpAspect > targetAspect) {
            cropH = source.height
            cropW = (bh * targetAspect).roundToInt().coerceIn(1, source.width)
            left = ((source.width - cropW) / 2).coerceAtLeast(0)
            top = 0
        } else {
            cropW = source.width
            cropH = (bw / targetAspect).roundToInt().coerceIn(1, source.height)
            left = 0
            top = ((source.height - cropH) / 2).coerceAtLeast(0)
        }
        return Bitmap.createBitmap(source, left, top, cropW, cropH)
    }

    private fun decodeSampledBitmapFromUri(uri: Uri, maxDimensionPx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val sample = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    private fun decodeSampledBitmapFromFile(file: File, maxDimensionPx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val sample = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while (max(width / sample, height / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    companion object {
        /**
         * Returns the target sheet (widthPt, heightPt) respecting [NUpConfig.pageSize] and [NUpConfig.orientation].
         */
        fun resolveSheetDimensionsPt(config: NUpConfig): Pair<Float, Float> {
            val baseW = config.pageSize.widthPt
            val baseH = config.pageSize.heightPt
            return when (config.orientation) {
                NUpOrientation.PORTRAIT -> min(baseW, baseH) to max(baseW, baseH)
                NUpOrientation.LANDSCAPE -> max(baseW, baseH) to min(baseW, baseH)
            }
        }

        /**
         * Computes exact ordered [NUpCellRect] grid positions in top-down PDF points
         * matching [NUpConfig.columns], [NUpConfig.rows], [NUpConfig.marginPt], [NUpConfig.gutterPt],
         * and [NUpConfig.flowOrder].
         */
        fun computeCellRects(config: NUpConfig): List<NUpCellRect> {
            val cols = config.columns.coerceIn(1, 6)
            val rows = config.rows.coerceIn(1, 8)
            val (sheetW, sheetH) = resolveSheetDimensionsPt(config)
            val maxMargin = min(sheetW, sheetH) * 0.25f
            val margin = config.marginPt.coerceIn(0f, maxMargin)
            val gutter = config.gutterPt.coerceIn(0f, 72f)

            val usableW = (sheetW - margin * 2f - gutter * (cols - 1)).coerceAtLeast(cols * 12f)
            val usableH = (sheetH - margin * 2f - gutter * (rows - 1)).coerceAtLeast(rows * 12f)
            val cellW = usableW / cols.toFloat()
            val cellH = usableH / rows.toFloat()

            val result = ArrayList<NUpCellRect>(cols * rows)
            var slot = 0
            when (config.flowOrder) {
                NUpFlowOrder.ROW_MAJOR -> {
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            result += NUpCellRect(
                                leftPt = margin + c * (cellW + gutter),
                                topPt = margin + r * (cellH + gutter),
                                widthPt = cellW,
                                heightPt = cellH,
                                row = r,
                                col = c,
                                slotIndex = slot++
                            )
                        }
                    }
                }
                NUpFlowOrder.COLUMN_MAJOR -> {
                    for (c in 0 until cols) {
                        for (r in 0 until rows) {
                            result += NUpCellRect(
                                leftPt = margin + c * (cellW + gutter),
                                topPt = margin + r * (cellH + gutter),
                                widthPt = cellW,
                                heightPt = cellH,
                                row = r,
                                col = c,
                                slotIndex = slot++
                            )
                        }
                    }
                }
            }
            return result
        }
    }
}
