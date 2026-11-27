package com.example.viewmodel

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.OcrEngine
import com.example.engine.PdfDocumentEngine
import com.example.model.AnnotationToolType
import com.example.model.NormalizedPoint
import com.example.model.NormalizedRect
import com.example.model.OcrPageResult
import com.example.model.PdfAnnotationItem
import com.example.model.PdfHighlightMetadataRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

@Immutable
data class AnnotationUiState(
    val documentPath: String? = null,
    val annotations: List<PdfAnnotationItem> = emptyList(),
    val savedHighlightMetadataById: Map<String, PdfHighlightMetadataRecord> = emptyMap(),
    val selectedTool: AnnotationToolType = AnnotationToolType.PAN,
    val selectedColorArgb: Int = AnnotationPalette.HIGHLIGHT_YELLOW,
    val drawStrokeWidthPt: Float = 3.2f,
    val highlightWidthPt: Float = 16f,
    val textBoxFontSizePt: Float = 13f,
    val activeStroke: List<NormalizedPoint> = emptyList(),
    val dragStartNorm: NormalizedPoint? = null,
    val dragCurrentNorm: NormalizedPoint? = null,
    val focusedHighlightId: String? = null,
    val pendingNotePlacement: Pair<AnnotationToolType, NormalizedPoint>? = null,
    val editingAnnotationId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false
) {
    val editingAnnotation: PdfAnnotationItem?
        get() = editingAnnotationId?.let { id -> annotations.firstOrNull { it.id == id } }

    fun annotationsForPage(pageIndex: Int): List<PdfAnnotationItem> =
        annotations.filter { it.pageIndex == pageIndex }

    val highlightAnnotations: List<PdfAnnotationItem>
        get() = annotations.filter {
            it.type == AnnotationToolType.HIGHLIGHT || it.type == AnnotationToolType.FREEHAND_HIGHLIGHT
        }
}

object AnnotationPalette {
    val HIGHLIGHT_YELLOW: Int = 0x88FFE14D.toInt()
    val HIGHLIGHT_MINT: Int = 0x887EE8C5.toInt()
    val HIGHLIGHT_CORAL: Int = 0x88FF9E8A.toInt()
    val HIGHLIGHT_SKY: Int = 0x888CC8FF.toInt()

    val INK_PRUSSIAN: Int = 0xFF1E3A5F.toInt()
    val INK_CRIMSON: Int = 0xFFC0392B.toInt()
    val INK_FOREST: Int = 0xFF2E6F5E.toInt()
    val INK_CHARCOAL: Int = 0xFF212428.toInt()

    val STICKY_CANARY: Int = 0xFFFFE57F.toInt()
    val STICKY_CORAL: Int = 0xFFFFAB91.toInt()
    val STICKY_MINT: Int = 0xFFA7F3D0.toInt()
    val STICKY_SKY: Int = 0xFFBAE6FD.toInt()
}

/**
 * Dedicated ViewModel managing PDF Canvas annotation state:
 * freehand drawing (Ink), block & freehand highlighting, sticky notes,
 * live gesture previews, 30-step undo/redo stacks, and PDF persistence.
 */
class AnnotationViewModel(application: Application) : AndroidViewModel(application) {

    private val pdfEngine = PdfDocumentEngine(application.applicationContext)

    private val _uiState = MutableStateFlow(AnnotationUiState())
    val uiState: StateFlow<AnnotationUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<List<PdfAnnotationItem>>()
    private val redoStack = ArrayDeque<List<PdfAnnotationItem>>()
    private var lastLoadedModified: Long = -1L

