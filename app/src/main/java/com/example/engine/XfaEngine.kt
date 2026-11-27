package com.example.engine

import com.example.model.XfaFieldType
import com.example.model.XfaFormField
import com.example.model.XfaFormSection
import com.example.model.XfaInspectionResult
import com.example.model.XfaPacketInfo
import com.example.model.XfaPresence
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDXFAResource
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.math.abs

class XfaEngine {

    private data class ExtractedPackets(
        val storageMode: String,
        val isCosArray: Boolean,
        val rawPackets: LinkedHashMap<String, ByteArray>,
        val packetInfos: List<XfaPacketInfo>,
        val templateElement: Element?,
        val datasetsElement: Element?,
        val configXml: String,
        val combinedXml: String
    )

    private data class DatasetsLookup(
        val valuesByPath: Map<String, String>,
        val valuesByName: Map<String, String>,
        val instanceCountsByPath: Map<String, Int>
    )

    private data class SectionContext(
        val id: String,
        val title: String
    )

    private data class RepeatingContext(
        val groupPath: String,
        val groupName: String,
        val instanceIndex: Int,
        val maxOccurs: Int
    )

    suspend fun inspectXfa(pdfFile: File): XfaInspectionResult = withContext(Dispatchers.IO) {
        PdfPasswordSession.loadDocument(pdfFile).use { doc ->
            val acroForm = doc.documentCatalog.acroForm
            if (acroForm == null) {
                return@withContext XfaInspectionResult(
                    hasXfa = false,
                    xfaPresence = XfaPresence.NONE,
                    packets = emptyList(),
                    fields = emptyList(),
                    fullXdpXml = "",
                    acroFormFieldCount = 0
                )
            }

            val acroCount = runCatching { acroForm.fieldTree.count() }.getOrDefault(0)
            val xfa: PDXFAResource? = acroForm.xfa
            if (xfa == null) {
                return@withContext XfaInspectionResult(
                    hasXfa = false,
                    xfaPresence = if (acroCount > 0) XfaPresence.ACROFORM_ONLY else XfaPresence.NONE,
                    packets = emptyList(),
                    fields = emptyList(),
                    fullXdpXml = "",
                    acroFormFieldCount = acroCount
                )
            }

            val extracted = extractXfaPackets(xfa)
            val datasetsLookup = extractDatasetsLookup(extracted.datasetsElement)

            val sections = linkedMapOf<String, XfaFormSection>()
            val fields = mutableListOf<XfaFormField>()
            var detectedFormTitle = doc.documentInformation?.title?.trim().orEmpty()

            if (extracted.templateElement != null) {
                val rootSubform = findChildByLocalName(extracted.templateElement, "subform")
                    ?: extracted.templateElement
                if (detectedFormTitle.isBlank()) {
                    detectedFormTitle = extractFirstHeadingFromSubform(rootSubform)
                        ?: humanizeIdentifier(rootSubform.getAttribute("name"))
                }
                parseTemplateHierarchy(
                    element = extracted.templateElement,
                    pathPrefix = "",
                    unindexedPathPrefix = "",
                    currentSection = SectionContext("general", "Form Fields"),
                    repeatingCtx = null,
                    datasets = datasetsLookup,
                    outSections = sections,
                    outFields = fields
                )
            }

            // Ensure every field references a registered section
            val orderedSections = mutableListOf<XfaFormSection>()
            val usedSectionIds = fields.map { it.sectionId }.toSet()
            for ((secId, sec) in sections) {
                if (secId in usedSectionIds) {
                    orderedSections += sec
                }
            }
            for (field in fields) {
                if (orderedSections.none { it.id == field.sectionId }) {
                    orderedSections += XfaFormSection(
                        id = field.sectionId,
                        title = field.sectionTitle,
                        repeatingGroupPath = field.repeatingGroupPath,
                        repeatingGroupName = field.repeatingGroupName,
                        canRepeat = field.repeatingGroupPath != null,
                        maxOccurs = field.maxOccurs
                    )
                }
            }

            val evaluatedFields = evaluateCalculations(fields)

            val isConfigDynamic = extracted.configXml.contains("dynamic", ignoreCase = true) ||
                extracted.configXml.contains("<dynamicRender>required", ignoreCase = true) ||
                extracted.configXml.contains("layout", ignoreCase = true)

            val isDynamicShell = detectDynamicXfaShellPage(doc)
            val presence = if (isConfigDynamic || isDynamicShell || (evaluatedFields.isNotEmpty() && acroCount == 0)) {
                XfaPresence.DYNAMIC_XFA
            } else {
                XfaPresence.STATIC_XFA
            }

            XfaInspectionResult(
                hasXfa = true,
                xfaPresence = presence,
                packets = extracted.packetInfos,
                fields = evaluatedFields,
                fullXdpXml = extracted.combinedXml,
                acroFormFieldCount = acroCount,
                sections = orderedSections,
                formTitle = detectedFormTitle.ifBlank { pdfFile.nameWithoutExtension },
                isDynamicShellOnly = isDynamicShell,
                packetStorageMode = extracted.storageMode
            )
        }
    }

