package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AnnotationToolType
import com.example.model.ReflowReaderTheme
import com.example.ui.theme.StudioMonoFamily
import java.util.Locale
import kotlin.math.abs

/**
 * Compact real-time Canvas preview swatch placed inside annotation toolbars so users
 * see exact brush thickness, highlighter tint/tip, sticky paper color, or box/underline
 * stroke live as they tweak options.
 */
@Composable
fun AnnotationStyleLivePreview(
    tool: AnnotationToolType,
    colorArgb: Int,
    drawStrokeWidthPt: Float,
    highlightWidthPt: Float,
    modifier: Modifier = Modifier
) {
    val activeColor = Color(colorArgb)
    val paperBg = Color(0xFFFFFDF8)
    val ruleColor = Color(0xFFE6E0D4)
    val inkRule = Color(0xFFB8B2A6)

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = paperBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .size(width = 74.dp, height = 34.dp)
            .testTag("annotation_style_live_preview")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Subtle simulated paper text lines so opacity & weight read naturally
            if (tool != AnnotationToolType.NOTE) {
                val lineYs = listOf(h * 0.34f, h * 0.66f)
                lineYs.forEachIndexed { idx, ly ->
                    drawLine(
                        color = if (tool == AnnotationToolType.HIGHLIGHT || tool == AnnotationToolType.FREEHAND_HIGHLIGHT) {
                            inkRule
                        } else {
                            ruleColor
                        },
                        start = Offset(w * 0.10f, ly),
                        end = Offset(w * (if (idx == 0) 0.88f else 0.72f), ly),
                        strokeWidth = 2.4f,
                        cap = StrokeCap.Round
                    )
                }
            }

            when (tool) {
                AnnotationToolType.INK -> {
                    val path = Path().apply {
                        moveTo(w * 0.12f, h * 0.66f)
                        quadraticTo(w * 0.34f, h * 0.18f, w * 0.52f, h * 0.52f)
                        quadraticTo(w * 0.70f, h * 0.84f, w * 0.88f, h * 0.34f)
                    }
                    val pxWidth = (drawStrokeWidthPt * 1.45f).coerceIn(2.5f, h * 0.42f)
                    drawPath(
                        path = path,
                        color = activeColor.copy(alpha = 0.96f),
                        style = Stroke(width = pxWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                AnnotationToolType.HIGHLIGHT -> {
                    drawRoundRect(
                        color = activeColor.copy(alpha = 0.52f),
                        topLeft = Offset(w * 0.08f, h * 0.22f),
                        size = Size(w * 0.84f, h * 0.54f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }

                AnnotationToolType.FREEHAND_HIGHLIGHT -> {
                    val path = Path().apply {
                        moveTo(w * 0.12f, h * 0.56f)
                        quadraticTo(w * 0.48f, h * 0.36f, w * 0.88f, h * 0.52f)
                    }
                    val pxWidth = (highlightWidthPt * 0.62f).coerceIn(6f, h * 0.68f)
                    drawPath(
                        path = path,
                        color = activeColor.copy(alpha = 0.46f),
                        style = Stroke(width = pxWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                AnnotationToolType.NOTE -> {
                    val cardL = w * 0.16f
                    val cardT = h * 0.12f
                    val cardW = w * 0.68f
                    val cardH = h * 0.76f
                    val fold = cardH * 0.32f
                    val bodyPath = Path().apply {
                        moveTo(cardL, cardT)
                        lineTo(cardL + cardW - fold, cardT)
                        lineTo(cardL + cardW, cardT + fold)
                        lineTo(cardL + cardW, cardT + cardH)
                        lineTo(cardL, cardT + cardH)
                        close()
                    }
                    drawPath(bodyPath, color = activeColor.copy(alpha = 1f))
                    drawPath(bodyPath, color = Color(0x44000000), style = Stroke(width = 1.5f))
                    val foldPath = Path().apply {
                        moveTo(cardL + cardW - fold, cardT)
                        lineTo(cardL + cardW - fold, cardT + fold)
                        lineTo(cardL + cardW, cardT + fold)
                        close()
                    }
                    drawPath(foldPath, color = Color(0x28000000))
                    drawLine(
                        color = Color(0x661C1B18),
                        start = Offset(cardL + 6f, cardT + cardH * 0.46f),
                        end = Offset(cardL + cardW - 10f, cardT + cardH * 0.46f),
                        strokeWidth = 2f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0x551C1B18),
                        start = Offset(cardL + 6f, cardT + cardH * 0.70f),
                        end = Offset(cardL + cardW * 0.65f, cardT + cardH * 0.70f),
                        strokeWidth = 2f,
                        cap = StrokeCap.Round
                    )
                }

                AnnotationToolType.FREETEXT -> {
                    drawRoundRect(
                        color = activeColor.copy(alpha = 0.12f),
                        topLeft = Offset(w * 0.12f, h * 0.18f),
                        size = Size(w * 0.76f, h * 0.64f),
                        cornerRadius = CornerRadius(5f, 5f)
                    )
                    drawRoundRect(
                        color = activeColor.copy(alpha = 0.85f),
                        topLeft = Offset(w * 0.12f, h * 0.18f),
                        size = Size(w * 0.76f, h * 0.64f),
                        cornerRadius = CornerRadius(5f, 5f),
                        style = Stroke(width = 1.8f)
                    )
                    drawLine(
                        color = activeColor,
                        start = Offset(w * 0.24f, h * 0.50f),
                        end = Offset(w * 0.74f, h * 0.50f),
                        strokeWidth = 2.6f,
                        cap = StrokeCap.Round
                    )
                }

                AnnotationToolType.RECTANGLE -> {
                    val pxWidth = (drawStrokeWidthPt * 0.9f).coerceIn(2f, 7f)
                    drawRect(
                        color = activeColor.copy(alpha = 0.92f),
                        topLeft = Offset(w * 0.18f, h * 0.22f),
                        size = Size(w * 0.64f, h * 0.56f),
                        style = Stroke(width = pxWidth)
                    )
                }

                AnnotationToolType.STRIKETHROUGH -> {
                    val pxWidth = (drawStrokeWidthPt * 0.95f).coerceIn(2.2f, 7f)
                    drawLine(
                        color = activeColor.copy(alpha = 0.95f),
                        start = Offset(w * 0.10f, h * 0.50f),
                        end = Offset(w * 0.90f, h * 0.50f),
                        strokeWidth = pxWidth,
                        cap = StrokeCap.Round
                    )
                }

                AnnotationToolType.UNDERLINE -> {
                    val pxWidth = (drawStrokeWidthPt * 0.95f).coerceIn(2f, 7f)
                    drawLine(
                        color = activeColor.copy(alpha = 0.95f),
                        start = Offset(w * 0.12f, h * 0.74f),
                        end = Offset(w * 0.88f, h * 0.74f),
                        strokeWidth = pxWidth,
                        cap = StrokeCap.Round
                    )
                }

                AnnotationToolType.PAN -> Unit
            }
        }
    }
}

/**
 * Live WYSIWYG sticky note (or text callout) preview card shown inside the note editor
 * dialog so users see exact paper tint, fold corner, and typography as they type.
 */
@Composable
fun StickyNoteLivePreviewCard(
    text: String,
    colorArgb: Int,
    isStickyNote: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedBg by animateColorAsState(
        targetValue = if (isStickyNote) Color(colorArgb).copy(alpha = 1f) else Color(0xFFFFFDF8),
        label = "sticky_preview_color"
    )
    val previewCopy = text.trim().ifEmpty {
        if (isStickyNote) "Your sticky note appears on the PDF like this…" else "Text callout preview…"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Visibility,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Live Page Preview",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                .padding(12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (isStickyNote) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .shadow(4.dp, RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                        .testTag("sticky_note_live_preview")
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val fold = 14.dp.toPx().coerceAtMost(size.minDimension * 0.35f)
                        val bodyPath = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width - fold, 0f)
                            lineTo(size.width, fold)
                            lineTo(size.width, size.height)
                            lineTo(0f, size.height)
                            close()
                        }
                        drawPath(bodyPath, color = animatedBg)
                        drawPath(bodyPath, color = Color(0x33000000), style = Stroke(width = 1.dp.toPx()))
                        val foldPath = Path().apply {
                            moveTo(size.width - fold, 0f)
                            lineTo(size.width - fold, fold)
                            lineTo(size.width, fold)
                            close()
                        }
                        drawPath(foldPath, color = Color(0x22000000))
                    }
                    Text(
                        text = previewCopy,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (text.isBlank()) Color(0x881C1B18) else Color(0xFF1C1B18),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 10.dp, end = 18.dp, top = 8.dp, bottom = 8.dp)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = animatedBg,
                    border = BorderStroke(1.2.dp, Color(colorArgb).copy(alpha = 0.85f)),
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .testTag("freetext_live_preview")
                ) {
                    Text(
                        text = previewCopy,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (text.isBlank()) {
                            Color(colorArgb).copy(alpha = 0.55f)
                        } else {
                            Color(colorArgb).copy(alpha = 0.96f)
                        },
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

/**
 * Builds a Compose GPU ColorFilter for instant live preview of Reader Theme + Contrast
 * directly on the PDF viewer canvas without re-rendering PDFBox bitmaps.
 */
fun buildReaderColorFilter(theme: ReflowReaderTheme, contrast: Float): ColorFilter? {
    val c = contrast.coerceIn(0.8f, 1.85f)
    if (theme == ReflowReaderTheme.PAPER && abs(c - 1.0f) < 0.02f) {
        return null
    }
    val translate = (-0.5f * c + 0.5f) * 255f
    val matrixValues = when (theme) {
        ReflowReaderTheme.NIGHT -> floatArrayOf(
            -c, 0f, 0f, 0f, 255f - translate,
            0f, -c, 0f, 0f, 255f - translate,
            0f, 0f, -c, 0f, 255f - translate,
            0f, 0f, 0f, 1f, 0f
        )
        ReflowReaderTheme.SEPIA -> floatArrayOf(
            c * 0.96f, 0f, 0f, 0f, translate * 0.96f,
            0f, c * 0.91f, 0f, 0f, translate * 0.91f,
            0f, 0f, c * 0.82f, 0f, translate * 0.82f,
            0f, 0f, 0f, 1f, 0f
        )
        ReflowReaderTheme.EINK -> {
            val boosted = (c * 1.18f).coerceAtMost(2.1f)
            val bTrans = (-0.5f * boosted + 0.5f) * 255f
            floatArrayOf(
                0.299f * boosted, 0.587f * boosted, 0.114f * boosted, 0f, bTrans,
                0.299f * boosted, 0.587f * boosted, 0.114f * boosted, 0f, bTrans,
                0.299f * boosted, 0.587f * boosted, 0.114f * boosted, 0f, bTrans,
                0f, 0f, 0f, 1f, 0f
            )
        }
        ReflowReaderTheme.PAPER -> floatArrayOf(
            c, 0f, 0f, 0f, translate,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    }
    return ColorFilter.colorMatrix(ColorMatrix(matrixValues))
}

/**
 * Collapsible live reader display options strip for PdfBoxViewer: lets the user switch
 * paper theme and contrast with immediate live preview on the PDF page below.
 */
@Composable
fun ReaderDisplayOptionsBar(
    visible: Boolean,
    theme: ReflowReaderTheme,
    contrast: Float,
    onSelectTheme: (ReflowReaderTheme) -> Unit,
    onContrastChange: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reader_display_options_bar")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "LIVE PREVIEW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "Reading Display",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    if (theme != ReflowReaderTheme.PAPER || abs(contrast - 1.0f) > 0.02f) {
                        TextButton(
                            onClick = onReset,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("reader_display_reset_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(ReflowReaderTheme.entries) { _, item ->
                        FilterChip(
                            selected = theme == item,
                            onClick = { onSelectTheme(item) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(item.bgArgb))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                            },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag("viewer_theme_${item.name.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Contrast ${String.format(Locale.US, "%.2fx", contrast)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = StudioMonoFamily,
                        modifier = Modifier.width(106.dp)
                    )
                    Slider(
                        value = contrast,
                        onValueChange = onContrastChange,
                        valueRange = 0.85f..1.75f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("viewer_contrast_slider")
                    )
                }
            }
        }
    }
}

/**
 * Live output-order page strip shown inside ExtractPagesDialog so users visually verify
 * which pages (and in what order) will appear in the extracted PDF as they edit ranges or tap chips.
 */
@Composable
fun ExtractPagesLivePreviewStrip(
    selectedIndices: List<Int>,
    thumbnails: Map<Int, Bitmap> = emptyMap(),
    loadThumbnail: (suspend (Int) -> Bitmap?)? = null,
    modifier: Modifier = Modifier
) {
    val dynamicThumbs = remember { mutableStateMapOf<Int, Bitmap>() }

    LaunchedEffect(selectedIndices, loadThumbnail) {
        if (loadThumbnail == null) return@LaunchedEffect
        selectedIndices.take(12).forEach { pageIdx ->
            if (!thumbnails.containsKey(pageIdx) && !dynamicThumbs.containsKey(pageIdx)) {
                runCatching { loadThumbnail(pageIdx) }
                    .getOrNull()
                    ?.let { bmp -> dynamicThumbs[pageIdx] = bmp }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("extract_live_preview_strip")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Output Preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (selectedIndices.isEmpty()) {
                        "No pages selected"
                    } else {
                        "${selectedIndices.size} output page${if (selectedIndices.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = StudioMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (selectedIndices.isEmpty()) {
                Text(
                    text = "Select pages below to preview the extracted PDF order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(selectedIndices.take(16)) { outputOrder, srcPageIdx ->
                        val bmp = thumbnails[srcPageIdx] ?: dynamicThumbs[srcPageIdx]
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(46.dp)
                                    .aspectRatio(0.75f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                        RoundedCornerShape(6.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (bmp != null && !bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Extracted page ${outputOrder + 1} from source page ${srcPageIdx + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = "p.${srcPageIdx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = "#${outputOrder + 1} (p.${srcPageIdx + 1})",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = StudioMonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    if (selectedIndices.size > 16) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "+${selectedIndices.size - 16} more",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
