package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.NormalizedPoint
import com.example.model.SignatureStroke
import kotlin.math.abs
import kotlin.math.roundToInt

private val SIGNATURE_INK_COLORS = listOf(
    0xFF1E3A5F.toInt() to "Prussian Ink",
    0xFF181A1F.toInt() to "Charcoal Black",
    0xFF1445A8.toInt() to "Classic Blue",
    0xFFB82924.toInt() to "Crimson"
)

private val SIGNATURE_STROKE_WIDTHS = listOf(
    6.5f to "Fine",
    10.5f to "Medium",
    16.0f to "Bold"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureCreatorSheet(
    initialTab: Int = 0, // 0 = Draw Pad, 1 = Upload Image
    isSaving: Boolean = false,
    onPrepareUploadPreview: suspend (uri: Uri, removeBackground: Boolean, threshold: Int) -> Bitmap?,
    onSaveDrawnSignature: (strokes: List<SignatureStroke>, label: String) -> Unit,
    onSaveUploadedSignature: (uri: Uri, label: String, removeBackground: Boolean, threshold: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    // Draw pad state
    val completedStrokes = remember { mutableStateListOf<SignatureStroke>() }
    var livePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var selectedInkArgb by remember { mutableIntStateOf(SIGNATURE_INK_COLORS.first().first) }
    var selectedStrokeWidthPx by remember { mutableFloatStateOf(10.5f) }
    var drawLabel by remember { mutableStateOf("My Signature") }

    // Upload image state
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var removeWhiteBg by remember { mutableStateOf(true) }
    var bgThreshold by remember { mutableFloatStateOf(228f) }
    var uploadLabel by remember { mutableStateOf("Uploaded Signature") }
    var uploadPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            activeTab = 1
        }
    }

    LaunchedEffect(pickedUri, removeWhiteBg, bgThreshold.roundToInt()) {
        val uri = pickedUri
        if (uri == null) {
            uploadPreviewBitmap = null
            isLoadingPreview = false
            return@LaunchedEffect
        }
        isLoadingPreview = true
        uploadPreviewBitmap = onPrepareUploadPreview(uri, removeWhiteBg, bgThreshold.roundToInt())
        isLoadingPreview = false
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Create Digital Signature",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Draw on the pad or upload a saved signature image",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Outlined.Draw, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("sig_creator_tab_draw")
                ) {
                    Text("Draw Pad")
                }
                SegmentedButton(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("sig_creator_tab_upload")
                ) {
                    Text("Upload Image")
                }
            }

            if (activeTab == 0) {
                // Interactive Ink Drawing Pad
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFFFFDF9),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(216.dp)
                        .testTag("sig_draw_pad_canvas")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(selectedInkArgb, selectedStrokeWidthPx) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val startPt = NormalizedPoint(
                                            (down.position.x / w).coerceIn(0f, 1f),
                                            (down.position.y / h).coerceIn(0f, 1f)
                                        )
                                        val currentPts = mutableListOf(startPt)
                                        livePoints = currentPts.toList()

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                completedStrokes.add(
                                                    SignatureStroke(
                                                        points = currentPts.toList(),
                                                        colorArgb = selectedInkArgb,
                                                        strokeWidthPx = selectedStrokeWidthPx
                                                    )
                                                )
                                                livePoints = emptyList()
                                                break
                                            }
                                            change.consume()
                                            val nextPt = NormalizedPoint(
                                                (change.position.x / w).coerceIn(0f, 1f),
                                                (change.position.y / h).coerceIn(0f, 1f)
                                            )
                                            val prev = currentPts.last()
                                            val dx = (nextPt.x - prev.x) * w
                                            val dy = (nextPt.y - prev.y) * h
                                            if (dx * dx + dy * dy >= 3.5f) {
                                                currentPts.add(nextPt)
                                                livePoints = currentPts.toList()
                                            }
                                        }
                                    }
                                }
                        ) {
                            // Dotted signing baseline
                            val baselineY = size.height * 0.76f
                            drawLine(
                                color = Color(0xFFCBC4B8),
                                start = Offset(24.dp.toPx(), baselineY),
                                end = Offset(size.width - 24.dp.toPx(), baselineY),
                                strokeWidth = 1.4.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                            )
                            // Classic 'X' signature cue at left of baseline
                            val cx = 28.dp.toPx()
                            val cy = baselineY - 12.dp.toPx()
                            val arm = 5.dp.toPx()
                            drawLine(
                                color = Color(0xFFB3AA9B),
                                start = Offset(cx - arm, cy - arm),
                                end = Offset(cx + arm, cy + arm),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = Color(0xFFB3AA9B),
                                start = Offset(cx + arm, cy - arm),
                                end = Offset(cx - arm, cy + arm),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )

                            val padScale = (size.width / 1080f).coerceAtLeast(0.45f)
                            for (stroke in completedStrokes) {
                                if (stroke.points.size == 1) {
                                    val p = stroke.points.first()
                                    drawCircle(
                                        color = Color(stroke.colorArgb),
                                        radius = (stroke.strokeWidthPx * padScale * 0.55f).coerceAtLeast(2f),
                                        center = Offset(p.x * size.width, p.y * size.height)
                                    )
                                } else if (stroke.points.size >= 2) {
                                    val path = buildSmoothStrokePath(stroke.points, size.width, size.height)
                                    drawPath(
                                        path = path,
                                        color = Color(stroke.colorArgb),
                                        style = Stroke(
                                            width = (stroke.strokeWidthPx * padScale).coerceAtLeast(2.2f),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }

                            if (livePoints.size >= 2) {
                                val path = buildSmoothStrokePath(livePoints, size.width, size.height)
                                drawPath(
                                    path = path,
                                    color = Color(selectedInkArgb),
                                    style = Stroke(
                                        width = (selectedStrokeWidthPx * padScale).coerceAtLeast(2.2f),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            } else if (livePoints.size == 1) {
                                val p = livePoints.first()
                                drawCircle(
                                    color = Color(selectedInkArgb),
                                    radius = (selectedStrokeWidthPx * padScale * 0.55f).coerceAtLeast(2f),
                                    center = Offset(p.x * size.width, p.y * size.height)
                                )
                            }
                        }

                        if (completedStrokes.isEmpty() && livePoints.isEmpty()) {
                            Text(
                                text = "Sign here with your finger or stylus",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp)
                            )
                        }
                    }
                }

                // Ink Color Swatches & Undo/Clear row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SIGNATURE_INK_COLORS.forEach { (argb, name) ->
                            val chosen = selectedInkArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedInkArgb = argb }
                                    .testTag("sig_ink_${name.lowercase().replace(' ', '_')}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (chosen) 2.5.dp else 1.dp,
                                            color = if (chosen) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (chosen) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "$name selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                if (completedStrokes.isNotEmpty()) {
                                    completedStrokes.removeAt(completedStrokes.lastIndex)
                                }
                            },
                            enabled = completedStrokes.isNotEmpty(),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sig_pad_undo_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo last stroke")
                        }
                        IconButton(
                            onClick = {
                                completedStrokes.clear()
                                livePoints = emptyList()
                            },
                            enabled = completedStrokes.isNotEmpty(),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sig_pad_clear_btn")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear signature pad")
                        }
                    }
                }

                // Stroke Weight Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Pen weight",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SIGNATURE_STROKE_WIDTHS.forEach { (widthPx, label) ->
                        FilterChip(
                            selected = abs(selectedStrokeWidthPx - widthPx) < 1f,
                            onClick = { selectedStrokeWidthPx = widthPx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("sig_weight_${label.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = drawLabel,
                    onValueChange = { drawLabel = it },
                    label = { Text("Signature label (for reuse)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sig_draw_label_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSaveDrawnSignature(completedStrokes.toList(), drawLabel)
                        },
                        enabled = completedStrokes.isNotEmpty() && !isSaving,
                        modifier = Modifier
                            .weight(1.4f)
                            .minimumInteractiveComponentSize()
                            .testTag("sig_save_drawn_btn")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Save & Place")
                    }
                }
            } else {
                // Upload Signature Image Tab
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(196.dp)
                        .testTag("sig_upload_preview_box")
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        // Subtle transparency checkerboard behind uploaded signature preview
                        if (uploadPreviewBitmap != null) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cell = 12.dp.toPx()
                                val cols = (size.width / cell).toInt() + 1
                                val rows = (size.height / cell).toInt() + 1
                                for (r in 0 until rows) {
                                    for (c in 0 until cols) {
                                        val tint = if ((r + c) % 2 == 0) Color(0xFFF7F4EE) else Color(0xFFE9E3D8)
                                        drawRect(
                                            color = tint,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell, cell)
                                        )
                                    }
                                }
                            }
                            Image(
                                bitmap = uploadPreviewBitmap!!.asImageBitmap(),
                                contentDescription = "Uploaded signature preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp)
                            )
                        } else if (isLoadingPreview) {
                            CircularProgressIndicator()
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoLibrary,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Upload a PNG or photo of your signature",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "White paper backgrounds can be removed automatically so ink blends cleanly onto PDFs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                FilledTonalButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("sig_pick_image_btn")
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (pickedUri == null) "Choose Signature Image" else "Choose Different Image")
                }

                // Background Removal Option
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoFixHigh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "Remove Paper Background",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "Make white or light paper transparent",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = removeWhiteBg,
                                onCheckedChange = { removeWhiteBg = it },
                                modifier = Modifier.testTag("sig_remove_bg_switch")
                            )
                        }

                        if (removeWhiteBg) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Cutoff",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Slider(
                                    value = bgThreshold,
                                    onValueChange = { bgThreshold = it },
                                    valueRange = 175f..246f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("sig_bg_threshold_slider")
                                )
                                Text(
                                    text = "${bgThreshold.roundToInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = uploadLabel,
                    onValueChange = { uploadLabel = it },
                    label = { Text("Signature label (for reuse)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sig_upload_label_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            pickedUri?.let { uri ->
                                onSaveUploadedSignature(
                                    uri,
                                    uploadLabel,
                                    removeWhiteBg,
                                    bgThreshold.roundToInt()
                                )
                            }
                        },
                        enabled = pickedUri != null && !isSaving && !isLoadingPreview,
                        modifier = Modifier
                            .weight(1.4f)
                            .minimumInteractiveComponentSize()
                            .testTag("sig_save_uploaded_btn")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Save & Place")
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}
