package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppStartupPreferences
import com.example.model.FavoriteDocumentConfig
import com.example.model.FavoriteOpenAction
import com.example.model.NUpMode
import com.example.model.SavedQuickActionType
import com.example.model.SavedRepeatableAction
import com.example.model.WorkspaceDocument
import com.example.model.XfaPresence
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    documents: List<WorkspaceDocument>,
    isBusy: Boolean,
    favoriteDocIds: Set<String> = emptySet(),
    favoriteConfigs: Map<String, FavoriteDocumentConfig> = emptyMap(),
    favoritesFilterOnly: Boolean = false,
    startupPreferences: AppStartupPreferences = AppStartupPreferences(),
    savedActions: List<SavedRepeatableAction> = emptyList(),
    onToggleFavoritesFilter: (Boolean) -> Unit = {},
    onToggleFavoriteDoc: (WorkspaceDocument) -> Unit = {},
    onExecuteFavorite: (WorkspaceDocument) -> Unit = {},
    onPrintFavorite: (WorkspaceDocument) -> Unit = {},
    onConfigureFavorite: (WorkspaceDocument) -> Unit = {},
    onOpenStartupPrefs: () -> Unit = {},
    onOpenNUpComposer: (NUpMode) -> Unit = {},
    onOpenBatchOcr: () -> Unit = {},
    onRunSavedAction: (SavedRepeatableAction) -> Unit = {},
    onDeleteSavedAction: (String) -> Unit = {},
    onOpenDevicePdf: () -> Unit,
    onOpenUrlPdf: (String) -> Unit,
    onCreateBlankPdf: (String) -> Unit,
    onLoadSamplePdf: () -> Unit,
    onLoadDynamicXfaSample: () -> Unit,
    onSelectDocument: (WorkspaceDocument) -> Unit,
    onViewDocument: (WorkspaceDocument) -> Unit,
    onCompressDocument: (WorkspaceDocument) -> Unit = {},
    onSecurityDocument: (WorkspaceDocument) -> Unit = {},
    onSignDocument: (WorkspaceDocument) -> Unit = {},
    onDeleteDocument: (WorkspaceDocument) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newDocTitle by remember { mutableStateOf("Archival Notes") }
    var showUrlDialog by remember { mutableStateOf(false) }
    var pdfUrlInput by remember { mutableStateOf("https://www.canada.ca/content/dam/pch/documents/services/funding/book-fund/cBF-FinRepDatFrm-eng.pdf") }
    var pendingDelete by remember { mutableStateOf<WorkspaceDocument?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 720.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1120.dp)
                    .align(Alignment.TopCenter)
            ) {
                if (isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                val favoriteDocuments = remember(documents, favoriteDocIds) {
                    documents.filter { favoriteDocIds.contains(it.id) }
                }
                val displayedDocuments = remember(documents, favoriteDocIds, favoritesFilterOnly) {
                    if (favoritesFilterOnly) {
                        documents.filter { favoriteDocIds.contains(it.id) }
                    } else {
                        documents
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    item {
                        EditorialHeader(
                            startupPreferences = startupPreferences,
                            onOpenStartupPrefs = onOpenStartupPrefs
                        )
                    }

                    item {
                        StudioHeroCard(
                            onOpenDevicePdf = onOpenDevicePdf,
                            onOpenUrlPdf = { showUrlDialog = true },
                            onCreateBlankPdf = { showCreateDialog = true },
                            onLoadSamplePdf = onLoadSamplePdf,
                            onLoadDynamicXfaSample = onLoadDynamicXfaSample,
                            onOpenNUpPdf = { onOpenNUpComposer(NUpMode.PDF_PAGES_NUP) },
                            onOpenRepeatPhoto = { onOpenNUpComposer(NUpMode.REPEAT_PHOTO) },
                            onOpenBatchOcr = onOpenBatchOcr
                        )
                    }

                    item {
                        CapabilityStrip()
                    }

                    if (savedActions.isNotEmpty()) {
                        item {
                            SavedActionsStripSection(
                                actions = savedActions,
                                onRunAction = onRunSavedAction,
                                onDeleteAction = onDeleteSavedAction,
                                onOpenComposer = { onOpenNUpComposer(NUpMode.PDF_PAGES_NUP) }
                            )
                        }
                    }

                    if (!favoritesFilterOnly && favoriteDocuments.isNotEmpty()) {
                        item {
                            PinnedFavoritesStrip(
                                favorites = favoriteDocuments,
                                favoriteConfigs = favoriteConfigs,
                                onExecuteFavorite = onExecuteFavorite,
                                onPrintFavorite = onPrintFavorite,
                                onConfigureFavorite = onConfigureFavorite
                            )
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (favoritesFilterOnly) "Favorite Folios" else "Workspace Folios",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "${displayedDocuments.size} document${if (displayedDocuments.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = !favoritesFilterOnly,
                                    onClick = { onToggleFavoritesFilter(false) },
                                    label = { Text("All (${documents.size})") },
                                    modifier = Modifier.testTag("library_filter_all")
                                )
                                FilterChip(
                                    selected = favoritesFilterOnly,
                                    onClick = { onToggleFavoritesFilter(true) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = null,
                                            tint = Color(0xFFD98E04),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Favorites (${favoriteDocuments.size})") },
                                    modifier = Modifier.testTag("library_filter_favorites")
                                )
                                Spacer(Modifier.weight(1f))
                                AssistChip(
                                    onClick = onOpenBatchOcr,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.DocumentScanner,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Batch OCR") },
                                    modifier = Modifier.testTag("library_header_batch_ocr_chip")
                                )
                            }
                        }
                    }

                    if (displayedDocuments.isEmpty()) {
                        item {
                            if (favoritesFilterOnly) {
                                EmptyFavoritesCard(
                                    onShowAll = { onToggleFavoritesFilter(false) }
                                )
                            } else {
                                EmptyLibraryCard(
                                    onOpenDevicePdf = onOpenDevicePdf,
                                    onLoadSamplePdf = onLoadSamplePdf
                                )
                            }
                        }
                    } else if (isWide) {
                        item {
                            val rows = displayedDocuments.chunked(2)
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (rowDocs in rows) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        for (doc in rowDocs) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                DocumentWorkspaceCard(
                                                    doc = doc,
                                                    isFavorite = favoriteDocIds.contains(doc.id),
                                                    favoriteConfig = favoriteConfigs[doc.id],
                                                    onToggleFavorite = { onToggleFavoriteDoc(doc) },
                                                    onConfigureFavorite = { onConfigureFavorite(doc) },
                                                    onPrint = { onPrintFavorite(doc) },
                                                    onClick = {
                                                        if (favoritesFilterOnly && favoriteDocIds.contains(doc.id)) {
                                                            onExecuteFavorite(doc)
                                                        } else {
                                                            onSelectDocument(doc)
                                                        }
                                                    },
                                                    onView = { onViewDocument(doc) },
                                                    onCompress = { onCompressDocument(doc) },
                                                    onSecurity = { onSecurityDocument(doc) },
                                                    onSign = { onSignDocument(doc) },
                                                    onDelete = { pendingDelete = doc }
                                                )
                                            }
                                        }
                                        if (rowDocs.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(displayedDocuments, key = { it.id }) { doc ->
                            DocumentWorkspaceCard(
                                doc = doc,
                                isFavorite = favoriteDocIds.contains(doc.id),
                                favoriteConfig = favoriteConfigs[doc.id],
                                onToggleFavorite = { onToggleFavoriteDoc(doc) },
                                onConfigureFavorite = { onConfigureFavorite(doc) },
                                onPrint = { onPrintFavorite(doc) },
                                onClick = {
                                    if (favoritesFilterOnly && favoriteDocIds.contains(doc.id)) {
                                        onExecuteFavorite(doc)
                                    } else {
                                        onSelectDocument(doc)
                                    }
                                },
                                onView = { onViewDocument(doc) },
                                onCompress = { onCompressDocument(doc) },
                                onSecurity = { onSecurityDocument(doc) },
                                onSign = { onSignDocument(doc) },
                                onDelete = { pendingDelete = doc }
                            )
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.navigationBarsPadding().height(16.dp))
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Blank PDF") },
            text = {
                OutlinedTextField(
                    value = newDocTitle,
                    onValueChange = { newDocTitle = it },
                    label = { Text("Document name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("blank_pdf_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        onCreateBlankPdf(newDocTitle.ifBlank { "Untitled" })
                    },
                    modifier = Modifier.testTag("confirm_create_blank_pdf")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Open PDF / XFA Form from URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter a direct PDF link (supports standard PDFs and Adobe LiveCycle Dynamic XFA forms).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pdfUrlInput,
                        onValueChange = { pdfUrlInput = it },
                        label = { Text("PDF URL") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_url_pdf_input")
                    )
                    AssistChip(
                        onClick = {
                            pdfUrlInput = "https://www.canada.ca/content/dam/pch/documents/services/funding/book-fund/cBF-FinRepDatFrm-eng.pdf"
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.DynamicForm, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Canada Book Fund XFA (canada.ca)") },
                        modifier = Modifier.testTag("preset_canada_xfa_url_chip")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = pdfUrlInput.trim()
                        if (target.isNotEmpty()) {
                            showUrlDialog = false
                            onOpenUrlPdf(target)
                        }
                    },
                    enabled = pdfUrlInput.isNotBlank(),
                    modifier = Modifier.testTag("confirm_open_url_pdf")
                ) {
                    Text("Download & Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingDelete?.let { doc ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove from Workspace?") },
            text = {
                Text("This deletes Folio's local working copy of \"${doc.displayName}\". Your original file on device storage is untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDocument(doc)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Keep")
                }
            }
        )
    }
}

@Composable
private fun EditorialHeader(
    startupPreferences: AppStartupPreferences,
    onOpenStartupPrefs: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BANANA PDF",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Document Workshop",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onOpenStartupPrefs() }
                        .minimumInteractiveComponentSize()
                        .testTag("library_startup_prefs_btn")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(11.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Startup page preferences",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = "Banana PDF",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(12.dp)
                            .size(24.dp)
                    )
                }
            }
        }
        val pageSuffix = if (startupPreferences.destination.requiresDocument && startupPreferences.startPdfPageNumber > 0) {
            " • Page ${startupPreferences.startPdfPageNumber}"
        } else {
            ""
        }
        AssistChip(
            onClick = onOpenStartupPrefs,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            label = {
                Text(
                    text = "Opens to: ${startupPreferences.destination.label}$pageSuffix",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            modifier = Modifier.testTag("library_startup_chip")
        )
    }
}

