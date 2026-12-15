package io.github.venompool888.fluidcapsule.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.ui.components.AppIconBadge
import io.github.venompool888.fluidcapsule.ui.components.ConfirmAlertDialog
import io.github.venompool888.fluidcapsule.ui.components.RollingStatusBadge
import io.github.venompool888.fluidcapsule.ui.components.RuleSandboxCard
import io.github.venompool888.fluidcapsule.ui.components.RuleSummaryChips
import io.github.venompool888.fluidcapsule.ui.components.SectionLabel
import io.github.venompool888.fluidcapsule.ui.components.SettingSwitchRow
import io.github.venompool888.fluidcapsule.ui.components.StatusBadge
import io.github.venompool888.fluidcapsule.ui.components.StatusTone
import io.github.venompool888.fluidcapsule.ui.components.TonalSectionCard
import io.github.venompool888.fluidcapsule.ui.components.splitFormattedAroundNumber
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.applyNativeRefreshRate
import io.github.venompool888.fluidcapsule.ui.motion.performConfirmHaptic
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.theme.FluidCapsuleTheme
import io.github.venompool888.fluidcapsule.ui.theme.FluidTheme
import io.github.venompool888.fluidcapsule.ui.withFluidThemeMode
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class AppRuleActivity : ComponentActivity() {
    private lateinit var sourcePackage: String
    private var themeModeState by mutableStateOf(ThemeMode.SYSTEM)
    private var dynamicColorState by mutableStateOf(false)
    private var globalDurationState by mutableIntStateOf(CapsuleDisplayDuration.defaultMinutes)
    private var globalHistoryEnabledState by mutableStateOf(false)
    private var globalShowWhitelistContentState by mutableStateOf(true)
    private var isDefaultSmsState by mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withFluidThemeMode())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sourcePackage = intent.getStringExtra(EXTRA_PACKAGE).orEmpty().trim()
        if (sourcePackage.isBlank()) {
            finish()
            return
        }

        val isSyncedSms = sourcePackage == packageName
        val rawLabel = intent.getStringExtra(EXTRA_LABEL).orEmpty().trim()
        val displayName = if (isSyncedSms) {
            getString(R.string.apps_cloud_sms_label)
        } else {
            rawLabel.ifBlank { resolveAppLabel(sourcePackage) ?: sourcePackage }
        }
        title = getString(R.string.app_rule_title_fmt, displayName)

        refreshEnvironmentState()
        window.applyNativeRefreshRate(this)

        setContent {
            FluidCapsuleTheme(
                themeMode = themeModeState,
                dynamicColor = dynamicColorState,
            ) {
                AppRuleScreen(
                    context = this,
                    sourcePackage = sourcePackage,
                    displayName = displayName,
                    isSyncedSms = isSyncedSms,
                    isDefaultSmsApp = isDefaultSmsState,
                    globalDurationMinutes = globalDurationState,
                    globalHistoryEnabled = globalHistoryEnabledState,
                    globalShowWhitelistContent = globalShowWhitelistContentState,
                    onNavigateBack = ::finish,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.applyNativeRefreshRate(this)
        refreshEnvironmentState()
    }

    private fun refreshEnvironmentState() {
        themeModeState = UserSettings.themeMode(this)
        dynamicColorState = UserSettings.dynamicColorEnabled(this)
        globalDurationState = UserSettings.capsuleDisplayDurationMinutes(this)
        globalHistoryEnabledState = UserSettings.notificationHistoryEnabled(this)
        globalShowWhitelistContentState = UserSettings.showWhitelistContent(this)
        isDefaultSmsState = Telephony.Sms.getDefaultSmsPackage(this) == sourcePackage
    }

    private fun resolveAppLabel(packageName: String): String? = runCatching {
        val appInfo = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(appInfo).toString().trim().takeIf { it.isNotEmpty() }
    }.getOrNull()

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_LABEL = "label"

        fun createIntent(
            context: Context,
            packageName: String,
            label: String? = null,
        ): Intent = Intent(context, AppRuleActivity::class.java).apply {
            putExtra(EXTRA_PACKAGE, packageName)
            if (!label.isNullOrBlank()) {
                putExtra(EXTRA_LABEL, label)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AppRuleScreen(
    context: Context,
    sourcePackage: String,
    displayName: String,
    isSyncedSms: Boolean,
    isDefaultSmsApp: Boolean,
    globalDurationMinutes: Int,
    globalHistoryEnabled: Boolean,
    globalShowWhitelistContent: Boolean,
    onNavigateBack: () -> Unit,
) {
    val initialRule = remember(sourcePackage) { AppRuleStore.get(context, sourcePackage) }
    val initialOtpOnly = remember(sourcePackage) {
        NotificationWhitelist.isOtpOnly(context, sourcePackage)
    }

    var savedRule by remember { mutableStateOf(initialRule) }
    var savedOtpOnly by remember { mutableStateOf(initialOtpOnly) }

    var ttlMinutes by rememberSaveable { mutableIntStateOf(initialRule.ttlMinutes) }
    var priority by rememberSaveable { mutableIntStateOf(initialRule.priority) }
    var maxBodyChars by rememberSaveable { mutableIntStateOf(initialRule.maxBodyChars) }
    var contentMode by rememberSaveable { mutableStateOf(initialRule.contentMode) }
    var otpOnly by rememberSaveable { mutableStateOf(initialOtpOnly) }
    var recordHistory by rememberSaveable { mutableStateOf(initialRule.recordHistory) }
    var includeKeywords by rememberSaveable { mutableStateOf(initialRule.includeKeywords) }
    var excludeKeywords by rememberSaveable { mutableStateOf(initialRule.excludeKeywords) }
    var sandboxSampleText by rememberSaveable { mutableStateOf("") }

    var showDiscardDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val currentRule = AppRule(
        ttlMinutes = ttlMinutes,
        priority = priority,
        contentMode = contentMode,
        maxBodyChars = maxBodyChars,
        includeKeywords = includeKeywords.trim(),
        excludeKeywords = excludeKeywords.trim(),
        recordHistory = recordHistory,
    )
    val normalizedSavedRule = savedRule.copy(
        includeKeywords = savedRule.includeKeywords.trim(),
        excludeKeywords = savedRule.excludeKeywords.trim(),
    )
    val isDirty = currentRule != normalizedSavedRule || otpOnly != savedOtpOnly

    fun attemptNavigateBack() {
        if (isDirty) {
            showDiscardDialog = true
        } else {
            onNavigateBack()
        }
    }

    fun saveRule() {
        AppRuleStore.set(context, sourcePackage, currentRule)
        NotificationWhitelist.setOtpOnly(context, sourcePackage, otpOnly)
        val persistedRule = AppRuleStore.get(context, sourcePackage)
        val persistedOtpOnly = NotificationWhitelist.isOtpOnly(context, sourcePackage)
        savedRule = persistedRule
        savedOtpOnly = persistedOtpOnly
        includeKeywords = persistedRule.includeKeywords
        excludeKeywords = persistedRule.excludeKeywords
        coroutineScope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.app_rule_saved_msg))
        }
    }

    fun resetToDefault() {
        AppRuleStore.reset(context, sourcePackage)
        NotificationWhitelist.setOtpOnly(context, sourcePackage, false)
        val defaultRule = AppRuleStore.get(context, sourcePackage)
        savedRule = defaultRule
        savedOtpOnly = false
        ttlMinutes = defaultRule.ttlMinutes
        priority = defaultRule.priority
        maxBodyChars = defaultRule.maxBodyChars
        contentMode = defaultRule.contentMode
        otpOnly = false
        recordHistory = defaultRule.recordHistory
        includeKeywords = defaultRule.includeKeywords
        excludeKeywords = defaultRule.excludeKeywords
        coroutineScope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.app_rule_reset_msg))
        }
    }

    BackHandler(enabled = isDirty) {
        showDiscardDialog = true
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = ::attemptNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.app_rule_back_desc),
                        )
                    }
                },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = stringResource(R.string.app_rule_title_fmt, displayName),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = sourcePackage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    val actionReducedMotion = rememberReducedMotion()
                    AnimatedVisibility(
                        visible = isDirty,
                        enter = Motion.expandHorizontalEnter(actionReducedMotion, bouncy = true),
                        exit = Motion.shrinkHorizontalExit(actionReducedMotion),
                    ) {
                        StatusBadge(
                            text = stringResource(R.string.app_rule_unsaved),
                            tone = StatusTone.WARNING,
                            leadingDot = true,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            val bottomView = LocalView.current
            val resetInteraction = remember { MutableInteractionSource() }
            val saveInteraction = remember { MutableInteractionSource() }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                bottomView.performTickHaptic()
                                showResetDialog = true
                            },
                            interactionSource = resetInteraction,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .pressScale(resetInteraction),
                        ) {
                            Text(
                                text = stringResource(R.string.app_rule_reset_btn),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = {
                                bottomView.performConfirmHaptic()
                                saveRule()
                            },
                            interactionSource = saveInteraction,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .pressScale(saveInteraction),
                        ) {
                            Text(
                                text = stringResource(R.string.app_rule_save_btn),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        val scheme = MaterialTheme.colorScheme
        val semantic = FluidTheme.semanticColors
        val view = LocalView.current
        val reducedMotion = rememberReducedMotion()
        val layoutDirection = LocalLayoutDirection.current
        val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = horizontalInsets.calculateStartPadding(layoutDirection) + 16.dp,
                    end = horizontalInsets.calculateEndPadding(layoutDirection) + 16.dp,
                    top = 12.dp,
                    bottom = 12.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIconBadge(
                        packageName = sourcePackage,
                        label = displayName,
                        size = 48.dp,
                        cornerRadius = 15.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isSyncedSms) {
                                StatusBadge(
                                    text = stringResource(R.string.app_rule_badge_cloud_sms),
                                    tone = StatusTone.PRIMARY,
                                )
                            } else if (isDefaultSmsApp) {
                                StatusBadge(
                                    text = stringResource(R.string.app_rule_badge_default_sms),
                                    tone = StatusTone.SECONDARY,
                                )
                            }
                        }
                        Text(
                            text = stringResource(
                                if (isSyncedSms) {
                                    R.string.app_rule_desc_cloud_sms
                                } else {
                                    R.string.app_rule_desc_normal
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                RuleSummaryChips(rule = currentRule, otpOnly = otpOnly)
            }

            if (!globalHistoryEnabled) {
                ContextBanner(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.app_rule_global_history_paused_title),
                    message = stringResource(R.string.app_rule_global_history_paused_msg),
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            }

            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                SectionLabel(
                    title = stringResource(R.string.app_rule_ttl_title),
                    subtitle = stringResource(R.string.app_rule_ttl_subtitle),
                    trailing = {
                        if (ttlMinutes == 0) {
                            val (inheritPrefix, inheritSuffix) = splitFormattedAroundNumber(
                                stringResource(
                                    R.string.app_rule_ttl_inherit_format,
                                    globalDurationMinutes,
                                ),
                                globalDurationMinutes.toLong(),
                            )
                            RollingStatusBadge(
                                number = globalDurationMinutes,
                                prefix = inheritPrefix,
                                suffix = inheritSuffix,
                                tone = StatusTone.NEUTRAL,
                            )
                        } else {
                            val (minPrefix, minSuffix) = splitFormattedAroundNumber(
                                stringResource(R.string.common_minutes_short, ttlMinutes),
                                ttlMinutes.toLong(),
                            )
                            RollingStatusBadge(
                                number = ttlMinutes,
                                prefix = minPrefix,
                                suffix = minSuffix,
                                tone = StatusTone.PRIMARY,
                            )
                        }
                    },
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val decTtlInteraction = remember { MutableInteractionSource() }
                    val incTtlInteraction = remember { MutableInteractionSource() }
                    FilledTonalIconButton(
                        onClick = {
                            view.performTickHaptic()
                            ttlMinutes = (ttlMinutes - 1).coerceAtLeast(0)
                        },
                        enabled = ttlMinutes > 0,
                        interactionSource = decTtlInteraction,
                        modifier = Modifier.pressScale(decTtlInteraction, enabled = ttlMinutes > 0),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_remove),
                            contentDescription = stringResource(R.string.app_rule_ttl_dec_desc),
                        )
                    }
                    Slider(
                        value = ttlMinutes.toFloat(),
                        onValueChange = { value ->
                            val next = value.roundToInt().coerceIn(0, 30)
                            if (next != ttlMinutes) {
                                view.performTickHaptic()
                                ttlMinutes = next
                            }
                        },
                        valueRange = 0f..30f,
                        steps = 29,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        onClick = {
                            view.performTickHaptic()
                            ttlMinutes = (ttlMinutes + 1).coerceAtMost(30)
                        },
                        enabled = ttlMinutes < 30,
                        interactionSource = incTtlInteraction,
                        modifier = Modifier.pressScale(incTtlInteraction, enabled = ttlMinutes < 30),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.app_rule_ttl_inc_desc),
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val ttlPresets = listOf(
                        0 to stringResource(R.string.app_rule_ttl_inherit_chip),
                        1 to stringResource(R.string.common_minutes_short, 1),
                        5 to stringResource(R.string.common_minutes_short, 5),
                        15 to stringResource(R.string.common_minutes_short, 15),
                        30 to stringResource(R.string.common_minutes_short, 30),
                    )
                    ttlPresets.forEach { (minutes, label) ->
                        val selected = ttlMinutes == minutes
                        FilterChip(
                            selected = selected,
                            onClick = {
                                view.performTickHaptic()
                                ttlMinutes = minutes
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(label) },
                        )
                    }
                }
                AnimatedVisibility(
                    visible = ttlMinutes > 0 && ttlMinutes > globalDurationMinutes,
                    enter = Motion.expandVerticalEnter(reducedMotion, bouncy = true),
                    exit = Motion.shrinkVerticalExit(reducedMotion),
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        ContextBanner(
                            iconPainter = painterResource(R.drawable.ic_warning_amber),
                            title = stringResource(R.string.app_rule_ttl_cap_title),
                            message = stringResource(R.string.app_rule_ttl_cap_msg, globalDurationMinutes),
                            containerColor = semantic.warningContainer,
                            contentColor = semantic.onWarningContainer,
                        )
                    }
                }
            }

            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                SectionLabel(
                    title = stringResource(R.string.app_rule_priority_title),
                    subtitle = stringResource(R.string.app_rule_priority_subtitle),
                )
                Spacer(modifier = Modifier.height(12.dp))
                val priorityOptions = listOf(
                    -1 to stringResource(R.string.app_rule_priority_low),
                    0 to stringResource(R.string.app_rule_priority_normal),
                    1 to stringResource(R.string.app_rule_priority_high),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    priorityOptions.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = priority == value,
                            onClick = {
                                if (priority != value) {
                                    view.performTickHaptic()
                                }
                                priority = value
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = priorityOptions.size,
                            ),
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                SectionLabel(
                    title = stringResource(R.string.app_rule_max_body_title),
                    subtitle = stringResource(R.string.app_rule_max_body_subtitle),
                    trailing = {
                        val (charsPrefix, charsSuffix) = splitFormattedAroundNumber(
                            stringResource(R.string.common_chars_short, maxBodyChars),
                            maxBodyChars.toLong(),
                        )
                        RollingStatusBadge(
                            number = maxBodyChars,
                            prefix = charsPrefix,
                            suffix = charsSuffix,
                            tone = if (maxBodyChars == AppRule.DEFAULT_MAX_BODY_CHARS) {
                                StatusTone.NEUTRAL
                            } else {
                                StatusTone.PRIMARY
                            },
                        )
                    },
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val decBodyInteraction = remember { MutableInteractionSource() }
                    val incBodyInteraction = remember { MutableInteractionSource() }
                    FilledTonalIconButton(
                        onClick = {
                            view.performTickHaptic()
                            maxBodyChars = (maxBodyChars - 10).coerceAtLeast(20)
                        },
                        enabled = maxBodyChars > 20,
                        interactionSource = decBodyInteraction,
                        modifier = Modifier.pressScale(decBodyInteraction, enabled = maxBodyChars > 20),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_remove),
                            contentDescription = stringResource(R.string.app_rule_max_body_dec_desc),
                        )
                    }
                    Slider(
                        value = maxBodyChars.toFloat(),
                        onValueChange = { value ->
                            val next = value.roundToInt().coerceIn(20, 500)
                            if (next / 10 != maxBodyChars / 10) {
                                view.performTickHaptic()
                            }
                            maxBodyChars = next
                        },
                        valueRange = 20f..500f,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        onClick = {
                            view.performTickHaptic()
                            maxBodyChars = (maxBodyChars + 10).coerceAtMost(500)
                        },
                        enabled = maxBodyChars < 500,
                        interactionSource = incBodyInteraction,
                        modifier = Modifier.pressScale(incBodyInteraction, enabled = maxBodyChars < 500),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.app_rule_max_body_inc_desc),
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(80, 220, 500).forEach { preset ->
                        val selected = maxBodyChars == preset
                        FilterChip(
                            selected = selected,
                            onClick = {
                                view.performTickHaptic()
                                maxBodyChars = preset
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(stringResource(R.string.common_chars_short, preset)) },
                        )
                    }
                }
            }

            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                val inheritStateLabel = stringResource(
                    if (globalShowWhitelistContent) {
                        R.string.app_rule_privacy_show_state
                    } else {
                        R.string.app_rule_privacy_hide_state
                    },
                )
                SectionLabel(
                    title = stringResource(R.string.app_rule_privacy_title),
                    subtitle = if (contentMode == AppRule.CONTENT_INHERIT) {
                        stringResource(R.string.app_rule_privacy_inherit_summary, inheritStateLabel)
                    } else {
                        stringResource(R.string.app_rule_privacy_custom_summary)
                    },
                )
                Spacer(modifier = Modifier.height(12.dp))
                val contentModes = listOf(
                    AppRule.CONTENT_INHERIT to stringResource(R.string.app_rule_privacy_inherit),
                    AppRule.CONTENT_SHOW to stringResource(R.string.app_rule_privacy_show),
                    AppRule.CONTENT_HIDE to stringResource(R.string.app_rule_privacy_hide),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    contentModes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = contentMode == mode,
                            onClick = {
                                if (contentMode != mode) {
                                    view.performTickHaptic()
                                }
                                contentMode = mode
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = contentModes.size,
                            ),
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = scheme.outlineVariant.copy(alpha = 0.5f),
                )
                SettingSwitchRow(
                    title = stringResource(R.string.app_rule_otp_only_title),
                    summary = stringResource(R.string.app_rule_otp_only_summary),
                    checked = otpOnly,
                    onCheckedChange = { otpOnly = it },
                )
                SettingSwitchRow(
                    title = stringResource(R.string.app_rule_record_history_title),
                    summary = stringResource(
                        if (globalHistoryEnabled) {
                            R.string.app_rule_record_history_on
                        } else {
                            R.string.app_rule_record_history_off
                        },
                    ),
                    checked = recordHistory,
                    onCheckedChange = { recordHistory = it },
                )
            }

            TonalSectionCard(containerColor = scheme.surfaceContainerLow) {
                SectionLabel(
                    title = stringResource(R.string.app_rule_keywords_title),
                    subtitle = stringResource(R.string.app_rule_keywords_subtitle),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurfaceVariant,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = scheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.app_rule_keywords_info),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = includeKeywords,
                    onValueChange = { includeKeywords = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.app_rule_include_label)) },
                    placeholder = { Text(stringResource(R.string.app_rule_include_hint)) },
                    supportingText = { Text(stringResource(R.string.app_rule_include_support)) },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    trailingIcon = {
                        if (includeKeywords.isNotEmpty()) {
                            IconButton(onClick = { includeKeywords = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.app_rule_include_clear_desc),
                                )
                            }
                        }
                    },
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = excludeKeywords,
                    onValueChange = { excludeKeywords = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.app_rule_exclude_label)) },
                    placeholder = { Text(stringResource(R.string.app_rule_exclude_hint)) },
                    supportingText = { Text(stringResource(R.string.app_rule_exclude_support)) },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    trailingIcon = {
                        if (excludeKeywords.isNotEmpty()) {
                            IconButton(onClick = { excludeKeywords = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.app_rule_exclude_clear_desc),
                                )
                            }
                        }
                    },
                )
            }

            RuleSandboxCard(
                rule = currentRule,
                otpOnly = otpOnly,
                sampleText = sandboxSampleText,
                onSampleTextChange = { sandboxSampleText = it },
            )

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showDiscardDialog) {
        ConfirmAlertDialog(
            title = stringResource(R.string.app_rule_discard_title),
            message = stringResource(R.string.app_rule_discard_msg),
            confirmLabel = stringResource(R.string.app_rule_discard_confirm),
            dismissLabel = stringResource(R.string.app_rule_discard_cancel),
            isDestructive = true,
            onConfirm = {
                showDiscardDialog = false
                onNavigateBack()
            },
            onDismiss = { showDiscardDialog = false },
        )
    }

    if (showResetDialog) {
        ConfirmAlertDialog(
            title = stringResource(R.string.app_rule_reset_dialog_title),
            message = stringResource(R.string.app_rule_reset_dialog_msg, displayName),
            confirmLabel = stringResource(R.string.app_rule_reset_confirm),
            dismissLabel = stringResource(R.string.common_cancel),
            isDestructive = true,
            onConfirm = {
                showResetDialog = false
                resetToDefault()
            },
            onDismiss = { showResetDialog = false },
        )
    }
}

@Composable
private fun ContextBanner(
    title: String,
    message: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconPainter: androidx.compose.ui.graphics.painter.Painter? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            when {
                icon != null -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(20.dp),
                )
                iconPainter != null -> Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(20.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
