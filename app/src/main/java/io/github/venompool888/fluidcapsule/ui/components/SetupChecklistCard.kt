package io.github.venompool888.fluidcapsule.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.RollingNumberText
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.state.DeviceOemHint
import io.github.venompool888.fluidcapsule.ui.state.SystemHealthChecker
import io.github.venompool888.fluidcapsule.ui.state.SystemHealthState
import io.github.venompool888.fluidcapsule.ui.theme.FluidTheme

/**
 * Interactive first-run & sideloaded setup checklist displayed on Overview when core
 * permissions are incomplete. Leads with Android's "Allow restricted settings" unlock step
 * so sideloaded users never hit greyed-out Notification Access or Accessibility switches.
 */
@Composable
fun SetupChecklistCard(
    healthState: SystemHealthState,
    cloudHealthy: Boolean,
    onOpenAppInfo: () -> Unit,
    onOpenNotificationListener: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenSensitiveAuth: () -> Unit,
    onOpenPromotionSettings: () -> Unit,
    onOpenBatteryOptimization: () -> Unit,
    onOpenAllPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    val reducedMotion = rememberReducedMotion()
    val view = LocalView.current
    val oemHint = remember { SystemHealthChecker.resolveDeviceOemHint() }

    val missingCount = SystemHealthState.CORE_CHECK_COUNT - healthState.coreReadyCount
    var expanded by rememberSaveable(cloudHealthy) { mutableStateOf(!cloudHealthy) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
        label = "setup_checklist_chevron",
    )

    val cardBg = if (cloudHealthy) scheme.surfaceContainerLow else semantic.warningContainer.copy(alpha = 0.55f)
    val cardBorder = if (cloudHealthy) {
        scheme.outlineVariant.copy(alpha = 0.45f)
    } else {
        semantic.warning.copy(alpha = 0.35f)
    }
    val headerFg = if (cloudHealthy) scheme.onSurface else semantic.onWarningContainer
    val headerInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        contentColor = headerFg,
        border = BorderStroke(1.dp, cardBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(headerInteraction)
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = LocalIndication.current,
                    ) {
                        view.performTickHaptic()
                        expanded = !expanded
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (cloudHealthy) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = semantic.success,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_warning_amber),
                        contentDescription = null,
                        tint = semantic.warning,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (cloudHealthy) {
                        Text(
                            text = stringResource(R.string.overview_banner_cloud_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val (pendingPrefix, pendingSuffix) = splitFormattedAroundNumber(
                            pluralStringResource(
                                R.plurals.overview_pending_permissions,
                                missingCount,
                                missingCount,
                            ),
                            missingCount.toLong(),
                        )
                        RollingNumberText(
                            number = missingCount,
                            prefix = pendingPrefix,
                            suffix = pendingSuffix,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(
                            if (cloudHealthy) {
                                R.string.overview_banner_cloud_subtitle
                            } else {
                                R.string.setup_guide_header_subtitle
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = headerFg.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_expand_more),
                    contentDescription = stringResource(
                        if (expanded) R.string.setup_guide_collapse else R.string.setup_guide_expand,
                    ),
                    tint = headerFg.copy(alpha = 0.78f),
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = Motion.expandVerticalEnter(reducedMotion),
                exit = Motion.shrinkVerticalExit(reducedMotion),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = headerFg.copy(alpha = 0.14f))

                    // Step 1: Sideloaded APK "Restricted Settings" unlock
                    RestrictedSettingsHighlightBox(
                        unlockedHintDone = healthState.notificationListenerEnabled || healthState.accessibilityKeepAliveEnabled,
                        oemHint = oemHint,
                        onOpenAppInfo = onOpenAppInfo,
                    )

                    // Ordered core permission steps
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.surfaceContainerLow,
                        contentColor = scheme.onSurface,
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.35f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            SetupStepRow(
                                stepNumber = 2,
                                title = stringResource(R.string.settings_perm_listener_title),
                                summary = stringResource(
                                    if (healthState.listenerReady) {
                                        R.string.settings_perm_listener_ready
                                    } else {
                                        R.string.settings_perm_listener_needed
                                    },
                                ),
                                done = healthState.listenerReady,
                                actionLabel = stringResource(
                                    if (healthState.listenerReady) R.string.settings_action_enabled else R.string.settings_action_enable,
                                ),
                                onClick = onOpenNotificationListener,
                            )
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.30f))
                            SetupStepRow(
                                stepNumber = 3,
                                title = stringResource(R.string.settings_perm_post_title),
                                summary = stringResource(
                                    if (healthState.postNotificationsGranted) {
                                        R.string.settings_perm_post_ready
                                    } else {
                                        R.string.settings_perm_post_needed
                                    },
                                ),
                                done = healthState.postNotificationsGranted,
                                actionLabel = stringResource(
                                    if (healthState.postNotificationsGranted) R.string.settings_action_enabled else R.string.settings_action_grant,
                                ),
                                onClick = onRequestPostNotifications,
                            )
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.30f))
                            SetupStepRow(
                                stepNumber = 4,
                                title = stringResource(R.string.settings_perm_sensitive_title),
                                summary = stringResource(
                                    if (healthState.sensitiveNotificationsGranted) {
                                        R.string.settings_perm_sensitive_ready
                                    } else {
                                        R.string.settings_perm_sensitive_needed
                                    },
                                ),
                                done = healthState.sensitiveNotificationsGranted,
                                actionLabel = stringResource(
                                    if (healthState.sensitiveNotificationsGranted) R.string.settings_action_enabled else R.string.settings_action_grant,
                                ),
                                onClick = onOpenSensitiveAuth,
                            )
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.30f))
                            SetupStepRow(
                                stepNumber = 5,
                                title = stringResource(R.string.settings_perm_promoted_title),
                                summary = stringResource(
                                    if (healthState.promotedNotificationsAllowed) {
                                        R.string.settings_perm_promoted_ready
                                    } else {
                                        R.string.settings_perm_promoted_needed
                                    },
                                ),
                                done = healthState.promotedNotificationsAllowed,
                                actionLabel = stringResource(
                                    if (healthState.promotedNotificationsAllowed) R.string.settings_action_allowed else R.string.settings_action_setup,
                                ),
                                onClick = onOpenPromotionSettings,
                            )
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.30f))
                            SetupStepRow(
                                stepNumber = 6,
                                title = stringResource(R.string.settings_perm_battery_title),
                                summary = stringResource(
                                    if (healthState.batteryOptimizationIgnored) {
                                        R.string.settings_perm_battery_ready
                                    } else {
                                        R.string.settings_perm_battery_needed
                                    },
                                ),
                                done = healthState.batteryOptimizationIgnored,
                                actionLabel = stringResource(
                                    if (healthState.batteryOptimizationIgnored) R.string.settings_action_unrestricted else R.string.settings_action_request,
                                ),
                                onClick = onOpenBatteryOptimization,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onOpenAllPermissions) {
                            Text(stringResource(R.string.setup_guide_open_all_permissions))
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact sideloaded "Restricted Settings" guide shown at the top of Permissions in Settings.
 */
@Composable
fun RestrictedSettingsGuideCard(
    listenerEnabled: Boolean,
    accessibilityEnabled: Boolean,
    onOpenAppInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val view = LocalView.current
    val oemHint = remember { SystemHealthChecker.resolveDeviceOemHint() }
    val likelyUnlocked = listenerEnabled && accessibilityEnabled
    var expanded by rememberSaveable(likelyUnlocked) { mutableStateOf(!likelyUnlocked) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
        label = "restricted_settings_chevron",
    )
    val headerInteraction = remember { MutableInteractionSource() }

    TonalSectionCard(
        modifier = modifier,
        containerColor = scheme.surfaceContainer,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(headerInteraction)
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    interactionSource = headerInteraction,
                    indication = LocalIndication.current,
                ) {
                    view.performTickHaptic()
                    expanded = !expanded
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.setup_restricted_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.setup_restricted_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_expand_more),
                contentDescription = stringResource(
                    if (expanded) R.string.setup_guide_collapse else R.string.setup_guide_expand,
                ),
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = Motion.expandVerticalEnter(reducedMotion),
            exit = Motion.shrinkVerticalExit(reducedMotion),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RestrictedSettingsHighlightBox(
                    unlockedHintDone = listenerEnabled || accessibilityEnabled,
                    oemHint = oemHint,
                    onOpenAppInfo = onOpenAppInfo,
                )
            }
        }
    }
}

