package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.engine.PdfPrintHelper
import com.example.model.AppStartupDestination
import com.example.model.FavoriteDocumentConfig
import com.example.model.FavoriteOpenAction
import com.example.model.StudioTab
import com.example.model.WorkspaceDocument
import com.example.ui.components.FavoriteConfigSheet
import com.example.ui.components.PdfCompressSheet
import com.example.ui.components.PdfSecuritySheet
import com.example.ui.components.PdfUnlockDialog
import com.example.ui.components.StartupPreferencesSheet
import com.example.ui.screens.BatchOcrScreen
import com.example.ui.screens.DocumentStudioScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NUpComposerScreen
import com.example.ui.screens.PdfBoxViewerScreen
import com.example.ui.screens.PdfSignScreen
import com.example.ui.screens.RegionOcrScreen
import com.example.ui.theme.FolioPdfTheme
import com.example.viewmodel.ResourceUiState
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.launch
import java.io.File

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_STUDIO = "studio"
private const val ROUTE_VIEWER = "viewer"
private const val ROUTE_REGION_OCR = "region_ocr"
private const val ROUTE_BATCH_OCR = "batch_ocr"
private const val ROUTE_NUP_COMPOSER = "nup_composer"
private const val ROUTE_SIGN_PDF = "sign_pdf"

class MainActivity : ComponentActivity() {

