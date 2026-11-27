package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.model.PdfPageOrganizeEntry

private data class GridPageDraft(
    val uid: String,
    val sourcePageIndex: Int,
    val rotationDelta: Int = 0
)

/**
 * Interactive PDF Page Grid Organizer mode allowing users to:
 * - Reorder pages via long-press drag-and-drop or card move controls
 * - Rotate individual or batch-selected pages (90° CW / CCW) with live animated preview
 * - Delete individual or batch-selected pages (retaining at least 1 page)
 * - Jump directly to any page in single-page reader view
 */
@Composable
fun PdfPageGridView(
    pageCount: Int,
    currentPageIndex: Int,
    reloadKey: Any,
    isSaving: Boolean,
    cachedThumbnails: Map<Int, Bitmap> = emptyMap(),
    loadThumbnail: suspend (pageIndex: Int) -> Bitmap?,
    onOpenPage: (pageIndex: Int) -> Unit,
    onApplyChanges: (entries: List<PdfPageOrganizeEntry>, focusPageIndex: Int) -> Unit,
    onCloseGrid: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draftPages by remember(pageCount, reloadKey) {
        mutableStateOf(
            (0 until pageCount).map { idx ->
                GridPageDraft(uid = "page_$idx", sourcePageIndex = idx, rotationDelta = 0)
            }
        )
    }

    var isSelectMode by remember(reloadKey) { mutableStateOf(false) }
    var selectedUids by remember(reloadKey) { mutableStateOf<Set<String>>(emptySet()) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }
    var pendingJumpAfterSave by remember { mutableStateOf<Int?>(null) }

    // Drag-and-drop state
    val gridState = rememberLazyGridState()
    var draggingUid by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    // Local thumbnail cache so thumbnails never flicker while reordering
    val thumbCache = remember(reloadKey) { mutableStateMapOf<Int, Bitmap>() }
    LaunchedEffect(cachedThumbnails) {
        cachedThumbnails.forEach { (idx, bmp) ->
            if (!bmp.isRecycled) thumbCache[idx] = bmp
        }
    }

    val deletedCount = (pageCount - draftPages.size).coerceAtLeast(0)
    val rotatedCount = draftPages.count { ((it.rotationDelta % 360) + 360) % 360 != 0 }
    val reorderedCount = draftPages.withIndex().count { (pos, item) -> item.sourcePageIndex != pos }
    val hasChanges = deletedCount > 0 || rotatedCount > 0 || reorderedCount > 0

    val latestDraftPages by rememberUpdatedState(draftPages)

    fun resetDraft() {
        draftPages = (0 until pageCount).map { idx ->
            GridPageDraft(uid = "page_$idx", sourcePageIndex = idx, rotationDelta = 0)
        }
        selectedUids = emptySet()
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val current = draftPages
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val mutable = current.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        draftPages = mutable
    }

    fun rotatePage(uid: String, deltaDegrees: Int) {
        draftPages = draftPages.map { item ->
            if (item.uid == uid) {
                item.copy(rotationDelta = item.rotationDelta + deltaDegrees)
            } else item
        }
    }

    fun deletePage(uid: String) {
        if (draftPages.size <= 1) return
        draftPages = draftPages.filterNot { it.uid == uid }
        selectedUids = selectedUids - uid
    }

    fun rotateSelected(deltaDegrees: Int) {
        if (selectedUids.isEmpty()) return
        draftPages = draftPages.map { item ->
            if (item.uid in selectedUids) {
                item.copy(rotationDelta = item.rotationDelta + deltaDegrees)
            } else item
        }
    }

    fun deleteSelected() {
        if (selectedUids.isEmpty()) return
        val remaining = draftPages.filterNot { it.uid in selectedUids }
        if (remaining.isEmpty()) return
        draftPages = remaining
        selectedUids = emptySet()
        if (remaining.size <= 1) {
            isSelectMode = false
        }
    }

    fun commitChanges(focusIndex: Int? = null) {
        val entries = draftPages.map {
            PdfPageOrganizeEntry(
                sourcePageIndex = it.sourcePageIndex,
                rotationDeltaDegrees = ((it.rotationDelta % 360) + 360) % 360
            )
        }
        val resolvedFocus = focusIndex
            ?: draftPages.indexOfFirst { it.sourcePageIndex == currentPageIndex }.takeIf { it >= 0 }
            ?: currentPageIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0))
        onApplyChanges(entries, resolvedFocus)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .testTag("pdf_page_grid_view")
    ) {
        // Organizer Header Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Page Grid Organizer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val summary = buildString {
                            append("${draftPages.size} page${if (draftPages.size == 1) "" else "s"}")
                            if (deletedCount > 0) append(" • $deletedCount deleted")
                            if (rotatedCount > 0) append(" • $rotatedCount rotated")
                            if (reorderedCount > 0 && deletedCount == 0) append(" • reordered")
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasChanges) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasChanges) {
                            Button(
                                onClick = { commitChanges() },
                                enabled = !isSaving,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grid_save_changes_btn")
                            ) {
                                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Save")
                            }
                        }

                        IconButton(
                            onClick = {
                                if (hasChanges) {
                                    pendingJumpAfterSave = null
                                    showUnsavedExitDialog = true
                                } else {
                                    onCloseGrid()
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("grid_close_btn")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close page grid view")
                        }
                    }
                }

                // Controls strip: Select mode, Reset, Hint
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = isSelectMode,
                        onClick = {
                            isSelectMode = !isSelectMode
                            if (!isSelectMode) selectedUids = emptySet()
                        },
                        label = {
                            Text(if (isSelectMode) "Select (${selectedUids.size})" else "Select")
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Checklist,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("grid_select_mode_chip")
                    )

                    if (hasChanges) {
                        OutlinedButton(
                            onClick = { resetDraft() },
                            enabled = !isSaving,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("grid_reset_btn")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    if (!isSelectMode) {
                        Text(
                            text = "Long-press & drag to reorder • Tap arrows, rotate, or delete",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                // Batch Action Strip for Multi-Select Mode
                AnimatedVisibility(visible = isSelectMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    selectedUids = if (selectedUids.size == draftPages.size) {
                                        emptySet()
                                    } else {
                                        draftPages.map { it.uid }.toSet()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grid_select_all_btn")
                            ) {
                                Text(if (selectedUids.size == draftPages.size) "Clear All" else "Select All")
                            }

                            FilledTonalButton(
                                onClick = { rotateSelected(-90) },
                                enabled = selectedUids.isNotEmpty() && !isSaving,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grid_batch_rotate_left_btn")
                            ) {
                                Icon(Icons.Outlined.RotateLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("-90°")
                            }

                            FilledTonalButton(
                                onClick = { rotateSelected(90) },
                                enabled = selectedUids.isNotEmpty() && !isSaving,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grid_batch_rotate_right_btn")
                            ) {
                                Icon(Icons.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("+90°")
                            }

                            val canDeleteSelected = selectedUids.isNotEmpty() &&
                                selectedUids.size < draftPages.size && !isSaving
                            OutlinedButton(
                                onClick = { deleteSelected() },
                                enabled = canDeleteSelected,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grid_batch_delete_btn")
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Delete")
                            }
                        }
                    }
                }

                if (isSaving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // Adaptive Page Thumbnail Grid
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 154.dp),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            itemsIndexed(
                items = draftPages,
                key = { _, item -> item.uid }
            ) { index, item ->
                val isDragging = draggingUid == item.uid
                val isSelected = item.uid in selectedUids
                val isCurrentReaderPage = item.sourcePageIndex == currentPageIndex && !hasChanges

                LaunchedEffect(item.sourcePageIndex, reloadKey) {
                    val existing = thumbCache[item.sourcePageIndex]
                    if (existing == null || existing.isRecycled) {
                        loadThumbnail(item.sourcePageIndex)?.let { bmp ->
                            thumbCache[item.sourcePageIndex] = bmp
                        }
                    }
                }

                val thumbBitmap = thumbCache[item.sourcePageIndex]?.takeIf { !it.isRecycled }

                GridPageOrganizerCard(
                    item = item,
                    displayIndex = index,
                    totalCount = draftPages.size,
                    thumbnail = thumbBitmap,
                    isCurrentPage = isCurrentReaderPage,
                    isSelectMode = isSelectMode,
                    isSelected = isSelected,
                    isDragging = isDragging,
                    dragOffset = if (isDragging) dragOffset else Offset.Zero,
                    onTapCard = {
                        if (isSelectMode) {
                            selectedUids = if (isSelected) {
                                selectedUids - item.uid
                            } else {
                                selectedUids + item.uid
                            }
                        } else if (hasChanges) {
                            pendingJumpAfterSave = index
                            showUnsavedExitDialog = true
                        } else {
                            onOpenPage(item.sourcePageIndex)
                        }
                    },
                    onMoveBack = { movePage(index, index - 1) },
                    onMoveForward = { movePage(index, index + 1) },
                    onRotateCw = { rotatePage(item.uid, 90) },
                    onDelete = { deletePage(item.uid) },
                    modifier = Modifier
                        .zIndex(if (isDragging) 10f else 0f)
                        .pointerInput(item.uid, isSelectMode) {
                            if (isSelectMode) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingUid = item.uid
                                    dragOffset = Offset.Zero
                                },
                                onDragEnd = {
                                    draggingUid = null
                                    dragOffset = Offset.Zero
                                },
                                onDragCancel = {
                                    draggingUid = null
                                    dragOffset = Offset.Zero
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffset += dragAmount
                                    val visibleItems = gridState.layoutInfo.visibleItemsInfo
                                    val currentInfo = visibleItems.firstOrNull { it.key == item.uid }
                                        ?: return@detectDragGesturesAfterLongPress
                                    val centerX = currentInfo.offset.x + currentInfo.size.width / 2f + dragOffset.x
                                    val centerY = currentInfo.offset.y + currentInfo.size.height / 2f + dragOffset.y

                                    val targetInfo = visibleItems.firstOrNull { candidate ->
                                        candidate.key != item.uid &&
                                            centerX >= candidate.offset.x &&
                                            centerX <= candidate.offset.x + candidate.size.width &&
                                            centerY >= candidate.offset.y &&
                                            centerY <= candidate.offset.y + candidate.size.height
                                    }
                                    if (targetInfo != null) {
                                        val curList = latestDraftPages
                                        val fromIdx = curList.indexOfFirst { it.uid == item.uid }
                                        val toIdx = targetInfo.index
                                        if (fromIdx in curList.indices && toIdx in curList.indices && fromIdx != toIdx) {
                                            movePage(fromIdx, toIdx)
                                            dragOffset -= Offset(
                                                (targetInfo.offset.x - currentInfo.offset.x).toFloat(),
                                                (targetInfo.offset.y - currentInfo.offset.y).toFloat()
                                            )
                                        }
                                    }
                                }
                            )
                        }
                )
            }
        }
    }

    if (showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = {
                showUnsavedExitDialog = false
                pendingJumpAfterSave = null
            },
            title = { Text("Save Page Changes?") },
            text = {
                Text("You have unsaved page edits (reordering, rotation, or deletions). Save them into the PDF before returning to the reader?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetJump = pendingJumpAfterSave
                        showUnsavedExitDialog = false
                        pendingJumpAfterSave = null
                        commitChanges(focusIndex = targetJump)
                    },
                    modifier = Modifier.testTag("grid_dialog_save_btn")
                ) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            val targetJump = pendingJumpAfterSave
                            showUnsavedExitDialog = false
                            pendingJumpAfterSave = null
                            resetDraft()
                            if (targetJump != null && targetJump in 0 until pageCount) {
                                onOpenPage(targetJump)
                            } else {
                                onCloseGrid()
                            }
                        },
                        modifier = Modifier.testTag("grid_dialog_discard_btn")
                    ) {
                        Text("Discard")
                    }
                    TextButton(
                        onClick = {
                            showUnsavedExitDialog = false
                            pendingJumpAfterSave = null
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun GridPageOrganizerCard(
    item: GridPageDraft,
    displayIndex: Int,
    totalCount: Int,
    thumbnail: Bitmap?,
    isCurrentPage: Boolean,
    isSelectMode: Boolean,
    isSelected: Boolean,
    isDragging: Boolean,
    dragOffset: Offset,
    onTapCard: () -> Unit,
    onMoveBack: () -> Unit,
    onMoveForward: () -> Unit,
    onRotateCw: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedRotation by animateFloatAsState(
        targetValue = item.rotationDelta.toFloat(),
        label = "grid_page_rotation_${item.uid}"
    )
    val normalizedDelta = ((item.rotationDelta % 360) + 360) % 360
    val wasMoved = item.sourcePageIndex != displayIndex

    val borderColor = when {
        isDragging -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.primary
        isCurrentPage -> MaterialTheme.colorScheme.primary
        wasMoved || normalizedDelta != 0 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val borderWidth = if (isDragging || isSelected || isCurrentPage) 2.dp else 1.dp

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 10.dp else 1.dp),
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragOffset.x
                translationY = dragOffset.y
                scaleX = if (isDragging) 1.04f else 1f
                scaleY = if (isDragging) 1.04f else 1f
            }
            .testTag("grid_page_card_${displayIndex + 1}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Thumbnail Preview Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.76f)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .clickable(onClick = onTapCard)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Page ${displayIndex + 1} preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(4.dp))
                            .graphicsLayer {
                                rotationZ = animatedRotation
                            }
                            .background(Color.White)
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Top-left Page Number Pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isCurrentPage || isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (!isSelectMode && totalCount > 1) {
                            Icon(
                                imageVector = Icons.Outlined.DragIndicator,
                                contentDescription = null,
                                tint = if (isCurrentPage || isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = "${displayIndex + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isCurrentPage || isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }

                // Top-right: Selection indicator or Change badges
                if (isSelectMode) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            contentDescription = if (isSelected) "Page selected" else "Select page",
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(3.dp)
                                .size(20.dp)
                        )
                    }
                } else if (normalizedDelta != 0 || wasMoved) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        if (normalizedDelta != 0) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "+${normalizedDelta}°",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (wasMoved) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "was #${item.sourcePageIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Per-Page Quick Action Row: Move Left | Move Right | Rotate 90° | Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMoveBack,
                    enabled = displayIndex > 0,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("grid_move_back_${displayIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = "Move page ${displayIndex + 1} earlier",
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onMoveForward,
                    enabled = displayIndex < totalCount - 1,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("grid_move_forward_${displayIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "Move page ${displayIndex + 1} later",
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onRotateCw,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("grid_rotate_${displayIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RotateRight,
                        contentDescription = "Rotate page ${displayIndex + 1} clockwise",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    enabled = totalCount > 1,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("grid_delete_${displayIndex + 1}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete page ${displayIndex + 1}",
                        tint = if (totalCount > 1) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}
