package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.PdfDocumentEngine
import com.example.ui.theme.StudioMonoFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtractPagesDialog(
    documentName: String,
    pageCount: Int,
    currentPageIndex: Int,
    thumbnails: Map<Int, Bitmap> = emptyMap(),
    loadThumbnail: (suspend (Int) -> Bitmap?)? = null,
    onDismiss: () -> Unit,
    onSaveToDevice: (pageIndices: List<Int>, suggestedFileName: String) -> Unit,
    onSaveToLibrary: (pageIndices: List<Int>, fileName: String) -> Unit
) {
    val safePageCount = pageCount.coerceAtLeast(1)
    val safeCurrent = currentPageIndex.coerceIn(0, safePageCount - 1)
    val baseName = remember(documentName) {
        documentName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "document" }
    }

    var rangeInput by remember(safeCurrent, safePageCount) {
        mutableStateOf("${safeCurrent + 1}")
    }
    var fileNameInput by remember(baseName) {
        mutableStateOf("${baseName}_extracted.pdf")
    }

    val parseResult = remember(rangeInput, safePageCount) {
        PdfDocumentEngine.parsePageRangeSpec(rangeInput, safePageCount)
    }
    val selectedIndices = parseResult.getOrNull().orEmpty()
    val selectedSet = remember(selectedIndices) { selectedIndices.toSet() }
    val errorText = parseResult.exceptionOrNull()?.message

    fun updateSelection(indices: List<Int>) {
        rangeInput = PdfDocumentEngine.formatPageRangeSpec(indices)
    }

    fun resolvedFileName(): String {
        val raw = fileNameInput.trim().ifBlank { "${baseName}_extracted.pdf" }
        return if (raw.endsWith(".pdf", ignoreCase = true)) raw else "$raw.pdf"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.ContentCut,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text("Extract Pages as New PDF")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Choose specific pages from \"$documentName\" ($safePageCount total) to export into a standalone PDF.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = rangeInput,
                    onValueChange = { rangeInput = it },
                    label = { Text("Pages or ranges (e.g. 1, 3-5)") },
                    supportingText = {
                        if (errorText != null && rangeInput.isNotBlank()) {
                            Text(
                                text = errorText,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else if (selectedIndices.isNotEmpty()) {
                            Text(
                                text = "Selected ${selectedIndices.size} page${if (selectedIndices.size == 1) "" else "s"}: " +
                                    selectedIndices.joinToString(", ") { "${it + 1}" },
                                fontFamily = StudioMonoFamily,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text("Tap pages below or type a range")
                        }
                    },
                    isError = errorText != null && rangeInput.isNotBlank(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("extract_pages_range_input")
                )

                // Quick presets
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedIndices == listOf(safeCurrent),
                        onClick = { updateSelection(listOf(safeCurrent)) },
                        label = { Text("Page ${safeCurrent + 1}") },
                        modifier = Modifier.testTag("extract_preset_current")
                    )
                    if (safePageCount > 1) {
                        FilterChip(
                            selected = selectedIndices.size == safePageCount,
                            onClick = { updateSelection((0 until safePageCount).toList()) },
                            label = { Text("All") },
                            modifier = Modifier.testTag("extract_preset_all")
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                updateSelection((0 until safePageCount).filter { (it + 1) % 2 == 1 })
                            },
                            label = { Text("Odd") },
                            modifier = Modifier.testTag("extract_preset_odd")
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                updateSelection((0 until safePageCount).filter { (it + 1) % 2 == 0 })
                            },
                            label = { Text("Even") },
                            modifier = Modifier.testTag("extract_preset_even")
                        )
                    }
                    if (rangeInput.isNotBlank()) {
                        FilterChip(
                            selected = false,
                            onClick = { rangeInput = "" },
                            label = { Text("Clear") },
                            modifier = Modifier.testTag("extract_preset_clear")
                        )
                    }
                }

                // Tappable page number selector grid
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = 148.dp)
                        .testTag("extract_pages_selector_grid")
                ) {
                    items(safePageCount) { pageIdx ->
                        val checked = pageIdx in selectedSet
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (checked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val next = if (checked) {
                                        selectedIndices.filterNot { it == pageIdx }
                                    } else {
                                        (selectedIndices + pageIdx).distinct().sorted()
                                    }
                                    updateSelection(next)
                                }
                                .testTag("extract_page_chip_${pageIdx + 1}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                            ) {
                                Text(
                                    text = "${pageIdx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                                    color = if (checked) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }

                ExtractPagesLivePreviewStrip(
                    selectedIndices = selectedIndices,
                    thumbnails = thumbnails,
                    loadThumbnail = loadThumbnail
                )

                OutlinedTextField(
                    value = fileNameInput,
                    onValueChange = { fileNameInput = it },
                    label = { Text("New PDF filename") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("extract_pages_filename_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (selectedIndices.isNotEmpty()) {
                                onSaveToLibrary(selectedIndices, resolvedFileName())
                            }
                        },
                        enabled = selectedIndices.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("extract_save_library_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("To Library", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = {
                            if (selectedIndices.isNotEmpty()) {
                                onSaveToDevice(selectedIndices, resolvedFileName())
                            }
                        },
                        enabled = selectedIndices.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("extract_save_device_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Save PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("extract_cancel_btn")
            ) {
                Text("Close")
            }
        }
    )
}
