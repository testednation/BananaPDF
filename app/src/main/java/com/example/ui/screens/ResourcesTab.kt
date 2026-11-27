package com.example.ui.screens

import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ExtractedAttachmentResource
import com.example.model.ExtractedFontResource
import com.example.model.ExtractedImageResource
import com.example.model.ResourceExtractionSummary
import com.example.ui.theme.StudioMonoFamily
import com.example.viewmodel.ResourceUiState
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResourcesTab(
    resourcesState: ResourceUiState<ResourceExtractionSummary>,
    onExportFont: (ExtractedFontResource) -> Unit,
    onExportImage: (ExtractedImageResource) -> Unit,
    onExportAttachment: (ExtractedAttachmentResource) -> Unit = {},
    onShareFile: (String, String) -> Unit,
    onRescanResources: () -> Unit = {},
    onRepeatImageInNUp: (String) -> Unit = {}
) {
    when (resourcesState) {
        ResourceUiState.Idle, ResourceUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(10.dp))
                    Text("Scanning embedded images, fonts & attachments...", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is ResourceUiState.Error -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Resource Manager Error: ${resourcesState.message}", color = MaterialTheme.colorScheme.secondary)
                    OutlinedButton(onClick = onRescanResources) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Scan")
                    }
                }
            }
        }
        is ResourceUiState.Ready -> {
            val summary = resourcesState.data
            // 0 = Images, 1 = Fonts, 2 = Attachments, 3 = Info
            var section by remember { mutableIntStateOf(0) }
            val totalExtractedBytes = remember(summary) {
                summary.images.sumOf { it.byteSize } +
                    summary.fonts.sumOf { it.byteSize } +
                    summary.attachments.sumOf { it.byteSize }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Resource Manager",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${summary.images.size} images • ${summary.fonts.size} fonts • ${summary.attachments.size} attachments (${formatBytes(totalExtractedBytes)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onRescanResources,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("resource_manager_rescan_btn")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Rescan PDF resources")
                            }
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = section == 0,
                                onClick = { section = 0 },
                                shape = SegmentedButtonDefaults.itemShape(0, 4),
                                icon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("resources_images_tab")
                            ) {
                                Text("Img (${summary.images.size})", maxLines = 1)
                            }
                            SegmentedButton(
                                selected = section == 1,
                                onClick = { section = 1 },
                                shape = SegmentedButtonDefaults.itemShape(1, 4),
                                icon = { Icon(Icons.Outlined.FontDownload, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("resources_fonts_tab")
                            ) {
                                Text("Font (${summary.fonts.size})", maxLines = 1)
                            }
                            SegmentedButton(
                                selected = section == 2,
                                onClick = { section = 2 },
                                shape = SegmentedButtonDefaults.itemShape(2, 4),
                                icon = { Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("resources_attachments_tab")
                            ) {
                                Text("Files (${summary.attachments.size})", maxLines = 1)
                            }
                            SegmentedButton(
                                selected = section == 3,
                                onClick = { section = 3 },
                                shape = SegmentedButtonDefaults.itemShape(3, 4),
                                icon = { Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("resources_info_tab")
                            ) {
                                Text("Info", maxLines = 1)
                            }
                        }
                    }
                }

                when (section) {
                    0 -> ImagesResourceList(
                        images = summary.images,
                        onExportImage = onExportImage,
                        onShareImage = { path -> onShareFile(path, "image/*") },
                        onRepeatImageInNUp = onRepeatImageInNUp
                    )
                    1 -> FontsResourceList(
                        fonts = summary.fonts,
                        onExportFont = onExportFont,
                        onShareFont = { path -> onShareFile(path, "font/*") }
                    )
                    2 -> AttachmentsResourceList(
                        attachments = summary.attachments,
                        onExportAttachment = onExportAttachment,
                        onShareAttachment = { path, mime -> onShareFile(path, mime) }
                    )
                    3 -> DocumentMetadataView(summary = summary)
                }
            }
        }
    }
}

@Composable
private fun FontsResourceList(
    fonts: List<ExtractedFontResource>,
    onExportFont: (ExtractedFontResource) -> Unit,
    onShareFont: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (fonts.isEmpty()) {
            item {
                EmptyResourceNotice(
                    icon = Icons.Outlined.FontDownload,
                    title = "No Embedded Fonts Found",
                    subtitle = "No font dictionaries were found in this PDF's page resources."
                )
            }
        } else {
            items(fonts, key = { it.id }) { font ->
                FontResourceCard(
                    font = font,
                    onExport = { onExportFont(font) },
                    onShare = { font.cachedFilePath?.let(onShareFont) }
                )
            }
        }
    }
}

@Composable
private fun FontResourceCard(
    font: ExtractedFontResource,
    onExport: () -> Unit,
    onShare: () -> Unit
) {
    val loadedComposeFamily = remember(font.cachedFilePath, font.isPreviewableTypeface) {
        if (font.isPreviewableTypeface && font.cachedFilePath != null) {
            runCatching {
                FontFamily(Typeface.createFromFile(File(font.cachedFilePath)))
            }.getOrNull()
        } else null
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = font.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${font.subtype} • ${font.encoding} • Pages ${font.pagesUsed.joinToString(",")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (font.isEmbedded) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (font.isEmbedded) "${font.streamFormat} • ${formatBytes(font.byteSize)}" else "Unembedded",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (font.isEmbedded) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (loadedComposeFamily != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "LIVE GLYPH SPECIMEN",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Aa Bb Cc 0123456789 — Sphinx of black quartz, judge my vow.",
                            fontFamily = loadedComposeFamily,
                            fontSize = 17.sp,
                            lineHeight = 23.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (font.cachedFilePath != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share extracted font ${font.name}")
                    }
                    Spacer(Modifier.width(6.dp))
                    FilledTonalButton(
                        onClick = onExport,
                        modifier = Modifier.testTag("export_font_${font.name}")
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download .${font.streamFormat.lowercase()}")
                    }
                }
            }
        }
    }
}

