package com.example.model

import androidx.compose.runtime.Immutable

@Immutable
data class NormalizedPoint(
    val x: Float,
    val y: Float
)

@Immutable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

enum class XfaPresence(val label: String) {
    NONE("Standard PDF"),
    STATIC_XFA("Static XFA"),
    DYNAMIC_XFA("Dynamic XFA"),
    ACROFORM_ONLY("AcroForm")
}

@Immutable
data class WorkspaceDocument(
    val id: String,
    val displayName: String,
    val filePath: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val lastModifiedMillis: Long,
    val xfaPresence: XfaPresence = XfaPresence.NONE,
    val fontCount: Int = 0,
    val imageCount: Int = 0,
    val annotationCount: Int = 0,
    val isSample: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val isUnlockedInSession: Boolean = false
)

@Immutable
data class PdfPageInfo(
    val pageIndex: Int,
    val widthPt: Float,
    val heightPt: Float,
    val rotationDegrees: Int
)

@Immutable
data class PdfPageOrganizeEntry(
    val sourcePageIndex: Int,
    val rotationDeltaDegrees: Int = 0
)

enum class AnnotationToolType(val label: String) {
    PAN("Pan / Inspect"),
    HIGHLIGHT("Block Highlight"),
    FREEHAND_HIGHLIGHT("Freehand Highlight"),
    STRIKETHROUGH("Strike-Through"),
    INK("Freehand Ink"),
    NOTE("Sticky Note"),
    FREETEXT("Text Box"),
    RECTANGLE("Rectangle"),
    UNDERLINE("Underline")
}

