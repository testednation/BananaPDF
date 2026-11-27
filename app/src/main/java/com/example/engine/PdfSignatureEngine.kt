package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import com.example.model.PlacedSignature
import com.example.model.SavedSignature
import com.example.model.SignatureSourceType
import com.example.model.SignatureStroke
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure JSON codec for [SavedSignature] library persistence.
 */
object SignatureLibraryCodec {

    fun encode(items: List<SavedSignature>): String {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("label", item.label)
                put("imagePath", item.imagePath)
                put("sourceType", item.sourceType.name)
                put("aspectRatio", item.aspectRatio.toDouble())
                put("createdAtMillis", item.createdAtMillis)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(rawJson: String?): List<SavedSignature> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val imagePath = obj.optString("imagePath").takeIf { it.isNotBlank() } ?: continue
                    val label = obj.optString("label").ifBlank { "Signature" }
                    val source = SignatureSourceType.entries.firstOrNull {
                        it.name == obj.optString("sourceType")
                    } ?: SignatureSourceType.DRAWN
                    val aspect = obj.optDouble("aspectRatio", 2.6).toFloat().coerceIn(0.4f, 8.0f)
                    add(
                        SavedSignature(
                            id = id,
                            label = label,
                            imagePath = imagePath,
                            sourceType = source,
                            aspectRatio = aspect,
                            createdAtMillis = obj.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Manages the user's reusable saved signatures (drawn on pad or uploaded from photos),
 * including transparent PNG rendering, paper-background removal, and tight auto-cropping.
 */
class SignatureRepository(private val context: Context) {

    private val signaturesDir: File
        get() = File(context.filesDir, "signatures").apply { mkdirs() }

    private val indexFile: File
        get() = File(signaturesDir, "signatures_index.json")

    suspend fun loadSavedSignatures(): List<SavedSignature> = withContext(Dispatchers.IO) {
        if (!indexFile.exists()) return@withContext emptyList()
        val raw = runCatching { indexFile.readText() }.getOrNull()
        val decoded = SignatureLibraryCodec.decode(raw)
            .filter { File(it.imagePath).exists() && File(it.imagePath).length() > 0L }
            .sortedByDescending { it.createdAtMillis }
        decoded
    }

    suspend fun saveDrawnSignature(
        strokes: List<SignatureStroke>,
        canvasWidthPx: Int = 1080,
        canvasHeightPx: Int = 460,
        label: String = "Drawn Signature"
    ): Result<SavedSignature> = withContext(Dispatchers.IO) {
        runCatching {
            val validStrokes = strokes.filter { it.points.isNotEmpty() }
            if (validStrokes.isEmpty()) {
                error("Draw a signature before saving.")
            }
            val safeW = canvasWidthPx.coerceIn(400, 1800)
            val safeH = canvasHeightPx.coerceIn(200, 900)
            val rendered = renderStrokesToBitmap(validStrokes, safeW, safeH)
            val trimmed = trimTransparentBounds(rendered, paddingPx = 20)
            if (trimmed !== rendered) rendered.recycle()
            persistSignatureBitmap(
                bitmap = trimmed,
                label = label.trim().ifBlank { "Drawn Signature" },
                sourceType = SignatureSourceType.DRAWN
            ).also {
                trimmed.recycle()
            }
        }
    }

    suspend fun importSignatureImageFromUri(
        uri: Uri,
        label: String = "Uploaded Signature",
        removeWhiteBackground: Boolean = true,
        backgroundThreshold: Int = 228
    ): Result<SavedSignature> = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = decodeSampledBitmapFromUri(uri, maxEdgePx = 1400)
                ?: error("Unable to decode the selected signature image.")
            try {
                processAndPersistUploadedBitmap(
                    sourceBitmap = decoded,
                    label = label,
                    removeWhiteBackground = removeWhiteBackground,
                    backgroundThreshold = backgroundThreshold
                )
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        }
    }

    suspend fun importSignatureBitmap(
        sourceBitmap: Bitmap,
        label: String = "Uploaded Signature",
        removeWhiteBackground: Boolean = true,
        backgroundThreshold: Int = 228
    ): Result<SavedSignature> = withContext(Dispatchers.IO) {
        runCatching {
            processAndPersistUploadedBitmap(
                sourceBitmap = sourceBitmap,
                label = label,
                removeWhiteBackground = removeWhiteBackground,
                backgroundThreshold = backgroundThreshold
            )
        }
    }

    suspend fun preparePreviewBitmapFromUri(
        uri: Uri,
        removeWhiteBackground: Boolean,
        backgroundThreshold: Int = 228
    ): Bitmap? = withContext(Dispatchers.IO) {
        val raw = decodeSampledBitmapFromUri(uri, maxEdgePx = 960) ?: return@withContext null
        val processed = if (removeWhiteBackground) {
            removeLightBackground(raw, threshold = backgroundThreshold).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
        val trimmed = trimTransparentBounds(processed, paddingPx = 14)
        if (trimmed !== processed) processed.recycle()
        trimmed
    }

    suspend fun deleteSignature(signatureId: String): List<SavedSignature> = withContext(Dispatchers.IO) {
        val current = loadSavedSignatures()
        val target = current.firstOrNull { it.id == signatureId }
        target?.let { runCatching { File(it.imagePath).delete() } }
        val updated = current.filterNot { it.id == signatureId }
        saveIndex(updated)
        updated
    }

    private fun processAndPersistUploadedBitmap(
        sourceBitmap: Bitmap,
        label: String,
        removeWhiteBackground: Boolean,
        backgroundThreshold: Int
    ): SavedSignature {
        val scaled = scaleDownIfNeeded(sourceBitmap, maxEdgePx = 1400)
        val processed = if (removeWhiteBackground) {
            removeLightBackground(scaled, threshold = backgroundThreshold)
        } else {
            scaled.copy(Bitmap.Config.ARGB_8888, false)
        }
        if (scaled !== sourceBitmap && scaled !== processed) {
            scaled.recycle()
        }
        val trimmed = trimTransparentBounds(processed, paddingPx = 16)
        if (trimmed !== processed) processed.recycle()
        return persistSignatureBitmap(
            bitmap = trimmed,
            label = label.trim().ifBlank { "Uploaded Signature" },
            sourceType = SignatureSourceType.UPLOADED_IMAGE
        ).also {
            trimmed.recycle()
        }
    }

    private fun persistSignatureBitmap(
        bitmap: Bitmap,
        label: String,
        sourceType: SignatureSourceType
    ): SavedSignature {
        val id = "sig_${UUID.randomUUID().toString().take(10)}"
        val outFile = File(signaturesDir, "$id.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f))
            .coerceIn(0.45f, 7.5f)
        val entry = SavedSignature(
            id = id,
            label = label,
            imagePath = outFile.absolutePath,
            sourceType = sourceType,
            aspectRatio = aspect,
            createdAtMillis = System.currentTimeMillis()
        )
        val existing = if (indexFile.exists()) {
            SignatureLibraryCodec.decode(runCatching { indexFile.readText() }.getOrNull())
                .filter { File(it.imagePath).exists() }
        } else {
            emptyList()
        }
        saveIndex(listOf(entry) + existing)
        return entry
    }

    private fun saveIndex(items: List<SavedSignature>) {
        val tmp = File(signaturesDir, "signatures_index.json.tmp")
        tmp.writeText(SignatureLibraryCodec.encode(items))
        if (!tmp.renameTo(indexFile)) {
            tmp.copyTo(indexFile, overwrite = true)
            tmp.delete()
        }
    }

    private fun decodeSampledBitmapFromUri(uri: Uri, maxEdgePx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null
        var sample = 1
        while (max(rawW / sample, rawH / sample) > maxEdgePx * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null
        val scaled = scaleDownIfNeeded(raw, maxEdgePx)
        if (scaled !== raw) raw.recycle()
        return scaled
    }

    companion object {
        /**
         * Renders normalized drawing-pad strokes with smooth quadratic Bézier curves onto
         * a transparent ARGB_8888 [Bitmap].
         */
        fun renderStrokesToBitmap(
            strokes: List<SignatureStroke>,
            widthPx: Int,
            heightPx: Int
        ): Bitmap {
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.TRANSPARENT)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            for (stroke in strokes) {
                if (stroke.points.isEmpty()) continue
                paint.color = stroke.colorArgb
                paint.strokeWidth = stroke.strokeWidthPx.coerceIn(2f, 32f)

                if (stroke.points.size == 1) {
                    val p = stroke.points.first()
                    val dotPaint = Paint(paint).apply { style = Paint.Style.FILL }
                    canvas.drawCircle(p.x * widthPx, p.y * heightPx, paint.strokeWidth * 0.55f, dotPaint)
                    continue
                }

                val path = Path()
                val p0 = stroke.points.first()
                path.moveTo(p0.x * widthPx, p0.y * heightPx)
                for (i in 1 until stroke.points.size) {
                    val prev = stroke.points[i - 1]
                    val curr = stroke.points[i]
                    val prevX = prev.x * widthPx
                    val prevY = prev.y * heightPx
                    val currX = curr.x * widthPx
                    val currY = curr.y * heightPx
                    val midX = (prevX + currX) * 0.5f
                    val midY = (prevY + currY) * 0.5f
                    if (i == 1) {
                        path.lineTo(midX, midY)
                    } else {
                        path.quadTo(prevX, prevY, midX, midY)
                    }
                }
                val last = stroke.points.last()
                path.lineTo(last.x * widthPx, last.y * heightPx)
                canvas.drawPath(path, paint)
            }
            return bitmap
        }

        /**
         * Removes bright/paper backgrounds from scanned or photographed signatures so the
         * handwritten ink overlays transparently on PDF pages.
         */
        fun removeLightBackground(source: Bitmap, threshold: Int = 228): Bitmap {
            val w = source.width
            val h = source.height
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)

            val safeThreshold = threshold.coerceIn(150, 250)
            val featherBand = 48f

            for (i in pixels.indices) {
                val px = pixels[i]
                val origAlpha = Color.alpha(px)
                if (origAlpha == 0) continue

                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)

                val luma = (0.299f * r + 0.587f * g + 0.114f * b)
                val maxCh = max(r, max(g, b))
                val minCh = min(r, min(g, b))
                val chroma = maxCh - minCh

                // Neutral light paper pixels become transparent; colored ink stays opaque
                if (luma >= safeThreshold && chroma < 38) {
                    pixels[i] = Color.TRANSPARENT
                } else if (luma > safeThreshold - featherBand && chroma < 46) {
                    val t = ((safeThreshold - luma) / featherBand).coerceIn(0f, 1f)
                    val newAlpha = (origAlpha * t).roundToInt().coerceIn(0, 255)
                    pixels[i] = Color.argb(newAlpha, r, g, b)
                }
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        }

        /**
         * Auto-crops transparent margin around a signature bitmap while preserving [paddingPx].
         */
        fun trimTransparentBounds(source: Bitmap, paddingPx: Int = 16): Bitmap {
            val w = source.width
            val h = source.height
            if (w <= 2 || h <= 2) return source
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)

            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1

            for (y in 0 until h) {
                val rowOffset = y * w
                for (x in 0 until w) {
                    val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                    if (alpha > 14) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }

            if (maxX < minX || maxY < minY) {
                return source.copy(Bitmap.Config.ARGB_8888, false)
            }

            val left = (minX - paddingPx).coerceAtLeast(0)
            val top = (minY - paddingPx).coerceAtLeast(0)
            val right = (maxX + paddingPx + 1).coerceAtMost(w)
            val bottom = (maxY + paddingPx + 1).coerceAtMost(h)
            val cropW = (right - left).coerceAtLeast(4)
            val cropH = (bottom - top).coerceAtLeast(4)

            return Bitmap.createBitmap(source, left, top, cropW, cropH)
        }

        private fun scaleDownIfNeeded(source: Bitmap, maxEdgePx: Int): Bitmap {
            val maxDim = max(source.width, source.height)
            if (maxDim <= maxEdgePx) return source
            val scale = maxEdgePx.toFloat() / maxDim.toFloat()
            val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(source, targetW, targetH, true)
        }
    }
}

/**
 * PDFBox-Android engine that permanently embeds drawn or uploaded signature images,
 * optional date/signer stamps, and PDF signature audit metadata onto PDF pages.
 */
class PdfSignatureEngine(context: Context) {

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    /**
     * Embeds all [placements] into [sourcePdf] and writes the signed PDF to [outputPdf].
     * Supports atomic in-place updates when [outputPdf] equals [sourcePdf], as well as
     * unlocked password-protected PDFs via [PdfPasswordSession].
     *
     * @return number of signatures embedded into the output PDF.
     */
    suspend fun applySignaturesToPdf(
        sourcePdf: File,
        outputPdf: File,
        placements: List<PlacedSignature>,
        signerName: String = ""
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourcePdf.exists()) error("Source PDF not found.")
            if (placements.isEmpty()) error("Place at least one signature on a page first.")

            val sameTarget = runCatching {
                sourcePdf.canonicalPath == outputPdf.canonicalPath
            }.getOrDefault(sourcePdf.absolutePath == outputPdf.absolutePath)

            val writeTarget = if (sameTarget) {
                File(outputPdf.parentFile, "${outputPdf.name}.sign.tmp")
            } else {
                outputPdf.parentFile?.mkdirs()
                outputPdf
            }

            var embeddedCount = 0
            val signedDateDisplay = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date())
            val signedIsoTimestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())

            PdfPasswordSession.loadDocument(sourcePdf).use { doc ->
                val grouped = placements.groupBy { it.pageIndex }

                for ((pageIdx, pagePlacements) in grouped) {
                    if (pageIdx !in 0 until doc.numberOfPages) continue
                    val page = doc.getPage(pageIdx)
                    val box = page.cropBox ?: page.mediaBox
                    val rotation = ((page.rotation % 360) + 360) % 360
                    val isQuarterTurn = rotation == 90 || rotation == 270
                    val visW = if (isQuarterTurn) box.height else box.width
                    val visH = if (isQuarterTurn) box.width else box.height

                    val uprightToRawMatrix = when (rotation) {
                        90 -> Matrix(0f, 1f, -1f, 0f, box.upperRightX, box.lowerLeftY)
                        180 -> Matrix(-1f, 0f, 0f, -1f, box.upperRightX, box.upperRightY)
                        270 -> Matrix(0f, -1f, 1f, 0f, box.lowerLeftX, box.upperRightY)
                        else -> Matrix(1f, 0f, 0f, 1f, box.lowerLeftX, box.lowerLeftY)
                    }

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        for (placement in pagePlacements) {
                            val imgFile = File(placement.imagePath)
                            if (!imgFile.exists()) continue
                            val sigBitmap = BitmapFactory.decodeFile(imgFile.absolutePath) ?: continue
                            try {
                                val pdImage = LosslessFactory.createFromImage(doc, sigBitmap)
                                val vx = placement.boundsNorm.left.coerceIn(0f, 0.98f) * visW
                                val vw = (placement.boundsNorm.width * visW).coerceAtLeast(24f)
                                val totalVh = (placement.boundsNorm.height * visH).coerceAtLeast(16f)
                                val vy = ((1f - placement.boundsNorm.bottom).coerceIn(0f, 0.98f)) * visH

                                val captionLine = buildCaptionText(
                                    placement = placement,
                                    fallbackSignerName = signerName,
                                    fallbackDate = signedDateDisplay
                                )
                                val captionBandPt = if (captionLine.isNotEmpty()) {
                                    (totalVh * 0.22f).coerceIn(10f, 16f)
                                } else {
                                    0f
                                }
                                val imgVy = vy + captionBandPt
                                val imgVh = (totalVh - captionBandPt).coerceAtLeast(12f)

                                // Fit signature bitmap inside image area while preserving its aspect ratio
                                val bmpAspect = sigBitmap.width.toFloat() / sigBitmap.height.toFloat().coerceAtLeast(1f)
                                val boxAspect = vw / imgVh.coerceAtLeast(1f)
                                val drawW: Float
                                val drawH: Float
                                if (bmpAspect >= boxAspect) {
                                    drawW = vw
                                    drawH = (vw / bmpAspect).coerceAtMost(imgVh)
                                } else {
                                    drawH = imgVh
                                    drawW = (imgVh * bmpAspect).coerceAtMost(vw)
                                }
                                val drawX = vx + (vw - drawW) * 0.5f
                                val drawY = imgVy + (imgVh - drawH) * 0.5f

                                cs.saveGraphicsState()
                                cs.transform(uprightToRawMatrix)
                                cs.drawImage(pdImage, drawX, drawY, drawW, drawH)

                                if (captionLine.isNotEmpty()) {
                                    // Crisp subtle rule + caption text underneath signature
                                    val fontSize = (captionBandPt * 0.64f).coerceIn(6.5f, 9.5f)
                                    cs.setStrokingColor(0.38f, 0.42f, 0.48f)
                                    cs.setLineWidth(0.5f)
                                    cs.moveTo(vx, vy + captionBandPt - 1.5f)
                                    cs.lineTo(vx + vw, vy + captionBandPt - 1.5f)
                                    cs.stroke()

                                    cs.beginText()
                                    cs.setNonStrokingColor(0.22f, 0.25f, 0.30f)
                                    cs.setFont(PDType1Font.HELVETICA, fontSize)
                                    cs.newLineAtOffset(vx + 1f, vy + 2f)
                                    cs.showText(sanitizePdfText(captionLine))
                                    cs.endText()
                                }
                                cs.restoreGraphicsState()

                                // Add a standard PDF RubberStamp annotation record for traceability
                                val rawRect = computeRawBoundingRect(
                                    vx = vx,
                                    vy = vy,
                                    vw = vw,
                                    vh = totalVh,
                                    matrix = uprightToRawMatrix
                                )
                                val stampAnn = PDAnnotationRubberStamp().apply {
                                    rectangle = rawRect
                                    name = "Approved"
                                    titlePopup = signerName.ifBlank { "Banana PDF Signature" }
                                    contents = buildString {
                                        append("Digital Signature: ")
                                        append(placement.signatureLabel)
                                        if (captionLine.isNotEmpty()) {
                                            append(" (")
                                            append(captionLine)
                                            append(")")
                                        }
                                    }
                                    cosObject.setString(COSName.getPDFName("BananaSignatureId"), placement.id)
                                    cosObject.setString(COSName.getPDFName("BananaSignedAt"), signedIsoTimestamp)
                                }
                                page.annotations.add(stampAnn)
                                embeddedCount++
                            } finally {
                                if (!sigBitmap.isRecycled) sigBitmap.recycle()
                            }
                        }
                    }
                }

                if (embeddedCount == 0) {
                    error("No valid signature images could be loaded for embedding.")
                }

                val info = doc.documentInformation
                info.setCustomMetadataValue("BananaPdfSignedAt", signedIsoTimestamp)
                if (signerName.isNotBlank()) {
                    info.setCustomMetadataValue("BananaPdfSignedBy", signerName.trim())
                }
                val prevCount = info.getCustomMetadataValue("BananaPdfSignatureCount")?.toIntOrNull() ?: 0
                info.setCustomMetadataValue("BananaPdfSignatureCount", (prevCount + embeddedCount).toString())
                doc.documentInformation = info

                doc.save(writeTarget)
            }

            if (sameTarget) {
                if (!writeTarget.renameTo(outputPdf)) {
                    writeTarget.copyTo(outputPdf, overwrite = true)
                    writeTarget.delete()
                }
            }

            embeddedCount
        }
    }

    private fun buildCaptionText(
        placement: PlacedSignature,
        fallbackSignerName: String,
        fallbackDate: String
    ): String {
        val parts = mutableListOf<String>()
        val caption = placement.signerCaption.trim().ifBlank { fallbackSignerName.trim() }
        if (caption.isNotEmpty()) {
            parts.add(caption)
        }
        if (placement.includeDateStamp) {
            val dateStr = placement.dateLabel.trim().ifBlank { fallbackDate }
            parts.add("Signed $dateStr")
        }
        return parts.joinToString(" • ").take(72)
    }

    private fun computeRawBoundingRect(
        vx: Float,
        vy: Float,
        vw: Float,
        vh: Float,
        matrix: Matrix
    ): PDRectangle {
        val corners = listOf(
            transformPoint(vx, vy, matrix),
            transformPoint(vx + vw, vy, matrix),
            transformPoint(vx, vy + vh, matrix),
            transformPoint(vx + vw, vy + vh, matrix)
        )
        val minX = corners.minOf { it.first }
        val maxX = corners.maxOf { it.first }
        val minY = corners.minOf { it.second }
        val maxY = corners.maxOf { it.second }
        return PDRectangle(minX, minY, abs(maxX - minX).coerceAtLeast(10f), abs(maxY - minY).coerceAtLeast(10f))
    }

    private fun transformPoint(x: Float, y: Float, m: Matrix): Pair<Float, Float> {
        val rx = x * m.scaleX + y * m.shearX + m.translateX
        val ry = x * m.shearY + y * m.scaleY + m.translateY
        return rx to ry
    }

    private fun sanitizePdfText(text: String): String {
        return text.map { ch ->
            if (ch.code in 32..126) ch else if (ch == '•') '-' else ' '
        }.joinToString("")
    }
}
