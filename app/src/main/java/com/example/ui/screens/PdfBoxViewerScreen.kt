package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.PdfDocumentEngine
import com.example.model.WorkspaceDocument
import com.example.model.XfaFormField
import com.example.model.XfaInspectionResult
import com.example.ui.components.ExtractPagesDialog
import com.example.ui.components.PdfBoxViewer
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfBoxViewerScreen(
    doc: WorkspaceDocument,
    snackbarHostState: SnackbarHostState,
    initialPageIndex: Int = 0,
    isFavorite: Boolean = false,
    onToggleFavorite: (currentPageIndex: Int) -> Unit = {},
    onBack: () -> Unit,
    onOpenInStudio: () -> Unit,
    onOpenNUpComposer: () -> Unit = {},
    onOpenResourceManager: () -> Unit = {},
    onPrintDocument: (WorkspaceDocument, Int?) -> Unit = { _, _ -> },
    onPageIndexChanged: (Int) -> Unit = {},
    onPickAnotherPdf: () -> Unit,
    onExportOcrTxt: (suggestedName: String, text: String) -> Unit,
    onExtractPagesToDevice: (sourceFile: File, pageIndices: List<Int>, suggestedFileName: String) -> Unit,
    onExtractPagesToLibrary: (sourceFile: File, pageIndices: List<Int>, fileName: String) -> Unit,
    onAnnotationsSaved: () -> Unit = {},
    onFlattenXfaToStandardPdf: (XfaInspectionResult, List<XfaFormField>) -> Unit = { _, _ -> },
    onCompressActivePdf: (WorkspaceDocument) -> Unit = {},
    onSecurityActivePdf: (WorkspaceDocument) -> Unit = {},
    onOpenRegionOcr: (currentPageIndex: Int) -> Unit = {},
    onOpenSignPdf: (currentPageIndex: Int) -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val thumbEngine = remember(context) { PdfDocumentEngine(context) }
    var pageStatus by remember(doc.id, initialPageIndex) { mutableIntStateOf((initialPageIndex + 1).coerceAtLeast(1)) }
    var totalStatus by remember(doc.id) { mutableIntStateOf(doc.pageCount.coerceAtLeast(1)) }
    var showExtractDialog by remember(doc.id) { mutableStateOf(false) }
    var showOverflowMenu by remember(doc.id) { mutableStateOf(false) }
    val pdfFile = remember(doc.filePath) { File(doc.filePath) }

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
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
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
                            text = "PDF Reader • Page $pageStatus / $totalStatus",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onToggleFavorite((pageStatus - 1).coerceAtLeast(0)) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_favorite_btn")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                            tint = if (isFavorite) Color(0xFFD98E04) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = { onOpenSignPdf((pageStatus - 1).coerceAtLeast(0)) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_sign_top_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Draw,
                            contentDescription = "Sign PDF"
                        )
                    }
                    IconButton(
                        onClick = { onOpenRegionOcr((pageStatus - 1).coerceAtLeast(0)) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_region_ocr_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CropFree,
                            contentDescription = "Select area for OCR"
                        )
                    }
                    FilledTonalButton(
                        onClick = onOpenInStudio,
                        modifier = Modifier.testTag("viewer_open_studio_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Studio")
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("viewer_more_menu_btn")
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More PDF tools")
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
                                    onOpenSignPdf((pageStatus - 1).coerceAtLeast(0))
                                },
                                modifier = Modifier.testTag("viewer_sign_pdf_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Print PDF") },
                                leadingIcon = { Icon(Icons.Outlined.Print, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onPrintDocument(doc, null)
                                },
                                modifier = Modifier.testTag("viewer_print_pdf_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Print Page $pageStatus Only") },
                                leadingIcon = { Icon(Icons.Outlined.Print, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onPrintDocument(doc, (pageStatus - 1).coerceAtLeast(0))
                                },
                                modifier = Modifier.testTag("viewer_print_page_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("N-Up & Repeat Photo") },
                                leadingIcon = { Icon(Icons.Outlined.GridOn, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenNUpComposer()
                                },
                                modifier = Modifier.testTag("viewer_nup_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Resource Manager") },
                                leadingIcon = { Icon(Icons.Outlined.AttachFile, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenResourceManager()
                                },
                                modifier = Modifier.testTag("viewer_resources_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Compress PDF") },
                                leadingIcon = { Icon(Icons.Outlined.Compress, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onCompressActivePdf(doc)
                                },
                                modifier = Modifier.testTag("viewer_compress_pdf_btn")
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
                                modifier = Modifier.testTag("viewer_security_pdf_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Extract Pages") },
                                leadingIcon = { Icon(Icons.Outlined.ContentCut, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showExtractDialog = true
                                },
                                modifier = Modifier.testTag("viewer_extract_pages_btn")
                            )
                            DropdownMenuItem(
                                text = { Text("Open Another PDF") },
                                leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onPickAnotherPdf()
                                },
                                modifier = Modifier.testTag("viewer_open_another_btn")
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        key(doc.id, doc.lastModifiedMillis) {
            PdfBoxViewer(
                pdfFile = pdfFile,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                initialPage = initialPageIndex,
                enableOcr = true,
                enableAnnotations = true,
                onPageChanged = { pageIdx, total ->
                    pageStatus = pageIdx + 1
                    totalStatus = total
                    onPageIndexChanged(pageIdx)
                },
                onStatusMessage = { msg ->
                    scope.launch {
                        snackbarHostState.showSnackbar(msg)
                    }
                },
                onAnnotationsSaved = onAnnotationsSaved,
                onExportOcrText = onExportOcrTxt,
                onOpenExtractPages = { showExtractDialog = true },
                onFlattenXfaToStandardPdf = onFlattenXfaToStandardPdf
            )
        }
    }

    if (showExtractDialog) {
        ExtractPagesDialog(
            documentName = doc.displayName,
            pageCount = totalStatus.coerceAtLeast(1),
            currentPageIndex = (pageStatus - 1).coerceAtLeast(0),
            loadThumbnail = { pageIdx ->
                runCatching { thumbEngine.renderPageBitmap(pdfFile, pageIdx, targetWidthPx = 150) }.getOrNull()
            },
            onDismiss = { showExtractDialog = false },
            onSaveToDevice = { indices, suggested ->
                showExtractDialog = false
                onExtractPagesToDevice(pdfFile, indices, suggested)
            },
            onSaveToLibrary = { indices, fileName ->
                showExtractDialog = false
                onExtractPagesToLibrary(pdfFile, indices, fileName)
            }
        )
    }
}