@Immutable
data class PdfAnnotationItem(
    val id: String,
    val pageIndex: Int,
    val type: AnnotationToolType,
    val boundsNorm: NormalizedRect,
    val strokesNorm: List<List<NormalizedPoint>> = emptyList(),
    val colorArgb: Int,
    val strokeWidthPt: Float = 2.5f,
    val textContent: String = "",
    val author: String = "Banana PDF User",
    val fromExistingPdf: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class PdfHighlightMetadataRecord(
    val id: String,
    val pageIndex: Int,
    val mode: String,
    val boundsNorm: NormalizedRect,
    val pdfRectPt: List<Float>,
    val strokesNorm: List<List<NormalizedPoint>> = emptyList(),
    val strokesPt: List<List<NormalizedPoint>> = emptyList(),
    val colorArgb: Int,
    val strokeWidthPt: Float = 16f,
    val extractedText: String = "",
    val note: String = "",
    val createdAtMillis: Long = 0L
)

enum class XfaFieldType(val label: String) {
    TEXT("Text"),
    NUMERIC("Numeric"),
    DATE("Date"),
    CHECKBOX("Checkbox"),
    CHOICE("Choice List"),
    RADIO("Radio Group"),
    SIGNATURE("Signature"),
    UNKNOWN("Field")
}

@Immutable
data class XfaFormField(
    val id: String,
    val name: String,
    val caption: String,
    val dataPath: String,
    val fieldType: XfaFieldType,
    val value: String,
    val options: List<String> = emptyList(),
    val optionLabels: List<String> = emptyList(),
    val rawBindRef: String = "",
    val sectionId: String = "general",
    val sectionTitle: String = "Form Fields",
    val tooltip: String = "",
    val required: Boolean = false,
    val readOnly: Boolean = false,
    val isMultiline: Boolean = false,
    val isCalculated: Boolean = false,
    val calculateScript: String = "",
    val checkedValue: String = "1",
    val uncheckedValue: String = "0",
    val repeatingGroupPath: String? = null,
    val repeatingGroupName: String? = null,
    val instanceIndex: Int = 0,
    val maxOccurs: Int = 1
)

@Immutable
data class XfaFormSection(
    val id: String,
    val title: String,
    val instructions: String = "",
    val repeatingGroupPath: String? = null,
    val repeatingGroupName: String? = null,
    val canRepeat: Boolean = false,
    val maxOccurs: Int = 1
)

@Immutable
data class XfaPacketInfo(
    val name: String,
    val sizeBytes: Int,
    val previewXml: String
)

@Immutable
data class XfaInspectionResult(
    val hasXfa: Boolean,
    val xfaPresence: XfaPresence,
    val packets: List<XfaPacketInfo>,
    val fields: List<XfaFormField>,
    val fullXdpXml: String,
    val acroFormFieldCount: Int,
    val sections: List<XfaFormSection> = emptyList(),
    val formTitle: String = "",
    val isDynamicShellOnly: Boolean = false,
    val packetStorageMode: String = "Stream"
)

@Immutable
data class ExtractedFontResource(
    val id: String,
    val name: String,
    val baseFont: String,
    val subtype: String,
    val encoding: String,
    val isEmbedded: Boolean,
    val streamFormat: String,
    val byteSize: Int,
    val pagesUsed: List<Int>,
    val cachedFilePath: String?,
    val isPreviewableTypeface: Boolean
)

@Immutable
data class ExtractedImageResource(
    val id: String,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val colorSpace: String,
    val filter: String,
    val byteSize: Int,
    val pagesUsed: List<Int>,
    val cachedFilePath: String?
)

@Immutable
data class ExtractedAttachmentResource(
    val id: String,
    val fileName: String,
    val description: String,
    val mimeType: String,
    val byteSize: Int,
    val source: String,
    val cachedFilePath: String?
)

@Immutable
data class ResourceExtractionSummary(
    val fonts: List<ExtractedFontResource>,
    val images: List<ExtractedImageResource>,
    val attachments: List<ExtractedAttachmentResource> = emptyList(),
    val pdfTitle: String,
    val pdfAuthor: String,
    val pdfProducer: String,
    val pdfVersion: String,
    val highlightMetadata: List<PdfHighlightMetadataRecord> = emptyList()
)

@Immutable
data class OcrBlockResult(
    val text: String,
    val boundsNorm: NormalizedRect,
    val lineCount: Int
)

@Immutable
data class OcrWordToken(
    val text: String,
    val boundsNorm: NormalizedRect,
    val lineIndex: Int
)

@Immutable
data class OcrPageResult(
    val pageIndex: Int,
    val fullText: String,
    val blocks: List<OcrBlockResult>,
    val durationMs: Long,
    val words: List<OcrWordToken> = emptyList()
)

@Immutable
data class OcrSearchMatch(
    val matchIndex: Int,
    val pageIndex: Int,
    val matchedText: String,
    val snippet: String,
    val highlightRects: List<NormalizedRect>
)

@Immutable
data class OcrRegionExtractionResult(
    val id: String,
    val pageIndex: Int,
    val regionNorm: NormalizedRect,
    val extractedText: String,
    val blocks: List<OcrBlockResult>,
    val wordCount: Int,
    val croppedWidthPx: Int,
    val croppedHeightPx: Int,
    val durationMs: Long,
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class ReflowColumnMode(val label: String) {
    AUTO("Auto Detect"),
    SINGLE_COLUMN("1 Column"),
    TWO_COLUMNS("2 Columns")
}

enum class ReflowReaderTheme(val label: String, val bgArgb: Int, val fgTintArgb: Int?) {
    PAPER("Archival Paper", 0xFFFAF8F5.toInt(), null),
    SEPIA("Warm Sepia", 0xFFF4ECD8.toInt(), 0xFF3B2F23.toInt()),
    EINK("E-Ink Crisp", 0xFFFFFFFF.toInt(), 0xFF000000.toInt()),
    NIGHT("Night Slate", 0xFF14181E.toInt(), 0xFFEAE8E1.toInt())
}

@Immutable
data class ReflowSettings(
    val targetWidthPx: Int = 1080,
    val targetHeightPx: Int = 1560,
    val zoomScale: Float = 1.35f,
    val columnMode: ReflowColumnMode = ReflowColumnMode.AUTO,
    val contrastBoost: Float = 1.2f,
    val lineSpacingPx: Int = 22,
    val paragraphGapPx: Int = 34,
    val readerTheme: ReflowReaderTheme = ReflowReaderTheme.PAPER,
    val allPages: Boolean = false
)

@Immutable
data class ReflowedPageOutput(
    val outputPageIndex: Int,
    val sourcePageIndex: Int,
    val detectedColumns: Int,
    val wordChunkCount: Int,
    val bitmapPath: String
)

data class ReflowLivePreviewResult(
    val sourcePageIndex: Int,
    val detectedColumns: Int,
    val wordChunkCount: Int,
    val estimatedOutputPages: Int,
    val renderMs: Long,
    val columnSplitNormX: Float? = null,
    val previewBitmap: android.graphics.Bitmap? = null,
    val sourceBitmap: android.graphics.Bitmap? = null
)

enum class StudioTab(val label: String) {
    EDITOR("Edit"),
    XFA("XFA Form"),
    REFLOW("Reflow"),
    RESOURCES("Resources"),
    OCR("OCR")
}

@Immutable
data class PdfBookmarkItem(
    val id: String,
    val pageIndex: Int,
    val customName: String,
    val zoomScale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val isFromPdfOutline: Boolean = false
)

enum class DetectedFieldKind(val label: String) {
    TEXT("Text"),
    DATE("Date"),
    EMAIL("Email"),
    NUMERIC("Numeric"),
    PHONE("Phone"),
    CHECKBOX("Checkbox"),
    SIGNATURE("Signature")
}

enum class DetectedFieldSource(val label: String) {
    OCR_LABEL_VALUE("OCR Label"),
    OCR_BLANK_LINE("OCR Blank Line"),
    OCR_CHECKBOX("OCR Checkbox"),
    VISUAL_BOX("Visual Box"),
    ACROFORM("PDF AcroForm")
}

@Immutable
data class DetectedFormField(
    val id: String,
    val pageIndex: Int,
    val fieldName: String,
    val label: String,
    val kind: DetectedFieldKind,
    val source: DetectedFieldSource,
    val boundsNorm: NormalizedRect,
    val labelBoundsNorm: NormalizedRect? = null,
    val value: String = "",
    val isChecked: Boolean = false,
    val confidence: Float = 0.85f
)

enum class PdfCompressionPreset(
    val label: String,
    val subtitle: String
) {
    LIGHT("Light", "Print-ready • 2048 px • 85%"),
    BALANCED("Balanced", "Best mix • 1440 px • 72%"),
    MAXIMUM("Maximum", "Smallest • 960 px • 55%"),
    CUSTOM("Custom", "Manual image & metadata settings")
}

@Immutable
data class PdfCompressionOptions(
    val preset: PdfCompressionPreset = PdfCompressionPreset.BALANCED,
    val maxImageDimensionPx: Int = 1440,
    val jpegQuality: Int = 72,
    val stripXmpMetadata: Boolean = true,
    val stripDocumentInfo: Boolean = true,
    val stripThumbnailsAndPieceInfo: Boolean = true,
    val recompressContentStreams: Boolean = true,
    val convertImagesToGrayscale: Boolean = false
) {
    companion object {
        fun forPreset(preset: PdfCompressionPreset): PdfCompressionOptions = when (preset) {
            PdfCompressionPreset.LIGHT -> PdfCompressionOptions(
                preset = PdfCompressionPreset.LIGHT,
                maxImageDimensionPx = 2048,
                jpegQuality = 85,
                stripXmpMetadata = true,
                stripDocumentInfo = false,
                stripThumbnailsAndPieceInfo = true,
                recompressContentStreams = true,
                convertImagesToGrayscale = false
            )
            PdfCompressionPreset.BALANCED -> PdfCompressionOptions(
                preset = PdfCompressionPreset.BALANCED,
                maxImageDimensionPx = 1440,
                jpegQuality = 72,
                stripXmpMetadata = true,
                stripDocumentInfo = true,
                stripThumbnailsAndPieceInfo = true,
                recompressContentStreams = true,
                convertImagesToGrayscale = false
            )
            PdfCompressionPreset.MAXIMUM -> PdfCompressionOptions(
                preset = PdfCompressionPreset.MAXIMUM,
                maxImageDimensionPx = 960,
                jpegQuality = 55,
                stripXmpMetadata = true,
                stripDocumentInfo = true,
                stripThumbnailsAndPieceInfo = true,
                recompressContentStreams = true,
                convertImagesToGrayscale = false
            )
            PdfCompressionPreset.CUSTOM -> PdfCompressionOptions(
                preset = PdfCompressionPreset.CUSTOM
            )
        }
    }
}

@Immutable
data class PdfCompressionAnalysis(
    val originalSizeBytes: Long,
    val pageCount: Int,
    val totalImageCount: Int,
    val largeImageCount: Int,
    val totalImageBytes: Long,
    val metadataBytes: Long,
    val metadataItemCount: Int,
    val hasXmpMetadata: Boolean,
    val hasDocumentInfo: Boolean,
    val hasPageThumbnails: Boolean,
    val hasPieceInfo: Boolean,
    val uncompressedStreamCount: Int
)

@Immutable
data class PdfCompressionResult(
    val outputFilePath: String,
    val suggestedFileName: String,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val savedBytes: Long,
    val reductionPercent: Float,
    val imagesProcessed: Int,
    val imagesResized: Int,
    val imagesRecompressed: Int,
    val imageBytesSaved: Long,
    val metadataEntriesRemoved: Int,
    val streamsFlateCompressed: Int,
    val durationMs: Long,
    val wasAlreadyOptimal: Boolean = false
)

enum class PdfEncryptionStrength(
    val label: String,
    val keyLengthBits: Int,
    val description: String
) {
    AES_256("AES-256", 256, "Strongest modern PDF encryption"),
    AES_128("AES-128", 128, "Broad compatibility with legacy viewers")
}

@Immutable
data class PdfSecurityStatus(
    val isEncrypted: Boolean,
    val requiresOpenPassword: Boolean,
    val isUnlockedInSession: Boolean,
    val encryptionKeyLengthBits: Int = 0,
    val canPrint: Boolean = true,
    val canExtractContent: Boolean = true,
    val canModify: Boolean = true,
    val canModifyAnnotations: Boolean = true
)

@Immutable
data class PdfProtectOptions(
    val userPassword: String,
    val ownerPassword: String = "",
    val strength: PdfEncryptionStrength = PdfEncryptionStrength.AES_256,
    val allowPrinting: Boolean = true,
    val allowCopyingText: Boolean = true,
    val allowModifying: Boolean = true,
    val allowAnnotations: Boolean = true
)

@Immutable
data class PdfSecurityActionResult(
    val outputFilePath: String,
    val suggestedFileName: String,
    val isNowProtected: Boolean,
    val encryptionKeyLengthBits: Int,
    val summaryMessage: String
)

enum class AppStartupDestination(
    val key: String,
    val label: String,
    val subtitle: String
) {
    LIBRARY("library", "Library (All PDFs)", "Open to the Document Workshop home screen"),
    FAVORITES("favorites", "Favorites", "Open directly to your starred favorite PDFs"),
    READER("reader", "PDF Reader", "Jump straight into reading a PDF"),
    STUDIO_EDITOR("studio_editor", "Studio — Edit & Annotate", "Open straight into the annotation canvas"),
    STUDIO_RESOURCES("studio_resources", "Studio — Resource Manager", "Scan images, fonts & attachments immediately"),
    STUDIO_OCR("studio_ocr", "Studio — Full-Page OCR", "Open directly to the OCR tab"),
    REGION_OCR("region_ocr", "Area OCR Scanner", "Open directly to the selective area OCR screen"),
    NUP_COMPOSER("nup_composer", "N-Up & Repeat Photo", "Open straight into the N-Up & photo grid composer"),
    PRINT_FAVORITE("print_favorite", "Print Favorite / PDF", "Launch straight into the system Print dialog for your chosen PDF");

    val requiresDocument: Boolean
        get() = this != LIBRARY && this != FAVORITES && this != NUP_COMPOSER

    companion object {
        fun fromKey(key: String?): AppStartupDestination =
            entries.firstOrNull { it.key == key } ?: LIBRARY
    }
}

enum class FavoriteOpenAction(
    val label: String,
    val subtitle: String
) {
    OPEN_READER("Open on Page", "Open directly to the pinned page in PDF Reader"),
    OPEN_STUDIO("Edit on Page", "Open directly to the pinned page in Studio"),
    PRINT_NOW("Print PDF", "Open directly into Android's Print dialog")
}

@Immutable
data class FavoriteDocumentConfig(
    val docId: String,
    val openPageNumber: Int = 1, // 0 = Resume last opened page, >= 1 = specific 1-based page
    val defaultAction: FavoriteOpenAction = FavoriteOpenAction.OPEN_READER,
    val printOnlyPinnedPage: Boolean = false,
    val pinnedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class AppStartupPreferences(
    val destination: AppStartupDestination = AppStartupDestination.LIBRARY,
    val targetDocumentId: String? = null,
    val startPdfPageNumber: Int = 1 // 0 = Remember last page, >= 1 = 1-based page number
)

enum class NUpMode(val label: String) {
    PDF_PAGES_NUP("PDF N-Up"),
    REPEAT_PHOTO("Repeat Photo")
}

enum class NUpPageSize(
    val label: String,
    val widthPt: Float,
    val heightPt: Float
) {
    LETTER("US Letter", 612f, 792f),
    A4("A4", 595f, 842f),
    PHOTO_4X6("4×6 Photo", 288f, 432f),
    LEGAL("US Legal", 612f, 1008f)
}

enum class NUpOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class NUpFlowOrder(val label: String) {
    ROW_MAJOR("Left → Right"),
    COLUMN_MAJOR("Top → Bottom")
}

enum class PhotoScaleMode(val label: String) {
    FIT("Fit Inside Cell"),
    FILL_CROP("Fill & Crop")
}

@Immutable
data class NUpConfig(
    val mode: NUpMode = NUpMode.PDF_PAGES_NUP,
    val columns: Int = 2,
    val rows: Int = 2,
    val pageSize: NUpPageSize = NUpPageSize.LETTER,
    val orientation: NUpOrientation = NUpOrientation.PORTRAIT,
    val marginPt: Float = 24f,
    val gutterPt: Float = 12f,
    val drawCellBorders: Boolean = true,
    val drawCutMarks: Boolean = false,
    val flowOrder: NUpFlowOrder = NUpFlowOrder.ROW_MAJOR,
    val repeatSinglePdfPage: Boolean = false,
    val photoScaleMode: PhotoScaleMode = PhotoScaleMode.FIT,
    val photoRotationDegrees: Int = 0,
    val repeatCount: Int = 0 // 0 = fill entire grid (columns * rows)
) {
    val cellsPerSheet: Int get() = (columns.coerceIn(1, 6) * rows.coerceIn(1, 8))
    val effectiveRepeatCount: Int
        get() = if (repeatCount <= 0) cellsPerSheet else repeatCount.coerceIn(1, cellsPerSheet)
}

@Immutable
data class NUpCellRect(
    val leftPt: Float,
    val topPt: Float,
    val widthPt: Float,
    val heightPt: Float,
    val row: Int,
    val col: Int,
    val slotIndex: Int
)

@Immutable
data class NUpGenerationResult(
    val outputDocument: WorkspaceDocument,
    val outputSheetCount: Int,
    val summaryMessage: String
)

enum class SavedQuickActionType(val label: String) {
    NUP_PDF("N-Up PDF Layout"),
    REPEAT_PHOTO("Repeat Photo Sheet"),
    COMPRESS_PDF("Compress PDF"),
    OCR_ALL_PAGES("OCR All Pages")
}

@Immutable
data class SavedRepeatableAction(
    val id: String,
    val name: String,
    val actionType: SavedQuickActionType,
    val nupConfig: NUpConfig? = null,
    val compressionPresetName: String? = null,
    val savedPhotoPath: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastUsedMillis: Long = 0L,
    val runCount: Int = 0
)



