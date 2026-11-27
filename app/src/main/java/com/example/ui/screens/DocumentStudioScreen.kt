package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AnnotationToolType
import com.example.model.ExtractedAttachmentResource
import com.example.model.ExtractedFontResource
import com.example.model.ExtractedImageResource
import com.example.model.PdfBookmarkItem
import com.example.model.StudioTab
import com.example.model.WorkspaceDocument
import com.example.ui.components.BookmarkNameDialog
import com.example.ui.components.ExtractPagesDialog
import com.example.ui.components.PdfBookmarksBottomSheet
import com.example.ui.components.PdfDetectedFormsSheet
import com.example.ui.components.PdfHighlightMetadataSheet
import com.example.viewmodel.ResourceUiState
import com.example.viewmodel.StudioViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentStudioScreen(
    doc: WorkspaceDocument,
    viewModel: StudioViewModel,
    snackbarHostState: SnackbarHostState,
    onBackToLibrary: () -> Unit,
    onExportActivePdf: (String) -> Unit,
    onShareActivePdf: (WorkspaceDocument) -> Unit,
    onMergePdfRequest: () -> Unit,
    onExportReflowPdf: (String) -> Unit,
    onExportReflowTxt: (String) -> Unit = {},
    onExportReflowEpub: (String) -> Unit = {},
    onExportFontRequest: (ExtractedFontResource) -> Unit,
    onExportImageRequest: (ExtractedImageResource) -> Unit,
    onExportAttachmentRequest: (ExtractedAttachmentResource) -> Unit = {},
    onShareFile: (String, String) -> Unit,
    onExportOcrTxt: (String, String) -> Unit,
    onOpenPdfBoxViewer: () -> Unit,
    onOpenNUpComposer: () -> Unit = {},
    onPrintActivePdf: (WorkspaceDocument) -> Unit = {},
    onExtractPagesToDevice: (sourceFile: File, pageIndices: List<Int>, suggestedFileName: String) -> Unit,
    onCompressActivePdf: (WorkspaceDocument) -> Unit = {},
    onSecurityActivePdf: (WorkspaceDocument) -> Unit = {},
    onOpenRegionOcr: () -> Unit = {},
    onOpenBatchOcr: () -> Unit = {},
    onOpenSignPdf: () -> Unit = {}
) {
    BackHandler { onBackToLibrary() }

    val requestedStudioTab by viewModel.requestedStudioTab.collectAsStateWithLifecycle()
    val favoriteDocIds by viewModel.favoriteDocIds.collectAsStateWithLifecycle()
    val isFavorite = favoriteDocIds.contains(doc.id)

    var activeTab by rememberSaveable { mutableStateOf(requestedStudioTab) }
    LaunchedEffect(requestedStudioTab) {
        activeTab = requestedStudioTab
    }
    var showOverflowMenu by remember(doc.id) { mutableStateOf(false) }
    var showExtractDialog by remember(doc.id) { mutableStateOf(false) }
    var showBookmarksSheet by remember(doc.id) { mutableStateOf(false) }
    var showAddBookmarkDialog by remember(doc.id) { mutableStateOf(false) }
    var renamingBookmark by remember(doc.id) { mutableStateOf<PdfBookmarkItem?>(null) }
    var showHighlightMetadataSheet by remember(doc.id) { mutableStateOf(false) }
    var focusedHighlightId by remember(doc.id) { mutableStateOf<String?>(null) }
    var showDetectedFormsSheet by remember(doc.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val pageInfos by viewModel.pageInfos.collectAsStateWithLifecycle()
    val currentPageIndex by viewModel.currentPageIndex.collectAsStateWithLifecycle()
    val renderedBitmap by viewModel.renderedPageBitmap.collectAsStateWithLifecycle()
    val thumbnails by viewModel.pageThumbnails.collectAsStateWithLifecycle()
    val annotations by viewModel.annotations.collectAsStateWithLifecycle()
    val highlightMetadata by viewModel.highlightMetadata.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val selectedTool by viewModel.selectedTool.collectAsStateWithLifecycle()
    val selectedColorArgb by viewModel.selectedColorArgb.collectAsStateWithLifecycle()
    val strokeWidthPt by viewModel.strokeWidthPt.collectAsStateWithLifecycle()
    val highlightWidthPt by viewModel.highlightWidthPt.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
    val hasUnsavedAnnotations by viewModel.hasUnsavedAnnotations.collectAsStateWithLifecycle()
    val showOcrOverlay by viewModel.showOcrOverlayOnCanvas.collectAsStateWithLifecycle()

    val xfaState by viewModel.xfaState.collectAsStateWithLifecycle()
    var autoSwitchedXfaForDoc by remember(doc.id) { mutableStateOf(false) }
    LaunchedEffect(doc.id, xfaState) {
        val ready = (xfaState as? ResourceUiState.Ready)?.data
        if (!autoSwitchedXfaForDoc && ready != null && ready.hasXfa && ready.isDynamicShellOnly) {
            activeTab = StudioTab.XFA
            autoSwitchedXfaForDoc = true
        }
    }
    val resourcesState by viewModel.resourcesState.collectAsStateWithLifecycle()
    val ocrResults by viewModel.ocrResults.collectAsStateWithLifecycle()
    val ocrSearchQuery by viewModel.ocrSearchQuery.collectAsStateWithLifecycle()
    val ocrSearchMatches by viewModel.ocrSearchMatches.collectAsStateWithLifecycle()
    val activeSearchMatchIndex by viewModel.activeSearchMatchIndex.collectAsStateWithLifecycle()
    val isRunningOcr by viewModel.isRunningOcr.collectAsStateWithLifecycle()
    val detectedFormFields by viewModel.detectedFormFields.collectAsStateWithLifecycle()
    val showDetectedFields by viewModel.showDetectedFieldsOnCanvas.collectAsStateWithLifecycle()
    val isDetectingForms by viewModel.isDetectingForms.collectAsStateWithLifecycle()
    val focusedFormFieldId by viewModel.focusedFormFieldId.collectAsStateWithLifecycle()
    val reflowSettings by viewModel.reflowSettings.collectAsStateWithLifecycle()
    val reflowOutputs by viewModel.reflowOutputs.collectAsStateWithLifecycle()
    val reflowProgress by viewModel.reflowProgress.collectAsStateWithLifecycle()
    val reflowLivePreview by viewModel.reflowLivePreview.collectAsStateWithLifecycle()
    val isUpdatingReflowPreview by viewModel.isUpdatingReflowPreview.collectAsStateWithLifecycle()
    val reflowLivePreviewEnabled by viewModel.reflowLivePreviewEnabled.collectAsStateWithLifecycle()
    val hasReflowSettingsChanged by viewModel.hasReflowSettingsChangedSinceRun.collectAsStateWithLifecycle()
    val reflowBook by viewModel.reflowBook.collectAsStateWithLifecycle()
    val isExtractingReflowBook by viewModel.isExtractingReflowBook.collectAsStateWithLifecycle()
    val reflowBookProgress by viewModel.reflowBookProgress.collectAsStateWithLifecycle()
    val reflowReaderPrefs by viewModel.reflowReaderPrefs.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val tabIcons = mapOf(
        StudioTab.EDITOR to Icons.Outlined.Draw,
        StudioTab.XFA to Icons.Outlined.DynamicForm,
        StudioTab.REFLOW to Icons.Outlined.AutoFixHigh,
        StudioTab.RESOURCES to Icons.Outlined.FontDownload,
        StudioTab.OCR to Icons.Outlined.DocumentScanner
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBackToLibrary,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("back_to_library_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to library")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = doc.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pageInfos.size.coerceAtLeast(doc.pageCount)} pg • ${doc.xfaPresence.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        if (activeTab == StudioTab.EDITOR) {
                            IconButton(
                                onClick = { viewModel.undoAnnotation() },
                                enabled = canUndo,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("undo_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo annotation")
                            }
                            IconButton(
                                onClick = { viewModel.redoAnnotation() },
                                enabled = canRedo,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("redo_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo annotation")
                            }
                        }
                        IconButton(
                            onClick = { viewModel.toggleFavorite(doc, pinnedPageIndex = currentPageIndex) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("studio_favorite_btn")
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                                tint = if (isFavorite) Color(0xFFD98E04) else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = onOpenPdfBoxViewer,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("studio_pdfbox_viewer_btn")
                        ) {
                            Icon(Icons.Outlined.MenuBook, contentDescription = "Open PDF Reader")
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("studio_more_menu_btn")
                            ) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More document actions")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Sign PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.Draw, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenSignPdf()
                                    },
                                    modifier = Modifier.testTag("studio_sign_pdf_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Print PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.Print, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onPrintActivePdf(doc)
                                    },
                                    modifier = Modifier.testTag("studio_print_pdf_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("N-Up & Repeat Photo") },
                                    leadingIcon = { Icon(Icons.Outlined.GridOn, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenNUpComposer()
                                    },
                                    modifier = Modifier.testTag("studio_nup_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Compress PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.Compress, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onCompressActivePdf(doc)
                                    },
                                    modifier = Modifier.testTag("studio_compress_pdf_btn")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(if (doc.isPasswordProtected) "Password & Security" else "Set Open Password")
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (doc.isPasswordProtected) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onSecurityActivePdf(doc)
                                    },
                                    modifier = Modifier.testTag("studio_security_pdf_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Share PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onShareActivePdf(doc)
                                    },
                                    modifier = Modifier.testTag("share_pdf_btn")
                                )
                                DropdownMenuItem(
                                    text = { Text("Export PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onExportActivePdf(doc.displayName)
                                    },
                                    modifier = Modifier.testTag("export_pdf_btn")
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        StudioTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    viewModel.setRequestedStudioTab(tab)
                                },
                                icon = {
                                    Icon(
                                        imageVector = tabIcons.getValue(tab),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        StudioTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    viewModel.setRequestedStudioTab(tab)
                                },
                                icon = {
                                    Icon(
                                        imageVector = tabIcons.getValue(tab),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (activeTab) {
                            StudioTab.EDITOR -> PdfEditorTab(
                                renderedBitmap = renderedBitmap,
                                pageInfos = pageInfos,
                                currentPageIndex = currentPageIndex,
                                thumbnails = thumbnails,
                                annotations = annotations,
                                selectedTool = selectedTool,
                                selectedColorArgb = selectedColorArgb,
                                strokeWidthPt = strokeWidthPt,
                                highlightWidthPt = highlightWidthPt,
                                focusedHighlightId = focusedHighlightId,
                                hasUnsavedAnnotations = hasUnsavedAnnotations,
                                showOcrOverlay = showOcrOverlay,
                                ocrResultForPage = ocrResults[currentPageIndex],
                                pageSearchMatches = ocrSearchMatches.filter { it.pageIndex == currentPageIndex },
                                activeSearchMatchIndex = ocrSearchMatches.getOrNull(activeSearchMatchIndex)?.matchIndex ?: -1,
                                onSelectPage = { viewModel.selectPage(it) },
                                onSelectTool = { viewModel.toggleAnnotationTool(it) },
                                onSelectColor = { viewModel.setSelectedColor(it) },
                                onStrokeWidthChange = { viewModel.setStrokeWidth(it) },
                                onHighlightWidthChange = { viewModel.setHighlightWidth(it) },
                                onAddAnnotation = { viewModel.addAnnotation(it) },
                                onUpdateAnnotationText = { id, txt, color -> viewModel.updateAnnotationText(id, txt, color) },
                                onMoveStickyNote = { id, left, top -> viewModel.moveStickyNote(id, left, top) },
                                onDeleteAnnotation = { viewModel.deleteAnnotation(it) },
                                onSaveAnnotations = { viewModel.saveAnnotationsIntoPdf() },
                                onRotatePage = { viewModel.rotateCurrentPage(90) },
                                onAddBlankPage = { viewModel.addBlankPageAfterCurrent() },
                                onDeletePage = { viewModel.deleteCurrentPage() },
                                onMergePdf = onMergePdfRequest,
                                onExtractPages = { showExtractDialog = true },
                                onCompressPdf = { onCompressActivePdf(doc) },
                                onOpenBookmarks = { showBookmarksSheet = true },
                                onOpenHighlightMetadata = { showHighlightMetadataSheet = true },
                                onToggleOcrOverlay = { viewModel.toggleOcrOverlay(it) },
                                onOpenRegionOcr = onOpenRegionOcr,
                                onOpenSignPdf = onOpenSignPdf,
                                detectedFormFieldsForPage = detectedFormFields.filter { it.pageIndex == currentPageIndex },
                                totalDetectedFieldCount = detectedFormFields.size,
                                showDetectedFields = showDetectedFields,
                                focusedFormFieldId = focusedFormFieldId,
                                isDetectingForms = isDetectingForms,
                                onDetectFormsCurrentPage = {
                                    viewModel.detectFormFieldsOnCurrentPage {
                                        showDetectedFormsSheet = true
                                    }
                                },
                                onToggleDetectedFields = { viewModel.toggleDetectedFieldsOverlay(it) },
                                onOpenDetectedFormsSheet = { showDetectedFormsSheet = true },
                                onUpdateDetectedField = { id, label, value, checked ->
                                    viewModel.updateDetectedFormField(
                                        fieldId = id,
                                        value = value,
                                        label = label,
                                        isChecked = checked
                                    )
                                },
                                onDeleteDetectedField = { viewModel.deleteDetectedFormField(it) },
                                isOrganizingPages = isBusy,
                                onLoadGridThumbnail = { pageIdx -> viewModel.renderThumbnailForActiveDoc(pageIdx) },
                                onApplyPageOrganization = { entries, focusIdx, onDone ->
                                    viewModel.applyPageOrganization(entries, focusIdx, onComplete = onDone)
                                }
                            )
                            StudioTab.XFA -> XfaInspectorTab(
                                xfaState = xfaState,
                                detectedFormFields = detectedFormFields,
                                currentPageIndex = currentPageIndex,
                                pageCount = pageInfos.size.coerceAtLeast(doc.pageCount),
                                isDetectingForms = isDetectingForms,
                                isSaving = isBusy,
                                onDetectFormsCurrentPage = { viewModel.detectFormFieldsOnCurrentPage() },
                                onDetectFormsAllPages = { viewModel.detectFormFieldsAllPages() },
                                onUpdateDetectedField = { id, value, checked ->
                                    viewModel.updateDetectedFormField(
                                        fieldId = id,
                                        value = value,
                                        isChecked = checked
                                    )
                                },
                                onDeleteDetectedField = { viewModel.deleteDetectedFormField(it) },
                                onSaveDetectedFieldsToPdf = { viewModel.saveDetectedFormFieldsToPdf() },
                                onLocateDetectedField = { field ->
                                    viewModel.setFocusedFormField(field.id)
                                    viewModel.toggleDetectedFieldsOverlay(true)
                                    viewModel.selectPage(field.pageIndex)
                                    activeTab = StudioTab.EDITOR
                                },
                                onSaveXfaFields = { viewModel.saveXfaFields(it) },
                                onFlattenXfaToPdf = { viewModel.flattenXfaToWorkspace(it) },
                                onSaveRawXml = { viewModel.saveRawXfaXml(it) }
                            )
                            StudioTab.REFLOW -> ReflowTab(
                                currentPageIndex = currentPageIndex,
                                pageCount = pageInfos.size.coerceAtLeast(doc.pageCount),
                                settings = reflowSettings,
                                outputs = reflowOutputs,
                                progress = reflowProgress,
                                livePreview = reflowLivePreview,
                                isUpdatingLivePreview = isUpdatingReflowPreview,
                                livePreviewEnabled = reflowLivePreviewEnabled,
                                hasSettingsChangedSinceRun = hasReflowSettingsChanged,
                                reflowBook = reflowBook,
                                isExtractingBook = isExtractingReflowBook,
                                bookExtractionProgress = reflowBookProgress,
                                readerPrefs = reflowReaderPrefs,
                                onRequestExtractBook = { force -> viewModel.extractReflowBookForActiveDoc(force) },
                                onUpdateReaderPrefs = { transform -> viewModel.updateReflowReaderPrefs(transform) },
                                onExportReflowTxt = {
                                    val base = doc.displayName.removeSuffix(".pdf")
                                    onExportReflowTxt("${base}_reflow.txt")
                                },
                                onExportReflowEpub = {
                                    val base = doc.displayName.removeSuffix(".pdf")
                                    onExportReflowEpub("${base}.epub")
                                },
                                onShareReflowEpub = {
                                    viewModel.prepareReflowEpubForSharing { epubPath ->
                                        onShareFile(epubPath, "application/epub+zip")
                                    }
                                },
                                onCopiedReflowTxt = {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Copied reflowed text to clipboard.")
                                    }
                                },
                                buildPlainText = { book -> viewModel.buildReflowPlainText(book) },
                                onToggleLivePreview = { viewModel.toggleReflowLivePreview(it) },
                                onRequestLivePreview = { viewModel.requestReflowLivePreview(immediate = true) },
                                onUpdateSettings = { viewModel.updateReflowSettings(it) },
                                onRunReflow = { viewModel.runK2PdfReflow() },
                                onExportReflowedPdf = {
                                    val base = doc.displayName.removeSuffix(".pdf")
                                    onExportReflowPdf("${base}_reflowed.pdf")
                                }
                            )
                            StudioTab.RESOURCES -> ResourcesTab(
                                resourcesState = resourcesState,
                                onExportFont = onExportFontRequest,
                                onExportImage = onExportImageRequest,
                                onExportAttachment = onExportAttachmentRequest,
                                onShareFile = onShareFile,
                                onRescanResources = { viewModel.rescanActiveDocumentResources() },
                                onRepeatImageInNUp = { path ->
                                    viewModel.useExtractedImageForNUp(path)
                                    onOpenNUpComposer()
                                }
                            )
                            StudioTab.OCR -> OcrTab(
                                currentPageIndex = currentPageIndex,
                                pageCount = pageInfos.size.coerceAtLeast(doc.pageCount),
                                ocrResults = ocrResults,
                                isRunningOcr = isRunningOcr,
                                searchQuery = ocrSearchQuery,
                                searchMatches = ocrSearchMatches,
                                activeSearchMatchIndex = activeSearchMatchIndex,
                                onSearchQueryChange = { viewModel.updateOcrSearchQuery(it) },
                                onRunOcrSearch = {
                                    viewModel.runOcrSearchAcrossDocument {
                                        activeTab = StudioTab.EDITOR
                                    }
                                },
                                onSelectSearchMatch = { idx ->
                                    viewModel.selectOcrSearchMatch(idx)
                                    activeTab = StudioTab.EDITOR
                                },
                                onRunOcrCurrentPage = { viewModel.runOcrOnCurrentPage() },
                                onRunOcrAllPages = { viewModel.runOcrAllPages() },
                                onEmbedSearchableLayer = { viewModel.embedOcrLayerIntoPdf() },
                                onExportTxt = { txt ->
                                    val base = doc.displayName.removeSuffix(".pdf")
                                    onExportOcrTxt("${base}_ocr.txt", txt)
                                },
                                onCopiedToast = {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Copied OCR text to clipboard.")
                                    }
                                },
                                detectedFormFieldCount = detectedFormFields.size,
                                isDetectingForms = isDetectingForms,
                                onDetectFormFields = {
                                    viewModel.detectFormFieldsOnCurrentPage {
                                        showDetectedFormsSheet = true
                                    }
                                },
                                onOpenRegionOcr = onOpenRegionOcr,
                                onOpenBatchOcr = onOpenBatchOcr
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExtractDialog) {
        val totalPages = pageInfos.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
        val srcFile = File(doc.filePath)
        ExtractPagesDialog(
            documentName = doc.displayName,
            pageCount = totalPages,
            currentPageIndex = currentPageIndex,
            thumbnails = thumbnails,
            onDismiss = { showExtractDialog = false },
            onSaveToDevice = { indices, suggested ->
                showExtractDialog = false
                onExtractPagesToDevice(srcFile, indices, suggested)
            },
            onSaveToLibrary = { indices, fileName ->
                showExtractDialog = false
                viewModel.extractPagesToWorkspace(srcFile, indices, fileName)
            }
        )
    }

    if (showBookmarksSheet) {
        val totalPages = pageInfos.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
        PdfBookmarksBottomSheet(
            bookmarks = bookmarks,
            currentPage = currentPageIndex,
            pageCount = totalPages,
            onSelectBookmark = { bm -> viewModel.selectPage(bm.pageIndex) },
            onRequestAddCurrentPage = {
                showBookmarksSheet = false
                showAddBookmarkDialog = true
            },
            onRequestRenameBookmark = { bm -> renamingBookmark = bm },
            onDeleteBookmark = { bm -> viewModel.deleteBookmark(bm) },
            onDismiss = { showBookmarksSheet = false }
        )
    }

    if (showAddBookmarkDialog) {
        BookmarkNameDialog(
            title = "Save Bookmark",
            pageIndex = currentPageIndex,
            initialName = "Page ${currentPageIndex + 1} Bookmark",
            confirmLabel = "Save",
            onDismiss = { showAddBookmarkDialog = false },
            onConfirm = { name ->
                showAddBookmarkDialog = false
                viewModel.addBookmark(currentPageIndex, name)
            }
        )
    }

    renamingBookmark?.let { bm ->
        BookmarkNameDialog(
            title = "Rename Bookmark",
            pageIndex = bm.pageIndex,
            initialName = bm.customName,
            confirmLabel = "Update",
            onDismiss = { renamingBookmark = null },
            onConfirm = { updatedName ->
                renamingBookmark = null
                viewModel.renameBookmark(bm.id, updatedName)
            }
        )
    }

    if (showHighlightMetadataSheet) {
        val highlightItems = remember(annotations) {
            annotations.filter {
                it.type == AnnotationToolType.HIGHLIGHT || it.type == AnnotationToolType.FREEHAND_HIGHLIGHT
            }
        }
        val savedById = remember(highlightMetadata) {
            highlightMetadata.associateBy { it.id }
        }
        val dimsByIndex = remember(pageInfos) {
            pageInfos.associate { it.pageIndex to (it.widthPt to it.heightPt) }
        }
        PdfHighlightMetadataSheet(
            highlights = highlightItems,
            savedMetadataById = savedById,
            currentPage = currentPageIndex,
            hasUnsavedChanges = hasUnsavedAnnotations,
            pageDimensionsPtByIndex = dimsByIndex,
            onSelectHighlight = { item ->
                focusedHighlightId = item.id
                viewModel.selectPage(item.pageIndex)
                activeTab = StudioTab.EDITOR
            },
            onUpdateHighlightNote = { id, note ->
                viewModel.updateAnnotationText(id, note)
            },
            onDeleteHighlight = { item ->
                if (focusedHighlightId == item.id) focusedHighlightId = null
                viewModel.deleteAnnotation(item.id)
            },
            onSaveToPdfMetadata = {
                viewModel.saveAnnotationsIntoPdf()
            },
            onDismiss = { showHighlightMetadataSheet = false }
        )
    }

    if (showDetectedFormsSheet) {
        val totalPages = pageInfos.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
        PdfDetectedFormsSheet(
            fields = detectedFormFields,
            currentPage = currentPageIndex,
            pageCount = totalPages,
            isDetecting = isDetectingForms,
            isSaving = isBusy,
            onScanCurrentPage = { viewModel.detectFormFieldsOnCurrentPage() },
            onScanAllPages = { viewModel.detectFormFieldsAllPages() },
            onLocateField = { field ->
                viewModel.setFocusedFormField(field.id)
                viewModel.toggleDetectedFieldsOverlay(true)
                viewModel.selectPage(field.pageIndex)
                activeTab = StudioTab.EDITOR
            },
            onUpdateField = { id, value, checked ->
                viewModel.updateDetectedFormField(fieldId = id, value = value, isChecked = checked)
            },
            onDeleteField = { field ->
                viewModel.deleteDetectedFormField(field.id)
            },
            onSaveToPdf = {
                viewModel.saveDetectedFormFieldsToPdf()
            },
            onDismiss = { showDetectedFormsSheet = false }
        )
    }
}