@Composable
private fun StudioHeroCard(
    onOpenDevicePdf: () -> Unit,
    onOpenUrlPdf: () -> Unit,
    onCreateBlankPdf: () -> Unit,
    onLoadSamplePdf: () -> Unit,
    onLoadDynamicXfaSample: () -> Unit,
    onOpenNUpPdf: () -> Unit,
    onOpenRepeatPhoto: () -> Unit,
    onOpenBatchOcr: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_studio_hero),
                    contentDescription = "Banana PDF editorial document workshop illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xCC0F1D30)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp)
                ) {
                    Text(
                        text = "Edit, Reflow, Extract & Inspect",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Text(
                        text = "Dynamic LiveCycle XFA forms, FormCalc totals, k2pdfopt reflow, ML Kit OCR & annotations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE4EAF3)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenDevicePdf,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("open_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Open PDF")
                    }

                    FilledTonalButton(
                        onClick = onOpenUrlPdf,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_url_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("URL")
                    }

                    OutlinedButton(
                        onClick = onCreateBlankPdf,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("new_blank_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NoteAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Blank")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onLoadDynamicXfaSample,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("load_dynamic_xfa_sample_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DynamicForm,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Dynamic XFA Sample", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = onLoadSamplePdf,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("load_sample_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Science,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Workshop")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenNUpPdf,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("library_open_nup_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridOn,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("N-Up PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = onOpenRepeatPhoto,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("library_open_repeat_photo_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Repeat Photo", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                FilledTonalButton(
                    onClick = onOpenBatchOcr,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("library_open_batch_ocr_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DocumentScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Batch OCR (Multiple PDFs)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CapabilityStrip() {
    val badges = listOf(
        Icons.Outlined.GridOn to "N-Up & Repeat Photo",
        Icons.Outlined.AttachFile to "Resource Manager",
        Icons.Outlined.Draw to "Annotations",
        Icons.Outlined.Lock to "Password Protect",
        Icons.Outlined.Compress to "PDF Compress",
        Icons.Outlined.DynamicForm to "XFA Read/Edit",
        Icons.Outlined.AutoFixHigh to "k2pdfopt Reflow",
        Icons.Outlined.DocumentScanner to "On-Device OCR"
    )
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(badges) { (icon, label) ->
            CapabilityPill(icon = icon, label = label)
        }
    }
}

@Composable
private fun CapabilityPill(icon: ImageVector, label: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SavedActionsStripSection(
    actions: List<SavedRepeatableAction>,
    onRunAction: (SavedRepeatableAction) -> Unit,
    onDeleteAction: (String) -> Unit,
    onOpenComposer: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Repeat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Saved Actions to Repeat",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            TextButton(onClick = onOpenComposer) {
                Text("Manage")
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(actions, key = { it.id }) { action ->
                val icon = when (action.actionType) {
                    SavedQuickActionType.NUP_PDF -> Icons.Outlined.GridOn
                    SavedQuickActionType.REPEAT_PHOTO -> Icons.Outlined.Image
                    SavedQuickActionType.COMPRESS_PDF -> Icons.Outlined.Compress
                    SavedQuickActionType.OCR_ALL_PAGES -> Icons.Outlined.DocumentScanner
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(230.dp)
                        .testTag("library_saved_action_${action.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = action.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDeleteAction(action.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete saved action",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "${action.actionType.label}${if (action.runCount > 0) " • Run ${action.runCount}×" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        FilledTonalButton(
                            onClick = { onRunAction(action) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_run_action_${action.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Run Again")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedFavoritesStrip(
    favorites: List<WorkspaceDocument>,
    favoriteConfigs: Map<String, FavoriteDocumentConfig>,
    onExecuteFavorite: (WorkspaceDocument) -> Unit,
    onPrintFavorite: (WorkspaceDocument) -> Unit,
    onConfigureFavorite: (WorkspaceDocument) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = Color(0xFFD98E04),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Pinned Favorites • Open Page / Print",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(favorites, key = { "fav_${it.id}" }) { doc ->
                val cfg = favoriteConfigs[doc.id] ?: FavoriteDocumentConfig(docId = doc.id)
                val badgeText = favoriteBehaviorSummary(cfg)
                Surface(
                    onClick = { onExecuteFavorite(doc) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(248.dp)
                        .testTag("pinned_favorite_${doc.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$badgeText • ${doc.pageCount.coerceAtLeast(1)} pg",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onConfigureFavorite(doc) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("favorite_config_${doc.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = "Set open page or print action for ${doc.displayName}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onExecuteFavorite(doc) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("favorite_open_${doc.id}")
                            ) {
                                Icon(
                                    imageVector = if (cfg.defaultAction == FavoriteOpenAction.PRINT_NOW) {
                                        Icons.Outlined.Print
                                    } else {
                                        Icons.Outlined.MenuBook
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = when (cfg.defaultAction) {
                                        FavoriteOpenAction.PRINT_NOW -> if (cfg.printOnlyPinnedPage && cfg.openPageNumber >= 1) "Print Pg ${cfg.openPageNumber}" else "Print"
                                        FavoriteOpenAction.OPEN_STUDIO -> if (cfg.openPageNumber >= 1) "Edit Pg ${cfg.openPageNumber}" else "Edit"
                                        FavoriteOpenAction.OPEN_READER -> if (cfg.openPageNumber >= 1) "Page ${cfg.openPageNumber}" else "Resume"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = { onPrintFavorite(doc) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("favorite_print_${doc.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Print,
                                    contentDescription = "Print ${doc.displayName}",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun favoriteBehaviorSummary(cfg: FavoriteDocumentConfig): String {
    return when (cfg.defaultAction) {
        FavoriteOpenAction.PRINT_NOW -> {
            if (cfg.printOnlyPinnedPage && cfg.openPageNumber >= 1) "Auto-Print Pg ${cfg.openPageNumber}"
            else "Auto-Print PDF"
        }
        FavoriteOpenAction.OPEN_STUDIO -> {
            if (cfg.openPageNumber >= 1) "Edit Pg ${cfg.openPageNumber}"
            else "Edit Last Page"
        }
        FavoriteOpenAction.OPEN_READER -> {
            if (cfg.openPageNumber >= 1) "Opens Pg ${cfg.openPageNumber}"
            else "Resume Last Page"
        }
    }
}

@Composable
private fun DocumentWorkspaceCard(
    doc: WorkspaceDocument,
    isFavorite: Boolean,
    favoriteConfig: FavoriteDocumentConfig?,
    onToggleFavorite: () -> Unit,
    onConfigureFavorite: () -> Unit,
    onPrint: () -> Unit,
    onClick: () -> Unit,
    onView: () -> Unit,
    onCompress: () -> Unit,
    onSecurity: () -> Unit,
    onSign: () -> Unit,
    onDelete: () -> Unit
) {
    val formattedDate = remember(doc.lastModifiedMillis) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(doc.lastModifiedMillis))
    }
    val sizeLabel = remember(doc.fileSizeBytes) {
        val kb = doc.fileSizeBytes / 1024f
        if (kb >= 1024f) String.format(Locale.US, "%.1f MB", kb / 1024f)
        else "${kb.toInt().coerceAtLeast(1)} KB"
    }

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .testTag("workspace_doc_card_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (doc.xfaPresence == XfaPresence.DYNAMIC_XFA || doc.xfaPresence == XfaPresence.STATIC_XFA) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (doc.isPasswordProtected && !doc.isUnlockedInSession) {
                        Icons.Outlined.Lock
                    } else {
                        Icons.Outlined.PictureAsPdf
                    },
                    contentDescription = null,
                    tint = if (doc.isPasswordProtected || doc.xfaPresence == XfaPresence.DYNAMIC_XFA || doc.xfaPresence == XfaPresence.STATIC_XFA) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val pageSegment = if (doc.isPasswordProtected && !doc.isUnlockedInSession && doc.pageCount == 0) {
                    "Locked PDF"
                } else {
                    "${doc.pageCount} pg"
                }
                Text(
                    text = "$pageSegment • $sizeLabel • $formattedDate",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isFavorite) {
                        val cfg = favoriteConfig ?: FavoriteDocumentConfig(docId = doc.id)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0x22D98E04),
                            border = BorderStroke(1.dp, Color(0x66D98E04)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onConfigureFavorite() }
                                .testTag("doc_fav_badge_${doc.id}")
                        ) {
                            Text(
                                text = "★ ${favoriteBehaviorSummary(cfg)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF9E6400),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (doc.isPasswordProtected) {
                        MiniBadge(
                            text = if (doc.isUnlockedInSession) "Protected • Unlocked" else "Password Locked",
                            highlighted = true
                        )
                    } else {
                        MiniBadge(
                            text = doc.xfaPresence.label,
                            highlighted = doc.xfaPresence == XfaPresence.DYNAMIC_XFA || doc.xfaPresence == XfaPresence.STATIC_XFA
                        )
                    }
                    if (doc.fontCount > 0) {
                        MiniBadge(text = "${doc.fontCount} Fonts", highlighted = false)
                    }
                    if (doc.annotationCount > 0) {
                        MiniBadge(text = "${doc.annotationCount} Notes", highlighted = false)
                    }
                }
            }

            if (isFavorite) {
                IconButton(
                    onClick = onPrint,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("card_print_doc_${doc.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Print,
                        contentDescription = "Print ${doc.displayName}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("favorite_doc_${doc.id}")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = if (isFavorite) {
                        "Remove ${doc.displayName} from Favorites"
                    } else {
                        "Add ${doc.displayName} to Favorites"
                    },
                    tint = if (isFavorite) Color(0xFFD98E04) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onSecurity,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("security_doc_${doc.id}")
            ) {
                Icon(
                    imageVector = if (doc.isPasswordProtected) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = if (doc.isPasswordProtected) {
                        "Manage or remove password on ${doc.displayName}"
                    } else {
                        "Set open password on ${doc.displayName}"
                    },
                    tint = if (doc.isPasswordProtected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            IconButton(
                onClick = onCompress,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("compress_doc_${doc.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Compress,
                    contentDescription = "Compress ${doc.displayName}",
                    tint = MaterialTheme.colorScheme.tertiary
                )
            }

            IconButton(
                onClick = onSign,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sign_doc_${doc.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Draw,
                    contentDescription = "Sign ${doc.displayName}",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }

            IconButton(
                onClick = onView,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("view_doc_${doc.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.MenuBook,
                    contentDescription = "View ${doc.displayName} with PDFBox",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_doc_${doc.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove ${doc.displayName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, highlighted: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlighted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun EmptyLibraryCard(
    onOpenDevicePdf: () -> Unit,
    onLoadSamplePdf: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CreateNewFolder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "Your workshop is empty",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Open any PDF from your device or generate the interactive Workshop Sample with XFA forms, embedded TTF fonts, 2-column layout, and a scanned OCR sheet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpenDevicePdf) { Text("Open PDF") }
                OutlinedButton(onClick = onLoadSamplePdf) { Text("Load Sample") }
            }
        }
    }
}

@Composable
private fun EmptyFavoritesCard(
    onShowAll: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.StarOutline,
                contentDescription = null,
                tint = Color(0xFFD98E04),
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "No Favorite PDFs Yet",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Tap the star icon on any PDF card, in the Reader, or in Studio to pin it here for quick access.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onShowAll,
                modifier = Modifier.testTag("empty_favorites_show_all_btn")
            ) {
                Text("Show All PDFs")
            }
        }
    }
}