    fun loadForDocument(pdfFile: File, forceReload: Boolean = false) {
        val current = _uiState.value
        val fileMod = pdfFile.lastModified()
        if (!forceReload && current.documentPath == pdfFile.absolutePath && lastLoadedModified == fileMod) {
            return
        }
        lastLoadedModified = fileMod
        undoStack.clear()
        redoStack.clear()

        _uiState.update {
            it.copy(
                documentPath = pdfFile.absolutePath,
                activeStroke = emptyList(),
                dragStartNorm = null,
                dragCurrentNorm = null,
                pendingNotePlacement = null,
                editingAnnotationId = null,
                canUndo = false,
                canRedo = false,
                hasUnsavedChanges = false
            )
        }

        viewModelScope.launch {
            val loadedAnns = runCatching { pdfEngine.loadAnnotations(pdfFile) }.getOrDefault(emptyList())
            val loadedMeta = runCatching { pdfEngine.loadHighlightMetadata(pdfFile) }
                .getOrDefault(emptyList())
                .associateBy { it.id }

            _uiState.update { state ->
                if (state.documentPath != pdfFile.absolutePath) return@update state
                state.copy(
                    annotations = loadedAnns,
                    savedHighlightMetadataById = loadedMeta,
                    canUndo = false,
                    canRedo = false,
                    hasUnsavedChanges = false
                )
            }
        }
    }

    fun toggleTool(tool: AnnotationToolType) {
        if (tool != AnnotationToolType.PAN && _uiState.value.selectedTool == tool) {
            selectTool(AnnotationToolType.PAN)
        } else {
            selectTool(tool)
        }
    }

    fun selectTool(tool: AnnotationToolType) {
        _uiState.update { state ->
            val defaultColor = when (tool) {
                AnnotationToolType.HIGHLIGHT, AnnotationToolType.FREEHAND_HIGHLIGHT ->
                    AnnotationPalette.HIGHLIGHT_YELLOW
                AnnotationToolType.STRIKETHROUGH -> AnnotationPalette.INK_CRIMSON
                AnnotationToolType.NOTE -> AnnotationPalette.STICKY_CANARY
                AnnotationToolType.INK, AnnotationToolType.FREETEXT,
                AnnotationToolType.RECTANGLE, AnnotationToolType.UNDERLINE ->
                    AnnotationPalette.INK_PRUSSIAN
                AnnotationToolType.PAN -> state.selectedColorArgb
            }
            state.copy(
                selectedTool = tool,
                selectedColorArgb = defaultColor,
                activeStroke = emptyList(),
                dragStartNorm = null,
                dragCurrentNorm = null
            )
        }
    }

    fun selectColor(argb: Int) {
        _uiState.update { it.copy(selectedColorArgb = argb) }
    }

