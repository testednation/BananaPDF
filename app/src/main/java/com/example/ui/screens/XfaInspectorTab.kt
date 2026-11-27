package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DetectedFormField
import com.example.model.XfaFormField
import com.example.model.XfaInspectionResult
import com.example.ui.components.DetectedFormFieldCard
import com.example.ui.components.XfaInteractiveFormView
import com.example.ui.theme.StudioMonoFamily
import com.example.viewmodel.ResourceUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XfaInspectorTab(
    xfaState: ResourceUiState<XfaInspectionResult>,
    detectedFormFields: List<DetectedFormField> = emptyList(),
    currentPageIndex: Int = 0,
    pageCount: Int = 1,
    isDetectingForms: Boolean = false,
    isSaving: Boolean = false,
    onDetectFormsCurrentPage: () -> Unit = {},
    onDetectFormsAllPages: () -> Unit = {},
    onUpdateDetectedField: (fieldId: String, value: String, isChecked: Boolean?) -> Unit = { _, _, _ -> },
    onDeleteDetectedField: (String) -> Unit = {},
    onSaveDetectedFieldsToPdf: () -> Unit = {},
    onLocateDetectedField: (DetectedFormField) -> Unit = {},
    onSaveXfaFields: (List<XfaFormField>) -> Unit,
    onFlattenXfaToPdf: (List<XfaFormField>) -> Unit = {},
    onSaveRawXml: (String) -> Unit
) {
    when (xfaState) {
        ResourceUiState.Idle, ResourceUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(10.dp))
                    Text("Inspecting PDF forms & XFA packets...", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is ResourceUiState.Error -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Form Inspector Error: ${xfaState.message}", color = MaterialTheme.colorScheme.secondary)
            }
        }
        is ResourceUiState.Ready -> {
            val data = xfaState.data
            if (!data.hasXfa) {
                OcrDetectedFormsWorkspace(
                    acroFormFieldCount = data.acroFormFieldCount,
                    detectedFormFields = detectedFormFields,
                    currentPageIndex = currentPageIndex,
                    pageCount = pageCount,
                    isDetectingForms = isDetectingForms,
                    onDetectFormsCurrentPage = onDetectFormsCurrentPage,
                    onDetectFormsAllPages = onDetectFormsAllPages,
                    onUpdateDetectedField = onUpdateDetectedField,
                    onDeleteDetectedField = onDeleteDetectedField,
                    onSaveDetectedFieldsToPdf = onSaveDetectedFieldsToPdf,
                    onLocateDetectedField = onLocateDetectedField
                )
                return
            }

            // 0 = OCR Detected Forms, 1 = Interactive XFA Form, 2 = Raw XDP XML
            var modeIndex by remember { mutableIntStateOf(1) }
            var draftFields by remember(data.fields) { mutableStateOf(data.fields) }
            var rawXmlDraft by remember(data.fullXdpXml) { mutableStateOf(data.fullXdpXml) }

            LaunchedEffect(data.fields) {
                draftFields = data.fields
            }
            LaunchedEffect(data.fullXdpXml) {
                rawXmlDraft = data.fullXdpXml
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (modeIndex == 0) "OCR Form Field Detection" else data.xfaPresence.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = if (modeIndex == 0) {
                                        "${detectedFormFields.size} OCR/AcroForm fields detected"
                                    } else {
                                        "${draftFields.size} XFA fields • ${data.packetStorageMode}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (modeIndex == 1 && draftFields.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { onFlattenXfaToPdf(draftFields) },
                                        enabled = !isSaving,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("flatten_xfa_btn")
                                    ) {
                                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Flatten")
                                    }
                                }
                                Button(
                                    onClick = {
                                        when (modeIndex) {
                                            0 -> onSaveDetectedFieldsToPdf()
                                            1 -> onSaveXfaFields(draftFields)
                                            else -> onSaveRawXml(rawXmlDraft)
                                        }
                                    },
                                    enabled = !isSaving && (modeIndex != 0 || (detectedFormFields.isNotEmpty() && !isDetectingForms)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("save_xfa_btn")
                                ) {
                                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (modeIndex == 0) "Save AcroForm" else "Write XFA")
                                }
                            }
                        }

                        if (modeIndex != 0) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(data.packets) { pkt ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = "<${pkt.name}> ${(pkt.sizeBytes / 1024f).let { if (it >= 1f) "%.1fKB".format(it) else "${pkt.sizeBytes}B" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onDetectFormsCurrentPage,
                                    enabled = !isDetectingForms,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("forms_tab_scan_page_btn")
                                ) {
                                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Detect Page ${currentPageIndex + 1} (OCR)")
                                }
                                OutlinedButton(
                                    onClick = onDetectFormsAllPages,
                                    enabled = !isDetectingForms && pageCount > 0,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("forms_tab_scan_all_btn")
                                ) {
                                    Text("All ($pageCount)")
                                }
                            }
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = modeIndex == 0,
                                onClick = { modeIndex = 0 },
                                shape = SegmentedButtonDefaults.itemShape(0, 3),
                                icon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("forms_ocr_mode_btn")
                            ) {
                                Text("OCR (${detectedFormFields.size})", maxLines = 1)
                            }
                            SegmentedButton(
                                selected = modeIndex == 1,
                                onClick = { modeIndex = 1 },
                                shape = SegmentedButtonDefaults.itemShape(1, 3),
                                icon = { Icon(Icons.Outlined.DynamicForm, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("xfa_form_mode_btn")
                            ) {
                                Text("XFA (${draftFields.size})", maxLines = 1)
                            }
                            SegmentedButton(
                                selected = modeIndex == 2,
                                onClick = { modeIndex = 2 },
                                shape = SegmentedButtonDefaults.itemShape(2, 3),
                                icon = { Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.testTag("xfa_xml_mode_btn")
                            ) {
                                Text("XML", maxLines = 1)
                            }
                        }

                        if (isDetectingForms) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                when (modeIndex) {
                    0 -> {
                        DetectedFormsListContent(
                            detectedFormFields = detectedFormFields,
                            currentPageIndex = currentPageIndex,
                            onUpdateDetectedField = onUpdateDetectedField,
                            onDeleteDetectedField = onDeleteDetectedField,
                            onLocateDetectedField = onLocateDetectedField
                        )
                    }
                    1 -> {
                        XfaInteractiveFormView(
                            inspection = data,
                            fields = draftFields,
                            onFieldsChange = { draftFields = it },
                            onSaveXfa = onSaveXfaFields,
                            onFlattenToStandardPdf = onFlattenXfaToPdf,
                            isSaving = isSaving,
                            showHeaderActions = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        ) {
                            OutlinedTextField(
                                value = rawXmlDraft,
                                onValueChange = { rawXmlDraft = it },
                                label = { Text("XDP / XFA XML Source") },
                                textStyle = TextStyle(
                                    fontFamily = StudioMonoFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("xfa_raw_xml_editor")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrDetectedFormsWorkspace(
    acroFormFieldCount: Int,
    detectedFormFields: List<DetectedFormField>,
    currentPageIndex: Int,
    pageCount: Int,
    isDetectingForms: Boolean,
    onDetectFormsCurrentPage: () -> Unit,
    onDetectFormsAllPages: () -> Unit,
    onUpdateDetectedField: (fieldId: String, value: String, isChecked: Boolean?) -> Unit,
    onDeleteDetectedField: (String) -> Unit,
    onSaveDetectedFieldsToPdf: () -> Unit,
    onLocateDetectedField: (DetectedFormField) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            text = "${detectedFormFields.size} detected field${if (detectedFormFields.size == 1) "" else "s"} • $acroFormFieldCount existing AcroForm",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = onSaveDetectedFieldsToPdf,
                        enabled = detectedFormFields.isNotEmpty() && !isDetectingForms,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_detected_acroform_btn")
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save PDF")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onDetectFormsCurrentPage,
                        enabled = !isDetectingForms && pageCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("forms_tab_scan_page_btn")
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Detect Page ${currentPageIndex + 1} (OCR)")
                    }

                    OutlinedButton(
                        onClick = onDetectFormsAllPages,
                        enabled = !isDetectingForms && pageCount > 0,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("forms_tab_scan_all_btn")
                    ) {
                        Text("Scan All ($pageCount)")
                    }
                }

                if (isDetectingForms) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        DetectedFormsListContent(
            detectedFormFields = detectedFormFields,
            currentPageIndex = currentPageIndex,
            onUpdateDetectedField = onUpdateDetectedField,
            onDeleteDetectedField = onDeleteDetectedField,
            onLocateDetectedField = onLocateDetectedField
        )
    }
}

@Composable
private fun DetectedFormsListContent(
    detectedFormFields: List<DetectedFormField>,
    currentPageIndex: Int,
    onUpdateDetectedField: (fieldId: String, value: String, isChecked: Boolean?) -> Unit,
    onDeleteDetectedField: (String) -> Unit,
    onLocateDetectedField: (DetectedFormField) -> Unit
) {
    if (detectedFormFields.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DocumentScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(38.dp)
                    )
                    Text(
                        text = "Detect Fillable Fields with OCR",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Tap Detect Page ${currentPageIndex + 1} (OCR) to run on-device ML Kit text recognition and geometry analysis. Detected text boxes, dates, emails, signatures, and checkboxes can be filled and saved as interactive PDF AcroForm fields.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(detectedFormFields, key = { it.id }) { field ->
                DetectedFormFieldCard(
                    field = field,
                    onLocate = { onLocateDetectedField(field) },
                    onValueChange = { newVal -> onUpdateDetectedField(field.id, newVal, null) },
                    onCheckedChange = { checked ->
                        onUpdateDetectedField(field.id, if (checked) "1" else "0", checked)
                    },
                    onDelete = { onDeleteDetectedField(field.id) }
                )
            }
        }
    }
}
