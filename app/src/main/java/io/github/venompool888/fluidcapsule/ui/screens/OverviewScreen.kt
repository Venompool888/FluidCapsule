package io.github.venompool888.fluidcapsule.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsSnapshot
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.ui.components.RelativeTimeFormatter
import io.github.venompool888.fluidcapsule.ui.components.RollingStatusBadge
import io.github.venompool888.fluidcapsule.ui.components.SectionLabel
import io.github.venompool888.fluidcapsule.ui.components.StatusBadge
import io.github.venompool888.fluidcapsule.ui.components.StatusTone
import io.github.venompool888.fluidcapsule.ui.components.TonalSectionCard
import io.github.venompool888.fluidcapsule.ui.components.splitFormattedAroundNumber
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.RollingNumberText
import io.github.venompool888.fluidcapsule.ui.motion.performConfirmHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.state.AppsUiState
import io.github.venompool888.fluidcapsule.ui.state.HistoryUiState
import io.github.venompool888.fluidcapsule.ui.state.MainTab
import io.github.venompool888.fluidcapsule.ui.state.RuleSubscriptionUiState
import io.github.venompool888.fluidcapsule.ui.state.SettingsUiState
import io.github.venompool888.fluidcapsule.ui.state.SyncSummaryState
import io.github.venompool888.fluidcapsule.ui.state.SystemHealthState
import io.github.venompool888.fluidcapsule.ui.theme.FluidBrandPalette
import io.github.venompool888.fluidcapsule.ui.theme.FluidTheme

