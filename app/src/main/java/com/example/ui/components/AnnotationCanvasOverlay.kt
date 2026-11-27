package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AnnotationToolType
import com.example.model.NormalizedPoint
import com.example.model.PdfAnnotationItem
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Builds a smooth quadratic Bézier [Path] from normalized stroke coordinates
 * so freehand drawing and highlighting render crisply on Compose [Canvas].
 */
fun buildSmoothStrokePath(
    points: List<NormalizedPoint>,
    canvasWidth: Float,
    canvasHeight: Float
): Path {
    val path = Path()
    if (points.isEmpty()) return path
    val firstX = points.first().x * canvasWidth
    val firstY = points.first().y * canvasHeight
    path.moveTo(firstX, firstY)
    if (points.size == 1) {
        path.lineTo(firstX + 0.5f, firstY + 0.5f)
        return path
    }
    for (i in 1 until points.size) {
        val prevX = points[i - 1].x * canvasWidth
        val prevY = points[i - 1].y * canvasHeight
        val currX = points[i].x * canvasWidth
        val currY = points[i].y * canvasHeight
        val midX = (prevX + currX) * 0.5f
        val midY = (prevY + currY) * 0.5f
        if (i == 1) {
            path.lineTo(midX, midY)
        } else {
            path.quadraticTo(prevX, prevY, midX, midY)
        }
    }
    val last = points.last()
    path.lineTo(last.x * canvasWidth, last.y * canvasHeight)
    return path
}

/**
 * Shared [DrawScope] renderer for saved page annotations and live in-progress gestures
 * (smooth freehand drawing, block & freehand highlights, underlines, rectangles).
 */
