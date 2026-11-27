package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NormalizedRect
import com.example.model.PdfPageInfo
import com.example.model.PdfSignSaveMode
import com.example.model.PlacedSignature
import com.example.model.SavedSignature
import com.example.model.SignatureStroke
import com.example.model.WorkspaceDocument
import com.example.ui.components.SignatureCreatorSheet
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfSignScreen(
    doc: WorkspaceDocument,
    pageInfos: List<PdfPageInfo>,
    currentPageIndex: Int,
    renderedBitmap: Bitmap?,
    savedSignatures: List<SavedSignature>,
    isSavingSignature: Boolean,
    isApplyingToPdf: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onPrepareUploadPreview: suspend (uri: Uri, removeBackground: Boolean, threshold: Int) -> Bitmap?,
    onSaveDrawnSignature: (strokes: List<SignatureStroke>, label: String, onCreated: (SavedSignature) -> Unit) -> Unit,
    onSaveUploadedSignature: (uri: Uri, label: String, removeBackground: Boolean, threshold: Int, onCreated: (SavedSignature) -> Unit) -> Unit,
    onDeleteSavedSignature: (String) -> Unit,
    onApplySignatures: (
        placements: List<PlacedSignature>,
        saveMode: PdfSignSaveMode,
        signerName: String,
        onFinished: () -> Unit
    ) -> Unit
) {
    BackHandler { onBack() }

    val totalPages = pageInfos.size.coerceAtLeast(doc.pageCount).coerceAtLeast(1)
    val placements = remember(doc.id) { mutableStateListOf<PlacedSignature>() }
    var selectedPlacementId by remember(doc.id) { mutableStateOf<String?>(null) }

    var showCreatorSheet by remember { mutableStateOf(false) }
    var creatorInitialTab by remember { mutableIntStateOf(0) }

    var showApplyDialog by remember { mutableStateOf(false) }
    var selectedSaveMode by remember { mutableStateOf(PdfSignSaveMode.SAVE_SIGNED_COPY) }
    var signerNameInput by remember { mutableStateOf("") }

    var editingCaptionForId by remember { mutableStateOf<String?>(null) }
    var captionDraft by remember { mutableStateOf("") }

    val todayLabel = remember {
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date())
    }

    fun placeSignatureOnCurrentPage(sig: SavedSignature) {
        val pageInfo = pageInfos.getOrNull(currentPageIndex)
        val pageAspect = if (pageInfo != null && pageInfo.heightPt > 0f) {
            pageInfo.widthPt / pageInfo.heightPt
        } else {
            0.77f
        }
        val widthNorm = 0.34f
        val heightNorm = ((widthNorm * pageAspect) / sig.aspectRatio.coerceIn(0.6f, 6f))
            .coerceIn(0.06f, 0.24f) + 0.025f
        val existingOnPage = placements.count { it.pageIndex == currentPageIndex }
        val stagger = (existingOnPage % 3) * 0.04f
        val left = (0.56f - stagger).coerceIn(0.05f, 1f - widthNorm - 0.02f)
        val top = (0.74f - stagger * 2f).coerceIn(0.08f, 1f - heightNorm - 0.03f)

        val placed = PlacedSignature(
            id = "place_${UUID.randomUUID().toString().take(8)}",
            signatureId = sig.id,
            signatureLabel = sig.label,
            imagePath = sig.imagePath,
            pageIndex = currentPageIndex,
            boundsNorm = NormalizedRect(
                left = left,
                top = top,
                right = (left + widthNorm).coerceAtMost(0.98f),
                bottom = (top + heightNorm).coerceAtMost(0.98f)
            ),
            aspectRatio = sig.aspectRatio,
            includeDateStamp = true,
            signerCaption = signerNameInput.trim(),
            dateLabel = todayLabel
        )
        placements.add(placed)
        selectedPlacementId = placed.id
    }

    val currentPagePlacements = placements.filter { it.pageIndex == currentPageIndex }
    val selectedPlacement = placements.firstOrNull { it.id == selectedPlacementId && it.pageIndex == currentPageIndex }
    val signedPageNumbers = placements.map { it.pageIndex + 1 }.distinct().sorted()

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
                            .testTag("sign_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Sign PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${doc.displayName} • Pg ${currentPageIndex + 1}/$totalPages",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = { showApplyDialog = true },
                        enabled = placements.isNotEmpty() && !isApplyingToPdf,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("sign_apply_btn")
                    ) {
                        if (isApplyingToPdf) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(if (placements.isEmpty()) "Apply" else "Apply (${placements.size})")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isApplyingToPdf || isSavingSignature) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Page Switcher & Signed Pages Indicator
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onSelectPage((currentPageIndex - 1).coerceAtLeast(0)) },
                            enabled = currentPageIndex > 0,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sign_prev_page_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.NavigateBefore, contentDescription = "Previous page")
                        }
                        Text(
                            text = "Page ${currentPageIndex + 1} of $totalPages",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )
                        IconButton(
                            onClick = { onSelectPage((currentPageIndex + 1).coerceAtMost(totalPages - 1)) },
                            enabled = currentPageIndex < totalPages - 1,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sign_next_page_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.NavigateNext, contentDescription = "Next page")
                        }
                    }

                    if (signedPageNumbers.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = "Signed Pg ${signedPageNumbers.joinToString(",")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "Tap a signature below to place",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Interactive PDF Signing Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (renderedBitmap != null && !renderedBitmap.isRecycled) {
                    val pageAspect = renderedBitmap.width.toFloat() / renderedBitmap.height.toFloat().coerceAtLeast(1f)
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val containerRatio = maxWidth / maxHeight
                        val pageModifier = if (pageAspect > containerRatio) {
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(pageAspect)
                        } else {
                            Modifier
                                .fillMaxSize()
                                .aspectRatio(pageAspect, matchHeightConstraintsFirst = true)
                        }

                        BoxWithConstraints(
                            modifier = pageModifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline)
                                .clickable { selectedPlacementId = null }
                                .testTag("sign_pdf_page_canvas")
                        ) {
                            val density = LocalDensity.current
                            val pageWpx = with(density) { maxWidth.toPx() }
                            val pageHpx = with(density) { maxHeight.toPx() }

                            Image(
                                bitmap = renderedBitmap.asImageBitmap(),
                                contentDescription = "PDF Page ${currentPageIndex + 1} signing preview",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )

                            // Placed draggable & resizable signature overlays
                            currentPagePlacements.forEach { placed ->
                                PlacedSignatureOverlayItem(
                                    placed = placed,
                                    isSelected = placed.id == selectedPlacementId,
                                    pageWidthPx = pageWpx,
                                    pageHeightPx = pageHpx,
                                    onSelect = { selectedPlacementId = placed.id },
                                    onUpdateBounds = { newRect ->
                                        val idx = placements.indexOfFirst { it.id == placed.id }
                                        if (idx >= 0) {
                                            placements[idx] = placements[idx].copy(boundsNorm = newRect)
                                        }
                                    },
                                    onRemove = {
                                        placements.removeAll { it.id == placed.id }
                                        if (selectedPlacementId == placed.id) {
                                            selectedPlacementId = null
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Rendering page...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Bottom Signature Controls & Saved Signatures Dock
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Fine-tune selected signature bar
                    if (selectedPlacement != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Size",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = selectedPlacement.boundsNorm.width.coerceIn(0.12f, 0.72f),
                                onValueChange = { newWidth ->
                                    val idx = placements.indexOfFirst { it.id == selectedPlacement.id }
                                    if (idx >= 0) {
                                        val cur = placements[idx]
                                        val oldW = cur.boundsNorm.width.coerceAtLeast(0.05f)
                                        val scale = newWidth / oldW
                                        val newH = (cur.boundsNorm.height * scale).coerceIn(0.05f, 0.42f)
                                        val cx = (cur.boundsNorm.left + cur.boundsNorm.right) * 0.5f
                                        val cy = (cur.boundsNorm.top + cur.boundsNorm.bottom) * 0.5f
                                        val nextLeft = (cx - newWidth * 0.5f).coerceIn(0.01f, (0.99f - newWidth).coerceAtLeast(0.01f))
                                        val nextTop = (cy - newH * 0.5f).coerceIn(0.01f, (0.99f - newH).coerceAtLeast(0.01f))
                                        placements[idx] = cur.copy(
                                            boundsNorm = NormalizedRect(
                                                left = nextLeft,
                                                top = nextTop,
                                                right = (nextLeft + newWidth).coerceAtMost(0.99f),
                                                bottom = (nextTop + newH).coerceAtMost(0.99f)
                                            )
                                        )
                                    }
                                },
                                valueRange = 0.14f..0.72f,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sign_size_slider")
                            )
                            FilterChip(
                                selected = selectedPlacement.includeDateStamp,
                                onClick = {
                                    val idx = placements.indexOfFirst { it.id == selectedPlacement.id }
                                    if (idx >= 0) {
                                        placements[idx] = placements[idx].copy(
                                            includeDateStamp = !placements[idx].includeDateStamp
                                        )
                                    }
                                },
                                label = { Text("Date") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                modifier = Modifier.testTag("sign_toggle_date_chip")
                            )
                            IconButton(
                                onClick = {
                                    editingCaptionForId = selectedPlacement.id
                                    captionDraft = selectedPlacement.signerCaption
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sign_edit_caption_btn")
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit signer caption")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    // Action row + Saved Signatures Tray
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                creatorInitialTab = 0
                                showCreatorSheet = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sign_open_draw_pad_btn")
                        ) {
                            Icon(Icons.Outlined.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Draw")
                        }

                        OutlinedButton(
                            onClick = {
                                creatorInitialTab = 1
                                showCreatorSheet = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sign_open_upload_btn")
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Upload")
                        }

                        if (savedSignatures.isNotEmpty()) {
                            Text(
                                text = "${savedSignatures.size} saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }

                    if (savedSignatures.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Draw a new signature or upload a saved signature image to stamp it onto this PDF.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(savedSignatures, key = { it.id }) { sig ->
                                SavedSignatureTile(
                                    signature = sig,
                                    onPlace = { placeSignatureOnCurrentPage(sig) },
                                    onDelete = { onDeleteSavedSignature(sig.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatorSheet) {
        SignatureCreatorSheet(
            initialTab = creatorInitialTab,
            isSaving = isSavingSignature,
            onPrepareUploadPreview = onPrepareUploadPreview,
            onSaveDrawnSignature = { strokes, label ->
                onSaveDrawnSignature(strokes, label) { created ->
                    showCreatorSheet = false
                    placeSignatureOnCurrentPage(created)
                }
            },
            onSaveUploadedSignature = { uri, label, removeBg, threshold ->
                onSaveUploadedSignature(uri, label, removeBg, threshold) { created ->
                    showCreatorSheet = false
                    placeSignatureOnCurrentPage(created)
                }
            },
            onDismiss = { showCreatorSheet = false }
        )
    }

    editingCaptionForId?.let { targetId ->
        AlertDialog(
            onDismissRequest = { editingCaptionForId = null },
            title = { Text("Signer Caption") },
            text = {
                OutlinedTextField(
                    value = captionDraft,
                    onValueChange = { captionDraft = it },
                    label = { Text("Signer name or title (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sign_caption_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idx = placements.indexOfFirst { it.id == targetId }
                        if (idx >= 0) {
                            placements[idx] = placements[idx].copy(signerCaption = captionDraft.trim())
                        }
                        editingCaptionForId = null
                    },
                    modifier = Modifier.testTag("sign_caption_save_btn")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCaptionForId = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showApplyDialog) {
        AlertDialog(
            onDismissRequest = { showApplyDialog = false },
            title = { Text("Embed ${placements.size} Signature${if (placements.size == 1) "" else "s"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Pages to sign: ${signedPageNumbers.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = signerNameInput,
                        onValueChange = { signerNameInput = it },
                        label = { Text("Signer name (optional metadata)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_apply_signer_name_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PdfSignSaveMode.entries.forEach { mode ->
                            Surface(
                                onClick = { selectedSaveMode = mode },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedSaveMode == mode) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sign_save_mode_${mode.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selectedSaveMode == mode,
                                        onClick = { selectedSaveMode = mode }
                                    )
                                    Column(modifier = Modifier.padding(start = 4.dp)) {
                                        Text(mode.label, style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            mode.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showApplyDialog = false
                        onApplySignatures(
                            placements.toList(),
                            selectedSaveMode,
                            signerNameInput.trim()
                        ) {
                            onBack()
                        }
                    },
                    modifier = Modifier.testTag("sign_confirm_apply_btn")
                ) {
                    Text("Sign PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApplyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PlacedSignatureOverlayItem(
    placed: PlacedSignature,
    isSelected: Boolean,
    pageWidthPx: Float,
    pageHeightPx: Float,
    onSelect: () -> Unit,
    onUpdateBounds: (NormalizedRect) -> Unit,
    onRemove: () -> Unit
) {
    val sigBitmap = remember(placed.imagePath) {
        val f = File(placed.imagePath)
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }
    val density = LocalDensity.current

    var dragDx by remember(placed.id, placed.boundsNorm) { mutableFloatStateOf(0f) }
    var dragDy by remember(placed.id, placed.boundsNorm) { mutableFloatStateOf(0f) }
    var resizeDw by remember(placed.id, placed.boundsNorm) { mutableFloatStateOf(0f) }

    val baseXPx = placed.boundsNorm.left * pageWidthPx
    val baseYPx = placed.boundsNorm.top * pageHeightPx
    val baseWPx = (placed.boundsNorm.width * pageWidthPx).coerceAtLeast(48f)
    val baseHPx = (placed.boundsNorm.height * pageHeightPx).coerceAtLeast(32f)

    val liveWPx = (baseWPx + resizeDw).coerceIn(pageWidthPx * 0.12f, pageWidthPx * 0.80f)
    val liveScale = liveWPx / baseWPx.coerceAtLeast(1f)
    val liveHPx = (baseHPx * liveScale).coerceIn(pageHeightPx * 0.05f, pageHeightPx * 0.45f)

    val liveXPx = (baseXPx + dragDx).coerceIn(0f, (pageWidthPx - liveWPx).coerceAtLeast(0f))
    val liveYPx = (baseYPx + dragDy).coerceIn(0f, (pageHeightPx - liveHPx).coerceAtLeast(0f))

    val boxWdp = with(density) { liveWPx.toDp() }
    val boxHdp = with(density) { liveHPx.toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(liveXPx.roundToInt(), liveYPx.roundToInt()) }
            .size(width = boxWdp, height = boxHdp)
            .border(
                width = if (isSelected) 1.8.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                shape = RoundedCornerShape(4.dp)
            )
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.14f) else Color.Transparent,
                RoundedCornerShape(4.dp)
            )
            .clickable { onSelect() }
            .pointerInput(placed.id, pageWidthPx, pageHeightPx, placed.boundsNorm) {
                detectDragGestures(
                    onDragStart = { onSelect() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragDx += dragAmount.x
                        dragDy += dragAmount.y
                    },
                    onDragEnd = {
                        if (pageWidthPx > 0f && pageHeightPx > 0f) {
                            val nextLeft = ((baseXPx + dragDx) / pageWidthPx)
                                .coerceIn(0.01f, (0.99f - placed.boundsNorm.width).coerceAtLeast(0.01f))
                            val nextTop = ((baseYPx + dragDy) / pageHeightPx)
                                .coerceIn(0.01f, (0.99f - placed.boundsNorm.height).coerceAtLeast(0.01f))
                            onUpdateBounds(
                                NormalizedRect(
                                    left = nextLeft,
                                    top = nextTop,
                                    right = (nextLeft + placed.boundsNorm.width).coerceAtMost(0.99f),
                                    bottom = (nextTop + placed.boundsNorm.height).coerceAtMost(0.99f)
                                )
                            )
                        }
                        dragDx = 0f
                        dragDy = 0f
                    },
                    onDragCancel = {
                        dragDx = 0f
                        dragDy = 0f
                    }
                )
            }
            .testTag("placed_signature_${placed.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 3.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (sigBitmap != null && !sigBitmap.isRecycled) {
                    Image(
                        bitmap = sigBitmap.asImageBitmap(),
                        contentDescription = "Placed signature ${placed.signatureLabel}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            val caption = buildList {
                if (placed.signerCaption.isNotBlank()) add(placed.signerCaption)
                if (placed.includeDateStamp && placed.dateLabel.isNotBlank()) add("Signed ${placed.dateLabel}")
            }.joinToString(" • ")

            if (caption.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = Color(0xFF5A606B).copy(alpha = 0.65f)
                )
                Text(
                    text = caption,
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    color = Color(0xFF2B313B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isSelected) {
            // Top-right Delete Handle
            Surface(
                onClick = onRemove,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondary,
                shadowElevation = 3.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 8.dp, y = (-8).dp)
                    .size(24.dp)
                    .testTag("remove_placed_sig_${placed.id}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Remove placed signature",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Bottom-right Resize Handle
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 3.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 8.dp, y = 8.dp)
                    .size(26.dp)
                    .pointerInput(placed.id, pageWidthPx, pageHeightPx, placed.boundsNorm) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                resizeDw += dragAmount.x
                            },
                            onDragEnd = {
                                if (pageWidthPx > 0f && pageHeightPx > 0f) {
                                    val finalW = (baseWPx + resizeDw).coerceIn(pageWidthPx * 0.12f, pageWidthPx * 0.80f)
                                    val factor = finalW / baseWPx.coerceAtLeast(1f)
                                    val finalH = (baseHPx * factor).coerceIn(pageHeightPx * 0.05f, pageHeightPx * 0.45f)
                                    val wNorm = (finalW / pageWidthPx).coerceIn(0.12f, 0.80f)
                                    val hNorm = (finalH / pageHeightPx).coerceIn(0.05f, 0.45f)
                                    val nextLeft = placed.boundsNorm.left.coerceIn(0.01f, (0.99f - wNorm).coerceAtLeast(0.01f))
                                    val nextTop = placed.boundsNorm.top.coerceIn(0.01f, (0.99f - hNorm).coerceAtLeast(0.01f))
                                    onUpdateBounds(
                                        NormalizedRect(
                                            left = nextLeft,
                                            top = nextTop,
                                            right = (nextLeft + wNorm).coerceAtMost(0.99f),
                                            bottom = (nextTop + hNorm).coerceAtMost(0.99f)
                                        )
                                    )
                                }
                                resizeDw = 0f
                            },
                            onDragCancel = { resizeDw = 0f }
                        )
                    }
                    .testTag("resize_placed_sig_${placed.id}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInFull,
                        contentDescription = "Resize signature",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedSignatureTile(
    signature: SavedSignature,
    onPlace: () -> Unit,
    onDelete: () -> Unit
) {
    val thumb = remember(signature.imagePath) {
        val f = File(signature.imagePath)
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    Surface(
        onClick = onPlace,
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFFFDF9),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(148.dp)
            .height(74.dp)
            .testTag("saved_signature_tile_${signature.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(end = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumb != null && !thumb.isRecycled) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "Place signature ${signature.label}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Text(
                    text = signature.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(28.dp)
                    .testTag("delete_saved_sig_${signature.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete saved signature ${signature.label}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}
