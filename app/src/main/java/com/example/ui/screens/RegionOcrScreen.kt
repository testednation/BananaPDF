package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.NormalizedRect
import com.example.model.OcrRegionExtractionResult
import com.example.model.PdfPageInfo
import com.example.model.WorkspaceDocument
import com.example.ui.theme.StudioMonoFamily
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class RegionDragMode {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE,
    DRAW_NEW
}

private val DEFAULT_SELECTION = NormalizedRect(
    left = 0.10f,
    top = 0.16f,
    right = 0.90f,
    bottom = 0.48f
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegionOcrScreen(
    doc: WorkspaceDocument,
    pageInfos: List<PdfPageInfo>,
    currentPageIndex: Int,
    renderedBitmap: Bitmap?,
    isRunningRegionOcr: Boolean,
    latestResult: OcrRegionExtractionResult?,
    history: List<OcrRegionExtractionResult>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onExtractRegionOcr: (pageIndex: Int, regionNorm: NormalizedRect) -> Unit,
    onSelectHistoryResult: (OcrRegionExtractionResult) -> Unit,
    onClearHistory: () -> Unit,
    onShareExtractedText: (text: String, subject: String) -> Unit,
    onExportExtractedText: (suggestedFileName: String, text: String) -> Unit
) {
    BackHandler { onBack() }

    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val totalPages = pageInfos.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
    var selectionRect by remember(doc.id, currentPageIndex) { mutableStateOf(DEFAULT_SELECTION) }
    var isActivelyDragging by remember { mutableStateOf(false) }

    val activeResultForPage = remember(latestResult, currentPageIndex) {
        latestResult?.takeIf { it.pageIndex == currentPageIndex }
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
                            .testTag("region_ocr_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Area OCR Scanner",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${doc.displayName} • Page ${currentPageIndex + 1} / $totalPages",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onSelectPage((currentPageIndex - 1).coerceAtLeast(0)) },
                        enabled = currentPageIndex > 0 && !isRunningRegionOcr,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("region_ocr_prev_page_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.NavigateBefore, contentDescription = "Previous page")
                    }
                    IconButton(
                        onClick = { onSelectPage((currentPageIndex + 1).coerceAtMost(totalPages - 1)) },
                        enabled = currentPageIndex < totalPages - 1 && !isRunningRegionOcr,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("region_ocr_next_page_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.NavigateNext, contentDescription = "Next page")
                    }
                    IconButton(
                        onClick = { selectionRect = DEFAULT_SELECTION },
                        enabled = !isRunningRegionOcr,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("region_ocr_reset_selection_btn")
                    ) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = "Reset selection area")
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            val isWideLayout = maxWidth >= 760.dp

            if (isWideLayout) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.25f)
                            .fillMaxHeight()
                    ) {
                        RegionPresetStrip(
                            selection = selectionRect,
                            enabled = !isRunningRegionOcr,
                            onApplyPreset = { selectionRect = it }
                        )
                        RegionSelectionCanvas(
                            bitmap = renderedBitmap,
                            selectionRect = selectionRect,
                            isDragging = isActivelyDragging,
                            detectedBlocks = activeResultForPage?.blocks.orEmpty(),
                            onSelectionChange = { selectionRect = it },
                            onDraggingChange = { isActivelyDragging = it },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }

                    RegionOcrResultsPanel(
                        doc = doc,
                        currentPageIndex = currentPageIndex,
                        selectionRect = selectionRect,
                        isRunningOcr = isRunningRegionOcr,
                        latestResult = latestResult,
                        history = history,
                        onRunExtract = { onExtractRegionOcr(currentPageIndex, selectionRect) },
                        onCopyText = { text ->
                            clipboard.setText(AnnotatedString(text))
                            scope.launch {
                                snackbarHostState.showSnackbar("Copied extracted region text to clipboard.")
                            }
                        },
                        onShareText = { text ->
                            onShareExtractedText(text, "${doc.displayName} (Page ${currentPageIndex + 1} OCR)")
                        },
                        onExportText = { text ->
                            val base = doc.displayName.removeSuffix(".pdf").removeSuffix(".PDF")
                            onExportExtractedText("${base}_p${currentPageIndex + 1}_region_ocr.txt", text)
                        },
                        onSelectHistoryItem = { item ->
                            if (item.pageIndex != currentPageIndex) {
                                onSelectPage(item.pageIndex)
                            }
                            selectionRect = item.regionNorm
                            onSelectHistoryResult(item)
                        },
                        onClearHistory = onClearHistory,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(end = 14.dp, top = 10.dp, bottom = 10.dp)
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    RegionPresetStrip(
                        selection = selectionRect,
                        enabled = !isRunningRegionOcr,
                        onApplyPreset = { selectionRect = it }
                    )

                    RegionSelectionCanvas(
                        bitmap = renderedBitmap,
                        selectionRect = selectionRect,
                        isDragging = isActivelyDragging,
                        detectedBlocks = activeResultForPage?.blocks.orEmpty(),
                        onSelectionChange = { selectionRect = it },
                        onDraggingChange = { isActivelyDragging = it },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                    ) {
                        RegionOcrResultsPanel(
                            doc = doc,
                            currentPageIndex = currentPageIndex,
                            selectionRect = selectionRect,
                            isRunningOcr = isRunningRegionOcr,
                            latestResult = latestResult,
                            history = history,
                            onRunExtract = { onExtractRegionOcr(currentPageIndex, selectionRect) },
                            onCopyText = { text ->
                                clipboard.setText(AnnotatedString(text))
                                scope.launch {
                                    snackbarHostState.showSnackbar("Copied extracted region text to clipboard.")
                                }
                            },
                            onShareText = { text ->
                                onShareExtractedText(text, "${doc.displayName} (Page ${currentPageIndex + 1} OCR)")
                            },
                            onExportText = { text ->
                                val base = doc.displayName.removeSuffix(".pdf").removeSuffix(".PDF")
                                onExportExtractedText("${base}_p${currentPageIndex + 1}_region_ocr.txt", text)
                            },
                            onSelectHistoryItem = { item ->
                                if (item.pageIndex != currentPageIndex) {
                                    onSelectPage(item.pageIndex)
                                }
                                selectionRect = item.regionNorm
                                onSelectHistoryResult(item)
                            },
                            onClearHistory = onClearHistory,
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RegionPresetStrip(
    selection: NormalizedRect,
    enabled: Boolean,
    onApplyPreset: (NormalizedRect) -> Unit
) {
    val pctW = (selection.width * 100f).roundToInt().coerceIn(1, 100)
    val pctH = (selection.height * 100f).roundToInt().coerceIn(1, 100)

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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CropFree,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "$pctW% × $pctH%",
                        fontFamily = StudioMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            AssistChip(
                onClick = { onApplyPreset(NormalizedRect(0.06f, 0.06f, 0.94f, 0.48f)) },
                enabled = enabled,
                label = { Text("Top Half") },
                modifier = Modifier.testTag("region_preset_top_half")
            )
            AssistChip(
                onClick = { onApplyPreset(NormalizedRect(0.06f, 0.50f, 0.94f, 0.94f)) },
                enabled = enabled,
                label = { Text("Bottom Half") },
                modifier = Modifier.testTag("region_preset_bottom_half")
            )
            AssistChip(
                onClick = { onApplyPreset(NormalizedRect(0.14f, 0.28f, 0.86f, 0.72f)) },
                enabled = enabled,
                label = { Text("Center") },
                modifier = Modifier.testTag("region_preset_center")
            )
            AssistChip(
                onClick = { onApplyPreset(NormalizedRect(0.02f, 0.02f, 0.98f, 0.98f)) },
                enabled = enabled,
                label = { Text("Full Page") },
                modifier = Modifier.testTag("region_preset_full_page")
            )
        }
    }
}

@Composable
private fun RegionSelectionCanvas(
    bitmap: Bitmap?,
    selectionRect: NormalizedRect,
    isDragging: Boolean,
    detectedBlocks: List<com.example.model.OcrBlockResult>,
    onSelectionChange: (NormalizedRect) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestSelection by rememberUpdatedState(selectionRect)
    val latestOnSelectionChange by rememberUpdatedState(onSelectionChange)
    val latestOnDraggingChange by rememberUpdatedState(onDraggingChange)
    val density = LocalDensity.current
    val handleHitRadiusPx = with(density) { 28.dp.toPx() }
    val accentColor = MaterialTheme.colorScheme.tertiary
    val handleFill = MaterialTheme.colorScheme.surface
    val blockHighlightColor = MaterialTheme.colorScheme.tertiary

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (bitmap == null || bitmap.isRecycled) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator()
                Text(
                    text = "Rendering PDF page…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Box
        }

        val pageAspect = (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f))
            .coerceIn(0.45f, 2.2f)

        Box(
            modifier = Modifier
                .aspectRatio(pageAspect, matchHeightConstraintsFirst = false)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .background(Color.White)
                .testTag("region_ocr_page_canvas")
                .pointerInput(bitmap) {
                    var dragMode = RegionDragMode.NONE
                    var drawAnchor = Offset.Zero
                    var startRect = NormalizedRect(0f, 0f, 1f, 1f)
                    var totalDragPx = Offset.Zero

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val cur = latestSelection
                            startRect = cur
                            totalDragPx = Offset.Zero
                            drawAnchor = startOffset

                            val tl = Offset(cur.left * w, cur.top * h)
                            val tr = Offset(cur.right * w, cur.top * h)
                            val bl = Offset(cur.left * w, cur.bottom * h)
                            val br = Offset(cur.right * w, cur.bottom * h)

                            val distances = listOf(
                                RegionDragMode.TOP_LEFT to hypot(startOffset.x - tl.x, startOffset.y - tl.y),
                                RegionDragMode.TOP_RIGHT to hypot(startOffset.x - tr.x, startOffset.y - tr.y),
                                RegionDragMode.BOTTOM_LEFT to hypot(startOffset.x - bl.x, startOffset.y - bl.y),
                                RegionDragMode.BOTTOM_RIGHT to hypot(startOffset.x - br.x, startOffset.y - br.y)
                            )
                            val nearestCorner = distances.minByOrNull { it.second }

                            dragMode = when {
                                nearestCorner != null && nearestCorner.second <= handleHitRadiusPx ->
                                    nearestCorner.first
                                startOffset.x in tl.x..tr.x && startOffset.y in tl.y..bl.y ->
                                    RegionDragMode.MOVE
                                else ->
                                    RegionDragMode.DRAW_NEW
                            }
                            latestOnDraggingChange(true)
                        },
                        onDragEnd = {
                            dragMode = RegionDragMode.NONE
                            latestOnDraggingChange(false)
                        },
                        onDragCancel = {
                            dragMode = RegionDragMode.NONE
                            latestOnDraggingChange(false)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            totalDragPx += dragAmount
                            val dx = totalDragPx.x / w
                            val dy = totalDragPx.y / h
                            val minSize = 0.05f

                            val updated = when (dragMode) {
                                RegionDragMode.TOP_LEFT -> NormalizedRect(
                                    left = (startRect.left + dx).coerceIn(0f, startRect.right - minSize),
                                    top = (startRect.top + dy).coerceIn(0f, startRect.bottom - minSize),
                                    right = startRect.right,
                                    bottom = startRect.bottom
                                )
                                RegionDragMode.TOP_RIGHT -> NormalizedRect(
                                    left = startRect.left,
                                    top = (startRect.top + dy).coerceIn(0f, startRect.bottom - minSize),
                                    right = (startRect.right + dx).coerceIn(startRect.left + minSize, 1f),
                                    bottom = startRect.bottom
                                )
                                RegionDragMode.BOTTOM_LEFT -> NormalizedRect(
                                    left = (startRect.left + dx).coerceIn(0f, startRect.right - minSize),
                                    top = startRect.top,
                                    right = startRect.right,
                                    bottom = (startRect.bottom + dy).coerceIn(startRect.top + minSize, 1f)
                                )
                                RegionDragMode.BOTTOM_RIGHT -> NormalizedRect(
                                    left = startRect.left,
                                    top = startRect.top,
                                    right = (startRect.right + dx).coerceIn(startRect.left + minSize, 1f),
                                    bottom = (startRect.bottom + dy).coerceIn(startRect.top + minSize, 1f)
                                )
                                RegionDragMode.MOVE -> {
                                    val boxW = startRect.width
                                    val boxH = startRect.height
                                    val newL = (startRect.left + dx).coerceIn(0f, (1f - boxW).coerceAtLeast(0f))
                                    val newT = (startRect.top + dy).coerceIn(0f, (1f - boxH).coerceAtLeast(0f))
                                    NormalizedRect(
                                        left = newL,
                                        top = newT,
                                        right = (newL + boxW).coerceAtMost(1f),
                                        bottom = (newT + boxH).coerceAtMost(1f)
                                    )
                                }
                                RegionDragMode.DRAW_NEW -> {
                                    val curPos = change.position
                                    val x1 = (drawAnchor.x / w).coerceIn(0f, 1f)
                                    val y1 = (drawAnchor.y / h).coerceIn(0f, 1f)
                                    val x2 = (curPos.x / w).coerceIn(0f, 1f)
                                    val y2 = (curPos.y / h).coerceIn(0f, 1f)
                                    val l = minOf(x1, x2).coerceIn(0f, 1f - minSize)
                                    val t = minOf(y1, y2).coerceIn(0f, 1f - minSize)
                                    val r = maxOf(x1, x2).coerceIn(l + minSize, 1f)
                                    val b = maxOf(y1, y2).coerceIn(t + minSize, 1f)
                                    NormalizedRect(left = l, top = t, right = r, bottom = b)
                                }
                                RegionDragMode.NONE -> latestSelection
                            }
                            latestOnSelectionChange(updated)
                        }
                    )
                }
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "PDF page for region OCR selection",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val cw = size.width
                val ch = size.height
                val left = selectionRect.left * cw
                val top = selectionRect.top * ch
                val right = selectionRect.right * cw
                val bottom = selectionRect.bottom * ch
                val selW = (right - left).coerceAtLeast(1f)
                val selH = (bottom - top).coerceAtLeast(1f)

                // Dim outside selection area in 4 clean bands
                val scrimColor = Color(0x800F1C2E)
                if (top > 0f) {
                    drawRect(scrimColor, Offset.Zero, Size(cw, top))
                }
                if (bottom < ch) {
                    drawRect(scrimColor, Offset(0f, bottom), Size(cw, ch - bottom))
                }
                if (left > 0f) {
                    drawRect(scrimColor, Offset(0f, top), Size(left, selH))
                }
                if (right < cw) {
                    drawRect(scrimColor, Offset(right, top), Size(cw - right, selH))
                }

                // Draw recognized OCR blocks inside the selected area
                for (block in detectedBlocks) {
                    val bL = block.boundsNorm.left * cw
                    val bT = block.boundsNorm.top * ch
                    val bW = (block.boundsNorm.width * cw).coerceAtLeast(2f)
                    val bH = (block.boundsNorm.height * ch).coerceAtLeast(2f)
                    drawRect(
                        color = blockHighlightColor.copy(alpha = 0.20f),
                        topLeft = Offset(bL, bT),
                        size = Size(bW, bH)
                    )
                    drawRect(
                        color = blockHighlightColor.copy(alpha = 0.78f),
                        topLeft = Offset(bL, bT),
                        size = Size(bW, bH),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                // Subtle rule-of-thirds grid while dragging
                if (isDragging) {
                    val gridColor = Color.White.copy(alpha = 0.45f)
                    val gridStroke = 1.dp.toPx()
                    drawLine(gridColor, Offset(left + selW / 3f, top), Offset(left + selW / 3f, bottom), gridStroke)
                    drawLine(gridColor, Offset(left + selW * 2f / 3f, top), Offset(left + selW * 2f / 3f, bottom), gridStroke)
                    drawLine(gridColor, Offset(left, top + selH / 3f), Offset(right, top + selH / 3f), gridStroke)
                    drawLine(gridColor, Offset(left, top + selH * 2f / 3f), Offset(right, top + selH * 2f / 3f), gridStroke)
                }

                // Crisp selection border
                drawRect(
                    color = Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(left, top),
                    size = Size(selW, selH),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawRect(
                    color = accentColor,
                    topLeft = Offset(left, top),
                    size = Size(selW, selH),
                    style = Stroke(width = 2.dp.toPx())
                )

                // L-shaped corner brackets & circular grab handles
                val bracketLen = minOf(18.dp.toPx(), selW * 0.35f, selH * 0.35f)
                val bracketStroke = 3.5.dp.toPx()
                val knobRadius = 6.5.dp.toPx()

                // Top-left bracket
                drawLine(accentColor, Offset(left, top), Offset(left + bracketLen, top), bracketStroke, StrokeCap.Round)
                drawLine(accentColor, Offset(left, top), Offset(left, top + bracketLen), bracketStroke, StrokeCap.Round)
                // Top-right bracket
                drawLine(accentColor, Offset(right, top), Offset(right - bracketLen, top), bracketStroke, StrokeCap.Round)
                drawLine(accentColor, Offset(right, top), Offset(right, top + bracketLen), bracketStroke, StrokeCap.Round)
                // Bottom-left bracket
                drawLine(accentColor, Offset(left, bottom), Offset(left + bracketLen, bottom), bracketStroke, StrokeCap.Round)
                drawLine(accentColor, Offset(left, bottom), Offset(left, bottom - bracketLen), bracketStroke, StrokeCap.Round)
                // Bottom-right bracket
                drawLine(accentColor, Offset(right, bottom), Offset(right - bracketLen, bottom), bracketStroke, StrokeCap.Round)
                drawLine(accentColor, Offset(right, bottom), Offset(right, bottom - bracketLen), bracketStroke, StrokeCap.Round)

                val corners = listOf(
                    Offset(left, top),
                    Offset(right, top),
                    Offset(left, bottom),
                    Offset(right, bottom)
                )
                for (corner in corners) {
                    drawCircle(color = handleFill, radius = knobRadius, center = corner)
                    drawCircle(
                        color = accentColor,
                        radius = knobRadius,
                        center = corner,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            }
        }
    }
}

@Composable
private fun RegionOcrResultsPanel(
    doc: WorkspaceDocument,
    currentPageIndex: Int,
    selectionRect: NormalizedRect,
    isRunningOcr: Boolean,
    latestResult: OcrRegionExtractionResult?,
    history: List<OcrRegionExtractionResult>,
    onRunExtract: () -> Unit,
    onCopyText: (String) -> Unit,
    onShareText: (String) -> Unit,
    onExportText: (String) -> Unit,
    onSelectHistoryItem: (OcrRegionExtractionResult) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Primary Extract CTA
        Button(
            onClick = onRunExtract,
            enabled = !isRunningOcr,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("region_ocr_extract_btn")
        ) {
            Icon(
                imageVector = Icons.Outlined.DocumentScanner,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (isRunningOcr) "Running On-Device ML Kit OCR…"
                else "Extract Text from Selected Area"
            )
        }

        if (isRunningOcr) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (latestResult == null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Drag corners to resize, drag inside to move, or draw a new box anywhere on the page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Selected region: (${(selectionRect.left * 100).roundToInt()}%, ${(selectionRect.top * 100).roundToInt()}%) to (${(selectionRect.right * 100).roundToInt()}%, ${(selectionRect.bottom * 100).roundToInt()}%)",
                        fontFamily = StudioMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("region_ocr_result_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Page ${latestResult.pageIndex + 1} • ${latestResult.wordCount} words • ${latestResult.durationMs}ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${latestResult.croppedWidthPx}×${latestResult.croppedHeightPx}px",
                            fontFamily = StudioMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                text = latestResult.extractedText.ifBlank {
                                    "No text detected inside the selected area. Try expanding the selection box."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (latestResult.extractedText.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onCopyText(latestResult.extractedText) },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("region_ocr_copy_btn")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Copy")
                            }
                            OutlinedButton(
                                onClick = { onShareText(latestResult.extractedText) },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("region_ocr_share_btn")
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Share")
                            }
                            OutlinedButton(
                                onClick = { onExportText(latestResult.extractedText) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("region_ocr_export_btn")
                            ) {
                                Icon(Icons.Outlined.FileDownload, contentDescription = "Save extracted text", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        if (history.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Captures (${history.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                val combined = history.reversed().mapIndexed { idx, item ->
                                    "[#${idx + 1} • Page ${item.pageIndex + 1}]\n${item.extractedText}"
                                }.joinToString("\n\n")
                                onCopyText(combined)
                            },
                            modifier = Modifier.testTag("region_ocr_copy_all_btn")
                        ) {
                            Text("Copy All")
                        }
                        IconButton(
                            onClick = onClearHistory,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("region_ocr_clear_history_btn")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear capture history")
                        }
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(history, key = { _, item -> item.id }) { idx, item ->
                        val isSelected = latestResult?.id == item.id
                        Surface(
                            onClick = { onSelectHistoryItem(item) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .width(180.dp)
                                .testTag("region_ocr_history_item_$idx")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Page ${item.pageIndex + 1} • ${item.wordCount}w",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                                Text(
                                    text = item.extractedText.ifBlank { "(No text)" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
