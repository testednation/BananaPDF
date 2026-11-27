package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ReflowColumnMode
import com.example.model.ReflowDocumentBook
import com.example.model.ReflowLivePreviewResult
import com.example.model.ReflowReaderPreferences
import com.example.model.ReflowReaderTheme
import com.example.model.ReflowSettings
import com.example.model.ReflowedPageOutput
import com.example.ui.components.ReflowReaderStage
import com.example.ui.theme.StudioMonoFamily
import java.util.Locale
import kotlin.math.roundToInt

private enum class ReflowPrimaryMode {
    EBOOK_READER,
    BITMAP_REFLOW
}

private enum class ReflowStageMode {
    LIVE_PREVIEW,
    FULL_OUTPUT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReflowTab(
    currentPageIndex: Int,
    pageCount: Int,
    settings: ReflowSettings,
    outputs: List<ReflowedPageOutput>,
    progress: Float?,
    livePreview: ReflowLivePreviewResult? = null,
    isUpdatingLivePreview: Boolean = false,
    livePreviewEnabled: Boolean = true,
    hasSettingsChangedSinceRun: Boolean = false,
    reflowBook: ReflowDocumentBook? = null,
    isExtractingBook: Boolean = false,
    bookExtractionProgress: Float? = null,
    readerPrefs: ReflowReaderPreferences = ReflowReaderPreferences(),
    onRequestExtractBook: (forceRefresh: Boolean) -> Unit = {},
    onUpdateReaderPrefs: ((ReflowReaderPreferences) -> ReflowReaderPreferences) -> Unit = {},
    onExportReflowTxt: () -> Unit = {},
    onExportReflowEpub: () -> Unit = {},
    onShareReflowEpub: () -> Unit = {},
    onCopiedReflowTxt: () -> Unit = {},
    buildPlainText: (ReflowDocumentBook) -> String = { "" },
    onToggleLivePreview: (Boolean) -> Unit = {},
    onRequestLivePreview: () -> Unit = {},
    onUpdateSettings: ((ReflowSettings) -> ReflowSettings) -> Unit,
    onRunReflow: () -> Unit,
    onExportReflowedPdf: () -> Unit
) {
    var primaryMode by remember { mutableStateOf(ReflowPrimaryMode.EBOOK_READER) }
    var isFocusReadingMode by remember { mutableStateOf(false) }
    var controlsExpanded by remember { mutableStateOf(true) }
    var compareSplit by remember { mutableStateOf(false) }
    var stageMode by remember { mutableStateOf(ReflowStageMode.LIVE_PREVIEW) }

    LaunchedEffect(primaryMode, currentPageIndex, settings.allPages) {
        if (primaryMode == ReflowPrimaryMode.EBOOK_READER) {
            onRequestExtractBook(false)
        } else if (livePreviewEnabled) {
            onRequestLivePreview()
        }
    }

    LaunchedEffect(currentPageIndex, livePreviewEnabled) {
        if (primaryMode == ReflowPrimaryMode.BITMAP_REFLOW && livePreviewEnabled) {
            onRequestLivePreview()
        }
    }

    // Automatically surface the live preview whenever the user changes an option
    LaunchedEffect(settings) {
        if (livePreviewEnabled) {
            stageMode = ReflowStageMode.LIVE_PREVIEW
        }
    }

    // Automatically show full reflow output right after a full reflow completes
    LaunchedEffect(outputs, hasSettingsChangedSinceRun) {
        if (outputs.isNotEmpty() && !hasSettingsChangedSinceRun) {
            stageMode = ReflowStageMode.FULL_OUTPUT
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Primary Mode Switcher: Reader & EPUB/TXT vs Bitmap Reflow (hidden in distraction-free Focus Mode)
        AnimatedVisibility(visible = !(primaryMode == ReflowPrimaryMode.EBOOK_READER && isFocusReadingMode)) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SegmentedButton(
                        selected = primaryMode == ReflowPrimaryMode.EBOOK_READER,
                        onClick = { primaryMode = ReflowPrimaryMode.EBOOK_READER },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        icon = { Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("reflow_mode_ebook_reader_btn")
                    ) {
                        Text("Reader • TXT/EPUB", maxLines = 1)
                    }
                    SegmentedButton(
                        selected = primaryMode == ReflowPrimaryMode.BITMAP_REFLOW,
                        onClick = {
                            isFocusReadingMode = false
                            primaryMode = ReflowPrimaryMode.BITMAP_REFLOW
                        },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        icon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("reflow_mode_bitmap_btn")
                    ) {
                        Text("Bitmap Reflow", maxLines = 1)
                    }
                }
            }
        }

        if (primaryMode == ReflowPrimaryMode.EBOOK_READER) {
            ReflowReaderStage(
                book = reflowBook,
                isExtracting = isExtractingBook,
                extractionProgress = bookExtractionProgress,
                allPages = settings.allPages,
                currentPageIndex = currentPageIndex,
                pageCount = pageCount,
                readerTheme = settings.readerTheme,
                readerPrefs = readerPrefs,
                isFocusMode = isFocusReadingMode,
                onToggleFocusMode = { isFocusReadingMode = it },
                onToggleAllPages = { all ->
                    onUpdateSettings { it.copy(allPages = all) }
                },
                onUpdateReaderTheme = { theme ->
                    onUpdateSettings { it.copy(readerTheme = theme) }
                },
                onUpdateReaderPrefs = onUpdateReaderPrefs,
                onRefreshBook = { onRequestExtractBook(true) },
                onExportTxt = onExportReflowTxt,
                onExportEpub = onExportReflowEpub,
                onShareEpub = onShareReflowEpub,
                onCopiedText = onCopiedReflowTxt,
                buildPlainText = buildPlainText,
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "k2pdfopt Bitmap Reflow",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "XY-cut column gutter split + real-time preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FilterChip(
                        selected = livePreviewEnabled,
                        onClick = { onToggleLivePreview(!livePreviewEnabled) },
                        label = { Text(if (livePreviewEnabled) "Live" else "Paused") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (livePreviewEnabled) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("toggle_reflow_live_preview_chip")
                    )

                    Spacer(Modifier.width(4.dp))

                    IconButton(
                        onClick = { controlsExpanded = !controlsExpanded },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_reflow_controls")
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Toggle reflow settings")
                    }
                }

                AnimatedVisibility(visible = controlsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Column Detection Mode
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ReflowColumnMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = settings.columnMode == mode,
                                    onClick = { onUpdateSettings { it.copy(columnMode = mode) } },
                                    shape = SegmentedButtonDefaults.itemShape(idx, ReflowColumnMode.entries.size),
                                    modifier = Modifier.testTag("reflow_col_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.label, maxLines = 1)
                                }
                            }
                        }

                        // Scale & Contrast Sliders
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Scale: ${String.format(Locale.US, "%.2fx", settings.zoomScale)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = StudioMonoFamily
                                )
                                Slider(
                                    value = settings.zoomScale,
                                    onValueChange = { v -> onUpdateSettings { it.copy(zoomScale = v) } },
                                    valueRange = 0.9f..2.2f,
                                    modifier = Modifier.testTag("reflow_scale_slider")
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Contrast: ${String.format(Locale.US, "%.2fx", settings.contrastBoost)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = StudioMonoFamily
                                )
                                Slider(
                                    value = settings.contrastBoost,
                                    onValueChange = { v -> onUpdateSettings { it.copy(contrastBoost = v) } },
                                    valueRange = 1.0f..1.8f,
                                    modifier = Modifier.testTag("reflow_contrast_slider")
                                )
                            }
                        }

