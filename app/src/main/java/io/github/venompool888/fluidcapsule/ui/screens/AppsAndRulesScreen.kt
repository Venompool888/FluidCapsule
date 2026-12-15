package io.github.venompool888.fluidcapsule.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.settings.AppRuleActivity
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.ui.components.AppIconBadge
import io.github.venompool888.fluidcapsule.ui.components.SettingSwitchRow
import io.github.venompool888.fluidcapsule.ui.components.TonalSectionCard
import io.github.venompool888.fluidcapsule.ui.components.splitFormattedAroundNumber
import io.github.venompool888.fluidcapsule.ui.components.summarizeRuleInline
import io.github.venompool888.fluidcapsule.ui.state.AppEntryUi
import io.github.venompool888.fluidcapsule.ui.state.AppFilter
import io.github.venompool888.fluidcapsule.ui.state.AppsUiState
import io.github.venompool888.fluidcapsule.ui.state.RuleStatusState
import io.github.venompool888.fluidcapsule.ui.state.RuleSubscriptionUiState
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.RollingNumberText
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion

@Composable
fun AppsAndRulesScreen(
    appsState: AppsUiState,
    ruleState: RuleSubscriptionUiState,
    bottomContentPadding: Dp,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onToggleApp: (String, Boolean) -> Unit,
    onRefreshAndSort: () -> Unit,
    onToggleRuleSubscription: (Boolean) -> Unit,
    onCheckRuleUpdates: () -> Unit,
    onInstallAvailableRule: () -> Unit,
    onRestoreBuiltInRules: () -> Unit,
) {
    var showRuleSheet by remember { mutableStateOf(false) }

    AppsAndRulesContent(
        title = stringResource(R.string.apps_title),
        appsState = appsState,
        ruleState = ruleState,
        bottomContentPadding = bottomContentPadding,
        showBackButton = false,
        onNavigateBack = {},
        onOpenRuleSheet = { showRuleSheet = true },
        onSearchQueryChange = onSearchQueryChange,
        onFilterChange = onFilterChange,
        onToggleApp = onToggleApp,
        onRefreshAndSort = onRefreshAndSort,
    )

    if (showRuleSheet) {
        RuleSubscriptionSheet(
            ruleState = ruleState,
            onDismiss = { showRuleSheet = false },
            onToggleSubscription = onToggleRuleSubscription,
            onCheckUpdates = onCheckRuleUpdates,
            onInstallAvailable = onInstallAvailableRule,
            onRestoreBuiltIn = onRestoreBuiltInRules,
        )
    }
}

