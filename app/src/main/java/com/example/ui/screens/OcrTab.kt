package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.model.OcrPageResult
import com.example.model.OcrSearchMatch
import com.example.ui.components.PdfOcrSearchBar
import com.example.ui.theme.StudioMonoFamily

@Composable
fun OcrTab(
    currentPageIndex: Int,
    pageCount: Int,
    ocrResults: Map<Int, OcrPageResult>,
    isRunningOcr: Boolean,
    searchQuery: String,
    searchMatches: List<OcrSearchMatch>,
    activeSearchMatchIndex: Int,
    onSearchQueryChange: (String) -> Unit,
    onRunOcrSearch: () -> Unit,
    onSelectSearchMatch: (Int) -> Unit,
    onRunOcrCurrentPage: () -> Unit,
    onRunOcrAllPages: () -> Unit,
    onEmbedSearchableLayer: () -> Unit,
    onExportTxt: (String) -> Unit,
    onCopiedToast: () -> Unit,
    detectedFormFieldCount: Int = 0,
    isDetectingForms: Boolean = false,
    onDetectFormFields: () -> Unit = {},
    onOpenRegionOcr: () -> Unit = {},
    onOpenBatchOcr: () -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    val currentOcr = ocrResults[currentPageIndex]
    val combinedText = ocrResults.entries
        .sortedBy { it.key }
        .joinToString("\n\n") { (idx, res) ->
            "--- Page ${idx + 1} ---\n${res.fullText}"
        }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("On-Device ML Kit OCR", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Recognize scanned pages & embed invisible PDF search text",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenBatchOcr,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("ocr_open_batch_mode_btn")
                    ) {
                        Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Batch OCR", maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRunOcrCurrentPage,
                        enabled = !isRunningOcr,
                        modifier = Modifier.weight(1f).testTag("ocr_scan_page_btn")
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan Page ${currentPageIndex + 1}")
                    }

                    FilledTonalButton(
                        onClick = onRunOcrAllPages,
                        enabled = !isRunningOcr && pageCount > 0,
                        modifier = Modifier.testTag("ocr_scan_all_btn")
                    ) {
                        Text("All ($pageCount)")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenRegionOcr,
                        enabled = !isRunningOcr && pageCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_open_region_screen_btn")
                    ) {
                        Icon(Icons.Outlined.CropFree, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Select Area OCR", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = onDetectFormFields,
                        enabled = !isRunningOcr && !isDetectingForms && pageCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_detect_forms_btn")
                    ) {
                        Icon(Icons.Outlined.DynamicForm, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (detectedFormFieldCount > 0) {
                                "Forms ($detectedFormFieldCount)"
                            } else {
                                "Detect Forms"
                            },
                            maxLines = 1
                        )
                    }
                }

                if (ocrResults.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEmbedSearchableLayer,
                            enabled = !isRunningOcr && !isDetectingForms,
                            modifier = Modifier.weight(1f).testTag("ocr_embed_layer_btn")
                        ) {
                            Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Embed Searchable PDF Layer")
                        }
                        OutlinedButton(
                            onClick = {
                                val textToSave = currentOcr?.fullText?.takeIf { it.isNotBlank() } ?: combinedText
                                onExportTxt(textToSave)
                            },
                            modifier = Modifier.testTag("ocr_export_txt_btn")
                        ) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(".txt")
                        }
                    }
                }

                if (isRunningOcr || isDetectingForms) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        PdfOcrSearchBar(
            query = searchQuery,
            matches = searchMatches,
            activeMatchIndex = activeSearchMatchIndex,
            scannedPageCount = ocrResults.size,
            totalPageCount = pageCount,
            isScanning = isRunningOcr,
            scanStatusText = if (isRunningOcr) "Running ML Kit OCR across scanned pages…" else null,
            onQueryChange = onSearchQueryChange,
            onSubmitSearch = onRunOcrSearch,
            onPreviousMatch = { onSelectSearchMatch(activeSearchMatchIndex - 1) },
            onNextMatch = { onSelectSearchMatch(activeSearchMatchIndex + 1) },
            onSelectMatch = onSelectSearchMatch,
            onScanAllPages = onRunOcrAllPages,
            onClose = { onSearchQueryChange("") }
        )

        if (currentOcr == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp)
                        )
                        Text("No OCR Scan Yet for Page ${currentPageIndex + 1}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Tap Scan Page to extract text from scanned or rasterized pages (such as Page 3 of the Workshop Sample), or enable OCR Box overlay directly on the Editor canvas.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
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
                                Text(
                                    text = "Page ${currentPageIndex + 1} • ${currentOcr.blocks.size} blocks (${currentOcr.durationMs}ms)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FilledTonalButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(currentOcr.fullText))
                                        onCopiedToast()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("copy_ocr_text_btn")
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Copy")
                                }
                            }

                            SelectionContainer {
                                Text(
                                    text = currentOcr.fullText.ifBlank { "(No text detected on this page)" },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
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
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Block #${idx + 1} • (${(block.boundsNorm.left * 100).toInt()}%, ${(block.boundsNorm.top * 100).toInt()}%) • ${block.lineCount} lines",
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
