package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DynamicForm
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.XfaEngine
import com.example.model.XfaFieldType
import com.example.model.XfaFormField
import com.example.model.XfaFormSection
import com.example.model.XfaInspectionResult
import com.example.ui.theme.StudioMonoFamily

private sealed interface SectionRenderBlock {
    data class SingleField(val field: XfaFormField) : SectionRenderBlock
    data class RepeatingGroup(
        val groupPath: String,
        val groupName: String,
        val maxOccurs: Int,
        val rows: List<Pair<Int, List<XfaFormField>>>
    ) : SectionRenderBlock
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XfaInteractiveFormView(
    inspection: XfaInspectionResult,
    fields: List<XfaFormField>,
    onFieldsChange: (List<XfaFormField>) -> Unit,
    onSaveXfa: (List<XfaFormField>) -> Unit,
    onFlattenToStandardPdf: ((List<XfaFormField>) -> Unit)? = null,
    isSaving: Boolean = false,
    showHeaderActions: Boolean = true,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember(inspection.formTitle) { mutableStateOf("") }
    // 0 = All, 1 = Required, 2 = Calculated
    var filterMode by remember(inspection.formTitle) { mutableIntStateOf(0) }

    val requiredFields = remember(fields) { fields.filter { it.required } }
    val completedRequired = remember(requiredFields) {
        requiredFields.count { f ->
            if (f.fieldType == XfaFieldType.CHECKBOX) {
                XfaEngine.isCheckboxChecked(f.value, f.checkedValue)
            } else {
                f.value.isNotBlank()
            }
        }
    }
    val calculatedCount = remember(fields) { fields.count { it.isCalculated } }

    val filteredFields = remember(fields, searchQuery, filterMode) {
        val q = searchQuery.trim()
        fields.filter { f ->
            val matchesFilter = when (filterMode) {
                1 -> f.required
                2 -> f.isCalculated
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                f.caption.contains(q, ignoreCase = true) ||
                f.sectionTitle.contains(q, ignoreCase = true) ||
                f.value.contains(q, ignoreCase = true) ||
                f.name.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val sectionsToRender = remember(inspection.sections, filteredFields) {
        val bySection = filteredFields.groupBy { it.sectionId }
        val ordered = mutableListOf<Pair<XfaFormSection, List<XfaFormField>>>()
        val seenIds = mutableSetOf<String>()
        for (sec in inspection.sections) {
            val secFields = bySection[sec.id].orEmpty()
            if (secFields.isNotEmpty()) {
                ordered += sec to secFields
                seenIds += sec.id
            }
        }
        for ((secId, secFields) in bySection) {
            if (secId !in seenIds && secFields.isNotEmpty()) {
                val first = secFields.first()
                ordered += XfaFormSection(
                    id = secId,
                    title = first.sectionTitle,
                    repeatingGroupPath = first.repeatingGroupPath,
                    repeatingGroupName = first.repeatingGroupName,
                    canRepeat = first.repeatingGroupPath != null,
                    maxOccurs = first.maxOccurs
                ) to secFields
            }
        }
        ordered
    }

    fun updateFieldValue(fieldId: String, newValue: String) {
        val updated = fields.map { f ->
            if (f.id == fieldId) f.copy(value = newValue) else f
        }
        onFieldsChange(XfaEngine.evaluateCalculations(updated))
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("xfa_interactive_form_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Dynamic XFA Status & Form Summary Banner
        item(key = "xfa_banner") {
            XfaFormSummaryBanner(
                inspection = inspection,
                totalFieldCount = fields.size,
                requiredTotal = requiredFields.size,
                requiredCompleted = completedRequired,
                calculatedCount = calculatedCount,
                isSaving = isSaving,
                showActions = showHeaderActions,
                onSaveXfa = { onSaveXfa(fields) },
                onFlattenToStandardPdf = onFlattenToStandardPdf?.let { cb -> { cb(fields) } }
            )
        }

        // Search & Quick Filters
        if (fields.size > 4) {
            item(key = "xfa_search_bar") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search fields or sections...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                }
                            }
                        } else null,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("xfa_search_input")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = filterMode == 0,
                                onClick = { filterMode = 0 },
                                label = { Text("All (${fields.size})") },
                                modifier = Modifier.testTag("xfa_filter_all")
                            )
                        }
                        if (requiredFields.isNotEmpty()) {
                            item {
                                FilterChip(
                                    selected = filterMode == 1,
                                    onClick = { filterMode = 1 },
                                    label = { Text("Required ($completedRequired/${requiredFields.size})") },
                                    modifier = Modifier.testTag("xfa_filter_required")
                                )
                            }
                        }
                        if (calculatedCount > 0) {
                            item {
                                FilterChip(
                                    selected = filterMode == 2,
                                    onClick = { filterMode = 2 },
                                    label = { Text("Auto-Calc ($calculatedCount)") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Calculate,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("xfa_filter_calc")
                                )
                            }
                        }
                    }
                }
            }
        }

        if (sectionsToRender.isEmpty()) {
            item(key = "xfa_empty") {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                ) {
                    Text(
                        text = if (fields.isEmpty()) {
                            "XFA packet detected, but no interactive <field> elements were found in <template>. Switch to XML to inspect or edit directly."
                        } else {
                            "No XFA fields match \"$searchQuery\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(sectionsToRender, key = { it.first.id }) { (section, secFields) ->
                XfaSectionCard(
                    section = section,
                    sectionFields = secFields,
                    onValueChange = ::updateFieldValue,
                    onAddRepeatingRow = { groupPath ->
                        onFieldsChange(XfaEngine.addRepeatingRow(fields, groupPath))
                    },
                    onRemoveRepeatingRow = { groupPath, instanceIdx ->
                        onFieldsChange(XfaEngine.removeRepeatingRow(fields, groupPath, instanceIdx))
                    }
                )
            }
        }

        // Bottom Action Footer for long forms
        if (fields.isNotEmpty() && showHeaderActions) {
            item(key = "xfa_bottom_actions") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onSaveXfa(fields) },
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("xfa_bottom_save_btn")
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save XFA Data")
                        }
                        if (onFlattenToStandardPdf != null) {
                            FilledTonalButton(
                                onClick = { onFlattenToStandardPdf(fields) },
                                enabled = !isSaving,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("xfa_bottom_flatten_btn")
                            ) {
                                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Flatten PDF")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun XfaFormSummaryBanner(
    inspection: XfaInspectionResult,
    totalFieldCount: Int,
    requiredTotal: Int,
    requiredCompleted: Int,
    calculatedCount: Int,
    isSaving: Boolean,
    showActions: Boolean,
    onSaveXfa: () -> Unit,
    onFlattenToStandardPdf: (() -> Unit)?
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), MaterialTheme.shapes.large)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DynamicForm,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = inspection.formTitle.ifBlank { "Interactive XFA Form" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${inspection.xfaPresence.label} • ${inspection.packetStorageMode}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (inspection.isDynamicShellOnly) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Adobe LiveCycle Dynamic XFA detected (static page shows \"Please wait...\"). Rendered natively from XFA <template> & <datasets> with live FormCalc totals.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    SummaryChip("$totalFieldCount Fields")
                }
                if (requiredTotal > 0) {
                    item {
                        val allDone = requiredCompleted == requiredTotal
                        SummaryChip(
                            text = if (allDone) "All $requiredTotal Required Filled" else "$requiredCompleted/$requiredTotal Required",
                            highlighted = allDone
                        )
                    }
                }
                if (calculatedCount > 0) {
                    item {
                        SummaryChip("$calculatedCount FormCalc")
                    }
                }
            }

            if (showActions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onSaveXfa,
                        enabled = !isSaving && totalFieldCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("xfa_banner_save_btn")
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Write XFA")
                    }
                    if (onFlattenToStandardPdf != null) {
                        OutlinedButton(
                            onClick = onFlattenToStandardPdf,
                            enabled = !isSaving && totalFieldCount > 0,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("xfa_banner_flatten_btn")
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Flatten PDF")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryChip(text: String, highlighted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (highlighted) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun XfaSectionCard(
    section: XfaFormSection,
    sectionFields: List<XfaFormField>,
    onValueChange: (fieldId: String, value: String) -> Unit,
    onAddRepeatingRow: (groupPath: String) -> Unit,
    onRemoveRepeatingRow: (groupPath: String, instanceIndex: Int) -> Unit
) {
    val renderBlocks = remember(sectionFields) { groupFieldsIntoRenderBlocks(sectionFields) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .testTag("xfa_section_${section.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (section.instructions.isNotBlank()) {
                    Text(
                        text = section.instructions,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            for (block in renderBlocks) {
                when (block) {
                    is SectionRenderBlock.SingleField -> {
                        XfaFieldInputControl(
                            field = block.field,
                            onValueChange = { onValueChange(block.field.id, it) }
                        )
                    }
                    is SectionRenderBlock.RepeatingGroup -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val canRemove = block.rows.size > 1
                            val canAdd = block.maxOccurs == -1 || block.rows.size < block.maxOccurs

                            for ((instIdx, rowFields) in block.rows) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("xfa_repeat_row_${block.groupName}_$instIdx")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${block.groupName} #${instIdx + 1}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            if (canRemove) {
                                                IconButton(
                                                    onClick = { onRemoveRepeatingRow(block.groupPath, instIdx) },
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("xfa_remove_row_${block.groupName}_$instIdx")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.DeleteOutline,
                                                        contentDescription = "Remove ${block.groupName} #${instIdx + 1}",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        for (rf in rowFields) {
                                            XfaFieldInputControl(
                                                field = rf,
                                                onValueChange = { onValueChange(rf.id, it) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (canAdd) {
                                FilledTonalButton(
                                    onClick = { onAddRepeatingRow(block.groupPath) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("xfa_add_row_${block.groupName}")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add ${block.groupName}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun groupFieldsIntoRenderBlocks(fields: List<XfaFormField>): List<SectionRenderBlock> {
    val blocks = mutableListOf<SectionRenderBlock>()
    var i = 0
    while (i < fields.size) {
        val f = fields[i]
        val grpPath = f.repeatingGroupPath
        if (grpPath == null) {
            blocks += SectionRenderBlock.SingleField(f)
            i++
        } else {
            val grouped = mutableListOf<XfaFormField>()
            while (i < fields.size && fields[i].repeatingGroupPath == grpPath) {
                grouped += fields[i]
                i++
            }
            val rowsByIndex = grouped
                .groupBy { it.instanceIndex }
                .toSortedMap()
                .entries
                .map { it.key to it.value }
            blocks += SectionRenderBlock.RepeatingGroup(
                groupPath = grpPath,
                groupName = f.repeatingGroupName ?: "Row",
                maxOccurs = f.maxOccurs,
                rows = rowsByIndex
            )
        }
    }
    return blocks
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XfaFieldInputControl(
    field: XfaFormField,
    onValueChange: (String) -> Unit
) {
    val containerColor = if (field.isCalculated) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (field.isCalculated) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(containerColor)
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                } else {
                    Modifier
                }
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = field.caption,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (field.required) {
                    Text(
                        text = "*",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (field.isCalculated) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            ) {
                Text(
                    text = if (field.isCalculated) "Auto-Calc" else field.fieldType.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (field.isCalculated) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        if (field.tooltip.isNotBlank()) {
            Text(
                text = field.tooltip,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when {
            field.fieldType == XfaFieldType.CHECKBOX -> {
                val checked = XfaEngine.isCheckboxChecked(field.value, field.checkedValue)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !field.readOnly) {
                            onValueChange(if (checked) field.uncheckedValue else field.checkedValue)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        enabled = !field.readOnly,
                        onCheckedChange = { isChecked ->
                            onValueChange(if (isChecked) field.checkedValue else field.uncheckedValue)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("xfa_checkbox_${field.name}_${field.instanceIndex}")
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (checked) "Selected (${field.checkedValue})" else "Unchecked (${field.uncheckedValue})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            field.fieldType == XfaFieldType.RADIO && field.options.isNotEmpty() -> {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    field.options.forEachIndexed { idx, optVal ->
                        val label = field.optionLabels.getOrNull(idx).orEmpty().ifBlank { optVal }
                        val selected = field.value.equals(optVal, ignoreCase = true) ||
                            field.value.equals(label, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !field.readOnly) { onValueChange(optVal) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                enabled = !field.readOnly,
                                onClick = { onValueChange(optVal) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("xfa_radio_${field.name}_$idx")
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            field.fieldType == XfaFieldType.CHOICE && field.options.isNotEmpty() -> {
                var expanded by remember { mutableStateOf(false) }
                val selectedIdx = field.options.indexOfFirst { it.equals(field.value, ignoreCase = true) }
                val displayedLabel = if (selectedIdx >= 0) {
                    field.optionLabels.getOrNull(selectedIdx).orEmpty().ifBlank { field.value }
                } else {
                    field.value
                }

                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { if (!field.readOnly) expanded = !expanded }
                ) {
                    OutlinedTextField(
                        value = displayedLabel,
                        onValueChange = {},
                        readOnly = true,
                        enabled = !field.readOnly,
                        placeholder = { Text("Select option") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .testTag("xfa_choice_${field.name}_${field.instanceIndex}")
                    )
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        field.options.forEachIndexed { idx, boundVal ->
                            val label = field.optionLabels.getOrNull(idx).orEmpty().ifBlank { boundVal }
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(label)
                                        if (boundVal != label) {
                                            Text(
                                                text = boundVal,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onValueChange(boundVal)
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }

            else -> {
                val keyboardType = when (field.fieldType) {
                    XfaFieldType.NUMERIC -> KeyboardType.Decimal
                    XfaFieldType.DATE -> KeyboardType.Ascii
                    else -> KeyboardType.Text
                }
                OutlinedTextField(
                    value = field.value,
                    onValueChange = { if (!field.readOnly) onValueChange(it) },
                    readOnly = field.readOnly,
                    singleLine = !field.isMultiline,
                    minLines = if (field.isMultiline) 3 else 1,
                    maxLines = if (field.isMultiline) 6 else 1,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    placeholder = {
                        Text(
                            when (field.fieldType) {
                                XfaFieldType.DATE -> "YYYY-MM-DD"
                                XfaFieldType.NUMERIC -> "0.00"
                                else -> "Enter ${field.caption.lowercase()}"
                            }
                        )
                    },
                    leadingIcon = when {
                        field.isCalculated -> {
                            { Icon(Icons.Outlined.Calculate, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        }
                        field.fieldType == XfaFieldType.DATE -> {
                            { Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        }
                        else -> null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("xfa_input_${field.name}_${field.instanceIndex}")
                )
            }
        }

        if (field.isCalculated && field.calculateScript.isNotBlank()) {
            Text(
                text = "FormCalc: ${field.calculateScript.lines().last().trim()}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = StudioMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
