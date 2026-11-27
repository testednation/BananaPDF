package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.PdfNUpEngine
import com.example.model.ExtractedImageResource
import com.example.model.NUpConfig
import com.example.model.NUpFlowOrder
import com.example.model.NUpGenerationResult
import com.example.model.NUpMode
import com.example.model.NUpOrientation
import com.example.model.NUpPageSize
import com.example.model.PhotoScaleMode
import com.example.model.SavedQuickActionType
import com.example.model.SavedRepeatableAction
import com.example.model.WorkspaceDocument
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NUpComposerScreen(
    activeDoc: WorkspaceDocument?,
    documents: List<WorkspaceDocument>,
    currentPageIndex: Int,
    extractedImages: List<ExtractedImageResource>,
    config: NUpConfig,
    selectedPhotoPath: String?,
    previewBitmap: Bitmap?,
    isUpdatingPreview: Boolean,
    isGenerating: Boolean,
    generationProgress: Float,
    latestResult: NUpGenerationResult?,
    savedActions: List<SavedRepeatableAction>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSelectSourceDocument: (WorkspaceDocument) -> Unit,
    onUpdateConfig: ((NUpConfig) -> NUpConfig) -> Unit,
    onRefreshPreview: () -> Unit,
    onPickPhoto: () -> Unit,
    onUseExtractedImage: (String) -> Unit,
    onGeneratePdf: () -> Unit,
    onGenerateAndPrintPdf: () -> Unit = {},
    onOpenGeneratedPdf: (WorkspaceDocument) -> Unit,
    onPrintGeneratedPdf: (WorkspaceDocument) -> Unit = {},
    onShareGeneratedPdf: (WorkspaceDocument) -> Unit,
    onExportGeneratedPdf: (WorkspaceDocument) -> Unit,
    onSaveCurrentAsAction: (name: String) -> Unit,
    onSaveQuickWorkflowAction: (name: String, type: SavedQuickActionType, compressionPreset: String?) -> Unit,
    onLoadSavedAction: (SavedRepeatableAction) -> Unit,
    onRunSavedAction: (SavedRepeatableAction) -> Unit,
    onDeleteSavedAction: (String) -> Unit
) {
    BackHandler { onBack() }

    // 0 = PDF N-Up, 1 = Repeat Photo, 2 = Saved Actions
    var sectionIndex by remember {
        mutableIntStateOf(if (config.mode == NUpMode.REPEAT_PHOTO) 1 else 0)
    }
    LaunchedEffect(config.mode) {
        if (sectionIndex != 2) {
            sectionIndex = if (config.mode == NUpMode.REPEAT_PHOTO) 1 else 0
        }
    }
    var showSaveActionDialog by remember { mutableStateOf(false) }
    var actionNameInput by remember { mutableStateOf("") }

    LaunchedEffect(activeDoc?.id, currentPageIndex, selectedPhotoPath) {
        onRefreshPreview()
    }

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
                            .testTag("nup_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "N-Up & Repeat Photo Studio",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (config.mode == NUpMode.REPEAT_PHOTO) {
                                "Tile photo ${config.columns}×${config.rows} on ${config.pageSize.label}"
                            } else {
                                activeDoc?.displayName ?: "Select a PDF or switch to Repeat Photo"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    val canPrintNow = when (config.mode) {
                        NUpMode.PDF_PAGES_NUP -> activeDoc != null
                        NUpMode.REPEAT_PHOTO -> !selectedPhotoPath.isNullOrBlank()
                    }
                    IconButton(
                        onClick = {
                            val existing = latestResult?.outputDocument
                            if (existing != null) {
                                onPrintGeneratedPdf(existing)
                            } else {
                                onGenerateAndPrintPdf()
                            }
                        },
                        enabled = !isGenerating && canPrintNow,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("nup_print_top_btn")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = "Build and print sheet")
                    }
                    IconButton(
                        onClick = {
                            actionNameInput = suggestActionName(config)
                            showSaveActionDialog = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("nup_save_action_top_btn")
                    ) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save setup as repeatable action")
                    }
                }
            )
        },
        bottomBar = {
            if (sectionIndex != 2) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                actionNameInput = suggestActionName(config)
                                showSaveActionDialog = true
                            },
                            enabled = !isGenerating,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nup_save_action_btn")
                        ) {
                            Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Action")
                        }

                        val canGenerate = when (config.mode) {
                            NUpMode.PDF_PAGES_NUP -> activeDoc != null
                            NUpMode.REPEAT_PHOTO -> !selectedPhotoPath.isNullOrBlank()
                        }

                        Button(
                            onClick = onGeneratePdf,
                            enabled = !isGenerating && canGenerate,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("nup_generate_pdf_btn")
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Building PDF…")
                            } else {
                                Icon(Icons.Outlined.GridOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (config.mode == NUpMode.REPEAT_PHOTO) {
                                        "Create Photo Sheet PDF"
                                    } else {
                                        "Create ${config.columns}×${config.rows} N-Up PDF"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Mode Switcher Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        SegmentedButton(
                            selected = sectionIndex == 0,
                            onClick = {
                                sectionIndex = 0
                                if (config.mode != NUpMode.PDF_PAGES_NUP) {
                                    onUpdateConfig { it.copy(mode = NUpMode.PDF_PAGES_NUP) }
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(0, 3),
                            icon = { Icon(Icons.Outlined.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("nup_mode_pdf_tab")
                        ) {
                            Text("PDF N-Up", maxLines = 1)
                        }
                        SegmentedButton(
                            selected = sectionIndex == 1,
                            onClick = {
                                sectionIndex = 1
                                if (config.mode != NUpMode.REPEAT_PHOTO) {
                                    onUpdateConfig { it.copy(mode = NUpMode.REPEAT_PHOTO) }
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(1, 3),
                            icon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("nup_mode_photo_tab")
                        ) {
                            Text("Repeat Photo", maxLines = 1)
                        }
                        SegmentedButton(
                            selected = sectionIndex == 2,
                            onClick = { sectionIndex = 2 },
                            shape = SegmentedButtonDefaults.itemShape(2, 3),
                            icon = { Icon(Icons.Outlined.Repeat, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("nup_mode_actions_tab")
                        ) {
                            Text("Actions (${savedActions.size})", maxLines = 1)
                        }
                    }

                    if (isGenerating) {
                        LinearProgressIndicator(
                            progress = { generationProgress.coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (sectionIndex == 2) {
                SavedActionsTabContent(
                    savedActions = savedActions,
                    onLoadIntoPreview = { action ->
                        onLoadSavedAction(action)
                        sectionIndex = if (action.nupConfig?.mode == NUpMode.REPEAT_PHOTO) 1 else 0
                    },
                    onRunNow = onRunSavedAction,
                    onDelete = onDeleteSavedAction,
                    onSaveQuickWorkflow = onSaveQuickWorkflowAction
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 760.dp

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.05f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                LiveSheetPreviewCard(
                                    config = config,
                                    previewBitmap = previewBitmap,
                                    isUpdating = isUpdatingPreview,
                                    modifier = Modifier.weight(1f)
                                )
                                latestResult?.let { res ->
                                    GeneratedPdfBanner(
                                        result = res,
                                        onOpen = { onOpenGeneratedPdf(res.outputDocument) },
                                        onPrint = { onPrintGeneratedPdf(res.outputDocument) },
                                        onShare = { onShareGeneratedPdf(res.outputDocument) },
                                        onExport = { onExportGeneratedPdf(res.outputDocument) }
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                ComposerControlsPanel(
                                    isPhotoMode = sectionIndex == 1,
                                    activeDoc = activeDoc,
                                    documents = documents,
                                    currentPageIndex = currentPageIndex,
                                    extractedImages = extractedImages,
                                    config = config,
                                    selectedPhotoPath = selectedPhotoPath,
                                    onSelectSourceDocument = onSelectSourceDocument,
                                    onUpdateConfig = onUpdateConfig,
                                    onPickPhoto = onPickPhoto,
                                    onUseExtractedImage = onUseExtractedImage,
                                    onSwitchToPhotoMode = {
                                        sectionIndex = 1
                                        onUpdateConfig { it.copy(mode = NUpMode.REPEAT_PHOTO) }
                                    },
                                    onSwitchToPdfMode = { repeatSingle ->
                                        sectionIndex = 0
                                        onUpdateConfig {
                                            it.copy(
                                                mode = NUpMode.PDF_PAGES_NUP,
                                                repeatSinglePdfPage = repeatSingle
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            LiveSheetPreviewCard(
                                config = config,
                                previewBitmap = previewBitmap,
                                isUpdating = isUpdatingPreview,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 230.dp, max = 330.dp)
                            )

                            latestResult?.let { res ->
                                GeneratedPdfBanner(
                                    result = res,
                                    onOpen = { onOpenGeneratedPdf(res.outputDocument) },
                                    onPrint = { onPrintGeneratedPdf(res.outputDocument) },
                                    onShare = { onShareGeneratedPdf(res.outputDocument) },
                                    onExport = { onExportGeneratedPdf(res.outputDocument) }
                                )
                            }

                            ComposerControlsPanel(
                                isPhotoMode = sectionIndex == 1,
                                activeDoc = activeDoc,
                                documents = documents,
                                currentPageIndex = currentPageIndex,
                                extractedImages = extractedImages,
                                config = config,
                                selectedPhotoPath = selectedPhotoPath,
                                onSelectSourceDocument = onSelectSourceDocument,
                                onUpdateConfig = onUpdateConfig,
                                onPickPhoto = onPickPhoto,
                                onUseExtractedImage = onUseExtractedImage,
                                onSwitchToPhotoMode = {
                                    sectionIndex = 1
                                    onUpdateConfig { it.copy(mode = NUpMode.REPEAT_PHOTO) }
                                },
                                onSwitchToPdfMode = { repeatSingle ->
                                    sectionIndex = 0
                                    onUpdateConfig {
                                        it.copy(
                                            mode = NUpMode.PDF_PAGES_NUP,
                                            repeatSinglePdfPage = repeatSingle
                                        )
                                    }
                                }
                            )

                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    if (showSaveActionDialog) {
        AlertDialog(
            onDismissRequest = { showSaveActionDialog = false },
            title = { Text("Save Repeatable Action") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Save this ${if (config.mode == NUpMode.REPEAT_PHOTO) "Repeat Photo" else "N-Up PDF"} layout (${config.columns}×${config.rows}, ${config.pageSize.label}, ${config.orientation.label}) so you can repeat it in one tap in the future.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = actionNameInput,
                        onValueChange = { actionNameInput = it },
                        label = { Text("Action name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_action_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveActionDialog = false
                        onSaveCurrentAsAction(actionNameInput)
                    },
                    modifier = Modifier.testTag("confirm_save_action_btn")
                ) {
                    Text("Save Action")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveActionDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun LiveSheetPreviewCard(
    config: NUpConfig,
    previewBitmap: Bitmap?,
    isUpdating: Boolean,
    modifier: Modifier = Modifier
) {
    val (sheetW, sheetH) = remember(config.pageSize, config.orientation) {
        PdfNUpEngine.resolveSheetDimensionsPt(config)
    }
    val aspect = (sheetW / sheetH.coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .testTag("nup_live_preview_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "LIVE SHEET PREVIEW",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (isUpdating) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = "${config.columns}×${config.rows} • ${config.pageSize.label} • ${config.orientation.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (previewBitmap != null && !previewBitmap.isRecycled) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Live ${config.columns} by ${config.rows} layout preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun GeneratedPdfBanner(
    result: NUpGenerationResult,
    onOpen: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nup_generated_result_banner")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = result.summaryMessage,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpen,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("nup_open_result_btn")
                ) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Open")
                }
                FilledTonalButton(
                    onClick = onPrint,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("nup_print_result_btn")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Print")
                }
                FilledTonalButton(
                    onClick = onShare,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("nup_share_result_btn")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Share")
                }
                OutlinedButton(
                    onClick = onExport,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("nup_export_result_btn")
                ) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Save")
                }
            }
        }
    }
}

@Composable
private fun ComposerControlsPanel(
    isPhotoMode: Boolean,
    activeDoc: WorkspaceDocument?,
    documents: List<WorkspaceDocument>,
    currentPageIndex: Int,
    extractedImages: List<ExtractedImageResource>,
    config: NUpConfig,
    selectedPhotoPath: String?,
    onSelectSourceDocument: (WorkspaceDocument) -> Unit,
    onUpdateConfig: ((NUpConfig) -> NUpConfig) -> Unit,
    onPickPhoto: () -> Unit,
    onUseExtractedImage: (String) -> Unit,
    onSwitchToPhotoMode: () -> Unit,
    onSwitchToPdfMode: (repeatSinglePage: Boolean) -> Unit
) {
    // Unified N-Up Content Source selector so Repeat Photo is directly integrated inside N-Up
    ControlSectionCard(title = "N-Up Content Source") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !isPhotoMode && !config.repeatSinglePdfPage,
                onClick = { onSwitchToPdfMode(false) },
                leadingIcon = {
                    Icon(Icons.Outlined.GridOn, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("PDF Pages") },
                modifier = Modifier.testTag("nup_inline_pdf_pages_chip")
            )
            FilterChip(
                selected = !isPhotoMode && config.repeatSinglePdfPage,
                onClick = { onSwitchToPdfMode(true) },
                leadingIcon = {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Repeat PDF Page") },
                modifier = Modifier.testTag("nup_inline_repeat_pdf_chip")
            )
            FilterChip(
                selected = isPhotoMode,
                onClick = {
                    onSwitchToPhotoMode()
                    if (selectedPhotoPath.isNullOrBlank()) {
                        onPickPhoto()
                    }
                },
                leadingIcon = {
                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Repeat Photo") },
                modifier = Modifier.testTag("nup_inline_repeat_photo_chip")
            )
        }
    }

    if (isPhotoMode) {
        // Photo Picker Card
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Source Photo", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (selectedPhotoPath.isNullOrBlank()) {
                                "Pick any photo to tile cleanly across the page"
                            } else {
                                "Photo ready • Adjust grid, scale & cut marks live"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = onPickPhoto,
                        modifier = Modifier.testTag("nup_pick_photo_btn")
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (selectedPhotoPath == null) "Pick Photo" else "Change")
                    }
                }

                if (extractedImages.isNotEmpty()) {
                    Text(
                        text = "Or reuse an image from the active PDF:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(extractedImages.filter { it.cachedFilePath != null }, key = { it.id }) { img ->
                            AssistChip(
                                onClick = { img.cachedFilePath?.let(onUseExtractedImage) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                label = { Text("${img.name} (${img.widthPx}×${img.heightPx})") }
                            )
                        }
                    }
                }
            }
        }

        // Photo Grid Presets
        ControlSectionCard(title = "Quick Photo Sheet Presets") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val presets = listOf(
                    Triple("2×2 Wallet", 2, 2),
                    Triple("2×3 Passport", 2, 3),
                    Triple("3×3 Grid", 3, 3),
                    Triple("4×4 Stickers", 4, 4),
                    Triple("1×2 Half Sheet", 1, 2)
                )
                presets.forEach { (label, c, r) ->
                    FilterChip(
                        selected = config.columns == c && config.rows == r,
                        onClick = {
                            onUpdateConfig {
                                it.copy(
                                    columns = c,
                                    rows = r,
                                    repeatCount = 0,
                                    drawCutMarks = true
                                )
                            }
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("photo_preset_${c}x${r}")
                    )
                }
            }
        }
    } else {
        // Source PDF Picker (if multiple docs exist)
        if (documents.isNotEmpty()) {
            ControlSectionCard(title = "Source PDF") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    documents.forEach { doc ->
                        FilterChip(
                            selected = activeDoc?.id == doc.id,
                            onClick = { onSelectSourceDocument(doc) },
                            label = {
                                Text(
                                    text = "${doc.displayName} (${doc.pageCount}p)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("nup_source_doc_${doc.id}")
                        )
                    }
                }
            }
        }

        // PDF N-Up Presets
        ControlSectionCard(title = "N-Up Presets") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !config.repeatSinglePdfPage && config.columns == 2 && config.rows == 1,
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                columns = 2,
                                rows = 1,
                                orientation = NUpOrientation.LANDSCAPE,
                                repeatSinglePdfPage = false
                            )
                        }
                    },
                    label = { Text("2-Up Landscape") },
                    modifier = Modifier.testTag("nup_preset_2up")
                )
                FilterChip(
                    selected = !config.repeatSinglePdfPage && config.columns == 2 && config.rows == 2,
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                columns = 2,
                                rows = 2,
                                orientation = NUpOrientation.PORTRAIT,
                                repeatSinglePdfPage = false
                            )
                        }
                    },
                    label = { Text("4-Up (2×2)") },
                    modifier = Modifier.testTag("nup_preset_4up")
                )
                FilterChip(
                    selected = !config.repeatSinglePdfPage && config.columns == 2 && config.rows == 3,
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                columns = 2,
                                rows = 3,
                                orientation = NUpOrientation.PORTRAIT,
                                repeatSinglePdfPage = false
                            )
                        }
                    },
                    label = { Text("6-Up (2×3)") },
                    modifier = Modifier.testTag("nup_preset_6up")
                )
                FilterChip(
                    selected = !config.repeatSinglePdfPage && config.columns == 3 && config.rows == 3,
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                columns = 3,
                                rows = 3,
                                orientation = NUpOrientation.PORTRAIT,
                                repeatSinglePdfPage = false
                            )
                        }
                    },
                    label = { Text("9-Up (3×3)") },
                    modifier = Modifier.testTag("nup_preset_9up")
                )
                FilterChip(
                    selected = config.repeatSinglePdfPage && config.columns == 2 && config.rows == 2,
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                columns = 2,
                                rows = 2,
                                repeatSinglePdfPage = true,
                                repeatCount = 0,
                                drawCutMarks = true
                            )
                        }
                    },
                    label = { Text("Repeat P${currentPageIndex + 1} (4×)") },
                    modifier = Modifier.testTag("nup_preset_repeat_page")
                )
            }
        }
    }

    // Grid Geometry & Sheet Options
    ControlSectionCard(title = "Grid & Sheet Geometry") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepperControl(
                label = "Columns",
                value = config.columns,
                min = 1,
                max = 6,
                tagPrefix = "nup_cols",
                onChange = { next ->
                    onUpdateConfig { it.copy(columns = next, repeatCount = 0) }
                }
            )
            StepperControl(
                label = "Rows",
                value = config.rows,
                min = 1,
                max = 8,
                tagPrefix = "nup_rows",
                onChange = { next ->
                    onUpdateConfig { it.copy(rows = next, repeatCount = 0) }
                }
            )
        }

        if (isPhotoMode || config.repeatSinglePdfPage) {
            val maxCopies = config.cellsPerSheet
            val currentCopies = config.effectiveRepeatCount
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Copies on Sheet", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "$currentCopies / $maxCopies cells",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = currentCopies.toFloat(),
                    onValueChange = { v ->
                        val rounded = v.roundToInt().coerceIn(1, maxCopies)
                        onUpdateConfig { it.copy(repeatCount = if (rounded == maxCopies) 0 else rounded) }
                    },
                    valueRange = 1f..maxCopies.toFloat().coerceAtLeast(1f),
                    steps = (maxCopies - 2).coerceAtLeast(0),
                    modifier = Modifier.testTag("nup_copies_slider")
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NUpPageSize.entries.forEach { size ->
                FilterChip(
                    selected = config.pageSize == size,
                    onClick = { onUpdateConfig { it.copy(pageSize = size) } },
                    label = { Text(size.label) },
                    modifier = Modifier.testTag("nup_size_${size.name.lowercase()}")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NUpOrientation.entries.forEach { orient ->
                FilterChip(
                    selected = config.orientation == orient,
                    onClick = { onUpdateConfig { it.copy(orientation = orient) } },
                    label = { Text(orient.label) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nup_orient_${orient.name.lowercase()}")
                )
            }
        }

        if (isPhotoMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhotoScaleMode.entries.forEach { mode ->
                    FilterChip(
                        selected = config.photoScaleMode == mode,
                        onClick = { onUpdateConfig { it.copy(photoScaleMode = mode) } },
                        label = { Text(mode.label) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("photo_scale_${mode.name.lowercase()}")
                    )
                }
                FilledTonalButton(
                    onClick = {
                        onUpdateConfig { it.copy(photoRotationDegrees = (it.photoRotationDegrees + 90) % 360) }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("photo_rotate_90_btn")
                ) {
                    Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate photo 90 degrees", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("${config.photoRotationDegrees}°")
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NUpFlowOrder.entries.forEach { order ->
                    FilterChip(
                        selected = config.flowOrder == order,
                        onClick = { onUpdateConfig { it.copy(flowOrder = order) } },
                        label = { Text(order.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Page Margin", style = MaterialTheme.typography.labelLarge)
                Text("${config.marginPt.roundToInt()} pt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = config.marginPt,
                onValueChange = { v -> onUpdateConfig { it.copy(marginPt = v) } },
                valueRange = 0f..64f,
                modifier = Modifier.testTag("nup_margin_slider")
            )
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Cell Gutter Spacing", style = MaterialTheme.typography.labelLarge)
                Text("${config.gutterPt.roundToInt()} pt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = config.gutterPt,
                onValueChange = { v -> onUpdateConfig { it.copy(gutterPt = v) } },
                valueRange = 0f..40f,
                modifier = Modifier.testTag("nup_gutter_slider")
            )
        }

        HorizontalDivider()

        if (!isPhotoMode) {
            ToggleOptionRow(
                title = "Repeat Current Page (${currentPageIndex + 1}) Across Sheet",
                subtitle = "Tiles copies of page ${currentPageIndex + 1} instead of sequential pages",
                checked = config.repeatSinglePdfPage,
                tag = "nup_repeat_page_switch",
                onCheckedChange = { checked -> onUpdateConfig { it.copy(repeatSinglePdfPage = checked) } }
            )
        }

        ToggleOptionRow(
            title = "Draw Cell Borders",
            subtitle = "Hairline guide border around each cell",
            checked = config.drawCellBorders,
            tag = "nup_borders_switch",
            onCheckedChange = { checked -> onUpdateConfig { it.copy(drawCellBorders = checked) } }
        )

        ToggleOptionRow(
            title = "Draw Trim / Cut Marks",
            subtitle = "Corner crop guides for cutting printed sheets",
            checked = config.drawCutMarks,
            tag = "nup_cut_marks_switch",
            onCheckedChange = { checked -> onUpdateConfig { it.copy(drawCutMarks = checked) } }
        )
    }
}

@Composable
private fun SavedActionsTabContent(
    savedActions: List<SavedRepeatableAction>,
    onLoadIntoPreview: (SavedRepeatableAction) -> Unit,
    onRunNow: (SavedRepeatableAction) -> Unit,
    onDelete: (String) -> Unit,
    onSaveQuickWorkflow: (String, SavedQuickActionType, String?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Saved Actions to Repeat",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Reuse your favorite N-Up layouts, photo grids, compression presets, and OCR workflows in one tap.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (savedActions.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Repeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                    Text("No saved actions yet", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Configure an N-Up or Repeat Photo layout and tap \"Save Action\", or add a quick workflow shortcut below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            savedActions.forEach { action ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                        .testTag("saved_action_card_${action.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(action.name, style = MaterialTheme.typography.titleSmall)
                                val detail = action.nupConfig?.let { c ->
                                    "${c.columns}×${c.rows} • ${c.pageSize.label} • ${c.orientation.label}" +
                                        if (c.drawCutMarks) " • Cut Marks" else ""
                                } ?: action.compressionPresetName?.let { "Preset: $it" }
                                    ?: action.actionType.label
                                Text(
                                    text = "$detail • Ran ${action.runCount}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDelete(action.id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("delete_action_${action.id}")
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete action ${action.name}")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (action.nupConfig != null) {
                                OutlinedButton(
                                    onClick = { onLoadIntoPreview(action) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Load Preview")
                                }
                            }
                            Button(
                                onClick = { onRunNow(action) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("run_action_${action.id}")
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Repeat")
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        Text(
            text = "Add Quick Workflow Action",
            style = MaterialTheme.typography.titleSmall
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(
                onClick = {
                    onSaveQuickWorkflow("Balanced Compress PDF", SavedQuickActionType.COMPRESS_PDF, "BALANCED")
                },
                leadingIcon = { Icon(Icons.Outlined.Compress, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("+ Compress (Balanced)") },
                modifier = Modifier.testTag("add_quick_compress_action")
            )
            AssistChip(
                onClick = {
                    onSaveQuickWorkflow("OCR Entire PDF", SavedQuickActionType.OCR_ALL_PAGES, null)
                },
                leadingIcon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("+ OCR All Pages") },
                modifier = Modifier.testTag("add_quick_ocr_action")
            )
        }

        Spacer(Modifier.navigationBarsPadding().height(16.dp))
    }
}

@Composable
private fun ControlSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun StepperControl(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    tagPrefix: String,
    onChange: (Int) -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onChange((value - 1).coerceAtLeast(min)) },
                enabled = value > min,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${tagPrefix}_dec")
            ) {
                Icon(Icons.Outlined.Remove, contentDescription = "Decrease $label")
            }
            Text(
                text = "$value",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            IconButton(
                onClick = { onChange((value + 1).coerceAtMost(max)) },
                enabled = value < max,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${tagPrefix}_inc")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Increase $label")
            }
        }
    }
}

@Composable
private fun ToggleOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

private fun suggestActionName(config: NUpConfig): String {
    return if (config.mode == NUpMode.REPEAT_PHOTO) {
        "${config.columns}×${config.rows} Photo Grid (${config.pageSize.label})"
    } else if (config.repeatSinglePdfPage) {
        "${config.columns}×${config.rows} Repeat Page (${config.pageSize.label})"
    } else {
        "${config.columns}×${config.rows} N-Up (${config.orientation.label})"
    }
}