    private var externalPdfUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )

        externalPdfUriState.value = extractPdfUri(intent)
        addOnNewIntentListener { newIntent ->
            setIntent(newIntent)
            externalPdfUriState.value = extractPdfUri(newIntent)
        }

        setContent {
            FolioPdfTheme(darkTheme = false) {
                val viewModel: StudioViewModel = viewModel()
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()

                val documents by viewModel.documents.collectAsStateWithLifecycle()
                val activeDocument by viewModel.activeDocument.collectAsStateWithLifecycle()
                val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
                val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
                val compressTargetDoc by viewModel.compressTargetDoc.collectAsStateWithLifecycle()
                val compressionAnalysis by viewModel.compressionAnalysis.collectAsStateWithLifecycle()
                val isAnalyzingForCompression by viewModel.isAnalyzingForCompression.collectAsStateWithLifecycle()
                val isCompressingPdf by viewModel.isCompressingPdf.collectAsStateWithLifecycle()
                val compressionProgress by viewModel.compressionProgress.collectAsStateWithLifecycle()
                val compressionProgressStep by viewModel.compressionProgressStep.collectAsStateWithLifecycle()
                val compressionResult by viewModel.compressionResult.collectAsStateWithLifecycle()
                val securityTargetDoc by viewModel.securityTargetDoc.collectAsStateWithLifecycle()
                val securityStatus by viewModel.securityStatus.collectAsStateWithLifecycle()
                val isInspectingSecurity by viewModel.isInspectingSecurity.collectAsStateWithLifecycle()
                val isUpdatingSecurity by viewModel.isUpdatingSecurity.collectAsStateWithLifecycle()
                val securityErrorMessage by viewModel.securityErrorMessage.collectAsStateWithLifecycle()
                val securityActionResult by viewModel.securityActionResult.collectAsStateWithLifecycle()
                val unlockPromptDoc by viewModel.unlockPromptDoc.collectAsStateWithLifecycle()
                val isUnlockingPdf by viewModel.isUnlockingPdf.collectAsStateWithLifecycle()
                val unlockErrorMessage by viewModel.unlockErrorMessage.collectAsStateWithLifecycle()
                val favoriteDocIds by viewModel.favoriteDocIds.collectAsStateWithLifecycle()
                val favoriteConfigs by viewModel.favoriteConfigs.collectAsStateWithLifecycle()
                val libraryFilterFavoritesOnly by viewModel.libraryFilterFavoritesOnly.collectAsStateWithLifecycle()
                val startupPreferences by viewModel.startupPreferences.collectAsStateWithLifecycle()
                val isStartupResolved by viewModel.isStartupResolved.collectAsStateWithLifecycle()
                val savedActions by viewModel.savedActions.collectAsStateWithLifecycle()
                val currentPageIndex by viewModel.currentPageIndex.collectAsStateWithLifecycle()
                val resourcesState by viewModel.resourcesState.collectAsStateWithLifecycle()
                val nupConfig by viewModel.nupConfig.collectAsStateWithLifecycle()
                val nupPhotoPath by viewModel.nupPhotoPath.collectAsStateWithLifecycle()
                val nupPreviewBitmap by viewModel.nupPreviewBitmap.collectAsStateWithLifecycle()
                val isUpdatingNUpPreview by viewModel.isUpdatingNUpPreview.collectAsStateWithLifecycle()
                val isGeneratingNUp by viewModel.isGeneratingNUp.collectAsStateWithLifecycle()
                val nupGenerationProgress by viewModel.nupGenerationProgress.collectAsStateWithLifecycle()
                val latestNUpResult by viewModel.latestNUpResult.collectAsStateWithLifecycle()
                val savedSignatures by viewModel.savedSignatures.collectAsStateWithLifecycle()
                val isSavingSignature by viewModel.isSavingSignature.collectAsStateWithLifecycle()
                val isApplyingSignatures by viewModel.isApplyingSignatures.collectAsStateWithLifecycle()
                val batchOcrSelectedDocIds by viewModel.batchOcrSelectedDocIds.collectAsStateWithLifecycle()
                val batchOcrState by viewModel.batchOcrState.collectAsStateWithLifecycle()
                val pendingExternalUri by externalPdfUriState

                var showStartupPrefsSheet by remember { mutableStateOf(false) }
                var configuringFavoriteDoc by remember { mutableStateOf<WorkspaceDocument?>(null) }
                var hasAppliedStartupRoute by rememberSaveable { mutableStateOf(false) }

                fun printWorkspaceDocument(
                    doc: WorkspaceDocument,
                    singlePageIndex: Int? = null
                ) {
                    viewModel.requestUnlockAndOpen(doc, openInStudio = false) { unlocked ->
                        PdfPrintHelper.printPdfFile(
                            context = this@MainActivity,
                            pdfFile = File(unlocked.filePath),
                            jobName = unlocked.displayName,
                            singlePageIndex = singlePageIndex
                        ).onFailure { err ->
                            scope.launch {
                                snackbarHostState.showSnackbar("Print unavailable: ${err.message}")
                            }
                        }
                    }
                }

                fun executeFavoriteDocument(
                    doc: WorkspaceDocument,
                    overrideConfig: FavoriteDocumentConfig? = null
                ) {
                    val cfg = overrideConfig ?: favoriteConfigs[doc.id] ?: FavoriteDocumentConfig(docId = doc.id)
                    when (cfg.defaultAction) {
                        FavoriteOpenAction.PRINT_NOW -> {
                            val pageIdx = viewModel.resolveFavoritePrintPageIndex(doc, cfg)
                            printWorkspaceDocument(doc, singlePageIndex = pageIdx)
                        }
                        FavoriteOpenAction.OPEN_STUDIO -> {
                            val pageIdx = viewModel.resolveFavoritePageIndex(doc, cfg)
                            viewModel.setRequestedStudioTab(StudioTab.EDITOR)
                            viewModel.requestUnlockAndOpen(doc, initialPageIndex = pageIdx) {
                                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                            }
                        }
                        FavoriteOpenAction.OPEN_READER -> {
                            val pageIdx = viewModel.resolveFavoritePageIndex(doc, cfg)
                            viewModel.requestUnlockAndOpen(doc, initialPageIndex = pageIdx) {
                                navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                            }
                        }
                    }
                }

                LaunchedEffect(isStartupResolved, pendingExternalUri) {
                    if (!isStartupResolved || hasAppliedStartupRoute) return@LaunchedEffect
                    hasAppliedStartupRoute = true
                    if (pendingExternalUri != null) return@LaunchedEffect

                    when (startupPreferences.destination) {
                        AppStartupDestination.LIBRARY -> {
                            viewModel.setLibraryFavoritesFilter(false)
                        }
                        AppStartupDestination.FAVORITES -> {
                            viewModel.setLibraryFavoritesFilter(true)
                        }
                        AppStartupDestination.NUP_COMPOSER -> {
                            viewModel.resolveStartupDocument()?.let { doc ->
                                if (!doc.isPasswordProtected || doc.isUnlockedInSession) {
                                    viewModel.openDocument(doc, initialPageIndex = viewModel.resolveStartupPageIndex(doc))
                                }
                            }
                            navController.navigate(ROUTE_NUP_COMPOSER) { launchSingleTop = true }
                        }
                        AppStartupDestination.PRINT_FAVORITE -> {
                            val targetDoc = viewModel.resolveStartupDocument() ?: return@LaunchedEffect
                            val favCfg = favoriteConfigs[targetDoc.id]
                            val printPageIdx = if (startupPreferences.startPdfPageNumber > 1) {
                                (startupPreferences.startPdfPageNumber - 1).coerceIn(0, (targetDoc.pageCount - 1).coerceAtLeast(0))
                            } else {
                                viewModel.resolveFavoritePrintPageIndex(targetDoc, favCfg)
                            }
                            printWorkspaceDocument(targetDoc, singlePageIndex = printPageIdx)
                        }
                        AppStartupDestination.READER -> {
                            val targetDoc = viewModel.resolveStartupDocument() ?: return@LaunchedEffect
                            val startPage = viewModel.resolveStartupPageIndex(targetDoc)
                            viewModel.requestUnlockAndOpen(targetDoc, initialPageIndex = startPage) {
                                navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                            }
                        }
                        AppStartupDestination.STUDIO_EDITOR -> {
                            val targetDoc = viewModel.resolveStartupDocument() ?: return@LaunchedEffect
                            val startPage = viewModel.resolveStartupPageIndex(targetDoc)
                            viewModel.setRequestedStudioTab(StudioTab.EDITOR)
                            viewModel.requestUnlockAndOpen(targetDoc, initialPageIndex = startPage) {
                                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                            }
                        }
                        AppStartupDestination.STUDIO_RESOURCES -> {
                            val targetDoc = viewModel.resolveStartupDocument() ?: return@LaunchedEffect
                            val startPage = viewModel.resolveStartupPageIndex(targetDoc)
                            viewModel.setRequestedStudioTab(StudioTab.RESOURCES)
                            viewModel.requestUnlockAndOpen(targetDoc, initialPageIndex = startPage) {
                                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                            }
                        }
                        AppStartupDestination.STUDIO_OCR -> {
                            val targetDoc = viewModel.resolveStartupDocument() ?: return@LaunchedEffect
                            val startPage = viewModel.resolveStartupPageIndex(targetDoc)
                            viewModel.setRequestedStudioTab(StudioTab.OCR)
                            viewModel.requestUnlockAndOpen(targetDoc, initialPageIndex = startPage) {
                                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                            }
                        }
                        AppStartupDestination.REGION_OCR -> {
                            val targetDoc = viewModel.resolveStartupDocument() ?: return@LaunchedEffect
                            val startPage = viewModel.resolveStartupPageIndex(targetDoc)
                            viewModel.requestUnlockAndOpen(targetDoc, initialPageIndex = startPage) {
                                navController.navigate(ROUTE_REGION_OCR) { launchSingleTop = true }
                            }
                        }
                    }
                }

                LaunchedEffect(pendingExternalUri) {
                    val uri = pendingExternalUri ?: return@LaunchedEffect
                    externalPdfUriState.value = null
                    viewModel.importPdfFromUri(uri) {
                        navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                    }
                }

                LaunchedEffect(statusMessage) {
                    statusMessage?.let { msg ->
                        snackbarHostState.showSnackbar(msg)
                        viewModel.clearStatusMessage()
                    }
                }

                var pendingExportSourcePath by remember { mutableStateOf<String?>(null) }
                var pendingExportLabel by remember { mutableStateOf("") }
                var pendingOcrText by remember { mutableStateOf("") }

                // Zero-permission Android Photo Picker for Repeat Photo Across Page
                val pickPhotoForNUpLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importPhotoForNUp(uri)
                    }
                }

                val openPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importPdfFromUri(uri) {
                            navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                        }
                    }
                }

                val mergePdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.mergeExternalPdf(uri)
                    }
                }

                val exportPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/pdf")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportActivePdfToUri(uri)
                    }
                }

                var pendingExtractRequest by remember {
                    mutableStateOf<Triple<File, List<Int>, String>?>(null)
                }

                val extractPagesPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/pdf")
                ) { uri ->
                    val req = pendingExtractRequest
                    pendingExtractRequest = null
                    if (uri != null && req != null) {
                        val (srcFile, indices, title) = req
                        viewModel.extractPagesToUri(
                            sourceFile = srcFile,
                            pageIndices = indices,
                            destUri = uri,
                            documentTitle = title.removeSuffix(".pdf")
                        )
                    }
                }

                val exportReflowPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/pdf")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportReflowedPdfToUri(uri)
                    }
                }

                val exportReflowTxtLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("text/plain")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportReflowedTxtToUri(uri)
                    }
                }

                val exportReflowEpubLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/epub+zip")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportReflowedEpubToUri(uri)
                    }
                }

                val exportResourceLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("*/*")
                ) { uri ->
                    val path = pendingExportSourcePath
                    if (uri != null && path != null) {
                        viewModel.exportCachedFileToUri(path, uri, pendingExportLabel)
                    }
                }

                var pendingCompressedExportPath by remember { mutableStateOf<String?>(null) }

                val exportCompressedPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/pdf")
                ) { uri ->
                    val srcPath = pendingCompressedExportPath
                    pendingCompressedExportPath = null
                    if (uri != null && srcPath != null) {
                        viewModel.exportCompressedPdfToUri(srcPath, uri)
                    }
                }

                var pendingSecurityExportPath by remember { mutableStateOf<String?>(null) }

                val exportSecurityPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/pdf")
                ) { uri ->
                    val srcPath = pendingSecurityExportPath
                    pendingSecurityExportPath = null
                    if (uri != null && srcPath != null) {
                        viewModel.exportSecurityPdfToUri(srcPath, uri)
                    }
                }

                val exportTxtLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("text/plain")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportTextToUri(pendingOcrText, uri)
                    }
                }

                val pickMultiplePdfsForBatchLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        viewModel.importMultiplePdfsForBatchOcr(uris)
                    }
                }

                val exportBatchZipLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/zip")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportBatchOcrZipToUri(uri)
                    }
                }

                fun shareLocalFile(path: String, mimeType: String) {
                    runCatching {
                        val file = File(path)
                        val uri = FileProvider.getUriForFile(
                            this@MainActivity,
                            "${packageName}.fileprovider",
                            file
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = mimeType
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(intent, "Share via"))
                    }.onFailure {
                        scope.launch {
                            snackbarHostState.showSnackbar("Unable to share file: ${it.message}")
                        }
                    }
                }

                fun sharePlainText(text: String, subject: String) {
                    runCatching {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, subject)
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        startActivity(Intent.createChooser(intent, "Share extracted text"))
                    }.onFailure {
                        scope.launch {
                            snackbarHostState.showSnackbar("Unable to share text: ${it.message}")
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_LIBRARY
                ) {
                    composable(ROUTE_LIBRARY) {
                        LibraryScreen(
                            documents = documents,
                            isBusy = isBusy,
                            favoriteDocIds = favoriteDocIds,
                            favoriteConfigs = favoriteConfigs,
                            favoritesFilterOnly = libraryFilterFavoritesOnly,
                            startupPreferences = startupPreferences,
                            savedActions = savedActions,
                            onToggleFavoritesFilter = { viewModel.setLibraryFavoritesFilter(it) },
                            onToggleFavoriteDoc = { doc -> viewModel.toggleFavorite(doc) },
                            onExecuteFavorite = { doc -> executeFavoriteDocument(doc) },
                            onPrintFavorite = { doc ->
                                val pageIdx = viewModel.resolveFavoritePrintPageIndex(doc)
                                printWorkspaceDocument(doc, singlePageIndex = pageIdx)
                            },
                            onConfigureFavorite = { doc -> configuringFavoriteDoc = doc },
                            onOpenStartupPrefs = { showStartupPrefsSheet = true },
                            onOpenNUpComposer = { mode ->
                                viewModel.updateNUpConfig { it.copy(mode = mode) }
                                if (activeDocument == null) {
                                    viewModel.resolveStartupDocument()?.let { candidate ->
                                        if (!candidate.isPasswordProtected || candidate.isUnlockedInSession) {
                                            viewModel.openDocument(candidate)
                                        }
                                    }
                                }
                                navController.navigate(ROUTE_NUP_COMPOSER) { launchSingleTop = true }
                            },
                            onOpenBatchOcr = {
                                navController.navigate(ROUTE_BATCH_OCR) { launchSingleTop = true }
                            },
                            onRunSavedAction = { action ->
                                viewModel.runSavedRepeatableAction(
                                    action = action,
                                    onOpenComposer = {
                                        navController.navigate(ROUTE_NUP_COMPOSER) { launchSingleTop = true }
                                    },
                                    onOpenStudioOcr = {
                                        navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                    }
                                )
                            },
                            onDeleteSavedAction = { id -> viewModel.deleteSavedAction(id) },
                            onOpenDevicePdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                            onOpenUrlPdf = { url ->
                                viewModel.importPdfFromUrl(url) {
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                }
                            },
                            onCreateBlankPdf = { title ->
                                viewModel.createBlankPdf(title) {
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                }
                            },
                            onLoadSamplePdf = {
                                viewModel.loadSampleWorkshopPdf {
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                }
                            },
                            onLoadDynamicXfaSample = {
                                viewModel.createSampleDynamicXfaPdf {
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                }
                            },
                            onSelectDocument = { doc ->
                                viewModel.requestUnlockAndOpen(doc) {
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                }
                            },
                            onViewDocument = { doc ->
                                viewModel.requestUnlockAndOpen(doc) {
                                    navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                                }
                            },
                            onCompressDocument = { doc ->
                                viewModel.openCompressionUtility(doc)
                            },
                            onSecurityDocument = { doc ->
                                viewModel.openSecurityUtility(doc)
                            },
                            onSignDocument = { doc ->
                                viewModel.requestUnlockAndOpen(doc) {
                                    navController.navigate(ROUTE_SIGN_PDF) { launchSingleTop = true }
                                }
                            },
                            onDeleteDocument = { doc -> viewModel.deleteWorkspaceDocument(doc) }
                        )
                    }

                    composable(ROUTE_STUDIO) {
                        val doc = activeDocument
                        if (doc != null) {
                            DocumentStudioScreen(
                                doc = doc,
                                viewModel = viewModel,
                                snackbarHostState = snackbarHostState,
                                onBackToLibrary = {
                                    navController.popBackStack()
                                },
                                onExportActivePdf = { suggestedName ->
                                    exportPdfLauncher.launch(suggestedName)
                                },
                                onShareActivePdf = { activeDoc ->
                                    shareLocalFile(activeDoc.filePath, "application/pdf")
                                },
                                onMergePdfRequest = {
                                    mergePdfLauncher.launch(arrayOf("application/pdf"))
                                },
                                onExportReflowPdf = { suggestedName ->
                                    exportReflowPdfLauncher.launch(suggestedName)
                                },
                                onExportReflowTxt = { suggestedName ->
                                    exportReflowTxtLauncher.launch(suggestedName)
                                },
                                onExportReflowEpub = { suggestedName ->
                                    exportReflowEpubLauncher.launch(suggestedName)
                                },
                                onExportFontRequest = { font ->
                                    font.cachedFilePath?.let { path ->
                                        pendingExportSourcePath = path
                                        pendingExportLabel = "${font.name}.${font.streamFormat.lowercase()}"
                                        exportResourceLauncher.launch(pendingExportLabel)
                                    }
                                },
                                onExportImageRequest = { img ->
                                    img.cachedFilePath?.let { path ->
                                        pendingExportSourcePath = path
                                        val ext = File(path).extension.ifBlank { "png" }
                                        pendingExportLabel = "${img.name}.$ext"
                                        exportResourceLauncher.launch(pendingExportLabel)
                                    }
                                },
                                onExportAttachmentRequest = { attachment ->
                                    attachment.cachedFilePath?.let { path ->
                                        pendingExportSourcePath = path
                                        pendingExportLabel = attachment.fileName
                                        exportResourceLauncher.launch(attachment.fileName)
                                    }
                                },
                                onShareFile = { path, mime ->
                                    shareLocalFile(path, mime)
                                },
                                onExportOcrTxt = { suggestedName, txt ->
                                    pendingOcrText = txt
                                    exportTxtLauncher.launch(suggestedName)
                                },
                                onOpenPdfBoxViewer = {
                                    navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                                },
                                onOpenNUpComposer = {
                                    navController.navigate(ROUTE_NUP_COMPOSER) { launchSingleTop = true }
                                },
                                onPrintActivePdf = { activeDoc ->
                                    printWorkspaceDocument(activeDoc, singlePageIndex = null)
                                },
                                onExtractPagesToDevice = { srcFile, indices, suggestedName ->
                                    pendingExtractRequest = Triple(srcFile, indices, suggestedName)
                                    extractPagesPdfLauncher.launch(suggestedName)
                                },
                                onCompressActivePdf = { targetDoc ->
                                    viewModel.openCompressionUtility(targetDoc)
                                },
                                onSecurityActivePdf = { targetDoc ->
                                    viewModel.openSecurityUtility(targetDoc)
                                },
                                onOpenRegionOcr = {
                                    navController.navigate(ROUTE_REGION_OCR) { launchSingleTop = true }
                                },
                                onOpenBatchOcr = {
                                    viewModel.preselectActiveDocumentForBatchOcr()
                                    navController.navigate(ROUTE_BATCH_OCR) { launchSingleTop = true }
                                },
                                onOpenSignPdf = {
                                    navController.navigate(ROUTE_SIGN_PDF) { launchSingleTop = true }
                                }
                            )
                        }
                    }

                    composable(ROUTE_VIEWER) {
                        val doc = activeDocument
                        if (doc != null) {
                            PdfBoxViewerScreen(
                                doc = doc,
                                snackbarHostState = snackbarHostState,
                                initialPageIndex = currentPageIndex,
                                isFavorite = favoriteDocIds.contains(doc.id),
                                onToggleFavorite = { pageIdx ->
                                    viewModel.toggleFavorite(doc, pinnedPageIndex = pageIdx)
                                },
                                onBack = { navController.popBackStack() },
                                onOpenInStudio = {
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                },
                                onOpenNUpComposer = {
                                    navController.navigate(ROUTE_NUP_COMPOSER) { launchSingleTop = true }
                                },
                                onOpenResourceManager = {
                                    viewModel.setRequestedStudioTab(StudioTab.RESOURCES)
                                    navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                },
                                onPrintDocument = { targetDoc, pageIdx ->
                                    printWorkspaceDocument(targetDoc, singlePageIndex = pageIdx)
                                },
                                onPageIndexChanged = { pageIdx ->
                                    viewModel.recordLastOpenedPage(pageIdx)
                                },
                                onPickAnotherPdf = {
                                    openPdfLauncher.launch(arrayOf("application/pdf"))
                                },
                                onExportOcrTxt = { suggestedName, txt ->
                                    pendingOcrText = txt
                                    exportTxtLauncher.launch(suggestedName)
                                },
                                onExtractPagesToDevice = { srcFile, indices, suggestedName ->
                                    pendingExtractRequest = Triple(srcFile, indices, suggestedName)
                                    extractPagesPdfLauncher.launch(suggestedName)
                                },
                                onExtractPagesToLibrary = { srcFile, indices, fileName ->
                                    viewModel.extractPagesToWorkspace(srcFile, indices, fileName)
                                },
                                onAnnotationsSaved = {
                                    viewModel.refreshWorkspaceList()
                                    viewModel.openDocument(doc, initialPageIndex = currentPageIndex)
                                },
                                onFlattenXfaToStandardPdf = { inspection, filledFields ->
                                    viewModel.flattenXfaToWorkspace(
                                        filledFields = filledFields,
                                        inspectionOverride = inspection
                                    )
                                },
                                onCompressActivePdf = { targetDoc ->
                                    viewModel.openCompressionUtility(targetDoc)
                                },
                                onSecurityActivePdf = { targetDoc ->
                                    viewModel.openSecurityUtility(targetDoc)
                                },
                                onOpenRegionOcr = { pageIdx ->
                                    viewModel.selectPage(pageIdx)
                                    navController.navigate(ROUTE_REGION_OCR) { launchSingleTop = true }
                                },
                                onOpenSignPdf = { pageIdx ->
                                    viewModel.selectPage(pageIdx)
                                    navController.navigate(ROUTE_SIGN_PDF) { launchSingleTop = true }
                                }
                            )
                        }
                    }

                    composable(ROUTE_NUP_COMPOSER) {
                        val extractedImages = (resourcesState as? ResourceUiState.Ready)?.data?.images.orEmpty()
                        NUpComposerScreen(
                            activeDoc = activeDocument,
                            documents = documents,
                            currentPageIndex = currentPageIndex,
                            extractedImages = extractedImages,
                            config = nupConfig,
                            selectedPhotoPath = nupPhotoPath,
                            previewBitmap = nupPreviewBitmap,
                            isUpdatingPreview = isUpdatingNUpPreview,
                            isGenerating = isGeneratingNUp,
                            generationProgress = nupGenerationProgress,
                            latestResult = latestNUpResult,
                            savedActions = savedActions,
                            snackbarHostState = snackbarHostState,
                            onBack = { navController.popBackStack() },
                            onSelectSourceDocument = { selectedDoc ->
                                viewModel.requestUnlockAndOpen(selectedDoc) {
                                    viewModel.refreshNUpPreview(immediate = true)
                                }
                            },
                            onUpdateConfig = { transform -> viewModel.updateNUpConfig(transform) },
                            onRefreshPreview = { viewModel.refreshNUpPreview() },
                            onPickPhoto = {
                                pickPhotoForNUpLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onUseExtractedImage = { path -> viewModel.useExtractedImageForNUp(path) },
                            onGeneratePdf = { viewModel.generateNUpOrPhotoPdf() },
                            onGenerateAndPrintPdf = {
                                viewModel.generateNUpOrPhotoPdf { result ->
                                    printWorkspaceDocument(result.outputDocument, singlePageIndex = null)
                                }
                            },
                            onOpenGeneratedPdf = { generatedDoc ->
                                viewModel.openDocument(generatedDoc)
                                navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                            },
                            onPrintGeneratedPdf = { generatedDoc ->
                                printWorkspaceDocument(generatedDoc, singlePageIndex = null)
                            },
                            onShareGeneratedPdf = { generatedDoc ->
                                shareLocalFile(generatedDoc.filePath, "application/pdf")
                            },
                            onExportGeneratedPdf = { generatedDoc ->
                                pendingCompressedExportPath = generatedDoc.filePath
                                exportCompressedPdfLauncher.launch(generatedDoc.displayName)
                            },
                            onSaveCurrentAsAction = { name ->
                                viewModel.saveCurrentNUpAsRepeatableAction(name)
                            },
                            onSaveQuickWorkflowAction = { name, type, preset ->
                                viewModel.saveQuickWorkflowAction(name, type, preset)
                            },
                            onLoadSavedAction = { action ->
                                viewModel.loadSavedActionIntoComposer(action)
                            },
                            onRunSavedAction = { action ->
                                viewModel.runSavedRepeatableAction(
                                    action = action,
                                    onOpenComposer = { },
                                    onOpenStudioOcr = {
                                        navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
                                    }
                                )
                            },
                            onDeleteSavedAction = { id -> viewModel.deleteSavedAction(id) }
                        )
                    }

                    composable(ROUTE_REGION_OCR) {
                        val doc = activeDocument
                        if (doc != null) {
                            val pageInfos by viewModel.pageInfos.collectAsStateWithLifecycle()
                            val regionPageIndex by viewModel.currentPageIndex.collectAsStateWithLifecycle()
                            val renderedBitmap by viewModel.renderedPageBitmap.collectAsStateWithLifecycle()
                            val isRunningRegionOcr by viewModel.isRunningRegionOcr.collectAsStateWithLifecycle()
                            val latestRegionOcrResult by viewModel.latestRegionOcrResult.collectAsStateWithLifecycle()
                            val regionOcrHistory by viewModel.regionOcrHistory.collectAsStateWithLifecycle()

                            RegionOcrScreen(
                                doc = doc,
                                pageInfos = pageInfos,
                                currentPageIndex = regionPageIndex,
                                renderedBitmap = renderedBitmap,
                                isRunningRegionOcr = isRunningRegionOcr,
                                latestResult = latestRegionOcrResult,
                                history = regionOcrHistory,
                                snackbarHostState = snackbarHostState,
                                onBack = { navController.popBackStack() },
                                onSelectPage = { idx -> viewModel.selectPage(idx) },
                                onExtractRegionOcr = { pageIdx, region ->
                                    viewModel.runRegionOcr(pageIdx, region)
                                },
                                onSelectHistoryResult = { item ->
                                    viewModel.selectRegionOcrHistoryItem(item)
                                },
                                onClearHistory = {
                                    viewModel.clearRegionOcrHistory()
                                },
                                onShareExtractedText = { text, subject ->
                                    sharePlainText(text, subject)
                                },
                                onExportExtractedText = { suggestedFileName, text ->
                                    pendingOcrText = text
                                    exportTxtLauncher.launch(suggestedFileName)
                                }
                            )
                        }
                    }

                    composable(ROUTE_BATCH_OCR) {
                        BatchOcrScreen(
                            documents = documents,
                            selectedDocIds = batchOcrSelectedDocIds,
                            batchState = batchOcrState,
                            isImporting = isBusy,
                            snackbarHostState = snackbarHostState,
                            onBack = { navController.popBackStack() },
                            onPickMultiplePdfs = {
                                pickMultiplePdfsForBatchLauncher.launch(arrayOf("application/pdf"))
                            },
                            onToggleSelectDoc = { docId -> viewModel.toggleBatchOcrSelection(docId) },
                            onSelectAllDocs = { viewModel.selectAllForBatchOcr() },
                            onClearSelection = { viewModel.clearBatchOcrSelection() },
                            onUnlockLockedDoc = { lockedDoc ->
                                viewModel.requestUnlockAndOpen(lockedDoc, openInStudio = false) { unlocked ->
                                    viewModel.toggleBatchOcrSelection(unlocked.id)
                                }
                            },
                            onUpdateOptions = { transform -> viewModel.updateBatchOcrOptions(transform) },
                            onStartBatchOcr = { viewModel.startBatchOcr(retryFailedOnly = false) },
                            onRetryFailedOcr = { viewModel.startBatchOcr(retryFailedOnly = true) },
                            onCancelBatchOcr = { viewModel.cancelBatchOcr() },
                            onResetBatchResults = { viewModel.resetBatchOcrResults() },
                            onOpenDocument = { targetDoc ->
                                viewModel.requestUnlockAndOpen(targetDoc) {
                                    navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
                                }
                            },
                            onExportItemTxt = { suggestedFileName, txt ->
                                pendingOcrText = txt
                                exportTxtLauncher.launch(suggestedFileName)
                            },
                            onShareItemPdf = { path ->
                                shareLocalFile(path, "application/pdf")
                            },
                            onExportAllTxt = {
                                val combined = viewModel.buildCombinedBatchOcrText()
                                if (combined.isNotBlank()) {
                                    pendingOcrText = combined
                                    exportTxtLauncher.launch("BananaPDF_Batch_OCR.txt")
                                }
                            },
                            onExportBatchZip = {
                                exportBatchZipLauncher.launch("BananaPDF_Batch_OCR.zip")
                            },
                            onShareBatchZip = {
                                viewModel.prepareBatchZipForSharing { zipPath ->
                                    shareLocalFile(zipPath, "application/zip")
                                }
                            },
                            onCopiedToast = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            buildCombinedText = { viewModel.buildCombinedBatchOcrText() }
                        )
                    }

                    composable(ROUTE_SIGN_PDF) {
                        val doc = activeDocument
                        if (doc != null) {
                            val pageInfos by viewModel.pageInfos.collectAsStateWithLifecycle()
                            val signPageIndex by viewModel.currentPageIndex.collectAsStateWithLifecycle()
                            val renderedBitmap by viewModel.renderedPageBitmap.collectAsStateWithLifecycle()

                            PdfSignScreen(
                                doc = doc,
                                pageInfos = pageInfos,
                                currentPageIndex = signPageIndex,
                                renderedBitmap = renderedBitmap,
                                savedSignatures = savedSignatures,
                                isSavingSignature = isSavingSignature,
                                isApplyingToPdf = isApplyingSignatures,
                                snackbarHostState = snackbarHostState,
                                onBack = { navController.popBackStack() },
                                onSelectPage = { idx -> viewModel.selectPage(idx) },
                                onPrepareUploadPreview = { uri, removeBg, threshold ->
                                    viewModel.prepareSignatureUploadPreview(uri, removeBg, threshold)
                                },
                                onSaveDrawnSignature = { strokes, label, onCreated ->
                                    viewModel.saveDrawnSignature(strokes, label, onCreated)
                                },
                                onSaveUploadedSignature = { uri, label, removeBg, threshold, onCreated ->
                                    viewModel.saveUploadedSignature(uri, label, removeBg, threshold, onCreated)
                                },
                                onDeleteSavedSignature = { sigId ->
                                    viewModel.deleteSavedSignature(sigId)
                                },
                                onApplySignatures = { placements, saveMode, signerName, onDone ->
                                    viewModel.applySignaturesToActivePdf(
                                        placements = placements,
                                        saveMode = saveMode,
                                        signerName = signerName,
                                        onSuccess = { onDone() }
                                    )
                                }
                            )
                        }
                    }
                }

                if (showStartupPrefsSheet) {
                    StartupPreferencesSheet(
                        currentPrefs = startupPreferences,
                        documents = documents,
                        favoriteDocIds = favoriteDocIds,
                        onSave = { updatedPrefs ->
                            showStartupPrefsSheet = false
                            viewModel.updateStartupPreferences(updatedPrefs)
                        },
                        onDismiss = { showStartupPrefsSheet = false }
                    )
                }

                configuringFavoriteDoc?.let { favDoc ->
                    val currentCfg = favoriteConfigs[favDoc.id] ?: FavoriteDocumentConfig(docId = favDoc.id)
                    FavoriteConfigSheet(
                        doc = favDoc,
                        currentConfig = currentCfg,
                        onSaveConfig = { updated -> viewModel.updateFavoriteConfig(updated) },
                        onOpenNow = { updated ->
                            val openAction = if (updated.defaultAction == FavoriteOpenAction.OPEN_STUDIO) {
                                FavoriteOpenAction.OPEN_STUDIO
                            } else {
                                FavoriteOpenAction.OPEN_READER
                            }
                            executeFavoriteDocument(favDoc, updated.copy(defaultAction = openAction))
                        },
                        onPrintNow = { updated ->
                            val pageIdx = viewModel.resolveFavoritePrintPageIndex(favDoc, updated)
                            printWorkspaceDocument(favDoc, singlePageIndex = pageIdx)
                        },
                        onRemoveFavorite = {
                            if (favoriteDocIds.contains(favDoc.id)) {
                                viewModel.toggleFavorite(favDoc)
                            }
                        },
                        onDismiss = { configuringFavoriteDoc = null }
                    )
                }

                compressTargetDoc?.let { targetDoc ->
                    PdfCompressSheet(
                        document = targetDoc,
                        analysis = compressionAnalysis,
                        isAnalyzing = isAnalyzingForCompression,
                        isCompressing = isCompressingPdf,
                        progress = compressionProgress,
                        progressStep = compressionProgressStep,
                        result = compressionResult,
                        onRunCompress = { opts -> viewModel.runPdfCompression(opts) },
                        onShareCompressed = { res ->
                            shareLocalFile(res.outputFilePath, "application/pdf")
                        },
                        onSaveCopyToLibrary = {
                            viewModel.saveCompressedCopyToLibrary()
                        },
                        onReplaceOriginal = {
                            viewModel.replaceTargetWithCompressed()
                        },
                        onSaveToDevice = { res ->
                            pendingCompressedExportPath = res.outputFilePath
                            exportCompressedPdfLauncher.launch(res.suggestedFileName)
                        },
                        onDismiss = { viewModel.dismissCompressionUtility() }
                    )
                }

                securityTargetDoc?.let { targetDoc ->
                    PdfSecuritySheet(
                        document = targetDoc,
                        status = securityStatus,
                        isInspecting = isInspectingSecurity,
                        isProcessing = isUpdatingSecurity,
                        errorMessage = securityErrorMessage,
                        actionResult = securityActionResult,
                        onApplyOpenPassword = { opts, currentPwd, saveAsCopy ->
                            viewModel.applyOpenPassword(opts, currentPwd, saveAsCopy)
                        },
                        onRemoveOpenPassword = { currentPwd, saveAsCopy ->
                            viewModel.removeOpenPassword(currentPwd, saveAsCopy)
                        },
                        onLockSessionNow = {
                            viewModel.lockSecuritySessionForTarget {
                                navController.popBackStack(ROUTE_LIBRARY, inclusive = false)
                            }
                        },
                        onShareResult = { res ->
                            shareLocalFile(res.outputFilePath, "application/pdf")
                        },
                        onExportResultToDevice = { res ->
                            pendingSecurityExportPath = res.outputFilePath
                            exportSecurityPdfLauncher.launch(res.suggestedFileName)
                        },
                        onClearError = { viewModel.clearSecurityError() },
                        onDismiss = { viewModel.dismissSecurityUtility() }
                    )
                }

                unlockPromptDoc?.let { lockedDoc ->
                    PdfUnlockDialog(
                        document = lockedDoc,
                        isVerifying = isUnlockingPdf,
                        errorMessage = unlockErrorMessage,
                        onUnlock = { pwd -> viewModel.submitUnlockPassword(pwd) },
                        onDismiss = { viewModel.dismissUnlockDialog() }
                    )
                }
            }
        }
    }

    private fun extractPdfUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
    }
}
