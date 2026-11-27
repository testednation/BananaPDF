package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BatchOcrDocumentItem
import com.example.model.BatchOcrItemStatus
import com.example.model.BatchOcrOptions
import com.example.model.BatchOcrPdfSaveMode
import com.example.model.BatchOcrQuality
import com.example.model.BatchOcrSessionState
import com.example.ui.theme.StudioMonoFamily
import java.util.Locale

@Composable
fun BatchOcrOptionsCard(
    options: BatchOcrOptions,
    enabled: Boolean,
    onUpdateOptions: ((BatchOcrOptions) -> BatchOcrOptions) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "OCR Processing Options",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Embed Searchable PDF Layer",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Adds invisible selectable text to each scanned PDF",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = options.embedSearchableLayer,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(embedSearchableLayer = checked) }
                    },
                    enabled = enabled,
                    modifier = Modifier.testTag("batch_ocr_embed_switch")
                )
            }

            AnimatedVisibility(visible = options.embedSearchableLayer) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Searchable PDF Output",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BatchOcrPdfSaveMode.entries.forEach { mode ->
                            FilterChip(
                                selected = options.saveMode == mode,
                                onClick = {
                                    if (enabled) onUpdateOptions { it.copy(saveMode = mode) }
                                },
                                enabled = enabled,
                                label = {
                                    Text(
                                        text = mode.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("batch_ocr_save_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = options.saveMode.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "ML Kit Scan Resolution",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BatchOcrQuality.entries.forEach { quality ->
                        FilterChip(
                            selected = options.quality == quality,
                            onClick = {
                                if (enabled) onUpdateOptions { it.copy(quality = quality) }
                            },
                            enabled = enabled,
                            label = {
                                Text(
                                    text = quality.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_ocr_quality_${quality.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = options.quality.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BatchOcrProgressBanner(
    state: BatchOcrSessionState,
    onCancelBatch: () -> Unit,
    onRetryFailed: () -> Unit,
    onExportAllTxt: () -> Unit,
    onExportBatchZip: () -> Unit,
    onShareBatchZip: () -> Unit,
    onCopyAllText: () -> Unit
) {
    val activeItem = state.items.firstOrNull { it.doc.id == state.activeDocId }
    val percent = (state.overallProgress * 100f).toInt().coerceIn(0, 100)

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (state.isRunning) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (state.isRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.outlineVariant,
                MaterialTheme.shapes.large
            )
            .testTag("batch_ocr_progress_banner")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            state.isCancelling -> "Cancelling Batch OCR…"
                            state.isRunning -> "Running On-Device ML Kit OCR"
                            state.failedCount == 0 && state.cancelledCount == 0 -> "Batch OCR Complete"
                            else -> "Batch OCR Finished (${state.completedCount}/${state.totalDocuments})"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val subtitle = when {
                        state.isRunning && activeItem != null -> {
                            val pageInfo = if (activeItem.totalPages > 0) {
                                " • Page ${activeItem.currentPage.coerceAtLeast(1)}/${activeItem.totalPages}"
                            } else {
                                ""
                            }
                            "${activeItem.doc.displayName}$pageInfo"
                        }
                        else -> "${state.completedCount} done • ${state.totalPagesScanned} pages • ${state.totalWords} words"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "$percent%",
                        fontFamily = StudioMonoFamily,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { state.overallProgress },
                modifier = Modifier.fillMaxWidth()
            )

            if (state.isRunning) {
                OutlinedButton(
                    onClick = onCancelBatch,
                    enabled = !state.isCancelling,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("batch_ocr_cancel_btn")
                ) {
                    Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isCancelling) "Stopping after current page…" else "Cancel Batch")
                }
            } else if (state.completedCount > 0 || state.hasRetryableItems) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.completedCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onExportBatchZip,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("batch_ocr_export_zip_btn")
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save ZIP", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onExportAllTxt,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("batch_ocr_export_all_txt_btn")
                            ) {
                                Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("All .txt", maxLines = 1)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onShareBatchZip,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("batch_ocr_share_zip_btn")
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share ZIP", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onCopyAllText,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("batch_ocr_copy_all_btn")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy All", maxLines = 1)
                            }
                        }
                    }

                    if (state.hasRetryableItems) {
                        FilledTonalButton(
                            onClick = onRetryFailed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("batch_ocr_retry_failed_btn")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry Unfinished (${state.failedCount + state.cancelledCount})")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BatchOcrDocumentQueueCard(
    item: BatchOcrDocumentItem,
    onInspectText: () -> Unit,
    onOpenOutputPdf: () -> Unit,
    onExportItemTxt: () -> Unit,
    onShareItemPdf: () -> Unit
) {
    val (statusColor, statusBg, statusIcon) = when (item.status) {
        BatchOcrItemStatus.QUEUED -> Triple(
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant,
            Icons.Outlined.HourglassTop
        )
        BatchOcrItemStatus.SCANNING, BatchOcrItemStatus.EMBEDDING -> Triple(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer,
            Icons.Outlined.DocumentScanner
        )
        BatchOcrItemStatus.COMPLETED -> Triple(
            Color(0xFF1B6E3A),
            Color(0xFFDDF5E6),
            Icons.Outlined.CheckCircle
        )
        BatchOcrItemStatus.FAILED -> Triple(
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer,
            Icons.Outlined.ErrorOutline
        )
        BatchOcrItemStatus.CANCELLED -> Triple(
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant,
            Icons.Outlined.Cancel
        )
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .testTag("batch_ocr_queue_item_${item.doc.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.doc.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = when (item.status) {
                            BatchOcrItemStatus.SCANNING -> "Scanning page ${item.currentPage.coerceAtLeast(1)} of ${item.totalPages.coerceAtLeast(1)}"
                            BatchOcrItemStatus.EMBEDDING -> "Embedding invisible searchable text layer…"
                            BatchOcrItemStatus.COMPLETED -> {
                                val sec = String.format(Locale.US, "%.1fs", item.durationMs / 1000f)
                                val layerTag = if (item.embeddedLines > 0) " • Searchable PDF" else ""
                                "${item.totalPages} pg • ${item.totalWords} words • $sec$layerTag"
                            }
                            BatchOcrItemStatus.FAILED, BatchOcrItemStatus.CANCELLED -> {
                                item.errorMessage ?: item.status.label
                            }
                            BatchOcrItemStatus.QUEUED -> "${item.totalPages.coerceAtLeast(item.doc.pageCount)} page(s) waiting"
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.status == BatchOcrItemStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = statusBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = item.status.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }

            if (item.status == BatchOcrItemStatus.SCANNING || item.status == BatchOcrItemStatus.EMBEDDING) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (item.status == BatchOcrItemStatus.COMPLETED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onInspectText,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_ocr_view_text_${item.doc.id}")
                    ) {
                        Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Text", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenOutputPdf,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_ocr_open_pdf_${item.doc.id}")
                    ) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onExportItemTxt,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("batch_ocr_save_txt_${item.doc.id}")
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = "Save TXT", modifier = Modifier.size(16.dp))
                    }
                    OutlinedButton(
                        onClick = onShareItemPdf,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("batch_ocr_share_pdf_${item.doc.id}")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share PDF", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchOcrResultTextSheet(
    item: BatchOcrDocumentItem,
    onCopyText: (String) -> Unit,
    onExportTxt: (String) -> Unit,
    onOpenPdf: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = item.doc.displayName,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.totalPages} page(s) • ${item.totalBlocks} text blocks • ${item.totalWords} words recognized",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onCopyText(item.extractedText) },
                    modifier = Modifier.weight(1f).testTag("batch_sheet_copy_btn")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                FilledTonalButton(
                    onClick = { onExportTxt(item.extractedText) },
                    modifier = Modifier.weight(1f).testTag("batch_sheet_save_txt_btn")
                ) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save .txt")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenPdf()
                    },
                    modifier = Modifier.testTag("batch_sheet_open_pdf_btn")
                ) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = "Open PDF", modifier = Modifier.size(16.dp))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val sortedPages = item.pageResults.entries.sortedBy { it.key }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(sortedPages, key = { it.key }) { (pageIdx, res) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Page ${pageIdx + 1} • ${res.blocks.size} blocks (${res.durationMs}ms)",
                                fontFamily = StudioMonoFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            SelectionContainer {
                                Text(
                                    text = res.fullText.trim().ifBlank { "(No text detected on this page)" },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