@Composable
fun AppsAndRulesContent(
    title: String,
    appsState: AppsUiState,
    ruleState: RuleSubscriptionUiState?,
    bottomContentPadding: Dp,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    onOpenRuleSheet: (() -> Unit)?,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onToggleApp: (String, Boolean) -> Unit,
    onRefreshAndSort: () -> Unit,
) {
    val context = LocalContext.current
    val cloudSmsLabel = stringResource(R.string.apps_cloud_sms_label)
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val layoutDirection = LocalLayoutDirection.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val visibleEntries = remember(appsState.entries, appsState.searchQuery, appsState.filter) {
        appsState.visibleEntries
    }
    val isUnfiltered = appsState.searchQuery.isBlank() && appsState.filter == AppFilter.ALL
    val showPkg = appsState.searchQuery.contains('.')

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("apps_list"),
        contentPadding = PaddingValues(
            start = horizontalInsets.calculateStartPadding(layoutDirection) + 16.dp,
            end = horizontalInsets.calculateEndPadding(layoutDirection) + 16.dp,
            top = statusBarTop + 10.dp,
            bottom = bottomContentPadding + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "apps_top_strip") {
            if (showBackButton) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                            )
                        }
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isUnfiltered) {
                                val (enabledPrefix, enabledSuffix) = splitFormattedAroundNumber(
                                    pluralStringResource(
                                        R.plurals.apps_enabled_count,
                                        appsState.selectedCount,
                                        appsState.selectedCount,
                                    ),
                                    appsState.selectedCount.toLong(),
                                )
                                RollingNumberText(
                                    number = appsState.selectedCount,
                                    prefix = enabledPrefix,
                                    suffix = enabledSuffix,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            } else {
                                val (matchedPrefix, matchedSuffix) = splitFormattedAroundNumber(
                                    pluralStringResource(
                                        R.plurals.apps_matched_count,
                                        visibleEntries.size,
                                        visibleEntries.size,
                                    ),
                                    visibleEntries.size.toLong(),
                                )
                                RollingNumberText(
                                    number = visibleEntries.size,
                                    prefix = matchedPrefix,
                                    suffix = matchedSuffix,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    RefreshingIconButton(
                        refreshing = appsState.isRefreshing,
                        tint = scheme.onSurfaceVariant,
                        onClick = onRefreshAndSort,
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    when {
                        appsState.isInitialLoading && appsState.entries.isEmpty() -> Text(
                            text = stringResource(R.string.apps_loading),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurfaceVariant,
                        )
                        isUnfiltered -> {
                            val (enabledPrefix, enabledSuffix) = splitFormattedAroundNumber(
                                pluralStringResource(
                                    R.plurals.apps_enabled_count,
                                    appsState.selectedCount,
                                    appsState.selectedCount,
                                ),
                                appsState.selectedCount.toLong(),
                            )
                            RollingNumberText(
                                number = appsState.selectedCount,
                                prefix = enabledPrefix,
                                suffix = enabledSuffix,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        else -> {
                            val (matchedPrefix, matchedSuffix) = splitFormattedAroundNumber(
                                pluralStringResource(
                                    R.plurals.apps_matched_count,
                                    visibleEntries.size,
                                    visibleEntries.size,
                                ),
                                visibleEntries.size.toLong(),
                            )
                            RollingNumberText(
                                number = visibleEntries.size,
                                prefix = matchedPrefix,
                                suffix = matchedSuffix,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        RefreshingIconButton(
                            refreshing = appsState.isRefreshing,
                            tint = scheme.onSurfaceVariant,
                            onClick = onRefreshAndSort,
                        )
                        if (ruleState != null && onOpenRuleSheet != null) {
                            val pillInteraction = remember { MutableInteractionSource() }
                            Surface(
                                onClick = onOpenRuleSheet,
                                interactionSource = pillInteraction,
                                shape = CircleShape,
                                color = scheme.tertiaryContainer,
                                contentColor = scheme.onTertiaryContainer,
                                modifier = Modifier
                                    .pressScale(pillInteraction)
                                    .testTag("rule_subscription_pill"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_library_books),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.apps_rule_pack_chip, ruleState.installedVersion),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    if (ruleState.availableManifest != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(scheme.error),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "apps_search_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = appsState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.apps_search_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (appsState.searchQuery.isNotEmpty()) {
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

                AnimatedVisibility(
                    visible = appsState.isRefreshing,
                    enter = Motion.expandVerticalEnter(reducedMotion),
                    exit = Motion.shrinkVerticalExit(reducedMotion),
                ) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                val warningRes = appsState.refreshWarningRes
                if (warningRes != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                    ) {
                        Text(
                            text = stringResource(warningRes),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val chipView = LocalView.current
                    AppFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = appsState.filter == filter,
                            onClick = {
                                chipView.performTickHaptic()
                                onFilterChange(filter)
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

        if (isUnfiltered) {
            item(key = "apps_sms_card") {
                SmsRulesCompactCard(
                    defaultSmsLabel = appsState.defaultSmsLabel,
                    defaultSmsPackage = appsState.defaultSmsPackage,
                    cloudRuleSummary = appsState.cloudSmsRule,
                    onEditDefaultSmsRule = { pkg, label ->
                        context.startActivity(
                            Intent(context, AppRuleActivity::class.java).apply {
                                putExtra(AppRuleActivity.EXTRA_PACKAGE, pkg)
                                putExtra(AppRuleActivity.EXTRA_LABEL, label)
                            },
                        )
                    },
                    onEditCloudSmsRule = { pkg ->
                        context.startActivity(
                            Intent(context, AppRuleActivity::class.java).apply {
                                putExtra(AppRuleActivity.EXTRA_PACKAGE, pkg)
                                putExtra(AppRuleActivity.EXTRA_LABEL, cloudSmsLabel)
                            },
                        )
                    },
                )
            }
        }

        item(key = "apps_list_header") {
            if (isUnfiltered) {
                Text(
                    text = stringResource(R.string.apps_list_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            } else {
                val (headerPrefix, headerSuffix) = splitFormattedAroundNumber(
                    pluralStringResource(
                        R.plurals.apps_matched_header,
                        visibleEntries.size,
                        visibleEntries.size,
                    ),
                    visibleEntries.size.toLong(),
                )
                RollingNumberText(
                    number = visibleEntries.size,
                    prefix = headerPrefix,
                    suffix = headerSuffix,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        if (visibleEntries.isEmpty()) {
            item(key = "apps_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(
                            when {
                                appsState.isInitialLoading -> R.string.apps_empty_loading
                                appsState.entries.isEmpty() -> R.string.apps_empty_failed
                                else -> R.string.apps_empty_no_match
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(
                items = visibleEntries,
                key = { it.packageName },
            ) { entry ->
                AppWhitelistItemCard(
                    entry = entry,
                    showPackageName = showPkg,
                    onToggleEnabled = { enabled -> onToggleApp(entry.packageName, enabled) },
                    onOpenRule = {
                        context.startActivity(
                            Intent(context, AppRuleActivity::class.java).apply {
                                putExtra(AppRuleActivity.EXTRA_PACKAGE, entry.packageName)
                                putExtra(AppRuleActivity.EXTRA_LABEL, entry.label)
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun SmsRulesCompactCard(
    defaultSmsLabel: String?,
    defaultSmsPackage: String?,
    cloudRuleSummary: io.github.venompool888.fluidcapsule.ui.state.CloudSmsRuleSummary?,
    onEditDefaultSmsRule: (String, String) -> Unit,
    onEditCloudSmsRule: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = context.activeLocale()
    val scheme = MaterialTheme.colorScheme
    val smsName = defaultSmsLabel?.takeIf { it.isNotBlank() }
        ?: defaultSmsPackage
        ?: stringResource(R.string.apps_sms_default_fallback)
    val defaultSmsInteraction = remember { MutableInteractionSource() }
    val defaultSmsClickable = !defaultSmsPackage.isNullOrBlank()

    TonalSectionCard(
        containerColor = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (defaultSmsClickable) {
                        Modifier
                            .pressScale(defaultSmsInteraction)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = defaultSmsInteraction,
                                indication = LocalIndication.current,
                            ) { onEditDefaultSmsRule(defaultSmsPackage!!, smsName) }
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(34.dp),
                shape = RoundedCornerShape(10.dp),
                color = scheme.primaryContainer,
                contentColor = scheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sms),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.apps_sms_default_title, smsName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.apps_sms_default_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (defaultSmsClickable) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.apps_edit_rule_desc, smsName),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }

        if (cloudRuleSummary != null) {
            val cloudCustomized = cloudRuleSummary.otpOnly ||
                cloudRuleSummary.rule != io.github.venompool888.fluidcapsule.settings.AppRule()
            val cloudInteraction = remember { MutableInteractionSource() }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(cloudInteraction)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = cloudInteraction,
                        indication = LocalIndication.current,
                    ) { onEditCloudSmsRule(cloudRuleSummary.packageName) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = scheme.secondaryContainer,
                    contentColor = scheme.secondary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_cloud_sync),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.apps_cloud_sms_rule_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summarizeRuleInline(cloudRuleSummary.rule, cloudRuleSummary.otpOnly, locale),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (cloudCustomized) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.apps_cloud_sms_rule_desc),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RefreshingIconButton(
    refreshing: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val rotation = if (refreshing && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "apps_refresh_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "apps_refresh_angle",
        )
        angle
    } else {
        0f
    }
    IconButton(
        onClick = {
            view.performTickHaptic()
            onClick()
        },
        interactionSource = interactionSource,
        modifier = Modifier.pressScale(interactionSource),
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.apps_refresh_desc),
            tint = tint,
            modifier = Modifier.graphicsLayer { rotationZ = rotation },
        )
    }
}

@Composable
private fun AppWhitelistItemCard(
    entry: AppEntryUi,
    showPackageName: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenRule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalContext.current.activeLocale()
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()
    val rowInteraction = remember { MutableInteractionSource() }
    val activeOrCustomized = entry.isEnabled || entry.hasCustomRule
    val subtitle = when {
        showPackageName -> entry.packageName
        activeOrCustomized -> summarizeRuleInline(entry.rule, entry.otpOnly, locale)
        entry.capabilityTagResIds.isNotEmpty() -> stringResource(entry.capabilityTagResIds.first())
        else -> ""
    }
    val subtitleColor = if (!showPackageName && entry.hasCustomRule) {
        scheme.primary
    } else {
        scheme.onSurfaceVariant
    }

    val colorSpec = Motion.colorSpec(reducedMotion)
    val containerColor by animateColorAsState(
        targetValue = if (activeOrCustomized) scheme.surfaceContainerLow else scheme.background,
        animationSpec = colorSpec,
        label = "app_card_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (activeOrCustomized) {
            scheme.outlineVariant.copy(alpha = 0.35f)
        } else {
            Color.Transparent
        },
        animationSpec = colorSpec,
        label = "app_card_border",
    )
    val toggleWithHaptic: (Boolean) -> Unit = { newValue ->
        view.performTickHaptic()
        onToggleEnabled(newValue)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(rowInteraction)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = rowInteraction,
                            indication = LocalIndication.current,
                        ) {
                            if (activeOrCustomized) {
                                onOpenRule()
                            } else {
                                toggleWithHaptic(true)
                            }
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIconBadge(
                        packageName = entry.packageName,
                        label = entry.label,
                        size = 40.dp,
                        cornerRadius = 12.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = subtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeOrCustomized,
                    enter = Motion.fadeEnter(reducedMotion),
                    exit = Motion.fadeExit(reducedMotion),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconButton(
                            onClick = onOpenRule,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_tune),
                                contentDescription = stringResource(R.string.apps_edit_rule_desc, entry.label),
                                tint = if (entry.hasCustomRule) scheme.primary else scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(scheme.outlineVariant.copy(alpha = 0.5f)),
                        )
                    }
                }

                val switchDesc = stringResource(
                    if (entry.isEnabled) {
                        R.string.apps_whitelist_remove_desc
                    } else {
                        R.string.apps_whitelist_add_desc
                    },
                )
                Switch(
                    checked = entry.isEnabled,
                    onCheckedChange = toggleWithHaptic,
                    modifier = Modifier.semantics {
                        contentDescription = switchDesc
                    },
                )
            }

            AnimatedVisibility(
                visible = !activeOrCustomized,
                enter = Motion.expandVerticalEnter(reducedMotion),
                exit = Motion.shrinkVerticalExit(reducedMotion),
            ) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp, end = 12.dp),
                    color = scheme.outlineVariant.copy(alpha = 0.28f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleSubscriptionSheet(
    ruleState: RuleSubscriptionUiState,
    onDismiss: () -> Unit,
    onToggleSubscription: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallAvailable: () -> Unit,
    onRestoreBuiltIn: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheme = MaterialTheme.colorScheme
    val available = ruleState.availableManifest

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
            Text(
                text = stringResource(R.string.rules_sheet_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.rules_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )

            TonalSectionCard(
                containerColor = scheme.surfaceContainerLow,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                SettingSwitchRow(
                    title = stringResource(R.string.rules_sheet_sub_title),
                    summary = stringResource(R.string.rules_sheet_sub_summary),
                    checked = ruleState.subscriptionEnabled,
                    onCheckedChange = onToggleSubscription,
                    switchContentDescription = stringResource(R.string.rules_sheet_sub_title),
                )
            }

            TonalSectionCard(
                containerColor = scheme.surfaceContainer,
                contentPadding = PaddingValues(14.dp),
            ) {
                val sourceLabel = stringResource(
                    if (ruleState.isBuiltInSource) R.string.rules_source_builtin else R.string.rules_source_github,
                )
                Text(
                    text = stringResource(R.string.rules_sheet_installed, ruleState.installedVersion, sourceLabel),
                    style = MaterialTheme.typography.titleSmall,
                )
                val statusMessage = when (val st = ruleState.statusState) {
                    RuleStatusState.NeverChecked -> stringResource(R.string.rules_status_never_checked)
                    RuleStatusState.SubscriptionEnabled -> stringResource(R.string.rules_status_sub_enabled)
                    RuleStatusState.SubscriptionDisabled -> stringResource(R.string.rules_status_sub_disabled)
                    RuleStatusState.Checking -> stringResource(R.string.rules_status_checking)
                    is RuleStatusState.Available -> stringResource(R.string.rules_status_found, st.version)
                    RuleStatusState.UpToDate -> stringResource(R.string.rules_status_up_to_date)
                    is RuleStatusState.IncompatibleCheck ->
                        stringResource(R.string.rules_status_incompatible, st.version)
                    RuleStatusState.Offline -> stringResource(R.string.rules_status_offline)
                    RuleStatusState.CheckFailed -> stringResource(R.string.rules_status_check_failed)
                    RuleStatusState.Disabled -> stringResource(R.string.rules_status_disabled)
                    RuleStatusState.Installing -> stringResource(R.string.rules_status_installing)
                    RuleStatusState.Installed -> stringResource(R.string.rules_status_installed)
                    RuleStatusState.InstallIncompatible -> stringResource(R.string.rules_status_install_incompatible)
                    RuleStatusState.InstallFailed -> stringResource(R.string.rules_status_install_failed)
                    RuleStatusState.Restoring -> stringResource(R.string.rules_status_restoring)
                    RuleStatusState.Restored -> stringResource(R.string.rules_status_restored)
                    RuleStatusState.RestoreFailed -> stringResource(R.string.rules_status_restore_failed)
                }
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (ruleState.isBusy) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    )
                }
                if (available != null && available.manifest.notes.isNotBlank()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Text(
                        text = stringResource(R.string.rules_sheet_notes_title, available.manifest.version),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                    )
                    Text(
                        text = available.manifest.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            val checkInteraction = remember { MutableInteractionSource() }
            val installInteraction = remember { MutableInteractionSource() }
            val restoreInteraction = remember { MutableInteractionSource() }
            val canInstall = available != null && !ruleState.isBusy
            Button(
                onClick = onCheckUpdates,
                enabled = !ruleState.isBusy,
                interactionSource = checkInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(checkInteraction, enabled = !ruleState.isBusy),
            ) {
                Text(stringResource(R.string.rules_sheet_check_btn))
            }
            FilledTonalButton(
                onClick = onInstallAvailable,
                enabled = canInstall,
                interactionSource = installInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(installInteraction, enabled = canInstall),
            ) {
                Text(
                    text = if (available != null) {
                        stringResource(R.string.rules_sheet_update_to_btn, available.manifest.version)
                    } else {
                        stringResource(R.string.rules_sheet_update_btn)
                    },
                )
            }
            OutlinedButton(
                onClick = onRestoreBuiltIn,
                enabled = !ruleState.isBusy,
                interactionSource = restoreInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(restoreInteraction, enabled = !ruleState.isBusy),
            ) {
                Text(stringResource(R.string.rules_sheet_restore_btn))
            }
        }
    }
}
