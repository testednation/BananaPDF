package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.R
import com.example.model.AnnotationToolType
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.PdfAnnotationItem
import com.example.model.PdfPageInfo
import com.example.model.PdfPageOrganizeEntry
import com.example.model.WorkspaceDocument
import com.example.model.XfaPresence
import android.graphics.RectF
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDXFAResource
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripperByArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class PdfDocumentEngine(private val context: Context) {

    private val renderMutex = Mutex()

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    val workspaceDir: File
        get() = File(context.filesDir, "workspace").apply { mkdirs() }

    suspend fun importFromUri(uri: Uri, displayName: String): WorkspaceDocument =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString().take(8)
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\- ]"), "_").ifBlank { "document.pdf" }
            val dest = File(workspaceDir, "${id}_$safeName")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            } ?: error("Unable to open selected PDF.")
            inspectDocumentSummary(id = id, displayName = safeName, file = dest, isSample = false)
        }

    suspend fun createBlankPdf(title: String = "Untitled Folio.pdf"): WorkspaceDocument =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString().take(8)
            val file = File(workspaceDir, "${id}_blank.pdf")
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                doc.documentInformation.title = title.removeSuffix(".pdf")
                doc.documentInformation.creator = "Folio PDF Studio"
                doc.save(file)
            }
            inspectDocumentSummary(id = id, displayName = title, file = file, isSample = false)
        }

    /**
     * Generates a comprehensive sample workshop PDF containing:
     * - Page 1: Embedded Plus Jakarta Sans + JetBrains Mono TTF fonts, vector artwork & sample annotations
     * - Page 2: Two-column editorial layout for testing k2pdfopt XY-cut reflow
     * - Page 3: Rasterized/scanned document image for testing ML Kit OCR + searchable text embedding
     * - Real XFA <xdp:xdp> form payload (template + datasets)
     */
    suspend fun createSampleWorkshopPdf(): WorkspaceDocument = withContext(Dispatchers.IO) {
        val id = "sample_folio"
        val file = File(workspaceDir, "Folio_Workshop_Sample.pdf")
        PDDocument().use { doc ->
            doc.documentInformation.title = "Folio XFA & Typography Workshop"
            doc.documentInformation.author = "Folio Print Lab"
            doc.documentInformation.producer = "Folio PDF Engine"

            // Embed full TTF fonts (embedSubset = false) so Font Extractor retrieves complete installable .ttf files
            val sansFont = context.resources.openRawResource(R.font.plus_jakarta_sans).use {
                PDType0Font.load(doc, it, false)
            }
            val monoFont = context.resources.openRawResource(R.font.jetbrains_mono).use {
                PDType0Font.load(doc, it, false)
            }

            // --- Page 1: Editorial Overview + Embedded Font & Image + Sample Annotation ---
            val page1 = PDPage(PDRectangle.LETTER)
            doc.addPage(page1)

            // Create a crisp geometric diagram image to embed as an extractable XObject
            val chartBmp = buildSampleDiagramBitmap()
            val pdChart = LosslessFactory.createFromImage(doc, chartBmp)
            chartBmp.recycle()

            PDPageContentStream(doc, page1).use { cs ->
                // Header band
                cs.setNonStrokingColor(0.118f, 0.227f, 0.373f)
                cs.addRect(0f, 700f, 612f, 92f)
                cs.fill()

                cs.beginText()
                cs.setFont(sansFont, 22f)
                cs.setNonStrokingColor(1f, 1f, 1f)
                cs.newLineAtOffset(48f, 746f)
                cs.showText("Folio PDF Studio - Technical Specimen")
                cs.endText()

                cs.beginText()
                cs.setFont(monoFont, 10.5f)
                cs.setNonStrokingColor(0.85f, 0.90f, 0.96f)
                cs.newLineAtOffset(48f, 722f)
                cs.showText("SPEC-2026  |  XFA 3.3  |  EMBEDDED TTF  |  REFLOW & OCR")
                cs.endText()

                // Body text
                cs.setNonStrokingColor(0.10f, 0.11f, 0.13f)
                val lines = listOf(
                    "1. Embedded Typography & Resource Extraction",
                    "This document embeds Plus Jakarta Sans and JetBrains Mono as full TrueType",
                    "streams (FontFile2) plus an embedded raster diagram below. Open the Resources",
                    "tab to inspect glyph metrics, preview live typefaces, and export .ttf or .png files.",
                    "",
                    "2. Live XFA XML Form Payload",
                    "An Adobe XML Forms Architecture (XFA) packet is attached to this document's",
                    "AcroForm dictionary. Switch to XFA Form to edit bound datasets fields or raw XML.",
                    "",
                    "3. Multi-Column Reflow & On-Device OCR",
                    "Page 2 presents a dense two-column technical brief ideal for k2pdfopt reflow.",
                    "Page 3 embeds a rasterized scanned memo ready for ML Kit OCR recognition."
                )
                var y = 656f
                for ((i, line) in lines.withIndex()) {
                    if (line.isNotEmpty()) {
                        cs.beginText()
                        cs.setFont(if (i in listOf(0, 5, 9)) monoFont else sansFont, if (i in listOf(0, 5, 9)) 12.5f else 11.5f)
                        cs.newLineAtOffset(48f, y)
                        cs.showText(line)
                        cs.endText()
                    }
                    y -= 20f
                }

                cs.drawImage(pdChart, 48f, 170f, 516f, 210f)

                cs.beginText()
                cs.setFont(monoFont, 9.5f)
                cs.setNonStrokingColor(0.35f, 0.38f, 0.42f)
                cs.newLineAtOffset(48f, 145f)
                cs.showText("Fig 1. Embedded Lossless PNG XObject - Archival Calibration Grid")
                cs.endText()
            }

            // Add a sample sticky note annotation on Page 1
            val note = PDAnnotationText().apply {
                rectangle = PDRectangle(520f, 646f, 24f, 24f)
                contents = "Inspect XFA fields in the XFA Form tab or tap + to add highlights & ink."
                titlePopup = "Workshop Guide"
                color = PDColor(floatArrayOf(0.85f, 0.36f, 0.22f), PDDeviceRGB.INSTANCE)
            }
            page1.annotations.add(note)

            // --- Page 2: Two-Column Technical Paper Layout for k2pdfopt Reflow ---
            val page2 = PDPage(PDRectangle.LETTER)
            doc.addPage(page2)
            PDPageContentStream(doc, page2).use { cs ->
                cs.setNonStrokingColor(0.08f, 0.09f, 0.11f)
                cs.beginText()
                cs.setFont(sansFont, 18f)
                cs.newLineAtOffset(44f, 738f)
                cs.showText("Adaptive XY-Cut Segmentation for Mobile PDF Reflow")
                cs.endText()

                cs.beginText()
                cs.setFont(monoFont, 9.5f)
                cs.setNonStrokingColor(0.35f, 0.38f, 0.42f)
                cs.newLineAtOffset(44f, 718f)
                cs.showText("TWO-COLUMN TEST BENCHMARK  |  USE REFLOW TAB TO WRAP FOR MOBILE")
                cs.endText()

                cs.setStrokingColor(0.82f, 0.80f, 0.75f)
                cs.moveTo(44f, 706f)
                cs.lineTo(568f, 706f)
                cs.stroke()

                val leftCol = listOf(
                    "Dense multi-column academic PDFs are",
                    "notoriously difficult to read on narrow",
                    "handheld screens because panning back",
                    "and forth across gutters breaks focus.",
                    "",
                    "Inspired by k2pdfopt, Folio PDF renders",
                    "each page into a high-resolution luminance",
                    "bitmap and executes a recursive XY-cut",
                    "projection profile analysis.",
                    "",
                    "First, horizontal ink projections separate",
                    "full-width headers from body sections.",
                    "Next, vertical projection histograms scan",
                    "the central band to isolate column gutters.",
                    "",
                    "Within each column, horizontal slicing",
                    "extracts individual lines while preserving",
                    "tall figures, equations, and charts intact",
                    "so technical diagrams never split mid-box."
                )
                val rightCol = listOf(
                    "After line segmentation, inter-word gaps",
                    "are detected dynamically proportional to",
                    "line height. Each word crop is wrapped",
                    "left-to-right onto a mobile-width canvas.",
                    "",
                    "Because this operates purely on rasterized",
                    "page geometry, k2pdfopt reflow works",
                    "equally well on vector PDFs, scanned",
                    "archives, and mathematical notation.",
                    "",
                    "Try adjusting Scale, Contrast Boost, and",
                    "Reader Theme (Paper, Sepia, E-Ink, Night)",
                    "inside the Reflow studio tab.",
                    "",
                    "When finished, export your reflowed",
                    "layout as a brand-new standalone PDF",
                    "sized cleanly for pocket e-readers or",
                    "vertical mobile viewing."
                )

                cs.setNonStrokingColor(0.12f, 0.13f, 0.15f)
                var ly = 674f
                for (line in leftCol) {
                    if (line.isNotEmpty()) {
                        cs.beginText()
                        cs.setFont(sansFont, 10.5f)
                        cs.newLineAtOffset(44f, ly)
                        cs.showText(line)
                        cs.endText()
                    }
                    ly -= 19f
                }

                var ry = 674f
                for (line in rightCol) {
                    if (line.isNotEmpty()) {
                        cs.beginText()
                        cs.setFont(sansFont, 10.5f)
                        cs.newLineAtOffset(322f, ry)
                        cs.showText(line)
                        cs.endText()
                    }
                    ry -= 19f
                }
            }

            // --- Page 3: Scanned Image Page for On-Device ML Kit OCR ---
            val page3 = PDPage(PDRectangle.LETTER)
            doc.addPage(page3)
            val scanBmp = buildScannedMemoBitmap()
            val pdScan = LosslessFactory.createFromImage(doc, scanBmp)
            scanBmp.recycle()
            PDPageContentStream(doc, page3).use { cs ->
                cs.drawImage(pdScan, 36f, 60f, 540f, 680f)
            }

            // --- Attach Real XFA <xdp:xdp> Resource ---
            val acroForm = PDAcroForm(doc)
            val xfaBytes = SAMPLE_XFA_XML.toByteArray(Charsets.UTF_8)
            val xfaStream = PDStream(doc, ByteArrayInputStream(xfaBytes), COSName.FLATE_DECODE)
            acroForm.xfa = PDXFAResource(xfaStream.cosObject)
            doc.documentCatalog.acroForm = acroForm

            // --- Attach Sample Embedded File for Resource Manager ---
            runCatching {
                val sampleAttachmentText = """
                    Banana PDF — Workshop Sample Embedded Attachment
                    Document: Folio Workshop Sample
                    Contains: Embedded TrueType font, raster chart & scan images, XFA packet, and this embedded attachment.
                    Tip: Use the Resource Manager tab to preview, share, or save embedded assets directly to your device.
                """.trimIndent().toByteArray(Charsets.UTF_8)
                val ef = com.tom_roush.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile(
                    doc,
                    ByteArrayInputStream(sampleAttachmentText)
                ).apply {
                    subtype = "text/plain"
                    size = sampleAttachmentText.size
                }
                val fs = com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification().apply {
                    this.file = "workshop_notes.txt"
                    fileUnicode = "workshop_notes.txt"
                    fileDescription = "Embedded workshop release notes"
                    embeddedFile = ef
                    embeddedFileUnicode = ef
                }
                val efTree = com.tom_roush.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode().apply {
                    names = mapOf("workshop_notes.txt" to fs)
                }
                val namesDict = com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary(doc.documentCatalog).apply {
                    embeddedFiles = efTree
                }
                doc.documentCatalog.names = namesDict
            }

            doc.save(file)
        }
        inspectDocumentSummary(
            id = id,
            displayName = "Folio_Workshop_Sample.pdf",
            file = file,
            isSample = true
        )
    }

    suspend fun inspectDocumentSummary(
        id: String,
        displayName: String,
        file: File,
        isSample: Boolean = false
    ): WorkspaceDocument = withContext(Dispatchers.IO) {
        val loadedDoc = try {
            PdfPasswordSession.loadDocument(file)
        } catch (_: InvalidPasswordException) {
            return@withContext WorkspaceDocument(
                id = id,
                displayName = displayName,
                filePath = file.absolutePath,
                pageCount = 0,
                fileSizeBytes = file.length(),
                lastModifiedMillis = file.lastModified(),
                xfaPresence = XfaPresence.NONE,
                isSample = isSample,
                isPasswordProtected = true,
                isUnlockedInSession = false
            )
        }

        loadedDoc.use { doc ->
            val acro = doc.documentCatalog.acroForm
            val xfa = acro?.xfa
            val xfaPresence = when {
                xfa != null -> {
                    val xml = runCatching { xfa.bytes?.toString(Charsets.UTF_8).orEmpty() }.getOrDefault("")
                    if (xml.contains("dynamic", ignoreCase = true) ||
                        (acro.fieldTree?.count() ?: 0) == 0
                    ) XfaPresence.DYNAMIC_XFA else XfaPresence.STATIC_XFA
                }
                acro != null && (acro.fieldTree?.count() ?: 0) > 0 -> XfaPresence.ACROFORM_ONLY
                else -> XfaPresence.NONE
            }

            val fontNames = mutableSetOf<String>()
            val imageNames = mutableSetOf<String>()
            var annCount = 0
            for (i in 0 until doc.numberOfPages) {
                val p = doc.getPage(i)
                annCount += p.annotations?.size ?: 0
                p.resources?.let { res ->
                    res.fontNames.forEach { fontNames += it.name }
                    res.xObjectNames.forEach { imageNames += it.name }
                }
            }

            val encrypted = doc.isEncrypted
            val unlocked = encrypted && PdfPasswordSession.hasPassword(file)

            WorkspaceDocument(
                id = id,
                displayName = displayName,
                filePath = file.absolutePath,
                pageCount = doc.numberOfPages,
                fileSizeBytes = file.length(),
                lastModifiedMillis = file.lastModified(),
                xfaPresence = xfaPresence,
                fontCount = fontNames.size,
                imageCount = imageNames.size,
                annotationCount = annCount,
                isSample = isSample,
                isPasswordProtected = encrypted,
                isUnlockedInSession = unlocked
            )
        }
    }

    suspend fun getPageInfos(pdfFile: File): List<PdfPageInfo> = withContext(Dispatchers.IO) {
        PdfPasswordSession.loadDocument(pdfFile).use { doc ->
            (0 until doc.numberOfPages).map { idx ->
                val page = doc.getPage(idx)
                val box = page.cropBox ?: page.mediaBox
                PdfPageInfo(
                    pageIndex = idx,
                    widthPt = box.width,
                    heightPt = box.height,
                    rotationDegrees = page.rotation
                )
            }
        }
    }

    suspend fun renderPageBitmap(
        pdfFile: File,
        pageIndex: Int,
        targetWidthPx: Int
    ): Bitmap = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            if (!PdfPasswordSession.hasPassword(pdfFile)) {
                val nativeRendered = runCatching {
                    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val safeIdx = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
                            renderer.openPage(safeIdx).use { page ->
                                val aspect = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                                val w = targetWidthPx.coerceIn(120, 2200)
                                val h = (w * aspect).toInt().coerceIn(120, 3200)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp
                            }
                        }
                    }
                }.getOrNull()
                if (nativeRendered != null) return@withLock nativeRendered
            }

            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val safeIdx = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                val page = doc.getPage(safeIdx)
                val box = page.cropBox ?: page.mediaBox
                val widthPt = box.width.coerceAtLeast(1f)
                val dpi = (targetWidthPx.coerceIn(120, 2200).toFloat() / widthPt * 72f).coerceIn(36f, 240f)
                PDFRenderer(doc).renderImageWithDPI(safeIdx, dpi, ImageType.RGB)
            }
        }
    }

    suspend fun loadHighlightMetadata(pdfFile: File): List<com.example.model.PdfHighlightMetadataRecord> =
        withContext(Dispatchers.IO) {
            if (!pdfFile.exists()) return@withContext emptyList()
            runCatching {
                PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                    readHighlightMetadataFromDoc(doc)
                }
            }.getOrDefault(emptyList())
        }

    suspend fun loadAnnotations(pdfFile: File): List<PdfAnnotationItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<PdfAnnotationItem>()
        PdfPasswordSession.loadDocument(pdfFile).use { doc ->
            val metadataHighlights = readHighlightMetadataFromDoc(doc)
            val metadataById = metadataHighlights.associateBy { it.id }
            val loadedIds = mutableSetOf<String>()

            for (pageIdx in 0 until doc.numberOfPages) {
                val page = doc.getPage(pageIdx)
                val mediaBox = page.cropBox ?: page.mediaBox
                val pw = mediaBox.width.coerceAtLeast(1f)
                val ph = mediaBox.height.coerceAtLeast(1f)

                for ((aIdx, ann) in page.annotations.withIndex()) {
                    val rect = ann.rectangle ?: continue
                    val normRect = NormalizedRect(
                        left = ((rect.lowerLeftX - mediaBox.lowerLeftX) / pw).coerceIn(0f, 1f),
                        top = (1f - (rect.upperRightY - mediaBox.lowerLeftY) / ph).coerceIn(0f, 1f),
                        right = ((rect.upperRightX - mediaBox.lowerLeftX) / pw).coerceIn(0f, 1f),
                        bottom = (1f - (rect.lowerLeftY - mediaBox.lowerLeftY) / ph).coerceIn(0f, 1f)
                    )
                    val customId = ann.cosObject.getString(COS_BANANA_ID)?.takeIf { it.isNotBlank() }
                    val highlightMode = ann.cosObject.getString(COS_HIGHLIGHT_MODE).orEmpty()
                    val matchedMeta = customId?.let { metadataById[it] }

                    val subtype = ann.subtype.orEmpty()
                    val opacity = (ann as? PDAnnotationMarkup)?.constantOpacity ?: 1f
                    val toolType = when (subtype) {
                        "Highlight" -> AnnotationToolType.HIGHLIGHT
                        "StrikeOut" -> AnnotationToolType.STRIKETHROUGH
                        "Underline" -> AnnotationToolType.UNDERLINE
                        "Ink" -> {
                            if (highlightMode == "freehand" ||
                                matchedMeta?.mode == "freehand" ||
                                opacity <= 0.65f
                            ) {
                                AnnotationToolType.FREEHAND_HIGHLIGHT
                            } else {
                                AnnotationToolType.INK
                            }
                        }
                        "Text" -> AnnotationToolType.NOTE
                        "FreeText" -> AnnotationToolType.FREETEXT
                        "Square" -> AnnotationToolType.RECTANGLE
                        else -> continue
                    }

                    val argb = matchedMeta?.colorArgb ?: pdColorToArgb(ann.color, toolType)
                    val strokes = when {
                        matchedMeta != null && matchedMeta.strokesNorm.isNotEmpty() -> matchedMeta.strokesNorm
                        toolType == AnnotationToolType.INK || toolType == AnnotationToolType.FREEHAND_HIGHLIGHT ->
                            extractInkStrokes(ann.cosObject.getCOSArray(COSName.INKLIST), mediaBox, pw, ph)
                        else -> emptyList()
                    }
                    val customStrokeW = ann.cosObject.getFloat(COS_STROKE_WIDTH)
                        .takeIf { it > 0.5f && !it.isNaN() }
                    val strokeW = matchedMeta?.strokeWidthPt
                        ?: customStrokeW
                        ?: if (toolType == AnnotationToolType.FREEHAND_HIGHLIGHT) 16f else 2.5f

                    val itemId = customId ?: "pdf_${pageIdx}_$aIdx"
                    loadedIds += itemId
                    val textVal = matchedMeta?.note?.ifBlank { matchedMeta.extractedText }
                        ?: ann.contents.orEmpty()

                    items += PdfAnnotationItem(
                        id = itemId,
                        pageIndex = pageIdx,
                        type = toolType,
                        boundsNorm = matchedMeta?.boundsNorm ?: normRect,
                        strokesNorm = strokes,
                        colorArgb = argb,
                        strokeWidthPt = strokeW,
                        textContent = textVal,
                        author = (ann as? PDAnnotationMarkup)?.titlePopup ?: "Banana PDF",
                        fromExistingPdf = true,
                        createdAtMillis = matchedMeta?.createdAtMillis ?: 0L
                    )
                }
            }

            // Include any highlight metadata coordinates stored in PDF metadata even if page annotations were stripped
            for (meta in metadataHighlights) {
                if (meta.id !in loadedIds && meta.pageIndex in 0 until doc.numberOfPages) {
                    items += PdfAnnotationItem(
                        id = meta.id,
                        pageIndex = meta.pageIndex,
                        type = if (meta.mode == "freehand") AnnotationToolType.FREEHAND_HIGHLIGHT else AnnotationToolType.HIGHLIGHT,
                        boundsNorm = meta.boundsNorm,
                        strokesNorm = meta.strokesNorm,
                        colorArgb = meta.colorArgb,
                        strokeWidthPt = meta.strokeWidthPt,
                        textContent = meta.note.ifBlank { meta.extractedText },
                        author = "Banana PDF",
                        fromExistingPdf = true,
                        createdAtMillis = meta.createdAtMillis
                    )
                }
            }
        }
        items
    }

    /**
     * Persists user annotations into the PDF file both as standard PDF Annotation dictionaries,
     * crisp visual appearance graphics in the page content stream, and structured highlight
     * coordinate records inside the PDF's DocumentInformation & XMP metadata for future reference.
     */
    suspend fun saveAnnotationsToPdf(
        pdfFile: File,
        annotations: List<PdfAnnotationItem>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.ann.tmp")
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val activeIds = annotations.map { it.id }.toSet()

                // Remove deleted Banana-tracked annotations from PDF page annotation lists
                for (pageIdx in 0 until doc.numberOfPages) {
                    val page = doc.getPage(pageIdx)
                    val anns = page.annotations
                    val iterator = anns.iterator()
                    while (iterator.hasNext()) {
                        val existing = iterator.next()
                        val trackedId = existing.cosObject.getString(COS_BANANA_ID)
                        if (!trackedId.isNullOrBlank() && trackedId !in activeIds) {
                            iterator.remove()
                        }
                    }
                }

                // Update existing metadata-backed highlight notes if modified
                val updatedMap = annotations.associateBy { it.id }
                for (pageIdx in 0 until doc.numberOfPages) {
                    val page = doc.getPage(pageIdx)
                    for (existing in page.annotations) {
                        val trackedId = existing.cosObject.getString(COS_BANANA_ID) ?: continue
                        val updatedItem = updatedMap[trackedId] ?: continue
                        if (updatedItem.textContent.isNotBlank()) {
                            existing.contents = updatedItem.textContent
                        }
                    }
                }

                val newOnes = annotations.filter { !it.fromExistingPdf }
                val grouped = newOnes.groupBy { it.pageIndex }
                val extractedTextById = mutableMapOf<String, String>()

                for ((pageIdx, pageAnns) in grouped) {
                    if (pageIdx !in 0 until doc.numberOfPages) continue
                    val page = doc.getPage(pageIdx)
                    val mediaBox = page.cropBox ?: page.mediaBox
                    val pw = mediaBox.width
                    val ph = mediaBox.height

                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        for (ann in pageAnns) {
                            val r = Color.red(ann.colorArgb) / 255f
                            val g = Color.green(ann.colorArgb) / 255f
                            val b = Color.blue(ann.colorArgb) / 255f
                            val alpha = (Color.alpha(ann.colorArgb) / 255f).coerceIn(0.15f, 1f)
                            val pdColor = PDColor(floatArrayOf(r, g, b), PDDeviceRGB.INSTANCE)

                            val x1 = mediaBox.lowerLeftX + ann.boundsNorm.left * pw
                            val x2 = mediaBox.lowerLeftX + ann.boundsNorm.right * pw
                            val yTop = mediaBox.lowerLeftY + (1f - ann.boundsNorm.top) * ph
                            val yBot = mediaBox.lowerLeftY + (1f - ann.boundsNorm.bottom) * ph
                            val pdRect = PDRectangle(
                                minOf(x1, x2),
                                minOf(yBot, yTop),
                                kotlin.math.abs(x2 - x1).coerceAtLeast(12f),
                                kotlin.math.abs(yTop - yBot).coerceAtLeast(12f)
                            )

                            when (ann.type) {
                                AnnotationToolType.HIGHLIGHT -> {
                                    val gs = PDExtendedGraphicsState().apply {
                                        nonStrokingAlphaConstant = 0.38f
                                    }
                                    cs.saveGraphicsState()
                                    cs.setGraphicsStateParameters(gs)
                                    cs.setNonStrokingColor(r, g, b)
                                    cs.addRect(pdRect.lowerLeftX, pdRect.lowerLeftY, pdRect.width, pdRect.height)
                                    cs.fill()
                                    cs.restoreGraphicsState()

                                    val areaText = ann.textContent.ifBlank {
                                        extractTextInPdfRect(page, mediaBox, pdRect)
                                    }
                                    if (areaText.isNotBlank()) {
                                        extractedTextById[ann.id] = areaText
                                    }

                                    val pdAnn = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT).apply {
                                        rectangle = pdRect
                                        color = pdColor
                                        contents = areaText
                                        titlePopup = ann.author
                                        constantOpacity = 0.38f
                                        quadPoints = floatArrayOf(
                                            pdRect.lowerLeftX, pdRect.upperRightY,
                                            pdRect.upperRightX, pdRect.upperRightY,
                                            pdRect.lowerLeftX, pdRect.lowerLeftY,
                                            pdRect.upperRightX, pdRect.lowerLeftY
                                        )
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                        cosObject.setString(COS_HIGHLIGHT_MODE, "block")
                                    }
                                    page.annotations.add(pdAnn)
                                }
                                AnnotationToolType.FREEHAND_HIGHLIGHT -> {
                                    val markerWidthPt = ann.strokeWidthPt.coerceIn(6f, 40f)
                                    val gs = PDExtendedGraphicsState().apply {
                                        strokingAlphaConstant = 0.38f
                                        nonStrokingAlphaConstant = 0.38f
                                    }
                                    cs.saveGraphicsState()
                                    cs.setGraphicsStateParameters(gs)
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(markerWidthPt)
                                    cs.setLineCapStyle(1)
                                    cs.setLineJoinStyle(1)

                                    val inkArray = COSArray()
                                    for (stroke in ann.strokesNorm) {
                                        if (stroke.size < 2) continue
                                        val pts = COSArray()
                                        stroke.forEachIndexed { idx, pt ->
                                            val px = mediaBox.lowerLeftX + pt.x * pw
                                            val py = mediaBox.lowerLeftY + (1f - pt.y) * ph
                                            pts.add(COSFloat(px))
                                            pts.add(COSFloat(py))
                                            if (idx == 0) cs.moveTo(px, py) else cs.lineTo(px, py)
                                        }
                                        cs.stroke()
                                        inkArray.add(pts)
                                    }
                                    cs.restoreGraphicsState()

                                    val areaText = ann.textContent.ifBlank {
                                        extractTextInPdfRect(page, mediaBox, pdRect)
                                    }
                                    if (areaText.isNotBlank()) {
                                        extractedTextById[ann.id] = areaText
                                    }

                                    val pdFreehand = PDAnnotationMarkup().apply {
                                        cosObject.setItem(COSName.SUBTYPE, COSName.getPDFName("Ink"))
                                        cosObject.setItem(COSName.INKLIST, inkArray)
                                        rectangle = pdRect
                                        color = pdColor
                                        contents = areaText
                                        titlePopup = ann.author
                                        constantOpacity = 0.38f
                                        borderStyle = PDBorderStyleDictionary().apply {
                                            width = markerWidthPt
                                        }
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                        cosObject.setString(COS_HIGHLIGHT_MODE, "freehand")
                                        cosObject.setFloat(COS_STROKE_WIDTH, markerWidthPt)
                                    }
                                    page.annotations.add(pdFreehand)
                                }
                                AnnotationToolType.STRIKETHROUGH -> {
                                    val midY = (pdRect.lowerLeftY + pdRect.upperRightY) * 0.5f
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(ann.strokeWidthPt.coerceAtLeast(1.8f))
                                    cs.moveTo(pdRect.lowerLeftX, midY)
                                    cs.lineTo(pdRect.upperRightX, midY)
                                    cs.stroke()

                                    val pdAnn = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_STRIKEOUT).apply {
                                        rectangle = pdRect
                                        quadPoints = floatArrayOf(
                                            pdRect.lowerLeftX, pdRect.upperRightY,
                                            pdRect.upperRightX, pdRect.upperRightY,
                                            pdRect.lowerLeftX, pdRect.lowerLeftY,
                                            pdRect.upperRightX, pdRect.lowerLeftY
                                        )
                                        color = pdColor
                                        contents = ann.textContent
                                        titlePopup = ann.author
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                        cosObject.setFloat(COS_STROKE_WIDTH, ann.strokeWidthPt)
                                    }
                                    page.annotations.add(pdAnn)
                                }
                                AnnotationToolType.UNDERLINE -> {
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(ann.strokeWidthPt)
                                    cs.moveTo(pdRect.lowerLeftX, pdRect.lowerLeftY)
                                    cs.lineTo(pdRect.upperRightX, pdRect.lowerLeftY)
                                    cs.stroke()

                                    val pdAnn = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE).apply {
                                        rectangle = pdRect
                                        color = pdColor
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                    }
                                    page.annotations.add(pdAnn)
                                }
                                AnnotationToolType.RECTANGLE -> {
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(ann.strokeWidthPt)
                                    cs.addRect(pdRect.lowerLeftX, pdRect.lowerLeftY, pdRect.width, pdRect.height)
                                    cs.stroke()

                                    val pdAnn = PDAnnotationSquareCircle(PDAnnotationSquareCircle.SUB_TYPE_SQUARE).apply {
                                        rectangle = pdRect
                                        color = pdColor
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                    }
                                    page.annotations.add(pdAnn)
                                }
                                AnnotationToolType.INK -> {
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(ann.strokeWidthPt)
                                    val inkArray = COSArray()
                                    for (stroke in ann.strokesNorm) {
                                        if (stroke.size < 2) continue
                                        val pts = COSArray()
                                        stroke.forEachIndexed { idx, pt ->
                                            val px = mediaBox.lowerLeftX + pt.x * pw
                                            val py = mediaBox.lowerLeftY + (1f - pt.y) * ph
                                            pts.add(COSFloat(px))
                                            pts.add(COSFloat(py))
                                            if (idx == 0) cs.moveTo(px, py) else cs.lineTo(px, py)
                                        }
                                        cs.stroke()
                                        inkArray.add(pts)
                                    }
                                    val pdInk = PDAnnotationMarkup().apply {
                                        cosObject.setItem(COSName.SUBTYPE, COSName.getPDFName("Ink"))
                                        cosObject.setItem(COSName.INKLIST, inkArray)
                                        rectangle = pdRect
                                        color = pdColor
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                        cosObject.setString(COS_HIGHLIGHT_MODE, "ink")
                                    }
                                    page.annotations.add(pdInk)
                                }
                                AnnotationToolType.NOTE -> {
                                    val pdNote = PDAnnotationText().apply {
                                        rectangle = PDRectangle(pdRect.lowerLeftX, pdRect.lowerLeftY, 24f, 24f)
                                        contents = ann.textContent
                                        titlePopup = ann.author
                                        color = pdColor
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                    }
                                    page.annotations.add(pdNote)
                                }
                                AnnotationToolType.FREETEXT -> {
                                    val safeText = ann.textContent.replace(Regex("[^\\x20-\\x7E]"), " ")
                                    if (safeText.isNotBlank()) {
                                        val gs = PDExtendedGraphicsState().apply {
                                            nonStrokingAlphaConstant = alpha
                                        }
                                        cs.saveGraphicsState()
                                        cs.setGraphicsStateParameters(gs)
                                        cs.setNonStrokingColor(1f, 0.98f, 0.90f)
                                        cs.addRect(pdRect.lowerLeftX, pdRect.lowerLeftY, pdRect.width.coerceAtLeast(110f), 26f)
                                        cs.fill()
                                        cs.restoreGraphicsState()

                                        cs.beginText()
                                        cs.setFont(PDType1Font.HELVETICA_BOLD, 11f)
                                        cs.setNonStrokingColor(r, g, b)
                                        cs.newLineAtOffset(pdRect.lowerLeftX + 6f, pdRect.lowerLeftY + 8f)
                                        cs.showText(safeText.take(120))
                                        cs.endText()
                                    }
                                    val pdFree = PDAnnotationMarkup().apply {
                                        cosObject.setItem(COSName.SUBTYPE, COSName.getPDFName("FreeText"))
                                        rectangle = pdRect
                                        contents = ann.textContent
                                        color = pdColor
                                        cosObject.setString(COS_BANANA_ID, ann.id)
                                    }
                                    page.annotations.add(pdFree)
                                }
                                AnnotationToolType.PAN -> Unit
                            }
                        }
                    }
                }

                // Persist structured highlight coordinate records directly inside PDF metadata (Info + XMP)
                val metadataRecords = buildHighlightMetadataRecords(
                    doc = doc,
                    annotations = annotations,
                    extractedTextById = extractedTextById
                )
                writeHighlightMetadataToDoc(doc, metadataRecords)

                doc.save(tempOut)
            }
            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            Unit
        }
    }

    suspend fun rotatePage(pdfFile: File, pageIndex: Int, deltaDegrees: Int = 90): Result<Unit> =
        modifyPdfStructure(pdfFile) { doc ->
            if (pageIndex in 0 until doc.numberOfPages) {
                val page = doc.getPage(pageIndex)
                page.rotation = (page.rotation + deltaDegrees + 360) % 360
            }
        }

    suspend fun addBlankPage(pdfFile: File, afterIndex: Int): Result<Unit> =
        modifyPdfStructure(pdfFile) { doc ->
            val refBox = if (doc.numberOfPages > 0) {
                doc.getPage(afterIndex.coerceIn(0, doc.numberOfPages - 1)).mediaBox
            } else PDRectangle.LETTER
            val newPage = PDPage(refBox)
            if (afterIndex + 1 >= doc.numberOfPages) {
                doc.addPage(newPage)
            } else {
                doc.pages.insertAfter(newPage, doc.getPage(afterIndex))
            }
        }

    suspend fun deletePage(pdfFile: File, pageIndex: Int): Result<Unit> =
        modifyPdfStructure(pdfFile) { doc ->
            if (doc.numberOfPages <= 1) error("Cannot delete the only remaining page.")
            doc.removePage(pageIndex)
        }

    /**
     * Atomically applies a page grid organization plan (reordering, per-page rotation deltas,
     * and page deletions) directly into the PDF file while preserving annotations, AcroForm/XFA,
     * and inherited page attributes (MediaBox, CropBox, Resources).
     */
    suspend fun applyPageOrganization(
        pdfFile: File,
        entries: List<PdfPageOrganizeEntry>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (entries.isEmpty()) error("A PDF document must retain at least one page.")
            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.org.tmp")
            var finalPageCount = 0
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val totalOriginal = doc.numberOfPages
                if (totalOriginal <= 0) error("PDF document contains no pages.")

                val validEntries = entries.filter { it.sourcePageIndex in 0 until totalOriginal }
                if (validEntries.isEmpty()) error("No valid pages selected to keep.")

                val originalPages = (0 until totalOriginal).map { doc.getPage(it) }

                // Materialize inherited attributes & compute updated rotations before detaching
                val preparedPages = validEntries.map { entry ->
                    val page = originalPages[entry.sourcePageIndex]
                    val inheritedMediaBox = page.mediaBox
                    if (page.cosObject.getDictionaryObject(COSName.MEDIA_BOX) == null && inheritedMediaBox != null) {
                        page.mediaBox = inheritedMediaBox
                    }
                    val inheritedCropBox = page.cropBox
                    if (page.cosObject.getDictionaryObject(COSName.CROP_BOX) == null && inheritedCropBox != null) {
                        page.cropBox = inheritedCropBox
                    }
                    val inheritedResources = page.resources
                    if (page.cosObject.getDictionaryObject(COSName.RESOURCES) == null && inheritedResources != null) {
                        page.resources = inheritedResources
                    }
                    val updatedRotation = ((page.rotation + entry.rotationDeltaDegrees) % 360 + 360) % 360
                    page.rotation = updatedRotation
                    page
                }

                // Rebuild the root /Pages tree Kids array in the requested order
                val rootPagesDict = doc.pages.cosObject
                rootPagesDict.setItem(COSName.KIDS, COSArray())
                rootPagesDict.setInt(COSName.COUNT, 0)

                for (page in preparedPages) {
                    doc.addPage(page)
                }

                finalPageCount = doc.numberOfPages
                doc.save(tempOut)
            }
            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            finalPageCount
        }
    }

    suspend fun mergePdfUri(targetFile: File, appendUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tempAppend = File(targetFile.parentFile, "merge_src_${UUID.randomUUID()}.pdf")
            val tempOut = File(targetFile.parentFile, "${targetFile.name}.merge.tmp")
            try {
                context.contentResolver.openInputStream(appendUri)?.use { input ->
                    FileOutputStream(tempAppend).use { output -> input.copyTo(output) }
                } ?: error("Unable to open PDF to merge.")

                val merger = PDFMergerUtility()
                merger.addSource(targetFile)
                merger.addSource(tempAppend)
                merger.destinationFileName = tempOut.absolutePath
                merger.mergeDocuments(null)

                if (!tempOut.renameTo(targetFile)) {
                    tempOut.copyTo(targetFile, overwrite = true)
                    tempOut.delete()
                }
            } finally {
                tempAppend.delete()
            }
            Unit
        }
    }

    suspend fun extractPagesToWorkspace(
        sourcePdf: File,
        pageIndices: List<Int>,
        outputTitle: String
    ): Result<WorkspaceDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val id = UUID.randomUUID().toString().take(8)
            val normalized = if (outputTitle.endsWith(".pdf", ignoreCase = true)) {
                outputTitle
            } else {
                "$outputTitle.pdf"
            }
            val safeName = normalized.replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                .ifBlank { "extracted_pages.pdf" }
            val destFile = File(workspaceDir, "${id}_$safeName")
            extractPagesToFile(sourcePdf, pageIndices, destFile, safeName.removeSuffix(".pdf")).getOrThrow()
            inspectDocumentSummary(
                id = id,
                displayName = safeName,
                file = destFile,
                isSample = false
            )
        }
    }

    suspend fun extractPagesToUri(
        sourcePdf: File,
        pageIndices: List<Int>,
        destUri: Uri,
        documentTitle: String = "Extracted Pages"
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tempOut = File(context.cacheDir, "extract_${UUID.randomUUID()}.pdf")
            try {
                val count = extractPagesToFile(sourcePdf, pageIndices, tempOut, documentTitle).getOrThrow()
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    tempOut.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Unable to open destination file for writing.")
                count
            } finally {
                tempOut.delete()
            }
        }
    }

    suspend fun extractPagesToFile(
        sourcePdf: File,
        pageIndices: List<Int>,
        destFile: File,
        documentTitle: String = destFile.nameWithoutExtension
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(pageIndices.isNotEmpty()) { "Select at least one page to extract." }
            PdfPasswordSession.loadDocument(sourcePdf).use { srcDoc ->
                val total = srcDoc.numberOfPages
                require(total > 0) { "Source PDF has no pages." }
                val uniqueOrdered = pageIndices.distinct()
                uniqueOrdered.forEach { idx ->
                    require(idx in 0 until total) { "Page ${idx + 1} is out of range (1-$total)." }
                }

                PDDocument().use { outDoc ->
                    for (idx in uniqueOrdered) {
                        outDoc.importPage(srcDoc.getPage(idx))
                    }
                    outDoc.documentInformation.title = documentTitle.ifBlank { "Extracted Pages" }
                    outDoc.documentInformation.creator = "Banana PDF"
                    outDoc.documentInformation.producer = "Banana PDF Engine"
                    outDoc.save(destFile)
                }
                uniqueOrdered.size
            }
        }
    }

    private suspend fun modifyPdfStructure(
        pdfFile: File,
        block: (PDDocument) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.mod.tmp")
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                block(doc)
                doc.save(tempOut)
            }
            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            Unit
        }
    }

    private fun pdColorToArgb(pdColor: PDColor?, type: AnnotationToolType): Int {
        val comps = pdColor?.components
        if (comps != null && comps.size >= 3) {
            val alpha = if (type == AnnotationToolType.HIGHLIGHT || type == AnnotationToolType.FREEHAND_HIGHLIGHT) 140 else 255
            return Color.argb(
                alpha,
                (comps[0].coerceIn(0f, 1f) * 255).toInt(),
                (comps[1].coerceIn(0f, 1f) * 255).toInt(),
                (comps[2].coerceIn(0f, 1f) * 255).toInt()
            )
        }
        return when (type) {
            AnnotationToolType.HIGHLIGHT, AnnotationToolType.FREEHAND_HIGHLIGHT -> 0x88FFE14D.toInt()
            AnnotationToolType.NOTE -> 0xFFD95D39.toInt()
            else -> 0xFF1E3A5F.toInt()
        }
    }

    private fun extractInkStrokes(
        inkList: COSArray?,
        mediaBox: PDRectangle,
        pw: Float,
        ph: Float
    ): List<List<NormalizedPoint>> {
        if (inkList == null) return emptyList()
        val strokes = mutableListOf<List<NormalizedPoint>>()
        for (i in 0 until inkList.size()) {
            val sub = inkList.getObject(i) as? COSArray ?: continue
            val pts = mutableListOf<NormalizedPoint>()
            var j = 0
            while (j + 1 < sub.size()) {
                val x = (sub.getObject(j) as? com.tom_roush.pdfbox.cos.COSNumber)?.floatValue() ?: break
                val y = (sub.getObject(j + 1) as? com.tom_roush.pdfbox.cos.COSNumber)?.floatValue() ?: break
                pts += NormalizedPoint(
                    x = ((x - mediaBox.lowerLeftX) / pw).coerceIn(0f, 1f),
                    y = (1f - (y - mediaBox.lowerLeftY) / ph).coerceIn(0f, 1f)
                )
                j += 2
            }
            if (pts.isNotEmpty()) strokes += pts
        }
        return strokes
    }

    private fun buildSampleDiagramBitmap(): Bitmap {
        val w = 1032
        val h = 420
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(246, 243, 236))

        val gridPaint = Paint().apply {
            color = Color.rgb(218, 213, 202)
            strokeWidth = 2f
        }
        for (x in 0..w step 48) c.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), gridPaint)
        for (y in 0..h step 48) c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), gridPaint)

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val heights = listOf(180f, 260f, 210f, 320f, 285f, 345f)
        heights.forEachIndexed { idx, bh ->
            barPaint.color = if (idx % 2 == 0) Color.rgb(30, 58, 95) else Color.rgb(217, 93, 57)
            val left = 90f + idx * 145f
            c.drawRoundRect(left, h - 55f - bh, left + 82f, h - 55f, 12f, 12f, barPaint)
        }
        return bmp
    }

    private fun buildScannedMemoBitmap(): Bitmap {
        val w = 1080
        val h = 1360
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(249, 246, 239))

        val border = Paint().apply {
            color = Color.rgb(40, 48, 60)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawRect(44f, 44f, w - 44f, h - 44f, border)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 36)
            textSize = 44f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(32, 36, 44)
            textSize = 29f
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 96, 108)
            textSize = 24f
        }

        c.drawText("ARCHIVAL FIELD DISPATCH #408", 84f, 130f, titlePaint)
        c.drawText("RASTERIZED SCAN SPECIMEN FOR ML KIT OCR", 84f, 178f, monoPaint)

        val scanLines = listOf(
            "Date: November 25, 2026",
            "Inspector: Elena Vance, Senior Archivist",
            "Reference Code: FOLIO-XFA-8842-B",
            "",
            "This page contains NO embedded vector text.",
            "Every character on this sheet is stored purely as",
            "bitmap pixels inside a lossless PDF image XObject.",
            "",
            "Run On-Device ML Kit OCR from the OCR Studio tab",
            "to recognize all text blocks, copy extracted copy,",
            "or embed an invisible searchable PDF text layer",
            "directly beneath these scanned pixels.",
            "",
            "Key Metrics Verified:",
            "- Optical Character Recognition: On-device Latin",
            "- Searchable Layer: PDF RenderingMode.NEITHER",
            "- Form Bridge: XFA Datasets XML Sync Enabled"
        )
        var y = 270f
        for (line in scanLines) {
            if (line.isNotEmpty()) c.drawText(line, 84f, y, bodyPaint)
            y += 52f
        }
        return bmp
    }

    private fun extractTextInPdfRect(
        page: PDPage,
        mediaBox: PDRectangle,
        pdRect: PDRectangle
    ): String {
        return runCatching {
            val stripper = PDFTextStripperByArea()
            stripper.sortByPosition = true
            val left = (pdRect.lowerLeftX - mediaBox.lowerLeftX).coerceAtLeast(0f)
            val top = (mediaBox.upperRightY - pdRect.upperRightY).coerceAtLeast(0f)
            val region = RectF(left, top, left + pdRect.width.coerceAtLeast(1f), top + pdRect.height.coerceAtLeast(1f))
            stripper.addRegion("hl", region)
            stripper.extractRegions(page)
            stripper.getTextForRegion("hl")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(220)
        }.getOrDefault("")
    }

    private fun buildHighlightMetadataRecords(
        doc: PDDocument,
        annotations: List<PdfAnnotationItem>,
        extractedTextById: Map<String, String>
    ): List<com.example.model.PdfHighlightMetadataRecord> {
        return annotations
            .filter { it.type == AnnotationToolType.HIGHLIGHT || it.type == AnnotationToolType.FREEHAND_HIGHLIGHT }
            .mapNotNull { ann ->
                if (ann.pageIndex !in 0 until doc.numberOfPages) return@mapNotNull null
                val page = doc.getPage(ann.pageIndex)
                val mediaBox = page.cropBox ?: page.mediaBox
                val pw = mediaBox.width
                val ph = mediaBox.height

                val x1 = mediaBox.lowerLeftX + ann.boundsNorm.left * pw
                val x2 = mediaBox.lowerLeftX + ann.boundsNorm.right * pw
                val yTop = mediaBox.lowerLeftY + (1f - ann.boundsNorm.top) * ph
                val yBot = mediaBox.lowerLeftY + (1f - ann.boundsNorm.bottom) * ph
                val llx = minOf(x1, x2)
                val lly = minOf(yBot, yTop)
                val urx = maxOf(x1, x2)
                val ury = maxOf(yBot, yTop)

                val strokesPt = ann.strokesNorm.map { stroke ->
                    stroke.map { pt ->
                        NormalizedPoint(
                            x = mediaBox.lowerLeftX + pt.x * pw,
                            y = mediaBox.lowerLeftY + (1f - pt.y) * ph
                        )
                    }
                }
                val textVal = ann.textContent.ifBlank { extractedTextById[ann.id].orEmpty() }
                com.example.model.PdfHighlightMetadataRecord(
                    id = ann.id,
                    pageIndex = ann.pageIndex,
                    mode = if (ann.type == AnnotationToolType.FREEHAND_HIGHLIGHT) "freehand" else "block",
                    boundsNorm = ann.boundsNorm,
                    pdfRectPt = listOf(llx, lly, urx, ury),
                    strokesNorm = ann.strokesNorm,
                    strokesPt = strokesPt,
                    colorArgb = ann.colorArgb,
                    strokeWidthPt = ann.strokeWidthPt,
                    extractedText = textVal,
                    note = if (ann.textContent.isNotBlank()) ann.textContent else "",
                    createdAtMillis = ann.createdAtMillis
                )
            }
    }

    private fun writeHighlightMetadataToDoc(
        doc: PDDocument,
        records: List<com.example.model.PdfHighlightMetadataRecord>
    ) {
        val json = serializeHighlightMetadata(records)
        val info = doc.documentInformation
        if (records.isEmpty()) {
            info.setCustomMetadataValue(METADATA_KEY_HIGHLIGHTS, null)
        } else {
            info.setCustomMetadataValue(METADATA_KEY_HIGHLIGHTS, json)
        }

        // Embed/refresh XMP metadata packet on the Document Catalog so highlight coordinates live in standard PDF XMP too
        val existingXmp = runCatching {
            doc.documentCatalog.metadata?.createInputStream()?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull().orEmpty()
        val updatedXmp = buildUpdatedXmpPacket(existingXmp, json, records)
        val xmpBytes = updatedXmp.toByteArray(Charsets.UTF_8)
        val pdMeta = PDMetadata(doc, ByteArrayInputStream(xmpBytes))
        doc.documentCatalog.metadata = pdMeta
    }

    companion object {
        const val METADATA_KEY_HIGHLIGHTS = "BananaPDF_HighlightCoordinates"
        private val COS_BANANA_ID = COSName.getPDFName("BananaId")
        private val COS_HIGHLIGHT_MODE = COSName.getPDFName("BananaHighlightMode")
        private val COS_STROKE_WIDTH = COSName.getPDFName("BananaStrokeWidth")

        fun readHighlightMetadataFromDoc(doc: PDDocument): List<com.example.model.PdfHighlightMetadataRecord> {
            val rawInfo = runCatching {
                doc.documentInformation?.getCustomMetadataValue(METADATA_KEY_HIGHLIGHTS)
            }.getOrNull()
            if (!rawInfo.isNullOrBlank()) {
                val parsed = parseHighlightMetadataJson(rawInfo)
                if (parsed.isNotEmpty()) return parsed
            }
            val rawXmp = runCatching {
                doc.documentCatalog?.metadata?.createInputStream()?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                }
            }.getOrNull().orEmpty()
            if (rawXmp.isNotBlank()) {
                val jsonFromXmp = extractHighlightJsonFromXmp(rawXmp)
                if (!jsonFromXmp.isNullOrBlank()) {
                    return parseHighlightMetadataJson(jsonFromXmp)
                }
            }
            return emptyList()
        }

        fun serializeHighlightMetadata(records: List<com.example.model.PdfHighlightMetadataRecord>): String {
            val arr = JSONArray()
            for (rec in records) {
                val obj = JSONObject().apply {
                    put("id", rec.id)
                    put("pageIndex", rec.pageIndex)
                    put("mode", rec.mode)
                    put("colorArgb", rec.colorArgb)
                    put("strokeWidthPt", rec.strokeWidthPt.toDouble())
                    put("extractedText", rec.extractedText)
                    put("note", rec.note)
                    put("createdAtMillis", rec.createdAtMillis)
                    put("boundsNorm", JSONObject().apply {
                        put("left", rec.boundsNorm.left.toDouble())
                        put("top", rec.boundsNorm.top.toDouble())
                        put("right", rec.boundsNorm.right.toDouble())
                        put("bottom", rec.boundsNorm.bottom.toDouble())
                    })
                    put("pdfRectPt", JSONArray().apply {
                        rec.pdfRectPt.forEach { put(it.toDouble()) }
                    })
                    if (rec.strokesNorm.isNotEmpty()) {
                        put("strokesNorm", JSONArray().apply {
                            rec.strokesNorm.forEach { stroke ->
                                put(JSONArray().apply {
                                    stroke.forEach { pt ->
                                        put(JSONArray().apply {
                                            put(pt.x.toDouble())
                                            put(pt.y.toDouble())
                                        })
                                    }
                                })
                            }
                        })
                    }
                    if (rec.strokesPt.isNotEmpty()) {
                        put("strokesPt", JSONArray().apply {
                            rec.strokesPt.forEach { stroke ->
                                put(JSONArray().apply {
                                    stroke.forEach { pt ->
                                        put(JSONArray().apply {
                                            put(pt.x.toDouble())
                                            put(pt.y.toDouble())
                                        })
                                    }
                                })
                            }
                        })
                    }
                }
                arr.put(obj)
            }
            return arr.toString()
        }

        fun parseHighlightMetadataJson(json: String): List<com.example.model.PdfHighlightMetadataRecord> {
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val bObj = obj.optJSONObject("boundsNorm") ?: continue
                        val bounds = NormalizedRect(
                            left = bObj.optDouble("left", 0.0).toFloat().coerceIn(0f, 1f),
                            top = bObj.optDouble("top", 0.0).toFloat().coerceIn(0f, 1f),
                            right = bObj.optDouble("right", 0.0).toFloat().coerceIn(0f, 1f),
                            bottom = bObj.optDouble("bottom", 0.0).toFloat().coerceIn(0f, 1f)
                        )
                        val ptArr = obj.optJSONArray("pdfRectPt")
                        val pdfRectPt = buildList {
                            if (ptArr != null) {
                                for (k in 0 until ptArr.length()) {
                                    add(ptArr.optDouble(k, 0.0).toFloat())
                                }
                            }
                        }
                        val strokesNorm = parseStrokeArray(obj.optJSONArray("strokesNorm"))
                        val strokesPt = parseStrokeArray(obj.optJSONArray("strokesPt"))
                        add(
                            com.example.model.PdfHighlightMetadataRecord(
                                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                pageIndex = obj.optInt("pageIndex", 0).coerceAtLeast(0),
                                mode = obj.optString("mode", "block").ifBlank { "block" },
                                boundsNorm = bounds,
                                pdfRectPt = pdfRectPt,
                                strokesNorm = strokesNorm,
                                strokesPt = strokesPt,
                                colorArgb = obj.optInt("colorArgb", 0x88FFE14D.toInt()),
                                strokeWidthPt = obj.optDouble("strokeWidthPt", 16.0).toFloat(),
                                extractedText = obj.optString("extractedText", ""),
                                note = obj.optString("note", ""),
                                createdAtMillis = obj.optLong("createdAtMillis", 0L)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun parseStrokeArray(outer: JSONArray?): List<List<NormalizedPoint>> {
            if (outer == null) return emptyList()
            return buildList {
                for (i in 0 until outer.length()) {
                    val strokeArr = outer.optJSONArray(i) ?: continue
                    val pts = buildList {
                        for (j in 0 until strokeArr.length()) {
                            val pair = strokeArr.optJSONArray(j) ?: continue
                            if (pair.length() >= 2) {
                                add(
                                    NormalizedPoint(
                                        x = pair.optDouble(0, 0.0).toFloat(),
                                        y = pair.optDouble(1, 0.0).toFloat()
                                    )
                                )
                            }
                        }
                    }
                    if (pts.isNotEmpty()) add(pts)
                }
            }
        }

        private fun escapeXml(value: String): String = value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        private fun unescapeXml(value: String): String = value
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")

        private fun buildUpdatedXmpPacket(
            existingXmp: String,
            highlightsJson: String,
            records: List<com.example.model.PdfHighlightMetadataRecord>
        ): String {
            val blockXml = buildString {
                append("<rdf:Description rdf:about=\"\" xmlns:bananapdf=\"https://bananapdf.local/ns/1.0/\">")
                append("<bananapdf:HighlightCount>${records.size}</bananapdf:HighlightCount>")
                append("<bananapdf:HighlightCoordinatesJson>${escapeXml(highlightsJson)}</bananapdf:HighlightCoordinatesJson>")
                if (records.isNotEmpty()) {
                    append("<bananapdf:Highlights><rdf:Seq>")
                    for (rec in records) {
                        append(
                            "<rdf:li bananapdf:id=\"${escapeXml(rec.id)}\" " +
                                "bananapdf:page=\"${rec.pageIndex + 1}\" " +
                                "bananapdf:mode=\"${escapeXml(rec.mode)}\" " +
                                "bananapdf:boundsNorm=\"${rec.boundsNorm.left},${rec.boundsNorm.top},${rec.boundsNorm.right},${rec.boundsNorm.bottom}\" " +
                                "bananapdf:pdfRectPt=\"${rec.pdfRectPt.joinToString(",")}\"/>"
                        )
                    }
                    append("</rdf:Seq></bananapdf:Highlights>")
                }
                append("</rdf:Description>")
            }

            if (existingXmp.contains("</rdf:RDF>")) {
                val stripped = existingXmp.replace(
                    Regex("<rdf:Description[^>]*xmlns:bananapdf=[^>]*>.*?</rdf:Description>", RegexOption.DOT_MATCHES_ALL),
                    ""
                )
                return stripped.replace("</rdf:RDF>", "$blockXml</rdf:RDF>")
            }

            return """
                <?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?>
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    $blockXml
                  </rdf:RDF>
                </x:xmpmeta>
                <?xpacket end="w"?>
            """.trimIndent()
        }

        private fun extractHighlightJsonFromXmp(xmp: String): String? {
            val match = Regex(
                "<bananapdf:HighlightCoordinatesJson>(.*?)</bananapdf:HighlightCoordinatesJson>",
                RegexOption.DOT_MATCHES_ALL
            ).find(xmp) ?: return null
            return unescapeXml(match.groupValues[1].trim())
        }
        private val SAMPLE_XFA_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <xdp:xdp xmlns:xdp="http://ns.adobe.com/xdp/">
              <config xmlns="http://www.xfa.org/schema/xci/3.0/">
                <present>
                  <pdf>
                    <interactive>1</interactive>
                  </pdf>
                </present>
                <acrobat>
                  <acrobat7>
                    <dynamicRender>required</dynamicRender>
                  </acrobat7>
                </acrobat>
              </config>
              <template xmlns="http://www.xfa.org/schema/xfa-template/3.3/">
                <subform name="ArchiveSubmission" layout="tb">
                  <field name="documentTitle">
                    <caption><value><text>Document Title</text></value></caption>
                    <ui><textEdit/></ui>
                    <bind ref="$.ArchiveSubmission.documentTitle"/>
                  </field>
                  <field name="reviewerEmail">
                    <caption><value><text>Reviewer Email</text></value></caption>
                    <ui><textEdit/></ui>
                    <bind ref="$.ArchiveSubmission.reviewerEmail"/>
                  </field>
                  <field name="revisionNumber">
                    <caption><value><text>Revision Number</text></value></caption>
                    <ui><numericEdit/></ui>
                    <bind ref="$.ArchiveSubmission.revisionNumber"/>
                  </field>
                  <field name="submissionDate">
                    <caption><value><text>Inspection Date</text></value></caption>
                    <ui><dateTimeEdit/></ui>
                    <bind ref="$.ArchiveSubmission.submissionDate"/>
                  </field>
                  <field name="classification">
                    <caption><value><text>Security Classification</text></value></caption>
                    <ui><choiceList/></ui>
                    <items>
                      <text>Public Archive</text>
                      <text>Internal Engineering</text>
                      <text>Confidential Legal</text>
                    </items>
                    <bind ref="$.ArchiveSubmission.classification"/>
                  </field>
                  <field name="ocrVerified">
                    <caption><value><text>OCR Searchable Layer Verified</text></value></caption>
                    <ui><checkButton/></ui>
                    <bind ref="$.ArchiveSubmission.ocrVerified"/>
                  </field>
                </subform>
              </template>
              <xfa:datasets xmlns:xfa="http://www.xfa.org/schema/xfa-data/1.0/">
                <xfa:data>
                  <ArchiveSubmission>
                    <documentTitle>Folio XFA &amp; Typography Workshop</documentTitle>
                    <reviewerEmail>archivist@folioprint.org</reviewerEmail>
                    <revisionNumber>4</revisionNumber>
                    <submissionDate>2026-11-25</submissionDate>
                    <classification>Internal Engineering</classification>
                    <ocrVerified>1</ocrVerified>
                  </ArchiveSubmission>
                </xfa:data>
              </xfa:datasets>
            </xdp:xdp>
        """.trimIndent()

        /**
         * Parses 1-based page expressions like "1, 3-5, 2" into distinct 0-based page indices.
         */
        fun parsePageRangeSpec(spec: String, totalPages: Int): Result<List<Int>> = runCatching {
            require(totalPages > 0) { "Document has no pages." }
            val trimmed = spec.trim()
            require(trimmed.isNotEmpty()) { "Enter page numbers or ranges (e.g. 1, 3-5)." }

            val indices = linkedSetOf<Int>()
            val tokens = trimmed.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            require(tokens.isNotEmpty()) { "Enter at least one page number." }

            for (token in tokens) {
                if (token.contains('-')) {
                    val parts = token.split('-').map { it.trim() }
                    require(parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
                        "Invalid range \"$token\"."
                    }
                    val start = parts[0].toIntOrNull()
                        ?: throw IllegalArgumentException("Invalid page number \"${parts[0]}\".")
                    val end = parts[1].toIntOrNull()
                        ?: throw IllegalArgumentException("Invalid page number \"${parts[1]}\".")
                    require(start in 1..totalPages && end in 1..totalPages) {
                        "Pages in \"$token\" must be between 1 and $totalPages."
                    }
                    if (start <= end) {
                        for (p in start..end) indices += (p - 1)
                    } else {
                        for (p in start downTo end) indices += (p - 1)
                    }
                } else {
                    val pageNum = token.toIntOrNull()
                        ?: throw IllegalArgumentException("Invalid page number \"$token\".")
                    require(pageNum in 1..totalPages) {
                        "Page $pageNum is out of range (1-$totalPages)."
                    }
                    indices += (pageNum - 1)
                }
            }
            require(indices.isNotEmpty()) { "Select at least one page." }
            indices.toList()
        }

        /**
         * Formats 0-based page indices into a compact 1-based range string (e.g. [0, 1, 2, 4] -> "1-3, 5").
         */
        fun formatPageRangeSpec(indices: List<Int>): String {
            if (indices.isEmpty()) return ""
            val sorted = indices.distinct().sorted()
            val parts = mutableListOf<String>()
            var runStart = sorted.first()
            var runPrev = sorted.first()

            for (i in 1 until sorted.size) {
                val curr = sorted[i]
                if (curr == runPrev + 1) {
                    runPrev = curr
                } else {
                    parts += if (runStart == runPrev) "${runStart + 1}" else "${runStart + 1}-${runPrev + 1}"
                    runStart = curr
                    runPrev = curr
                }
            }
            parts += if (runStart == runPrev) "${runStart + 1}" else "${runStart + 1}-${runPrev + 1}"
            return parts.joinToString(", ")
        }
    }
}
