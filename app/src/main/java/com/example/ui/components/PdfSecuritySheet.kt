package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.NoEncryption
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.PdfEncryptionStrength
import com.example.model.PdfProtectOptions
import com.example.model.PdfSecurityActionResult
import com.example.model.PdfSecurityStatus
import com.example.model.WorkspaceDocument

private enum class ProtectedManageMode(val label: String) {
    REMOVE("Remove Password"),
    CHANGE("Change Password")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfSecuritySheet(
    document: WorkspaceDocument,
    status: PdfSecurityStatus?,
    isInspecting: Boolean,
    isProcessing: Boolean,
    errorMessage: String?,
    actionResult: PdfSecurityActionResult?,
    onApplyOpenPassword: (options: PdfProtectOptions, currentPassword: String?, saveAsCopy: Boolean) -> Unit,
    onRemoveOpenPassword: (currentPassword: String?, saveAsCopy: Boolean) -> Unit,
    onLockSessionNow: () -> Unit,
    onShareResult: (PdfSecurityActionResult) -> Unit,
    onExportResultToDevice: (PdfSecurityActionResult) -> Unit,
    onClearError: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var newPassword by remember(document.id, status?.isEncrypted) { mutableStateOf("") }
    var confirmPassword by remember(document.id, status?.isEncrypted) { mutableStateOf("") }
    var currentPassword by remember(document.id, status?.isEncrypted) { mutableStateOf("") }
    var ownerPassword by remember(document.id, status?.isEncrypted) { mutableStateOf("") }

    var showNewPwd by remember { mutableStateOf(false) }
    var showConfirmPwd by remember { mutableStateOf(false) }
    var showCurrentPwd by remember { mutableStateOf(false) }
    var showOwnerPwd by remember { mutableStateOf(false) }

    var strength by remember(document.id) { mutableStateOf(PdfEncryptionStrength.AES_256) }
    var showPermissions by remember(document.id) { mutableStateOf(false) }
    var allowPrinting by remember(document.id) { mutableStateOf(true) }
    var allowCopying by remember(document.id) { mutableStateOf(true) }
    var allowModifying by remember(document.id) { mutableStateOf(true) }
    var allowAnnotations by remember(document.id) { mutableStateOf(true) }

    var manageMode by remember(document.id, status?.isEncrypted) {
        mutableStateOf(ProtectedManageMode.REMOVE)
    }

    val isProtected = status?.isEncrypted == true || document.isPasswordProtected
    val isUnlockedInSession = status?.isUnlockedInSession == true

    ModalBottomSheet(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isProtected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Icon(
                            imageVector = if (isProtected) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            contentDescription = null,
                            tint = if (isProtected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier
                                .padding(10.dp)
                                .size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "PDF Security & Password",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = document.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_security_sheet_btn")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close PDF security sheet")
                }
            }

            // Protection Status Card
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (isProtected) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                },
                border = BorderStroke(
                    1.dp,
                    if (isProtected) {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier.fillMaxWidth()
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isProtected) Icons.Outlined.Shield else Icons.Outlined.Security,
                                contentDescription = null,
                                tint = if (isProtected) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when {
                                    isInspecting -> "Checking encryption..."
                                    isProtected -> "Open Password Protected"
                                    else -> "No Open Password Set"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!isInspecting && status != null) {
                            val badgeText = when {
                                status.isEncrypted && status.encryptionKeyLengthBits > 0 ->
                                    "AES-${status.encryptionKeyLengthBits}"
                                status.isEncrypted -> "Encrypted"
                                else -> "Open PDF"
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (status.isEncrypted) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                }
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (status.isEncrypted) {
                                        MaterialTheme.colorScheme.onSecondary
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (isInspecting) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else if (isProtected) {
                        Text(
                            text = if (isUnlockedInSession) {
                                "Unlocked in this session. You can remove or update the open password, or lock the session immediately."
                            } else {
                                "This PDF requires an open password to view or edit. Enter the current password below to remove or update protection."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isUnlockedInSession) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = onLockSessionNow,
                                    enabled = !isProcessing,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("security_lock_session_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Lock Session Now")
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Set an open password with AES encryption so anyone opening this PDF must authenticate first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isProcessing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Inline error banner
            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Main Form: Protected vs Unprotected
            if (!isInspecting) {
                if (isProtected) {
                    // Toggle between Remove Password & Change Password
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ProtectedManageMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = manageMode == mode,
                                onClick = {
                                    manageMode = mode
                                    onClearError()
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = ProtectedManageMode.entries.size
                                ),
                                enabled = !isProcessing,
                                modifier = Modifier.testTag("security_mode_${mode.name.lowercase()}")
                            ) {
                                Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    // Current password input (required when locked; optional override when unlocked in session)
                    PasswordTextField(
                        value = currentPassword,
                        onValueChange = {
                            currentPassword = it
                            onClearError()
                        },
                        label = if (isUnlockedInSession) {
                            "Current Password (optional — verified in session)"
                        } else {
                            "Current Open Password"
                        },
                        visible = showCurrentPwd,
                        onToggleVisibility = { showCurrentPwd = !showCurrentPwd },
                        enabled = !isProcessing,
                        testTag = "security_current_password_input"
                    )

                    if (manageMode == ProtectedManageMode.REMOVE) {
                        val canRemove = !isProcessing && (isUnlockedInSession || currentPassword.isNotEmpty())
                        Button(
                            onClick = {
                                onRemoveOpenPassword(
                                    currentPassword.takeIf { it.isNotEmpty() },
                                    false
                                )
                            },
                            enabled = canRemove,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("security_remove_password_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NoEncryption,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Remove Open Password")
                        }

                        OutlinedButton(
                            onClick = {
                                onRemoveOpenPassword(
                                    currentPassword.takeIf { it.isNotEmpty() },
                                    true
                                )
                            },
                            enabled = canRemove,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("security_save_unlocked_copy_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Save Unlocked Copy to Library")
                        }
                    } else {
                        // Change Password fields
                        SetPasswordFormFields(
                            newPassword = newPassword,
                            onNewPasswordChange = {
                                newPassword = it
                                onClearError()
                            },
                            confirmPassword = confirmPassword,
                            onConfirmPasswordChange = {
                                confirmPassword = it
                                onClearError()
                            },
                            showNewPwd = showNewPwd,
                            onToggleNewPwd = { showNewPwd = !showNewPwd },
                            showConfirmPwd = showConfirmPwd,
                            onToggleConfirmPwd = { showConfirmPwd = !showConfirmPwd },
                            strength = strength,
                            onStrengthChange = { strength = it },
                            showPermissions = showPermissions,
                            onTogglePermissions = { showPermissions = !showPermissions },
                            ownerPassword = ownerPassword,
                            onOwnerPasswordChange = { ownerPassword = it },
                            showOwnerPwd = showOwnerPwd,
                            onToggleOwnerPwd = { showOwnerPwd = !showOwnerPwd },
                            allowPrinting = allowPrinting,
                            onAllowPrintingChange = { allowPrinting = it },
                            allowCopying = allowCopying,
                            onAllowCopyingChange = { allowCopying = it },
                            allowModifying = allowModifying,
                            onAllowModifyingChange = { allowModifying = it },
                            allowAnnotations = allowAnnotations,
                            onAllowAnnotationsChange = { allowAnnotations = it },
                            enabled = !isProcessing
                        )

                        val passwordsValid = newPassword.length >= 4 && newPassword == confirmPassword
                        val hasCurrentAuth = isUnlockedInSession || currentPassword.isNotEmpty()

                        Button(
                            onClick = {
                                onApplyOpenPassword(
                                    PdfProtectOptions(
                                        userPassword = newPassword,
                                        ownerPassword = ownerPassword,
                                        strength = strength,
                                        allowPrinting = allowPrinting,
                                        allowCopyingText = allowCopying,
                                        allowModifying = allowModifying,
                                        allowAnnotations = allowAnnotations
                                    ),
                                    currentPassword.takeIf { it.isNotEmpty() },
                                    false
                                )
                            },
                            enabled = !isProcessing && passwordsValid && hasCurrentAuth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("security_change_password_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Update Open Password")
                        }
                    }
                } else {
                    // Unprotected -> Set Open Password
                    SetPasswordFormFields(
                        newPassword = newPassword,
                        onNewPasswordChange = {
                            newPassword = it
                            onClearError()
                        },
                        confirmPassword = confirmPassword,
                        onConfirmPasswordChange = {
                            confirmPassword = it
                            onClearError()
                        },
                        showNewPwd = showNewPwd,
                        onToggleNewPwd = { showNewPwd = !showNewPwd },
                        showConfirmPwd = showConfirmPwd,
                        onToggleConfirmPwd = { showConfirmPwd = !showConfirmPwd },
                        strength = strength,
                        onStrengthChange = { strength = it },
                        showPermissions = showPermissions,
                        onTogglePermissions = { showPermissions = !showPermissions },
                        ownerPassword = ownerPassword,
                        onOwnerPasswordChange = { ownerPassword = it },
                        showOwnerPwd = showOwnerPwd,
                        onToggleOwnerPwd = { showOwnerPwd = !showOwnerPwd },
                        allowPrinting = allowPrinting,
                        onAllowPrintingChange = { allowPrinting = it },
                        allowCopying = allowCopying,
                        onAllowCopyingChange = { allowCopying = it },
                        allowModifying = allowModifying,
                        onAllowModifyingChange = { allowModifying = it },
                        allowAnnotations = allowAnnotations,
                        onAllowAnnotationsChange = { allowAnnotations = it },
                        enabled = !isProcessing
                    )

                    val passwordsValid = newPassword.length >= 4 && newPassword == confirmPassword
                    val options = PdfProtectOptions(
                        userPassword = newPassword,
                        ownerPassword = ownerPassword,
                        strength = strength,
                        allowPrinting = allowPrinting,
                        allowCopyingText = allowCopying,
                        allowModifying = allowModifying,
                        allowAnnotations = allowAnnotations
                    )

                    Button(
                        onClick = { onApplyOpenPassword(options, null, false) },
                        enabled = !isProcessing && passwordsValid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("security_set_password_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Set Open Password")
                    }

                    OutlinedButton(
                        onClick = { onApplyOpenPassword(options, null, true) },
                        enabled = !isProcessing && passwordsValid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("security_save_protected_copy_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Save Protected Copy to Library")
                    }
                }
            }

            // Result card with Share / Save to Device
            AnimatedVisibility(
                visible = actionResult != null && !isProcessing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                actionResult?.let { res ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("security_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = res.summaryMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onShareResult(res) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("security_share_result_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share PDF")
                                }

                                OutlinedButton(
                                    onClick = { onExportResultToDevice(res) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("security_export_result_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FileDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save to Device")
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
private fun SetPasswordFormFields(
    newPassword: String,
    onNewPasswordChange: (String) -> Unit,
    confirmPassword: String,
    onConfirmPasswordChange: (String) -> Unit,
    showNewPwd: Boolean,
    onToggleNewPwd: () -> Unit,
    showConfirmPwd: Boolean,
    onToggleConfirmPwd: () -> Unit,
    strength: PdfEncryptionStrength,
    onStrengthChange: (PdfEncryptionStrength) -> Unit,
    showPermissions: Boolean,
    onTogglePermissions: () -> Unit,
    ownerPassword: String,
    onOwnerPasswordChange: (String) -> Unit,
    showOwnerPwd: Boolean,
    onToggleOwnerPwd: () -> Unit,
    allowPrinting: Boolean,
    onAllowPrintingChange: (Boolean) -> Unit,
    allowCopying: Boolean,
    onAllowCopyingChange: (Boolean) -> Unit,
    allowModifying: Boolean,
    onAllowModifyingChange: (Boolean) -> Unit,
    allowAnnotations: Boolean,
    onAllowAnnotationsChange: (Boolean) -> Unit,
    enabled: Boolean
) {
    val mismatch = confirmPassword.isNotEmpty() && confirmPassword != newPassword
    val tooShort = newPassword.isNotEmpty() && newPassword.length < 4

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PasswordTextField(
            value = newPassword,
            onValueChange = onNewPasswordChange,
            label = "New Open Password (min 4 characters)",
            visible = showNewPwd,
            onToggleVisibility = onToggleNewPwd,
            enabled = enabled,
            isError = tooShort,
            supportingText = if (tooShort) "Use at least 4 characters." else null,
            testTag = "security_new_password_input"
        )

        if (newPassword.isNotEmpty()) {
            PasswordStrengthIndicator(password = newPassword)
        }

        PasswordTextField(
            value = confirmPassword,
            onValueChange = onConfirmPasswordChange,
            label = "Confirm Open Password",
            visible = showConfirmPwd,
            onToggleVisibility = onToggleConfirmPwd,
            enabled = enabled,
            isError = mismatch,
            supportingText = if (mismatch) "Passwords do not match." else null,
            testTag = "security_confirm_password_input"
        )

        // Encryption Strength Selector
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Encryption Standard",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PdfEncryptionStrength.entries.forEach { item ->
                    val selected = strength == item
                    Card(
                        onClick = { onStrengthChange(item) },
                        enabled = enabled,
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("security_strength_${item.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = item.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }

        // Collapsible Permissions & Separate Owner Password
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onTogglePermissions() }
                        .minimumInteractiveComponentSize()
                        .testTag("security_toggle_permissions_btn"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Permissions & Owner Password",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = if (showPermissions) "Hide" else "Optional",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AnimatedVisibility(
                    visible = showPermissions,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        PasswordTextField(
                            value = ownerPassword,
                            onValueChange = onOwnerPasswordChange,
                            label = "Owner Password (optional, defaults to Open Password)",
                            visible = showOwnerPwd,
                            onToggleVisibility = onToggleOwnerPwd,
                            enabled = enabled,
                            testTag = "security_owner_password_input"
                        )

                        PermissionSwitchRow(
                            label = "Allow Printing",
                            checked = allowPrinting,
                            enabled = enabled,
                            onCheckedChange = onAllowPrintingChange,
                            testTag = "security_perm_print"
                        )
                        PermissionSwitchRow(
                            label = "Allow Copying Text & Images",
                            checked = allowCopying,
                            enabled = enabled,
                            onCheckedChange = onAllowCopyingChange,
                            testTag = "security_perm_copy"
                        )
                        PermissionSwitchRow(
                            label = "Allow Editing & Page Changes",
                            checked = allowModifying,
                            enabled = enabled,
                            onCheckedChange = onAllowModifyingChange,
                            testTag = "security_perm_modify"
                        )
                        PermissionSwitchRow(
                            label = "Allow Annotations & Form Filling",
                            checked = allowAnnotations,
                            enabled = enabled,
                            onCheckedChange = onAllowAnnotationsChange,
                            testTag = "security_perm_annotate"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    enabled: Boolean,
    testTag: String,
    isError: Boolean = false,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = isError,
        supportingText = supportingText?.let { msg -> { Text(msg) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(
                onClick = onToggleVisibility,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password"
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
private fun PasswordStrengthIndicator(password: String) {
    val score = remember(password) {
        var pts = 0
        if (password.length >= 6) pts++
        if (password.length >= 10) pts++
        if (password.any { it.isDigit() }) pts++
        if (password.any { it.isUpperCase() } && password.any { it.isLowerCase() }) pts++
        if (password.any { !it.isLetterOrDigit() }) pts++
        pts
    }
    val (label, fraction, color) = when {
        score <= 1 -> Triple("Weak", 0.30f, MaterialTheme.colorScheme.secondary)
        score <= 3 -> Triple("Fair", 0.65f, MaterialTheme.colorScheme.primary)
        else -> Triple("Strong", 1f, MaterialTheme.colorScheme.tertiary)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
private fun PermissionSwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun PdfUnlockDialog(
    document: WorkspaceDocument,
    isVerifying: Boolean,
    errorMessage: String?,
    onUnlock: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember(document.id) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = { Text("Unlock Protected PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "\"${document.displayName}\" is encrypted with an open password. Enter the password to open it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PasswordTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = "Open Password",
                    visible = showPassword,
                    onToggleVisibility = { showPassword = !showPassword },
                    enabled = !isVerifying,
                    isError = !errorMessage.isNullOrBlank(),
                    supportingText = errorMessage,
                    testTag = "unlock_pdf_password_input"
                )
                if (isVerifying) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onUnlock(password) },
                enabled = !isVerifying && password.isNotEmpty(),
                modifier = Modifier.testTag("unlock_pdf_confirm_btn")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isVerifying
            ) {
                Text("Cancel")
            }
        }
    )
}
