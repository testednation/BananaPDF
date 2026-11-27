package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.PublishedWithChanges
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.engine.PdfCompressionEngine
import com.example.model.PdfCompressionAnalysis
import com.example.model.PdfCompressionOptions
import com.example.model.PdfCompressionPreset
import com.example.model.PdfCompressionResult
import com.example.model.WorkspaceDocument
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfCompressSheet(
    document: WorkspaceDocument,
    analysis: PdfCompressionAnalysis?,
    isAnalyzing: Boolean,
    isCompressing: Boolean,
    progress: Float,
    progressStep: String,
    result: PdfCompressionResult?,
    onRunCompress: (PdfCompressionOptions) -> Unit,
    onShareCompressed: (PdfCompressionResult) -> Unit,
    onSaveCopyToLibrary: () -> Unit,
    onReplaceOriginal: () -> Unit,
    onSaveToDevice: (PdfCompressionResult) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var options by remember(document.id) {
        mutableStateOf(PdfCompressionOptions.forPreset(PdfCompressionPreset.BALANCED))
    }
    var showAdvanced by remember(document.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = { if (!isCompressing) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Compress,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Compress PDF",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = document.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = !isCompressing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_compress_sheet_btn")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close compression utility")
                }
            }

            // Document Audit Card
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Current File Audit",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = PdfCompressionEngine.formatByteSize(
                                    analysis?.originalSizeBytes ?: document.fileSizeBytes
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (isAnalyzing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Inspecting embedded images, metadata streams, and page objects...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (analysis != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AuditStatPill(
                                icon = Icons.Outlined.Image,
                                label = "${analysis.totalImageCount} image${if (analysis.totalImageCount == 1) "" else "s"}",
                                detail = if (analysis.totalImageBytes > 0L) {
                                    "${PdfCompressionEngine.formatByteSize(analysis.totalImageBytes)} (${analysis.largeImageCount} large)"
                                } else {
                                    "No heavy images"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AuditStatPill(
                                icon = Icons.Outlined.Info,
                                label = "${analysis.metadataItemCount} metadata",
                                detail = buildMetadataDetail(analysis),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Preset Selection
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Compression Level",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        PdfCompressionPreset.LIGHT,
                        PdfCompressionPreset.BALANCED,
                        PdfCompressionPreset.MAXIMUM
                    ).forEach { preset ->
                        val selected = options.preset == preset
                        PresetOptionCard(
                            preset = preset,
                            selected = selected,
                            enabled = !isCompressing,
                            onClick = {
                                options = PdfCompressionOptions.forPreset(preset)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("compress_preset_${preset.name.lowercase()}")
                        )
                    }
                }
            }

            // Fine-tune Sliders & Metadata Toggles
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showAdvanced = !showAdvanced }
                            .minimumInteractiveComponentSize()
                            .padding(vertical = 2.dp)
                            .testTag("compress_toggle_advanced_btn"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Image & Metadata Controls",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${options.maxImageDimensionPx} px max • ${options.jpegQuality}% JPEG • ${countEnabledCleanups(options)} cleanups",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = if (showAdvanced) "Hide" else "Customize",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    AnimatedVisibility(
                        visible = showAdvanced,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Max image dimension slider
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Max Image Dimension",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${options.maxImageDimensionPx} px",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = options.maxImageDimensionPx.toFloat(),
                                    onValueChange = { value ->
                                        val snapped = ((value / 160f).roundToInt() * 160).coerceIn(640, 2400)
                                        options = options.copy(
                                            preset = PdfCompressionPreset.CUSTOM,
                                            maxImageDimensionPx = snapped
                                        )
                                    },
                                    valueRange = 640f..2400f,
                                    steps = 10,
                                    enabled = !isCompressing,
                                    modifier = Modifier.testTag("compress_max_dim_slider")
                                )
                            }

                            // JPEG quality slider
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "JPEG Recompression Quality",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${options.jpegQuality}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = options.jpegQuality.toFloat(),
                                    onValueChange = { value ->
                                        options = options.copy(
                                            preset = PdfCompressionPreset.CUSTOM,
                                            jpegQuality = value.roundToInt().coerceIn(40, 95)
                                        )
                                    },
                                    valueRange = 40f..95f,
                                    enabled = !isCompressing,
                                    modifier = Modifier.testTag("compress_jpeg_quality_slider")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            CleanupSwitchRow(
                                title = "Strip XMP & Page Metadata",
                                subtitle = "Removes XML metadata packets from catalog, pages & images",
                                checked = options.stripXmpMetadata,
                                enabled = !isCompressing,
                                onCheckedChange = {
                                    options = options.copy(
                                        preset = PdfCompressionPreset.CUSTOM,
                                        stripXmpMetadata = it
                                    )
                                },
                                testTag = "compress_switch_xmp"
                            )

                            CleanupSwitchRow(
                                title = "Strip Redundant Document Info",
                                subtitle = "Clears Author, Producer, Creator, Keywords & timestamps",
                                checked = options.stripDocumentInfo,
                                enabled = !isCompressing,
                                onCheckedChange = {
                                    options = options.copy(
                                        preset = PdfCompressionPreset.CUSTOM,
                                        stripDocumentInfo = it
                                    )
                                },
                                testTag = "compress_switch_doc_info"
                            )

                            CleanupSwitchRow(
                                title = "Strip Thumbnails & App Private Data",
                                subtitle = "Removes embedded page /Thumb previews & /PieceInfo blobs",
                                checked = options.stripThumbnailsAndPieceInfo,
                                enabled = !isCompressing,
                                onCheckedChange = {
                                    options = options.copy(
                                        preset = PdfCompressionPreset.CUSTOM,
                                        stripThumbnailsAndPieceInfo = it
                                    )
                                },
                                testTag = "compress_switch_pieceinfo"
                            )

                            CleanupSwitchRow(
                                title = "Flate-Compress Content Streams",
                                subtitle = "Applies lossless zlib compression to raw vector streams",
                                checked = options.recompressContentStreams,
                                enabled = !isCompressing,
                                onCheckedChange = {
                                    options = options.copy(
                                        preset = PdfCompressionPreset.CUSTOM,
                                        recompressContentStreams = it
                                    )
                                },
                                testTag = "compress_switch_flate"
                            )

                            CleanupSwitchRow(
                                title = "Convert Images to Grayscale",
                                subtitle = "Maximum savings for scanned documents & receipts",
                                checked = options.convertImagesToGrayscale,
                                enabled = !isCompressing,
                                onCheckedChange = {
                                    options = options.copy(
                                        preset = PdfCompressionPreset.CUSTOM,
                                        convertImagesToGrayscale = it
                                    )
                                },
                                testTag = "compress_switch_grayscale"
                            )
                        }
                    }
                }
            }

            // Progress or Run CTA
            if (isCompressing) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = progressStep.ifBlank { "Compressing PDF..." },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${(progress * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }
            } else {
                Button(
                    onClick = { onRunCompress(options) },
                    enabled = !isAnalyzing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("run_compress_pdf_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (result == null) "Compress PDF" else "Re-run Compression")
                }
            }

            // Compression Result & Sharing Actions
            AnimatedVisibility(
                visible = result != null && !isCompressing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                result?.let { res ->
                    CompressionResultCard(
                        result = res,
                        onShare = { onShareCompressed(res) },
                        onSaveCopy = onSaveCopyToLibrary,
                        onReplaceOriginal = onReplaceOriginal,
                        onSaveToDevice = { onSaveToDevice(res) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AuditStatPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    detail: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PresetOptionCard(
    preset: PdfCompressionPreset,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val shortMeta = when (preset) {
        PdfCompressionPreset.LIGHT -> "2048px • 85%"
        PdfCompressionPreset.BALANCED -> "1440px • 72%"
        PdfCompressionPreset.MAXIMUM -> "960px • 55%"
        PdfCompressionPreset.CUSTOM -> "Custom"
    }

    Card(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = preset.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1
            )
            Text(
                text = shortMeta,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CleanupSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun CompressionResultCard(
    result: PdfCompressionResult,
    onShare: () -> Unit,
    onSaveCopy: () -> Unit,
    onReplaceOriginal: () -> Unit,
    onSaveToDevice: () -> Unit
) {
    val ratioRemaining = (result.compressedSizeBytes.toFloat() / result.originalSizeBytes.coerceAtLeast(1L).toFloat())
        .coerceIn(0.04f, 1f)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("compress_result_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (result.wasAlreadyOptimal) "Already Compact" else "Ready to Share",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiary
                ) {
                    val badgeText = if (result.wasAlreadyOptimal) {
                        "0% change"
                    } else {
                        String.format(Locale.US, "-%.1f%%", result.reductionPercent)
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Before -> After Size Comparison
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Original",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = PdfCompressionEngine.formatByteSize(result.originalSizeBytes),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Compressed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        text = PdfCompressionEngine.formatByteSize(result.compressedSizeBytes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Footprint visual bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratioRemaining)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.tertiary)
                )
            }

            // Breakdown summary
            val breakdownParts = buildList {
                if (result.savedBytes > 0L) {
                    add("Saved ${PdfCompressionEngine.formatByteSize(result.savedBytes)}")
                }
                if (result.imagesResized > 0) {
                    add("${result.imagesResized} image${if (result.imagesResized == 1) "" else "s"} resized")
                }
                if (result.imagesRecompressed > 0) {
                    add("${result.imagesRecompressed} recompressed")
                }
                if (result.metadataEntriesRemoved > 0) {
                    add("${result.metadataEntriesRemoved} metadata stripped")
                }
                if (result.streamsFlateCompressed > 0) {
                    add("${result.streamsFlateCompressed} stream${if (result.streamsFlateCompressed == 1) "" else "s"} deflated")
                }
            }
            if (breakdownParts.isNotEmpty()) {
                Text(
                    text = breakdownParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Share & Save Actions
            Button(
                onClick = onShare,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("share_compressed_pdf_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Share Compressed PDF")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onSaveCopy,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("save_compressed_copy_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LibraryAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Save Copy", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = onReplaceOriginal,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("replace_with_compressed_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PublishedWithChanges,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Replace", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            OutlinedButton(
                onClick = onSaveToDevice,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("export_compressed_device_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.FileDownload,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Save Compressed PDF to Device")
            }
        }
    }
}

private fun buildMetadataDetail(analysis: PdfCompressionAnalysis): String {
    val tags = buildList {
        if (analysis.hasXmpMetadata) add("XMP")
        if (analysis.hasDocumentInfo) add("Info")
        if (analysis.hasPageThumbnails) add("Thumbs")
        if (analysis.hasPieceInfo) add("AppData")
    }
    return if (tags.isEmpty()) {
        "Minimal metadata"
    } else {
        "${tags.joinToString(", ")} (${PdfCompressionEngine.formatByteSize(analysis.metadataBytes)})"
    }
}

private fun countEnabledCleanups(options: PdfCompressionOptions): Int {
    var count = 0
    if (options.stripXmpMetadata) count++
    if (options.stripDocumentInfo) count++
    if (options.stripThumbnailsAndPieceInfo) count++
    if (options.recompressContentStreams) count++
    if (options.convertImagesToGrayscale) count++
    return count
}