@Composable
fun OverviewScreen(
    healthState: SystemHealthState,
    settingsState: SettingsUiState,
    appsState: AppsUiState,
    historyState: HistoryUiState,
    ruleState: RuleSubscriptionUiState,
    syncSummary: SyncSummaryState,
    testDownloadRunning: Boolean,
    bottomContentPadding: Dp,
    onNavigateTab: (MainTab) -> Unit,
    onNavigateToSettingsPermissions: () -> Unit,
    onOpenSyncSettings: () -> Unit,
    onPublishTestOtp: () -> Unit,
    onToggleTestDownload: () -> Unit,
) {
    val context = LocalContext.current
    val locale = context.activeLocale()
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val coreReady = healthState.isAllCoreReady
    val cloudHealthy = !coreReady &&
        syncSummary.isConnected &&
        healthState.postNotificationsGranted &&
        healthState.promotedNotificationsAllowed &&
        healthState.batteryOptimizationIgnored

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = statusBarTop + 12.dp,
                bottom = bottomContentPadding + 20.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // P2 Brand Hero Card (Material 3 tonal card on Pixel Minimal / Dynamic Color, Fluid Ribbon on Samsung Glow)
        val useMinimalHero = settingsState.resolvedCapsuleSkin == ResolvedCapsuleSkin.PIXEL_MINIMAL ||
            settingsState.dynamicColorEnabled
        val isDarkSurface = scheme.surface.luminance() < 0.5f
        val heroAlpha = if (isDarkSurface) 0.22f else 0.12f
        val heroModifier = if (useMinimalHero) {
            Modifier.fillMaxWidth()
        } else {
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            FluidBrandPalette.Indigo.copy(alpha = heroAlpha),
                            FluidBrandPalette.Sky.copy(alpha = heroAlpha),
                            FluidBrandPalette.Violet.copy(alpha = heroAlpha),
                        ),
                    ),
                )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (useMinimalHero) {
                    scheme.outlineVariant.copy(alpha = 0.55f)
                } else {
                    FluidBrandPalette.Indigo.copy(alpha = if (isDarkSurface) 0.30f else 0.16f)
                },
            ),
        ) {
            Row(
                modifier = heroModifier
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = FluidBrandPalette.TileBackground,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = stringResource(R.string.overview_hero_icon_desc),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(scaleX = 1.48f, scaleY = 1.48f),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(R.string.overview_hero_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                when {
                    coreReady -> StatusBadge(
                        text = stringResource(R.string.overview_status_ready),
                        tone = StatusTone.SUCCESS,
                        leadingDot = true,
                    )
                    cloudHealthy -> StatusBadge(
                        text = stringResource(R.string.overview_status_cloud_ready),
                        tone = StatusTone.SUCCESS,
                        leadingDot = true,
                    )
                    else -> {
                        val (setupPrefix, setupSuffix) = splitFormattedAroundNumber(
                            stringResource(
                                R.string.overview_status_pending_format,
                                healthState.coreReadyCount,
                            ),
                            healthState.coreReadyCount.toLong(),
                        )
                        RollingStatusBadge(
                            number = healthState.coreReadyCount,
                            prefix = setupPrefix,
                            suffix = "$setupSuffix/${SystemHealthState.CORE_CHECK_COUNT}",
                            tone = StatusTone.WARNING,
                            leadingDot = true,
                        )
                    }
                }
            }
        }

        // Compact single-row status/permission banner when any local core check is incomplete
        val reducedMotion = rememberReducedMotion()
        val view = LocalView.current
        AnimatedVisibility(
            visible = !coreReady,
            enter = Motion.expandVerticalEnter(reducedMotion, bouncy = true),
            exit = Motion.shrinkVerticalExit(reducedMotion),
        ) {
            val missingCount = SystemHealthState.CORE_CHECK_COUNT - healthState.coreReadyCount
            val bannerBg = if (cloudHealthy) scheme.surfaceContainerLow else semantic.warningContainer
            val bannerFg = if (cloudHealthy) scheme.onSurface else semantic.onWarningContainer
            val iconTint = if (cloudHealthy) semantic.success else semantic.warning
            val bannerInteraction = remember { MutableInteractionSource() }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(bannerInteraction),
                onClick = onNavigateToSettingsPermissions,
                interactionSource = bannerInteraction,
                shape = RoundedCornerShape(18.dp),
                color = bannerBg,
                contentColor = bannerFg,
                border = BorderStroke(1.dp, bannerFg.copy(alpha = 0.16f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (cloudHealthy) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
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
                                    R.string.overview_banner_pending_subtitle
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = bannerFg.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!cloudHealthy) {
                        Text(
                            text = stringResource(R.string.overview_banner_go_settings),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = bannerFg.copy(alpha = 0.7f),
                    )
                }
            }
        }

        // 2x2 Quick Overview Tiles
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val (sourcesPrefix, sourcesSuffix) = splitFormattedAroundNumber(
                stringResource(R.string.overview_tile_sources_format, appsState.selectedCount),
                appsState.selectedCount.toLong(),
            )
            val historyCountInt = historyState.totalCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            val (historyPrefix, historySuffix) = splitFormattedAroundNumber(
                pluralStringResource(
                    R.plurals.overview_history_count,
                    historyCountInt,
                    historyCountInt,
                ),
                historyCountInt.toLong(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickOverviewTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Apps,
                    title = stringResource(R.string.overview_tile_sources_title),
                    value = "$sourcesPrefix${appsState.selectedCount}$sourcesSuffix",
                    rollingNumber = appsState.selectedCount.toLong(),
                    rollingPrefix = sourcesPrefix,
                    rollingSuffix = sourcesSuffix,
                    supporting = stringResource(R.string.overview_tile_sources_sub),
                    tone = StatusTone.PRIMARY,
                    onClick = { onNavigateTab(MainTab.APPS_AND_RULES) },
                )
                QuickOverviewTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.CloudSync,
                    title = stringResource(R.string.overview_tile_sync_title),
                    value = stringResource(
                        when {
                            syncSummary.isLive -> R.string.overview_tile_sync_live
                            syncSummary.reconnecting -> R.string.overview_tile_sync_reconnecting
                            syncSummary.isConnected -> R.string.overview_tile_sync_connecting
                            else -> R.string.overview_tile_sync_disconnected
                        },
                    ),
                    supporting = if (syncSummary.isConnected && syncSummary.account.isNotBlank()) {
                        syncSummary.account
                    } else {
                        stringResource(R.string.overview_tile_sync_sub)
                    },
                    tone = when {
                        syncSummary.isLive -> StatusTone.SUCCESS
                        syncSummary.reconnecting -> StatusTone.WARNING
                        else -> StatusTone.NEUTRAL
                    },
                    onClick = onOpenSyncSettings,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickOverviewTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.History,
                    title = stringResource(R.string.overview_tile_history_title),
                    value = "$historyPrefix${historyState.totalCount}$historySuffix",
                    rollingNumber = historyState.totalCount,
                    rollingPrefix = historyPrefix,
                    rollingSuffix = historySuffix,
                    supporting = if (historyState.recordingEnabled) {
                        stringResource(
                            R.string.overview_tile_history_recording,
                            historyState.retentionPolicy.localizedLabel(locale),
                        )
                    } else {
                        stringResource(R.string.overview_tile_history_paused)
                    },
                    tone = if (historyState.recordingEnabled) StatusTone.SECONDARY else StatusTone.NEUTRAL,
                    onClick = { onNavigateTab(MainTab.HISTORY) },
                )
                QuickOverviewTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                    title = stringResource(R.string.overview_tile_rules_title),
                    value = "v${ruleState.installedVersion}",
                    rollingNumber = ruleState.installedVersion.toLong(),
                    rollingPrefix = "v",
                    supporting = when {
                        ruleState.availableManifest != null -> stringResource(
                            R.string.overview_tile_rules_update,
                            ruleState.availableManifest.manifest.version,
                        )
                        ruleState.isBuiltInSource -> stringResource(R.string.overview_tile_rules_builtin)
                        else -> stringResource(R.string.overview_tile_rules_subscribed)
                    },
                    tone = if (ruleState.availableManifest != null) StatusTone.WARNING else StatusTone.TERTIARY,
                    onClick = { onNavigateTab(MainTab.APPS_AND_RULES) },
                )
            }
        }

        // Test senders card: OTP + Simulated Download Progress
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.42f)),
        ) {
            Column {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_capsule),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.overview_test_otp_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        val otpMode = stringResource(
                            if (settingsState.showOtpDirectly) {
                                R.string.overview_test_otp_show
                            } else {
                                R.string.overview_test_otp_hide
                            },
                        )
                        val maskSuffix = if (settingsState.maskOtpClipboardPreview) {
                            " · ${stringResource(R.string.overview_test_otp_mask)}"
                        } else {
                            ""
                        }
                        val surfaceMode = stringResource(
                            when {
                                settingsState.otpOverlayEnabled && healthState.accessibilityReady ->
                                    R.string.overview_test_otp_island
                                settingsState.otpOverlayEnabled && healthState.overlayPermissionGranted ->
                                    R.string.overview_test_otp_overlay
                                else ->
                                    R.string.overview_test_otp_system
                            },
                        )
                        Text(
                            text = "$surfaceMode · $otpMode$maskSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val testBtnInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            view.performConfirmHaptic()
                            onPublishTestOtp()
                        },
                        modifier = Modifier.pressScale(testBtnInteraction),
                        interactionSource = testBtnInteraction,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.overview_test_otp_button),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = scheme.outlineVariant.copy(alpha = 0.35f),
                )

                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_download),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.overview_test_dl_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        val ringLabel = stringResource(
                            if (settingsState.downloadRingMode == DownloadRingMode.SIZE) {
                                R.string.overview_test_dl_ring_size
                            } else {
                                R.string.overview_test_dl_ring_percent
                            },
                        )
                        val dlSurfaceMode = stringResource(
                            when {
                                settingsState.downloadCapsuleEnabled && healthState.accessibilityReady ->
                                    R.string.overview_test_dl_island
                                settingsState.downloadCapsuleEnabled && healthState.overlayPermissionGranted ->
                                    R.string.overview_test_dl_overlay
                                else ->
                                    R.string.overview_test_dl_system
                            },
                        )
                        Text(
                            text = stringResource(R.string.overview_test_dl_subtitle, dlSurfaceMode, ringLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val dlBtnInteraction = remember { MutableInteractionSource() }
                    if (testDownloadRunning) {
                        FilledTonalButton(
                            onClick = {
                                view.performConfirmHaptic()
                                onToggleTestDownload()
                            },
                            modifier = Modifier.pressScale(dlBtnInteraction),
                            interactionSource = dlBtnInteraction,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.overview_test_dl_stop),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                view.performConfirmHaptic()
                                onToggleTestDownload()
                            },
                            modifier = Modifier.pressScale(dlBtnInteraction),
                            interactionSource = dlBtnInteraction,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.overview_test_dl_start),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        // Recent Activity section (single source of truth on Overview)
        SectionLabel(
            title = stringResource(R.string.overview_recent_title),
            subtitle = stringResource(R.string.overview_recent_subtitle),
            trailing = {
                TextButton(onClick = onNavigateToSettingsPermissions) {
                    Text(
                        text = stringResource(R.string.overview_recent_diagnostics),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
        RecentActivityCard(diagnostics = healthState.diagnostics)
    }
}

@Composable
private fun QuickOverviewTile(
    icon: ImageVector,
    title: String,
    value: String,
    supporting: String,
    tone: StatusTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rollingNumber: Long? = null,
    rollingPrefix: String = "",
    rollingSuffix: String = "",
) {
    val context = LocalContext.current
    val locale = context.activeLocale()
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    val reducedMotion = rememberReducedMotion()
    val (iconContainer, iconTint) = when (tone) {
        StatusTone.PRIMARY -> scheme.primaryContainer to scheme.primary
        StatusTone.SECONDARY -> scheme.secondaryContainer to scheme.secondary
        StatusTone.TERTIARY -> scheme.tertiaryContainer to scheme.tertiary
        StatusTone.SUCCESS -> semantic.successContainer to semantic.success
        StatusTone.WARNING -> semantic.warningContainer to semantic.warning
        StatusTone.ERROR -> scheme.errorContainer to scheme.error
        StatusTone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    val colorSpec = Motion.colorSpec(reducedMotion)
    val animatedIconContainer by animateColorAsState(
        targetValue = iconContainer,
        animationSpec = colorSpec,
        label = "tile_icon_bg",
    )
    val animatedIconTint by animateColorAsState(
        targetValue = iconTint,
        animationSpec = colorSpec,
        label = "tile_icon_tint",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier.pressScale(interactionSource),
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.42f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = animatedIconContainer,
                    contentColor = animatedIconTint,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (rollingNumber != null) {
                    RollingStatusBadge(
                        number = rollingNumber,
                        prefix = rollingPrefix,
                        suffix = rollingSuffix,
                        tone = tone,
                    )
                } else {
                    StatusBadge(text = value, tone = tone)
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RecentActivityCard(diagnostics: DiagnosticsSnapshot) {
    val context = LocalContext.current
    val locale = context.activeLocale()
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)
    val noNotifLabel = stringResource(R.string.overview_recent_no_notif)
    val lastPkgLabel = androidx.compose.runtime.remember(diagnostics.lastNotificationPackage, noNotifLabel) {
        val pkg = diagnostics.lastNotificationPackage ?: return@remember noNotifLabel
        runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            "${context.packageManager.getApplicationLabel(info)} ($pkg)"
        }.getOrDefault(pkg)
    }
    TonalSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ActivityRow(
                label = stringResource(R.string.overview_recent_listener),
                value = stringResource(
                    if (diagnostics.listenerConnected) {
                        R.string.overview_recent_connected
                    } else {
                        R.string.overview_recent_disconnected
                    },
                ),
                timeText = RelativeTimeFormatter.format(diagnostics.listenerChangedAt, locale = locale),
            )
            HorizontalDivider(color = dividerColor)
            ActivityRow(
                label = stringResource(R.string.overview_recent_source),
                value = lastPkgLabel,
                timeText = RelativeTimeFormatter.format(diagnostics.lastNotificationAt, locale = locale),
            )
            HorizontalDivider(color = dividerColor)
            ActivityRow(
                label = stringResource(R.string.overview_recent_parse),
                value = humanParseOutcome(context, diagnostics.lastParseOutcome),
                timeText = RelativeTimeFormatter.format(diagnostics.lastParseAt, locale = locale),
            )
            HorizontalDivider(color = dividerColor)
            ActivityRow(
                label = stringResource(R.string.overview_recent_publish),
                value = humanPublisherLabel(context, diagnostics.lastPublisher, diagnostics.lastPublishDetail),
                timeText = RelativeTimeFormatter.format(diagnostics.lastPublishAt, locale = locale),
            )
        }
    }
}

@Composable
private fun ActivityRow(label: String, value: String, timeText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = timeText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun humanParseOutcome(context: Context, outcome: String?): String = when {
    outcome.isNullOrBlank() -> context.getString(R.string.overview_parse_none)
    outcome.startsWith("OTP_SUCCESS") -> context.getString(R.string.overview_parse_otp_success, outcome)
    outcome.startsWith("OTP_AMBIGUOUS") -> context.getString(R.string.overview_parse_otp_ambiguous, outcome)
    outcome == "NO_OTP" -> context.getString(R.string.overview_parse_no_otp)
    outcome == "WHITELIST_NOTIFICATION" -> context.getString(R.string.overview_parse_whitelist)
    outcome == "SKIPPED_NOT_WHITELISTED" -> context.getString(R.string.overview_parse_not_whitelisted)
    outcome == "SKIPPED_EMPTY_OR_GROUP_SUMMARY" -> context.getString(R.string.overview_parse_empty_summary)
    outcome == "SKIPPED_APP_RULE" -> context.getString(R.string.overview_parse_app_rule)
    outcome == "SKIPPED_OTP_ONLY_NON_OTP" -> context.getString(R.string.overview_parse_otp_only_skipped)
    outcome.startsWith("KNOWN_APP_SUPPRESSED_") -> context.getString(R.string.overview_parse_known_suppressed)
    outcome.startsWith("KNOWN_APP_") -> context.getString(R.string.overview_parse_known_adapted)
    outcome.startsWith("DOWNLOAD_PROGRESS_") -> context.getString(R.string.overview_parse_download)
    else -> outcome
}

internal fun humanPublisherLabel(context: Context, publisher: String?, detail: String?): String {
    if (publisher.isNullOrBlank()) return context.getString(R.string.overview_pub_none)
    val readablePub = when (publisher) {
        "OTP_DYNAMIC_ISLAND" -> context.getString(R.string.overview_pub_otp_island)
        "DOWNLOAD_DYNAMIC_ISLAND" -> context.getString(R.string.overview_pub_dl_island)
        "AOSP_LIVE_UPDATE" -> context.getString(R.string.overview_pub_live_update)
        "NOTIFICATION_FALLBACK" -> context.getString(R.string.overview_pub_fallback)
        "PROMOTION_SETTINGS" -> context.getString(R.string.overview_pub_promo_check)
        else -> publisher
    }
    return if (detail.isNullOrBlank()) readablePub else "$readablePub · $detail"
}
