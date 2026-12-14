package io.github.venompool888.fluidcapsule.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.shizuku.SensitiveNotificationGrantManager
import io.github.venompool888.fluidcapsule.shizuku.ShizukuAvailability
import io.github.venompool888.fluidcapsule.ui.components.StatusBadge
import io.github.venompool888.fluidcapsule.ui.components.StatusTone
import io.github.venompool888.fluidcapsule.ui.components.TonalSectionCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensitiveNotificationAuthDialog(
    sensitiveGranted: Boolean,
    shizukuAvailability: ShizukuAvailability,
    shizukuGrantInProgress: Boolean,
    onGrantViaShizuku: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onOpenShizukuWebsite: () -> Unit,
    onCopyAdbCommand: (String) -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onRefreshStatus: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val adbCommand = remember { SensitiveNotificationGrantManager.buildAdbGrantCommand() }

    AlertDialog(
        onDismissRequest = {
            if (!shizukuGrantInProgress) {
                onDismiss()
            }
        },
        title = { Text(stringResource(R.string.sensitive_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.sensitive_dialog_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )

                if (sensitiveGranted) {
                    StatusBadge(
                        text = stringResource(R.string.sensitive_dialog_badge_granted),
                        tone = StatusTone.SUCCESS,
                        leadingDot = true,
                    )
                }

                // Path 1: No PC - Shizuku one-tap grant
                TonalSectionCard(
                    containerColor = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.sensitive_dialog_shizuku_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        when (shizukuAvailability) {
                            ShizukuAvailability.READY -> {
                                Text(
                                    text = stringResource(R.string.sensitive_dialog_shizuku_ready_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = onGrantViaShizuku,
                                    enabled = !shizukuGrantInProgress,
                                ) {
                                    Text(
                                        stringResource(
                                            if (shizukuGrantInProgress) {
                                                R.string.sensitive_dialog_shizuku_granting
                                            } else {
                                                R.string.sensitive_dialog_shizuku_grant_btn
                                            },
                                        ),
                                    )
                                }
                            }

                            ShizukuAvailability.PERMISSION_REQUIRED -> {
                                Text(
                                    text = stringResource(R.string.sensitive_dialog_shizuku_perm_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = onGrantViaShizuku,
                                    enabled = !shizukuGrantInProgress,
                                ) {
                                    Text(
                                        stringResource(
                                            if (shizukuGrantInProgress) {
                                                R.string.sensitive_dialog_shizuku_granting
                                            } else {
                                                R.string.sensitive_dialog_shizuku_perm_btn
                                            },
                                        ),
                                    )
                                }
                            }

                            ShizukuAvailability.NOT_RUNNING -> {
                                Text(
                                    text = stringResource(R.string.sensitive_dialog_shizuku_not_running),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    FilledTonalButton(onClick = onOpenShizukuApp) {
                                        Text(stringResource(R.string.sensitive_dialog_open_shizuku))
                                    }
                                    TextButton(onClick = onRefreshStatus) {
                                        Text(stringResource(R.string.sensitive_dialog_recheck))
                                    }
                                }
                            }

                            ShizukuAvailability.NOT_INSTALLED -> {
                                Text(
                                    text = stringResource(R.string.sensitive_dialog_shizuku_missing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    FilledTonalButton(onClick = onOpenShizukuWebsite) {
                                        Text(stringResource(R.string.sensitive_dialog_get_shizuku))
                                    }
                                    TextButton(onClick = onRefreshStatus) {
                                        Text(stringResource(R.string.sensitive_dialog_recheck))
                                    }
                                }
                            }

                            ShizukuAvailability.UNSUPPORTED_VERSION -> {
                                Text(
                                    text = stringResource(R.string.sensitive_dialog_shizuku_old),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    FilledTonalButton(onClick = onOpenShizukuWebsite) {
                                        Text(stringResource(R.string.sensitive_dialog_update_shizuku))
                                    }
                                    TextButton(onClick = onRefreshStatus) {
                                        Text(stringResource(R.string.sensitive_dialog_recheck))
                                    }
                                }
                            }
                        }
                    }
                }

                // Path 2: With PC - One-time ADB command
                TonalSectionCard(
                    containerColor = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.sensitive_dialog_adb_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.sensitive_dialog_adb_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.surfaceContainerLowest,
                        ) {
                            SelectionContainer {
                                Text(
                                    text = adbCommand,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp),
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilledTonalButton(onClick = { onCopyAdbCommand(adbCommand) }) {
                                Text(stringResource(R.string.sensitive_dialog_copy_adb))
                            }
                            TextButton(onClick = onOpenDeveloperOptions) {
                                Text(stringResource(R.string.sensitive_dialog_dev_options))
                            }
                            TextButton(onClick = onOpenAppDetails) {
                                Text(stringResource(R.string.sensitive_dialog_app_info))
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onRefreshStatus,
                enabled = !shizukuGrantInProgress,
            ) {
                Text(stringResource(R.string.sensitive_dialog_refresh))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        },
    )
}