fun DrawScope.drawPageAnnotations(
    pageAnnotations: List<PdfAnnotationItem>,
    selectedTool: AnnotationToolType,
    selectedColorArgb: Int,
    drawStrokeWidthPt: Float,
    highlightWidthPt: Float,
    activeStroke: List<NormalizedPoint>,
    dragStartNorm: NormalizedPoint?,
    dragCurrentNorm: NormalizedPoint?,
    focusedHighlightId: String? = null
) {
    val scaleFactor = (size.width / 612f).coerceAtLeast(0.5f)

    for (ann in pageAnnotations) {
        val c = Color(ann.colorArgb)
        val l = ann.boundsNorm.left * size.width
        val t = ann.boundsNorm.top * size.height
        val r = ann.boundsNorm.right * size.width
        val b = ann.boundsNorm.bottom * size.height
        val w = (r - l).coerceAtLeast(8f)
        val h = (b - t).coerceAtLeast(8f)

        when (ann.type) {
            AnnotationToolType.HIGHLIGHT -> {
                drawRect(
                    color = c.copy(alpha = 0.42f),
                    topLeft = Offset(l, t),
                    size = Size(w, h)
                )
                if (focusedHighlightId == ann.id) {
                    drawRect(
                        color = Color(0xFFD95D39),
                        topLeft = Offset(l, t),
                        size = Size(w, h),
                        style = Stroke(width = 3f)
                    )
                }
            }
            AnnotationToolType.FREEHAND_HIGHLIGHT -> {
                val pxStrokeW = (ann.strokeWidthPt * scaleFactor).coerceAtLeast(10f)
                for (stroke in ann.strokesNorm) {
                    if (stroke.size < 2) continue
                    val path = buildSmoothStrokePath(stroke, size.width, size.height)
                    drawPath(
                        path = path,
                        color = c.copy(alpha = 0.42f),
                        style = Stroke(
                            width = pxStrokeW,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
                if (focusedHighlightId == ann.id) {
                    drawRect(
                        color = Color(0xFFD95D39),
                        topLeft = Offset(l, t),
                        size = Size(w, h),
                        style = Stroke(width = 2.5f)
                    )
                }
            }
            AnnotationToolType.INK -> {
                val pxStrokeW = (ann.strokeWidthPt * scaleFactor * 1.15f).coerceAtLeast(2.2f)
                for (stroke in ann.strokesNorm) {
                    if (stroke.size < 2) continue
                    val path = buildSmoothStrokePath(stroke, size.width, size.height)
                    drawPath(
                        path = path,
                        color = c,
                        style = Stroke(
                            width = pxStrokeW,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
            AnnotationToolType.STRIKETHROUGH -> {
                val midY = (t + b) * 0.5f
                drawLine(
                    color = c.copy(alpha = 0.94f),
                    start = Offset(l, midY),
                    end = Offset(r, midY),
                    strokeWidth = (ann.strokeWidthPt * scaleFactor * 1.15f).coerceAtLeast(2.4f),
                    cap = StrokeCap.Round
                )
            }
            AnnotationToolType.UNDERLINE -> {
                drawLine(
                    color = c,
                    start = Offset(l, b),
                    end = Offset(r, b),
                    strokeWidth = (ann.strokeWidthPt * scaleFactor * 1.1f).coerceAtLeast(2f),
                    cap = StrokeCap.Round
                )
            }
            AnnotationToolType.RECTANGLE -> {
                drawRect(
                    color = c,
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    style = Stroke(width = (ann.strokeWidthPt * scaleFactor * 1.1f).coerceAtLeast(2f))
                )
            }
            else -> Unit
        }
    }

    // Live in-progress stroke preview (Freehand Drawing or Freehand Highlighter)
    if (activeStroke.size >= 2) {
        val path = buildSmoothStrokePath(activeStroke, size.width, size.height)
        val isFreehandHl = selectedTool == AnnotationToolType.FREEHAND_HIGHLIGHT
        val previewWidth = if (isFreehandHl) {
            (highlightWidthPt * scaleFactor).coerceAtLeast(10f)
        } else {
            (drawStrokeWidthPt * scaleFactor * 1.15f).coerceAtLeast(2.4f)
        }
        drawPath(
            path = path,
            color = if (isFreehandHl) Color(selectedColorArgb).copy(alpha = 0.45f) else Color(selectedColorArgb),
            style = Stroke(
                width = previewWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    } else if (dragStartNorm != null && dragCurrentNorm != null) {
        val l = min(dragStartNorm.x, dragCurrentNorm.x) * size.width
        val t = min(dragStartNorm.y, dragCurrentNorm.y) * size.height
        val w = ((max(dragStartNorm.x, dragCurrentNorm.x) - min(dragStartNorm.x, dragCurrentNorm.x)) * size.width)
            .coerceAtLeast(10f)
        val h = ((max(dragStartNorm.y, dragCurrentNorm.y) - min(dragStartNorm.y, dragCurrentNorm.y)) * size.height)
            .coerceAtLeast(10f)
        when (selectedTool) {
            AnnotationToolType.RECTANGLE -> {
                drawRect(
                    color = Color(selectedColorArgb),
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    style = Stroke(width = (drawStrokeWidthPt * scaleFactor * 1.1f).coerceAtLeast(2f))
                )
            }
            AnnotationToolType.STRIKETHROUGH -> {
                val midY = t + h * 0.5f
                drawRect(
                    color = Color(selectedColorArgb).copy(alpha = 0.14f),
                    topLeft = Offset(l, t),
                    size = Size(w, h)
                )
                drawLine(
                    color = Color(selectedColorArgb).copy(alpha = 0.95f),
                    start = Offset(l, midY),
                    end = Offset(l + w, midY),
                    strokeWidth = (drawStrokeWidthPt * scaleFactor * 1.2f).coerceAtLeast(2.6f),
                    cap = StrokeCap.Round
                )
            }
            AnnotationToolType.UNDERLINE -> {
                drawLine(
                    color = Color(selectedColorArgb),
                    start = Offset(l, t + h),
                    end = Offset(l + w, t + h),
                    strokeWidth = (drawStrokeWidthPt * scaleFactor * 1.1f).coerceAtLeast(2f),
                    cap = StrokeCap.Round
                )
            }
            else -> {
                drawRect(
                    color = Color(selectedColorArgb).copy(alpha = 0.45f),
                    topLeft = Offset(l, t),
                    size = Size(w, h)
                )
                drawRect(
                    color = Color(selectedColorArgb).copy(alpha = 0.9f),
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    style = Stroke(width = 2f)
                )
            }
        }
    }
}

/**
 * Interactive sticky note & text callout overlay layer placed over the PDF page.
 * Sticky notes display a paper-style folded card with preview text, can be tapped to edit,
 * and can be dragged to reposition when in PAN mode.
 */
@Composable
fun StickyNotesOverlayLayer(
    pageAnnotations: List<PdfAnnotationItem>,
    pageWidthPx: Float,
    pageHeightPx: Float,
    allowDragReposition: Boolean,
    tagPrefix: String,
    onTapAnnotation: (PdfAnnotationItem) -> Unit,
    onMoveStickyNote: (annotationId: String, newLeftNorm: Float, newTopNorm: Float) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        pageAnnotations.filter {
            it.type == AnnotationToolType.NOTE || it.type == AnnotationToolType.FREETEXT
        }.forEach { ann ->
            var dragOffsetX by remember(ann.id, ann.boundsNorm) { mutableFloatStateOf(0f) }
            var dragOffsetY by remember(ann.id, ann.boundsNorm) { mutableFloatStateOf(0f) }

            val baseXPx = ann.boundsNorm.left * pageWidthPx
            val baseYPx = ann.boundsNorm.top * pageHeightPx
            val renderX = (baseXPx + dragOffsetX).roundToInt()
            val renderY = (baseYPx + dragOffsetY).roundToInt()

            val dragModifier = if (allowDragReposition &&
                (ann.type == AnnotationToolType.NOTE || ann.type == AnnotationToolType.FREETEXT)
            ) {
                Modifier.pointerInput(ann.id, pageWidthPx, pageHeightPx) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetX += dragAmount.x
                            dragOffsetY += dragAmount.y
                        },
                        onDragEnd = {
                            if (pageWidthPx > 0f && pageHeightPx > 0f) {
                                val nextLeft = ((baseXPx + dragOffsetX) / pageWidthPx).coerceIn(0.01f, 0.90f)
                                val nextTop = ((baseYPx + dragOffsetY) / pageHeightPx).coerceIn(0.01f, 0.90f)
                                onMoveStickyNote(ann.id, nextLeft, nextTop)
                            }
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        },
                        onDragCancel = {
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                        }
                    )
                }
            } else {
                Modifier
            }

            if (ann.type == AnnotationToolType.NOTE) {
                val paperColor = Color(ann.colorArgb).copy(alpha = 0.96f)
                val borderColor = Color(
                    red = (paperColor.red * 0.68f).coerceIn(0f, 1f),
                    green = (paperColor.green * 0.68f).coerceIn(0f, 1f),
                    blue = (paperColor.blue * 0.68f).coerceIn(0f, 1f),
                    alpha = 1f
                )
                val inkColor = Color(0xFF1F242B)

                Surface(
                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
                    color = paperColor,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(renderX, renderY) }
                        .widthIn(min = 48.dp, max = 148.dp)
                        .minimumInteractiveComponentSize()
                        .then(dragModifier)
                        .clickable { onTapAnnotation(ann) }
                        .testTag("${tagPrefix}_note_pin_${ann.id}")
                ) {
                    Box {
                        // Subtle folded paper corner drawn with Canvas
                        Canvas(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(11.dp)
                        ) {
                            val fold = Path().apply {
                                moveTo(0f, 0f)
                                lineTo(size.width, size.height)
                                lineTo(0f, size.height)
                                close()
                            }
                            drawPath(fold, color = borderColor.copy(alpha = 0.35f))
                        }

                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.StickyNote2,
                                    contentDescription = "Sticky note: ${ann.textContent}",
                                    tint = inkColor.copy(alpha = 0.8f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Note",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = inkColor.copy(alpha = 0.78f),
                                    maxLines = 1
                                )
                            }
                            if (ann.textContent.isNotBlank()) {
                                Text(
                                    text = ann.textContent,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = inkColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                val textBoxSp = ann.strokeWidthPt.coerceIn(10f, 22f).sp
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xF8FFFFFF),
                    shadowElevation = 3.dp,
                    border = BorderStroke(1.25.dp, Color(ann.colorArgb)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(renderX, renderY) }
                        .widthIn(min = 64.dp, max = 210.dp)
                        .minimumInteractiveComponentSize()
                        .then(dragModifier)
                        .clickable { onTapAnnotation(ann) }
                        .testTag("${tagPrefix}_freetext_${ann.id}")
                ) {
                    Text(
                        text = ann.textContent.ifBlank { "Text Box" },
                        fontSize = textBoxSp,
                        lineHeight = (ann.strokeWidthPt.coerceIn(10f, 22f) * 1.25f).sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(ann.colorArgb),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
