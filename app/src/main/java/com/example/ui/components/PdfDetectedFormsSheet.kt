package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DetectedFieldKind
import com.example.model.DetectedFormField
import com.example.ui.theme.StudioMonoFamily
import kotlin.math.roundToInt

fun detectedFieldAccentColor(kind: DetectedFieldKind): Color = when (kind) {
    DetectedFieldKind.TEXT -> Color(0xFF1E3A5F)
    DetectedFieldKind.DATE -> Color(0xFF2E6F5E)
    DetectedFieldKind.EMAIL -> Color(0xFF5B4B8A)
    DetectedFieldKind.PHONE -> Color(0xFF0F766E)
    DetectedFieldKind.NUMERIC -> Color(0xFFB45309)
    DetectedFieldKind.CHECKBOX -> Color(0xFFD95D39)
    DetectedFieldKind.SIGNATURE -> Color(0xFF7C2D12)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfDetectedFormsSheet(
    fields: List<DetectedFormField>,
    currentPage: Int,
    pageCount: Int,
    isDetecting: Boolean,
    isSaving: Boolean = false,
    onScanCurrentPage: () -> Unit,
    onScanAllPages: () -> Unit,
    onLocateField: (DetectedFormField) -> Unit,
    onUpdateField: (fieldId: String, value: String, isChecked: Boolean?) -> Unit,
    onDeleteField: (DetectedFormField) -> Unit,
    onSaveToPdf: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterIndex by remember { mutableIntStateOf(0) } // 0=All, 1=Text, 2=Date/Num, 3=Checkbox, 4=Signature

    val filteredFields = remember(fields, filterIndex) {
        when (filterIndex) {
            1 -> fields.filter {
                it.kind == DetectedFieldKind.TEXT ||
                    it.kind == DetectedFieldKind.EMAIL ||
                    it.kind == DetectedFieldKind.PHONE
            }
            2 -> fields.filter {
                it.kind == DetectedFieldKind.DATE || it.kind == DetectedFieldKind.NUMERIC
            }
            3 -> fields.filter { it.kind == DetectedFieldKind.CHECKBOX }
            4 -> fields.filter { it.kind == DetectedFieldKind.SIGNATURE }
            else -> fields
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OCR Form Field Detection",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${fields.size} detected field${if (fields.size == 1) "" else "s"} • ML Kit OCR + AcroForm",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = onSaveToPdf,
                    enabled = fields.isNotEmpty() && !isDetecting && !isSaving,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("detected_forms_save_pdf_btn")
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Save PDF")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onScanCurrentPage,
                    enabled = !isDetecting && !isSaving && pageCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("detected_forms_scan_page_btn")
                ) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Page ${currentPage + 1}")
                }

                OutlinedButton(
                    onClick = onScanAllPages,
                    enabled = !isDetecting && !isSaving && pageCount > 0,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("detected_forms_scan_all_btn")
                ) {
                    Text("Scan All ($pageCount)")
                }
            }

            if (isDetecting || isSaving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filterLabels = listOf(
                    "All (${fields.size})",
                    "Text",
                    "Date / Num",
                    "Checkbox",
                    "Signature"
                )
                filterLabels.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = filterIndex == idx,
                        onClick = { filterIndex = idx },
                        label = { Text(label) },
                        modifier = Modifier.testTag("detected_forms_filter_$idx")
                    )
                }
            }

            if (filteredFields.isEmpty()) {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DynamicForm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = if (fields.isEmpty()) "No Form Fields Detected Yet" else "No Fields Match Filter",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (fields.isEmpty()) {
                                "Tap Scan Page to run on-device ML Kit OCR and detect form labels, blank fill lines, checkboxes, and AcroForm widgets."
                            } else {
                                "Switch to All to view detected fields of other types."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredFields, key = { it.id }) { field ->
                        DetectedFormFieldCard(
                            field = field,
                            onLocate = {
                                onLocateField(field)
                                onDismiss()
                            },
                            onValueChange = { newVal ->
                                onUpdateField(field.id, newVal, null)
                            },
                            onCheckedChange = { checked ->
                                onUpdateField(field.id, if (checked) "1" else "0", checked)
                            },
                            onDelete = { onDeleteField(field) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DetectedFormFieldCard(
    field: DetectedFormField,
    onLocate: () -> Unit,
    onValueChange: (String) -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val accent = detectedFieldAccentColor(field.kind)
    val keyboardType = when (field.kind) {
        DetectedFieldKind.EMAIL -> KeyboardType.Email
        DetectedFieldKind.PHONE -> KeyboardType.Phone
        DetectedFieldKind.NUMERIC -> KeyboardType.Number
        else -> KeyboardType.Text
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .testTag("detected_field_card_${field.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = field.kind.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = field.source.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "Pg ${field.pageIndex + 1} • ${(field.confidence * 100).roundToInt()}%",
                            fontFamily = StudioMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onLocate,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("locate_detected_field_${field.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MyLocation,
                            contentDescription = "Locate ${field.label} on page",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_detected_field_${field.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove ${field.label}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (field.kind == DetectedFieldKind.CHECKBOX) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Checkbox(
                        checked = field.isChecked,
                        onCheckedChange = onCheckedChange,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detected_checkbox_${field.id}")
                    )
                    Icon(
                        imageVector = Icons.Outlined.CheckBox,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (field.isChecked) "Checked" else "Unchecked",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                OutlinedTextField(
                    value = field.value,
                    onValueChange = onValueChange,
                    label = {
                        Text(
                            when (field.kind) {
                                DetectedFieldKind.DATE -> "Date value"
                                DetectedFieldKind.EMAIL -> "Email address"
                                DetectedFieldKind.PHONE -> "Phone number"
                                DetectedFieldKind.NUMERIC -> "Numeric value"
                                DetectedFieldKind.SIGNATURE -> "Typed signature"
                                else -> "Field value"
                            }
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detected_input_${field.id}")
                )
            }
        }
    }
}

@Composable
fun DetectedFieldQuickFillDialog(
    field: DetectedFormField,
    onDismiss: () -> Unit,
    onApply: (label: String, value: String, isChecked: Boolean) -> Unit,
    onDelete: () -> Unit
) {
    var labelDraft by remember(field.id) { mutableStateOf(field.label) }
    var valueDraft by remember(field.id) { mutableStateOf(field.value) }
    var checkedDraft by remember(field.id) { mutableStateOf(field.isChecked) }

    val keyboardType = when (field.kind) {
        DetectedFieldKind.EMAIL -> KeyboardType.Email
        DetectedFieldKind.PHONE -> KeyboardType.Phone
        DetectedFieldKind.NUMERIC -> KeyboardType.Number
        else -> KeyboardType.Text
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Edit Detected Field")
                Text(
                    text = "${field.kind.label} • ${field.source.label} • Page ${field.pageIndex + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = labelDraft,
                    onValueChange = { labelDraft = it },
                    label = { Text("Field label") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_fill_label_input")
                )
                if (field.kind == DetectedFieldKind.CHECKBOX) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = checkedDraft,
                            onCheckedChange = { checkedDraft = it },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quick_fill_checkbox")
                        )
                        Text(
                            text = if (checkedDraft) "Checked" else "Unchecked",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = valueDraft,
                        onValueChange = { valueDraft = it },
                        label = { Text("Field value") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_fill_value_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanLabel = labelDraft.trim().ifBlank { field.label }
                    val cleanValue = if (field.kind == DetectedFieldKind.CHECKBOX) {
                        if (checkedDraft) "1" else "0"
                    } else {
                        valueDraft.trim()
                    }
                    onApply(cleanLabel, cleanValue, checkedDraft)
                },
                modifier = Modifier.testTag("quick_fill_apply_btn")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.testTag("quick_fill_delete_btn")
                ) {
                    Text("Delete")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
