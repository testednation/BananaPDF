package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FavoriteDocumentConfig
import com.example.model.FavoriteOpenAction
import com.example.model.WorkspaceDocument

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteConfigSheet(
    doc: WorkspaceDocument,
    currentConfig: FavoriteDocumentConfig,
    onSaveConfig: (FavoriteDocumentConfig) -> Unit,
    onOpenNow: (FavoriteDocumentConfig) -> Unit,
    onPrintNow: (FavoriteDocumentConfig) -> Unit,
    onRemoveFavorite: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxPages = doc.pageCount.coerceAtLeast(1)

    var defaultAction by remember(currentConfig) { mutableStateOf(currentConfig.defaultAction) }
    var openPageNumber by remember(currentConfig) {
        mutableIntStateOf(
            if (currentConfig.openPageNumber <= 0) 0 else currentConfig.openPageNumber.coerceIn(1, maxPages)
        )
    }
    var printOnlyPinnedPage by remember(currentConfig) { mutableStateOf(currentConfig.printOnlyPinnedPage) }

    fun buildConfig(): FavoriteDocumentConfig = currentConfig.copy(
        openPageNumber = openPageNumber,
        defaultAction = defaultAction,
        printOnlyPinnedPage = printOnlyPinnedPage && openPageNumber >= 1
    )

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = Color(0xFFD98E04),
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Favorite Page & Print Options",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${doc.displayName} • $maxPages page${if (maxPages == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "WHEN OPENING THIS FAVORITE",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                FavoriteOpenAction.entries.forEach { action ->
                    val selected = defaultAction == action
                    val icon = when (action) {
                        FavoriteOpenAction.OPEN_READER -> Icons.Outlined.MenuBook
                        FavoriteOpenAction.OPEN_STUDIO -> Icons.Outlined.Edit
                        FavoriteOpenAction.PRINT_NOW -> Icons.Outlined.Print
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { defaultAction = action }
                            .testTag("fav_action_${action.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                Text(
                                    text = action.subtitle,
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

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PINNED PAGE TO OPEN / PRINT",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = openPageNumber == 0,
                        onClick = { openPageNumber = 0 },
                        label = { Text("Resume Last") },
                        modifier = Modifier.testTag("fav_page_resume")
                    )
                    FilterChip(
                        selected = openPageNumber == 1,
                        onClick = { openPageNumber = 1 },
                        label = { Text("Page 1") },
                        modifier = Modifier.testTag("fav_page_first")
                    )
                    if (maxPages > 1) {
                        FilterChip(
                            selected = openPageNumber > 1,
                            onClick = { if (openPageNumber <= 1) openPageNumber = 2.coerceAtMost(maxPages) },
                            label = { Text("Custom") },
                            modifier = Modifier.testTag("fav_page_custom")
                        )
                    }
                }

                if (openPageNumber >= 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Pinned page number",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { openPageNumber = (openPageNumber - 1).coerceAtLeast(1) },
                                enabled = openPageNumber > 1,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("fav_page_dec_btn")
                            ) {
                                Icon(Icons.Outlined.Remove, contentDescription = "Previous page")
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "Page $openPageNumber / $maxPages",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            IconButton(
                                onClick = { openPageNumber = (openPageNumber + 1).coerceAtMost(maxPages) },
                                enabled = openPageNumber < maxPages,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("fav_page_inc_btn")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Next page")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Print only Page $openPageNumber",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Off prints all $maxPages page${if (maxPages == 1) "" else "s"} of the document",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = printOnlyPinnedPage,
                            onCheckedChange = { printOnlyPinnedPage = it },
                            modifier = Modifier.testTag("fav_print_only_page_switch")
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        val cfg = buildConfig()
                        onSaveConfig(cfg)
                        onOpenNow(cfg)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("fav_sheet_open_now_btn")
                ) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (openPageNumber >= 1) "Open Pg $openPageNumber" else "Open",
                        maxLines = 1
                    )
                }
                FilledTonalButton(
                    onClick = {
                        val cfg = buildConfig()
                        onSaveConfig(cfg)
                        onPrintNow(cfg)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("fav_sheet_print_now_btn")
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (printOnlyPinnedPage && openPageNumber >= 1) "Print Pg $openPageNumber" else "Print PDF",
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        onRemoveFavorite()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("fav_sheet_remove_btn")
                ) {
                    Text("Unstar", color = MaterialTheme.colorScheme.secondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSaveConfig(buildConfig())
                            onDismiss()
                        },
                        modifier = Modifier.testTag("fav_sheet_save_btn")
                    ) {
                        Text("Save")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
