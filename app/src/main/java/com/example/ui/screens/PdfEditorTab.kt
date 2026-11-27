package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.engine.OcrEngine
import com.example.model.AnnotationToolType
import com.example.model.DetectedFieldKind
import com.example.model.DetectedFormField
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.OcrPageResult
import com.example.model.OcrSearchMatch
import com.example.model.PdfAnnotationItem
import com.example.model.PdfPageInfo
import com.example.model.PdfPageOrganizeEntry
import com.example.ui.components.AnnotationStyleLivePreview
import com.example.ui.components.DetectedFieldQuickFillDialog
import com.example.ui.components.FloatingAnnotationMenu
import com.example.ui.components.PdfPageGridView
import com.example.ui.components.StickyNotesOverlayLayer
import com.example.ui.components.ViewerCommentDialog
import com.example.ui.components.detectedFieldAccentColor
import com.example.ui.components.drawPageAnnotations
import com.example.viewmodel.AnnotationPalette
import com.example.ui.theme.HighlightCoral
import com.example.ui.theme.HighlightMint
import com.example.ui.theme.HighlightSky
import com.example.ui.theme.HighlightYellow
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkCrimson
import com.example.ui.theme.InkForest
import com.example.ui.theme.InkPrussian
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PdfEditorTab(
    renderedBitmap: Bitmap?,
    pageInfos: List<PdfPageInfo>,
    currentPageIndex: Int,
    thumbnails: Map<Int, Bitmap>,
    annotations: List<PdfAnnotationItem>,
    selectedTool: AnnotationToolType,
    selectedColorArgb: Int,
    strokeWidthPt: Float,
    highlightWidthPt: Float = 16f,
    focusedHighlightId: String? = null,
    hasUnsavedAnnotations: Boolean,
    showOcrOverlay: Boolean,
    ocrResultForPage: OcrPageResult?,
    pageSearchMatches: List<OcrSearchMatch> = emptyList(),
    activeSearchMatchIndex: Int = -1,
    onSelectPage: (Int) -> Unit,
    onSelectTool: (AnnotationToolType) -> Unit,
    onSelectColor: (Int) -> Unit,
    onStrokeWidthChange: (Float) -> Unit,
    onHighlightWidthChange: (Float) -> Unit = {},
    onAddAnnotation: (PdfAnnotationItem) -> Unit,
    onUpdateAnnotationText: (String, String, Int?) -> Unit,
    onMoveStickyNote: (String, Float, Float) -> Unit = { _, _, _ -> },
    onDeleteAnnotation: (String) -> Unit,
    onSaveAnnotations: () -> Unit,
    onRotatePage: () -> Unit,
    onAddBlankPage: () -> Unit,
    onDeletePage: () -> Unit,
    onMergePdf: () -> Unit,
    onExtractPages: () -> Unit,
    onCompressPdf: () -> Unit = {},
    onOpenBookmarks: () -> Unit,
    onOpenHighlightMetadata: () -> Unit = {},
    onToggleOcrOverlay: (Boolean) -> Unit,
    onOpenRegionOcr: () -> Unit = {},
    onOpenSignPdf: () -> Unit = {},
    detectedFormFieldsForPage: List<DetectedFormField> = emptyList(),
    totalDetectedFieldCount: Int = 0,
    showDetectedFields: Boolean = true,
    focusedFormFieldId: String? = null,
    isDetectingForms: Boolean = false,
    onDetectFormsCurrentPage: () -> Unit = {},
    onToggleDetectedFields: (Boolean) -> Unit = {},
    onOpenDetectedFormsSheet: () -> Unit = {},
    onUpdateDetectedField: (fieldId: String, label: String, value: String, isChecked: Boolean) -> Unit = { _, _, _, _ -> },
    onDeleteDetectedField: (String) -> Unit = {},
    isOrganizingPages: Boolean = false,
    onLoadGridThumbnail: suspend (Int) -> Bitmap? = { null },
    onApplyPageOrganization: (entries: List<PdfPageOrganizeEntry>, focusPageIndex: Int, onDone: () -> Unit) -> Unit = { _, _, _ -> }
) {
    var showGridViewMode by remember { mutableStateOf(false) }
    var scale by remember(currentPageIndex) { mutableFloatStateOf(1f) }
    var panOffset by remember(currentPageIndex) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        if (selectedTool == AnnotationToolType.PAN) {
            scale = (scale * zoomChange).coerceIn(1f, 4f)
            panOffset = if (scale > 1.01f) panOffset + panChange else Offset.Zero
        }
    }

    var activeStroke by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var dragStartNorm by remember { mutableStateOf<NormalizedPoint?>(null) }
    var dragCurrentNorm by remember { mutableStateOf<NormalizedPoint?>(null) }

    var pendingTextPlacement by remember { mutableStateOf<Pair<AnnotationToolType, NormalizedPoint>?>(null) }
    var editingAnnotation by remember { mutableStateOf<PdfAnnotationItem?>(null) }
    var dialogTextInput by remember { mutableStateOf("") }
    var editingDetectedField by remember { mutableStateOf<DetectedFormField?>(null) }

    val pageAnnotations = remember(annotations, currentPageIndex) {
        annotations.filter { it.pageIndex == currentPageIndex }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Page Management & Quick Actions Strip
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FilterChip(
                        selected = false,
                        onClick = onOpenSignPdf,
                        enabled = pageInfos.isNotEmpty(),
                        label = { Text("Sign") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Draw,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .testTag("editor_sign_pdf_chip")
                    )
                    FilterChip(
                        selected = showGridViewMode,
                        onClick = { showGridViewMode = !showGridViewMode },
                        enabled = pageInfos.isNotEmpty(),
                        label = { Text("Grid") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .testTag("editor_grid_view_toggle")
                    )
                    IconButton(
                        onClick = onRotatePage,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("rotate_page_btn")
                    ) {
                        Icon(Icons.Outlined.RotateRight, contentDescription = "Rotate page 90 degrees")
                    }
                    IconButton(
                        onClick = onAddBlankPage,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("add_blank_page_btn")
                    ) {
                        Icon(Icons.Outlined.AddBox, contentDescription = "Insert blank page")
                    }
                    IconButton(
                        onClick = onDeletePage,
                        enabled = pageInfos.size > 1,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_page_btn")
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete current page")
                    }
                    IconButton(
                        onClick = onMergePdf,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("merge_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.Merge, contentDescription = "Merge another PDF")
                    }
                    IconButton(
                        onClick = onExtractPages,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("extract_pages_btn")
                    ) {
                        Icon(Icons.Outlined.ContentCut, contentDescription = "Extract pages to new PDF")
                    }
                    IconButton(
                        onClick = onCompressPdf,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("editor_compress_pdf_btn")
                    ) {
                        Icon(Icons.Outlined.Compress, contentDescription = "Compress PDF")
                    }
                    IconButton(
                        onClick = onOpenBookmarks,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("studio_bookmarks_btn")
                    ) {
                        Icon(Icons.Outlined.Bookmarks, contentDescription = "Saved bookmarks")
                    }
                    IconButton(
                        onClick = onOpenHighlightMetadata,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("studio_highlight_metadata_btn")
                    ) {
                        Icon(Icons.Outlined.FormatListBulleted, contentDescription = "Highlight coordinates metadata")
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onOpenRegionOcr,
                        enabled = pageInfos.isNotEmpty(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_region_ocr_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CropFree,
                            contentDescription = "Select area for OCR"
                        )
                    }

                    FilterChip(
                        selected = showOcrOverlay,
                        onClick = { onToggleOcrOverlay(!showOcrOverlay) },
                        label = { Text("OCR Box") },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DocumentScanner,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("toggle_ocr_overlay_chip")
                    )

                    FilterChip(
                        selected = totalDetectedFieldCount > 0 && showDetectedFields,
                        onClick = {
                            if (totalDetectedFieldCount == 0) {
                                onDetectFormsCurrentPage()
                            } else {
                                onOpenDetectedFormsSheet()
                            }
                        },
                        enabled = !isDetectingForms,
                        label = {
                            Text(
                                when {
                                    isDetectingForms -> "Detecting…"
                                    totalDetectedFieldCount > 0 -> "Forms ($totalDetectedFieldCount)"
                                    else -> "Detect Forms"
                                }
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DynamicForm,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("editor_detect_forms_chip")
                    )

                    if (totalDetectedFieldCount > 0) {
                        FilterChip(
                            selected = showDetectedFields,
                            onClick = { onToggleDetectedFields(!showDetectedFields) },
                            label = { Text("Field Boxes") },
                            modifier = Modifier.testTag("editor_toggle_form_boxes_chip")
                        )
                    }

                    if (hasUnsavedAnnotations) {
                        Button(
                            onClick = onSaveAnnotations,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("save_annotations_btn")
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Commit")
                        }
                    }
                }
            }
        }

        // Page Grid Organizer Mode OR Main Interactive PDF Canvas
        if (showGridViewMode && pageInfos.isNotEmpty()) {
            PdfPageGridView(
                pageCount = pageInfos.size,
                currentPageIndex = currentPageIndex,
                reloadKey = "${pageInfos.size}_${pageInfos.hashCode()}",
                isSaving = isOrganizingPages,
                cachedThumbnails = thumbnails,
                loadThumbnail = { pageIdx ->
                    thumbnails[pageIdx]?.takeIf { !it.isRecycled } ?: onLoadGridThumbnail(pageIdx)
                },
                onOpenPage = { pageIdx ->
                    onSelectPage(pageIdx)
                    showGridViewMode = false
                },
                onApplyChanges = { entries, focusIdx ->
                    onApplyPageOrganization(entries, focusIdx) {
                        showGridViewMode = false
                    }
                },
                onCloseGrid = { showGridViewMode = false },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            if (renderedBitmap != null) {
                val aspectRatio = renderedBitmap.width.toFloat() / renderedBitmap.height.toFloat().coerceAtLeast(1f)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                        .then(
                            if (selectedTool == AnnotationToolType.PAN) {
                                Modifier.transformable(state = transformState)
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val containerRatio = maxWidth / maxHeight
                    val pageModifier = if (aspectRatio > containerRatio) {
                        Modifier.fillMaxWidth().aspectRatio(aspectRatio)
                    } else {
                        Modifier.fillMaxSize().aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                    }

                    BoxWithConstraints(
                        modifier = pageModifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline)
                            .pointerInput(selectedTool, currentPageIndex, selectedColorArgb, strokeWidthPt, highlightWidthPt, ocrResultForPage) {
                                if (selectedTool == AnnotationToolType.NOTE || selectedTool == AnnotationToolType.FREETEXT) {
                                    detectTapGestures { offset ->
                                        val norm = NormalizedPoint(
                                            x = (offset.x / size.width.toFloat()).coerceIn(0.02f, 0.94f),
                                            y = (offset.y / size.height.toFloat()).coerceIn(0.02f, 0.94f)
                                        )
                                        dialogTextInput = ""
                                        pendingTextPlacement = selectedTool to norm
                                    }
                                } else if (selectedTool == AnnotationToolType.HIGHLIGHT || selectedTool == AnnotationToolType.STRIKETHROUGH) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val startPos = down.position
                                        val touchSlop = viewConfiguration.touchSlop
                                        var isDragging = false
                                        var lastPos = startPos

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                if (isDragging) {
                                                    val a = dragStartNorm
                                                    val b = dragCurrentNorm
                                                    if (a != null && b != null) {
                                                        val rect = NormalizedRect(
                                                            left = min(a.x, b.x),
                                                            top = min(a.y, b.y),
                                                            right = max(a.x, b.x).coerceAtLeast(min(a.x, b.x) + 0.03f),
                                                            bottom = max(a.y, b.y).coerceAtLeast(min(a.y, b.y) + 0.015f)
                                                        )
                                                        val ocrText = OcrEngine.extractTextInNormalizedBounds(ocrResultForPage, rect)
                                                        onAddAnnotation(
                                                            PdfAnnotationItem(
                                                                id = UUID.randomUUID().toString(),
                                                                pageIndex = currentPageIndex,
                                                                type = selectedTool,
                                                                boundsNorm = rect,
                                                                colorArgb = selectedColorArgb,
                                                                strokeWidthPt = strokeWidthPt,
                                                                textContent = ocrText
                                                            )
                                                        )
                                                    }
                                                } else {
                                                    val tapNormX = (lastPos.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                    val tapNormY = (lastPos.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                    val hitBlock = ocrResultForPage?.blocks?.firstOrNull { block ->
                                                        tapNormX in (block.boundsNorm.left - 0.015f)..(block.boundsNorm.right + 0.015f) &&
                                                            tapNormY in (block.boundsNorm.top - 0.015f)..(block.boundsNorm.bottom + 0.015f)
                                                    }
                                                    if (hitBlock != null) {
                                                        onAddAnnotation(
                                                            PdfAnnotationItem(
                                                                id = UUID.randomUUID().toString(),
                                                                pageIndex = currentPageIndex,
                                                                type = selectedTool,
                                                                boundsNorm = hitBlock.boundsNorm,
                                                                colorArgb = selectedColorArgb,
                                                                strokeWidthPt = strokeWidthPt,
                                                                textContent = hitBlock.text.replace('\n', ' ').trim().take(220)
                                                            )
                                                        )
                                                    }
                                                }
                                                dragStartNorm = null
                                                dragCurrentNorm = null
                                                break
                                            } else {
                                                lastPos = change.position
                                                if (!isDragging && (change.position - startPos).getDistance() >= touchSlop) {
                                                    isDragging = true
                                                    dragStartNorm = NormalizedPoint(
                                                        (startPos.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                        (startPos.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                    )
                                                }
                                                if (isDragging) {
                                                    change.consume()
                                                    dragCurrentNorm = NormalizedPoint(
                                                        (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                        (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (selectedTool != AnnotationToolType.PAN) {
                                    val isStrokeTool = selectedTool == AnnotationToolType.INK ||
                                        selectedTool == AnnotationToolType.FREEHAND_HIGHLIGHT
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val np = NormalizedPoint(
                                                (start.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                (start.y / size.height.toFloat()).coerceIn(0f, 1f)
                                            )
                                            if (isStrokeTool) {
                                                activeStroke = listOf(np)
                                            } else {
                                                dragStartNorm = np
                                                dragCurrentNorm = np
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val np = NormalizedPoint(
                                                (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                            )
                                            if (isStrokeTool) {
                                                activeStroke = activeStroke + np
                                            } else {
                                                dragCurrentNorm = np
                                            }
                                        },
                                        onDragEnd = {
                                            if (isStrokeTool && activeStroke.size >= 2) {
                                                val isFreehandHl = selectedTool == AnnotationToolType.FREEHAND_HIGHLIGHT
                                                val pad = if (isFreehandHl) (highlightWidthPt / 612f) * 0.5f else 0f
                                                val minX = (activeStroke.minOf { it.x } - pad).coerceIn(0f, 1f)
                                                val maxX = (activeStroke.maxOf { it.x } + pad).coerceIn(0f, 1f)
                                                val minY = (activeStroke.minOf { it.y } - pad).coerceIn(0f, 1f)
                                                val maxY = (activeStroke.maxOf { it.y } + pad).coerceIn(0f, 1f)
                                                val bounds = NormalizedRect(minX, minY, maxX, maxY)
                                                val ocrText = if (isFreehandHl) {
                                                    OcrEngine.extractTextInNormalizedBounds(ocrResultForPage, bounds)
                                                } else ""
                                                onAddAnnotation(
                                                    PdfAnnotationItem(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = currentPageIndex,
                                                        type = selectedTool,
                                                        boundsNorm = bounds,
                                                        strokesNorm = listOf(activeStroke),
                                                        colorArgb = selectedColorArgb,
                                                        strokeWidthPt = if (isFreehandHl) highlightWidthPt else strokeWidthPt,
                                                        textContent = ocrText
                                                    )
                                                )
                                            } else if (dragStartNorm != null && dragCurrentNorm != null) {
                                                val a = dragStartNorm!!
                                                val b = dragCurrentNorm!!
                                                val rect = NormalizedRect(
                                                    left = min(a.x, b.x),
                                                    top = min(a.y, b.y),
                                                    right = max(a.x, b.x).coerceAtLeast(min(a.x, b.x) + 0.03f),
                                                    bottom = max(a.y, b.y).coerceAtLeast(min(a.y, b.y) + 0.015f)
                                                )
                                                onAddAnnotation(
                                                    PdfAnnotationItem(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = currentPageIndex,
                                                        type = selectedTool,
                                                        boundsNorm = rect,
                                                        colorArgb = selectedColorArgb,
                                                        strokeWidthPt = strokeWidthPt
                                                    )
                                                )
                                            }
                                            activeStroke = emptyList()
                                            dragStartNorm = null
                                            dragCurrentNorm = null
                                        },
                                        onDragCancel = {
                                            activeStroke = emptyList()
                                            dragStartNorm = null
                                            dragCurrentNorm = null
                                        }
                                    )
                                }
                            }
                    ) {
                        val pageWpx = with(LocalDensity.current) { maxWidth.toPx() }
                        val pageHpx = with(LocalDensity.current) { maxHeight.toPx() }

                        Image(
                            bitmap = renderedBitmap.asImageBitmap(),
                            contentDescription = "PDF Page ${currentPageIndex + 1}",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Vector Annotation & OCR Overlay Layer
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawPageAnnotations(
                                pageAnnotations = pageAnnotations,
                                selectedTool = selectedTool,
                                selectedColorArgb = selectedColorArgb,
                                drawStrokeWidthPt = strokeWidthPt,
                                highlightWidthPt = highlightWidthPt,
                                activeStroke = activeStroke,
                                dragStartNorm = dragStartNorm,
                                dragCurrentNorm = dragCurrentNorm,
                                focusedHighlightId = focusedHighlightId
                            )

                            // OCR bounding box overlay
                            if (showOcrOverlay && ocrResultForPage != null) {
                                for (block in ocrResultForPage.blocks) {
                                    val l = block.boundsNorm.left * size.width
                                    val t = block.boundsNorm.top * size.height
                                    val w = block.boundsNorm.width * size.width
                                    val h = block.boundsNorm.height * size.height
                                    drawRect(
                                        color = Color(0x282E6F5E),
                                        topLeft = Offset(l, t),
                                        size = Size(w, h)
                                    )
                                    drawRect(
                                        color = Color(0xFF2E6F5E),
                                        topLeft = Offset(l, t),
                                        size = Size(w, h),
                                        style = Stroke(width = 1.8f)
                                    )
                                }
                            }

                            // Highlight OCR search results on the Studio canvas
                            for (match in pageSearchMatches) {
                                val isFocused = match.matchIndex == activeSearchMatchIndex
                                val fillColor = if (isFocused) Color(0x88FF6D00) else Color(0x66FFD600)
                                val strokeColor = if (isFocused) Color(0xFFD95D39) else Color(0xFFE6A100)
                                val strokeW = if (isFocused) 4f else 2.2f
                                for (rect in match.highlightRects) {
                                    val l = (rect.left * size.width - 3f).coerceAtLeast(0f)
                                    val t = (rect.top * size.height - 2f).coerceAtLeast(0f)
                                    val w = (rect.width * size.width + 6f).coerceAtLeast(8f)
                                    val h = (rect.height * size.height + 4f).coerceAtLeast(8f)
                                    drawRect(
                                        color = fillColor,
                                        topLeft = Offset(l, t),
                                        size = Size(w, h)
                                    )
                                    drawRect(
                                        color = strokeColor,
                                        topLeft = Offset(l, t),
                                        size = Size(w, h),
                                        style = Stroke(width = strokeW)
                                    )
                                }
                            }

                            // Detected Form Fields bounding boxes
                            if (showDetectedFields) {
                                for (field in detectedFormFieldsForPage) {
                                    val accent = detectedFieldAccentColor(field.kind)
                                    val isFocused = focusedFormFieldId == field.id
                                    val l = field.boundsNorm.left * size.width
                                    val t = field.boundsNorm.top * size.height
                                    val w = (field.boundsNorm.width * size.width).coerceAtLeast(14f)
                                    val h = (field.boundsNorm.height * size.height).coerceAtLeast(14f)
                                    drawRect(
                                        color = accent.copy(alpha = if (isFocused) 0.24f else 0.14f),
                                        topLeft = Offset(l, t),
                                        size = Size(w, h)
                                    )
                                    drawRect(
                                        color = if (isFocused) Color(0xFFD95D39) else accent,
                                        topLeft = Offset(l, t),
                                        size = Size(w, h),
                                        style = Stroke(width = if (isFocused) 3.4f else 2f)
                                    )
                                }
                            }
                        }

                        // Interactive Draggable Sticky Notes & FreeText Callouts
                        StickyNotesOverlayLayer(
                            pageAnnotations = pageAnnotations,
                            pageWidthPx = pageWpx,
                            pageHeightPx = pageHpx,
                            allowDragReposition = selectedTool == AnnotationToolType.PAN,
                            tagPrefix = "editor",
                            onTapAnnotation = { ann ->
                                dialogTextInput = ann.textContent
                                editingAnnotation = ann
                            },
                            onMoveStickyNote = onMoveStickyNote
                        )

                        // Interactive Detected Form Field tap targets in PAN mode
                        if (showDetectedFields && selectedTool == AnnotationToolType.PAN) {
                            val density = LocalDensity.current
                            detectedFormFieldsForPage.forEach { field ->
                                val accent = detectedFieldAccentColor(field.kind)
                                val xPx = (field.boundsNorm.left * pageWpx).roundToInt()
                                val yPx = (field.boundsNorm.top * pageHpx).roundToInt()
                                val wDp = with(density) { (field.boundsNorm.width * pageWpx).coerceAtLeast(28f).toDp() }
                                val hDp = with(density) { (field.boundsNorm.height * pageHpx).coerceAtLeast(24f).toDp() }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .offset { IntOffset(xPx, yPx) }
                                        .size(width = wDp, height = hDp)
                                        .clickable { editingDetectedField = field }
                                        .testTag("editor_form_field_${field.id}"),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    val previewText = when {
                                        field.kind == DetectedFieldKind.CHECKBOX -> if (field.isChecked) "✓" else ""
                                        field.value.isNotBlank() -> field.value
                                        else -> field.label
                                    }
                                    if (previewText.isNotEmpty()) {
                                        Text(
                                            text = previewText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (field.value.isNotBlank() || field.isChecked) {
                                                accent
                                            } else {
                                                accent.copy(alpha = 0.78f)
                                            },
                                            fontWeight = if (field.value.isNotBlank() || field.isChecked) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text("Rendering page...", style = MaterialTheme.typography.bodyMedium)
            }

            // Floating Page Badge
            if (pageInfos.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Page ${currentPageIndex + 1} / ${pageInfos.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            // Expandable Floating Action Menu for Highlighter, Strike-Through, and Text Comment gestures
            FloatingAnnotationMenu(
                selectedTool = selectedTool,
                onSelectTool = onSelectTool,
                tagPrefix = "editor",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
            )
        }

        // Page Thumbnail Strip (when multi-page)
        if (pageInfos.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                itemsIndexed(pageInfos) { idx, _ ->
                    val selected = idx == currentPageIndex
                    val thumb = thumbnails[idx]
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectPage(idx) }
                            .padding(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 38.dp, height = 50.dp)
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Thumbnail page ${idx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text("${idx + 1}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // Annotation Dock
        AnnotationToolDock(
            selectedTool = selectedTool,
            selectedColorArgb = selectedColorArgb,
            strokeWidthPt = strokeWidthPt,
            highlightWidthPt = highlightWidthPt,
            onSelectTool = onSelectTool,
            onSelectColor = onSelectColor,
            onStrokeWidthChange = onStrokeWidthChange,
            onHighlightWidthChange = onHighlightWidthChange
        )
    }

    // Create Sticky Note / Text Box Dialog
    pendingTextPlacement?.let { (tool, normPt) ->
        ViewerCommentDialog(
            title = if (tool == AnnotationToolType.NOTE) "Add Sticky Note" else "Add Text Box",
            initialText = "",
            confirmLabel = "Place",
            showDelete = false,
            isStickyNote = tool == AnnotationToolType.NOTE,
            initialColorArgb = if (tool == AnnotationToolType.NOTE) selectedColorArgb else AnnotationPalette.INK_PRUSSIAN,
            textValue = dialogTextInput,
            onTextChange = { dialogTextInput = it },
            onDismiss = { pendingTextPlacement = null },
            onConfirm = { txt, chosenColor ->
                if (txt.isNotBlank()) {
                    onAddAnnotation(
                        PdfAnnotationItem(
                            id = UUID.randomUUID().toString(),
                            pageIndex = currentPageIndex,
                            type = tool,
                            boundsNorm = NormalizedRect(
                                left = normPt.x,
                                top = normPt.y,
                                right = (normPt.x + 0.24f).coerceAtMost(0.98f),
                                bottom = (normPt.y + 0.09f).coerceAtMost(0.98f)
                            ),
                            colorArgb = if (tool == AnnotationToolType.NOTE) chosenColor else selectedColorArgb,
                            strokeWidthPt = if (tool == AnnotationToolType.FREETEXT) 12f else strokeWidthPt,
                            textContent = txt.trim()
                        )
                    )
                }
                pendingTextPlacement = null
            }
        )
    }

    // Edit or Delete Sticky Note / FreeText Dialog
    editingAnnotation?.let { ann ->
        ViewerCommentDialog(
            title = "${ann.type.label} (${ann.author})",
            initialText = ann.textContent,
            confirmLabel = "Update",
            showDelete = true,
            isStickyNote = ann.type == AnnotationToolType.NOTE,
            initialColorArgb = ann.colorArgb,
            textValue = dialogTextInput,
            onTextChange = { dialogTextInput = it },
            onDismiss = { editingAnnotation = null },
            onConfirm = { txt, chosenColor ->
                onUpdateAnnotationText(
                    ann.id,
                    txt.trim(),
                    if (ann.type == AnnotationToolType.NOTE) chosenColor else null
                )
                editingAnnotation = null
            },
            onDelete = {
                onDeleteAnnotation(ann.id)
                editingAnnotation = null
            }
        )
    }

    editingDetectedField?.let { field ->
        DetectedFieldQuickFillDialog(
            field = field,
            onDismiss = { editingDetectedField = null },
            onApply = { newLabel, newValue, isChecked ->
                onUpdateDetectedField(field.id, newLabel, newValue, isChecked)
                editingDetectedField = null
            },
            onDelete = {
                onDeleteDetectedField(field.id)
                editingDetectedField = null
            }
        )
    }
}

@Composable
private fun AnnotationToolDock(
    selectedTool: AnnotationToolType,
    selectedColorArgb: Int,
    strokeWidthPt: Float,
    highlightWidthPt: Float,
    onSelectTool: (AnnotationToolType) -> Unit,
    onSelectColor: (Int) -> Unit,
    onStrokeWidthChange: (Float) -> Unit,
    onHighlightWidthChange: (Float) -> Unit
) {
    val tools = listOf(
        Triple(AnnotationToolType.PAN, Icons.Outlined.PanTool, "Pan"),
        Triple(AnnotationToolType.INK, Icons.Outlined.Brush, "Draw"),
        Triple(AnnotationToolType.HIGHLIGHT, Icons.Outlined.BorderColor, "Highlight"),
        Triple(AnnotationToolType.FREETEXT, Icons.Outlined.TextFields, "Text Box"),
        Triple(AnnotationToolType.FREEHAND_HIGHLIGHT, Icons.Outlined.Draw, "Marker"),
        Triple(AnnotationToolType.STRIKETHROUGH, Icons.Outlined.StrikethroughS, "Strike"),
        Triple(AnnotationToolType.NOTE, Icons.Outlined.Comment, "Note"),
        Triple(AnnotationToolType.RECTANGLE, Icons.Outlined.CropSquare, "Box"),
        Triple(AnnotationToolType.UNDERLINE, Icons.Outlined.FormatUnderlined, "Underline")
    )

    val isHighlightTool = selectedTool == AnnotationToolType.HIGHLIGHT ||
        selectedTool == AnnotationToolType.FREEHAND_HIGHLIGHT

    val swatches = when {
        isHighlightTool -> listOf(HighlightYellow, HighlightMint, HighlightCoral, HighlightSky)
        selectedTool == AnnotationToolType.NOTE -> listOf(
            Color(AnnotationPalette.STICKY_CANARY),
            Color(AnnotationPalette.STICKY_CORAL),
            Color(AnnotationPalette.STICKY_MINT),
            Color(AnnotationPalette.STICKY_SKY)
        )
        else -> listOf(InkPrussian, InkCrimson, InkForest, InkCharcoal)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(tools) { _, (tool, icon, shortLabel) ->
                    val active = tool == selectedTool
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (active) 1.5.dp else 0.dp,
                                color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectTool(tool) }
                            .testTag("tool_${tool.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = shortLabel,
                                tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (selectedTool != AnnotationToolType.PAN) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnnotationStyleLivePreview(
                        tool = selectedTool,
                        colorArgb = selectedColorArgb,
                        drawStrokeWidthPt = strokeWidthPt,
                        highlightWidthPt = highlightWidthPt
                    )

                    swatches.forEach { color ->
                        val argb = color.toArgb()
                        val chosen = selectedColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(color.copy(alpha = 1f))
                                .border(
                                    width = if (chosen) 3.dp else 1.dp,
                                    color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable { onSelectColor(argb) }
                        )
                    }

                    if (selectedTool == AnnotationToolType.FREEHAND_HIGHLIGHT) {
                        Spacer(Modifier.width(4.dp))
                        Text("Tip", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = highlightWidthPt,
                            onValueChange = onHighlightWidthChange,
                            valueRange = 8f..32f,
                            modifier = Modifier.weight(1f)
                        )
                    } else if (selectedTool in setOf(
                            AnnotationToolType.INK,
                            AnnotationToolType.STRIKETHROUGH,
                            AnnotationToolType.RECTANGLE,
                            AnnotationToolType.UNDERLINE
                        )
                    ) {
                        Spacer(Modifier.width(4.dp))
                        Text("Size", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = strokeWidthPt,
                            onValueChange = onStrokeWidthChange,
                            valueRange = 1.5f..8f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
