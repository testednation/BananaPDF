package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.LastPage
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.BookmarkRepository
import com.example.engine.FormFieldDetectorEngine
import com.example.engine.OcrEngine
import com.example.engine.PdfDocumentEngine
import com.example.engine.XfaEngine
import com.example.model.AnnotationToolType
import com.example.model.DetectedFieldKind
import com.example.model.DetectedFormField
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.OcrPageResult
import com.example.model.PdfAnnotationItem
import com.example.model.PdfBookmarkItem
import com.example.model.PdfPageOrganizeEntry
import com.example.model.ReflowReaderTheme
import com.example.model.XfaFormField
import com.example.model.XfaInspectionResult
import com.example.ui.theme.StudioMonoFamily
import com.example.viewmodel.AnnotationPalette
import com.example.viewmodel.AnnotationViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfBoxPageMeta(
    val pageIndex: Int,
    val widthPt: Float,
    val heightPt: Float
)

/**
 * Self-contained PDFBox-Android renderer managing PDDocument lifecycle,
 * thread-safe page bitmap rendering via PDFRenderer, and bounded LRU page caching.
 */
class PdfBoxPageController(
    context: Context,
    private val pdfFile: File,
    maxCachedPages: Int = 6
) : Closeable {

    private val mutex = Mutex()
    private var document: PDDocument? = null
    private var renderer: PDFRenderer? = null
    private val pageCache = object : LruCache<Int, Bitmap>(maxCachedPages) {
        override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
            if (evicted && !oldValue.isRecycled && oldValue != newValue) {
                oldValue.recycle()
            }
        }
    }
    private val thumbnailCache = LruCache<Int, Bitmap>(48)

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    suspend fun open(): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (document == null) {
                val loaded = com.example.engine.PdfPasswordSession.loadDocument(pdfFile)
                document = loaded
                renderer = PDFRenderer(loaded)
            }
            document?.numberOfPages ?: 0
        }
    }

    suspend fun renderPage(pageIndex: Int, dpi: Float = 150f): Pair<Bitmap, PdfBoxPageMeta> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val doc = document ?: com.example.engine.PdfPasswordSession.loadDocument(pdfFile).also {
                    document = it
                    renderer = PDFRenderer(it)
                }
                val pdfRenderer = renderer ?: PDFRenderer(doc).also { renderer = it }
                val safeIndex = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                val page = doc.getPage(safeIndex)
                val box = page.cropBox ?: page.mediaBox
                val meta = PdfBoxPageMeta(
                    pageIndex = safeIndex,
                    widthPt = box.width,
                    heightPt = box.height
                )

                val cached = pageCache.get(safeIndex)
                if (cached != null && !cached.isRecycled) {
                    return@withLock cached to meta
                }

                val rendered = pdfRenderer.renderImageWithDPI(safeIndex, dpi, ImageType.RGB)
                pageCache.put(safeIndex, rendered)
                rendered to meta
            }
        }

    /**
     * Renders an uncached standalone Bitmap copy for on-device ML Kit OCR processing
     * so cache eviction never recycles the bitmap while ML Kit is analyzing it.
     */
    suspend fun renderPageForOcr(pageIndex: Int, dpi: Float = 180f): Bitmap =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val doc = document ?: com.example.engine.PdfPasswordSession.loadDocument(pdfFile).also {
                    document = it
                    renderer = PDFRenderer(it)
                }
                val pdfRenderer = renderer ?: PDFRenderer(doc).also { renderer = it }
                val safeIndex = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                pdfRenderer.renderImageWithDPI(safeIndex, dpi, ImageType.RGB)
            }
        }

    fun getCachedThumbnail(pageIndex: Int): Bitmap? {
        val cached = thumbnailCache.get(pageIndex)
        return if (cached != null && !cached.isRecycled) cached else null
    }

    /**
     * Renders a compact low-DPI thumbnail for the page-thumbnails bottom drawer.
     */
    suspend fun renderThumbnail(pageIndex: Int, dpi: Float = 38f): Bitmap =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val cached = thumbnailCache.get(pageIndex)
                if (cached != null && !cached.isRecycled) {
                    return@withLock cached
                }
                val doc = document ?: com.example.engine.PdfPasswordSession.loadDocument(pdfFile).also {
                    document = it
                    renderer = PDFRenderer(it)
                }
                val pdfRenderer = renderer ?: PDFRenderer(doc).also { renderer = it }
                val safeIndex = pageIndex.coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                val thumb = pdfRenderer.renderImageWithDPI(safeIndex, dpi, ImageType.RGB)
                thumbnailCache.put(safeIndex, thumb)
                thumb
            }
        }

    override fun close() {
        pageCache.evictAll()
        thumbnailCache.evictAll()
        runCatching { document?.close() }
        document = null
        renderer = null
    }
}

