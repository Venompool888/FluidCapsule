package io.github.venompool888.fluidcapsule.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.settings.SettingsBackupImportMode
import io.github.venompool888.fluidcapsule.ui.state.SettingsBackupUiState

@Composable
fun BackupExportPassphraseDialog(
    onConfirm: (CharArray?) -> Unit,
    onDismiss: () -> Unit,
) {
    // Keep passphrases strictly in-memory via remember (never rememberSaveable).
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    val hasPassphrase = passphrase.isNotEmpty()
    val mismatch = hasPassphrase && confirmPassphrase != passphrase
    val canConfirm = !mismatch

    AlertDialog(
        onDismissRequest = {
            passphrase = ""
            confirmPassphrase = ""
            onDismiss()
        },
        title = { Text(stringResource(R.string.backup_passphrase_export_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_passphrase_export_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.backup_passphrase_label)) },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        TextButton(onClick = { visible = !visible }) {
                            Text(
                                stringResource(
                                    if (visible) R.string.backup_passphrase_hide else R.string.backup_passphrase_show,
                                ),
                            )
                        }
                    },
                )
                if (hasPassphrase) {
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = { confirmPassphrase = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = mismatch,
                        label = { Text(stringResource(R.string.backup_passphrase_confirm_label)) },
                        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        supportingText = if (mismatch) {
                            { Text(stringResource(R.string.backup_passphrase_mismatch)) }
                        } else {
                            null
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = {
                    val chars = passphrase.takeIf { it.isNotEmpty() }?.toCharArray()
                    passphrase = ""
                    confirmPassphrase = ""
                    try {
                        onConfirm(chars)
                    } finally {
                        chars?.fill('\u0000')
                    }
                },
            ) {
                Text(
                    stringResource(
                        if (hasPassphrase) {
                            R.string.backup_passphrase_export_encrypted_confirm
                        } else {
                            R.string.backup_passphrase_export_plain_confirm
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    passphrase = ""
                    confirmPassphrase = ""
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
fun BackupPassphraseUnlockDialog(
    bodyText: String,
    wrongPassphrase: Boolean,
    onSubmit: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    // Keep passphrases strictly in-memory via remember (never rememberSaveable).
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {
            passphrase = ""
            onDismiss()
        },
        title = { Text(stringResource(R.string.backup_passphrase_unlock_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = wrongPassphrase,
                    label = { Text(stringResource(R.string.backup_passphrase_label)) },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        TextButton(onClick = { visible = !visible }) {
                            Text(
                                stringResource(
                                    if (visible) R.string.backup_passphrase_hide else R.string.backup_passphrase_show,
                                ),
                            )
                        }
                    },
                    supportingText = if (wrongPassphrase) {
                        { Text(stringResource(R.string.backup_passphrase_wrong)) }
                    } else {
                        null
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = passphrase.isNotEmpty(),
                onClick = {
                    val chars = passphrase.toCharArray()
                    passphrase = ""
                    try {
                        onSubmit(chars)
                    } finally {
                        chars.fill('\u0000')
                    }
                },
            ) {
                Text(stringResource(R.string.backup_passphrase_unlock_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    passphrase = ""
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
fun SettingsBackupPreviewDialog(
    state: SettingsBackupUiState.Preview,
    onSelectMode: (SettingsBackupImportMode) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val preview = state.preview
    val modeChoices = listOf(
        SettingsBackupImportMode.MERGE to stringResource(R.string.settings_backup_mode_merge),
        SettingsBackupImportMode.REPLACE to stringResource(R.string.settings_backup_mode_replace),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_backup_import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(
                        R.string.settings_backup_preview_meta,
                        preview.appVersion.ifBlank { "?" },
                        preview.whitelistedPackageCount,
                        preview.appRuleCount,
                    ) + if (state.encrypted) {
                        stringResource(R.string.history_transfer_preview_encrypted_note)
                    } else {
                        ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modeChoices.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = state.mode == mode,
                            onClick = { onSelectMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = modeChoices.size,
                            ),
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                Text(
                    text = stringResource(
                        if (state.mode == SettingsBackupImportMode.MERGE) {
                            R.string.settings_backup_mode_merge_hint
                        } else {
                            R.string.settings_backup_mode_replace_hint
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val diffText = if (state.mode == SettingsBackupImportMode.MERGE) {
                    stringResource(
                        R.string.settings_backup_preview_diff_merge,
                        preview.newWhitelistedPackageCount,
                        preview.newAppRuleCount,
                        preview.updatedAppRuleCount,
                    )
                } else {
                    stringResource(
                        R.string.settings_backup_preview_diff_replace,
                        preview.newWhitelistedPackageCount,
                        preview.removedWhitelistedPackageCount,
                        preview.newAppRuleCount + preview.updatedAppRuleCount,
                        preview.removedAppRuleCount,
                    )
                }
                Text(
                    text = diffText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.mode == SettingsBackupImportMode.REPLACE) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.settings_backup_import_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
