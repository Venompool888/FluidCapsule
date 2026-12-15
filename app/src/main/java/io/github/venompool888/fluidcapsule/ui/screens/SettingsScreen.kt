package io.github.venompool888.fluidcapsule.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.settings.AppLanguage
import io.github.venompool888.fluidcapsule.settings.CapsuleDisplayDuration
import io.github.venompool888.fluidcapsule.settings.CapsuleSkin
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.shizuku.ShizukuAvailability
import io.github.venompool888.fluidcapsule.ui.components.RestrictedSettingsGuideCard
import io.github.venompool888.fluidcapsule.ui.components.RollingStatusBadge
import io.github.venompool888.fluidcapsule.ui.components.SectionLabel
import io.github.venompool888.fluidcapsule.ui.components.SettingSwitchRow
import io.github.venompool888.fluidcapsule.ui.components.StatusBadge
import io.github.venompool888.fluidcapsule.ui.components.StatusTone
import io.github.venompool888.fluidcapsule.ui.components.TonalSectionCard
import io.github.venompool888.fluidcapsule.ui.components.splitFormattedAroundNumber
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.state.SettingsBackupUiState
import io.github.venompool888.fluidcapsule.ui.state.SettingsUiState
import io.github.venompool888.fluidcapsule.ui.state.SyncSummaryState
import io.github.venompool888.fluidcapsule.ui.state.SystemHealthChecker
import io.github.venompool888.fluidcapsule.ui.state.SystemHealthState
import io.github.venompool888.fluidcapsule.ui.theme.FluidBrandPalette
import io.github.venompool888.fluidcapsule.ui.theme.FluidTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsState: SettingsUiState,
    healthState: SystemHealthState,
    syncSummary: SyncSummaryState,
    rawDiagnosticsText: String,
    appVersionName: String,
    shizukuAvailability: ShizukuAvailability,
    shizukuGrantInProgress: Boolean,
    focusPermissionsRequestId: Int,
    bottomContentPadding: Dp,
    onSelectAppLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectCapsuleSkin: (CapsuleSkin) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onCapsuleDurationChange: (Int) -> Unit,
    onToggleShowOtpDirectly: (Boolean) -> Unit,
    onToggleOtpOverlay: (Boolean) -> Unit,
    onToggleDownloadCapsule: (Boolean) -> Unit,
    onSelectDownloadRingMode: (DownloadRingMode) -> Unit,
    onToggleMaskClipboard: (Boolean) -> Unit,
    onToggleShowWhitelistContent: (Boolean) -> Unit,
    onToggleHistoryRecordNonWhitelisted: (Boolean) -> Unit = {},
    settingsBackupState: SettingsBackupUiState = SettingsBackupUiState.Idle,
    onExportSettings: () -> Unit = {},
    onImportSettings: () -> Unit = {},
    onOpenSyncSettings: () -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onRequestPostNotificationsOrOpenSettings: () -> Unit,
    onOpenSensitiveNotificationAuth: () -> Unit,
    onOpenPromotionSettings: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onOpenGitHubRepository: () -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    val layoutDirection = LocalLayoutDirection.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()

    var sliderValue by remember(settingsState.capsuleDurationMinutes) {
        mutableFloatStateOf(settingsState.capsuleDurationMinutes.toFloat())
    }
    var lastTickMinute by remember(settingsState.capsuleDurationMinutes) {
        mutableIntStateOf(settingsState.capsuleDurationMinutes)
    }
    var showRawDiagnostics by rememberSaveable { mutableStateOf(false) }
    var healthHubOffsetY by remember { mutableIntStateOf(0) }
    var handledFocusRequestId by rememberSaveable { mutableIntStateOf(0) }
    val openAppDetailsFailedText = stringResource(R.string.snackbar_open_app_details_failed)
    val openSettingsFailedText = stringResource(R.string.snackbar_open_settings_failed)
    val openOverlaySettingsFailedText = stringResource(R.string.snackbar_otp_overlay_settings_failed)

    LaunchedEffect(focusPermissionsRequestId, healthHubOffsetY, reducedMotion) {
        if (focusPermissionsRequestId > handledFocusRequestId && healthHubOffsetY > 0) {
            handledFocusRequestId = focusPermissionsRequestId
            if (reducedMotion) {
                scrollState.scrollTo(healthHubOffsetY)
            } else {
                scrollState.animateScrollTo(healthHubOffsetY, Motion.Smooth)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scrollState)
            .padding(
                start = horizontalInsets.calculateStartPadding(layoutDirection) + 16.dp,
                end = horizontalInsets.calculateEndPadding(layoutDirection) + 16.dp,
                top = statusBarTop + 12.dp,
                bottom = bottomContentPadding + 20.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Appearance & Language
        SectionLabel(
            title = stringResource(R.string.settings_appearance_title),
            subtitle = stringResource(R.string.settings_appearance_subtitle),
            trailing = {
                AnimatedVisibility(
                    visible = !settingsState.dynamicColorEnabled,
                    enter = Motion.expandHorizontalEnter(reducedMotion),
                    exit = Motion.shrinkHorizontalExit(reducedMotion),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(
                            FluidBrandPalette.Indigo,
                            FluidBrandPalette.Sky,
                            FluidBrandPalette.Violet,
                            FluidBrandPalette.Mint,
                        ).forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(swatch),
                            )
                        }
                    }
                }
            },
        )
        TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
            val themeChoices = listOf(
                ThemeMode.LIGHT to stringResource(R.string.theme_mode_light),
                ThemeMode.DARK to stringResource(R.string.theme_mode_dark),
                ThemeMode.SYSTEM to stringResource(R.string.theme_mode_system),
            )
            Text(
                text = stringResource(
                    when (settingsState.themeMode) {
                        ThemeMode.DARK -> R.string.settings_theme_status_dark
                        ThemeMode.LIGHT -> R.string.settings_theme_status_light
                        ThemeMode.SYSTEM -> R.string.settings_theme_status_system
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                themeChoices.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = settingsState.themeMode == mode,
                        onClick = {
                            if (settingsState.themeMode != mode) {
                                view.performTickHaptic()
                            }
                            onSelectThemeMode(mode)
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = themeChoices.size,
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
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = scheme.outlineVariant.copy(alpha = 0.5f),
            )
            Text(
                text = stringResource(R.string.settings_skin_title),
                style = MaterialTheme.typography.titleSmall,
            )
            val skinStatusRes = when (settingsState.capsuleSkin) {
                CapsuleSkin.AUTO -> if (settingsState.resolvedCapsuleSkin == ResolvedCapsuleSkin.PIXEL_MINIMAL) {
                    R.string.settings_skin_status_auto_pixel
                } else {
                    R.string.settings_skin_status_auto_samsung
                }
                CapsuleSkin.SAMSUNG_LUMINOUS -> R.string.settings_skin_status_samsung
                CapsuleSkin.PIXEL_MINIMAL -> R.string.settings_skin_status_pixel
            }
            Text(
                text = stringResource(skinStatusRes),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            val skinChoices = listOf(
                CapsuleSkin.AUTO to stringResource(R.string.settings_skin_auto),
                CapsuleSkin.SAMSUNG_LUMINOUS to stringResource(R.string.settings_skin_samsung_luminous),
                CapsuleSkin.PIXEL_MINIMAL to stringResource(R.string.settings_skin_pixel_minimal),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                skinChoices.forEachIndexed { index, (skin, label) ->
                    SegmentedButton(
                        selected = settingsState.capsuleSkin == skin,
                        onClick = {
                            if (settingsState.capsuleSkin != skin) {
                                view.performTickHaptic()
                            }
                            onSelectCapsuleSkin(skin)
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = skinChoices.size,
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
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = scheme.outlineVariant.copy(alpha = 0.5f),
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_dynamic_color_title),
                summary = stringResource(R.string.settings_dynamic_color_summary),
                checked = settingsState.dynamicColorEnabled,
                onCheckedChange = onToggleDynamicColor,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = scheme.outlineVariant.copy(alpha = 0.5f),
            )
            Text(
                text = stringResource(R.string.settings_language_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(
                    if (settingsState.appLanguage == AppLanguage.SYSTEM) {
                        R.string.settings_language_summary_system
                    } else {
                        R.string.settings_language_summary_explicit
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            val languageChoices = listOf(
                AppLanguage.SYSTEM to stringResource(R.string.language_follow_system),
                AppLanguage.ENGLISH to "English",
                AppLanguage.CHINESE to "简体中文",
                AppLanguage.RUSSIAN to "Русский",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                languageChoices.forEach { (language, label) ->
                    FilterChip(
                        selected = settingsState.appLanguage == language,
                        onClick = {
                            if (settingsState.appLanguage != language) {
                                view.performTickHaptic()
                            }
                            onSelectAppLanguage(language)
                        },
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
        }

        // 2. Duration & Privacy
        SectionLabel(
            title = stringResource(R.string.settings_privacy_title),
            subtitle = stringResource(R.string.settings_privacy_subtitle),
        )
        TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_duration_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.settings_duration_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                val durationMinutes = sliderValue.roundToInt()
                val (durationPrefix, durationSuffix) = splitFormattedAroundNumber(
                    stringResource(R.string.common_minutes_short, durationMinutes),
                    durationMinutes.toLong(),
                )
                RollingStatusBadge(
                    number = durationMinutes,
                    prefix = durationPrefix,
                    suffix = durationSuffix,
                    tone = StatusTone.PRIMARY,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val decInteraction = remember { MutableInteractionSource() }
                val incInteraction = remember { MutableInteractionSource() }
                val canDec = sliderValue.roundToInt() > CapsuleDisplayDuration.minMinutes
                val canInc = sliderValue.roundToInt() < CapsuleDisplayDuration.maxMinutes
                FilledTonalIconButton(
                    enabled = canDec,
                    interactionSource = decInteraction,
                    modifier = Modifier.pressScale(decInteraction, enabled = canDec),
                    onClick = {
                        view.performTickHaptic()
                        val next = (sliderValue.roundToInt() - 1)
                            .coerceIn(CapsuleDisplayDuration.minMinutes, CapsuleDisplayDuration.maxMinutes)
                        lastTickMinute = next
                        sliderValue = next.toFloat()
                        onCapsuleDurationChange(next)
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_remove),
                        contentDescription = stringResource(R.string.settings_duration_dec_desc),
                    )
                }
                Slider(
                    value = sliderValue,
                    onValueChange = { value ->
                        sliderValue = value
                        val rounded = value.roundToInt()
                        if (rounded != lastTickMinute) {
                            lastTickMinute = rounded
                            view.performTickHaptic()
                        }
                    },
                    onValueChangeFinished = {
                        val rounded = sliderValue.roundToInt()
                            .coerceIn(CapsuleDisplayDuration.minMinutes, CapsuleDisplayDuration.maxMinutes)
                        lastTickMinute = rounded
                        sliderValue = rounded.toFloat()
                        onCapsuleDurationChange(rounded)
                    },
                    valueRange = CapsuleDisplayDuration.minMinutes.toFloat()..CapsuleDisplayDuration.maxMinutes.toFloat(),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalIconButton(
                    enabled = canInc,
                    interactionSource = incInteraction,
                    modifier = Modifier.pressScale(incInteraction, enabled = canInc),
                    onClick = {
                        view.performTickHaptic()
                        val next = (sliderValue.roundToInt() + 1)
                            .coerceIn(CapsuleDisplayDuration.minMinutes, CapsuleDisplayDuration.maxMinutes)
                        lastTickMinute = next
                        sliderValue = next.toFloat()
                        onCapsuleDurationChange(next)
                    },
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.settings_duration_inc_desc),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(1, 5, 10, 15, 30).forEach { preset ->
                    FilterChip(
                        selected = sliderValue.roundToInt() == preset,
                        onClick = {
                            view.performTickHaptic()
                            lastTickMinute = preset
                            sliderValue = preset.toFloat()
                            onCapsuleDurationChange(preset)
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.common_minutes_short, preset),
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = scheme.outlineVariant.copy(alpha = 0.5f),
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_show_otp_title),
                summary = stringResource(R.string.settings_show_otp_summary),
                checked = settingsState.showOtpDirectly,
                onCheckedChange = onToggleShowOtpDirectly,
            )
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            SettingSwitchRow(
                title = stringResource(R.string.settings_otp_overlay_title),
                summary = stringResource(
                    when {
                        healthState.accessibilityReady -> R.string.settings_otp_overlay_island
                        healthState.overlayPermissionGranted -> R.string.settings_otp_overlay_overlay
                        else -> R.string.settings_otp_overlay_need_perm
                    },
                ),
                checked = settingsState.otpOverlayEnabled,
                onCheckedChange = onToggleOtpOverlay,
            )
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            SettingSwitchRow(
                title = stringResource(R.string.settings_dl_capsule_title),
                summary = stringResource(
                    when {
                        healthState.accessibilityReady -> R.string.settings_dl_capsule_island
                        healthState.overlayPermissionGranted -> R.string.settings_dl_capsule_overlay
                        else -> R.string.settings_dl_capsule_system
                    },
                ),
                checked = settingsState.downloadCapsuleEnabled,
                onCheckedChange = onToggleDownloadCapsule,
            )
            AnimatedVisibility(
                visible = settingsState.downloadCapsuleEnabled,
                enter = Motion.expandVerticalEnter(reducedMotion),
                exit = Motion.shrinkVerticalExit(reducedMotion),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val ringChoices = listOf(
                        DownloadRingMode.PERCENT to stringResource(R.string.settings_dl_ring_percent),
                        DownloadRingMode.SIZE to stringResource(R.string.settings_dl_ring_size),
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ringChoices.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = settingsState.downloadRingMode == mode,
                                onClick = {
                                    if (settingsState.downloadRingMode != mode) {
                                        view.performTickHaptic()
                                    }
                                    onSelectDownloadRingMode(mode)
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ringChoices.size,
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
                        text = stringResource(R.string.settings_dl_ring_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            SettingSwitchRow(
                title = stringResource(R.string.settings_mask_clipboard_title),
                summary = stringResource(R.string.settings_mask_clipboard_summary),
                checked = settingsState.maskOtpClipboardPreview,
                onCheckedChange = onToggleMaskClipboard,
            )
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            SettingSwitchRow(
                title = stringResource(R.string.settings_whitelist_content_title),
                summary = stringResource(R.string.settings_whitelist_content_summary),
                checked = settingsState.showWhitelistContent,
                onCheckedChange = onToggleShowWhitelistContent,
            )
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            SettingSwitchRow(
                title = stringResource(R.string.settings_history_non_whitelisted_title),
                summary = stringResource(R.string.settings_history_non_whitelisted_summary),
                checked = settingsState.historyRecordNonWhitelisted,
                onCheckedChange = onToggleHistoryRecordNonWhitelisted,
            )
        }

        // 3. Cloud SMS Sync (streamlined 1-row card)
        SectionLabel(
            title = stringResource(R.string.settings_sync_section_title),
        )
        val syncInteraction = remember { MutableInteractionSource() }
        val syncColorSpec = Motion.colorSpec(reducedMotion)
        val syncIconBg by animateColorAsState(
            targetValue = if (syncSummary.isLive) scheme.primary else scheme.surfaceContainerHighest,
            animationSpec = syncColorSpec,
            label = "sync_icon_bg",
        )
        val syncIconFg by animateColorAsState(
            targetValue = if (syncSummary.isLive) scheme.onPrimary else scheme.onSurfaceVariant,
            animationSpec = syncColorSpec,
            label = "sync_icon_fg",
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(syncInteraction),
            onClick = onOpenSyncSettings,
            interactionSource = syncInteraction,
            shape = RoundedCornerShape(22.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.40f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = syncIconBg,
                    contentColor = syncIconFg,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_cloud_sync),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_sync_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val syncLine = when {
                        syncSummary.isLive && syncSummary.account.isNotBlank() ->
                            stringResource(R.string.settings_sync_live_account, syncSummary.account)
                        syncSummary.isLive -> stringResource(R.string.settings_sync_live)
                        syncSummary.reconnecting && syncSummary.account.isNotBlank() ->
                            stringResource(R.string.settings_sync_reconnecting_account, syncSummary.account)
                        syncSummary.reconnecting ->
                            stringResource(R.string.settings_sync_reconnecting_error, syncSummary.lastError)
                        syncSummary.isConnected && syncSummary.account.isNotBlank() ->
                            stringResource(R.string.settings_sync_connecting_account, syncSummary.account)
                        syncSummary.isConnected -> stringResource(R.string.settings_sync_connecting)
                        else -> stringResource(R.string.settings_sync_disconnected)
                    }
                    Text(
                        text = syncLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.settings_sync_open_desc),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }

        // 4. Settings Backup & Restore
        SectionLabel(
            title = stringResource(R.string.settings_backup_section_title),
            subtitle = stringResource(R.string.settings_backup_section_subtitle),
        )
        TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
            Text(
                text = stringResource(R.string.settings_backup_card_summary),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            if (settingsBackupState is SettingsBackupUiState.Working) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = settingsBackupState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.primary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val exportInteraction = remember { MutableInteractionSource() }
                val importInteraction = remember { MutableInteractionSource() }
                val backupBusy = settingsBackupState.isBusy
                FilledTonalButton(
                    onClick = onExportSettings,
                    enabled = !backupBusy,
                    interactionSource = exportInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(exportInteraction, enabled = !backupBusy),
                ) {
                    Text(
                        text = stringResource(R.string.settings_backup_export_btn),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onImportSettings,
                    enabled = !backupBusy,
                    interactionSource = importInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(importInteraction, enabled = !backupBusy),
                ) {
                    Text(
                        text = stringResource(R.string.settings_backup_import_btn),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 5. Permissions & Keep-Alive
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coordinates ->
                    healthHubOffsetY = coordinates.positionInParent().y.roundToInt()
                },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel(
                title = stringResource(R.string.settings_permissions_title),
                subtitle = stringResource(R.string.settings_permissions_subtitle),
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        RollingStatusBadge(
                            number = healthState.coreReadyCount,
                            suffix = stringResource(
                                R.string.settings_permissions_ready_suffix,
                                SystemHealthState.CORE_CHECK_COUNT,
                            ),
                            tone = if (healthState.isAllCoreReady) StatusTone.SUCCESS else StatusTone.WARNING,
                        )
                        IconButton(onClick = onRefreshDiagnostics) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.settings_refresh_diag_desc),
                                tint = scheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
            RestrictedSettingsGuideCard(
                listenerEnabled = healthState.notificationListenerEnabled,
                accessibilityEnabled = healthState.accessibilityKeepAliveEnabled,
                onOpenAppInfo = {
                    if (!SystemHealthChecker.openAppDetailsSettings(context)) {
                        onShowMessage(openAppDetailsFailedText)
                    }
                },
            )
            TonalSectionCard(
                containerColor = scheme.surfaceContainerLow,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            ) {
                SettingSwitchRow(
                    title = stringResource(R.string.settings_keepalive_title),
                    summary = stringResource(R.string.settings_keepalive_summary),
                    checked = settingsState.keepAliveEnabled,
                    onCheckedChange = onToggleKeepAlive,
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_listener_title),
                    ready = healthState.listenerReady,
                    pending = healthState.notificationListenerEnabled && !healthState.listenerConnected,
                    detail = stringResource(
                        when {
                            healthState.listenerReady -> R.string.settings_perm_listener_ready
                            healthState.notificationListenerEnabled -> R.string.settings_perm_listener_pending
                            else -> R.string.settings_perm_listener_needed
                        },
                    ),
                    actionLabel = stringResource(
                        if (healthState.listenerReady) {
                            R.string.settings_action_enabled
                        } else {
                            R.string.settings_action_enable
                        },
                    ),
                    onAction = {
                        if (!SystemHealthChecker.openNotificationListenerSettings(context)) {
                            onShowMessage(openSettingsFailedText)
                        }
                    },
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_post_title),
                    ready = healthState.postNotificationsGranted,
                    detail = stringResource(
                        if (healthState.postNotificationsGranted) {
                            R.string.settings_perm_post_ready
                        } else {
                            R.string.settings_perm_post_needed
                        },
                    ),
                    actionLabel = stringResource(
                        if (healthState.postNotificationsGranted) {
                            R.string.settings_action_enabled
                        } else {
                            R.string.settings_action_grant
                        },
                    ),
                    onAction = onRequestPostNotificationsOrOpenSettings,
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_sensitive_title),
                    ready = healthState.sensitiveNotificationsGranted,
                    detail = stringResource(
                        when {
                            healthState.sensitiveNotificationsGranted -> R.string.settings_perm_sensitive_ready
                            shizukuGrantInProgress -> R.string.settings_perm_sensitive_granting
                            shizukuAvailability == ShizukuAvailability.READY ||
                                shizukuAvailability == ShizukuAvailability.PERMISSION_REQUIRED ->
                                R.string.settings_perm_sensitive_shizuku
                            else -> R.string.settings_perm_sensitive_needed
                        },
                    ),
                    actionLabel = stringResource(
                        when {
                            healthState.sensitiveNotificationsGranted -> R.string.settings_action_enabled
                            shizukuGrantInProgress -> R.string.settings_action_granting
                            else -> R.string.settings_action_grant
                        },
                    ),
                    onAction = onOpenSensitiveNotificationAuth,
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_promoted_title),
                    ready = healthState.promotedNotificationsAllowed,
                    detail = stringResource(
                        if (healthState.promotedNotificationsAllowed) {
                            R.string.settings_perm_promoted_ready
                        } else {
                            R.string.settings_perm_promoted_needed
                        },
                    ),
                    actionLabel = stringResource(
                        if (healthState.promotedNotificationsAllowed) {
                            R.string.settings_action_allowed
                        } else {
                            R.string.settings_action_setup
                        },
                    ),
                    onAction = onOpenPromotionSettings,
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_battery_title),
                    ready = healthState.batteryOptimizationIgnored,
                    detail = stringResource(
                        if (healthState.batteryOptimizationIgnored) {
                            R.string.settings_perm_battery_ready
                        } else {
                            R.string.settings_perm_battery_needed
                        },
                    ),
                    actionLabel = stringResource(
                        if (healthState.batteryOptimizationIgnored) {
                            R.string.settings_action_unrestricted
                        } else {
                            R.string.settings_action_request
                        },
                    ),
                    onAction = {
                        if (!SystemHealthChecker.openBatteryOptimizationSettings(context)) {
                            onShowMessage(openSettingsFailedText)
                        }
                    },
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_overlay_title),
                    ready = healthState.overlayPermissionGranted,
                    optional = true,
                    detail = stringResource(
                        if (healthState.overlayPermissionGranted) {
                            R.string.settings_perm_overlay_ready
                        } else {
                            R.string.settings_perm_overlay_needed
                        },
                    ),
                    actionLabel = stringResource(
                        if (healthState.overlayPermissionGranted) {
                            R.string.settings_action_enabled
                        } else {
                            R.string.settings_action_grant
                        },
                    ),
                    onAction = {
                        if (!SystemHealthChecker.openOverlayPermissionSettings(context)) {
                            onShowMessage(openOverlaySettingsFailedText)
                        }
                    },
                )

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
                HealthCheckRow(
                    title = stringResource(R.string.settings_perm_a11y_title),
                    ready = healthState.accessibilityReady,
                    pending = healthState.accessibilityKeepAliveEnabled && !healthState.accessibilityConnected,
                    optional = true,
                    detail = stringResource(
                        when {
                            healthState.accessibilityReady -> R.string.settings_perm_a11y_ready
                            healthState.accessibilityKeepAliveEnabled -> R.string.settings_perm_a11y_pending
                            else -> R.string.settings_perm_a11y_needed
                        },
                    ),
                    actionLabel = stringResource(
                        if (healthState.accessibilityReady) {
                            R.string.settings_action_enabled
                        } else {
                            R.string.settings_action_setup
                        },
                    ),
                    onAction = {
                        if (!SystemHealthChecker.openAccessibilitySettings(context)) {
                            onShowMessage(openSettingsFailedText)
                        }
                    },
                )
            }
        }

        // Expandable Developer Raw Fields
        TonalSectionCard(
            containerColor = scheme.surfaceContainer,
            contentPadding = PaddingValues(14.dp),
        ) {
            val rawChevronRotation by animateFloatAsState(
                targetValue = if (showRawDiagnostics) 180f else 0f,
                animationSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
                label = "raw_diag_chevron_rotation",
            )
            val rawHeaderInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(rawHeaderInteraction)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = rawHeaderInteraction,
                        indication = LocalIndication.current,
                    ) {
                        view.performTickHaptic()
                        showRawDiagnostics = !showRawDiagnostics
                    }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_raw_diag_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_expand_more),
                    contentDescription = stringResource(
                        if (showRawDiagnostics) {
                            R.string.settings_raw_diag_collapse
                        } else {
                            R.string.settings_raw_diag_expand
                        },
                    ),
                    modifier = Modifier.graphicsLayer { rotationZ = rawChevronRotation },
                )
            }
            AnimatedVisibility(
                visible = showRawDiagnostics,
                enter = Motion.expandVerticalEnter(reducedMotion),
                exit = Motion.shrinkVerticalExit(reducedMotion),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.surfaceContainerLowest,
                ) {
                    Text(
                        text = rawDiagnosticsText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // GitHub project repository entry
        val githubInteraction = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(githubInteraction),
            onClick = onOpenGitHubRepository,
            interactionSource = githubInteraction,
            shape = RoundedCornerShape(22.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.40f)),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_github),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_github_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.settings_github_subtitle, appVersionName),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_open_in_new),
                    contentDescription = stringResource(R.string.settings_github_open_desc),
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun HealthCheckRow(
    title: String,
    ready: Boolean,
    pending: Boolean = false,
    optional: Boolean = false,
    detail: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    val reducedMotion = rememberReducedMotion()
    val colorSpec = Motion.colorSpec(reducedMotion)
    val rowInteraction = remember { MutableInteractionSource() }
    val dotColor by animateColorAsState(
        targetValue = when {
            ready -> semantic.success
            pending -> semantic.warning
            optional -> scheme.onSurfaceVariant
            else -> scheme.error
        },
        animationSpec = colorSpec,
        label = "health_dot_color",
    )
    val actionColor by animateColorAsState(
        targetValue = if (ready) scheme.onSurfaceVariant else scheme.primary,
        animationSpec = colorSpec,
        label = "health_action_color",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(rowInteraction)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = rowInteraction,
                indication = LocalIndication.current,
                onClick = onAction,
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = actionColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