@Composable
private fun ImagesResourceList(
    images: List<ExtractedImageResource>,
    onExportImage: (ExtractedImageResource) -> Unit,
    onShareImage: (String) -> Unit,
    onRepeatImageInNUp: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (images.isEmpty()) {
            item {
                EmptyResourceNotice(
                    icon = Icons.Outlined.Image,
                    title = "No Embedded Images Found",
                    subtitle = "This PDF does not contain embedded raster image XObjects."
                )
            }
        } else {
            items(images, key = { it.id }) { img ->
                val bmp = remember(img.cachedFilePath) {
                    img.cachedFilePath?.let { BitmapFactory.decodeFile(it) }
                }
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Extracted image ${img.name}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Outlined.Image, contentDescription = null)
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(img.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${img.widthPx} × ${img.heightPx} px • ${img.colorSpace}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${img.filter} • ${formatBytes(img.byteSize)} • Pages ${img.pagesUsed.joinToString(",")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (img.cachedFilePath != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onRepeatImageInNUp(img.cachedFilePath) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        Icons.Outlined.GridOn,
                                        contentDescription = "Repeat ${img.name} across page"
                                    )
                                }
                                IconButton(
                                    onClick = { onShareImage(img.cachedFilePath) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = "Share image ${img.name}")
                                }
                                Spacer(Modifier.width(6.dp))
                                FilledTonalButton(
                                    onClick = { onExportImage(img) },
                                    modifier = Modifier.testTag("export_img_${img.name}")
                                ) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentsResourceList(
    attachments: List<ExtractedAttachmentResource>,
    onExportAttachment: (ExtractedAttachmentResource) -> Unit,
    onShareAttachment: (String, String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (attachments.isEmpty()) {
            item {
                EmptyResourceNotice(
                    icon = Icons.Outlined.AttachFile,
                    title = "No Embedded Attachments Found",
                    subtitle = "No PDF /EmbeddedFiles entries or page file-attachment annotations were detected in this document."
                )
            }
        } else {
            items(attachments, key = { it.id }) { att ->
                val textPreview = remember(att.cachedFilePath, att.mimeType) {
                    if (att.cachedFilePath != null &&
                        (att.mimeType.startsWith("text/") || att.mimeType.contains("json") || att.mimeType.contains("xml"))
                    ) {
                        runCatching {
                            File(att.cachedFilePath).readText(Charsets.UTF_8).take(260).trim()
                        }.getOrNull()
                    } else null
                }

                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                        .testTag("attachment_card_${att.id}")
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
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AttachFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(8.dp).size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = att.fileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${att.source} • ${att.mimeType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = formatBytes(att.byteSize),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (att.description.isNotBlank()) {
                            Text(
                                text = att.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!textPreview.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = textPreview,
                                    fontFamily = StudioMonoFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (att.cachedFilePath != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onShareAttachment(att.cachedFilePath, att.mimeType) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = "Share attachment ${att.fileName}")
                                }
                                Spacer(Modifier.width(6.dp))
                                FilledTonalButton(
                                    onClick = { onExportAttachment(att) },
                                    modifier = Modifier.testTag("export_attachment_${att.fileName}")
                                ) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyResourceNotice(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DocumentMetadataView(summary: ResourceExtractionSummary) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        val entries = listOf(
            "Document Title" to summary.pdfTitle,
            "Author" to summary.pdfAuthor,
            "Producer" to summary.pdfProducer,
            "PDF Specification" to summary.pdfVersion,
            "Embedded Images" to "${summary.images.size}",
            "Unique Fonts" to "${summary.fonts.size}",
            "Embedded Attachments" to "${summary.attachments.size}",
            "Saved Highlight Coordinates" to "${summary.highlightMetadata.size}"
        )
        items(entries) { (label, value) ->
            Card(
                shape = MaterialTheme.shapes.small,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (summary.highlightMetadata.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Embedded Highlight Coordinates (PDF Metadata)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(summary.highlightMetadata, key = { it.id }) { rec ->
                Card(
                    shape = MaterialTheme.shapes.small,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${if (rec.mode == "freehand") "Freehand" else "Block"} Highlight • Page ${rec.pageIndex + 1}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.0f%%,%.0f%% → %.0f%%,%.0f%%",
                                    rec.boundsNorm.left * 100f,
                                    rec.boundsNorm.top * 100f,
                                    rec.boundsNorm.right * 100f,
                                    rec.boundsNorm.bottom * 100f
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (rec.pdfRectPt.size >= 4) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "PDF pt: [%.1f, %.1f, %.1f, %.1f]",
                                    rec.pdfRectPt[0], rec.pdfRectPt[1], rec.pdfRectPt[2], rec.pdfRectPt[3]
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val preview = rec.note.ifBlank { rec.extractedText }
                        if (preview.isNotBlank()) {
                            Text(
                                text = preview,
                                style = MaterialTheme.typography.bodySmall,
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

private fun formatBytes(bytes: Int): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024f
    return if (kb >= 1024f) String.format(Locale.US, "%.1f MB", kb / 1024f)
    else "${kb.toInt().coerceAtLeast(1)} KB"
}