/**
 * Reusable Jetpack Compose PDF Viewer component powered by PDFBox-Android (PDFRenderer),
 * integrating Google ML Kit Text Recognition and an interactive annotation toolbar overlay
 * (highlights, text comments, callouts, and freehand ink).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfBoxViewer(
    pdfFile: File,
    modifier: Modifier = Modifier,
    initialPage: Int = 0,
    renderDpi: Float = 150f,
    enableOcr: Boolean = true,
    enableAnnotations: Boolean = true,
    enableBookmarks: Boolean = true,
    onPageChanged: (currentPage: Int, totalPages: Int) -> Unit = { _, _ -> },
    onStatusMessage: (String) -> Unit = {},
    onAnnotationsSaved: () -> Unit = {},
    onExportOcrText: ((suggestedFileName: String, text: String) -> Unit)? = null,
    onOpenExtractPages: (() -> Unit)? = null,
    onFlattenXfaToStandardPdf: ((XfaInspectionResult, List<XfaFormField>) -> Unit)? = null,
    annotationViewModel: AnnotationViewModel = viewModel()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var reloadVersion by remember(pdfFile.absolutePath) { mutableIntStateOf(0) }
    val controller = remember(pdfFile.absolutePath, pdfFile.lastModified(), reloadVersion) {
        PdfBoxPageController(context, pdfFile)
    }
    val ocrEngine = remember { OcrEngine() }
    val bookmarkRepo = remember(context) { BookmarkRepository(context) }
    val formDetector = remember { FormFieldDetectorEngine() }
    val xfaEngine = remember { XfaEngine() }
    val pdfDocEngine = remember(context) { PdfDocumentEngine(context) }

    DisposableEffect(controller) {
        onDispose { controller.close() }
    }

    var pageCount by remember(pdfFile.absolutePath) { mutableIntStateOf(0) }
    var currentPage by remember(pdfFile.absolutePath) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var currentBitmap by remember(pdfFile.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var currentMeta by remember(pdfFile.absolutePath) { mutableStateOf<PdfBoxPageMeta?>(null) }
    var isLoading by remember(pdfFile.absolutePath) { mutableStateOf(true) }
    var errorMessage by remember(pdfFile.absolutePath) { mutableStateOf<String?>(null) }

    // On-device ML Kit OCR state
    val ocrResultsByPage = remember(pdfFile.absolutePath, pdfFile.lastModified()) {
        mutableStateMapOf<Int, OcrPageResult>()
    }
    var isRunningOcr by remember { mutableStateOf(false) }
    var showOcrBoxes by remember { mutableStateOf(true) }
    var showOcrSheet by remember { mutableStateOf(false) }
    var showOcrSearchBar by remember { mutableStateOf(false) }
    var ocrSearchQuery by remember(pdfFile.absolutePath) { mutableStateOf("") }
    var activeSearchMatchIndex by remember(pdfFile.absolutePath) { mutableIntStateOf(0) }
    var ocrSearchScanStatus by remember { mutableStateOf<String?>(null) }

    // OCR-Powered Form Field Detection State
    var detectedFormFields by remember(pdfFile.absolutePath) { mutableStateOf<List<DetectedFormField>>(emptyList()) }
    var showDetectedFormFields by remember { mutableStateOf(true) }
    var isDetectingForms by remember { mutableStateOf(false) }
    var isSavingForms by remember { mutableStateOf(false) }
    var showDetectedFormsSheet by remember { mutableStateOf(false) }
    var editingDetectedField by remember { mutableStateOf<DetectedFormField?>(null) }
    var focusedFormFieldId by remember { mutableStateOf<String?>(null) }

    // Dynamic / Static XFA Form State
    var xfaInspection by remember(pdfFile.absolutePath) { mutableStateOf<XfaInspectionResult?>(null) }
    var xfaDraftFields by remember(pdfFile.absolutePath) { mutableStateOf<List<XfaFormField>>(emptyList()) }
    var showXfaFormMode by remember(pdfFile.absolutePath) { mutableStateOf(false) }
    var isSavingXfa by remember { mutableStateOf(false) }

    // ViewModel-backed Interactive Annotation State (Drawing, Highlighting, Sticky Notes)
    val annState by annotationViewModel.uiState.collectAsStateWithLifecycle()
    val annotations = annState.annotations
    val selectedTool = annState.selectedTool
    val selectedColorArgb = annState.selectedColorArgb
    val drawStrokeWidthPt = annState.drawStrokeWidthPt
    val highlightWidthPt = annState.highlightWidthPt
    val hasUnsavedAnnotations = annState.hasUnsavedChanges
    val isSavingAnnotations = annState.isSaving
    val savedHighlightMetadataById = annState.savedHighlightMetadataById
    val focusedHighlightId = annState.focusedHighlightId
    var showHighlightMetadataSheet by remember { mutableStateOf(false) }
    var dialogCommentText by remember { mutableStateOf("") }

    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }
    var showThumbnailsDrawer by remember { mutableStateOf(false) }
    var showGridViewMode by remember(pdfFile.absolutePath) { mutableStateOf(false) }
    var isOrganizingPages by remember { mutableStateOf(false) }
    var showDisplayOptions by remember { mutableStateOf(false) }
    var readerTheme by remember { mutableStateOf(ReflowReaderTheme.PAPER) }
    var readerContrast by remember { mutableFloatStateOf(1.0f) }
    val readerColorFilter = remember(readerTheme, readerContrast) {
        buildReaderColorFilter(readerTheme, readerContrast)
    }

    // Bookmarks State
    var bookmarks by remember(pdfFile.absolutePath) { mutableStateOf<List<PdfBookmarkItem>>(emptyList()) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }
    var renamingBookmark by remember { mutableStateOf<PdfBookmarkItem?>(null) }
    var pendingBookmarkRestore by remember { mutableStateOf<PdfBookmarkItem?>(null) }

    var zoomScale by remember(currentPage, pdfFile.absolutePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(currentPage, pdfFile.absolutePath) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        if (selectedTool == AnnotationToolType.PAN) {
            val newScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
            zoomScale = newScale
            panOffset = if (newScale > 1.01f) panOffset + panChange else Offset.Zero
        }
    }

    LaunchedEffect(currentPage, pendingBookmarkRestore) {
        val target = pendingBookmarkRestore
        if (target != null && target.pageIndex == currentPage) {
            if (target.zoomScale > 1.05f) {
                zoomScale = target.zoomScale.coerceIn(1f, 4f)
                panOffset = Offset(target.panX, target.panY)
            }
            pendingBookmarkRestore = null
        }
    }

    LaunchedEffect(pdfFile.absolutePath, reloadVersion) {
        if (enableAnnotations) {
            annotationViewModel.loadForDocument(pdfFile, forceReload = reloadVersion > 0)
        }
        if (enableBookmarks) {
            runCatching { bookmarkRepo.loadBookmarks(pdfFile) }
                .onSuccess { loaded -> bookmarks = loaded }
        }
        runCatching { formDetector.extractAcroFormFieldsForPage(pdfFile, currentPage) }
            .onSuccess { acro ->
                if (acro.isNotEmpty() && detectedFormFields.none { it.pageIndex == currentPage }) {
                    detectedFormFields = (detectedFormFields + acro).sortedWith(
                        compareBy<DetectedFormField> { it.pageIndex }.thenBy { it.boundsNorm.top }
                    )
                }
            }
        runCatching { xfaEngine.inspectXfa(pdfFile) }
            .onSuccess { res ->
                xfaInspection = res
                xfaDraftFields = res.fields
                if (res.hasXfa && res.isDynamicShellOnly && reloadVersion == 0) {
                    showXfaFormMode = true
                }
            }
    }

    LaunchedEffect(controller, currentPage, renderDpi) {
        isLoading = true
        errorMessage = null
        runCatching {
            val total = controller.open()
            pageCount = total
            if (total <= 0) {
                error("PDF document contains no pages.")
            }
            val clamped = currentPage.coerceIn(0, total - 1)
            if (clamped != currentPage) currentPage = clamped
            val (bmp, meta) = controller.renderPage(clamped, renderDpi)
            currentBitmap = bmp
            currentMeta = meta
            onPageChanged(clamped, total)
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to render PDF with PDFBox-Android."
        }
        isLoading = false
    }

    fun saveViewerAnnotations() {
        annotationViewModel.saveToPdf(
            pdfFile = pdfFile,
            onSuccess = {
                reloadVersion++
                onAnnotationsSaved()
                onStatusMessage("Annotations saved into PDF.")
            },
            onError = { msg ->
                onStatusMessage("Failed to save annotations: $msg")
            }
        )
    }

    fun runOcrOnDisplayedPage() {
        if (isRunningOcr || pageCount <= 0) return
        val targetPage = currentPage
        scope.launch {
            isRunningOcr = true
            var ocrBmp: Bitmap? = null
            try {
                ocrBmp = controller.renderPageForOcr(targetPage, dpi = 180f)
                val result = ocrEngine.recognizePage(targetPage, ocrBmp)
                ocrResultsByPage[targetPage] = result
                showOcrBoxes = true
                showOcrSheet = true
                onStatusMessage(
                    "Recognized ${result.blocks.size} text block(s) on page ${targetPage + 1} (${result.durationMs}ms)."
                )
            } catch (e: Exception) {
                onStatusMessage("OCR failed: ${e.message ?: "Unknown error"}")
            } finally {
                ocrBmp?.recycle()
                isRunningOcr = false
            }
        }
    }

    fun detectFormsOnDisplayedPage(openSheetWhenDone: Boolean = true) {
        if (isDetectingForms || pageCount <= 0) return
        val targetPage = currentPage
        scope.launch {
            isDetectingForms = true
            var ocrBmp: Bitmap? = null
            try {
                ocrBmp = controller.renderPageForOcr(targetPage, dpi = 180f)
                val ocrRes = ocrResultsByPage[targetPage] ?: ocrEngine.recognizePage(targetPage, ocrBmp).also {
                    ocrResultsByPage[targetPage] = it
                }
                val pageFields = formDetector.detectFieldsOnPage(
                    pdfFile = pdfFile,
                    pageIndex = targetPage,
                    pageBitmap = ocrBmp,
                    ocrResult = ocrRes
                )
                detectedFormFields = (detectedFormFields.filterNot { it.pageIndex == targetPage } + pageFields)
                    .sortedWith(compareBy<DetectedFormField> { it.pageIndex }.thenBy { it.boundsNorm.top }.thenBy { it.boundsNorm.left })
                showDetectedFormFields = true
                if (openSheetWhenDone) showDetectedFormsSheet = true
                onStatusMessage(
                    if (pageFields.isNotEmpty()) {
                        "Detected ${pageFields.size} form field${if (pageFields.size == 1) "" else "s"} on page ${targetPage + 1} via OCR."
                    } else {
                        "No form fields detected on page ${targetPage + 1}."
                    }
                )
            } catch (e: Exception) {
                onStatusMessage("Form detection failed: ${e.message ?: "Unknown error"}")
            } finally {
                ocrBmp?.recycle()
                isDetectingForms = false
            }
        }
    }

    fun detectFormsAllPages() {
        if (isDetectingForms || pageCount <= 0) return
        scope.launch {
            isDetectingForms = true
            try {
                val allFields = mutableListOf<DetectedFormField>()
                for (pIdx in 0 until pageCount) {
                    var ocrBmp: Bitmap? = null
                    try {
                        ocrBmp = controller.renderPageForOcr(pIdx, dpi = 170f)
                        val ocrRes = ocrResultsByPage[pIdx] ?: ocrEngine.recognizePage(pIdx, ocrBmp).also {
                            ocrResultsByPage[pIdx] = it
                        }
                        allFields += formDetector.detectFieldsOnPage(
                            pdfFile = pdfFile,
                            pageIndex = pIdx,
                            pageBitmap = ocrBmp,
                            ocrResult = ocrRes
                        )
                    } finally {
                        ocrBmp?.recycle()
                    }
                }
                detectedFormFields = allFields.sortedWith(
                    compareBy<DetectedFormField> { it.pageIndex }.thenBy { it.boundsNorm.top }.thenBy { it.boundsNorm.left }
                )
                showDetectedFormFields = true
                onStatusMessage("Detected ${allFields.size} form field${if (allFields.size == 1) "" else "s"} across $pageCount page(s).")
            } catch (e: Exception) {
                onStatusMessage("Document form scan failed: ${e.message ?: "Unknown error"}")
            } finally {
                isDetectingForms = false
            }
        }
    }

    fun saveDetectedFormFields() {
        if (isSavingForms || detectedFormFields.isEmpty()) return
        scope.launch {
            isSavingForms = true
            formDetector.embedDetectedFormFieldsIntoPdf(pdfFile, detectedFormFields, stampVisualValues = true)
                .onSuccess { count ->
                    reloadVersion++
                    onAnnotationsSaved()
                    onStatusMessage("Saved $count interactive AcroForm field${if (count == 1) "" else "s"} into PDF.")
                }
                .onFailure { err ->
                    onStatusMessage("Failed to save form fields: ${err.message}")
                }
            isSavingForms = false
        }
    }

    fun jumpToSearchMatch(index: Int, matchesList: List<com.example.model.OcrSearchMatch>) {
        if (matchesList.isEmpty()) return
        val wrapped = ((index % matchesList.size) + matchesList.size) % matchesList.size
        activeSearchMatchIndex = wrapped
        val match = matchesList[wrapped]
        if (match.pageIndex in 0 until pageCount && match.pageIndex != currentPage) {
            currentPage = match.pageIndex
        }
    }

    fun runOcrSearchAndScanRemaining(jumpToFirstResult: Boolean) {
        if (isRunningOcr || pageCount <= 0) return
        scope.launch {
            isRunningOcr = true
            try {
                val orderedPages = listOf(currentPage) + (0 until pageCount).filter { it != currentPage }
                val missingPages = orderedPages.filter { !ocrResultsByPage.containsKey(it) }
                for ((stepIdx, pageIdx) in missingPages.withIndex()) {
                    ocrSearchScanStatus = "Scanning page ${pageIdx + 1} (${stepIdx + 1}/${missingPages.size}) with ML Kit…"
                    var ocrBmp: Bitmap? = null
                    try {
                        ocrBmp = controller.renderPageForOcr(pageIdx, dpi = 180f)
                        val res = ocrEngine.recognizePage(pageIdx, ocrBmp)
                        ocrResultsByPage[pageIdx] = res
                    } finally {
                        ocrBmp?.recycle()
                    }
                }
                if (jumpToFirstResult && ocrSearchQuery.isNotBlank()) {
                    val found = OcrEngine.searchInOcrResults(ocrSearchQuery, ocrResultsByPage)
                    if (found.isNotEmpty()) {
                        val preferredIdx = found.indexOfFirst { it.pageIndex >= currentPage }
                            .takeIf { it >= 0 } ?: 0
                        jumpToSearchMatch(preferredIdx, found)
                        onStatusMessage("Found ${found.size} OCR match(es) for \"${ocrSearchQuery.trim()}\".")
                    } else {
                        onStatusMessage("No OCR matches found for \"${ocrSearchQuery.trim()}\".")
                    }
                } else if (missingPages.isNotEmpty()) {
                    onStatusMessage("Indexed ${ocrResultsByPage.size} page(s) with ML Kit OCR.")
                }
            } catch (e: Exception) {
                onStatusMessage("OCR search scan failed: ${e.message ?: "Unknown error"}")
            } finally {
                ocrSearchScanStatus = null
                isRunningOcr = false
            }
        }
    }

    val ocrSearchMatches by remember(ocrSearchQuery) {
        derivedStateOf {
            OcrEngine.searchInOcrResults(ocrSearchQuery, ocrResultsByPage)
        }
    }
    val safeActiveMatchIndex = if (ocrSearchMatches.isEmpty()) 0 else {
        activeSearchMatchIndex.coerceIn(0, ocrSearchMatches.lastIndex)
    }
    val activeSearchMatch = ocrSearchMatches.getOrNull(safeActiveMatchIndex)
    val pageSearchMatches = remember(ocrSearchMatches, currentPage) {
        ocrSearchMatches.filter { it.pageIndex == currentPage }
    }

    val currentOcr = ocrResultsByPage[currentPage]
    val pageAnnotations = remember(annotations, currentPage) {
        annotations.filter { it.pageIndex == currentPage }
    }
    val highlightAnnotations = remember(annotations) {
        annotations.filter {
            it.type == AnnotationToolType.HIGHLIGHT || it.type == AnnotationToolType.FREEHAND_HIGHLIGHT
        }
    }
    val currentPageIsBookmarked = remember(bookmarks, currentPage) {
        bookmarks.any { it.pageIndex == currentPage }
    }
    val pageDetectedFormFields = remember(detectedFormFields, currentPage) {
        detectedFormFields.filter { it.pageIndex == currentPage }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Utility Strip: ML Kit OCR + Page Bookmarks
        if (enableOcr || enableBookmarks) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = showGridViewMode,
                            onClick = { showGridViewMode = !showGridViewMode },
                            enabled = pageCount > 0,
                            label = { Text("Grid View") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.GridView,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("pdfbox_grid_view_toggle")
                        )

                        if (enableOcr) {
                            FilledTonalButton(
                                onClick = { runOcrOnDisplayedPage() },
                                enabled = !isRunningOcr && !isLoading && currentBitmap != null,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdfbox_ocr_scan_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DocumentScanner,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (currentOcr == null) "OCR Page ${currentPage + 1}" else "Re-Scan")
                            }

                            IconButton(
                                onClick = { showOcrSearchBar = !showOcrSearchBar },
                                enabled = pageCount > 0,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdfbox_search_toggle_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search text via OCR",
                                    tint = if (showOcrSearchBar || ocrSearchMatches.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            if (currentOcr != null) {
                                FilterChip(
                                    selected = showOcrBoxes,
                                    onClick = { showOcrBoxes = !showOcrBoxes },
                                    label = { Text("Boxes") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (showOcrBoxes) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("pdfbox_ocr_boxes_toggle")
                                )
                                OutlinedButton(
                                    onClick = { showOcrSheet = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pdfbox_ocr_sheet_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Article,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("${currentOcr.blocks.size}")
                                }
                            }

                            FilledTonalButton(
                                onClick = { detectFormsOnDisplayedPage(openSheetWhenDone = true) },
                                enabled = !isDetectingForms && !isRunningOcr && !isLoading && currentBitmap != null,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdfbox_detect_forms_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DynamicForm,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Detect Forms")
                            }

                            if (detectedFormFields.isNotEmpty()) {
                                FilterChip(
                                    selected = showDetectedFormFields,
                                    onClick = { showDetectedFormFields = !showDetectedFormFields },
                                    label = { Text("Form Boxes") },
                                    modifier = Modifier.testTag("pdfbox_form_boxes_toggle")
                                )
                                OutlinedButton(
                                    onClick = { showDetectedFormsSheet = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pdfbox_detected_forms_sheet_btn")
                                ) {
                                    Text("Fields (${detectedFormFields.size})")
                                }
                            }
                        }

                        if (enableBookmarks) {
                            IconButton(
                                onClick = { showAddBookmarkDialog = true },
                                enabled = pageCount > 0,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdfbox_bookmark_add_btn")
                            ) {
                                Icon(
                                    imageVector = if (currentPageIsBookmarked) {
                                        Icons.Filled.Bookmark
                                    } else {
                                        Icons.Outlined.BookmarkAdd
                                    },
                                    contentDescription = "Save bookmark for page ${currentPage + 1}",
                                    tint = if (currentPageIsBookmarked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            OutlinedButton(
                                onClick = { showBookmarksSheet = true },
                                enabled = pageCount > 0,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdfbox_bookmarks_list_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Bookmarks,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(if (bookmarks.isEmpty()) "Bookmarks" else "Bookmarks (${bookmarks.size})")
                            }
                        }

                        FilterChip(
                            selected = showDisplayOptions || readerTheme != ReflowReaderTheme.PAPER || readerContrast != 1.0f,
                            onClick = { showDisplayOptions = !showDisplayOptions },
                            label = { Text("Display") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("pdfbox_display_options_btn")
                        )
                    }

                    if (showDisplayOptions) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    ReaderDisplayOptionsBar(
                        visible = showDisplayOptions,
                        theme = readerTheme,
                        contrast = readerContrast,
                        onSelectTheme = { readerTheme = it },
                        onContrastChange = { readerContrast = it },
                        onReset = {
                            readerTheme = ReflowReaderTheme.PAPER
                            readerContrast = 1.0f
                        }
                    )

                    if (enableOcr && showOcrSearchBar) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PdfOcrSearchBar(
                            query = ocrSearchQuery,
                            matches = ocrSearchMatches,
                            activeMatchIndex = safeActiveMatchIndex,
                            scannedPageCount = ocrResultsByPage.size,
                            totalPageCount = pageCount,
                            isScanning = isRunningOcr,
                            scanStatusText = ocrSearchScanStatus,
                            onQueryChange = { next ->
                                ocrSearchQuery = next
                                activeSearchMatchIndex = 0
                            },
                            onSubmitSearch = {
                                if (ocrResultsByPage.size < pageCount) {
                                    runOcrSearchAndScanRemaining(jumpToFirstResult = true)
                                } else {
                                    val preferredIdx = ocrSearchMatches.indexOfFirst { it.pageIndex >= currentPage }
                                        .takeIf { it >= 0 } ?: 0
                                    jumpToSearchMatch(preferredIdx, ocrSearchMatches)
                                }
                            },
                            onPreviousMatch = {
                                jumpToSearchMatch(safeActiveMatchIndex - 1, ocrSearchMatches)
                            },
                            onNextMatch = {
                                jumpToSearchMatch(safeActiveMatchIndex + 1, ocrSearchMatches)
                            },
                            onSelectMatch = { idx ->
                                jumpToSearchMatch(idx, ocrSearchMatches)
                            },
                            onScanAllPages = {
                                runOcrSearchAndScanRemaining(jumpToFirstResult = ocrSearchQuery.isNotBlank())
                            },
                            onClose = {
                                showOcrSearchBar = false
                            }
                        )
                    }

                    if ((isRunningOcr && !showOcrSearchBar) || isSavingAnnotations || isDetectingForms || isSavingForms || isSavingXfa || isOrganizingPages) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Dynamic / Static XFA Interactive Mode Banner
        val activeXfa = xfaInspection
        if (activeXfa != null && activeXfa.hasXfa) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DynamicForm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = if (activeXfa.isDynamicShellOnly) {
                                    "Dynamic XFA Form (${xfaDraftFields.size} fields)"
                                } else {
                                    "${activeXfa.xfaPresence.label} (${xfaDraftFields.size} fields)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = if (showXfaFormMode) {
                                    "Interactive form view • ${activeXfa.packetStorageMode}"
                                } else if (activeXfa.isDynamicShellOnly) {
                                    "Static fallback page shown — switch to Fill XFA Form"
                                } else {
                                    "Tap Fill XFA Form to edit bound <datasets> fields"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { showXfaFormMode = !showXfaFormMode },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pdfbox_toggle_xfa_mode_btn")
                    ) {
                        Text(if (showXfaFormMode) "PDF Page" else "Fill XFA Form")
                    }
                }
            }
        }

        // Page Grid Organizer Mode OR Interactive XFA Form Mode OR Rendered PDF Viewport
        if (showGridViewMode && pageCount > 0) {
            PdfPageGridView(
                pageCount = pageCount,
                currentPageIndex = currentPage,
                reloadKey = "${pdfFile.absolutePath}_${pdfFile.lastModified()}_$reloadVersion",
                isSaving = isOrganizingPages,
                loadThumbnail = { pageIdx ->
                    runCatching { controller.renderThumbnail(pageIdx, dpi = 56f) }.getOrNull()
                },
                onOpenPage = { pageIdx ->
                    currentPage = pageIdx.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                    showGridViewMode = false
                },
                onApplyChanges = { entries, focusPageIdx ->
                    if (!isOrganizingPages) {
                        scope.launch {
                            isOrganizingPages = true
                            pdfDocEngine.applyPageOrganization(pdfFile, entries)
                                .onSuccess { newCount ->
                                    ocrResultsByPage.clear()
                                    detectedFormFields = emptyList()
                                    pageCount = newCount
                                    currentPage = focusPageIdx.coerceIn(0, (newCount - 1).coerceAtLeast(0))
                                    reloadVersion++
                                    showGridViewMode = false
                                    onAnnotationsSaved()
                                    onStatusMessage("Saved page layout ($newCount page${if (newCount == 1) "" else "s"}).")
                                }
                                .onFailure { err ->
                                    onStatusMessage("Failed to update pages: ${err.message ?: "Unknown error"}")
                                }
                            isOrganizingPages = false
                        }
                    }
                },
                onCloseGrid = { showGridViewMode = false },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else if (showXfaFormMode && activeXfa != null && activeXfa.hasXfa) {
            XfaInteractiveFormView(
                inspection = activeXfa,
                fields = xfaDraftFields,
                onFieldsChange = { xfaDraftFields = it },
                onSaveXfa = { updatedFields ->
                    if (!isSavingXfa) {
                        scope.launch {
                            isSavingXfa = true
                            xfaEngine.applyFieldEdits(pdfFile, updatedFields)
                                .onSuccess {
                                    reloadVersion++
                                    onAnnotationsSaved()
                                    onStatusMessage("XFA <datasets> saved into PDF.")
                                }
                                .onFailure { err ->
                                    onStatusMessage("Failed to save XFA data: ${err.message}")
                                }
                            isSavingXfa = false
                        }
                    }
                },
                onFlattenToStandardPdf = onFlattenXfaToStandardPdf?.let { cb ->
                    { updatedFields -> cb(activeXfa, updatedFields) }
                },
                isSaving = isSavingXfa,
                showHeaderActions = true,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            when {
                errorMessage != null -> {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Failed to Render PDF",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                currentBitmap != null -> {
                    val bmp = currentBitmap!!
                    val aspectRatio = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                            .then(
                                if (selectedTool == AnnotationToolType.PAN) {
                                    Modifier.transformable(state = transformState)
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val containerRatio = maxWidth / maxHeight
                        val pageMod = if (aspectRatio > containerRatio) {
                            Modifier.fillMaxWidth().aspectRatio(aspectRatio)
                        } else {
                            Modifier.fillMaxSize().aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                        }

                        BoxWithConstraints(
                            modifier = pageMod
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                                .pointerInput(selectedTool, currentPage, currentOcr) {
                                    when (selectedTool) {
                                        AnnotationToolType.PAN -> {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    if (zoomScale > 1.05f) {
                                                        zoomScale = 1f
                                                        panOffset = Offset.Zero
                                                    } else {
                                                        zoomScale = 2f
                                                    }
                                                }
                                            )
                                        }
                                        AnnotationToolType.NOTE, AnnotationToolType.FREETEXT -> {
                                            detectTapGestures { offset ->
                                                val norm = NormalizedPoint(
                                                    x = (offset.x / size.width.toFloat()).coerceIn(0.02f, 0.90f),
                                                    y = (offset.y / size.height.toFloat()).coerceIn(0.02f, 0.90f)
                                                )
                                                dialogCommentText = ""
                                                annotationViewModel.requestNotePlacement(selectedTool, norm)
                                            }
                                        }
                                        AnnotationToolType.HIGHLIGHT, AnnotationToolType.STRIKETHROUGH -> {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val startPos = down.position
                                                val touchSlop = viewConfiguration.touchSlop
                                                var isDragging = false
                                                var lastPos = startPos

                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!change.pressed) {
                                                        if (isDragging) {
                                                            annotationViewModel.commitRectDrag(currentPage, currentOcr)
                                                        } else {
                                                            val tapNormX = (lastPos.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                            val tapNormY = (lastPos.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                            val hitBlock = currentOcr?.blocks?.firstOrNull { block ->
                                                                tapNormX in (block.boundsNorm.left - 0.015f)..(block.boundsNorm.right + 0.015f) &&
                                                                    tapNormY in (block.boundsNorm.top - 0.015f)..(block.boundsNorm.bottom + 0.015f)
                                                            }
                                                            if (hitBlock != null) {
                                                                if (selectedTool == AnnotationToolType.STRIKETHROUGH) {
                                                                    annotationViewModel.addStrikeThroughFromOcr(
                                                                        pageIndex = currentPage,
                                                                        bounds = hitBlock.boundsNorm,
                                                                        text = hitBlock.text
                                                                    )
                                                                } else {
                                                                    annotationViewModel.addBlockHighlightFromOcr(
                                                                        pageIndex = currentPage,
                                                                        bounds = hitBlock.boundsNorm,
                                                                        text = hitBlock.text
                                                                    )
                                                                }
                                                            }
                                                            annotationViewModel.cancelActiveGesture()
                                                        }
                                                        break
                                                    } else {
                                                        lastPos = change.position
                                                        if (!isDragging && (change.position - startPos).getDistance() >= touchSlop) {
                                                            isDragging = true
                                                            annotationViewModel.beginRectDrag(
                                                                NormalizedPoint(
                                                                    (startPos.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                                    (startPos.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                                )
                                                            )
                                                        }
                                                        if (isDragging) {
                                                            change.consume()
                                                            annotationViewModel.updateRectDrag(
                                                                NormalizedPoint(
                                                                    (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                                    (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        AnnotationToolType.FREEHAND_HIGHLIGHT, AnnotationToolType.INK -> {
                                            detectDragGestures(
                                                onDragStart = { start ->
                                                    annotationViewModel.beginStroke(
                                                        NormalizedPoint(
                                                            (start.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                            (start.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                        )
                                                    )
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    annotationViewModel.appendStrokePoint(
                                                        NormalizedPoint(
                                                            (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                            (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                        )
                                                    )
                                                },
                                                onDragEnd = {
                                                    annotationViewModel.commitStroke(currentPage, currentOcr)
                                                },
                                                onDragCancel = {
                                                    annotationViewModel.cancelActiveGesture()
                                                }
                                            )
                                        }
                                        else -> Unit
                                    }
                                }
                        ) {
                            val pageWpx = with(LocalDensity.current) { maxWidth.toPx() }
                            val pageHpx = with(LocalDensity.current) { maxHeight.toPx() }

                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "PDFBox rendered page ${currentPage + 1} of $pageCount",
                                contentScale = ContentScale.Fit,
                                colorFilter = readerColorFilter,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(readerTheme.bgArgb))
                                    .testTag("pdfbox_page_image")
                            )

                            // ViewModel-driven Canvas Overlay (Smooth Drawing, Highlights, OCR, Search, Forms)
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawPageAnnotations(
                                    pageAnnotations = pageAnnotations,
                                    selectedTool = selectedTool,
                                    selectedColorArgb = selectedColorArgb,
                                    drawStrokeWidthPt = drawStrokeWidthPt,
                                    highlightWidthPt = highlightWidthPt,
                                    activeStroke = annState.activeStroke,
                                    dragStartNorm = annState.dragStartNorm,
                                    dragCurrentNorm = annState.dragCurrentNorm,
                                    focusedHighlightId = focusedHighlightId
                                )

                                if (showOcrBoxes && currentOcr != null) {
                                    for (block in currentOcr.blocks) {
                                        val l = block.boundsNorm.left * size.width
                                        val t = block.boundsNorm.top * size.height
                                        val w = block.boundsNorm.width * size.width
                                        val h = block.boundsNorm.height * size.height
                                        drawRect(
                                            color = Color(0x262E6F5E),
                                            topLeft = Offset(l, t),
                                            size = Size(w, h)
                                        )
                                        drawRect(
                                            color = Color(0xFF2E6F5E),
                                            topLeft = Offset(l, t),
                                            size = Size(w, h),
                                            style = Stroke(width = 2f)
                                        )
                                    }
                                }

                                // Highlight OCR search results directly on the scanned page
                                for (match in pageSearchMatches) {
                                    val isFocused = activeSearchMatch?.matchIndex == match.matchIndex
                                    val fillColor = if (isFocused) Color(0x88FF6D00) else Color(0x66FFD600)
                                    val strokeColor = if (isFocused) Color(0xFFD95D39) else Color(0xFFE6A100)
                                    val strokeW = if (isFocused) 4f else 2.2f
                                    for (rect in match.highlightRects) {
                                        val l = (rect.left * size.width - 3f).coerceAtLeast(0f)
                                        val t = (rect.top * size.height - 2f).coerceAtLeast(0f)
                                        val w = (rect.width * size.width + 6f).coerceAtLeast(8f)
                                        val h = (rect.height * size.height + 4f).coerceAtLeast(8f)
                                        drawRect(
                                            color = fillColor,
                                            topLeft = Offset(l, t),
                                            size = Size(w, h)
                                        )
                                        drawRect(
                                            color = strokeColor,
                                            topLeft = Offset(l, t),
                                            size = Size(w, h),
                                            style = Stroke(width = strokeW)
                                        )
                                    }
                                }

                                // Detected Form Fields bounding boxes
                                if (showDetectedFormFields) {
                                    for (field in pageDetectedFormFields) {
                                        val accent = detectedFieldAccentColor(field.kind)
                                        val isFocused = focusedFormFieldId == field.id
                                        val l = field.boundsNorm.left * size.width
                                        val t = field.boundsNorm.top * size.height
                                        val w = (field.boundsNorm.width * size.width).coerceAtLeast(14f)
                                        val h = (field.boundsNorm.height * size.height).coerceAtLeast(14f)
                                        drawRect(
                                            color = accent.copy(alpha = if (isFocused) 0.24f else 0.14f),
                                            topLeft = Offset(l, t),
                                            size = Size(w, h)
                                        )
                                        drawRect(
                                            color = if (isFocused) Color(0xFFD95D39) else accent,
                                            topLeft = Offset(l, t),
                                            size = Size(w, h),
                                            style = Stroke(width = if (isFocused) 3.4f else 2f)
                                        )
                                    }
                                }
                            }

                            // Interactive Draggable Sticky Notes & Text Callouts
                            StickyNotesOverlayLayer(
                                pageAnnotations = pageAnnotations,
                                pageWidthPx = pageWpx,
                                pageHeightPx = pageHpx,
                                allowDragReposition = selectedTool == AnnotationToolType.PAN,
                                tagPrefix = "viewer",
                                onTapAnnotation = { ann ->
                                    dialogCommentText = ann.textContent
                                    annotationViewModel.openAnnotationEditor(ann.id)
                                },
                                onMoveStickyNote = { id, newLeft, newTop ->
                                    annotationViewModel.moveStickyNote(id, newLeft, newTop)
                                }
                            )

                            // Interactive Detected Form Field tap targets in PAN mode
                            if (showDetectedFormFields && selectedTool == AnnotationToolType.PAN) {
                                val density = LocalDensity.current
                                pageDetectedFormFields.forEach { field ->
                                    val accent = detectedFieldAccentColor(field.kind)
                                    val xPx = (field.boundsNorm.left * pageWpx).roundToInt()
                                    val yPx = (field.boundsNorm.top * pageHpx).roundToInt()
                                    val wDp = with(density) { (field.boundsNorm.width * pageWpx).coerceAtLeast(28f).toDp() }
                                    val hDp = with(density) { (field.boundsNorm.height * pageHpx).coerceAtLeast(24f).toDp() }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .offset { IntOffset(xPx, yPx) }
                                            .size(width = wDp, height = hDp)
                                            .clickable {
                                                focusedFormFieldId = field.id
                                                editingDetectedField = field
                                            }
                                            .testTag("viewer_form_field_${field.id}"),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        val previewText = when {
                                            field.kind == DetectedFieldKind.CHECKBOX -> if (field.isChecked) "✓" else ""
                                            field.value.isNotBlank() -> field.value
                                            else -> field.label
                                        }
                                        if (previewText.isNotEmpty()) {
                                            Text(
                                                text = previewText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (field.value.isNotBlank() || field.isChecked) {
                                                    accent
                                                } else {
                                                    accent.copy(alpha = 0.78f)
                                                },
                                                fontWeight = if (field.value.isNotBlank() || field.isChecked) {
                                                    FontWeight.SemiBold
                                                } else {
                                                    FontWeight.Normal
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Rendering via PDFBox...",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Floating PDFBox geometry + zoom badge
            currentMeta?.let { meta ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${meta.widthPt.toInt()}×${meta.heightPt.toInt()} pt • ${String.format(Locale.US, "%.1fx", zoomScale)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface
                        )
                        if (zoomScale > 1.05f) {
                            Icon(
                                imageVector = Icons.Outlined.ZoomOutMap,
                                contentDescription = "Reset zoom",
                                tint = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    }
                            )
                        }
                    }
                }
            }

            // Expandable Floating Action Menu for Highlighter, Strike-Through, and Text Comment gestures
            if (enableAnnotations && pageCount > 0) {
                FloatingAnnotationMenu(
                    selectedTool = selectedTool,
                    onSelectTool = { tool -> annotationViewModel.toggleTool(tool) },
                    tagPrefix = "viewer",
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                )
            }
        }

        // Persistent Annotation Toolbar (Drawing, Highlighting & Text Boxes with Toggle State)
        if (enableAnnotations && !showGridViewMode && !(showXfaFormMode && activeXfa?.hasXfa == true)) {
            PdfBoxAnnotationToolbar(
                selectedTool = selectedTool,
                selectedColorArgb = selectedColorArgb,
                drawStrokeWidthPt = drawStrokeWidthPt,
                highlightWidthPt = highlightWidthPt,
                textBoxFontSizePt = annState.textBoxFontSizePt,
                highlightCount = highlightAnnotations.size,
                pageAnnotationCount = pageAnnotations.size,
                canUndo = annState.canUndo,
                canRedo = annState.canRedo,
                hasUnsavedChanges = hasUnsavedAnnotations,
                onSelectTool = { annotationViewModel.toggleTool(it) },
                onSelectColor = { annotationViewModel.selectColor(it) },
                onSelectDrawStrokeWidth = { annotationViewModel.setDrawStrokeWidth(it) },
                onSelectHighlightWidth = { annotationViewModel.setHighlightWidth(it) },
                onSelectTextBoxFontSize = { annotationViewModel.setTextBoxFontSize(it) },
                onOpenHighlightMetadata = { showHighlightMetadataSheet = true },
                onClearPageAnnotations = {
                    annotationViewModel.clearPageAnnotations(currentPage)
                    onStatusMessage("Cleared annotations on page ${currentPage + 1}. Tap Undo to restore.")
                },
                onUndo = { annotationViewModel.undo() },
                onRedo = { annotationViewModel.redo() },
                onSaveAnnotations = { saveViewerAnnotations() }
            )
        }

        // Page Navigation Bar + Bottom Thumbnails Drawer Handle
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (pageCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .pointerInput(pageCount) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount < -12f) {
                                        showThumbnailsDrawer = true
                                    }
                                }
                            }
                            .clickable { showThumbnailsDrawer = true }
                            .padding(vertical = 4.dp)
                            .testTag("pdfbox_thumbnails_drawer_handle"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(32.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowUp,
                            contentDescription = "Open page thumbnails drawer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "All page thumbnails ($pageCount)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (pageCount > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(pageCount) { idx ->
                            val selected = idx == currentPage
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { currentPage = idx }
                                    .testTag("pdfbox_page_pill_${idx + 1}")
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { currentPage = 0 },
                            enabled = currentPage > 0,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pdfbox_first_page_btn")
                        ) {
                            Icon(Icons.Outlined.FirstPage, contentDescription = "First page")
                        }
                        IconButton(
                            onClick = { if (currentPage > 0) currentPage-- },
                            enabled = currentPage > 0,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pdfbox_prev_page_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.NavigateBefore, contentDescription = "Previous page")
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(enabled = pageCount > 1) {
                                    jumpInput = "${currentPage + 1}"
                                    showJumpDialog = true
                                }
                                .testTag("pdfbox_page_indicator")
                        ) {
                            Text(
                                text = if (pageCount > 0) "Page ${currentPage + 1} of $pageCount" else "Loading...",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }

                        IconButton(
                            onClick = { showGridViewMode = !showGridViewMode },
                            enabled = pageCount > 0,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pdfbox_thumbnails_drawer_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = if (showGridViewMode) "Exit page grid view" else "Open page grid view",
                                tint = if (showGridViewMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { if (currentPage < pageCount - 1) currentPage++ },
                            enabled = currentPage < pageCount - 1,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pdfbox_next_page_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.NavigateNext, contentDescription = "Next page")
                        }
                        IconButton(
                            onClick = { if (pageCount > 0) currentPage = pageCount - 1 },
                            enabled = currentPage < pageCount - 1,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pdfbox_last_page_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.LastPage, contentDescription = "Last page")
                        }
                    }
                }
            }
        }
    }

    annState.pendingNotePlacement?.let { (tool, _) ->
        ViewerCommentDialog(
            title = if (tool == AnnotationToolType.NOTE) "Add Sticky Note" else "Add Text Box",
            initialText = "",
            confirmLabel = "Place",
            showDelete = false,
            isStickyNote = tool == AnnotationToolType.NOTE,
            initialColorArgb = if (tool == AnnotationToolType.NOTE) selectedColorArgb else AnnotationPalette.INK_PRUSSIAN,
            textValue = dialogCommentText,
            onTextChange = { dialogCommentText = it },
            onDismiss = { annotationViewModel.dismissNotePlacement() },
            onConfirm = { txt, chosenColor ->
                annotationViewModel.confirmNotePlacement(
                    pageIndex = currentPage,
                    text = txt,
                    colorArgb = if (tool == AnnotationToolType.NOTE) chosenColor else selectedColorArgb
                )
            }
        )
    }

    annState.editingAnnotation?.let { ann ->
        ViewerCommentDialog(
            title = "${ann.type.label} (${ann.author})",
            initialText = ann.textContent,
            confirmLabel = "Update",
            showDelete = true,
            isStickyNote = ann.type == AnnotationToolType.NOTE,
            initialColorArgb = ann.colorArgb,
            textValue = dialogCommentText,
            onTextChange = { dialogCommentText = it },
            onDismiss = { annotationViewModel.dismissAnnotationEditor() },
            onConfirm = { txt, chosenColor ->
                annotationViewModel.updateAnnotation(
                    id = ann.id,
                    newText = txt,
                    newColorArgb = if (ann.type == AnnotationToolType.NOTE) chosenColor else null
                )
            },
            onDelete = {
                annotationViewModel.deleteAnnotation(ann.id)
            }
        )
    }

    if (showOcrSheet && currentOcr != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showOcrSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Page ${currentPage + 1} OCR Text",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${currentOcr.blocks.size} blocks • ${currentOcr.durationMs}ms (ML Kit On-Device)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(currentOcr.fullText))
                                onStatusMessage("Copied page ${currentPage + 1} OCR text to clipboard.")
                            },
                            modifier = Modifier.testTag("pdfbox_ocr_copy_btn")
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        if (onExportOcrText != null) {
                            OutlinedButton(
                                onClick = {
                                    val base = pdfFile.nameWithoutExtension
                                    onExportOcrText("${base}_p${currentPage + 1}_ocr.txt", currentOcr.fullText)
                                },
                                modifier = Modifier.testTag("pdfbox_ocr_export_btn")
                            ) {
                                Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(".txt")
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = currentOcr.fullText.ifBlank { "(No recognizable text found on this page)" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    itemsIndexed(currentOcr.blocks) { idx, block ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "Block #${idx + 1} • (${(block.boundsNorm.left * 100).toInt()}%, ${(block.boundsNorm.top * 100).toInt()}%)",
                                    fontFamily = StudioMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                SelectionContainer {
                                    Text(block.text, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showThumbnailsDrawer && pageCount > 0) {
        val annotationCountsByPage = remember(annotations) {
            annotations.groupingBy { it.pageIndex }.eachCount()
        }
        PdfPageThumbnailsBottomDrawer(
            controller = controller,
            pageCount = pageCount,
            currentPage = currentPage,
            reloadVersion = reloadVersion,
            annotationCountsByPage = annotationCountsByPage,
            onSelectPage = { selectedIdx ->
                currentPage = selectedIdx.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            },
            onOpenJumpDialog = {
                jumpInput = "${currentPage + 1}"
                showJumpDialog = true
            },
            onOpenExtractPages = onOpenExtractPages,
            onDismiss = { showThumbnailsDrawer = false }
        )
    }

    if (showJumpDialog) {
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Go to Page") },
            text = {
                OutlinedTextField(
                    value = jumpInput,
                    onValueChange = { txt -> jumpInput = txt.filter { it.isDigit() } },
                    label = { Text("Page number (1 - $pageCount)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pdfbox_jump_page_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = jumpInput.toIntOrNull()
                        if (target != null && pageCount > 0) {
                            currentPage = (target - 1).coerceIn(0, pageCount - 1)
                        }
                        showJumpDialog = false
                    },
                    modifier = Modifier.testTag("pdfbox_jump_confirm_btn")
                ) {
                    Text("Go")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBookmarksSheet) {
        PdfBookmarksBottomSheet(
            bookmarks = bookmarks,
            currentPage = currentPage,
            pageCount = pageCount,
            onSelectBookmark = { bm ->
                val targetIdx = bm.pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                pendingBookmarkRestore = bm.copy(pageIndex = targetIdx)
                if (targetIdx == currentPage && bm.zoomScale > 1.05f) {
                    zoomScale = bm.zoomScale.coerceIn(1f, 4f)
                    panOffset = Offset(bm.panX, bm.panY)
                    pendingBookmarkRestore = null
                } else {
                    currentPage = targetIdx
                }
            },
            onRequestAddCurrentPage = {
                showBookmarksSheet = false
                showAddBookmarkDialog = true
            },
            onRequestRenameBookmark = { bm ->
                renamingBookmark = bm
            },
            onDeleteBookmark = { bm ->
                scope.launch {
                    bookmarks = bookmarkRepo.deleteBookmark(pdfFile, bm.id)
                    onStatusMessage("Removed bookmark \"${bm.customName}\".")
                }
            },
            onDismiss = { showBookmarksSheet = false }
        )
    }

    if (showAddBookmarkDialog) {
        BookmarkNameDialog(
            title = "Save Bookmark",
            pageIndex = currentPage,
            zoomScale = zoomScale,
            initialName = "Page ${currentPage + 1} Bookmark",
            confirmLabel = "Save",
            onDismiss = { showAddBookmarkDialog = false },
            onConfirm = { name ->
                val pageToSave = currentPage
                val zoomToSave = zoomScale
                val panXToSave = panOffset.x
                val panYToSave = panOffset.y
                showAddBookmarkDialog = false
                scope.launch {
                    bookmarks = bookmarkRepo.addBookmark(
                        pdfFile = pdfFile,
                        pageIndex = pageToSave,
                        customName = name,
                        zoomScale = zoomToSave,
                        panX = panXToSave,
                        panY = panYToSave
                    )
                    onStatusMessage("Saved bookmark \"$name\" on page ${pageToSave + 1}.")
                }
            }
        )
    }

    renamingBookmark?.let { bm ->
        BookmarkNameDialog(
            title = "Rename Bookmark",
            pageIndex = bm.pageIndex,
            zoomScale = bm.zoomScale,
            initialName = bm.customName,
            confirmLabel = "Update",
            onDismiss = { renamingBookmark = null },
            onConfirm = { updatedName ->
                renamingBookmark = null
                scope.launch {
                    bookmarks = bookmarkRepo.renameBookmark(pdfFile, bm.id, updatedName)
                    onStatusMessage("Renamed bookmark to \"$updatedName\".")
                }
            }
        )
    }

    if (showHighlightMetadataSheet) {
        val dimsMap = remember(currentMeta, currentPage) {
            currentMeta?.let { mapOf(currentPage to (it.widthPt to it.heightPt)) } ?: emptyMap()
        }
        PdfHighlightMetadataSheet(
            highlights = highlightAnnotations,
            savedMetadataById = savedHighlightMetadataById,
            currentPage = currentPage,
            hasUnsavedChanges = hasUnsavedAnnotations,
            pageDimensionsPtByIndex = dimsMap,
            onSelectHighlight = { item ->
                annotationViewModel.setFocusedHighlight(item.id)
                currentPage = item.pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            },
            onUpdateHighlightNote = { id, note ->
                annotationViewModel.updateAnnotation(id = id, newText = note)
            },
            onDeleteHighlight = { item ->
                annotationViewModel.deleteAnnotation(item.id)
            },
            onSaveToPdfMetadata = {
                saveViewerAnnotations()
            },
            onDismiss = { showHighlightMetadataSheet = false }
        )
    }

    if (showDetectedFormsSheet) {
        PdfDetectedFormsSheet(
            fields = detectedFormFields,
            currentPage = currentPage,
            pageCount = pageCount,
            isDetecting = isDetectingForms,
            isSaving = isSavingForms,
            onScanCurrentPage = { detectFormsOnDisplayedPage(openSheetWhenDone = false) },
            onScanAllPages = { detectFormsAllPages() },
            onLocateField = { field ->
                focusedFormFieldId = field.id
                showDetectedFormFields = true
                currentPage = field.pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            },
            onUpdateField = { fieldId, newValue, isChecked ->
                detectedFormFields = detectedFormFields.map { f ->
                    if (f.id == fieldId) {
                        f.copy(value = newValue, isChecked = isChecked ?: f.isChecked)
                    } else f
                }
            },
            onDeleteField = { field ->
                if (focusedFormFieldId == field.id) focusedFormFieldId = null
                detectedFormFields = detectedFormFields.filterNot { it.id == field.id }
            },
            onSaveToPdf = { saveDetectedFormFields() },
            onDismiss = { showDetectedFormsSheet = false }
        )
    }

    editingDetectedField?.let { field ->
        DetectedFieldQuickFillDialog(
            field = field,
            onDismiss = { editingDetectedField = null },
            onApply = { newLabel, newValue, isChecked ->
                detectedFormFields = detectedFormFields.map { f ->
                    if (f.id == field.id) {
                        f.copy(label = newLabel, value = newValue, isChecked = isChecked)
                    } else f
                }
                editingDetectedField = null
            },
            onDelete = {
                if (focusedFormFieldId == field.id) focusedFormFieldId = null
                detectedFormFields = detectedFormFields.filterNot { it.id == field.id }
                editingDetectedField = null
            }
        )
    }
}
