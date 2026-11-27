package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AnnotationToolType
import com.example.viewmodel.AnnotationPalette
import kotlin.math.abs

@Composable
fun PdfBoxAnnotationToolbar(
    selectedTool: AnnotationToolType,
    selectedColorArgb: Int,
    drawStrokeWidthPt: Float = 3.2f,
    highlightWidthPt: Float = 16f,
    textBoxFontSizePt: Float = 13f,
    highlightCount: Int = 0,
    pageAnnotationCount: Int = 0,
    canUndo: Boolean,
    canRedo: Boolean,
    hasUnsavedChanges: Boolean,
    onSelectTool: (AnnotationToolType) -> Unit,
    onSelectColor: (Int) -> Unit,
    onSelectDrawStrokeWidth: (Float) -> Unit = {},
    onSelectHighlightWidth: (Float) -> Unit = {},
    onSelectTextBoxFontSize: (Float) -> Unit = {},
    onOpenHighlightMetadata: () -> Unit = {},
    onClearPageAnnotations: () -> Unit = {},
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveAnnotations: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tools = listOf(
        Triple(AnnotationToolType.PAN, Icons.Outlined.PanTool, "Pan"),
        Triple(AnnotationToolType.INK, Icons.Outlined.Brush, "Draw"),
        Triple(AnnotationToolType.HIGHLIGHT, Icons.Outlined.BorderColor, "Highlight"),
        Triple(AnnotationToolType.FREETEXT, Icons.Outlined.TextFields, "Text Box"),
        Triple(AnnotationToolType.FREEHAND_HIGHLIGHT, Icons.Outlined.Draw, "Marker"),
        Triple(AnnotationToolType.STRIKETHROUGH, Icons.Outlined.StrikethroughS, "Strike"),
        Triple(AnnotationToolType.NOTE, Icons.Outlined.StickyNote2, "Note")
    )

    val isHighlightTool = selectedTool == AnnotationToolType.HIGHLIGHT ||
        selectedTool == AnnotationToolType.FREEHAND_HIGHLIGHT

    val swatchArgbs = when {
        isHighlightTool -> listOf(
            AnnotationPalette.HIGHLIGHT_YELLOW,
            AnnotationPalette.HIGHLIGHT_MINT,
            AnnotationPalette.HIGHLIGHT_CORAL,
            AnnotationPalette.HIGHLIGHT_SKY
        )
        selectedTool == AnnotationToolType.NOTE -> listOf(
            AnnotationPalette.STICKY_CANARY,
            AnnotationPalette.STICKY_CORAL,
            AnnotationPalette.STICKY_MINT,
            AnnotationPalette.STICKY_SKY
        )
        else -> listOf(
            AnnotationPalette.INK_PRUSSIAN,
            AnnotationPalette.INK_CRIMSON,
            AnnotationPalette.INK_FOREST,
            AnnotationPalette.INK_CHARCOAL
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(tools) { (tool, icon, shortLabel) ->
                        val active = tool == selectedTool
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                            },
                            border = if (active) {
                                androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectTool(tool) }
                                .testTag("viewer_tool_${tool.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = tool.label,
                                    tint = if (active) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                if (highlightCount > 0 || isHighlightTool) {
                    IconButton(
                        onClick = onOpenHighlightMetadata,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_highlight_metadata_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FormatListBulleted,
                            contentDescription = "View saved highlight coordinates ($highlightCount)",
                            tint = if (highlightCount > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                if (pageAnnotationCount > 0) {
                    IconButton(
                        onClick = onClearPageAnnotations,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_clear_page_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = "Clear annotations on current page",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("viewer_undo_btn")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo annotation")
                }

                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("viewer_redo_btn")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo annotation")
                }
            }

            if (selectedTool != AnnotationToolType.PAN || hasUnsavedChanges || highlightCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selectedTool != AnnotationToolType.PAN) {
                            AnnotationStyleLivePreview(
                                tool = selectedTool,
                                colorArgb = selectedColorArgb,
                                drawStrokeWidthPt = drawStrokeWidthPt,
                                highlightWidthPt = highlightWidthPt
                            )

                            swatchArgbs.forEach { argb ->
                                val color = Color(argb)
                                val chosen = selectedColorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(color.copy(alpha = 1f))
                                        .border(
                                            width = if (chosen) 2.5.dp else 1.dp,
                                            color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        )
                                        .clickable { onSelectColor(argb) }
                                        .testTag("viewer_color_${argb.toUInt()}")
                                )
                            }

                            when (selectedTool) {
                                AnnotationToolType.INK, AnnotationToolType.STRIKETHROUGH -> {
                                    val penSizes = listOf(2.0f to "S", 3.5f to "M", 6.5f to "L")
                                    penSizes.forEach { (pt, lbl) ->
                                        val sel = abs(drawStrokeWidthPt - pt) < 1.1f
                                        FilterChip(
                                            selected = sel,
                                            onClick = { onSelectDrawStrokeWidth(pt) },
                                            label = { Text(lbl) },
                                            modifier = Modifier.testTag("viewer_ink_width_${lbl.lowercase()}")
                                        )
                                    }
                                }
                                AnnotationToolType.FREEHAND_HIGHLIGHT -> {
                                    val widths = listOf(10f to "S", 16f to "M", 24f to "L")
                                    widths.forEach { (pt, lbl) ->
                                        val sel = abs(highlightWidthPt - pt) < 2f
                                        FilterChip(
                                            selected = sel,
                                            onClick = { onSelectHighlightWidth(pt) },
                                            label = { Text(lbl) },
                                            modifier = Modifier.testTag("viewer_hl_width_${lbl.lowercase()}")
                                        )
                                    }
                                }
                                AnnotationToolType.FREETEXT -> {
                                    val fontSizes = listOf(11f to "S", 13.5f to "M", 17f to "L")
                                    fontSizes.forEach { (pt, lbl) ->
                                        val sel = abs(textBoxFontSizePt - pt) < 1.5f
                                        FilterChip(
                                            selected = sel,
                                            onClick = { onSelectTextBoxFontSize(pt) },
                                            label = { Text(lbl) },
                                            modifier = Modifier.testTag("viewer_textbox_size_${lbl.lowercase()}")
                                        )
                                    }
                                    Text(
                                        text = "Tap PDF to place text box",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                else -> {
                                    Text(
                                        text = when (selectedTool) {
                                            AnnotationToolType.HIGHLIGHT -> "Drag or tap OCR block"
                                            AnnotationToolType.NOTE -> "Tap to stick note"
                                            else -> ""
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else if (highlightCount > 0) {
                            OutlinedButton(
                                onClick = onOpenHighlightMetadata,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("viewer_coords_chip_btn")
                            ) {
                                Text("Saved Coords ($highlightCount)")
                            }
                        }
                    }

                    if (hasUnsavedChanges) {
                        Button(
                            onClick = onSaveAnnotations,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("viewer_save_annotations_btn")
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ViewerCommentDialog(
    title: String,
    initialText: String,
    confirmLabel: String,
    showDelete: Boolean,
    isStickyNote: Boolean = true,
    initialColorArgb: Int = AnnotationPalette.STICKY_CANARY,
    onDismiss: () -> Unit,
    onConfirm: (text: String, colorArgb: Int) -> Unit,
    onDelete: (() -> Unit)? = null,
    textValue: String,
    onTextChange: (String) -> Unit
) {
    var chosenColor by remember(initialColorArgb) { mutableIntStateOf(initialColorArgb) }
    val stickyColors = listOf(
        AnnotationPalette.STICKY_CANARY,
        AnnotationPalette.STICKY_CORAL,
        AnnotationPalette.STICKY_MINT,
        AnnotationPalette.STICKY_SKY
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StickyNoteLivePreviewCard(
                    text = textValue,
                    colorArgb = chosenColor,
                    isStickyNote = isStickyNote
                )

                if (isStickyNote) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Note color",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        stickyColors.forEach { argb ->
                            val selected = chosenColor == argb
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable { chosenColor = argb }
                                    .testTag("sticky_color_${argb.toUInt()}")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = textValue,
                    onValueChange = onTextChange,
                    label = { Text(if (isStickyNote) "Sticky note content" else "Text callout") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("viewer_comment_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(textValue, chosenColor) },
                enabled = textValue.isNotBlank(),
                modifier = Modifier.testTag("viewer_comment_confirm_btn")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            Row {
                if (showDelete && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.testTag("viewer_comment_delete_btn")
                    ) {
                        Text("Delete")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