                        // Line Spacing Slider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Line Gap: ${settings.lineSpacingPx}px",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = StudioMonoFamily,
                                modifier = Modifier.width(108.dp)
                            )
                            Slider(
                                value = settings.lineSpacingPx.toFloat(),
                                onValueChange = { v ->
                                    val px = v.roundToInt().coerceIn(8, 44)
                                    onUpdateSettings {
                                        it.copy(
                                            lineSpacingPx = px,
                                            paragraphGapPx = (px + 12).coerceIn(18, 60)
                                        )
                                    }
                                },
                                valueRange = 8f..44f,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reflow_line_spacing_slider")
                            )
                        }

                        // Reader Themes with live color preview dots
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ReflowReaderTheme.entries) { theme ->
                                FilterChip(
                                    selected = settings.readerTheme == theme,
                                    onClick = { onUpdateSettings { it.copy(readerTheme = theme) } },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(Color(theme.bgArgb))
                                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                        )
                                    },
                                    label = { Text(theme.label) },
                                    modifier = Modifier.testTag("reflow_theme_${theme.name.lowercase()}")
                                )
                            }
                        }

                        // Scope toggle: current page vs all pages
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (settings.allPages) "Reflow all $pageCount pages" else "Reflow Page ${currentPageIndex + 1} only",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Switch(
                                checked = settings.allPages,
                                onCheckedChange = { all -> onUpdateSettings { it.copy(allPages = all) } },
                                modifier = Modifier.testTag("reflow_all_pages_switch")
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRunReflow,
                        enabled = progress == null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("run_reflow_btn")
                    ) {
                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                outputs.isEmpty() -> "Apply Reflow"
                                hasSettingsChangedSinceRun -> "Re-Run with New Options"
                                else -> "Re-Run Reflow"
                            }
                        )
                    }

                    if (outputs.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onExportReflowedPdf,
                            modifier = Modifier.testTag("export_reflow_pdf_btn")
                        ) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export PDF")
                        }
                    }
                }

                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Switch between Live Preview and Full Reflowed Pages when outputs exist
                if (outputs.isNotEmpty()) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = stageMode == ReflowStageMode.LIVE_PREVIEW,
                            onClick = { stageMode = ReflowStageMode.LIVE_PREVIEW },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("reflow_stage_live_btn")
                        ) {
                            Text("Live Preview")
                        }
                        SegmentedButton(
                            selected = stageMode == ReflowStageMode.FULL_OUTPUT,
                            onClick = { stageMode = ReflowStageMode.FULL_OUTPUT },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("reflow_stage_output_btn")
                        ) {
                            Text("Reflowed (${outputs.size} pg)")
                        }
                    }
                }
            }
        }

        // Main Preview / Output Canvas
        if (stageMode == ReflowStageMode.FULL_OUTPUT && outputs.isNotEmpty()) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            ) {
                if (hasSettingsChangedSinceRun) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Options changed since last run — switch to Live Preview or tap Re-Run to update full pages.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                items(outputs, key = { it.outputPageIndex }) { pageOut ->
                    val bmp = remember(pageOut.bitmapPath) {
                        BitmapFactory.decodeFile(pageOut.bitmapPath)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Reflowed Page ${pageOut.outputPageIndex + 1} (from Src p.${pageOut.sourcePageIndex + 1})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${pageOut.detectedColumns} col • ${pageOut.wordChunkCount} blocks",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (bmp != null) {
                            val ratio = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Reflowed page ${pageOut.outputPageIndex + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        } else {
            ReflowLivePreviewStage(
                currentPageIndex = currentPageIndex,
                livePreview = livePreview,
                isUpdating = isUpdatingLivePreview,
                livePreviewEnabled = livePreviewEnabled,
                compareSplit = compareSplit,
                hasSettingsChangedSinceRun = hasSettingsChangedSinceRun && outputs.isNotEmpty(),
                onToggleCompareSplit = { compareSplit = !compareSplit },
                onEnableLivePreview = { onToggleLivePreview(true) }
            )
        }
    }
}

@Composable
private fun ReflowLivePreviewStage(
    currentPageIndex: Int,
    livePreview: ReflowLivePreviewResult?,
    isUpdating: Boolean,
    livePreviewEnabled: Boolean,
    compareSplit: Boolean,
    hasSettingsChangedSinceRun: Boolean,
    onToggleCompareSplit: () -> Unit,
    onEnableLivePreview: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "live_dot_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_dot_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("reflow_live_preview_stage"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live Telemetry & Compare Bar
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(if (livePreviewEnabled) pulseAlpha else 0.35f)
                            .clip(CircleShape)
                            .background(
                                if (livePreviewEnabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                    Column {
                        Text(
                            text = if (livePreviewEnabled) {
                                "LIVE PREVIEW • Page ${currentPageIndex + 1}"
                            } else {
                                "PREVIEW PAUSED • Page ${currentPageIndex + 1}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (livePreview != null) {
                            Text(
                                text = "${livePreview.detectedColumns} col • ~${livePreview.estimatedOutputPages} pg • ${livePreview.wordChunkCount} blocks • ${livePreview.renderMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = StudioMonoFamily,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("reflow_live_preview_stats")
                            )
                        }
                    }
                }

                FilterChip(
                    selected = compareSplit,
                    onClick = onToggleCompareSplit,
                    label = { Text("Compare") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Compare,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("reflow_compare_split_chip")
                )
            }
        }

        if (isUpdating) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .testTag("reflow_live_preview_loading")
            )
        }

        if (hasSettingsChangedSinceRun) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Showing live preview of updated options — tap Re-Run with New Options to build full export.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        val previewBmp = livePreview?.previewBitmap
        val sourceBmp = livePreview?.sourceBitmap

        if (!livePreviewEnabled && previewBmp == null) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Text("Live Preview Paused", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Turn Live Preview back on to watch column splits, scale, contrast, line spacing, and reader themes update in real time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onEnableLivePreview) {
                        Text("Resume Live Preview")
                    }
                }
            }
        } else if (previewBmp == null || previewBmp.isRecycled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Rendering live reflow preview…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (compareSplit && sourceBmp != null && !sourceBmp.isRecycled) {
            // Side-by-Side Original (with detected XY-cut gutter guide) vs Live Reflowed Page
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (livePreview.columnSplitNormX != null) "Original (Gutter Split)" else "Original Page",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val srcRatio = sourceBmp.width.toFloat() / sourceBmp.height.toFloat().coerceAtLeast(1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(srcRatio)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    ) {
                        Image(
                            bitmap = sourceBmp.asImageBitmap(),
                            contentDescription = "Original page ${currentPageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        val splitX = livePreview.columnSplitNormX
                        if (splitX != null) {
                            val guideColor = MaterialTheme.colorScheme.primary
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val xPx = splitX * size.width
                                drawLine(
                                    color = guideColor,
                                    start = Offset(xPx, 0f),
                                    end = Offset(xPx, size.height),
                                    strokeWidth = 3f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Reflowed (Page 1 of ~${livePreview.estimatedOutputPages})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    val prevRatio = previewBmp.width.toFloat() / previewBmp.height.toFloat().coerceAtLeast(1f)
                    Image(
                        bitmap = previewBmp.asImageBitmap(),
                        contentDescription = "Live reflowed preview of page ${currentPageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(prevRatio)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .testTag("reflow_live_preview_image")
                    )
                }
            }
        } else {
            // Full-width Live Reflowed Page Preview
            val prevRatio = previewBmp.width.toFloat() / previewBmp.height.toFloat().coerceAtLeast(1f)
            Image(
                bitmap = previewBmp.asImageBitmap(),
                contentDescription = "Live reflowed preview of page ${currentPageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(prevRatio)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .testTag("reflow_live_preview_image")
            )
        }
    }
}
