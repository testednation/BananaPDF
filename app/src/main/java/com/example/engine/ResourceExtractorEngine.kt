package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import com.example.model.ExtractedAttachmentResource
import com.example.model.ExtractedFontResource
import com.example.model.ExtractedImageResource
import com.example.model.ResourceExtractionSummary
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDNameTreeNode
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationFileAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ResourceExtractorEngine(private val context: Context) {

    private data class FontAccum(
        val key: String,
        val name: String,
        val baseFont: String,
        val subtype: String,
        val encoding: String,
        val isEmbedded: Boolean,
        val streamFormat: String,
        val byteSize: Int,
        val cachedFilePath: String?,
        val isPreviewable: Boolean,
        val pages: MutableSet<Int> = linkedSetOf()
    )

    private data class ImageAccum(
        val key: String,
        val name: String,
        val widthPx: Int,
        val heightPx: Int,
        val colorSpace: String,
        val filter: String,
        val byteSize: Int,
        val cachedFilePath: String?,
        val pages: MutableSet<Int> = linkedSetOf()
    )

    suspend fun extractAllResources(
        pdfFile: File,
        docId: String
    ): ResourceExtractionSummary = withContext(Dispatchers.IO) {
        val fontDir = File(context.cacheDir, "extracted_fonts/$docId").apply { mkdirs() }
        val imgDir = File(context.cacheDir, "extracted_images/$docId").apply { mkdirs() }
        val attachDir = File(context.cacheDir, "extracted_attachments/$docId").apply { mkdirs() }

        val fontMap = linkedMapOf<String, FontAccum>()
        val imageMap = linkedMapOf<String, ImageAccum>()
        val attachments = mutableListOf<ExtractedAttachmentResource>()

        PdfPasswordSession.loadDocument(pdfFile).use { doc ->
            val info = doc.documentInformation
            val pdfTitle = info?.title?.takeIf { it.isNotBlank() } ?: pdfFile.nameWithoutExtension
            val pdfAuthor = info?.author?.takeIf { it.isNotBlank() } ?: "Unknown"
            val pdfProducer = info?.producer?.takeIf { it.isNotBlank() } ?: "Unknown"
            val pdfVersion = "PDF ${doc.version}"

            for (pageIndex in 0 until doc.numberOfPages) {
                val page = doc.getPage(pageIndex)
                val resources = page.resources
                if (resources != null) {
                    collectFromResources(
                        resources = resources,
                        pageNumber = pageIndex + 1,
                        fontDir = fontDir,
                        imgDir = imgDir,
                        fontMap = fontMap,
                        imageMap = imageMap,
                        visitedXObjects = mutableSetOf()
                    )
                }
                collectPageFileAttachments(
                    page = page,
                    pageNumber = pageIndex + 1,
                    attachDir = attachDir,
                    output = attachments
                )
            }

            collectDocumentEmbeddedFiles(
                doc = doc,
                attachDir = attachDir,
                output = attachments
            )

            val highlightMetadata = PdfDocumentEngine.readHighlightMetadataFromDoc(doc)

            ResourceExtractionSummary(
                fonts = fontMap.values.mapIndexed { idx, f ->
                    ExtractedFontResource(
                        id = "font_${idx}_${f.key}",
                        name = f.name,
                        baseFont = f.baseFont,
                        subtype = f.subtype,
                        encoding = f.encoding,
                        isEmbedded = f.isEmbedded,
                        streamFormat = f.streamFormat,
                        byteSize = f.byteSize,
                        pagesUsed = f.pages.sorted(),
                        cachedFilePath = f.cachedFilePath,
                        isPreviewableTypeface = f.isPreviewable
                    )
                },
                images = imageMap.values.mapIndexed { idx, img ->
                    ExtractedImageResource(
                        id = "img_${idx}_${img.key}",
                        name = img.name,
                        widthPx = img.widthPx,
                        heightPx = img.heightPx,
                        colorSpace = img.colorSpace,
                        filter = img.filter,
                        byteSize = img.byteSize,
                        pagesUsed = img.pages.sorted(),
                        cachedFilePath = img.cachedFilePath
                    )
                },
                attachments = attachments,
                pdfTitle = pdfTitle,
                pdfAuthor = pdfAuthor,
                pdfProducer = pdfProducer,
                pdfVersion = pdfVersion,
                highlightMetadata = highlightMetadata
            )
        }
    }

    private fun collectFromResources(
        resources: PDResources,
        pageNumber: Int,
        fontDir: File,
        imgDir: File,
        fontMap: MutableMap<String, FontAccum>,
        imageMap: MutableMap<String, ImageAccum>,
        visitedXObjects: MutableSet<Any>
    ) {
        // 1. Extract Fonts
        for (fontName in resources.fontNames) {
            val font = runCatching { resources.getFont(fontName) }.getOrNull() ?: continue
            val baseName = font.name ?: fontName.name
            val cleanDisplayName = baseName.substringAfter('+')
            val key = "${cleanDisplayName}_${font.subType}"

            val existing = fontMap[key]
            if (existing != null) {
                existing.pages += pageNumber
                continue
            }

            val descriptor = resolveFontDescriptor(font)
            val extractedStream = extractFontStream(descriptor)
            var savedPath: String? = null
            var previewable = false
            var byteSize = 0
            var formatLabel = "None"

            if (extractedStream != null) {
                val (stream, ext) = extractedStream
                formatLabel = ext.uppercase()
                val safeFile = sanitizeFileName(cleanDisplayName) + "." + ext
                val outFile = File(fontDir, safeFile)
                runCatching {
                    stream.createInputStream().use { input ->
                        val bytes = input.readBytes()
                        byteSize = bytes.size
                        outFile.writeBytes(bytes)
                    }
                    savedPath = outFile.absolutePath
                    if (ext in setOf("ttf", "otf")) {
                        previewable = runCatching {
                            Typeface.createFromFile(outFile)
                            true
                        }.getOrDefault(false)
                    }
                }
            }

            val encodingName = runCatching {
                when (font) {
                    is PDType0Font -> font.cMap?.name ?: "Identity-H"
                    else -> font.cosObject.getCOSName(com.tom_roush.pdfbox.cos.COSName.ENCODING)?.name
                        ?: "Standard"
                }
            }.getOrDefault("Standard")

            fontMap[key] = FontAccum(
                key = key,
                name = cleanDisplayName,
                baseFont = baseName,
                subtype = font.subType ?: "Font",
                encoding = encodingName,
                isEmbedded = font.isEmbedded || extractedStream != null,
                streamFormat = formatLabel,
                byteSize = byteSize,
                cachedFilePath = savedPath,
                isPreviewable = previewable,
                pages = linkedSetOf(pageNumber)
            )
        }

        // 2. Extract Images & Recurse into Form XObjects
        for (xObjName in resources.xObjectNames) {
            val xObj = runCatching { resources.getXObject(xObjName) }.getOrNull() ?: continue
            if (!visitedXObjects.add(xObj.cosObject)) continue

            when (xObj) {
                is PDImageXObject -> {
                    val key = "${xObjName.name}_${xObj.width}x${xObj.height}_${xObj.suffix}"
                    val existing = imageMap[key]
                    if (existing != null) {
                        existing.pages += pageNumber
                        continue
                    }

                    val ext = xObj.suffix?.lowercase()?.takeIf { it in setOf("jpg", "jpeg", "png") } ?: "png"
                    val outFile = File(imgDir, "${sanitizeFileName(xObjName.name)}_p$pageNumber.$ext")
                    var byteSize = 0
                    var savedPath: String? = null

                    runCatching {
                        val bmp = xObj.image
                        if (bmp != null) {
                            FileOutputStream(outFile).use { fos ->
                                val compressFmt = if (ext == "jpg" || ext == "jpeg") {
                                    Bitmap.CompressFormat.JPEG
                                } else {
                                    Bitmap.CompressFormat.PNG
                                }
                                bmp.compress(compressFmt, 95, fos)
                            }
                            bmp.recycle()
                            byteSize = outFile.length().toInt()
                            savedPath = outFile.absolutePath
                        }
                    }

                    val colorSpaceName = runCatching { xObj.colorSpace?.name ?: "DeviceRGB" }
                        .getOrDefault("DeviceRGB")
                    val filterName = runCatching {
                        when (val f = xObj.cosObject.filters) {
                            is com.tom_roush.pdfbox.cos.COSName -> f.name
                            is com.tom_roush.pdfbox.cos.COSArray ->
                                (f.getObject(0) as? com.tom_roush.pdfbox.cos.COSName)?.name
                            else -> null
                        } ?: xObj.suffix?.uppercase() ?: "RAW"
                    }.getOrDefault("RAW")

                    imageMap[key] = ImageAccum(
                        key = key,
                        name = xObjName.name,
                        widthPx = xObj.width,
                        heightPx = xObj.height,
                        colorSpace = colorSpaceName,
                        filter = filterName,
                        byteSize = byteSize,
                        cachedFilePath = savedPath,
                        pages = linkedSetOf(pageNumber)
                    )
                }
                is PDFormXObject -> {
                    val nestedRes = xObj.resources
                    if (nestedRes != null) {
                        collectFromResources(
                            resources = nestedRes,
                            pageNumber = pageNumber,
                            fontDir = fontDir,
                            imgDir = imgDir,
                            fontMap = fontMap,
                            imageMap = imageMap,
                            visitedXObjects = visitedXObjects
                        )
                    }
                }
            }
        }
    }

    private fun resolveFontDescriptor(font: PDFont): PDFontDescriptor? {
        return when (font) {
            is PDType0Font -> font.descendantFont?.fontDescriptor ?: font.fontDescriptor
            else -> font.fontDescriptor
        }
    }

    private fun extractFontStream(descriptor: PDFontDescriptor?): Pair<PDStream, String>? {
        if (descriptor == null) return null
        descriptor.fontFile2?.let { return it to "ttf" }
        descriptor.fontFile3?.let { return it to "otf" }
        descriptor.fontFile?.let { return it to "pfb" }
        return null
    }

    private fun collectDocumentEmbeddedFiles(
        doc: PDDocument,
        attachDir: File,
        output: MutableList<ExtractedAttachmentResource>
    ) {
        val efTree = runCatching { doc.documentCatalog?.names?.embeddedFiles }.getOrNull() ?: return
        val specs = linkedMapOf<String, PDComplexFileSpecification>()
        collectNameTreeNodes(efTree, specs)

        for ((treeKey, fileSpec) in specs) {
            extractFileSpecAttachment(
                fallbackName = treeKey,
                fileSpec = fileSpec,
                sourceLabel = "Document Embedded File",
                descriptionOverride = null,
                attachDir = attachDir,
                output = output
            )
        }
    }

    private fun collectNameTreeNodes(
        node: PDNameTreeNode<PDComplexFileSpecification>,
        out: MutableMap<String, PDComplexFileSpecification>
    ) {
        runCatching { node.names }.getOrNull()?.let { map ->
            for ((k, v) in map) {
                if (v != null) out[k] = v
            }
        }
        runCatching { node.kids }.getOrNull()?.forEach { child ->
            collectNameTreeNodes(child, out)
        }
    }

    private fun collectPageFileAttachments(
        page: com.tom_roush.pdfbox.pdmodel.PDPage,
        pageNumber: Int,
        attachDir: File,
        output: MutableList<ExtractedAttachmentResource>
    ) {
        val annots = runCatching { page.annotations }.getOrNull().orEmpty()
        for (annot in annots) {
            if (annot is PDAnnotationFileAttachment) {
                val spec = runCatching { annot.file as? PDComplexFileSpecification }.getOrNull() ?: continue
                extractFileSpecAttachment(
                    fallbackName = annot.attachmentName ?: "attachment_p$pageNumber",
                    fileSpec = spec,
                    sourceLabel = "Page $pageNumber Attachment",
                    descriptionOverride = annot.contents,
                    attachDir = attachDir,
                    output = output
                )
            }
        }
    }

    private fun extractFileSpecAttachment(
        fallbackName: String,
        fileSpec: PDComplexFileSpecification,
        sourceLabel: String,
        descriptionOverride: String?,
        attachDir: File,
        output: MutableList<ExtractedAttachmentResource>
    ) {
        val embedded = runCatching {
            fileSpec.embeddedFileUnicode
                ?: fileSpec.embeddedFile
                ?: fileSpec.embeddedFileDos
                ?: fileSpec.embeddedFileUnix
                ?: fileSpec.embeddedFileMac
        }.getOrNull() ?: return

        val rawName = runCatching {
            fileSpec.fileUnicode?.takeIf { it.isNotBlank() }
                ?: fileSpec.filename?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: fallbackName

        val safeBase = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._\\-]"), "_")
            .ifBlank { "attachment_${output.size + 1}.bin" }
        val outFile = File(attachDir, "${output.size}_${safeBase}")
        var savedPath: String? = null
        var byteSize = 0

        runCatching {
            embedded.createInputStream().use { inp ->
                val bytes = inp.readBytes()
                byteSize = bytes.size
                outFile.writeBytes(bytes)
            }
            savedPath = outFile.absolutePath
        }

        val mime = runCatching { embedded.subtype?.takeIf { it.isNotBlank() } }.getOrNull()
            ?: inferMimeType(rawName)
        val desc = descriptionOverride?.takeIf { it.isNotBlank() }
            ?: runCatching { fileSpec.fileDescription?.takeIf { it.isNotBlank() } }.getOrNull()
            ?: ""

        output += ExtractedAttachmentResource(
            id = "att_${output.size}_${sanitizeFileName(rawName)}",
            fileName = rawName,
            description = desc,
            mimeType = mime,
            byteSize = byteSize,
            source = sourceLabel,
            cachedFilePath = savedPath
        )
    }

    private fun inferMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "txt", "csv", "log", "md" -> "text/plain"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "resource" }
    }
}
