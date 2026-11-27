package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AnnotationToolType
import com.example.model.PdfAnnotationItem
import com.example.model.PdfHighlightMetadataRecord
import com.example.ui.theme.StudioMonoFamily
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfHighlightMetadataSheet(
    highlights: List<PdfAnnotationItem>,
    savedMetadataById: Map<String, PdfHighlightMetadataRecord>,
    currentPage: Int,
    hasUnsavedChanges: Boolean,
    pageDimensionsPtByIndex: Map<Int, Pair<Float, Float>> = emptyMap(),
    onSelectHighlight: (PdfAnnotationItem) -> Unit,
    onUpdateHighlightNote: (id: String, note: String) -> Unit,
    onDeleteHighlight: (PdfAnnotationItem) -> Unit,
    onSaveToPdfMetadata: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var filterMode by remember { mutableIntStateOf(0) } // 0 = All, 1 = Block, 2 = Freehand
    var editingNoteTarget by remember { mutableStateOf<PdfAnnotationItem?>(null) }

    val filtered = remember(highlights, filterMode) {
        highlights.filter { item ->
            when (filterMode) {
                1 -> item.type == AnnotationToolType.HIGHLIGHT
                2 -> item.type == AnnotationToolType.FREEHAND_HIGHLIGHT
                else -> item.type == AnnotationToolType.HIGHLIGHT ||
                    item.type == AnnotationToolType.FREEHAND_HIGHLIGHT
            }
        }.sortedWith(compareBy<PdfAnnotationItem> { it.pageIndex }.thenBy { it.boundsNorm.top })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("highlight_metadata_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BorderColor,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Highlight Coordinates",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${highlights.size} marked • ${savedMetadataById.size} stored in PDF metadata",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = StudioMonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hasUnsavedChanges) {
                        FilledTonalButton(
                            onClick = onSaveToPdfMetadata,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("highlight_sheet_save_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("Save")
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("highlight_sheet_close_btn")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close highlight coordinates")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val blockCount = highlights.count { it.type == AnnotationToolType.HIGHLIGHT }
                val freehandCount = highlights.count { it.type == AnnotationToolType.FREEHAND_HIGHLIGHT }
                FilterChip(
                    selected = filterMode == 0,
                    onClick = { filterMode = 0 },
                    label = { Text("All (${highlights.size})") },
                    modifier = Modifier.testTag("highlight_filter_all")
                )
                FilterChip(
                    selected = filterMode == 1,
                    onClick = { filterMode = 1 },
                    label = { Text("Block ($blockCount)") },
                    modifier = Modifier.testTag("highlight_filter_block")
                )
                FilterChip(
                    selected = filterMode == 2,
                    onClick = { filterMode = 2 },
                    label = { Text("Freehand ($freehandCount)") },
                    modifier = Modifier.testTag("highlight_filter_freehand")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Draw,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(14.dp)
                                .size(30.dp)
                        )
                    }
                    Text(
                        text = "No highlighted areas yet",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Use Block Highlight or Freehand Highlight on any page, then save to store its coordinates inside the PDF metadata.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 430.dp)
                        .testTag("highlight_metadata_list")
                ) {
                    items(filtered, key = { it.id }) { item ->
                        val isFreehand = item.type == AnnotationToolType.FREEHAND_HIGHLIGHT
                        val savedMeta = savedMetadataById[item.id]
                        val isSavedInMetadata = item.fromExistingPdf || savedMeta != null
                        val isCurrentPage = item.pageIndex == currentPage

                        val dims = pageDimensionsPtByIndex[item.pageIndex] ?: (612f to 792f)
                        val ptRect = savedMeta?.pdfRectPt?.takeIf { it.size >= 4 } ?: listOf(
                            item.boundsNorm.left * dims.first,
                            (1f - item.boundsNorm.bottom) * dims.second,
                            item.boundsNorm.right * dims.first,
                            (1f - item.boundsNorm.top) * dims.second
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCurrentPage) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                            },
                            border = BorderStroke(
                                width = if (isCurrentPage) 1.5.dp else 1.dp,
                                color = if (isCurrentPage) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectHighlight(item)
                                    onDismiss()
                                }
                                .testTag("highlight_meta_row_${item.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(item.colorArgb).copy(alpha = 0.92f))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isCurrentPage) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isCurrentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Text(
                                        text = "P.${item.pageIndex + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = StudioMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCurrentPage) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (isFreehand) "Freehand" else "Block",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (isSavedInMetadata) {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            }
                                        ) {
                                            Text(
                                                text = if (isSavedInMetadata) "In PDF Metadata" else "Pending Save",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isSavedInMetadata) {
                                                    MaterialTheme.colorScheme.onTertiaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                },
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Area: %.0f%%–%.0f%% X, %.0f%%–%.0f%% Y • [%.0f, %.0f, %.0f, %.0f] pt",
                                            item.boundsNorm.left * 100f,
                                            item.boundsNorm.right * 100f,
                                            item.boundsNorm.top * 100f,
                                            item.boundsNorm.bottom * 100f,
                                            ptRect[0], ptRect[1], ptRect[2], ptRect[3]
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = StudioMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    if (isFreehand && item.strokesNorm.isNotEmpty()) {
                                        val ptsCount = item.strokesNorm.sumOf { it.size }
                                        Text(
                                            text = "$ptsCount path point(s) • ${item.strokeWidthPt.toInt()}pt marker",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    val snippet = item.textContent.ifBlank { savedMeta?.extractedText.orEmpty() }
                                    if (snippet.isNotBlank()) {
                                        Text(
                                            text = snippet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { editingNoteTarget = item },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("highlight_edit_note_${item.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Edit highlight reference note"
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteHighlight(item) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("highlight_delete_${item.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete highlight"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingNoteTarget?.let { target ->
        var noteInput by remember(target.id) { mutableStateOf(target.textContent) }
        AlertDialog(
            onDismissRequest = { editingNoteTarget = null },
            title = { Text("Highlight Reference Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Page ${target.pageIndex + 1} (${if (target.type == AnnotationToolType.FREEHAND_HIGHLIGHT) "Freehand" else "Block"})",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = StudioMonoFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("Reference note or excerpt") },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("highlight_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateHighlightNote(target.id, noteInput.trim())
                        editingNoteTarget = null
                    },
                    modifier = Modifier.testTag("highlight_note_save_btn")
                ) {
                    Text("Save Note")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingNoteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