@Composable
private fun RestrictedSettingsHighlightBox(
    unlockedHintDone: Boolean,
    oemHint: DeviceOemHint,
    onOpenAppInfo: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    val btnInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerLowest,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.28f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StepBadge(number = 1, done = unlockedHintDone)
                Text(
                    text = stringResource(R.string.setup_restricted_step_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = stringResource(R.string.setup_restricted_step_body),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = scheme.secondaryContainer.copy(alpha = 0.55f),
                contentColor = scheme.onSecondaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp),
                    )
                    Text(
                        text = stringResource(oemHintStringRes(oemHint)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (unlockedHintDone) {
                OutlinedButton(
                    onClick = onOpenAppInfo,
                    interactionSource = btnInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(btnInteraction),
                ) {
                    Text(stringResource(R.string.setup_open_app_info_btn))
                }
            } else {
                FilledTonalButton(
                    onClick = onOpenAppInfo,
                    interactionSource = btnInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(btnInteraction),
                ) {
                    Text(stringResource(R.string.setup_open_app_info_btn))
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    stepNumber: Int,
    title: String,
    summary: String,
    done: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rowInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(rowInteraction)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = rowInteraction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StepBadge(number = stepNumber, done = done)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (done) scheme.onSurfaceVariant else scheme.primary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun StepBadge(number: Int, done: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    if (done) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = semantic.success,
            modifier = Modifier.size(22.dp),
        )
    } else {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = scheme.onPrimaryContainer,
            )
        }
    }
}

internal fun oemHintStringRes(hint: DeviceOemHint): Int = when (hint) {
    DeviceOemHint.SAMSUNG -> R.string.setup_oem_hint_samsung
    DeviceOemHint.PIXEL -> R.string.setup_oem_hint_pixel
    DeviceOemHint.COLOROS -> R.string.setup_oem_hint_coloros
    DeviceOemHint.GENERIC -> R.string.setup_oem_hint_generic
}
