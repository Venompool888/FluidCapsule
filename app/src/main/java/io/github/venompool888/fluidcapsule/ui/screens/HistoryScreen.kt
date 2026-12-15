package io.github.venompool888.fluidcapsule.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.history.HistoryTransferAction
import io.github.venompool888.fluidcapsule.history.HistoryTransferState
import io.github.venompool888.fluidcapsule.history.NotificationHistoryAppGroup
import io.github.venompool888.fluidcapsule.history.NotificationHistoryEntry
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.AppRuleActivity
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import io.github.venompool888.fluidcapsule.ui.components.AppIconBadge
import io.github.venompool888.fluidcapsule.ui.components.BackupExportPassphraseDialog
import io.github.venompool888.fluidcapsule.ui.components.ConfirmAlertDialog
import io.github.venompool888.fluidcapsule.ui.components.RelativeTimeFormatter
import io.github.venompool888.fluidcapsule.ui.components.RollingStatusBadge
import io.github.venompool888.fluidcapsule.ui.components.SettingSwitchRow
import io.github.venompool888.fluidcapsule.ui.components.StatusBadge
import io.github.venompool888.fluidcapsule.ui.components.StatusTone
import io.github.venompool888.fluidcapsule.ui.components.TonalSectionCard
import io.github.venompool888.fluidcapsule.ui.components.splitFormattedAroundNumber
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.RollingNumberText
import io.github.venompool888.fluidcapsule.ui.motion.performConfirmHaptic
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.state.HistoryDecisionFilter
import io.github.venompool888.fluidcapsule.ui.state.HistorySortMode
import io.github.venompool888.fluidcapsule.ui.state.HistoryUiState
import io.github.venompool888.fluidcapsule.ui.theme.FluidBrandPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    historyState: HistoryUiState,
    transferState: HistoryTransferState,
    bottomContentPadding: Dp,
    onSearchQueryChange: (String) -> Unit,
    onDecisionFilterChange: (HistoryDecisionFilter) -> Unit,
    onSortModeChange: (HistorySortMode) -> Unit,
    onTogglePrivacyBlur: () -> Unit,
    onToggleAppGroup: (String) -> Unit,
    onTogglePackageRecordHistory: (String, Boolean) -> Unit,
    onCopyOtp: (String) -> Unit,
    onCopyBody: (String) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onDeletePackage: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onToggleRecording: (Boolean) -> Unit,
    onChangeRetentionPolicy: (HistoryRetentionPolicy) -> Unit,
    onExportHistory: () -> Unit,
    onExportHistoryEncrypted: (CharArray?) -> Unit = {},
    onImportHistory: () -> Unit,
    onBlockedActionMessage: (String) -> Unit,
    onLoadMoreHistory: () -> Unit = {},
    onLoadMoreGroupHistory: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val layoutDirection = LocalLayoutDirection.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val busyRetryMessage = stringResource(R.string.history_busy_retry)

    var showManageSheet by remember { mutableStateOf(false) }
    var selectedEntry by remember { mutableStateOf<NotificationHistoryEntry?>(null) }
    var pendingDeleteEntry by remember { mutableStateOf<NotificationHistoryEntry?>(null) }
    var pendingDeleteGroup by remember { mutableStateOf<NotificationHistoryAppGroup?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showEncryptedExportDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("history_list"),
        contentPadding = PaddingValues(
            start = horizontalInsets.calculateStartPadding(layoutDirection) + 16.dp,
            end = horizontalInsets.calculateEndPadding(layoutDirection) + 16.dp,
            top = statusBarTop + 12.dp,
            bottom = bottomContentPadding + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "history_top_card") {
            val isDarkSurface = scheme.surface.luminance() < 0.5f
            val heroAlpha = if (isDarkSurface) 0.18f else 0.10f
            val heroBrush = Brush.linearGradient(
                colors = listOf(
                    FluidBrandPalette.Indigo.copy(alpha = heroAlpha),
                    FluidBrandPalette.Sky.copy(alpha = heroAlpha),
                    FluidBrandPalette.Violet.copy(alpha = heroAlpha),
                ),
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = scheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = FluidBrandPalette.Indigo.copy(alpha = if (isDarkSurface) 0.28f else 0.14f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(heroBrush)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.history_top_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        val recordingLabel = stringResource(
                            if (historyState.recordingEnabled) {
                                R.string.history_state_recording
                            } else {
                                R.string.history_state_paused
                            },
                        )
                        val totalCountInt = historyState.totalCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                        val (totalPrefix, totalSuffix) = splitFormattedAroundNumber(
                            pluralStringResource(
                                R.plurals.history_total_records,
                                totalCountInt,
                                recordingLabel,
                                totalCountInt,
                            ),
                            totalCountInt.toLong(),
                        )
                        RollingNumberText(
                            number = totalCountInt.toLong(),
                            prefix = totalPrefix,
                            suffix = totalSuffix,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val headerView = LocalView.current
                    val manageInteraction = remember { MutableInteractionSource() }
                    val blurToggleDesc = stringResource(
                        if (historyState.privacyBlurEnabled) {
                            R.string.history_privacy_disable_desc
                        } else {
                            R.string.history_privacy_enable_desc
                        },
                    )
                    val blurStateDesc = stringResource(
                        if (historyState.privacyBlurEnabled) {
                            R.string.history_privacy_on_desc
                        } else {
                            R.string.history_privacy_off_desc
                        },
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = {
                                headerView.performTickHaptic()
                                onTogglePrivacyBlur()
                            },
                            modifier = Modifier.semantics {
                                contentDescription = blurToggleDesc
                                stateDescription = blurStateDesc
                            },
                        ) {
                            if (historyState.privacyBlurEnabled) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_lock_open),
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { showManageSheet = true },
                            interactionSource = manageInteraction,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .pressScale(manageInteraction)
                                .testTag("history_manage_button"),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings_backup_restore),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.history_manage_btn),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        item(key = "history_search") {
            OutlinedTextField(
                value = historyState.searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.history_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (historyState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.apps_clear_search_desc),
                            )
                        }
                    }
                },
                shape = CircleShape,
            )
        }

        item(key = "history_sort_and_filters") {
            val filterView = LocalView.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = HistorySortMode.entries
                    modes.forEachIndexed { index, mode ->
                        val showAppCount = mode == HistorySortMode.APP_COUNT &&
                            historyState.sortMode == HistorySortMode.APP_COUNT
                        SegmentedButton(
                            selected = historyState.sortMode == mode,
                            onClick = {
                                if (historyState.sortMode != mode) {
                                    filterView.performTickHaptic()
                                }
                                onSortModeChange(mode)
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            label = {
                                if (showAppCount) {
                                    val (appsPrefix, appsSuffix) = splitFormattedAroundNumber(
                                        pluralStringResource(
                                            R.plurals.history_sort_apps_count,
                                            historyState.appGroups.size,
                                            historyState.appGroups.size,
                                        ),
                                        historyState.appGroups.size.toLong(),
                                    )
                                    RollingNumberText(
                                        number = historyState.appGroups.size,
                                        prefix = appsPrefix,
                                        suffix = appsSuffix,
                                        maxLines = 1,
                                    )
                                } else {
                                    Text(
                                        text = stringResource(mode.labelRes),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HistoryDecisionFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = historyState.decisionFilter == filter,
                            onClick = {
                                filterView.performTickHaptic()
                                onDecisionFilterChange(filter)
                            },
                            label = {
                                Text(
                                    text = stringResource(filter.labelRes),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                        )
                    }
                }
            }
        }

        item(key = "privacy_blur_banner") {
            AnimatedVisibility(
                visible = historyState.privacyBlurEnabled,
                enter = Motion.expandVerticalEnter(reducedMotion),
                exit = Motion.shrinkVerticalExit(reducedMotion),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                ) {
                    Text(
                        text = stringResource(R.string.history_blur_banner),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        item(key = "history_loading_bar") {
            val hasVisibleItems = if (historyState.sortMode == HistorySortMode.TIME) {
                historyState.timelineEntries.isNotEmpty()
            } else {
                historyState.appGroups.isNotEmpty()
            }
            AnimatedVisibility(
                visible = historyState.isLoading && hasVisibleItems,
                enter = Motion.expandVerticalEnter(reducedMotion),
                exit = Motion.shrinkVerticalExit(reducedMotion),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        if (historyState.sortMode == HistorySortMode.TIME) {
            if (historyState.timelineEntries.isEmpty()) {
                if (historyState.isLoading) {
                    item(key = "history_loading_timeline") {
                        HistoryLoadingPlaceholder()
                    }
                } else {
                    item(key = "history_empty_timeline") {
                        HistoryEmptyPlaceholder(hasTotal = historyState.totalCount > 0L)
                    }
                }
            } else {
                items(
                    items = historyState.timelineEntries,
                    key = { "entry:${it.id}" },
                ) { entry ->
                    HistoryEntryCard(
                        entry = entry,
                        otpCode = historyState.entryOtps[entry.id] ?: entry.otpCode,
                        blurred = historyState.privacyBlurEnabled,
                        nested = false,
                        onClick = { selectedEntry = entry },
                        onCopyOtp = { code -> onCopyOtp(code) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
                            placementSpec = Motion.specOrSnap(reducedMotion, Motion.SmoothIntOffset),
                            fadeOutSpec = Motion.specOrSnap(reducedMotion, Motion.Snappy),
                        ),
                    )
                }
                if (historyState.timelineHasMore || historyState.timelineReachedHardCap) {
                    item(key = "history_timeline_footer") {
                        HistoryPaginationFooter(
                            shownCount = historyState.timelineEntries.size,
                            totalCount = historyState.timelineTotalMatching.takeIf { it > 0L },
                            reachedHardCap = historyState.timelineReachedHardCap,
                            isLoadingMore = historyState.isLoadingMore,
                            onLoadMore = onLoadMoreHistory,
                        )
                    }
                }
            }
        } else {
            if (historyState.appGroups.isEmpty()) {
                if (historyState.isLoading) {
                    item(key = "history_loading_groups") {
                        HistoryLoadingPlaceholder()
                    }
                } else {
                    item(key = "history_empty_groups") {
                        HistoryEmptyPlaceholder(hasTotal = historyState.totalCount > 0L)
                    }
                }
            } else {
                historyState.appGroups.forEach { group ->
                    val pkg = group.sourcePackage
                    val expanded = pkg in historyState.expandedPackages
                    val groupLoading = pkg in historyState.loadingGroupPackages
                    val entries = historyState.expandedGroupEntries[pkg].orEmpty()
                    val recordingPackage = historyState.packageRecordHistory[pkg] ?: true
                    val groupHasMore = historyState.groupHasMore[pkg] == true
                    val groupHardCap = historyState.groupReachedHardCap[pkg] == true

                    item(key = "group:$pkg") {
                        AppGroupHeaderCard(
                            group = group,
                            expanded = expanded,
                            recordingPackage = recordingPackage,
                            onToggleExpand = { onToggleAppGroup(pkg) },
                            onEditRule = {
                                context.startActivity(
                                    Intent(context, AppRuleActivity::class.java).apply {
                                        putExtra(AppRuleActivity.EXTRA_PACKAGE, pkg)
                                        putExtra(AppRuleActivity.EXTRA_LABEL, group.sourceLabel)
                                    },
                                )
                            },
                            onToggleRecordPackage = {
                                onTogglePackageRecordHistory(pkg, !recordingPackage)
                            },
                            onRequestDeletePackage = {
                                if (transferState != HistoryTransferState.Idle) {
                                    onBlockedActionMessage(busyRetryMessage)
                                } else {
                                    pendingDeleteGroup = group
                                }
                            },
                            modifier = Modifier.animateItem(
                                fadeInSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
                                placementSpec = Motion.specOrSnap(reducedMotion, Motion.SmoothIntOffset),
                                fadeOutSpec = Motion.specOrSnap(reducedMotion, Motion.Snappy),
                            ),
                        )
                    }

                    if (expanded) {
                        if (groupLoading && entries.isEmpty()) {
                            item(key = "group_loading:$pkg") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Text(
                                        text = stringResource(R.string.history_loading),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else if (entries.isEmpty()) {
                            item(key = "group_empty:$pkg") {
                                Text(
                                    text = stringResource(R.string.history_group_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 4.dp),
                                )
                            }
                        } else {
                            items(
                                items = entries,
                                key = { "group_entry:$pkg:${it.id}" },
                            ) { entry ->
                                HistoryEntryCard(
                                    entry = entry,
                                    otpCode = historyState.entryOtps[entry.id] ?: entry.otpCode,
                                    blurred = historyState.privacyBlurEnabled,
                                    nested = true,
                                    onClick = { selectedEntry = entry },
                                    onCopyOtp = onCopyOtp,
                                    modifier = Modifier
                                        .padding(start = 12.dp)
                                        .animateItem(
                                            fadeInSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
                                            placementSpec = Motion.specOrSnap(reducedMotion, Motion.SmoothIntOffset),
                                            fadeOutSpec = Motion.specOrSnap(reducedMotion, Motion.Snappy),
                                        ),
                                )
                            }
                            if (groupHasMore || groupHardCap) {
                                item(key = "group_footer:$pkg") {
                                    HistoryPaginationFooter(
                                        shownCount = entries.size,
                                        totalCount = historyState.groupTotalMatching[pkg]?.takeIf { it > 0L },
                                        reachedHardCap = groupHardCap,
                                        isLoadingMore = groupLoading,
                                        onLoadMore = { onLoadMoreGroupHistory(pkg) },
                                        modifier = Modifier.padding(start = 12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        HistoryDetailSheet(
            entry = entry,
            otpCode = historyState.entryOtps[entry.id] ?: entry.otpCode,
            blurred = historyState.privacyBlurEnabled,
            onDismiss = { selectedEntry = null },
            onCopyOtp = { code -> onCopyOtp(code) },
            onCopyBody = { text -> onCopyBody(text) },
            onEditAppRule = {
                selectedEntry = null
                context.startActivity(
                    Intent(context, AppRuleActivity::class.java).apply {
                        putExtra(AppRuleActivity.EXTRA_PACKAGE, entry.sourcePackage)
                        putExtra(AppRuleActivity.EXTRA_LABEL, entry.sourceLabel)
                    },
                )
            },
            onRequestDelete = {
                if (transferState != HistoryTransferState.Idle) {
                    onBlockedActionMessage(busyRetryMessage)
                } else {
                    pendingDeleteEntry = entry
                }
            },
        )
    }

    if (showManageSheet) {
        HistoryManageSheet(
            historyState = historyState,
            transferState = transferState,
            onDismiss = { showManageSheet = false },
            onToggleRecording = onToggleRecording,
            onChangeRetentionPolicy = onChangeRetentionPolicy,
            onExportHistory = onExportHistory,
            onRequestEncryptedExport = {
                if (transferState != HistoryTransferState.Idle) {
                    onBlockedActionMessage(busyRetryMessage)
                } else {
                    showEncryptedExportDialog = true
                }
            },
            onImportHistory = onImportHistory,
            onRequestClearAll = {
                if (transferState != HistoryTransferState.Idle) {
                    onBlockedActionMessage(busyRetryMessage)
                } else {
                    showClearAllConfirm = true
                }
            },
        )
    }

    if (showEncryptedExportDialog) {
        BackupExportPassphraseDialog(
            onConfirm = { passphrase ->
                showEncryptedExportDialog = false
                onExportHistoryEncrypted(passphrase)
            },
            onDismiss = { showEncryptedExportDialog = false },
        )
    }

    pendingDeleteEntry?.let { entry ->
        ConfirmAlertDialog(
            title = stringResource(R.string.history_delete_entry_title),
            message = "${entry.sourceLabel} · ${entry.title.ifBlank { stringResource(R.string.history_untitled) }}",
            confirmLabel = stringResource(R.string.common_delete),
            isDestructive = true,
            onConfirm = {
                val id = entry.id
                pendingDeleteEntry = null
                selectedEntry = null
                onDeleteEntry(id)
            },
            onDismiss = { pendingDeleteEntry = null },
        )
    }

    pendingDeleteGroup?.let { group ->
        ConfirmAlertDialog(
            title = stringResource(
                R.string.history_delete_group_title,
                group.sourceLabel.ifBlank { group.sourcePackage },
            ),
            message = stringResource(R.string.history_delete_group_msg),
            confirmLabel = stringResource(R.string.common_delete),
            isDestructive = true,
            onConfirm = {
                val pkg = group.sourcePackage
                pendingDeleteGroup = null
                onDeletePackage(pkg)
            },
            onDismiss = { pendingDeleteGroup = null },
        )
    }

    if (showClearAllConfirm) {
        ConfirmAlertDialog(
            title = stringResource(R.string.history_clear_all_title),
            message = stringResource(R.string.history_clear_all_msg),
            confirmLabel = stringResource(R.string.history_clear_all_confirm),
            isDestructive = true,
            onConfirm = {
                showClearAllConfirm = false
                onClearAllHistory()
            },
            onDismiss = { showClearAllConfirm = false },
        )
    }
}

@Composable
private fun HistoryLoadingPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
        Text(
            text = stringResource(R.string.history_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryPaginationFooter(
    shownCount: Int,
    totalCount: Long?,
    reachedHardCap: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    TonalSectionCard(
        modifier = modifier,
        containerColor = scheme.surfaceContainer,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        val summary = when {
            reachedHardCap -> pluralStringResource(
                R.plurals.history_truncated_cap_notice,
                shownCount,
                shownCount,
            )
            totalCount != null && totalCount > shownCount -> pluralStringResource(
                R.plurals.history_truncated_total_notice,
                totalCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                shownCount,
                totalCount,
            )
            else -> pluralStringResource(
                R.plurals.history_truncated_more_notice,
                shownCount,
                shownCount,
            )
        }
        Text(
            text = summary,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        if (!reachedHardCap) {
            Spacer(modifier = Modifier.height(8.dp))
            FilledTonalButton(
                onClick = onLoadMore,
                enabled = !isLoadingMore,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.history_load_more_btn))
            }
        }
    }
}

@Composable
private fun HistoryEmptyPlaceholder(hasTotal: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(
                if (hasTotal) R.string.history_empty_filtered else R.string.history_empty_all,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryEntryCard(
    entry: NotificationHistoryEntry,
    otpCode: String?,
    blurred: Boolean,
    nested: Boolean,
    onClick: () -> Unit,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalContext.current.activeLocale()
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val blurRadius by animateDpAsState(
        targetValue = if (blurred) 8.dp else 0.dp,
        animationSpec = Motion.specOrSnap(reducedMotion, Motion.SmoothDp),
        label = "history_blur_radius",
    )
    val (decisionLabel, decisionTone) = historyDecisionPresentation(entry.decision)
    val titleText = entry.title.takeIf(String::isNotBlank)
        ?: entry.sourceLabel.ifBlank { stringResource(R.string.history_untitled_notif) }
    val bodyText = entry.primaryText.takeIf(String::isNotBlank)
        ?: entry.combinedText.takeIf(String::isNotBlank)
        ?: stringResource(R.string.history_no_body)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interactionSource),
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(if (nested) 16.dp else 20.dp),
        color = if (nested) scheme.surfaceContainerHigh else scheme.surfaceContainerLow,
        border = if (nested) null else BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (!nested) {
                AppIconBadge(
                    packageName = entry.sourcePackage,
                    label = entry.sourceLabel,
                    size = 42.dp,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.sourceLabel.ifBlank { entry.sourcePackage },
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = RelativeTimeFormatter.format(entry.postedAtMillis, locale = locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }

                val obscuredContentDesc = stringResource(R.string.history_entry_blurred_a11y)
                Column(
                    modifier = Modifier
                        .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                        .then(
                            if (blurred) {
                                Modifier.clearAndSetSemantics {
                                    contentDescription = obscuredContentDesc
                                }
                            } else {
                                Modifier
                            },
                        ),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = bodyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(text = decisionLabel, tone = decisionTone)
                    if (otpCode != null && !blurred) {
                        AssistChip(
                            onClick = {
                                view.performConfirmHaptic()
                                onCopyOtp(otpCode)
                            },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_content_copy),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.history_copy_otp_chip, otpCode),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppGroupHeaderCard(
    group: NotificationHistoryAppGroup,
    expanded: Boolean,
    recordingPackage: Boolean,
    onToggleExpand: () -> Unit,
    onEditRule: () -> Unit,
    onToggleRecordPackage: () -> Unit,
    onRequestDeletePackage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalContext.current.activeLocale()
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()
    val headerInteraction = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (expanded) scheme.primaryContainer.copy(alpha = 0.25f) else scheme.surfaceContainerLow,
        animationSpec = Motion.colorSpec(reducedMotion),
        label = "group_card_bg",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
        label = "group_chevron_rotation",
    )
    TonalSectionCard(
        modifier = modifier,
        containerColor = containerColor,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(headerInteraction)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = headerInteraction,
                    indication = LocalIndication.current,
                ) {
                    view.performTickHaptic()
                    onToggleExpand()
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconBadge(
                packageName = group.sourcePackage,
                label = group.sourceLabel,
                size = 46.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = group.sourceLabel.ifBlank { group.sourcePackage },
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val groupCountInt = group.notificationCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    val (groupPrefix, groupSuffix) = splitFormattedAroundNumber(
                        pluralStringResource(
                            R.plurals.history_group_count,
                            groupCountInt,
                            groupCountInt,
                        ),
                        groupCountInt.toLong(),
                    )
                    RollingStatusBadge(
                        number = group.notificationCount,
                        prefix = groupPrefix,
                        suffix = groupSuffix,
                        tone = StatusTone.PRIMARY,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.history_group_latest_prefix,
                        RelativeTimeFormatter.format(group.latestCapturedAtMillis, locale = locale),
                        group.sourcePackage,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_expand_more),
                contentDescription = stringResource(
                    if (expanded) R.string.history_collapse else R.string.history_expand,
                ),
                tint = scheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = Motion.expandVerticalEnter(reducedMotion),
            exit = Motion.shrinkVerticalExit(reducedMotion),
        ) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val editRuleInteraction = remember { MutableInteractionSource() }
                    val recordPkgInteraction = remember { MutableInteractionSource() }
                    val deletePkgInteraction = remember { MutableInteractionSource() }
                    FilledTonalButton(
                        onClick = onEditRule,
                        interactionSource = editRuleInteraction,
                        modifier = Modifier.pressScale(editRuleInteraction),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tune),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.history_edit_rule_btn),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    OutlinedButton(
                        onClick = onToggleRecordPackage,
                        interactionSource = recordPkgInteraction,
                        modifier = Modifier.pressScale(recordPkgInteraction),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (recordingPackage) {
                                    R.string.history_stop_recording_app
                                } else {
                                    R.string.history_resume_recording_app
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    TextButton(
                        onClick = onRequestDeletePackage,
                        interactionSource = deletePkgInteraction,
                        modifier = Modifier.pressScale(deletePkgInteraction),
                        colors = ButtonDefaults.textButtonColors(contentColor = scheme.error),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_outline),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.history_delete_app_btn),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDetailSheet(
    entry: NotificationHistoryEntry,
    otpCode: String?,
    blurred: Boolean,
    onDismiss: () -> Unit,
    onCopyOtp: (String) -> Unit,
    onCopyBody: (String) -> Unit,
    onEditAppRule: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val locale = LocalContext.current.activeLocale()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheme = MaterialTheme.colorScheme
    val (decisionLabel, decisionTone) = historyDecisionPresentation(entry.decision)
    var revealBlurred by remember(entry.id) { mutableStateOf(!blurred) }
    val fullBody = entry.combinedText.takeIf(String::isNotBlank)
        ?: entry.primaryText.takeIf(String::isNotBlank)
        ?: stringResource(R.string.history_no_body)
    val fullTime = remember(entry.postedAtMillis, locale) {
        val pattern = when (locale.appLocaleBucket()) {
            AppLocaleBucket.ZH -> "yyyy年M月d日 HH:mm:ss"
            AppLocaleBucket.RU -> "d MMM yyyy, HH:mm:ss"
            AppLocaleBucket.EN -> "MMM d, yyyy HH:mm:ss"
        }
        SimpleDateFormat(pattern, locale).format(Date(entry.postedAtMillis))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIconBadge(
                    packageName = entry.sourcePackage,
                    label = entry.sourceLabel,
                    size = 46.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.sourceLabel.ifBlank { entry.sourcePackage },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "$fullTime (${RelativeTimeFormatter.format(entry.postedAtMillis, locale = locale)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        text = entry.sourcePackage,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusBadge(text = decisionLabel, tone = decisionTone)
                if (entry.decisionDetail.isNotBlank()) {
                    Text(
                        text = entry.decisionDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            val isContentHidden = blurred && !revealBlurred
            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                if (isContentHidden) {
                    Text(
                        text = stringResource(R.string.history_detail_blur_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { revealBlurred = true }) {
                        Text(stringResource(R.string.history_detail_reveal))
                    }
                } else {
                    SelectionContainer {
                        Column {
                            if (entry.title.isNotBlank()) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                            Text(
                                text = fullBody,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (otpCode != null && !isContentHidden) {
                val copyOtpInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = { onCopyOtp(otpCode) },
                    interactionSource = copyOtpInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(copyOtpInteraction),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_content_copy),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.history_detail_copy_otp, otpCode))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val copyBodyInteraction = remember { MutableInteractionSource() }
                val editRuleInteraction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = {
                        if (!isContentHidden) {
                            onCopyBody(fullBody)
                        }
                    },
                    enabled = !isContentHidden,
                    interactionSource = copyBodyInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(copyBodyInteraction, enabled = !isContentHidden),
                ) {
                    Text(
                        text = stringResource(R.string.history_detail_copy_body),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onEditAppRule,
                    interactionSource = editRuleInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(editRuleInteraction),
                ) {
                    Text(
                        text = stringResource(R.string.history_detail_edit_rule),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val deleteInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onRequestDelete,
                interactionSource = deleteInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(deleteInteraction),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_outline),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.history_detail_delete))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HistoryManageSheet(
    historyState: HistoryUiState,
    transferState: HistoryTransferState,
    onDismiss: () -> Unit,
    onToggleRecording: (Boolean) -> Unit,
    onChangeRetentionPolicy: (HistoryRetentionPolicy) -> Unit,
    onExportHistory: () -> Unit,
    onRequestEncryptedExport: () -> Unit,
    onImportHistory: () -> Unit,
    onRequestClearAll: () -> Unit,
) {
    val locale = LocalContext.current.activeLocale()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val transferBusy = transferState != HistoryTransferState.Idle

    var showCustomRetention by remember { mutableStateOf(false) }
    var customUnit by remember(historyState.retentionPolicy) {
        mutableStateOf(historyState.retentionPolicy.unit)
    }
    var customValue by remember(historyState.retentionPolicy) {
        mutableIntStateOf(historyState.retentionPolicy.value.takeIf { it > 0 } ?: 30)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.history_manage_title),
                style = MaterialTheme.typography.titleLarge,
            )

            if (transferBusy) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val statusText = when (transferState) {
                            is HistoryTransferState.Working -> transferState.message
                            is HistoryTransferState.PassphraseRequired -> stringResource(R.string.backup_passphrase_unlock_title)
                            is HistoryTransferState.Picking -> stringResource(
                                if (transferState.action == HistoryTransferAction.EXPORT) {
                                    R.string.history_pick_save
                                } else {
                                    R.string.history_pick_file
                                },
                            )
                            else -> stringResource(R.string.history_processing)
                        }
                        Text(text = statusText, style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            TonalSectionCard(
                containerColor = scheme.surfaceContainerLow,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                val recordSwitchTitle = stringResource(R.string.history_record_switch_title)
                SettingSwitchRow(
                    title = recordSwitchTitle,
                    summary = stringResource(R.string.history_record_switch_summary),
                    checked = historyState.recordingEnabled,
                    onCheckedChange = onToggleRecording,
                    switchContentDescription = recordSwitchTitle,
                )
            }

            TonalSectionCard(
                containerColor = scheme.surfaceContainerLow,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.history_retention_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    StatusBadge(
                        text = historyState.retentionPolicy.localizedLabel(locale),
                        tone = StatusTone.PRIMARY,
                    )
                }
                Text(
                    text = stringResource(R.string.history_retention_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )

                val presets = listOf(
                    HistoryRetentionPolicy(7, HistoryRetentionUnit.DAYS),
                    HistoryRetentionPolicy(30, HistoryRetentionUnit.DAYS),
                    HistoryRetentionPolicy(3, HistoryRetentionUnit.MONTHS),
                    HistoryRetentionPolicy(1, HistoryRetentionUnit.YEARS),
                    HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = !showCustomRetention && historyState.retentionPolicy == preset,
                            enabled = !transferBusy,
                            onClick = {
                                showCustomRetention = false
                                onChangeRetentionPolicy(preset)
                            },
                            label = { Text(preset.localizedLabel(locale)) },
                        )
                    }
                    FilterChip(
                        selected = showCustomRetention,
                        enabled = !transferBusy,
                        onClick = { showCustomRetention = !showCustomRetention },
                        label = { Text(stringResource(R.string.history_retention_custom)) },
                    )
                }

                AnimatedVisibility(
                    visible = showCustomRetention,
                    enter = Motion.expandVerticalEnter(reducedMotion),
                    exit = Motion.shrinkVerticalExit(reducedMotion),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val unitOptions = listOf(
                            HistoryRetentionUnit.DAYS to stringResource(R.string.history_unit_days),
                            HistoryRetentionUnit.MONTHS to stringResource(R.string.history_unit_months),
                            HistoryRetentionUnit.YEARS to stringResource(R.string.history_unit_years),
                            HistoryRetentionUnit.FOREVER to stringResource(R.string.history_unit_forever),
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            unitOptions.forEachIndexed { index, (unit, label) ->
                                SegmentedButton(
                                    selected = customUnit == unit,
                                    enabled = !transferBusy,
                                    onClick = { customUnit = unit },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = unitOptions.size,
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

                        if (customUnit != HistoryRetentionUnit.FOREVER) {
                            val decInteraction = remember { MutableInteractionSource() }
                            val incInteraction = remember { MutableInteractionSource() }
                            val canDec = !transferBusy && customValue > HistoryRetentionPolicy.MIN_VALUE
                            val canInc = !transferBusy && customValue < HistoryRetentionPolicy.MAX_VALUE
                            val (unitPrefix, unitSuffix) = splitFormattedAroundNumber(
                                HistoryRetentionPolicy(customValue, customUnit).localizedLabel(locale),
                                customValue.toLong(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalIconButton(
                                    enabled = canDec,
                                    interactionSource = decInteraction,
                                    modifier = Modifier.pressScale(decInteraction, enabled = canDec),
                                    onClick = {
                                        customValue = (customValue - 1).coerceAtLeast(HistoryRetentionPolicy.MIN_VALUE)
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_remove),
                                        contentDescription = stringResource(R.string.history_retention_dec_desc),
                                    )
                                }
                                RollingNumberText(
                                    number = customValue,
                                    prefix = unitPrefix,
                                    suffix = unitSuffix,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                FilledTonalIconButton(
                                    enabled = canInc,
                                    interactionSource = incInteraction,
                                    modifier = Modifier.pressScale(incInteraction, enabled = canInc),
                                    onClick = {
                                        customValue = (customValue + 1).coerceAtMost(HistoryRetentionPolicy.MAX_VALUE)
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = stringResource(R.string.history_retention_inc_desc),
                                    )
                                }
                            }
                        }

                        val applyInteraction = remember { MutableInteractionSource() }
                        FilledTonalButton(
                            enabled = !transferBusy,
                            interactionSource = applyInteraction,
                            onClick = {
                                val nextPolicy = if (customUnit == HistoryRetentionUnit.FOREVER) {
                                    HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER)
                                } else {
                                    HistoryRetentionPolicy(customValue, customUnit)
                                }
                                onChangeRetentionPolicy(nextPolicy)
                                showCustomRetention = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScale(applyInteraction, enabled = !transferBusy),
                        ) {
                            Text(stringResource(R.string.history_retention_apply))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val exportInteraction = remember { MutableInteractionSource() }
                val importInteraction = remember { MutableInteractionSource() }
                FilledTonalButton(
                    onClick = onExportHistory,
                    enabled = !transferBusy,
                    interactionSource = exportInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(exportInteraction, enabled = !transferBusy),
                ) {
                    Text(
                        text = stringResource(R.string.history_export_btn),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                FilledTonalButton(
                    onClick = onImportHistory,
                    enabled = !transferBusy,
                    interactionSource = importInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(importInteraction, enabled = !transferBusy),
                ) {
                    Text(
                        text = stringResource(R.string.history_import_btn),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            val encryptedExportInteraction = remember { MutableInteractionSource() }
            OutlinedButton(
                onClick = onRequestEncryptedExport,
                enabled = !transferBusy,
                interactionSource = encryptedExportInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(encryptedExportInteraction, enabled = !transferBusy),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.history_export_encrypted_btn),
                    maxLines = 1,
                    softWrap = false,
                )
            }

            val clearAllInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onRequestClearAll,
                enabled = !transferBusy,
                interactionSource = clearAllInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(clearAllInteraction, enabled = !transferBusy),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_outline),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.history_clear_all_btn))
            }
        }
    }
}

@Composable
private fun historyDecisionPresentation(decision: String): Pair<String, StatusTone> = when (decision) {
    "PUBLISHED" -> stringResource(R.string.history_decision_published) to StatusTone.SUCCESS
    "FILTERED" -> stringResource(R.string.history_decision_filtered) to StatusTone.WARNING
    "SKIPPED" -> stringResource(R.string.history_decision_skipped) to StatusTone.NEUTRAL
    "CAPTURED" -> stringResource(R.string.history_decision_captured) to StatusTone.SECONDARY
    else -> stringResource(R.string.history_decision_unknown) to StatusTone.NEUTRAL
}
