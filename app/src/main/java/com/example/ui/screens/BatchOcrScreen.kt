package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BatchOcrDocumentItem
import com.example.model.BatchOcrOptions
import com.example.model.BatchOcrSessionState
import com.example.model.WorkspaceDocument
import com.example.ui.components.BatchOcrDocumentQueueCard
import com.example.ui.components.BatchOcrOptionsCard
import com.example.ui.components.BatchOcrProgressBanner
import com.example.ui.components.BatchOcrResultTextSheet
import com.example.ui.theme.StudioMonoFamily
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchOcrScreen(
    documents: List<WorkspaceDocument>,
    selectedDocIds: Set<String>,
    batchState: BatchOcrSessionState,
    isImporting: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onPickMultiplePdfs: () -> Unit,
    onToggleSelectDoc: (String) -> Unit,
    onSelectAllDocs: () -> Unit,
    onClearSelection: () -> Unit,
    onUnlockLockedDoc: (WorkspaceDocument) -> Unit,
    onUpdateOptions: ((BatchOcrOptions) -> BatchOcrOptions) -> Unit,
    onStartBatchOcr: () -> Unit,
    onRetryFailedOcr: () -> Unit,
    onCancelBatchOcr: () -> Unit,
    onResetBatchResults: () -> Unit,
    onOpenDocument: (WorkspaceDocument) -> Unit,
    onExportItemTxt: (suggestedFileName: String, text: String) -> Unit,
    onShareItemPdf: (filePath: String) -> Unit,
    onExportAllTxt: () -> Unit,
    onExportBatchZip: () -> Unit,
    onShareBatchZip: () -> Unit,
    onCopiedToast: (String) -> Unit,
    buildCombinedText: () -> String
) {
    val clipboard = LocalClipboardManager.current
    var inspectingItem by remember { mutableStateOf<BatchOcrDocumentItem?>(null) }

    val selectedCount = documents.count { selectedDocIds.contains(it.id) }
    val selectedTotalPages = documents
        .filter { selectedDocIds.contains(it.id) }
        .sumOf { it.pageCount.coerceAtLeast(0) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Batch OCR",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = if (batchState.isRunning) {
                                "Processing ${batchState.completedCount}/${batchState.totalDocuments} PDFs with ML Kit"
                            } else {
                                "$selectedCount selected • $selectedTotalPages page${if (selectedTotalPages == 1) "" else "s"}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("batch_ocr_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = onPickMultiplePdfs,
                        enabled = !batchState.isRunning && !isImporting,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .testTag("batch_ocr_add_pdfs_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Pick PDFs")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (batchState.isRunning) {
                        Button(
                            onClick = onCancelBatchOcr,
                            enabled = !batchState.isCancelling,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("batch_ocr_bottom_cancel_btn")
                        ) {
                            Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (batchState.isCancelling) "Cancelling Batch…" else "Cancel Batch OCR")
                        }
                    } else {
                        Button(
                            onClick = onStartBatchOcr,
                            enabled = selectedCount > 0 && !isImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("batch_ocr_start_btn")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (selectedCount > 0) {
                                    "Run ML Kit OCR on $selectedCount PDF${if (selectedCount == 1) "" else "s"}"
                                } else {
                                    "Select PDFs to Start Batch OCR"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 820.dp

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1200.dp)
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            SelectionHeaderSection(
                                totalDocs = documents.size,
                                selectedCount = selectedCount,
                                enabled = !batchState.isRunning,
                                onSelectAll = onSelectAllDocs,
                                onClear = onClearSelection,
                                onPickMultiplePdfs = onPickMultiplePdfs
                            )
                        }
                        if (documents.isEmpty()) {
                            item {
                                EmptyBatchPickerCard(onPickMultiplePdfs = onPickMultiplePdfs)
                            }
                        } else {
                            items(documents, key = { it.id }) { doc ->
                                SelectablePdfRowCard(
                                    doc = doc,
                                    selected = selectedDocIds.contains(doc.id),
                                    enabled = !batchState.isRunning,
                                    onToggle = { onToggleSelectDoc(doc.id) },
                                    onUnlock = { onUnlockLockedDoc(doc) }
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            BatchOcrOptionsCard(
                                options = batchState.options,
                                enabled = !batchState.isRunning,
                                onUpdateOptions = onUpdateOptions
                            )
                        }
                        if (batchState.hasResults) {
                            item {
                                BatchOcrProgressBanner(
                                    state = batchState,
                                    onCancelBatch = onCancelBatchOcr,
                                    onRetryFailed = onRetryFailedOcr,
                                    onExportAllTxt = onExportAllTxt,
                                    onExportBatchZip = onExportBatchZip,
                                    onShareBatchZip = onShareBatchZip,
                                    onCopyAllText = {
                                        val txt = buildCombinedText()
                                        if (txt.isNotBlank()) {
                                            clipboard.setText(AnnotatedString(txt))
                                            onCopiedToast("Copied combined OCR text to clipboard.")
                                        }
                                    }
                                )
                            }
                            item {
                                QueueSectionHeader(
                                    itemCount = batchState.items.size,
                                    canReset = !batchState.isRunning,
                                    onReset = onResetBatchResults
                                )
                            }
                            items(batchState.items, key = { "queue_${it.doc.id}" }) { item ->
                                BatchOcrDocumentQueueCard(
                                    item = item,
                                    onInspectText = { inspectingItem = item },
                                    onOpenOutputPdf = { onOpenDocument(item.outputDocument ?: item.doc) },
                                    onExportItemTxt = {
                                        val base = item.doc.displayName.removeSuffix(".pdf")
                                        onExportItemTxt("${base}_ocr.txt", item.extractedText)
                                    },
                                    onShareItemPdf = {
                                        val path = item.outputDocument?.filePath ?: item.doc.filePath
                                        onShareItemPdf(path)
                                    }
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (batchState.hasResults) {
                        item {
                            BatchOcrProgressBanner(
                                state = batchState,
                                onCancelBatch = onCancelBatchOcr,
                                onRetryFailed = onRetryFailedOcr,
                                onExportAllTxt = onExportAllTxt,
                                onExportBatchZip = onExportBatchZip,
                                onShareBatchZip = onShareBatchZip,
                                onCopyAllText = {
                                    val txt = buildCombinedText()
                                    if (txt.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(txt))
                                        onCopiedToast("Copied combined OCR text to clipboard.")
                                    }
                                }
                            )
                        }

                        item {
                            QueueSectionHeader(
                                itemCount = batchState.items.size,
                                canReset = !batchState.isRunning,
                                onReset = onResetBatchResults
                            )
                        }

                        items(batchState.items, key = { "queue_${it.doc.id}" }) { item ->
                            BatchOcrDocumentQueueCard(
                                item = item,
                                onInspectText = { inspectingItem = item },
                                onOpenOutputPdf = { onOpenDocument(item.outputDocument ?: item.doc) },
                                onExportItemTxt = {
                                    val base = item.doc.displayName.removeSuffix(".pdf")
                                    onExportItemTxt("${base}_ocr.txt", item.extractedText)
                                },
                                onShareItemPdf = {
                                    val path = item.outputDocument?.filePath ?: item.doc.filePath
                                    onShareItemPdf(path)
                                }
                            )
                        }
                    }

                    item {
                        BatchOcrOptionsCard(
                            options = batchState.options,
                            enabled = !batchState.isRunning,
                            onUpdateOptions = onUpdateOptions
                        )
                    }

                    item {
                        SelectionHeaderSection(
                            totalDocs = documents.size,
                            selectedCount = selectedCount,
                            enabled = !batchState.isRunning,
                            onSelectAll = onSelectAllDocs,
                            onClear = onClearSelection,
                            onPickMultiplePdfs = onPickMultiplePdfs
                        )
                    }

                    if (documents.isEmpty()) {
                        item {
                            EmptyBatchPickerCard(onPickMultiplePdfs = onPickMultiplePdfs)
                        }
                    } else {
                        items(documents, key = { it.id }) { doc ->
                            SelectablePdfRowCard(
                                doc = doc,
                                selected = selectedDocIds.contains(doc.id),
                                enabled = !batchState.isRunning,
                                onToggle = { onToggleSelectDoc(doc.id) },
                                onUnlock = { onUnlockLockedDoc(doc) }
                            )
                        }
                    }

                    item {
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    inspectingItem?.let { item ->
        BatchOcrResultTextSheet(
            item = item,
            onCopyText = { txt ->
                clipboard.setText(AnnotatedString(txt))
                onCopiedToast("Copied OCR text for ${item.doc.displayName}.")
            },
            onExportTxt = { txt ->
                val base = item.doc.displayName.removeSuffix(".pdf")
                onExportItemTxt("${base}_ocr.txt", txt)
            },
            onOpenPdf = { onOpenDocument(item.outputDocument ?: item.doc) },
            onDismiss = { inspectingItem = null }
        )
    }
}

@Composable
private fun SelectionHeaderSection(
    totalDocs: Int,
    selectedCount: Int,
    enabled: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onPickMultiplePdfs: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Select PDFs for Batch OCR",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Pick multiple PDFs from storage or check workspace files below",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onPickMultiplePdfs,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("batch_ocr_pick_multi_btn")
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Select Multiple PDFs", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            if (totalDocs > 0) {
                TextButton(
                    onClick = if (selectedCount == totalDocs) onClear else onSelectAll,
                    enabled = enabled,
                    modifier = Modifier.testTag("batch_ocr_select_all_btn")
                ) {
                    Icon(
                        imageVector = if (selectedCount == totalDocs) {
                            Icons.Outlined.CheckBoxOutlineBlank
                        } else {
                            Icons.Outlined.CheckBox
                        },
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (selectedCount == totalDocs) "Clear" else "All ($totalDocs)")
                }
            }
        }
    }
}

@Composable
private fun QueueSectionHeader(
    itemCount: Int,
    canReset: Boolean,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Batch Queue ($itemCount)",
            style = MaterialTheme.typography.titleMedium
        )
        if (canReset) {
            TextButton(
                onClick = onReset,
                modifier = Modifier.testTag("batch_ocr_clear_results_btn")
            ) {
                Text("Clear Queue")
            }
        }
    }
}

@Composable
private fun SelectablePdfRowCard(
    doc: WorkspaceDocument,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onUnlock: () -> Unit
) {
    val isLocked = doc.isPasswordProtected && !doc.isUnlockedInSession
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                if (isLocked) onUnlock() else onToggle()
            }
            .testTag("batch_ocr_doc_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Checkbox(
                checked = selected && !isLocked,
                onCheckedChange = {
                    if (isLocked) onUnlock() else onToggle()
                },
                enabled = enabled && !isLocked,
                modifier = Modifier.testTag("batch_ocr_checkbox_${doc.id}")
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sizeLabel = formatBytesCompact(doc.fileSizeBytes)
                Text(
                    text = if (isLocked) {
                        "Password protected • Tap to unlock"
                    } else {
                        "${doc.pageCount} page${if (doc.pageCount == 1) "" else "s"} • $sizeLabel"
                    },
                    fontFamily = StudioMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isLocked) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Locked PDF",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Unlock",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyBatchPickerCard(
    onPickMultiplePdfs: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DocumentScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "No PDFs in Workspace Yet",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Choose multiple PDF files from your device to run on-device ML Kit OCR across all of them in one batch.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onPickMultiplePdfs,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("batch_ocr_empty_pick_btn")
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Select Multiple PDFs")
            }
        }
    }
}

private fun formatBytesCompact(bytes: Long): String {
    return when {
        bytes < 1024L -> "${bytes} B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }
}
