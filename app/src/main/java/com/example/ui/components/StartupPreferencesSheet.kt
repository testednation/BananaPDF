package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppStartupDestination
import com.example.model.AppStartupPreferences
import com.example.model.WorkspaceDocument

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartupPreferencesSheet(
    currentPrefs: AppStartupPreferences,
    documents: List<WorkspaceDocument>,
    favoriteDocIds: Set<String>,
    onSave: (AppStartupPreferences) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedDest by remember(currentPrefs) { mutableStateOf(currentPrefs.destination) }
    var selectedDocId by remember(currentPrefs) { mutableStateOf(currentPrefs.targetDocumentId) }
    var startPageNum by remember(currentPrefs) { mutableIntStateOf(currentPrefs.startPdfPageNumber) }

    val selectedDocMaxPages = remember(selectedDocId, documents) {
        val doc = documents.firstOrNull { it.id == selectedDocId }
        (doc?.pageCount ?: 99).coerceAtLeast(1)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Startup Page & Launch Options",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "Choose which screen Banana PDF opens to on launch, and optionally which document and PDF page to open.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "OPEN APP TO",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                AppStartupDestination.entries.forEach { dest ->
                    val selected = selectedDest == dest
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedDest = dest }
                            .testTag("startup_dest_${dest.key}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = destinationIcon(dest),
                                contentDescription = null,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dest.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                Text(
                                    text = dest.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (selectedDest.requiresDocument && documents.isNotEmpty()) {
                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "WHICH PDF TO OPEN",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedDocId == null,
                            onClick = { selectedDocId = null },
                            label = { Text("Last Opened PDF") },
                            modifier = Modifier.testTag("startup_doc_last_opened")
                        )
                        documents.sortedByDescending { favoriteDocIds.contains(it.id) }.forEach { doc ->
                            val isFav = favoriteDocIds.contains(doc.id)
                            FilterChip(
                                selected = selectedDocId == doc.id,
                                onClick = { selectedDocId = doc.id },
                                leadingIcon = if (isFav) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Star,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = doc.displayName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("startup_doc_${doc.id}")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "STARTING PDF PAGE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = startPageNum == 0,
                            onClick = { startPageNum = 0 },
                            label = { Text("Resume Last") },
                            modifier = Modifier.testTag("startup_page_resume")
                        )
                        FilterChip(
                            selected = startPageNum == 1,
                            onClick = { startPageNum = 1 },
                            label = { Text("Page 1") },
                            modifier = Modifier.testTag("startup_page_first")
                        )
                        FilterChip(
                            selected = startPageNum > 1,
                            onClick = { if (startPageNum <= 1) startPageNum = 2.coerceAtMost(selectedDocMaxPages) },
                            label = { Text("Custom") },
                            modifier = Modifier.testTag("startup_page_custom")
                        )
                    }

                    if (startPageNum >= 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Open on PDF page",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { startPageNum = (startPageNum - 1).coerceAtLeast(1) },
                                    enabled = startPageNum > 1,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("startup_page_dec_btn")
                                ) {
                                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease starting page")
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = "Page $startPageNum",
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { startPageNum = (startPageNum + 1).coerceAtMost(selectedDocMaxPages) },
                                    enabled = startPageNum < selectedDocMaxPages,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("startup_page_inc_btn")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = "Increase starting page")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        onSave(
                            AppStartupPreferences(
                                destination = selectedDest,
                                targetDocumentId = if (selectedDest.requiresDocument) selectedDocId else null,
                                startPdfPageNumber = startPageNum.coerceAtLeast(0)
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("save_startup_prefs_btn")
                ) {
                    Text("Save Startup Page")
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun destinationIcon(dest: AppStartupDestination): ImageVector = when (dest) {
    AppStartupDestination.LIBRARY -> Icons.Outlined.Home
    AppStartupDestination.FAVORITES -> Icons.Outlined.Star
    AppStartupDestination.READER -> Icons.Outlined.MenuBook
    AppStartupDestination.STUDIO_EDITOR -> Icons.Outlined.Draw
    AppStartupDestination.STUDIO_RESOURCES -> Icons.Outlined.FontDownload
    AppStartupDestination.STUDIO_OCR -> Icons.Outlined.DocumentScanner
    AppStartupDestination.REGION_OCR -> Icons.Outlined.CropFree
    AppStartupDestination.NUP_COMPOSER -> Icons.Outlined.GridOn
    AppStartupDestination.PRINT_FAVORITE -> Icons.Outlined.Print
}