    fun setDrawStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(drawStrokeWidthPt = widthPt.coerceIn(1.5f, 12f)) }
    }

    fun setHighlightWidth(widthPt: Float) {
        _uiState.update { it.copy(highlightWidthPt = widthPt.coerceIn(8f, 32f)) }
    }

    fun setTextBoxFontSize(sizePt: Float) {
        _uiState.update { it.copy(textBoxFontSizePt = sizePt.coerceIn(10f, 24f)) }
    }

    fun setFocusedHighlight(id: String?) {
        _uiState.update { it.copy(focusedHighlightId = id) }
    }

    // --- Live Canvas Stroke Gesture State (Drawing & Freehand Highlight) ---

    fun beginStroke(start: NormalizedPoint) {
        _uiState.update { it.copy(activeStroke = listOf(start)) }
    }

    fun appendStrokePoint(point: NormalizedPoint) {
        _uiState.update { state ->
            val last = state.activeStroke.lastOrNull()
            if (last != null) {
                val dx = point.x - last.x
                val dy = point.y - last.y
                if (dx * dx + dy * dy < 0.000004f) return@update state
            }
            state.copy(activeStroke = state.activeStroke + point)
        }
    }

    fun commitStroke(pageIndex: Int, ocrForPage: OcrPageResult? = null) {
        val state = _uiState.value
        val stroke = state.activeStroke
        val tool = state.selectedTool
        if (stroke.size < 2 || (tool != AnnotationToolType.INK && tool != AnnotationToolType.FREEHAND_HIGHLIGHT)) {
            cancelActiveGesture()
            return
        }

        val isFreehandHl = tool == AnnotationToolType.FREEHAND_HIGHLIGHT
        val strokeWidth = if (isFreehandHl) state.highlightWidthPt else state.drawStrokeWidthPt
        val pad = if (isFreehandHl) (strokeWidth / 612f) * 0.5f else 0.004f
        val bounds = NormalizedRect(
            left = (stroke.minOf { it.x } - pad).coerceIn(0f, 1f),
            top = (stroke.minOf { it.y } - pad).coerceIn(0f, 1f),
            right = (stroke.maxOf { it.x } + pad).coerceIn(0f, 1f),
            bottom = (stroke.maxOf { it.y } + pad).coerceIn(0f, 1f)
        )
        val ocrText = if (isFreehandHl) {
            OcrEngine.extractTextInNormalizedBounds(ocrForPage, bounds)
        } else {
            ""
        }
        val itemId = UUID.randomUUID().toString()
        val newItem = PdfAnnotationItem(
            id = itemId,
            pageIndex = pageIndex,
            type = tool,
            boundsNorm = bounds,
            strokesNorm = listOf(stroke),
            colorArgb = state.selectedColorArgb,
            strokeWidthPt = strokeWidth,
            textContent = ocrText
        )

        commitAnnotationList(
            nextList = state.annotations + newItem,
            focusedHighlightId = if (isFreehandHl) itemId else state.focusedHighlightId
        )
    }

    // --- Live Canvas Rect Gesture State (Block Highlight / Rectangle / Underline) ---

    fun beginRectDrag(start: NormalizedPoint) {
        _uiState.update { it.copy(dragStartNorm = start, dragCurrentNorm = start) }
    }

    fun updateRectDrag(current: NormalizedPoint) {
        _uiState.update { it.copy(dragCurrentNorm = current) }
    }

    fun commitRectDrag(pageIndex: Int, ocrForPage: OcrPageResult? = null) {
        val state = _uiState.value
        val a = state.dragStartNorm
        val b = state.dragCurrentNorm
        val tool = state.selectedTool
        if (a == null || b == null) {
            cancelActiveGesture()
            return
        }

        val rect = NormalizedRect(
            left = min(a.x, b.x),
            top = min(a.y, b.y),
            right = max(a.x, b.x).coerceAtLeast(min(a.x, b.x) + 0.035f).coerceAtMost(0.99f),
            bottom = max(a.y, b.y).coerceAtLeast(min(a.y, b.y) + 0.018f).coerceAtMost(0.99f)
        )
        val isBlockHl = tool == AnnotationToolType.HIGHLIGHT
        val isStrike = tool == AnnotationToolType.STRIKETHROUGH
        val ocrText = if (isBlockHl || isStrike) {
            OcrEngine.extractTextInNormalizedBounds(ocrForPage, rect)
        } else {
            ""
        }
        val itemId = UUID.randomUUID().toString()
        val newItem = PdfAnnotationItem(
            id = itemId,
            pageIndex = pageIndex,
            type = tool,
            boundsNorm = rect,
            colorArgb = state.selectedColorArgb,
            strokeWidthPt = state.drawStrokeWidthPt,
            textContent = ocrText
        )

        commitAnnotationList(
            nextList = state.annotations + newItem,
            focusedHighlightId = if (isBlockHl) itemId else state.focusedHighlightId
        )
    }

    fun addBlockHighlightFromOcr(pageIndex: Int, bounds: NormalizedRect, text: String) {
        val state = _uiState.value
        val itemId = UUID.randomUUID().toString()
        val newItem = PdfAnnotationItem(
            id = itemId,
            pageIndex = pageIndex,
            type = AnnotationToolType.HIGHLIGHT,
            boundsNorm = bounds,
            colorArgb = state.selectedColorArgb,
            textContent = text.replace('\n', ' ').trim().take(220)
        )
        commitAnnotationList(
            nextList = state.annotations + newItem,
            focusedHighlightId = itemId
        )
    }

    fun addStrikeThroughFromOcr(pageIndex: Int, bounds: NormalizedRect, text: String) {
        val state = _uiState.value
        val newItem = PdfAnnotationItem(
            id = UUID.randomUUID().toString(),
            pageIndex = pageIndex,
            type = AnnotationToolType.STRIKETHROUGH,
            boundsNorm = bounds,
            colorArgb = state.selectedColorArgb,
            strokeWidthPt = state.drawStrokeWidthPt,
            textContent = text.replace('\n', ' ').trim().take(220)
        )
        commitAnnotationList(nextList = state.annotations + newItem)
    }

    fun cancelActiveGesture() {
        _uiState.update {
            it.copy(
                activeStroke = emptyList(),
                dragStartNorm = null,
                dragCurrentNorm = null
            )
        }
    }

    // --- Sticky Note & Text Callout Management ---

    fun requestNotePlacement(tool: AnnotationToolType, normPoint: NormalizedPoint) {
        _uiState.update { it.copy(pendingNotePlacement = tool to normPoint) }
    }

    fun dismissNotePlacement() {
        _uiState.update { it.copy(pendingNotePlacement = null) }
    }

    fun confirmNotePlacement(pageIndex: Int, text: String, colorArgb: Int? = null) {
        val state = _uiState.value
        val (tool, normPt) = state.pendingNotePlacement ?: return
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            dismissNotePlacement()
            return
        }
        val chosenColor = colorArgb ?: state.selectedColorArgb
        val widthNorm = if (tool == AnnotationToolType.NOTE) 0.16f else 0.22f
        val heightNorm = if (tool == AnnotationToolType.NOTE) 0.08f else 0.06f
        val newItem = PdfAnnotationItem(
            id = UUID.randomUUID().toString(),
            pageIndex = pageIndex,
            type = tool,
            boundsNorm = NormalizedRect(
                left = normPt.x.coerceIn(0.01f, 0.92f),
                top = normPt.y.coerceIn(0.01f, 0.92f),
                right = (normPt.x + widthNorm).coerceAtMost(0.99f),
                bottom = (normPt.y + heightNorm).coerceAtMost(0.99f)
            ),
            colorArgb = chosenColor,
            strokeWidthPt = if (tool == AnnotationToolType.FREETEXT) state.textBoxFontSizePt else state.drawStrokeWidthPt,
            textContent = cleanText
        )
        commitAnnotationList(
            nextList = state.annotations + newItem,
            clearPendingNote = true
        )
    }

    fun openAnnotationEditor(annotationId: String) {
        _uiState.update { it.copy(editingAnnotationId = annotationId) }
    }

    fun dismissAnnotationEditor() {
        _uiState.update { it.copy(editingAnnotationId = null) }
    }

    fun updateAnnotation(id: String, newText: String, newColorArgb: Int? = null) {
        val state = _uiState.value
        val updated = state.annotations.map { item ->
            if (item.id == id) {
                item.copy(
                    textContent = newText.trim(),
                    colorArgb = newColorArgb ?: item.colorArgb,
                    fromExistingPdf = false
                )
            } else {
                item
            }
        }
        commitAnnotationList(nextList = updated, clearEditing = true)
    }

    fun moveStickyNote(id: String, newLeftNorm: Float, newTopNorm: Float) {
        val state = _uiState.value
        val target = state.annotations.firstOrNull { it.id == id } ?: return
        val w = target.boundsNorm.width.coerceAtLeast(0.08f)
        val h = target.boundsNorm.height.coerceAtLeast(0.05f)
        val clampedLeft = newLeftNorm.coerceIn(0.01f, (1f - w).coerceAtLeast(0.02f))
        val clampedTop = newTopNorm.coerceIn(0.01f, (1f - h).coerceAtLeast(0.02f))
        val updated = state.annotations.map { item ->
            if (item.id == id) {
                item.copy(
                    boundsNorm = NormalizedRect(
                        left = clampedLeft,
                        top = clampedTop,
                        right = (clampedLeft + w).coerceAtMost(0.99f),
                        bottom = (clampedTop + h).coerceAtMost(0.99f)
                    ),
                    fromExistingPdf = false
                )
            } else {
                item
            }
        }
        commitAnnotationList(nextList = updated)
    }

    fun deleteAnnotation(id: String) {
        val state = _uiState.value
        val next = state.annotations.filterNot { it.id == id }
        val nextFocused = if (state.focusedHighlightId == id) null else state.focusedHighlightId
        commitAnnotationList(
            nextList = next,
            focusedHighlightId = nextFocused,
            clearEditing = state.editingAnnotationId == id
        )
    }

    fun clearPageAnnotations(pageIndex: Int) {
        val state = _uiState.value
        if (state.annotations.none { it.pageIndex == pageIndex }) return
        val next = state.annotations.filterNot { it.pageIndex == pageIndex }
        commitAnnotationList(nextList = next, clearEditing = true)
    }

    // --- Undo / Redo ---

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val current = _uiState.value.annotations
        redoStack.addLast(current)
        _uiState.update {
            it.copy(
                annotations = prev,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasUnsavedChanges = true,
                activeStroke = emptyList(),
                dragStartNorm = null,
                dragCurrentNorm = null
            )
        }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val current = _uiState.value.annotations
        undoStack.addLast(current)
        _uiState.update {
            it.copy(
                annotations = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasUnsavedChanges = true,
                activeStroke = emptyList(),
                dragStartNorm = null,
                dragCurrentNorm = null
            )
        }
    }

    // --- PDF Persistence ---

    fun saveToPdf(
        pdfFile: File,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (_uiState.value.isSaving) return
        val snapshot = _uiState.value.annotations
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            pdfEngine.saveAnnotationsToPdf(pdfFile, snapshot)
                .onSuccess {
                    undoStack.clear()
                    redoStack.clear()
                    lastLoadedModified = pdfFile.lastModified()
                    val reloadedAnns = runCatching { pdfEngine.loadAnnotations(pdfFile) }.getOrDefault(snapshot)
                    val reloadedMeta = runCatching { pdfEngine.loadHighlightMetadata(pdfFile) }
                        .getOrDefault(emptyList())
                        .associateBy { it.id }
                    _uiState.update {
                        it.copy(
                            annotations = reloadedAnns,
                            savedHighlightMetadataById = reloadedMeta,
                            canUndo = false,
                            canRedo = false,
                            hasUnsavedChanges = false,
                            isSaving = false
                        )
                    }
                    onSuccess()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSaving = false) }
                    onError(err.message ?: "Failed to save annotations")
                }
        }
    }

    private fun commitAnnotationList(
        nextList: List<PdfAnnotationItem>,
        focusedHighlightId: String? = _uiState.value.focusedHighlightId,
        clearPendingNote: Boolean = false,
        clearEditing: Boolean = false
    ) {
        val prev = _uiState.value.annotations
        undoStack.addLast(prev)
        if (undoStack.size > 30) undoStack.removeFirst()
        redoStack.clear()

        _uiState.update { state ->
            state.copy(
                annotations = nextList,
                focusedHighlightId = focusedHighlightId,
                activeStroke = emptyList(),
                dragStartNorm = null,
                dragCurrentNorm = null,
                pendingNotePlacement = if (clearPendingNote) null else state.pendingNotePlacement,
                editingAnnotationId = if (clearEditing) null else state.editingAnnotationId,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                hasUnsavedChanges = true
            )
        }
    }
}
