package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AnnotationToolType

private data class FloatingAnnotationOption(
    val tool: AnnotationToolType,
    val label: String,
    val gestureHint: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
    val tag: String
)

/**
 * Expandable Material 3 Floating Action Menu (Speed-Dial FAB) overlaid on the PDF viewport
 * for quick one-thumb activation of Highlighter, Strike-Through, and Text Comment touch gestures.
 */
@Composable
fun FloatingAnnotationMenu(
    selectedTool: AnnotationToolType,
    onSelectTool: (AnnotationToolType) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "pdf"
) {
    var expanded by remember { mutableStateOf(false) }

    val options = remember {
        listOf(
            FloatingAnnotationOption(
                tool = AnnotationToolType.HIGHLIGHT,
                label = "Highlighter",
                gestureHint = "Drag or tap text",
                icon = Icons.Outlined.BorderColor,
                containerColor = Color(0xFFFFE57F),
                contentColor = Color(0xFF2B2100),
                tag = "highlight"
            ),
            FloatingAnnotationOption(
                tool = AnnotationToolType.STRIKETHROUGH,
                label = "Strike-Through",
                gestureHint = "Drag across text",
                icon = Icons.Outlined.StrikethroughS,
                containerColor = Color(0xFFFFDAD6),
                contentColor = Color(0xFF7A1C16),
                tag = "strikethrough"
            ),
            FloatingAnnotationOption(
                tool = AnnotationToolType.NOTE,
                label = "Text Comment",
                gestureHint = "Tap page to place",
                icon = Icons.Outlined.AddComment,
                containerColor = Color(0xFFD1F2E4),
                contentColor = Color(0xFF0E4433),
                tag = "comment"
            )
        )
    }

    val activeQuickOption = options.firstOrNull { it.tool == selectedTool }
    val fabRotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "fab_rotation"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ),
            exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                )
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectedTool != AnnotationToolType.PAN) {
                    FloatingMenuActionRow(
                        label = "Pan / Zoom",
                        subtitle = "Exit annotation mode",
                        icon = Icons.Outlined.PanTool,
                        selected = false,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        testTagName = "${tagPrefix}_fab_action_pan",
                        onClick = {
                            onSelectTool(AnnotationToolType.PAN)
                            expanded = false
                        }
                    )
                }

                options.forEach { opt ->
                    val isSelected = selectedTool == opt.tool
                    FloatingMenuActionRow(
                        label = opt.label,
                        subtitle = opt.gestureHint,
                        icon = opt.icon,
                        selected = isSelected,
                        containerColor = opt.containerColor,
                        contentColor = opt.contentColor,
                        testTagName = "${tagPrefix}_fab_action_${opt.tag}",
                        onClick = {
                            onSelectTool(opt.tool)
                            expanded = false
                        }
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Active gesture indicator chip when an annotation mode is turned on
            AnimatedVisibility(
                visible = !expanded && selectedTool != AnnotationToolType.PAN,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val pillTitle = when (selectedTool) {
                    AnnotationToolType.HIGHLIGHT -> "Highlighter"
                    AnnotationToolType.FREEHAND_HIGHLIGHT -> "Marker"
                    AnnotationToolType.STRIKETHROUGH -> "Strike-Through"
                    AnnotationToolType.NOTE -> "Text Comment"
                    AnnotationToolType.INK -> "Draw"
                    AnnotationToolType.FREETEXT -> "Text Box"
                    else -> selectedTool.label
                }
                val pillHint = when (selectedTool) {
                    AnnotationToolType.HIGHLIGHT -> "Drag or tap text"
                    AnnotationToolType.STRIKETHROUGH -> "Drag across text"
                    AnnotationToolType.NOTE, AnnotationToolType.FREETEXT -> "Tap page to place"
                    else -> "Drag on page"
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onSelectTool(AnnotationToolType.PAN) }
                        .testTag("${tagPrefix}_active_gesture_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column {
                            Text(
                                text = pillTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = pillHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Exit $pillTitle mode",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(4.dp)
                            )
                        }
                    }
                }
            }

            // Primary Floating Action Button
            FloatingActionButton(
                onClick = { expanded = !expanded },
                containerColor = if (expanded) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    activeQuickOption?.containerColor ?: MaterialTheme.colorScheme.primary
                },
                contentColor = if (expanded) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    activeQuickOption?.contentColor ?: MaterialTheme.colorScheme.onPrimary
                },
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${tagPrefix}_annotation_fab")
            ) {
                if (!expanded && activeQuickOption != null) {
                    Icon(
                        imageVector = activeQuickOption.icon,
                        contentDescription = "Open annotation menu (${activeQuickOption.label} active)"
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = if (expanded) "Close annotation menu" else "Open annotation menu",
                        modifier = Modifier.rotate(fabRotation)
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingMenuActionRow(
    label: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    containerColor: Color,
    contentColor: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            shadowElevation = 3.dp,
            border = BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = containerColor,
            contentColor = contentColor,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
