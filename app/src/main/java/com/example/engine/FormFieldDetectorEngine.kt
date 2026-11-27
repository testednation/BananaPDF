package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.DetectedFieldKind
import com.example.model.DetectedFieldSource
import com.example.model.DetectedFormField
import com.example.model.NormalizedRect
import com.example.model.OcrPageResult
import com.example.model.OcrWordToken
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceCharacteristicsDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class FormFieldDetectorEngine {

    suspend fun detectFieldsOnPage(
        pdfFile: File,
        pageIndex: Int,
        pageBitmap: Bitmap?,
        ocrResult: OcrPageResult?
    ): List<DetectedFormField> = withContext(Dispatchers.Default) {
        val acroFields = extractAcroFormFieldsForPage(pdfFile, pageIndex)
        val visualLines = if (pageBitmap != null && !pageBitmap.isRecycled) {
            detectHorizontalFillLines(pageBitmap)
        } else {
            emptyList()
        }
        val visualCheckboxes = if (pageBitmap != null && !pageBitmap.isRecycled) {
            detectVisualCheckboxSquares(pageBitmap)
        } else {
            emptyList()
        }
        val ocrFields = if (ocrResult != null) {
            detectFieldsFromOcrAndGeometry(
                pageIndex = pageIndex,
                ocrResult = ocrResult,
                visualLines = visualLines,
                visualCheckboxes = visualCheckboxes
            )
        } else {
            emptyList()
        }

        mergeAndDeduplicate(acroFields, ocrFields)
    }

    /**
     * Reads existing interactive PDF AcroForm widget fields on the specified page.
     */
    suspend fun extractAcroFormFieldsForPage(
        pdfFile: File,
        pageIndex: Int
    ): List<DetectedFormField> = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) return@withContext emptyList()
        runCatching {
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use emptyList()
                val acroForm = doc.documentCatalog?.acroForm ?: return@use emptyList()
                val targetPage = doc.getPage(pageIndex)
                val mediaBox = targetPage.cropBox ?: targetPage.mediaBox
                val pw = mediaBox.width.coerceAtLeast(1f)
                val ph = mediaBox.height.coerceAtLeast(1f)
                val pageAnnObjs = targetPage.annotations.map { it.cosObject }.toSet()

                val results = mutableListOf<DetectedFormField>()
                for (field in acroForm.fieldTree) {
                    if (field !is PDTerminalField) continue
                    for ((wIdx, widget) in field.widgets.withIndex()) {
                        val belongsToPage = widget.page == targetPage ||
                            widget.cosObject in pageAnnObjs ||
                            (widget.page == null && doc.numberOfPages == 1)
                        if (!belongsToPage) continue
                        val rect = widget.rectangle ?: continue
                        val normRect = NormalizedRect(
                            left = ((rect.lowerLeftX - mediaBox.lowerLeftX) / pw).coerceIn(0f, 1f),
                            top = (1f - (rect.upperRightY - mediaBox.lowerLeftY) / ph).coerceIn(0f, 1f),
                            right = ((rect.upperRightX - mediaBox.lowerLeftX) / pw).coerceIn(0f, 1f),
                            bottom = (1f - (rect.lowerLeftY - mediaBox.lowerLeftY) / ph).coerceIn(0f, 1f)
                        )
                        if (normRect.width < 0.008f || normRect.height < 0.008f) continue

                        val rawName = field.fullyQualifiedName.orEmpty().ifBlank {
                            field.partialName.orEmpty().ifBlank { "field_${pageIndex + 1}_$wIdx" }
                        }
                        val label = field.alternateFieldName?.takeIf { it.isNotBlank() }
                            ?: humanizeFieldName(rawName)
                        val isCheckbox = field is PDCheckBox
                        val valueStr = runCatching { field.valueAsString.orEmpty() }.getOrDefault("")
                        val checked = isCheckbox && (
                            (field as PDCheckBox).isChecked ||
                                valueStr.equals("Yes", ignoreCase = true) ||
                                valueStr == "1"
                            )
                        val kind = if (isCheckbox) {
                            DetectedFieldKind.CHECKBOX
                        } else {
                            inferFieldKind(label, valueStr)
                        }

                        results += DetectedFormField(
                            id = "acro_${pageIndex}_${rawName}_$wIdx",
                            pageIndex = pageIndex,
                            fieldName = rawName,
                            label = label,
                            kind = kind,
                            source = DetectedFieldSource.ACROFORM,
                            boundsNorm = normRect,
                            value = if (isCheckbox) (if (checked) "1" else "0") else valueStr,
                            isChecked = checked,
                            confidence = 1.0f
                        )
                    }
                }
                results
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Embeds detected form fields as real interactive PDF AcroForm fields (PDTextField / PDCheckBox)
     * and optionally stamps non-empty values onto the page content stream so every viewer shows them.
     */
    suspend fun embedDetectedFormFieldsIntoPdf(
        pdfFile: File,
        fields: List<DetectedFormField>,
        stampVisualValues: Boolean = true
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(fields.isNotEmpty()) { "No detected form fields to save." }
            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.forms.tmp")
            var writtenCount = 0

            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val acroForm = doc.documentCatalog.acroForm ?: PDAcroForm(doc).also {
                    doc.documentCatalog.acroForm = it
                }
                val resources = acroForm.defaultResources ?: PDResources().also {
                    acroForm.defaultResources = it
                }
                val helvKey = COSName.getPDFName("Helv")
                if (resources.getFont(helvKey) == null) {
                    resources.put(helvKey, PDType1Font.HELVETICA)
                }
                acroForm.needAppearances = true

                val fieldsByPage = fields.groupBy { it.pageIndex }
                val existingFieldNames = acroForm.fields.associateBy { it.fullyQualifiedName }.toMutableMap()

                for ((pageIdx, pageFields) in fieldsByPage) {
                    if (pageIdx !in 0 until doc.numberOfPages) continue
                    val page = doc.getPage(pageIdx)
                    val mediaBox = page.cropBox ?: page.mediaBox
                    val pw = mediaBox.width
                    val ph = mediaBox.height

                    val visualStamps = mutableListOf<Pair<DetectedFormField, PDRectangle>>()

                    for (item in pageFields) {
                        val x1 = mediaBox.lowerLeftX + item.boundsNorm.left * pw
                        val x2 = mediaBox.lowerLeftX + item.boundsNorm.right * pw
                        val yTop = mediaBox.lowerLeftY + (1f - item.boundsNorm.top) * ph
                        val yBot = mediaBox.lowerLeftY + (1f - item.boundsNorm.bottom) * ph
                        val minSize = if (item.kind == DetectedFieldKind.CHECKBOX) 12f else 14f
                        val pdRect = PDRectangle(
                            min(x1, x2),
                            min(yBot, yTop),
                            abs(x2 - x1).coerceAtLeast(minSize),
                            abs(yTop - yBot).coerceAtLeast(minSize)
                        )

                        val safeName = sanitizeFieldName(item.fieldName.ifBlank { item.label }, pageIdx, writtenCount)
                        val existing = existingFieldNames[safeName]
                        if (existing != null) {
                            updateExistingFieldValue(existing, item)
                            visualStamps += item to pdRect
                            writtenCount++
                            continue
                        }

                        val borderStyle = PDBorderStyleDictionary().apply {
                            width = 0.8f
                            style = PDBorderStyleDictionary.STYLE_SOLID
                        }
                        val appearanceChars = PDAppearanceCharacteristicsDictionary(
                            com.tom_roush.pdfbox.cos.COSDictionary()
                        ).apply {
                            borderColour = PDColor(floatArrayOf(0.118f, 0.227f, 0.373f), PDDeviceRGB.INSTANCE)
                            background = PDColor(floatArrayOf(0.95f, 0.97f, 1.0f), PDDeviceRGB.INSTANCE)
                        }

                        if (item.kind == DetectedFieldKind.CHECKBOX) {
                            val cb = PDCheckBox(acroForm).apply {
                                partialName = safeName
                                alternateFieldName = item.label
                            }
                            val widget = cb.widgets.firstOrNull() ?: PDAnnotationWidget().also {
                                cb.widgets = listOf(it)
                            }
                            widget.rectangle = pdRect
                            widget.page = page
                            widget.borderStyle = borderStyle
                            widget.appearanceCharacteristics = appearanceChars
                            widget.cosObject.setString(COS_BANANA_FORM_ID, item.id)
                            page.annotations.add(widget)
                            acroForm.fields.add(cb)
                            if (item.isChecked || item.value == "1" || item.value.equals("true", true)) {
                                runCatching { cb.check() }
                            } else {
                                runCatching { cb.unCheck() }
                            }
                            existingFieldNames[safeName] = cb
                        } else {
                            val tf = PDTextField(acroForm).apply {
                                partialName = safeName
                                alternateFieldName = item.label
                                defaultAppearance = "/Helv 10 Tf 0.09 0.14 0.24 rg"
                            }
                            val widget = tf.widgets.firstOrNull() ?: PDAnnotationWidget().also {
                                tf.widgets = listOf(it)
                            }
                            widget.rectangle = pdRect
                            widget.page = page
                            widget.borderStyle = borderStyle
                            widget.appearanceCharacteristics = appearanceChars
                            widget.cosObject.setString(COS_BANANA_FORM_ID, item.id)
                            page.annotations.add(widget)
                            acroForm.fields.add(tf)
                            if (item.value.isNotBlank()) {
                                runCatching { tf.setValue(toWinAnsiSafe(item.value)) }
                            }
                            existingFieldNames[safeName] = tf
                        }

                        visualStamps += item to pdRect
                        writtenCount++
                    }

                    if (stampVisualValues && visualStamps.isNotEmpty()) {
                        stampFormValuesOnPage(doc, page, visualStamps)
                    }
                }

                doc.save(tempOut)
            }

            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            writtenCount
        }
    }

    private fun updateExistingFieldValue(field: PDField, item: DetectedFormField) {
        when (field) {
            is PDCheckBox -> {
                if (item.isChecked || item.value == "1" || item.value.equals("true", true)) {
                    runCatching { field.check() }
                } else {
                    runCatching { field.unCheck() }
                }
            }
            else -> {
                runCatching { field.setValue(toWinAnsiSafe(item.value)) }
            }
        }
    }

    private fun stampFormValuesOnPage(
        doc: PDDocument,
        page: PDPage,
        stamps: List<Pair<DetectedFormField, PDRectangle>>
    ) {
        val toDraw = stamps.filter { (field, _) ->
            (field.kind == DetectedFieldKind.CHECKBOX && field.isChecked) ||
                (field.kind != DetectedFieldKind.CHECKBOX && field.value.isNotBlank())
        }
        if (toDraw.isEmpty()) return

        PDPageContentStream(
            doc,
            page,
            PDPageContentStream.AppendMode.APPEND,
            true,
            true
        ).use { cs ->
            for ((field, rect) in toDraw) {
                // Soft paper backing so edited values remain legible over scanned text
                cs.saveGraphicsState()
                cs.setNonStrokingColor(0.97f, 0.98f, 1.0f)
                cs.addRect(rect.lowerLeftX, rect.lowerLeftY, rect.width, rect.height)
                cs.fill()
                cs.setStrokingColor(0.118f, 0.227f, 0.373f)
                cs.setLineWidth(0.6f)
                cs.addRect(rect.lowerLeftX, rect.lowerLeftY, rect.width, rect.height)
                cs.stroke()
                cs.restoreGraphicsState()

                if (field.kind == DetectedFieldKind.CHECKBOX) {
                    cs.saveGraphicsState()
                    cs.setStrokingColor(0.09f, 0.20f, 0.36f)
                    cs.setLineWidth(1.6f)
                    val x = rect.lowerLeftX
                    val y = rect.lowerLeftY
                    val w = rect.width
                    val h = rect.height
                    cs.moveTo(x + w * 0.20f, y + h * 0.48f)
                    cs.lineTo(x + w * 0.44f, y + h * 0.22f)
                    cs.lineTo(x + w * 0.82f, y + h * 0.78f)
                    cs.stroke()
                    cs.restoreGraphicsState()
                } else {
                    val safe = toWinAnsiSafe(field.value).take(90)
                    if (safe.isNotEmpty()) {
                        val fontSize = (rect.height * 0.62f).coerceIn(8f, 12.5f)
                        val textY = rect.lowerLeftY + ((rect.height - fontSize) * 0.5f).coerceAtLeast(2f) + 1f
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, fontSize)
                        cs.setNonStrokingColor(0.08f, 0.14f, 0.24f)
                        cs.newLineAtOffset(rect.lowerLeftX + 3.5f, textY)
                        cs.showText(safe)
                        cs.endText()
                    }
                }
            }
        }
    }

    companion object {
        private val COS_BANANA_FORM_ID = COSName.getPDFName("BananaFormFieldId")

        private val NON_FORM_HEADER_WORDS = setOf(
            "metrics", "verified", "summary", "overview", "instructions", "example",
            "warning", "caution", "disclaimer", "chapter", "section", "figure", "table"
        )

        private val EXPLICIT_FORM_LABEL_HINTS = setOf(
            "name", "first", "last", "full", "date", "dob", "birth", "email", "e-mail",
            "phone", "tel", "mobile", "fax", "address", "street", "city", "state", "zip",
            "postal", "country", "signature", "sign", "initials", "title", "company",
            "organization", "department", "inspector", "reviewer", "applicant", "patient",
            "employee", "reference", "code", "id", "number", "account", "invoice", "amount",
            "total", "price", "qty", "quantity", "tax", "ssn", "license", "notes", "comments"
        )

        private val CHECKBOX_OPEN_TOKENS = setOf("[]", "[ ]", "☐", "□", "()", "( )")
        private val CHECKBOX_CHECKED_TOKENS = setOf("[x]", "[X]", "☑", "☒", "■", "(x)", "(X)")

        /**
         * Pure-logic form field detector combining ML Kit OCR token geometry with optional
         * bitmap-detected horizontal fill lines and checkbox squares.
         */
        fun detectFieldsFromOcrAndGeometry(
            pageIndex: Int,
            ocrResult: OcrPageResult,
            visualLines: List<NormalizedRect> = emptyList(),
            visualCheckboxes: List<NormalizedRect> = emptyList()
        ): List<DetectedFormField> {
            val detected = mutableListOf<DetectedFormField>()
            val lines = reconstructOcrLines(ocrResult)
            val usedVisualLines = mutableSetOf<Int>()
            val usedVisualCheckboxes = mutableSetOf<Int>()

            for (lineTokens in lines) {
                if (lineTokens.isEmpty()) continue
                val lineBounds = unionRects(lineTokens.map { it.boundsNorm })
                val firstTokenText = lineTokens.first().text.trim()

                // 1. Explicit OCR checkbox glyph at start of line (e.g., "[ ] Agree", "☑ Verified")
                val startsWithOpenBox = firstTokenText in CHECKBOX_OPEN_TOKENS ||
                    firstTokenText.startsWith("☐") || firstTokenText.startsWith("□")
                val startsWithCheckedBox = firstTokenText in CHECKBOX_CHECKED_TOKENS ||
                    firstTokenText.startsWith("☑") || firstTokenText.startsWith("☒")
                if (startsWithOpenBox || startsWithCheckedBox) {
                    val restTokens = lineTokens.drop(1)
                    val labelText = if (restTokens.isNotEmpty()) {
                        restTokens.joinToString(" ") { it.text }.trim()
                    } else {
                        firstTokenText.drop(1).trim().ifBlank { "Checkbox" }
                    }
                    val boxRect = lineTokens.first().boundsNorm.let { b ->
                        val side = max(b.height, 0.018f).coerceAtMost(0.036f)
                        NormalizedRect(b.left, b.top, (b.left + side).coerceAtMost(0.98f), (b.top + side).coerceAtMost(0.98f))
                    }
                    detected += DetectedFormField(
                        id = "ocr_cb_${pageIndex}_${detected.size}_${UUID.randomUUID().toString().take(4)}",
                        pageIndex = pageIndex,
                        fieldName = sanitizeFieldName(labelText, pageIndex, detected.size),
                        label = labelText.take(48),
                        kind = DetectedFieldKind.CHECKBOX,
                        source = DetectedFieldSource.OCR_CHECKBOX,
                        boundsNorm = boxRect,
                        labelBoundsNorm = if (restTokens.isNotEmpty()) unionRects(restTokens.map { it.boundsNorm }) else null,
                        value = if (startsWithCheckedBox) "1" else "0",
                        isChecked = startsWithCheckedBox,
                        confidence = 0.90f
                    )
                    continue
                }

                // 2. Visual hollow checkbox square immediately to the left of an OCR line
                val matchedCbIdx = visualCheckboxes.indexOfFirst { cb ->
                    val verticalOverlap = min(cb.bottom, lineBounds.bottom) - max(cb.top, lineBounds.top)
                    val gapX = lineBounds.left - cb.right
                    verticalOverlap > -0.01f && gapX in -0.005f..0.045f
                }
                if (matchedCbIdx >= 0 && matchedCbIdx !in usedVisualCheckboxes) {
                    usedVisualCheckboxes += matchedCbIdx
                    val cbRect = visualCheckboxes[matchedCbIdx]
                    val labelText = lineTokens.joinToString(" ") { it.text }.trim().take(54)
                    if (labelText.isNotEmpty()) {
                        detected += DetectedFormField(
                            id = "vis_cb_${pageIndex}_${detected.size}_${UUID.randomUUID().toString().take(4)}",
                            pageIndex = pageIndex,
                            fieldName = sanitizeFieldName(labelText, pageIndex, detected.size),
                            label = labelText,
                            kind = DetectedFieldKind.CHECKBOX,
                            source = DetectedFieldSource.VISUAL_BOX,
                            boundsNorm = cbRect,
                            labelBoundsNorm = lineBounds,
                            value = "0",
                            isChecked = false,
                            confidence = 0.86f
                        )
                        continue
                    }
                }

                // 3. Colon-separated form fields on a single line (supports 1 or 2 columns on same line)
                val colonIndices = lineTokens.indices.filter { idx ->
                    val txt = lineTokens[idx].text.trim()
                    txt.endsWith(":") && txt.length >= 2 && !txt.all { ch -> ch.isDigit() || ch == ':' }
                }

                if (colonIndices.isNotEmpty()) {
                    var segmentStart = 0
                    for ((cPos, colonIdx) in colonIndices.withIndex()) {
                        val labelSlice = lineTokens.subList(segmentStart, colonIdx + 1)
                        val labelRaw = labelSlice.joinToString(" ") { it.text }.trim().trimEnd(':').trim()
                        val nextColonIdx = colonIndices.getOrNull(cPos + 1)

                        // Decide where value tokens end before the next label on the same line
                        val valueEndExclusive = if (nextColonIdx != null) {
                            findNextLabelStartIndex(lineTokens, colonIdx + 1, nextColonIdx)
                        } else {
                            lineTokens.size
                        }
                        val valueTokens = if (colonIdx + 1 < valueEndExclusive) {
                            lineTokens.subList(colonIdx + 1, valueEndExclusive)
                        } else {
                            emptyList()
                        }
                        segmentStart = valueEndExclusive

                        if (!isPlausibleFormLabel(labelRaw, hasValue = valueTokens.isNotEmpty())) {
                            continue
                        }

                        val labelBounds = unionRects(labelSlice.map { it.boundsNorm })
                        val nextSegmentLeft = if (valueEndExclusive < lineTokens.size) {
                            lineTokens[valueEndExclusive].boundsNorm.left
                        } else {
                            0.94f
                        }

                        // Check if there is a visual horizontal line immediately to the right of this label
                        val adjacentLineIdx = visualLines.indexOfFirst { vl ->
                            abs(vl.bottom - labelBounds.bottom) <= 0.022f &&
                                vl.left >= labelBounds.right - 0.015f &&
                                vl.left <= labelBounds.right + 0.08f
                        }

                        val cleanedValue = valueTokens
                            .joinToString(" ") { it.text }
                            .replace(Regex("[_\\.]{3,}"), "")
                            .trim()

                        val fieldRect = when {
                            adjacentLineIdx >= 0 -> {
                                usedVisualLines += adjacentLineIdx
                                val vl = visualLines[adjacentLineIdx]
                                NormalizedRect(
                                    left = vl.left.coerceAtLeast(labelBounds.right + 0.008f),
                                    top = (labelBounds.top - 0.004f).coerceAtLeast(0.01f),
                                    right = vl.right.coerceAtMost(nextSegmentLeft - 0.01f),
                                    bottom = (vl.bottom + 0.004f).coerceAtMost(0.98f)
                                )
                            }
                            valueTokens.isNotEmpty() -> {
                                val valBounds = unionRects(valueTokens.map { it.boundsNorm })
                                NormalizedRect(
                                    left = (valBounds.left - 0.006f).coerceAtLeast(labelBounds.right + 0.005f),
                                    top = (min(labelBounds.top, valBounds.top) - 0.004f).coerceAtLeast(0.01f),
                                    right = max(valBounds.right + 0.02f, labelBounds.right + 0.24f)
                                        .coerceAtMost(nextSegmentLeft - 0.01f)
                                        .coerceAtMost(0.94f),
                                    bottom = (max(labelBounds.bottom, valBounds.bottom) + 0.005f).coerceAtMost(0.98f)
                                )
                            }
                            else -> {
                                val fieldLeft = (labelBounds.right + 0.012f).coerceAtMost(0.84f)
                                val fieldRight = (nextSegmentLeft - 0.015f)
                                    .coerceAtLeast(fieldLeft + 0.14f)
                                    .coerceAtMost(0.94f)
                                NormalizedRect(
                                    left = fieldLeft,
                                    top = (labelBounds.top - 0.004f).coerceAtLeast(0.01f),
                                    right = fieldRight,
                                    bottom = (labelBounds.bottom + 0.006f).coerceAtMost(0.98f)
                                )
                            }
                        }

                        if (fieldRect.width >= 0.05f && fieldRect.height >= 0.012f) {
                            val kind = inferFieldKind(labelRaw, cleanedValue)
                            val source = if (adjacentLineIdx >= 0) {
                                DetectedFieldSource.OCR_BLANK_LINE
                            } else {
                                DetectedFieldSource.OCR_LABEL_VALUE
                            }
                            detected += DetectedFormField(
                                id = "ocr_f_${pageIndex}_${detected.size}_${UUID.randomUUID().toString().take(4)}",
                                pageIndex = pageIndex,
                                fieldName = sanitizeFieldName(labelRaw, pageIndex, detected.size),
                                label = labelRaw,
                                kind = kind,
                                source = source,
                                boundsNorm = fieldRect,
                                labelBoundsNorm = labelBounds,
                                value = cleanedValue,
                                confidence = if (cleanedValue.isNotBlank() || adjacentLineIdx >= 0) 0.92f else 0.80f
                            )
                        }
                    }
                    continue
                }

                // 4. Underscore / dotted blank runs on the line without a colon (e.g. "Signature ____________")
                val blankIdx = lineTokens.indexOfFirst { token ->
                    val t = token.text.trim()
                    t.length >= 3 && (t.count { it == '_' } >= 3 || t.count { it == '.' } >= 4)
                }
                if (blankIdx > 0) {
                    val labelSlice = lineTokens.subList(0, blankIdx)
                    val labelRaw = labelSlice.joinToString(" ") { it.text }.trim().trimEnd(':').trim()
                    if (labelRaw.isNotEmpty() && labelRaw.length <= 36) {
                        val labelBounds = unionRects(labelSlice.map { it.boundsNorm })
                        val blankBounds = unionRects(lineTokens.subList(blankIdx, lineTokens.size).map { it.boundsNorm })
                        val fieldRect = NormalizedRect(
                            left = blankBounds.left,
                            top = (min(labelBounds.top, blankBounds.top) - 0.004f).coerceAtLeast(0.01f),
                            right = max(blankBounds.right, blankBounds.left + 0.16f).coerceAtMost(0.95f),
                            bottom = (max(labelBounds.bottom, blankBounds.bottom) + 0.005f).coerceAtMost(0.98f)
                        )
                        detected += DetectedFormField(
                            id = "ocr_u_${pageIndex}_${detected.size}_${UUID.randomUUID().toString().take(4)}",
                            pageIndex = pageIndex,
                            fieldName = sanitizeFieldName(labelRaw, pageIndex, detected.size),
                            label = labelRaw,
                            kind = inferFieldKind(labelRaw, ""),
                            source = DetectedFieldSource.OCR_BLANK_LINE,
                            boundsNorm = fieldRect,
                            labelBoundsNorm = labelBounds,
                            value = "",
                            confidence = 0.88f
                        )
                    }
                }
            }

            // 5. Remaining visual horizontal fill lines associated with adjacent OCR labels (left or immediately above)
            for ((vlIdx, vl) in visualLines.withIndex()) {
                if (vlIdx in usedVisualLines) continue
                val nearestLabelLine = lines.firstOrNull { lt ->
                    val lb = unionRects(lt.map { it.boundsNorm })
                    val text = lt.joinToString(" ") { it.text }.trim()
                    if (text.length > 36 || text.split(' ').size > 5) return@firstOrNull false
                    val isLeftLabel = abs(lb.bottom - vl.bottom) <= 0.022f &&
                        lb.right <= vl.left + 0.02f && (vl.left - lb.right) <= 0.07f
                    val isAboveLabel = lb.bottom <= vl.top + 0.01f &&
                        (vl.top - lb.bottom) in 0.002f..0.045f &&
                        abs(lb.left - vl.left) <= 0.06f
                    isLeftLabel || isAboveLabel
                }
                if (nearestLabelLine != null) {
                    val labelRaw = nearestLabelLine.joinToString(" ") { it.text }.trim().trimEnd(':').trim()
                    if (labelRaw.isNotEmpty() && isPlausibleFormLabel(labelRaw, hasValue = true)) {
                        val lb = unionRects(nearestLabelLine.map { it.boundsNorm })
                        val fieldHeight = max(lb.height * 1.25f, 0.026f).coerceAtMost(0.05f)
                        val fieldRect = NormalizedRect(
                            left = vl.left,
                            top = (vl.bottom - fieldHeight).coerceAtLeast(0.01f),
                            right = vl.right,
                            bottom = (vl.bottom + 0.004f).coerceAtMost(0.98f)
                        )
                        detected += DetectedFormField(
                            id = "vis_ln_${pageIndex}_${detected.size}_${UUID.randomUUID().toString().take(4)}",
                            pageIndex = pageIndex,
                            fieldName = sanitizeFieldName(labelRaw, pageIndex, detected.size),
                            label = labelRaw,
                            kind = inferFieldKind(labelRaw, ""),
                            source = DetectedFieldSource.OCR_BLANK_LINE,
                            boundsNorm = fieldRect,
                            labelBoundsNorm = lb,
                            value = "",
                            confidence = 0.84f
                        )
                    }
                }
            }

            return detected
        }

        private fun reconstructOcrLines(ocrResult: OcrPageResult): List<List<OcrWordToken>> {
            if (ocrResult.words.isNotEmpty()) {
                return ocrResult.words
                    .groupBy { it.lineIndex }
                    .toSortedMap()
                    .values
                    .map { line -> line.sortedBy { it.boundsNorm.left } }
            }
            // Fallback: build synthetic line tokens from OCR blocks
            return ocrResult.blocks.flatMapIndexed { bIdx, block ->
                val rawLines = block.text.lines().filter { it.isNotBlank() }
                if (rawLines.isEmpty()) return@flatMapIndexed emptyList()
                val step = block.boundsNorm.height / rawLines.size.toFloat()
                rawLines.mapIndexed { lIdx, lineText ->
                    val top = block.boundsNorm.top + lIdx * step
                    val bottom = (top + step).coerceAtMost(block.boundsNorm.bottom)
                    val words = lineText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    val charTotal = words.sumOf { it.length }.coerceAtLeast(1)
                    var cursorX = block.boundsNorm.left
                    words.map { w ->
                        val frac = w.length.toFloat() / charTotal.toFloat()
                        val width = (block.boundsNorm.width * frac).coerceAtLeast(0.02f)
                        val tok = OcrWordToken(
                            text = w,
                            boundsNorm = NormalizedRect(
                                left = cursorX,
                                top = top,
                                right = (cursorX + width).coerceAtMost(block.boundsNorm.right),
                                bottom = bottom
                            ),
                            lineIndex = bIdx * 100 + lIdx
                        )
                        cursorX = (cursorX + width + 0.008f).coerceAtMost(block.boundsNorm.right)
                        tok
                    }
                }
            }
        }

        private fun findNextLabelStartIndex(
            tokens: List<OcrWordToken>,
            fromIdx: Int,
            nextColonIdx: Int
        ): Int {
            // Walk back up to 2 tokens before nextColonIdx if separated by a wider gap
            var candidate = nextColonIdx
            val maxLookback = max(fromIdx, nextColonIdx - 2)
            for (i in nextColonIdx downTo maxLookback + 1) {
                val gap = tokens[i].boundsNorm.left - tokens[i - 1].boundsNorm.right
                if (gap > 0.035f) {
                    candidate = i
                    break
                }
                candidate = i - 1
            }
            return candidate.coerceIn(fromIdx, nextColonIdx)
        }

        private fun isPlausibleFormLabel(label: String, hasValue: Boolean): Boolean {
            if (label.isBlank() || label.length > 36) return false
            val words = label.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (words.isEmpty() || words.size > 4) return false
            val lower = label.lowercase(Locale.US)
            if (lower.startsWith("-") || lower.startsWith("•")) return false
            if (!hasValue && NON_FORM_HEADER_WORDS.any { lower.contains(it) }) return false
            if (hasValue) return true
            return EXPLICIT_FORM_LABEL_HINTS.any { hint -> lower.contains(hint) }
        }

        fun inferFieldKind(label: String, value: String): DetectedFieldKind {
            val l = label.lowercase(Locale.US)
            val v = value.trim()
            return when {
                l.contains("sign") || l.contains("initial") -> DetectedFieldKind.SIGNATURE
                l.contains("email") || l.contains("e-mail") || (v.contains("@") && v.contains(".")) -> DetectedFieldKind.EMAIL
                l.contains("phone") || l.contains("tel") || l.contains("mobile") || l.contains("fax") -> DetectedFieldKind.PHONE
                l.contains("date") || l.contains("dob") || l.contains("birth") || l.contains("issued") || l.contains("expir") -> DetectedFieldKind.DATE
                l.contains("amount") || l.contains("total") || l.contains("price") || l.contains("cost") ||
                    l.contains("qty") || l.contains("quantity") || l.contains("zip") || l.contains("postal") ||
                    l.contains("age") || l.contains("ssn") || l.contains("salary") -> DetectedFieldKind.NUMERIC
                else -> DetectedFieldKind.TEXT
            }
        }

        /**
         * Scans a page bitmap for thin horizontal dark segments typical of form fill lines.
         */
        fun detectHorizontalFillLines(bitmap: Bitmap): List<NormalizedRect> {
            val targetW = 480
            val scale = targetW.toFloat() / bitmap.width.toFloat().coerceAtLeast(1f)
            val w = targetW.coerceAtMost(bitmap.width).coerceAtLeast(64)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(64).coerceAtMost(960)
            val scaled = if (bitmap.width > targetW) {
                Bitmap.createScaledBitmap(bitmap, w, h, true)
            } else {
                bitmap
            }
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            if (scaled !== bitmap) scaled.recycle()

            val minRunPx = (w * 0.14f).toInt().coerceAtLeast(28)
            val maxRunPx = (w * 0.78f).toInt()
            val candidates = mutableListOf<NormalizedRect>()

            fun isDark(x: Int, y: Int): Boolean {
                val p = pixels[y * w + x]
                val lum = (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
                return lum < 155
            }

            var y = (h * 0.06f).toInt()
            val maxY = (h * 0.94f).toInt()
            while (y < maxY) {
                var x = (w * 0.04f).toInt()
                val maxX = (w * 0.96f).toInt()
                while (x < maxX) {
                    if (isDark(x, y)) {
                        val startX = x
                        var misses = 0
                        while (x < maxX) {
                            if (isDark(x, y)) {
                                misses = 0
                            } else {
                                misses++
                                if (misses > 2) break
                            }
                            x++
                        }
                        val endX = x - misses
                        val runLen = endX - startX
                        if (runLen in minRunPx..maxRunPx) {
                            // Verify it's a thin line (light space 5px above and 4px below)
                            val aboveY = (y - 5).coerceAtLeast(0)
                            val belowY = (y + 4).coerceAtMost(h - 1)
                            var clearAbove = 0
                            var clearBelow = 0
                            val step = (runLen / 12).coerceAtLeast(1)
                            var samples = 0
                            var sx = startX
                            while (sx < endX) {
                                if (!isDark(sx, aboveY)) clearAbove++
                                if (!isDark(sx, belowY)) clearBelow++
                                samples++
                                sx += step
                            }
                            if (samples > 0 && clearAbove >= samples * 0.75f && clearBelow >= samples * 0.65f) {
                                candidates += NormalizedRect(
                                    left = startX.toFloat() / w.toFloat(),
                                    top = (y - 2).coerceAtLeast(0).toFloat() / h.toFloat(),
                                    right = endX.toFloat() / w.toFloat(),
                                    bottom = (y + 2).coerceAtMost(h - 1).toFloat() / h.toFloat()
                                )
                            }
                        }
                    } else {
                        x++
                    }
                }
                y++
            }

            // Merge adjacent horizontal lines detected on neighboring rows
            val merged = mutableListOf<NormalizedRect>()
            for (c in candidates) {
                val dupIdx = merged.indexOfFirst { m ->
                    abs(m.bottom - c.bottom) < 0.012f &&
                        min(m.right, c.right) - max(m.left, c.left) > 0.05f
                }
                if (dupIdx < 0) merged += c
            }
            return merged
        }

        /**
         * Scans a page bitmap for small hollow square outlines typical of printed checkboxes.
         */
        fun detectVisualCheckboxSquares(bitmap: Bitmap): List<NormalizedRect> {
            val targetW = 480
            val scale = targetW.toFloat() / bitmap.width.toFloat().coerceAtLeast(1f)
            val w = targetW.coerceAtMost(bitmap.width).coerceAtLeast(64)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(64).coerceAtMost(960)
            val scaled = if (bitmap.width > targetW) {
                Bitmap.createScaledBitmap(bitmap, w, h, true)
            } else {
                bitmap
            }
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            if (scaled !== bitmap) scaled.recycle()

            fun isDark(x: Int, y: Int): Boolean {
                if (x !in 0 until w || y !in 0 until h) return false
                val p = pixels[y * w + x]
                val lum = (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
                return lum < 160
            }

            val minSide = (w * 0.015f).toInt().coerceAtLeast(7)
            val maxSide = (w * 0.042f).toInt().coerceAtLeast(minSide + 4)
            val boxes = mutableListOf<NormalizedRect>()

            var y = (h * 0.05f).toInt()
            val maxY = (h * 0.94f).toInt()
            while (y < maxY) {
                var x = (w * 0.03f).toInt()
                val maxX = (w * 0.92f).toInt()
                while (x < maxX) {
                    if (isDark(x, y) && !isDark(x, y - 1) && !isDark(x - 1, y)) {
                        var rx = x
                        while (rx < maxX && rx - x <= maxSide + 2 && isDark(rx, y)) rx++
                        val topW = rx - x
                        if (topW in minSide..maxSide) {
                            var by = y
                            while (by < maxY && by - y <= maxSide + 2 && isDark(x, by)) by++
                            val leftH = by - y
                            if (leftH in minSide..maxSide && abs(topW - leftH) <= 4) {
                                val rightX = rx - 1
                                val botY = by - 1
                                var botDark = 0
                                for (k in x..rightX) if (isDark(k, botY)) botDark++
                                var rightDark = 0
                                for (k in y..botY) if (isDark(rightX, k)) rightDark++
                                val centerClear = !isDark(x + topW / 2, y + leftH / 2)
                                if (botDark >= topW * 0.7f && rightDark >= leftH * 0.7f && centerClear) {
                                    val rect = NormalizedRect(
                                        left = x.toFloat() / w.toFloat(),
                                        top = y.toFloat() / h.toFloat(),
                                        right = rightX.toFloat() / w.toFloat(),
                                        bottom = botY.toFloat() / h.toFloat()
                                    )
                                    if (boxes.none { rectIou(it, rect) > 0.25f }) {
                                        boxes += rect
                                    }
                                    x = rightX + 2
                                    continue
                                }
                            }
                        }
                    }
                    x++
                }
                y++
            }
            return boxes
        }

        private fun mergeAndDeduplicate(
            acroFields: List<DetectedFormField>,
            ocrFields: List<DetectedFormField>
        ): List<DetectedFormField> {
            val out = mutableListOf<DetectedFormField>()
            out += acroFields
            for (candidate in ocrFields) {
                val overlapsExisting = out.any { existing ->
                    rectIou(existing.boundsNorm, candidate.boundsNorm) > 0.35f ||
                        (existing.label.equals(candidate.label, ignoreCase = true) &&
                            abs(existing.boundsNorm.top - candidate.boundsNorm.top) < 0.03f)
                }
                if (!overlapsExisting) {
                    out += candidate
                }
            }
            return out.sortedWith(compareBy<DetectedFormField> { it.boundsNorm.top }.thenBy { it.boundsNorm.left })
        }

        private fun unionRects(rects: List<NormalizedRect>): NormalizedRect {
            return NormalizedRect(
                left = rects.minOf { it.left },
                top = rects.minOf { it.top },
                right = rects.maxOf { it.right },
                bottom = rects.maxOf { it.bottom }
            )
        }

        private fun rectIou(a: NormalizedRect, b: NormalizedRect): Float {
            val interL = max(a.left, b.left)
            val interT = max(a.top, b.top)
            val interR = min(a.right, b.right)
            val interB = min(a.bottom, b.bottom)
            if (interR <= interL || interB <= interT) return 0f
            val interArea = (interR - interL) * (interB - interT)
            val unionArea = a.width * a.height + b.width * b.height - interArea
            return if (unionArea <= 0f) 0f else interArea / unionArea
        }

        private fun sanitizeFieldName(raw: String, pageIndex: Int, index: Int): String {
            val base = raw.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(28)
                .ifBlank { "field" }
            return "${base}_p${pageIndex + 1}_${index + 1}"
        }

        private fun humanizeFieldName(raw: String): String {
            return raw.substringAfterLast('.')
                .replace(Regex("_p\\d+_\\d+$"), "")
                .replace('_', ' ')
                .replace(Regex("([a-z])([A-Z])"), "$1 $2")
                .trim()
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Form Field" }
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
    }
}