    suspend fun applyFieldEdits(
        pdfFile: File,
        updatedFields: List<XfaFormField>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val evaluatedFields = evaluateCalculations(updatedFields)
            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.tmp")
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val acroForm = doc.documentCatalog.acroForm
                    ?: error("Document has no AcroForm/XFA dictionary.")
                val xfa = acroForm.xfa ?: error("Document does not contain an XFA resource.")
                val cosBase = resolveCosBase(xfa.cosObject)

                if (cosBase is COSArray) {
                    applyEditsToCosArrayXfa(doc, cosBase, evaluatedFields)
                } else {
                    val xmlDoc = parseXml(stripBom(xfa.bytes ?: ByteArray(0)))
                        ?: error("Failed to parse XFA XML payload.")
                    val dataRoot = findOrCreateDatasetsDataRoot(xmlDoc)
                    writeFieldsToDataRoot(xmlDoc, dataRoot, evaluatedFields)
                    val updatedXmlBytes = serializeNode(xmlDoc, pretty = false).toByteArray(Charsets.UTF_8)
                    val newStream = PDStream(doc, ByteArrayInputStream(updatedXmlBytes), COSName.FLATE_DECODE)
                    acroForm.xfa = PDXFAResource(newStream.cosObject)
                }

                // Sync matching AcroForm fields on hybrid PDFs
                for (field in evaluatedFields) {
                    runCatching {
                        acroForm.getField(field.name)?.setValue(field.value)
                    }
                }

                doc.save(tempOut)
            }
            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            Unit
        }
    }

    suspend fun applyRawXdpXml(
        pdfFile: File,
        rawXml: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = stripBom(rawXml.toByteArray(Charsets.UTF_8))
            val parsed = parseXml(bytes) ?: error("Invalid XFA XML syntax. Check closing tags.")
            val normalizedBytes = serializeNode(parsed, pretty = false).toByteArray(Charsets.UTF_8)

            val tempOut = File(pdfFile.parentFile, "${pdfFile.name}.tmp")
            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val acroForm = doc.documentCatalog.acroForm ?: PDAcroForm(doc).also {
                    doc.documentCatalog.acroForm = it
                }
                val newStream = PDStream(doc, ByteArrayInputStream(normalizedBytes), COSName.FLATE_DECODE)
                acroForm.xfa = PDXFAResource(newStream.cosObject)
                doc.save(tempOut)
            }
            if (!tempOut.renameTo(pdfFile)) {
                tempOut.copyTo(pdfFile, overwrite = true)
                tempOut.delete()
            }
            Unit
        }
    }

    /**
     * Flattens filled Dynamic/Static XFA form values into a clean, universally readable
     * multi-page standard PDF (preserving sections, repeating tables, radio/choice labels,
     * checkboxes, and FormCalc totals).
     */
    suspend fun flattenXfaToStandardPdf(
        inspection: XfaInspectionResult,
        filledFields: List<XfaFormField>,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val evaluated = evaluateCalculations(filledFields)
            val fieldsBySection = evaluated.groupBy { it.sectionId }
            val sectionsToRender = if (inspection.sections.isNotEmpty()) {
                inspection.sections
            } else {
                fieldsBySection.keys.map { secId ->
                    val first = fieldsBySection[secId]?.firstOrNull()
                    XfaFormSection(
                        id = secId,
                        title = first?.sectionTitle ?: "Form Fields",
                        repeatingGroupPath = first?.repeatingGroupPath,
                        repeatingGroupName = first?.repeatingGroupName,
                        canRepeat = first?.repeatingGroupPath != null
                    )
                }
            }

            PDDocument().use { outDoc ->
                val pageWidth = PDRectangle.LETTER.width
                val pageHeight = PDRectangle.LETTER.height
                val marginX = 48f
                val contentWidth = pageWidth - marginX * 2f
                val bottomLimit = 56f

                var page = PDPage(PDRectangle.LETTER)
                outDoc.addPage(page)
                var cs = PDPageContentStream(outDoc, page)
                var y = pageHeight - 48f

                fun newPage() {
                    cs.close()
                    page = PDPage(PDRectangle.LETTER)
                    outDoc.addPage(page)
                    cs = PDPageContentStream(outDoc, page)
                    y = pageHeight - 48f
                }

                fun ensureSpace(neededPt: Float) {
                    if (y - neededPt < bottomLimit) {
                        newPage()
                    }
                }

                // Document Title Banner
                val bannerHeight = 64f
                cs.setNonStrokingColor(20, 42, 74)
                cs.addRect(marginX, y - bannerHeight, contentWidth, bannerHeight)
                cs.fill()

                val titleText = sanitizePdfText(inspection.formTitle.ifBlank { "Flattened XFA Form" })
                cs.beginText()
                cs.setNonStrokingColor(255, 255, 255)
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.newLineAtOffset(marginX + 14f, y - 26f)
                cs.showText(titleText.take(72))
                cs.endText()

                val dateStamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                val subtitle = sanitizePdfText(
                    "${inspection.xfaPresence.label} • Flattened Standard PDF • $dateStamp"
                )
                cs.beginText()
                cs.setNonStrokingColor(216, 226, 240)
                cs.setFont(PDType1Font.HELVETICA, 9f)
                cs.newLineAtOffset(marginX + 14f, y - 46f)
                cs.showText(subtitle)
                cs.endText()

                y -= bannerHeight + 20f

                for (section in sectionsToRender) {
                    val sectionFields = fieldsBySection[section.id].orEmpty()
                    if (sectionFields.isEmpty()) continue

                    ensureSpace(46f)

                    // Section header strip
                    cs.setNonStrokingColor(238, 242, 248)
                    cs.addRect(marginX, y - 22f, contentWidth, 22f)
                    cs.fill()

                    cs.beginText()
                    cs.setNonStrokingColor(20, 42, 74)
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 11f)
                    cs.newLineAtOffset(marginX + 8f, y - 15f)
                    cs.showText(sanitizePdfText(section.title).take(84))
                    cs.endText()
                    y -= 30f

                    if (section.instructions.isNotBlank()) {
                        val instrLines = wrapText(sanitizePdfText(section.instructions), PDType1Font.HELVETICA_OBLIQUE, 8.5f, contentWidth - 8f)
                        for (line in instrLines.take(4)) {
                            ensureSpace(13f)
                            cs.beginText()
                            cs.setNonStrokingColor(90, 98, 112)
                            cs.setFont(PDType1Font.HELVETICA_OBLIQUE, 8.5f)
                            cs.newLineAtOffset(marginX + 4f, y)
                            cs.showText(line)
                            cs.endText()
                            y -= 12f
                        }
                        y -= 4f
                    }

                    // Group repeating instances if present
                    var lastGroupKey: String? = null
                    for (field in sectionFields) {
                        val groupKey = field.repeatingGroupPath?.let { "$it#${field.instanceIndex}" }
                        if (groupKey != null && groupKey != lastGroupKey) {
                            lastGroupKey = groupKey
                            ensureSpace(22f)
                            val rowTitle = "${field.repeatingGroupName ?: "Item"} #${field.instanceIndex + 1}"
                            cs.beginText()
                            cs.setNonStrokingColor(156, 62, 34)
                            cs.setFont(PDType1Font.HELVETICA_BOLD, 9.5f)
                            cs.newLineAtOffset(marginX + 4f, y)
                            cs.showText(sanitizePdfText(rowTitle))
                            cs.endText()
                            y -= 15f
                        }

                        val displayVal = formatFieldDisplayValue(field)
                        val labelStr = buildString {
                            append(sanitizePdfText(field.caption))
                            if (field.required) append(" *")
                            if (field.isCalculated) append(" [Calculated]")
                        }
                        val valueLines = wrapText(
                            sanitizePdfText(displayVal.ifBlank { "—" }),
                            if (field.isCalculated) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA,
                            9.5f,
                            contentWidth - 16f
                        )
                        val rowHeight = 14f + valueLines.size * 13f + 8f
                        ensureSpace(rowHeight)

                        // Label
                        cs.beginText()
                        cs.setNonStrokingColor(76, 86, 102)
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 8.5f)
                        cs.newLineAtOffset(marginX + 8f, y)
                        cs.showText(labelStr.take(92))
                        cs.endText()
                        y -= 13f

                        // Value
                        val valFont = if (field.isCalculated) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                        for (vLine in valueLines) {
                            cs.beginText()
                            cs.setNonStrokingColor(18, 22, 28)
                            cs.setFont(valFont, 9.5f)
                            cs.newLineAtOffset(marginX + 12f, y)
                            cs.showText(vLine)
                            cs.endText()
                            y -= 13f
                        }

                        // Subtle divider line
                        cs.setStrokingColor(225, 230, 238)
                        cs.setLineWidth(0.5f)
                        cs.moveTo(marginX + 4f, y + 4f)
                        cs.lineTo(marginX + contentWidth - 4f, y + 4f)
                        cs.stroke()
                        y -= 8f
                    }
                    y -= 8f
                }

                cs.close()

                // Stamp page footers
                val totalPages = outDoc.numberOfPages
                for (i in 0 until totalPages) {
                    val p = outDoc.getPage(i)
                    PDPageContentStream(outDoc, p, PDPageContentStream.AppendMode.APPEND, true).use { footerCs ->
                        footerCs.beginText()
                        footerCs.setNonStrokingColor(120, 128, 140)
                        footerCs.setFont(PDType1Font.HELVETICA, 8f)
                        footerCs.newLineAtOffset(marginX, 26f)
                        footerCs.showText("Generated by Banana PDF XFA Flattener  •  Page ${i + 1} of $totalPages")
                        footerCs.endText()
                    }
                }

                outDoc.documentInformation.title = "${inspection.formTitle.ifBlank { "XFA Form" }} (Flattened)"
                outDoc.documentInformation.creator = "Banana PDF XFA Engine"
                destFile.parentFile?.mkdirs()
                outDoc.save(destFile)
            }
            destFile
        }
    }

    /**
     * Generates a genuine Adobe LiveCycle-style multi-packet COSArray Dynamic XFA PDF
     * modeled after Canada Book Fund Final Report Data Form (cBF-FinRepDatFrm-eng.pdf),
     * complete with the "Please wait..." fallback page, sections, repeating financial rows,
     * live FormCalc Sum(...) totals, radio group, display/code dropdowns, and checkboxes.
     */
    suspend fun createSampleCanadaBookFundXfaPdf(destFile: File): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        PDDocument().use { doc ->
            doc.documentInformation.title = "Canada Book Fund - Final Report Data Form (Dynamic XFA)"
            doc.documentInformation.author = "Department of Canadian Heritage (Sample)"
            doc.documentInformation.subject = "Dynamic XFA Multi-Packet Financial Report"

            // Static fallback shell page (identical pattern to Adobe LiveCycle Designer Dynamic XFA PDFs)
            val shellPage = PDPage(PDRectangle.LETTER)
            doc.addPage(shellPage)
            PDPageContentStream(doc, shellPage).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(64f, 690f)
                cs.showText("Please wait...")
                cs.endText()

                val shellLines = listOf(
                    "If this message is not eventually replaced by the proper contents of the document,",
                    "your PDF viewer may not be able to display this type of document.",
                    "",
                    "This PDF uses Adobe XML Forms Architecture (Dynamic XFA) with multi-packet COSArray",
                    "streams, repeating financial table rows, and live FormCalc calculations.",
                    "",
                    "In Banana PDF, tap 'Fill XFA Form' or switch to the XFA Form tab to complete,",
                    "calculate totals, save back to <xfa:datasets>, or flatten to a standard PDF."
                )
                var textY = 656f
                for (line in shellLines) {
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(64f, textY)
                    cs.showText(line)
                    cs.endText()
                    textY -= 18f
                }
            }

            // Attach genuine 6-packet COSArray /XFA resource
            val acroForm = PDAcroForm(doc)
            val xfaArray = COSArray()

            fun addPacket(name: String, xml: String) {
                xfaArray.add(COSString(name))
                val stream = PDStream(doc, ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), COSName.FLATE_DECODE)
                xfaArray.add(stream.cosObject)
            }

            addPacket("preamble", SAMPLE_CBF_PREAMBLE)
            addPacket("config", SAMPLE_CBF_CONFIG)
            addPacket("template", SAMPLE_CBF_TEMPLATE)
            addPacket("localeSet", SAMPLE_CBF_LOCALESET)
            addPacket("datasets", SAMPLE_CBF_DATASETS)
            addPacket("postamble", SAMPLE_CBF_POSTAMBLE)

            acroForm.xfa = PDXFAResource(xfaArray)
            doc.documentCatalog.acroForm = acroForm
            doc.save(destFile)
        }
        destFile
    }

    // =========================================================================
    // Packet Extraction & Packet-Preserving COSArray Save
    // =========================================================================

    private fun extractXfaPackets(xfa: PDXFAResource): ExtractedPackets {
        val cosBase = resolveCosBase(xfa.cosObject)
        val rawPackets = linkedMapOf<String, ByteArray>()
        val packetInfos = mutableListOf<XfaPacketInfo>()
        var templateEl: Element? = null
        var datasetsEl: Element? = null
        var configXml = ""

        if (cosBase is COSArray) {
            var idx = 0
            while (idx + 1 < cosBase.size()) {
                val keyBase = resolveCosBase(cosBase.getObject(idx))
                val valBase = resolveCosBase(cosBase.getObject(idx + 1))
                val packetName = (keyBase as? COSString)?.string?.trim().orEmpty().ifBlank { "packet_$idx" }
                val bytes = if (valBase is COSStream) {
                    runCatching { valBase.createInputStream().use { it.readBytes() } }.getOrDefault(ByteArray(0))
                } else {
                    ByteArray(0)
                }
                val cleanBytes = stripBom(bytes)
                rawPackets[packetName] = cleanBytes
                val text = cleanBytes.toString(Charsets.UTF_8)
                packetInfos += XfaPacketInfo(
                    name = packetName,
                    sizeBytes = cleanBytes.size,
                    previewXml = text.take(16000)
                )

                val lowerName = packetName.lowercase(Locale.US)
                when {
                    lowerName == "template" || (templateEl == null && text.contains("<template")) -> {
                        val doc = parseXml(cleanBytes)
                        if (doc != null) {
                            templateEl = findElementByLocalName(doc.documentElement, "template")
                        }
                    }
                    lowerName == "datasets" || (datasetsEl == null && text.contains("datasets")) -> {
                        val doc = parseXml(cleanBytes)
                        if (doc != null) {
                            datasetsEl = findElementByLocalName(doc.documentElement, "datasets")
                        }
                    }
                    lowerName == "config" -> {
                        configXml = text
                    }
                }
                idx += 2
            }

            // Fallback: if template or datasets weren't parsed from individual packets, parse concatenated XDP
            val combinedRaw = runCatching { stripBom(xfa.bytes ?: ByteArray(0)) }.getOrDefault(ByteArray(0))
            if (templateEl == null || datasetsEl == null) {
                val fullDoc = parseXml(combinedRaw)
                if (fullDoc != null) {
                    if (templateEl == null) {
                        templateEl = findElementByLocalName(fullDoc.documentElement, "template")
                    }
                    if (datasetsEl == null) {
                        datasetsEl = findElementByLocalName(fullDoc.documentElement, "datasets")
                    }
                    if (configXml.isBlank()) {
                        findElementByLocalName(fullDoc.documentElement, "config")?.let {
                            configXml = serializeNode(it, pretty = false)
                        }
                    }
                }
            }

            val combinedPretty = buildCombinedPreviewXml(rawPackets, combinedRaw)
            return ExtractedPackets(
                storageMode = "COSArray (${rawPackets.size} packets)",
                isCosArray = true,
                rawPackets = rawPackets,
                packetInfos = packetInfos,
                templateElement = templateEl,
                datasetsElement = datasetsEl,
                configXml = configXml,
                combinedXml = combinedPretty
            )
        } else {
            val rawBytes = stripBom(xfa.bytes ?: ByteArray(0))
            val rawXml = rawBytes.toString(Charsets.UTF_8)
            val xmlDoc = parseXml(rawBytes)
            if (xmlDoc != null) {
                val root = xmlDoc.documentElement
                val children = root.childNodes
                for (i in 0 until children.length) {
                    val node = children.item(i)
                    if (node is Element) {
                        val localName = node.localName ?: node.tagName.substringAfter(':')
                        val nodeXml = serializeNode(node, pretty = true)
                        val nodeBytes = nodeXml.toByteArray(Charsets.UTF_8)
                        rawPackets[localName] = nodeBytes
                        packetInfos += XfaPacketInfo(
                            name = localName,
                            sizeBytes = nodeBytes.size,
                            previewXml = nodeXml.take(16000)
                        )
                        when (localName) {
                            "template" -> templateEl = node
                            "datasets" -> datasetsEl = node
                            "config" -> configXml = nodeXml
                        }
                    }
                }
            }

            val formattedXml = if (xmlDoc != null) {
                serializeNode(xmlDoc, pretty = true)
            } else {
                rawXml
            }
            return ExtractedPackets(
                storageMode = "Single XDP Stream",
                isCosArray = false,
                rawPackets = rawPackets,
                packetInfos = packetInfos,
                templateElement = templateEl,
                datasetsElement = datasetsEl,
                configXml = configXml,
                combinedXml = formattedXml
            )
        }
    }

    private fun applyEditsToCosArrayXfa(
        doc: PDDocument,
        xfaArray: COSArray,
        updatedFields: List<XfaFormField>
    ) {
        var datasetsStreamIdx = -1
        var postambleIdx = -1
        var existingDatasetsBytes: ByteArray? = null

        var i = 0
        while (i + 1 < xfaArray.size()) {
            val keyBase = resolveCosBase(xfaArray.getObject(i))
            val name = (keyBase as? COSString)?.string?.trim().orEmpty().lowercase(Locale.US)
            if (name == "datasets") {
                datasetsStreamIdx = i + 1
                val valBase = resolveCosBase(xfaArray.getObject(i + 1))
                if (valBase is COSStream) {
                    existingDatasetsBytes = runCatching {
                        stripBom(valBase.createInputStream().use { it.readBytes() })
                    }.getOrNull()
                }
            } else if (name == "postamble") {
                postambleIdx = i
            }
            i += 2
        }

        val datasetsDoc = existingDatasetsBytes?.let { parseXml(it) } ?: createEmptyDatasetsDocument()
        val dataRoot = findOrCreateDatasetsDataRoot(datasetsDoc)
        writeFieldsToDataRoot(datasetsDoc, dataRoot, updatedFields)

        // Serialize the <xfa:datasets> root element without <?xml?> header so it slots cleanly into the COSArray XDP stream
        val datasetsXml = serializeNode(datasetsDoc.documentElement, pretty = false)
        val newDatasetsStream = PDStream(
            doc,
            ByteArrayInputStream(datasetsXml.toByteArray(Charsets.UTF_8)),
            COSName.FLATE_DECODE
        )

        if (datasetsStreamIdx >= 0) {
            xfaArray.set(datasetsStreamIdx, newDatasetsStream.cosObject)
        } else if (postambleIdx >= 0) {
            xfaArray.add(postambleIdx, COSString("datasets"))
            xfaArray.add(postambleIdx + 1, newDatasetsStream.cosObject)
        } else {
            xfaArray.add(COSString("datasets"))
            xfaArray.add(newDatasetsStream.cosObject)
        }
    }

    private fun createEmptyDatasetsDocument(): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().newDocument()
        val datasets = doc.createElementNS("http://www.xfa.org/schema/xfa-data/1.0/", "xfa:datasets")
        val data = doc.createElementNS("http://www.xfa.org/schema/xfa-data/1.0/", "xfa:data")
        datasets.appendChild(data)
        doc.appendChild(datasets)
        return doc
    }

    private fun detectDynamicXfaShellPage(doc: PDDocument): Boolean {
        if (doc.numberOfPages <= 0) return false
        val page1Text = runCatching {
            val stripper = PDFTextStripper().apply {
                startPage = 1
                endPage = 1
            }
            stripper.getText(doc)
        }.getOrDefault("")

        val lower = page1Text.lowercase(Locale.US)
        val hasPleaseWait = lower.contains("please wait")
        val hasViewerWarning = lower.contains("may not be able to display") ||
            lower.contains("adobe reader") ||
            lower.contains("upgrade to the latest") ||
            lower.contains("dynamic xfa")
        return hasPleaseWait && hasViewerWarning
    }

    // =========================================================================
    // Datasets Indexed Lookup & Writing
    // =========================================================================

    private fun extractDatasetsLookup(datasetsElement: Element?): DatasetsLookup {
        if (datasetsElement == null) {
            return DatasetsLookup(emptyMap(), emptyMap(), emptyMap())
        }
        val valuesByPath = linkedMapOf<String, String>()
        val valuesByName = linkedMapOf<String, String>()
        val instanceCounts = linkedMapOf<String, Int>()

        fun walk(el: Element, smartPath: String, alwaysIndexedPath: String, unindexedPath: String) {
            val childElements = elementChildren(el)
            val name = el.localName ?: el.tagName.substringAfter(':')

            if (childElements.isEmpty()) {
                val txt = el.textContent?.trim().orEmpty()
                valuesByPath[smartPath] = txt
                valuesByPath.putIfAbsent(alwaysIndexedPath, txt)
                valuesByPath.putIfAbsent(unindexedPath, txt)
                valuesByName.putIfAbsent(name, txt)
                return
            }

            // Count duplicate tag names among children so repeating rows get [0], [1], ...
            val totalByTag = mutableMapOf<String, Int>()
            for (c in childElements) {
                val cName = c.localName ?: c.tagName.substringAfter(':')
                totalByTag[cName] = (totalByTag[cName] ?: 0) + 1
            }
            for ((tag, count) in totalByTag) {
                val childUnindexed = if (unindexedPath.isEmpty()) tag else "$unindexedPath.$tag"
                val existing = instanceCounts[childUnindexed] ?: 0
                if (count > existing) {
                    instanceCounts[childUnindexed] = count
                }
            }

            val seenByTag = mutableMapOf<String, Int>()
            for (child in childElements) {
                val cName = child.localName ?: child.tagName.substringAfter(':')
                val idx = seenByTag[cName] ?: 0
                seenByTag[cName] = idx + 1
                val isMultiple = (totalByTag[cName] ?: 1) > 1
                val childUnindexed = if (unindexedPath.isEmpty()) cName else "$unindexedPath.$cName"
                val segSmart = if (isMultiple) "$cName[$idx]" else cName
                val childSmart = if (smartPath.isEmpty()) segSmart else "$smartPath.$segSmart"
                val childAlwaysIndexed = if (alwaysIndexedPath.isEmpty()) "$cName[$idx]" else "$alwaysIndexedPath.$cName[$idx]"

                walk(child, childSmart, childAlwaysIndexed, childUnindexed)
            }
        }

        val dataRoot = findChildByLocalName(datasetsElement, "data") ?: datasetsElement
        val topChildren = elementChildren(dataRoot)
        for (top in topChildren) {
            val topName = top.localName ?: top.tagName.substringAfter(':')
            walk(top, topName, "$topName[0]", topName)
        }

        return DatasetsLookup(valuesByPath, valuesByName, instanceCounts)
    }

    private fun writeFieldsToDataRoot(
        doc: Document,
        dataRoot: Element,
        fields: List<XfaFormField>
    ) {
        // First prune excess repeating sibling elements if user removed rows
        val maxIndexByGroup = mutableMapOf<String, Int>()
        for (f in fields) {
            val grp = f.repeatingGroupPath ?: continue
            val currentMax = maxIndexByGroup[grp] ?: -1
            if (f.instanceIndex > currentMax) {
                maxIndexByGroup[grp] = f.instanceIndex
            }
        }
        for ((groupPath, maxIdx) in maxIndexByGroup) {
            pruneRepeatingGroup(dataRoot, groupPath, keepCount = maxIdx + 1)
        }

        // Write each field's value at its (possibly indexed) path
        for (field in fields) {
            setIndexedDataValue(doc, dataRoot, field.dataPath, field.value)
        }
    }

    private fun pruneRepeatingGroup(dataRoot: Element, groupPath: String, keepCount: Int) {
        val segments = groupPath.split('.').filter { it.isNotBlank() }
        if (segments.isEmpty()) return

        val existingTop = firstElementChild(dataRoot)
        var parent: Element = if (existingTop != null &&
            (existingTop.localName ?: existingTop.tagName.substringAfter(':')) != parseSegment(segments.first()).first
        ) {
            existingTop
        } else {
            dataRoot
        }

        for (i in 0 until segments.lastIndex) {
            val (segName, segIdx) = parseSegment(segments[i])
            val matches = findChildrenByLocalName(parent, segName)
            parent = matches.getOrNull(segIdx) ?: return
        }

        val (leafName, _) = parseSegment(segments.last())
        val siblings = findChildrenByLocalName(parent, leafName)
        if (siblings.size > keepCount) {
            for (idx in siblings.lastIndex downTo keepCount) {
                parent.removeChild(siblings[idx])
            }
        }
    }

    private fun setIndexedDataValue(doc: Document, dataRoot: Element, dotPath: String, newValue: String) {
        val segments = dotPath.split('.').filter { it.isNotBlank() }
        if (segments.isEmpty()) return

        val firstSegName = parseSegment(segments.first()).first
        val existingTop = firstElementChild(dataRoot)
        var current: Element = if (existingTop != null &&
            (existingTop.localName ?: existingTop.tagName.substringAfter(':')) != firstSegName
        ) {
            existingTop
        } else {
            dataRoot
        }

        for (rawSeg in segments) {
            val (rawName, targetIdx) = parseSegment(rawSeg)
            val safeName = sanitizeXmlTagName(rawName)
            val matching = findChildrenByLocalName(current, safeName).toMutableList()
            while (matching.size <= targetIdx) {
                val created = doc.createElement(safeName)
                current.appendChild(created)
                matching += created
            }
            current = matching[targetIdx]
        }
        current.textContent = newValue
    }

    private fun parseSegment(segment: String): Pair<String, Int> {
        val match = INDEXED_SEGMENT_REGEX.matchEntire(segment.trim())
        return if (match != null) {
            val name = match.groupValues[1]
            val idx = match.groupValues[2].toIntOrNull() ?: 0
            name to idx.coerceAtLeast(0)
        } else {
            segment.trim() to 0
        }
    }

    // =========================================================================
    // Template Subform, Section, Repeating Group & Field Parsing
    // =========================================================================

    private fun parseTemplateHierarchy(
        element: Element,
        pathPrefix: String,
        unindexedPathPrefix: String,
        currentSection: SectionContext,
        repeatingCtx: RepeatingContext?,
        datasets: DatasetsLookup,
        outSections: LinkedHashMap<String, XfaFormSection>,
        outFields: MutableList<XfaFormField>
    ) {
        val children = elementChildren(element)
        var pendingHeading: String? = null
        val pendingInstructions = mutableListOf<String>()

        for (node in children) {
            val localName = node.localName ?: node.tagName.substringAfter(':')
            val elName = node.getAttribute("name").trim()

            when (localName) {
                "draw" -> {
                    val drawText = extractDrawText(node)
                    if (drawText.isNotBlank()) {
                        if (drawText.length in 3..76 && pendingHeading == null && !drawText.endsWith(".")) {
                            pendingHeading = drawText
                        } else if (drawText.length <= 280) {
                            pendingInstructions += drawText
                        }
                    }
                }
                "pageSet", "pageArea", "area" -> {
                    parseTemplateHierarchy(
                        element = node,
                        pathPrefix = pathPrefix,
                        unindexedPathPrefix = unindexedPathPrefix,
                        currentSection = currentSection,
                        repeatingCtx = repeatingCtx,
                        datasets = datasets,
                        outSections = outSections,
                        outFields = outFields
                    )
                }
                "subform", "subformSet" -> {
                    val isRootForm = pathPrefix.isBlank()
                    val nextUnindexed = when {
                        elName.isBlank() -> unindexedPathPrefix
                        unindexedPathPrefix.isBlank() -> elName
                        else -> "$unindexedPathPrefix.$elName"
                    }
                    val (minOcc, maxOcc, initialOcc) = extractOccurs(node)
                    val dataInstances = datasets.instanceCountsByPath[nextUnindexed] ?: 0
                    val canRepeat = !isRootForm && (maxOcc == -1 || maxOcc > 1 || dataInstances > 1)

                    // Determine section title & instructions from draws inside this subform or preceding draw
                    val innerDraws = extractDirectDraws(node)
                    val innerHeading = innerDraws.firstOrNull { it.length in 3..80 && !it.endsWith(".") }
                    val innerInstr = innerDraws.filter { it != innerHeading }.joinToString(" ").take(280)

                    val sectionTitle = when {
                        innerHeading != null -> innerHeading
                        pendingHeading != null -> pendingHeading
                        !isRootForm && elName.isNotBlank() && containsDirectFieldsOrRepeating(node) ->
                            humanizeIdentifier(elName)
                        else -> currentSection.title
                    }
                    val sectionInstr = listOfNotNull(
                        pendingInstructions.joinToString(" ").takeIf { it.isNotBlank() },
                        innerInstr.takeIf { it.isNotBlank() }
                    ).joinToString(" ").take(320)

                    pendingHeading = null
                    pendingInstructions.clear()

                    val shouldStartNewSection = !isRootForm && (
                        innerHeading != null ||
                            (canRepeat && currentSection.id == "general") ||
                            (!canRepeat && elName.isNotBlank() && containsDirectFieldsOrRepeating(node))
                        )

                    val activeSection = if (shouldStartNewSection) {
                        val secId = nextUnindexed.ifBlank { "sec_${outSections.size + 1}" }
                        if (!outSections.containsKey(secId)) {
                            outSections[secId] = XfaFormSection(
                                id = secId,
                                title = sectionTitle,
                                instructions = sectionInstr,
                                repeatingGroupPath = if (canRepeat) nextUnindexed else null,
                                repeatingGroupName = if (canRepeat) humanizeIdentifier(elName.ifBlank { "Row" }) else null,
                                canRepeat = canRepeat,
                                maxOccurs = maxOcc
                            )
                        }
                        SectionContext(secId, outSections[secId]?.title ?: sectionTitle)
                    } else {
                        currentSection
                    }

                    if (canRepeat) {
                        val instanceCount = maxOf(1, initialOcc, minOcc, dataInstances)
                            .let { count -> if (maxOcc > 0) count.coerceAtMost(maxOcc) else count }
                        val groupName = humanizeIdentifier(elName.ifBlank { "Entry" })
                        for (instIdx in 0 until instanceCount) {
                            val indexedPrefix = when {
                                elName.isBlank() -> pathPrefix
                                pathPrefix.isBlank() -> "$elName[$instIdx]"
                                else -> "$pathPrefix.$elName[$instIdx]"
                            }
                            parseTemplateHierarchy(
                                element = node,
                                pathPrefix = indexedPrefix,
                                unindexedPathPrefix = nextUnindexed,
                                currentSection = activeSection,
                                repeatingCtx = RepeatingContext(
                                    groupPath = nextUnindexed,
                                    groupName = groupName,
                                    instanceIndex = instIdx,
                                    maxOccurs = maxOcc
                                ),
                                datasets = datasets,
                                outSections = outSections,
                                outFields = outFields
                            )
                        }
                    } else {
                        val nextPrefix = when {
                            elName.isBlank() -> pathPrefix
                            pathPrefix.isBlank() -> elName
                            else -> "$pathPrefix.$elName"
                        }
                        parseTemplateHierarchy(
                            element = node,
                            pathPrefix = nextPrefix,
                            unindexedPathPrefix = nextUnindexed,
                            currentSection = activeSection,
                            repeatingCtx = repeatingCtx,
                            datasets = datasets,
                            outSections = outSections,
                            outFields = outFields
                        )
                    }
                }
                "field", "exclGroup" -> {
                    // Skip non-data UI push buttons (e.g. "Print Form", "Reset", "Add Row")
                    if (localName == "field" && isPushButton(node)) continue
                    if (node.getAttribute("presence").equals("hidden", ignoreCase = true)) continue

                    val fieldName = elName.ifBlank { "field_${outFields.size + 1}" }
                    val indexedDataPath = if (pathPrefix.isBlank()) fieldName else "$pathPrefix.$fieldName"
                    val unindexedDataPath = if (unindexedPathPrefix.isBlank()) fieldName else "$unindexedPathPrefix.$fieldName"

                    val bindEl = findChildByLocalName(node, "bind")
                    if (bindEl?.getAttribute("match").equals("none", ignoreCase = true) &&
                        findChildByLocalName(node, "calculate") == null
                    ) {
                        // Still include unbound fields if they have user-editable UI (some forms use match="none" for display/calc)
                    }
                    val bindRef = bindEl
                        ?.getAttribute("ref")
                        ?.removePrefix("$.")
                        ?.removePrefix("xfa.data.")
                        .orEmpty()

                    val effectivePath = when {
                        repeatingCtx != null -> indexedDataPath
                        bindRef.isNotBlank() -> bindRef
                        else -> indexedDataPath
                    }

                    val caption = extractCaption(node).ifBlank {
                        extractSpeakText(node).ifBlank { humanizeIdentifier(fieldName) }
                    }
                    val tooltip = extractTooltip(node)
                    val required = isFieldRequired(node)
                    val calcScript = extractCalculateScript(node)
                    val isCalculated = calcScript.isNotBlank()
                    val accessAttr = node.getAttribute("access").trim().lowercase(Locale.US)
                    val readOnly = isCalculated ||
                        accessAttr == "readonly" ||
                        accessAttr == "protected" ||
                        accessAttr == "noninteractive"

                    val parsedUi = detectFieldUi(node, localName)
                    val defaultVal = extractDefaultValue(node)

                    val resolvedValue = lookupFieldValue(
                        datasets = datasets,
                        effectivePath = effectivePath,
                        indexedPath = indexedDataPath,
                        unindexedPath = unindexedDataPath,
                        bindRef = bindRef,
                        fieldName = fieldName,
                        isRepeating = repeatingCtx != null,
                        defaultVal = defaultVal
                    )

                    // Register general section if needed
                    if (!outSections.containsKey(currentSection.id)) {
                        outSections[currentSection.id] = XfaFormSection(
                            id = currentSection.id,
                            title = currentSection.title,
                            repeatingGroupPath = repeatingCtx?.groupPath,
                            repeatingGroupName = repeatingCtx?.groupName,
                            canRepeat = repeatingCtx != null,
                            maxOccurs = repeatingCtx?.maxOccurs ?: 1
                        )
                    }

                    outFields += XfaFormField(
                        id = "${effectivePath}__${outFields.size}",
                        name = fieldName,
                        caption = caption,
                        dataPath = effectivePath,
                        fieldType = parsedUi.type,
                        value = resolvedValue,
                        options = parsedUi.options,
                        optionLabels = parsedUi.optionLabels,
                        rawBindRef = bindRef,
                        sectionId = currentSection.id,
                        sectionTitle = currentSection.title,
                        tooltip = tooltip,
                        required = required,
                        readOnly = readOnly,
                        isMultiline = parsedUi.isMultiline,
                        isCalculated = isCalculated,
                        calculateScript = calcScript,
                        checkedValue = parsedUi.checkedValue,
                        uncheckedValue = parsedUi.uncheckedValue,
                        repeatingGroupPath = repeatingCtx?.groupPath,
                        repeatingGroupName = repeatingCtx?.groupName,
                        instanceIndex = repeatingCtx?.instanceIndex ?: 0,
                        maxOccurs = repeatingCtx?.maxOccurs ?: 1
                    )
                }
            }
        }
    }

    private data class ParsedFieldUi(
        val type: XfaFieldType,
        val options: List<String>,
        val optionLabels: List<String>,
        val isMultiline: Boolean = false,
        val checkedValue: String = "1",
        val uncheckedValue: String = "0"
    )

    private fun detectFieldUi(fieldEl: Element, nodeTag: String): ParsedFieldUi {
        if (nodeTag == "exclGroup") {
            val labels = mutableListOf<String>()
            val values = mutableListOf<String>()
            for (child in elementChildren(fieldEl)) {
                val tag = child.localName ?: child.tagName.substringAfter(':')
                if (tag == "field") {
                    val label = extractCaption(child).ifBlank { humanizeIdentifier(child.getAttribute("name")) }
                    val itemText = findChildByLocalName(child, "items")
                        ?.let { firstElementChild(it)?.textContent?.trim() }
                        .orEmpty()
                    if (label.isNotBlank() || itemText.isNotBlank()) {
                        labels += label.ifBlank { itemText }
                        values += itemText.ifBlank { label }
                    }
                }
            }
            return ParsedFieldUi(
                type = XfaFieldType.RADIO,
                options = values,
                optionLabels = labels
            )
        }

        val uiEl = findChildByLocalName(fieldEl, "ui")
        val uiChild = uiEl?.let { firstElementChild(it) }
        val uiTypeName = uiChild?.let { it.localName ?: it.tagName.substringAfter(':') }.orEmpty()

        val type = when (uiTypeName) {
            "checkButton" -> XfaFieldType.CHECKBOX
            "choiceList" -> XfaFieldType.CHOICE
            "dateTimeEdit" -> XfaFieldType.DATE
            "numericEdit" -> XfaFieldType.NUMERIC
            "signature" -> XfaFieldType.SIGNATURE
            "textEdit" -> XfaFieldType.TEXT
            else -> XfaFieldType.TEXT
        }

        val isMultiline = uiTypeName == "textEdit" && (
            uiChild?.getAttribute("multiLine") == "1" ||
                uiChild?.getAttribute("multiLine").equals("true", ignoreCase = true)
            )

        // Inspect all <items> children (XFA allows one display <items> and one <items save="1">)
        val itemsElements = findChildrenByLocalName(fieldEl, "items")
        var displayItems = emptyList<String>()
        var saveItems = emptyList<String>()
        for (itemsEl in itemsElements) {
            val entries = elementChildren(itemsEl).map { it.textContent?.trim().orEmpty() }
            if (itemsEl.getAttribute("save") == "1") {
                saveItems = entries
            } else if (displayItems.isEmpty()) {
                displayItems = entries
            }
        }

        if (type == XfaFieldType.CHECKBOX) {
            val source = if (saveItems.isNotEmpty()) saveItems else displayItems
            val onVal = source.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "1"
            val offVal = source.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "0"
            return ParsedFieldUi(
                type = XfaFieldType.CHECKBOX,
                options = emptyList(),
                optionLabels = emptyList(),
                checkedValue = onVal,
                uncheckedValue = offVal
            )
        }

        val finalLabels = when {
            displayItems.isNotEmpty() -> displayItems
            saveItems.isNotEmpty() -> saveItems
            else -> emptyList()
        }
        val finalValues = when {
            saveItems.isNotEmpty() -> saveItems
            displayItems.isNotEmpty() -> displayItems
            else -> emptyList()
        }
        // Align lengths cleanly
        val count = maxOf(finalLabels.size, finalValues.size)
        val alignedLabels = (0 until count).map { i -> finalLabels.getOrNull(i) ?: finalValues.getOrNull(i).orEmpty() }
        val alignedValues = (0 until count).map { i -> finalValues.getOrNull(i) ?: finalLabels.getOrNull(i).orEmpty() }

        return ParsedFieldUi(
            type = type,
            options = alignedValues,
            optionLabels = alignedLabels,
            isMultiline = isMultiline
        )
    }

    private fun lookupFieldValue(
        datasets: DatasetsLookup,
        effectivePath: String,
        indexedPath: String,
        unindexedPath: String,
        bindRef: String,
        fieldName: String,
        isRepeating: Boolean,
        defaultVal: String
    ): String {
        val alwaysIndexed = indexedPath
            .split('.')
            .joinToString(".") { seg -> if (seg.endsWith("]")) seg else "$seg[0]" }

        datasets.valuesByPath[effectivePath]?.let { return it }
        datasets.valuesByPath[indexedPath]?.let { return it }
        datasets.valuesByPath[alwaysIndexed]?.let { return it }

        // Try matching suffix when datasets root name differs slightly from template root subform
        val indexedSuffix = indexedPath.substringAfter('.', "")
        val alwaysIndexedSuffix = alwaysIndexed.substringAfter('.', "")
        if (indexedSuffix.isNotBlank()) {
            datasets.valuesByPath.entries.firstOrNull { (k, _) ->
                k.endsWith(".$indexedSuffix") || k.endsWith(".$alwaysIndexedSuffix")
            }?.let { return it.value }
        }

        if (!isRepeating) {
            if (bindRef.isNotBlank()) {
                datasets.valuesByPath[bindRef]?.let { return it }
            }
            datasets.valuesByPath[unindexedPath]?.let { return it }
            datasets.valuesByName[fieldName]?.let { return it }
        }

        return defaultVal
    }

    private fun isPushButton(fieldEl: Element): Boolean {
        val uiEl = findChildByLocalName(fieldEl, "ui") ?: return false
        val uiChild = firstElementChild(uiEl) ?: return false
        val tag = uiChild.localName ?: uiChild.tagName.substringAfter(':')
        return tag == "button"
    }

    private fun extractOccurs(subformEl: Element): Triple<Int, Int, Int> {
        val occurEl = findChildByLocalName(subformEl, "occur") ?: return Triple(1, 1, 1)
        val minOcc = occurEl.getAttribute("min").toIntOrNull() ?: 1
        val maxAttr = occurEl.getAttribute("max").trim()
        val maxOcc = when {
            maxAttr == "-1" -> -1
            maxAttr.isBlank() -> 1
            else -> maxAttr.toIntOrNull() ?: 1
        }
        val initialOcc = occurEl.getAttribute("initial").toIntOrNull() ?: minOcc.coerceAtLeast(1)
        return Triple(minOcc.coerceAtLeast(0), maxOcc, initialOcc.coerceAtLeast(1))
    }

    private fun extractDirectDraws(subformEl: Element): List<String> {
        return elementChildren(subformEl)
            .filter { (it.localName ?: it.tagName.substringAfter(':')) == "draw" }
            .mapNotNull { extractDrawText(it).takeIf { t -> t.isNotBlank() } }
    }

    private fun extractFirstHeadingFromSubform(subformEl: Element): String? {
        val direct = extractDirectDraws(subformEl).firstOrNull { it.length in 4..90 }
        if (direct != null) return direct
        for (child in elementChildren(subformEl)) {
            val tag = child.localName ?: child.tagName.substringAfter(':')
            if (tag == "subform") {
                val found = extractDirectDraws(child).firstOrNull { it.length in 4..90 }
                if (found != null) return found
            }
        }
        return null
    }

    private fun containsDirectFields(subformEl: Element): Boolean {
        return elementChildren(subformEl).any {
            val tag = it.localName ?: it.tagName.substringAfter(':')
            tag == "field" || tag == "exclGroup"
        }
    }

    private fun containsDirectFieldsOrRepeating(subformEl: Element): Boolean {
        if (containsDirectFields(subformEl)) return true
        return elementChildren(subformEl).any {
            val tag = it.localName ?: it.tagName.substringAfter(':')
            tag == "subform" && (extractOccurs(it).second != 1)
        }
    }

    private fun extractDrawText(drawEl: Element): String {
        val valueEl = findChildByLocalName(drawEl, "value") ?: return ""
        return cleanRichText(valueEl.textContent)
    }

    private fun extractCaption(fieldEl: Element): String {
        val captionEl = findChildByLocalName(fieldEl, "caption") ?: return ""
        val valueEl = findChildByLocalName(captionEl, "value") ?: return cleanRichText(captionEl.textContent)
        return cleanRichText(valueEl.textContent)
    }

    private fun extractTooltip(fieldEl: Element): String {
        val assistEl = findChildByLocalName(fieldEl, "assist") ?: return ""
        val toolTip = findChildByLocalName(assistEl, "toolTip")?.textContent
        return cleanRichText(toolTip)
    }

    private fun extractSpeakText(fieldEl: Element): String {
        val assistEl = findChildByLocalName(fieldEl, "assist") ?: return ""
        val speak = findChildByLocalName(assistEl, "speak")?.textContent
        return cleanRichText(speak)
    }

    private fun isFieldRequired(fieldEl: Element): Boolean {
        val validateEl = findChildByLocalName(fieldEl, "validate") ?: return false
        val nullTest = validateEl.getAttribute("nullTest").trim().lowercase(Locale.US)
        return nullTest == "error" || nullTest == "warning"
    }

    private fun extractCalculateScript(fieldEl: Element): String {
        val calcEl = findChildByLocalName(fieldEl, "calculate") ?: return ""
        val scriptEl = findChildByLocalName(calcEl, "script") ?: return ""
        return scriptEl.textContent?.trim().orEmpty()
    }

    private fun extractDefaultValue(fieldEl: Element): String {
        val valueEl = findChildByLocalName(fieldEl, "value") ?: return ""
        return cleanRichText(valueEl.textContent)
    }

    private fun cleanRichText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.replace(Regex("\\s+"), " ").trim()
    }

    // =========================================================================
    // XML & Formatting Helpers
    // =========================================================================

    private fun buildCombinedPreviewXml(
        rawPackets: LinkedHashMap<String, ByteArray>,
        fallbackBytes: ByteArray
    ): String {
        if (rawPackets.isEmpty()) {
            return fallbackBytes.toString(Charsets.UTF_8)
        }
        val sb = StringBuilder()
        for ((name, bytes) in rawPackets) {
            sb.append("<!-- Packet: ").append(name).append(" (").append(bytes.size).append(" bytes) -->\n")
            sb.append(bytes.toString(Charsets.UTF_8).trim()).append("\n\n")
        }
        return sb.toString().trim()
    }

    private fun parseXml(bytes: ByteArray): Document? {
        if (bytes.isEmpty()) return null
        val cleaned = stripBom(bytes)
        if (cleaned.isEmpty()) return null
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                }
            }
            factory.newDocumentBuilder().parse(ByteArrayInputStream(cleaned))
        }.getOrNull()
    }

    private fun stripBom(bytes: ByteArray): ByteArray {
        var start = 0
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            start = 3
        }
        while (start < bytes.size && bytes[start].toInt().toChar().isWhitespace()) {
            start++
        }
        var end = bytes.size
        while (end > start && (bytes[end - 1] == 0.toByte() || bytes[end - 1].toInt().toChar().isWhitespace())) {
            end--
        }
        return if (start == 0 && end == bytes.size) bytes else bytes.copyOfRange(start, end)
    }

    private fun resolveCosBase(base: COSBase?): COSBase? {
        var current = base
        var guard = 0
        while (current is COSObject && guard < 8) {
            current = current.`object`
            guard++
        }
        return current
    }

    private fun findOrCreateDatasetsDataRoot(doc: Document): Element {
        val root = doc.documentElement
        val rootLocal = root.localName ?: root.tagName.substringAfter(':')
        val datasets = if (rootLocal == "datasets") {
            root
        } else {
            findChildByLocalName(root, "datasets")
                ?: doc.createElementNS("http://www.xfa.org/schema/xfa-data/1.0/", "xfa:datasets").also {
                    root.appendChild(it)
                }
        }
        return findChildByLocalName(datasets, "data")
            ?: doc.createElementNS("http://www.xfa.org/schema/xfa-data/1.0/", "xfa:data").also {
                datasets.appendChild(it)
            }
    }

    private fun findElementByLocalName(root: Element, targetLocalName: String): Element? {
        val rootLocal = root.localName ?: root.tagName.substringAfter(':')
        if (rootLocal == targetLocalName) return root
        val children = root.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element) {
                val found = findElementByLocalName(n, targetLocalName)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findChildByLocalName(parent: Element, name: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element) {
                val local = n.localName ?: n.tagName.substringAfter(':')
                if (local == name) return n
            }
        }
        return null
    }

    private fun findChildrenByLocalName(parent: Element, name: String): List<Element> {
        val list = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element) {
                val local = n.localName ?: n.tagName.substringAfter(':')
                if (local == name) list += n
            }
        }
        return list
    }

    private fun elementChildren(parent: Element): List<Element> {
        val list = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element) list += n
        }
        return list
    }

    private fun firstElementChild(parent: Element): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element) return n
        }
        return null
    }

    private fun sanitizeXmlTagName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        return if (cleaned.isEmpty() || cleaned.first().isDigit()) "f_$cleaned" else cleaned
    }

    private fun serializeNode(node: Node, pretty: Boolean): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, if (node is Document) "no" else "yes")
            if (pretty) {
                setOutputProperty(OutputKeys.INDENT, "yes")
                runCatching {
                    setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
                }
            }
        }
        val out = ByteArrayOutputStream()
        transformer.transform(DOMSource(node), StreamResult(out))
        return out.toString("UTF-8")
    }

    private fun formatFieldDisplayValue(field: XfaFormField): String {
        return when (field.fieldType) {
            XfaFieldType.CHECKBOX -> {
                val checked = isCheckboxChecked(field.value, field.checkedValue)
                if (checked) "[X] Checked (${field.checkedValue})" else "[ ] Unchecked"
            }
            XfaFieldType.RADIO, XfaFieldType.CHOICE -> {
                val idx = field.options.indexOf(field.value)
                if (idx >= 0 && idx < field.optionLabels.size) {
                    val label = field.optionLabels[idx]
                    if (label != field.value) "$label (${field.value})" else label
                } else {
                    field.value
                }
            }
            else -> field.value
        }
    }

    private fun sanitizePdfText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            when {
                ch == '\n' || ch == '\r' || ch == '\t' -> sb.append(' ')
                ch == '—' || ch == '–' -> sb.append('-')
                ch == '•' -> sb.append('*')
                ch == '‘' || ch == '’' -> sb.append('\'')
                ch == '“' || ch == '”' -> sb.append('"')
                code in 32..126 || code in 160..255 -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun wrapText(
        text: String,
        font: PDType1Font,
        fontSize: Float,
        maxWidthPt: Float
    ): List<String> {
        if (text.isBlank()) return listOf("—")
        val words = text.split(' ')
        val lines = mutableListOf<String>()
        var current = StringBuilder()

        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            val width = runCatching { font.getStringWidth(candidate) / 1000f * fontSize }.getOrDefault(candidate.length * fontSize * 0.55f)
            if (width <= maxWidthPt || current.isEmpty()) {
                if (current.isNotEmpty()) current.append(' ')
                current.append(word)
            } else {
                lines += current.toString()
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) {
            lines += current.toString()
        }
        return lines
    }

    companion object {
        private val INDEXED_SEGMENT_REGEX = Regex("^(.+)\\[(\\d+)]$")
        private val AGGREGATE_CALL_REGEX = Regex("(?i)\\b(Sum|Avg|Count|Min|Max)\\s*\\(([^()]+)\\)")
        private val IDENTIFIER_TOKEN_REGEX = Regex("[A-Za-z_][A-Za-z0-9_.*\\[\\]]*")

        fun humanizeIdentifier(raw: String): String {
            if (raw.isBlank()) return "Form Section"
            return raw
                .replace('_', ' ')
                .replace(Regex("([a-z])([A-Z])"), "$1 $2")
                .replace(Regex("\\s+"), " ")
                .trim()
                .replaceFirstChar { it.uppercase() }
        }

        fun isCheckboxChecked(value: String, checkedValue: String = "1"): Boolean {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return false
            return trimmed.equals(checkedValue, ignoreCase = true) ||
                trimmed == "1" ||
                trimmed.equals("true", ignoreCase = true) ||
                trimmed.equals("yes", ignoreCase = true) ||
                trimmed.equals("on", ignoreCase = true)
        }

        /**
         * Evaluates Adobe LiveCycle FormCalc / JS `<calculate><script>` expressions
         * (e.g., `Sum(ExpenseRow[*].Amount)`, `Sum(A, B)`, `TotalEligibleExpenses * 0.75`,
         * `Subtotal + Tax - Discount`) across all fields in two passes so chained totals update live.
         */
        fun evaluateCalculations(fields: List<XfaFormField>): List<XfaFormField> {
            if (fields.none { it.isCalculated && it.calculateScript.isNotBlank() }) return fields
            var current = fields
            repeat(2) {
                current = current.map { field ->
                    if (!field.isCalculated || field.calculateScript.isBlank()) {
                        field
                    } else {
                        val computed = evaluateSingleScript(field.calculateScript, field, current)
                        if (computed != null) {
                            field.copy(value = formatCalculatedNumber(computed))
                        } else {
                            field
                        }
                    }
                }
            }
            return current
        }

        /**
         * Adds a new row instance to a repeating subform group and recalculates FormCalc totals.
         */
        fun addRepeatingRow(fields: List<XfaFormField>, groupPath: String): List<XfaFormField> {
            val groupFields = fields.filter { it.repeatingGroupPath == groupPath }
            if (groupFields.isEmpty()) return fields
            val maxOcc = groupFields.first().maxOccurs
            val maxExistingIdx = groupFields.maxOf { it.instanceIndex }
            val nextIdx = maxExistingIdx + 1
            if (maxOcc > 0 && nextIdx >= maxOcc) return fields

            val templateRow = groupFields.filter { it.instanceIndex == maxExistingIdx }
            val newRow = templateRow.mapIndexed { offset, f ->
                val updatedPath = replaceGroupInstanceIndex(f.dataPath, groupPath, maxExistingIdx, nextIdx)
                f.copy(
                    id = "${updatedPath}__new_${nextIdx}_$offset",
                    dataPath = updatedPath,
                    instanceIndex = nextIdx,
                    value = if (f.fieldType == XfaFieldType.CHECKBOX) f.uncheckedValue else ""
                )
            }

            val lastIdxInList = fields.indexOfLast { it.repeatingGroupPath == groupPath }
            val merged = fields.toMutableList().apply {
                addAll(lastIdxInList + 1, newRow)
            }
            return evaluateCalculations(merged)
        }

        /**
         * Removes an instance row from a repeating subform group (keeping at least 1 row),
         * compacts indices to `0..N-1`, and recalculates FormCalc totals.
         */
        fun removeRepeatingRow(
            fields: List<XfaFormField>,
            groupPath: String,
            instanceIndex: Int
        ): List<XfaFormField> {
            val distinctIndices = fields
                .filter { it.repeatingGroupPath == groupPath }
                .map { it.instanceIndex }
                .distinct()
                .sorted()
            if (distinctIndices.size <= 1) return fields

            val remainingIndices = distinctIndices.filterNot { it == instanceIndex }
            val remap = remainingIndices.withIndex().associate { (newIdx, oldIdx) -> oldIdx to newIdx }

            val updated = fields.mapNotNull { f ->
                if (f.repeatingGroupPath != groupPath) {
                    f
                } else if (f.instanceIndex == instanceIndex) {
                    null
                } else {
                    val newIdx = remap[f.instanceIndex] ?: f.instanceIndex
                    val newPath = replaceGroupInstanceIndex(f.dataPath, groupPath, f.instanceIndex, newIdx)
                    f.copy(
                        id = "${newPath}__r_${newIdx}_${f.name}",
                        dataPath = newPath,
                        instanceIndex = newIdx
                    )
                }
            }
            return evaluateCalculations(updated)
        }

        private fun replaceGroupInstanceIndex(
            dataPath: String,
            groupPath: String,
            oldIndex: Int,
            newIndex: Int
        ): String {
            val groupLeaf = groupPath.substringAfterLast('.')
            val oldToken = "$groupLeaf[$oldIndex]"
            val newToken = "$groupLeaf[$newIndex]"
            return if (dataPath.contains(oldToken)) {
                dataPath.replace(oldToken, newToken)
            } else {
                dataPath.replace("[$oldIndex]", "[$newIndex]")
            }
        }

        private fun evaluateSingleScript(
            rawScript: String,
            targetField: XfaFormField,
            allFields: List<XfaFormField>
        ): Double? {
            // Strip single-line comments and pick the main expression
            val lines = rawScript.lines()
                .map { it.substringBefore("//").substringBefore(";").trim() }
                .filter { it.isNotBlank() }
            if (lines.isEmpty()) return null

            var expr = lines.last()
            if (expr.contains('=')) {
                expr = expr.substringAfter('=').trim()
            }
            expr = expr.removePrefix("this.rawValue").trim()
                .removePrefix("$").trim()
                .removePrefix("=").trim()

            // Expand aggregate functions like Sum(ExpenseRow[*].Amount) or Sum(A, B)
            var guard = 0
            while (AGGREGATE_CALL_REGEX.containsMatchIn(expr) && guard < 8) {
                expr = AGGREGATE_CALL_REGEX.replace(expr) { match ->
                    val fn = match.groupValues[1].lowercase(Locale.US)
                    val argsRaw = match.groupValues[2]
                    val nums = collectArgumentNumbers(argsRaw, targetField, allFields)
                    val value = when (fn) {
                        "sum" -> nums.sum()
                        "avg" -> if (nums.isEmpty()) 0.0 else nums.sum() / nums.size
                        "count" -> nums.size.toDouble()
                        "min" -> nums.minOrNull() ?: 0.0
                        "max" -> nums.maxOrNull() ?: 0.0
                        else -> 0.0
                    }
                    value.toString()
                }
                guard++
            }

            // Substitute remaining field references with their numeric values
            val substituted = IDENTIFIER_TOKEN_REGEX.replace(expr) { match ->
                val token = match.value
                val resolved = resolveFieldReferenceValues(token, targetField, allFields)
                (resolved.firstOrNull() ?: 0.0).toString()
            }

            return parseArithmeticExpression(substituted)
        }

        private fun collectArgumentNumbers(
            argsRaw: String,
            targetField: XfaFormField,
            allFields: List<XfaFormField>
        ): List<Double> {
            val result = mutableListOf<Double>()
            for (part in argsRaw.split(',')) {
                val trimmed = part.trim()
                if (trimmed.isEmpty()) continue
                val directNum = parseLooseDouble(trimmed)
                if (directNum != null) {
                    result += directNum
                } else {
                    result += resolveFieldReferenceValues(trimmed, targetField, allFields)
                }
            }
            return result
        }

        private fun resolveFieldReferenceValues(
            token: String,
            targetField: XfaFormField,
            allFields: List<XfaFormField>
        ): List<Double> {
            val cleaned = token.removePrefix("$.").removePrefix("xfa.data.").trim()
            if (cleaned.contains("[*]")) {
                val parts = cleaned.split("[*].")
                val groupPart = parts.getOrNull(0)?.substringAfterLast('.').orEmpty()
                val leafPart = parts.getOrNull(1).orEmpty()
                return allFields.filter { f ->
                    val matchesGroup = groupPart.isBlank() ||
                        (f.repeatingGroupPath?.endsWith(groupPart, ignoreCase = true) == true) ||
                        f.dataPath.contains("$groupPart[", ignoreCase = true)
                    val matchesLeaf = leafPart.isBlank() ||
                        f.name.equals(leafPart, ignoreCase = true) ||
                        f.dataPath.endsWith(".$leafPart", ignoreCase = true)
                    matchesGroup && matchesLeaf
                }.map { parseLooseDouble(it.value) ?: 0.0 }
            }

            // Prefer same repeating instance if targetField is inside a repeating row
            val sameInstanceMatch = if (targetField.repeatingGroupPath != null) {
                allFields.firstOrNull {
                    it.repeatingGroupPath == targetField.repeatingGroupPath &&
                        it.instanceIndex == targetField.instanceIndex &&
                        (it.name.equals(cleaned, ignoreCase = true) || it.dataPath.endsWith(".$cleaned", ignoreCase = true))
                }
            } else null

            val exactMatch = sameInstanceMatch
                ?: allFields.firstOrNull { it.dataPath.equals(cleaned, ignoreCase = true) }
                ?: allFields.firstOrNull { it.dataPath.endsWith(".$cleaned", ignoreCase = true) }
                ?: allFields.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }

            return if (exactMatch != null) {
                listOf(parseLooseDouble(exactMatch.value) ?: 0.0)
            } else {
                emptyList()
            }
        }

        private fun parseLooseDouble(raw: String): Double? {
            val normalized = raw.trim()
                .replace("$", "")
                .replace(",", "")
                .replace(" ", "")
            return normalized.toDoubleOrNull()
        }

        private fun formatCalculatedNumber(value: Double): String {
            if (!value.isFinite()) return "0.00"
            return if (abs(value - value.toLong().toDouble()) < 1e-6) {
                String.format(Locale.US, "%.2f", value)
            } else {
                String.format(Locale.US, "%.2f", value)
            }
        }

        /**
         * Simple recursive-descent arithmetic evaluator supporting +, -, *, /, unary -, and parentheses.
         */
        private fun parseArithmeticExpression(input: String): Double? {
            val s = input.replace(" ", "")
            if (s.isEmpty()) return null
            val parser = object {
                var pos = 0

                fun parseExpression(): Double? {
                    var left = parseTerm() ?: return null
                    while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                        val op = s[pos++]
                        val right = parseTerm() ?: return null
                        left = if (op == '+') left + right else left - right
                    }
                    return left
                }

                fun parseTerm(): Double? {
                    var left = parseFactor() ?: return null
                    while (pos < s.length && (s[pos] == '*' || s[pos] == '/')) {
                        val op = s[pos++]
                        val right = parseFactor() ?: return null
                        left = if (op == '*') left * right else if (abs(right) > 1e-9) left / right else 0.0
                    }
                    return left
                }

                fun parseFactor(): Double? {
                    if (pos >= s.length) return null
                    if (s[pos] == '+') {
                        pos++
                        return parseFactor()
                    }
                    if (s[pos] == '-') {
                        pos++
                        return parseFactor()?.let { -it }
                    }
                    if (s[pos] == '(') {
                        pos++
                        val inside = parseExpression()
                        if (pos < s.length && s[pos] == ')') pos++
                        return inside
                    }
                    val start = pos
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                        pos++
                    }
                    if (start == pos) return null
                    return s.substring(start, pos).toDoubleOrNull()
                }
            }
            val result = parser.parseExpression()
            return if (parser.pos == s.length) result else null
        }

        private const val SAMPLE_CBF_PREAMBLE = """<xdp:xdp xmlns:xdp="http://ns.adobe.com/xdp/">"""
        private const val SAMPLE_CBF_POSTAMBLE = """</xdp:xdp>"""
        private const val SAMPLE_CBF_CONFIG = """
<config xmlns="http://www.xfa.org/schema/xci/3.0/">
  <present>
    <pdf>
      <version>1.7</version>
      <interactive>1</interactive>
      <dynamicRender>required</dynamicRender>
    </pdf>
  </present>
  <acrobat>
    <acrobat7>
      <dynamicRender>required</dynamicRender>
    </acrobat7>
  </acrobat>
</config>"""

        private const val SAMPLE_CBF_LOCALESET = """
<localeSet xmlns="http://www.xfa.org/schema/xfa-locale-set/2.7/">
  <locale name="en_CA" desc="English (Canada)">
    <currencySymbols><currencySymbol name="symbol">$</currencySymbol></currencySymbols>
  </locale>
</localeSet>"""

        private const val SAMPLE_CBF_TEMPLATE = """
<template xmlns="http://www.xfa.org/schema/xfa-template/3.3/">
  <subform name="cBF_FinRepDatFrm" layout="tb">
    <draw name="FormTitle">
      <value><text>Canada Book Fund — Final Report Data Form</text></value>
    </draw>

    <subform name="OrganizationInfo" layout="tb">
      <draw name="Sec1Heading"><value><text>Section 1: Recipient Organization</text></value></draw>
      <draw name="Sec1Note"><value><text>Provide the legal name, CRA business number, and funding stream for the funded publishing organization.</text></value></draw>
      <field name="LegalName">
        <caption><value><text>Legal Name of Organization</text></value></caption>
        <assist><toolTip>Enter the incorporated legal name registered with Canadian Heritage.</toolTip></assist>
        <validate nullTest="error"/>
        <ui><textEdit/></ui>
      </field>
      <field name="BusinessNumber">
        <caption><value><text>CRA Business Number (BN)</text></value></caption>
        <assist><toolTip>9-digit business number or 15-character CRA account identifier.</toolTip></assist>
        <ui><textEdit/></ui>
      </field>
      <field name="Province">
        <caption><value><text>Province / Territory</text></value></caption>
        <ui><choiceList open="userControl"/></ui>
        <items>
          <text>Ontario</text>
          <text>Quebec</text>
          <text>British Columbia</text>
          <text>Alberta</text>
          <text>Nova Scotia</text>
          <text>Manitoba</text>
        </items>
        <items save="1">
          <text>ON</text>
          <text>QC</text>
          <text>BC</text>
          <text>AB</text>
          <text>NS</text>
          <text>MB</text>
        </items>
      </field>
      <exclGroup name="FundingStream">
        <caption><value><text>Canada Book Fund Stream</text></value></caption>
        <validate nullTest="error"/>
        <field name="StreamPublishers">
          <caption><value><text>Support for Publishers (SFP)</text></value></caption>
          <items><text>SFP</text></items>
        </field>
        <field name="StreamOrganizations">
          <caption><value><text>Support for Organizations (SFO)</text></value></caption>
          <items><text>SFO</text></items>
        </field>
      </exclGroup>
    </subform>

    <subform name="ProjectSummary" layout="tb">
      <draw name="Sec2Heading"><value><text>Section 2: Reporting Period &amp; Project Summary</text></value></draw>
      <field name="ProjectTitle">
        <caption><value><text>Project / Publication Title</text></value></caption>
        <validate nullTest="error"/>
        <ui><textEdit/></ui>
      </field>
      <field name="PeriodStart">
        <caption><value><text>Reporting Start Date (YYYY-MM-DD)</text></value></caption>
        <ui><dateTimeEdit/></ui>
      </field>
      <field name="PeriodEnd">
        <caption><value><text>Reporting End Date (YYYY-MM-DD)</text></value></caption>
        <ui><dateTimeEdit/></ui>
      </field>
      <field name="ExecutiveSummary">
        <caption><value><text>Project Results &amp; Editorial Summary</text></value></caption>
        <assist><toolTip>Summarize Canadian-authored titles published, print runs, and distribution outcomes.</toolTip></assist>
        <ui><textEdit multiLine="1"/></ui>
      </field>
    </subform>

    <subform name="FinancialExpenditures" layout="tb">
      <draw name="Sec3Heading"><value><text>Section 3: Eligible Financial Expenditures</text></value></draw>
      <draw name="Sec3Note"><value><text>Add one repeating row per eligible expenditure. Totals recalculate automatically via XFA FormCalc.</text></value></draw>
      <subform name="ExpenseRow" layout="lr-tb">
        <occur min="1" max="-1" initial="2"/>
        <field name="Category">
          <caption><value><text>Expense Category</text></value></caption>
          <ui><choiceList/></ui>
          <items>
            <text>Editorial &amp; Proofreading</text>
            <text>Printing &amp; Paper Production</text>
            <text>Digital &amp; E-Book Conversion</text>
            <text>Marketing &amp; Distribution</text>
          </items>
          <items save="1">
            <text>EDIT</text>
            <text>PRINT</text>
            <text>DIGITAL</text>
            <text>MKTG</text>
          </items>
        </field>
        <field name="Description">
          <caption><value><text>Line Item Description</text></value></caption>
          <ui><textEdit/></ui>
        </field>
        <field name="Amount">
          <caption><value><text>Actual Expenditure (CAD)</text></value></caption>
          <ui><numericEdit/></ui>
        </field>
      </subform>
      <field name="TotalEligibleExpenses" access="readOnly">
        <caption><value><text>Total Eligible Expenditures (CAD)</text></value></caption>
        <calculate><script contentType="application/x-formcalc">Sum(ExpenseRow[*].Amount)</script></calculate>
        <ui><numericEdit/></ui>
      </field>
      <field name="FederalContribution" access="readOnly">
        <caption><value><text>Estimated Federal Contribution (75%)</text></value></caption>
        <calculate><script contentType="application/x-formcalc">TotalEligibleExpenses * 0.75</script></calculate>
        <ui><numericEdit/></ui>
      </field>
    </subform>

    <subform name="Declaration" layout="tb">
      <draw name="Sec4Heading"><value><text>Section 4: Official Certification</text></value></draw>
      <field name="SignatoryName">
        <caption><value><text>Authorized Officer Name &amp; Title</text></value></caption>
        <validate nullTest="error"/>
        <ui><textEdit/></ui>
      </field>
      <field name="CertifyAccuracy">
        <caption><value><text>I certify that the financial data reported in this form is complete and accurate.</text></value></caption>
        <ui><checkButton/></ui>
        <items><text>Yes</text><text>No</text></items>
      </field>
      <field name="DateSigned">
        <caption><value><text>Date Signed (YYYY-MM-DD)</text></value></caption>
        <ui><dateTimeEdit/></ui>
      </field>
    </subform>
  </subform>
</template>"""

        private const val SAMPLE_CBF_DATASETS = """
<xfa:datasets xmlns:xfa="http://www.xfa.org/schema/xfa-data/1.0/">
  <xfa:data>
    <cBF_FinRepDatFrm>
      <OrganizationInfo>
        <LegalName>Northern Maple Literary Press Inc.</LegalName>
        <BusinessNumber>849201442RC0001</BusinessNumber>
        <Province>ON</Province>
        <FundingStream>SFP</FundingStream>
      </OrganizationInfo>
      <ProjectSummary>
        <ProjectTitle>2026 Canadian Emerging Voices Anthology Series</ProjectTitle>
        <PeriodStart>2025-04-01</PeriodStart>
        <PeriodEnd>2026-03-31</PeriodEnd>
        <ExecutiveSummary>Published 4 Canadian-authored literary titles in print and accessible EPUB3 formats across national independent bookstores.</ExecutiveSummary>
      </ProjectSummary>
      <FinancialExpenditures>
        <ExpenseRow>
          <Category>EDIT</Category>
          <Description>Copyediting &amp; structural editorial fees (4 titles)</Description>
          <Amount>14250.00</Amount>
        </ExpenseRow>
        <ExpenseRow>
          <Category>PRINT</Category>
          <Description>Offset trade paperback print run (3,500 copies)</Description>
          <Amount>21750.00</Amount>
        </ExpenseRow>
        <TotalEligibleExpenses>36000.00</TotalEligibleExpenses>
        <FederalContribution>27000.00</FederalContribution>
      </FinancialExpenditures>
      <Declaration>
        <SignatoryName>Claire Tremblay, Managing Publisher</SignatoryName>
        <CertifyAccuracy>Yes</CertifyAccuracy>
        <DateSigned>2026-04-15</DateSigned>
      </Declaration>
    </cBF_FinRepDatFrm>
  </xfa:data>
</xfa:datasets>"""
    }
}
