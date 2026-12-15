package io.github.venompool888.fluidcapsule

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import io.github.venompool888.fluidcapsule.ui.motion.applyNativeRefreshRate
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.venompool888.fluidcapsule.history.HistoryTransferAction
import io.github.venompool888.fluidcapsule.history.HistoryTransferState
import io.github.venompool888.fluidcapsule.history.NotificationHistoryTransfer
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import io.github.venompool888.fluidcapsule.rules.VerifiedManifest
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.shizuku.SensitiveGrantOutcome
import io.github.venompool888.fluidcapsule.shizuku.SensitiveNotificationGrantManager
import io.github.venompool888.fluidcapsule.shizuku.ShizukuAvailability
import io.github.venompool888.fluidcapsule.sync.SyncRealtimeService
import io.github.venompool888.fluidcapsule.sync.SyncSettingsActivity
import io.github.venompool888.fluidcapsule.ui.components.BackupExportPassphraseDialog
import io.github.venompool888.fluidcapsule.ui.components.BackupPassphraseUnlockDialog
import io.github.venompool888.fluidcapsule.ui.components.SettingsBackupPreviewDialog
import io.github.venompool888.fluidcapsule.ui.screens.AppsAndRulesScreen
import io.github.venompool888.fluidcapsule.ui.screens.HistoryScreen
import io.github.venompool888.fluidcapsule.ui.screens.OverviewScreen
import io.github.venompool888.fluidcapsule.ui.screens.SensitiveNotificationAuthDialog
import io.github.venompool888.fluidcapsule.ui.screens.SettingsScreen
import io.github.venompool888.fluidcapsule.ui.state.MainTab
import io.github.venompool888.fluidcapsule.ui.state.MainViewModel
import io.github.venompool888.fluidcapsule.ui.state.PromotionSettingsLaunchResult
import io.github.venompool888.fluidcapsule.ui.state.SettingsBackupUiState
import io.github.venompool888.fluidcapsule.ui.state.SystemHealthChecker
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.theme.FluidCapsuleTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    internal val viewModel: MainViewModel by viewModels()
    internal val historyTransfer: NotificationHistoryTransfer
        get() = viewModel.historyTransfer

    private var pendingSnackbarMessage: ((String) -> Unit)? = null
    private var pendingEnableKeepAliveAfterPermission = false
    private var pendingEnableOtpOverlayAfterPermission = false
    private var pendingGrantAfterShizukuPermission = false

    private var shizukuAvailability by mutableStateOf(ShizukuAvailability.NOT_INSTALLED)
    private var showSensitiveAuthDialog by mutableStateOf(false)
    private var shizukuGrantInProgress by mutableStateOf(false)
    private var showSettingsExportPassphraseDialog by mutableStateOf(false)

    private val shizukuBinderReceivedListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread {
            if (!isDestroyed) {
                refreshShizukuAvailability()
            }
        }
    }

    private val shizukuBinderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread {
            if (!isDestroyed) {
                refreshShizukuAvailability()
            }
        }
    }

    private val shizukuPermissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != SensitiveNotificationGrantManager.REQUEST_CODE_SHIZUKU_PERMISSION) {
                return@OnRequestPermissionResultListener
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                refreshShizukuAvailability()
                if (grantResult == PackageManager.PERMISSION_GRANTED && pendingGrantAfterShizukuPermission) {
                    pendingGrantAfterShizukuPermission = false
                    executeShizukuSensitiveGrant()
                } else if (pendingGrantAfterShizukuPermission) {
                    pendingGrantAfterShizukuPermission = false
                    showSnackbar(getString(R.string.snackbar_shizuku_permission_denied))
                }
            }
        }

    private val exportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if ((viewModel.historyTransfer.state as? HistoryTransferState.Picking)?.action == HistoryTransferAction.EXPORT) {
            viewModel.historyTransfer.acceptDocument(result.data?.data.takeIf { result.resultCode == RESULT_OK })
        }
    }

    private val importDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if ((viewModel.historyTransfer.state as? HistoryTransferState.Picking)?.action == HistoryTransferAction.IMPORT) {
            viewModel.historyTransfer.acceptDocument(result.data?.data.takeIf { result.resultCode == RESULT_OK })
        }
    }

    private val settingsExportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.exportSettingsToUri(result.data?.data.takeIf { result.resultCode == RESULT_OK })
    }

    private val settingsImportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.importSettingsFromUri(result.data?.data.takeIf { result.resultCode == RESULT_OK })
    }

    private val postNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val shouldStartKeepAlive = pendingEnableKeepAliveAfterPermission
        pendingEnableKeepAliveAfterPermission = false
        viewModel.refreshHealth()
        if (granted) {
            if (shouldStartKeepAlive) {
                viewModel.setKeepAliveEnabled(true)
                showSnackbar(getString(R.string.snackbar_post_notif_and_keepalive_enabled))
            } else {
                showSnackbar(getString(R.string.snackbar_post_notif_granted))
            }
        } else {
            showSnackbar(getString(R.string.snackbar_post_notif_denied))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationFactory.ensureChannels(this)
        title = getString(R.string.app_name)
        window.applyNativeRefreshRate(this)
        if (savedInstanceState != null) {
            pendingEnableKeepAliveAfterPermission =
                savedInstanceState.getBoolean(KEY_PENDING_KEEP_ALIVE, false)
            pendingEnableOtpOverlayAfterPermission =
                savedInstanceState.getBoolean(KEY_PENDING_OTP_OVERLAY, false)
            pendingGrantAfterShizukuPermission =
                savedInstanceState.getBoolean(KEY_PENDING_SHIZUKU_GRANT, false)
            showSensitiveAuthDialog =
                savedInstanceState.getBoolean(KEY_SHOW_SENSITIVE_DIALOG, false)
        }
        viewModel.restoreSavedState(savedInstanceState)
        refreshShizukuAvailability()
        Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
        Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionResultListener)

        setContent {
            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
            FluidCapsuleTheme(
                themeMode = settingsState.themeMode,
                dynamicColor = settingsState.dynamicColorEnabled,
            ) {
                MainShell()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_PENDING_KEEP_ALIVE, pendingEnableKeepAliveAfterPermission)
        outState.putBoolean(KEY_PENDING_OTP_OVERLAY, pendingEnableOtpOverlayAfterPermission)
        outState.putBoolean(KEY_PENDING_SHIZUKU_GRANT, pendingGrantAfterShizukuPermission)
        outState.putBoolean(KEY_SHOW_SENSITIVE_DIALOG, showSensitiveAuthDialog)
        viewModel.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        window.applyNativeRefreshRate(this)
        if (pendingEnableOtpOverlayAfterPermission) {
            pendingEnableOtpOverlayAfterPermission = false
            val hasOverlayChannel = canEnableOtpOverlayDirectly(
                accessibilityActive = KeepAliveAccessibilityService.activeInstance() != null,
                canDrawOverlays = Settings.canDrawOverlays(this),
            )
            if (hasOverlayChannel) {
                viewModel.setOtpOverlayEnabled(true)
                showSnackbar(getString(R.string.snackbar_overlay_and_otp_enabled))
            } else {
                showSnackbar(getString(R.string.snackbar_overlay_denied_otp_off))
            }
        }
        viewModel.refreshOnResume()
        refreshShizukuAvailability()
        // A force-stop kills the realtime loop and nothing restarts it until boot; opening the
        // app (allowed to start a foreground service) brings it back.
        SyncRealtimeService.update(this)
        // The loop needs a moment to (re)connect after resume; show the settled state.
        window.decorView.postDelayed({
            if (!isFinishing && !isDestroyed) viewModel.refreshSyncSummary()
        }, 2_000L)
    }

    @Composable
    private fun MainShell() {
        val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val coroutineScope = rememberCoroutineScope()
        val showMessage: (String) -> Unit = remember(snackbarHostState, coroutineScope) {
            { message ->
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
        pendingSnackbarMessage = showMessage

        val view = LocalView.current
        val reducedMotion = rememberReducedMotion()
        val density = LocalDensity.current
        val exitDriftPx = remember(density) { with(density) { 16.dp.roundToPx() } }
        val enterDriftPx = remember(density) { with(density) { 24.dp.roundToPx() } }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                val navItemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        view.performTickHaptic()
                                    }
                                    viewModel.selectTab(tab)
                                },
                                icon = {
                                    when (tab) {
                                        MainTab.OVERVIEW -> Icon(
                                            imageVector = if (selected) Icons.Filled.Home else Icons.Outlined.Home,
                                            contentDescription = null,
                                        )
                                        MainTab.APPS_AND_RULES -> Icon(
                                            painter = painterResource(
                                                if (selected) R.drawable.ic_apps else R.drawable.ic_apps_outlined,
                                            ),
                                            contentDescription = null,
                                        )
                                        MainTab.HISTORY -> Icon(
                                            painter = painterResource(R.drawable.ic_history),
                                            contentDescription = null,
                                        )
                                        MainTab.SETTINGS -> Icon(
                                            imageVector = if (selected) Icons.Filled.Settings else Icons.Outlined.Settings,
                                            contentDescription = null,
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = navItemColors,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            val bottomPadding = innerPadding.calculateBottomPadding()
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    if (reducedMotion) {
                        (fadeIn(snap()) togetherWith fadeOut(snap())).using(SizeTransform(clip = false))
                    } else {
                        val forward = targetState.ordinal > initialState.ordinal
                        (
                            fadeIn(Motion.Smooth) + slideInHorizontally(Motion.SmoothIntOffset) {
                                if (forward) enterDriftPx else -enterDriftPx
                            } togetherWith fadeOut(Motion.Snappy) + slideOutHorizontally(Motion.SmoothIntOffset) {
                                if (forward) -exitDriftPx else exitDriftPx
                            }
                        ).using(SizeTransform(clip = false))
                    }
                },
                label = "main_tab_transition",
            ) { tab ->
                when (tab) {
                    MainTab.OVERVIEW -> OverviewTabRoute(
                        bottomPadding = bottomPadding,
                        showMessage = showMessage,
                    )
                    MainTab.APPS_AND_RULES -> AppsAndRulesTabRoute(
                        bottomPadding = bottomPadding,
                    )
                    MainTab.HISTORY -> HistoryTabRoute(
                        bottomPadding = bottomPadding,
                        showMessage = showMessage,
                    )
                    MainTab.SETTINGS -> SettingsTabRoute(
                        bottomPadding = bottomPadding,
                        showMessage = showMessage,
                    )
                }
            }
        }

        HistoryTransferDialogHost()
        SettingsBackupDialogHost(showMessage = showMessage)
        RuleUpdateDialogHost()
        if (showSensitiveAuthDialog) {
            SensitiveAuthDialogHost(showMessage = showMessage)
        }
    }

    @Composable
    private fun OverviewTabRoute(
        bottomPadding: Dp,
        showMessage: (String) -> Unit,
    ) {
        val healthState by viewModel.healthState.collectAsStateWithLifecycle()
        val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
        val appsState by viewModel.appsCatalog.state.collectAsStateWithLifecycle()
        val historyState by viewModel.historyState.collectAsStateWithLifecycle()
        val ruleState by viewModel.ruleState.collectAsStateWithLifecycle()
        val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
        val testDownloadRunning by viewModel.testDownloadRunning.collectAsStateWithLifecycle()

        OverviewScreen(
            healthState = healthState,
            settingsState = settingsState,
            appsState = appsState,
            historyState = historyState,
            ruleState = ruleState,
            syncSummary = syncSummary,
            testDownloadRunning = testDownloadRunning,
            bottomContentPadding = bottomPadding,
            onNavigateTab = viewModel::selectTab,
            onNavigateToSettingsPermissions = viewModel::navigateToSettingsPermissions,
            onOpenAppInfo = {
                if (!SystemHealthChecker.openAppDetailsSettings(this@MainActivity)) {
                    showMessage(getString(R.string.snackbar_open_app_details_failed))
                }
            },
            onOpenNotificationListener = {
                if (!SystemHealthChecker.openNotificationListenerSettings(this@MainActivity)) {
                    showMessage(getString(R.string.snackbar_open_settings_failed))
                }
            },
            onRequestPostNotifications = ::requestNotificationPermissionOrOpenSettings,
            onOpenSensitiveAuth = {
                refreshShizukuAvailability()
                showSensitiveAuthDialog = true
            },
            onOpenPromotionSettings = { openPromotionSettingsSafely(showMessage) },
            onOpenBatteryOptimization = {
                if (!SystemHealthChecker.openBatteryOptimizationSettings(this@MainActivity)) {
                    showMessage(getString(R.string.snackbar_open_settings_failed))
                }
            },
            onOpenSyncSettings = {
                startActivity(Intent(this@MainActivity, SyncSettingsActivity::class.java))
            },
            onPublishTestOtp = { showMessage(viewModel.publishTestOtp()) },
            onToggleTestDownload = { showMessage(viewModel.toggleTestDownload()) },
        )
    }

    @Composable
    private fun AppsAndRulesTabRoute(
        bottomPadding: Dp,
    ) {
        val appsState by viewModel.appsCatalog.state.collectAsStateWithLifecycle()
        val ruleState by viewModel.ruleState.collectAsStateWithLifecycle()

        AppsAndRulesScreen(
            appsState = appsState,
            ruleState = ruleState,
            bottomContentPadding = bottomPadding,
            onSearchQueryChange = viewModel.appsCatalog::setSearchQuery,
            onFilterChange = viewModel.appsCatalog::setFilter,
            onToggleApp = viewModel.appsCatalog::setAppEnabled,
            onRefreshAndSort = viewModel.appsCatalog::refreshAndSortApps,
            onToggleRuleSubscription = viewModel::setRuleSubscriptionEnabled,
            onCheckRuleUpdates = { viewModel.checkRuleUpdates(force = true) },
            onInstallAvailableRule = {
                ruleState.availableManifest?.let(viewModel::installRuleUpdate)
            },
            onRestoreBuiltInRules = viewModel::restoreBuiltInRules,
        )
    }

    @Composable
    private fun HistoryTabRoute(
        bottomPadding: Dp,
        showMessage: (String) -> Unit,
    ) {
        val historyState by viewModel.historyState.collectAsStateWithLifecycle()
        val transferState by viewModel.historyTransferState.collectAsStateWithLifecycle()

        HistoryScreen(
            historyState = historyState,
            transferState = transferState,
            bottomContentPadding = bottomPadding,
            onSearchQueryChange = viewModel::setHistorySearchQuery,
            onDecisionFilterChange = viewModel::setHistoryDecisionFilter,
            onSortModeChange = viewModel::setHistorySortMode,
            onTogglePrivacyBlur = viewModel::togglePrivacyBlur,
            onToggleAppGroup = viewModel::toggleAppGroupExpanded,
            onTogglePackageRecordHistory = { pkg, enabled ->
                showMessage(viewModel.setPackageRecordHistory(pkg, enabled))
            },
            onCopyOtp = { code ->
                showMessage(
                    viewModel.copyTextToClipboard(
                        getString(R.string.clipboard_label_otp),
                        code,
                        sensitive = true,
                    ),
                )
            },
            onCopyBody = { body ->
                showMessage(
                    viewModel.copyTextToClipboard(
                        getString(R.string.clipboard_label_notification_body),
                        body,
                        sensitive = false,
                    ),
                )
            },
            onDeleteEntry = { id -> viewModel.deleteHistoryEntry(id, showMessage) },
            onDeletePackage = { pkg -> viewModel.deleteHistoryPackage(pkg, showMessage) },
            onClearAllHistory = { viewModel.clearAllHistory(showMessage) },
            onToggleRecording = { enabled ->
                showMessage(viewModel.setNotificationHistoryEnabled(enabled))
            },
            onChangeRetentionPolicy = { policy ->
                viewModel.setRetentionPolicy(policy, showMessage)
            },
            onExportHistory = { pickHistoryDocument(HistoryTransferAction.EXPORT, showMessage) },
            onExportHistoryEncrypted = { passphrase ->
                pickHistoryDocument(HistoryTransferAction.EXPORT, showMessage, passphrase)
            },
            onImportHistory = { pickHistoryDocument(HistoryTransferAction.IMPORT, showMessage) },
            onBlockedActionMessage = showMessage,
            onLoadMoreHistory = viewModel::loadMoreHistory,
            onLoadMoreGroupHistory = viewModel::loadMoreGroupHistory,
        )
    }

    @Composable
    private fun SettingsTabRoute(
        bottomPadding: Dp,
        showMessage: (String) -> Unit,
    ) {
        val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
        val healthState by viewModel.healthState.collectAsStateWithLifecycle()
        val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
        val rawDiagnostics by viewModel.rawDiagnosticsText.collectAsStateWithLifecycle()
        val settingsBackupState by viewModel.settingsBackupState.collectAsStateWithLifecycle()
        val settingsPermissionsFocusRequest by viewModel.settingsPermissionsFocusRequest.collectAsStateWithLifecycle()

        SettingsScreen(
            settingsState = settingsState,
            healthState = healthState,
            syncSummary = syncSummary,
            rawDiagnosticsText = rawDiagnostics,
            appVersionName = BuildConfig.VERSION_NAME,
            shizukuAvailability = shizukuAvailability,
            shizukuGrantInProgress = shizukuGrantInProgress,
            focusPermissionsRequestId = settingsPermissionsFocusRequest,
            bottomContentPadding = bottomPadding,
            onSelectAppLanguage = viewModel::setAppLanguage,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectCapsuleSkin = viewModel::setCapsuleSkin,
            onToggleDynamicColor = viewModel::setDynamicColorEnabled,
            onCapsuleDurationChange = { minutes ->
                viewModel.setCapsuleDurationMinutes(minutes)
                showMessage(getString(R.string.snackbar_duration_updated, minutes))
            },
            onToggleShowOtpDirectly = { checked ->
                viewModel.setShowOtpDirectly(checked)
                showMessage(
                    getString(
                        if (checked) R.string.snackbar_show_otp_on else R.string.snackbar_show_otp_off,
                    ),
                )
            },
            onToggleOtpOverlay = { checked ->
                handleOtpOverlayToggle(checked, showMessage)
            },
            onToggleDownloadCapsule = { checked ->
                viewModel.setDownloadCapsuleEnabled(checked)
                showMessage(
                    getString(
                        if (checked) {
                            R.string.snackbar_download_capsule_on
                        } else {
                            R.string.snackbar_download_capsule_off
                        },
                    ),
                )
            },
            onSelectDownloadRingMode = { mode ->
                viewModel.setDownloadRingMode(mode)
            },
            onToggleMaskClipboard = { checked ->
                viewModel.setMaskOtpClipboardPreview(checked)
                showMessage(
                    getString(
                        if (checked) {
                            R.string.snackbar_mask_clipboard_on
                        } else {
                            R.string.snackbar_mask_clipboard_off
                        },
                    ),
                )
            },
            onToggleShowWhitelistContent = { checked ->
                viewModel.setShowWhitelistContent(checked)
                showMessage(
                    getString(
                        if (checked) {
                            R.string.snackbar_whitelist_content_on
                        } else {
                            R.string.snackbar_whitelist_content_off
                        },
                    ),
                )
            },
            onToggleHistoryRecordNonWhitelisted = { checked ->
                viewModel.setHistoryRecordNonWhitelisted(checked)
                showMessage(
                    getString(
                        if (checked) {
                            R.string.snackbar_history_non_whitelisted_on
                        } else {
                            R.string.snackbar_history_non_whitelisted_off
                        },
                    ),
                )
            },
            settingsBackupState = settingsBackupState,
            onExportSettings = { showSettingsExportPassphraseDialog = true },
            onImportSettings = { launchSettingsImportPicker(showMessage) },
            onOpenSyncSettings = {
                startActivity(Intent(this@MainActivity, SyncSettingsActivity::class.java))
            },
            onToggleKeepAlive = { enabled ->
                handleKeepAliveToggle(enabled, showMessage)
            },
            onRequestPostNotificationsOrOpenSettings = ::requestNotificationPermissionOrOpenSettings,
            onOpenSensitiveNotificationAuth = {
                refreshShizukuAvailability()
                showSensitiveAuthDialog = true
            },
            onOpenPromotionSettings = { openPromotionSettingsSafely(showMessage) },
            onRefreshDiagnostics = {
                viewModel.refreshHealth()
                viewModel.refreshSyncSummary()
                refreshShizukuAvailability()
                showMessage(getString(R.string.snackbar_diagnostics_refreshed))
            },
            onOpenGitHubRepository = { openGitHubRepository(showMessage) },
            onShowMessage = showMessage,
        )
    }

    @Composable
    private fun HistoryTransferDialogHost() {
        val transferState by viewModel.historyTransferState.collectAsStateWithLifecycle()
        HistoryTransferDialogs(
            transferState = transferState,
            onSubmitPassphrase = { passphrase -> viewModel.historyTransfer.submitImportPassphrase(passphrase) },
            onConfirmImport = { includeExpired -> viewModel.historyTransfer.confirmImport(includeExpired) },
            onCancelPreview = { viewModel.historyTransfer.cancelPreview() },
            onAcknowledgeResult = { viewModel.historyTransfer.acknowledgeResult() },
        )
    }

    @Composable
    private fun SettingsBackupDialogHost(showMessage: (String) -> Unit) {
        if (showSettingsExportPassphraseDialog) {
            BackupExportPassphraseDialog(
                onConfirm = { passphrase ->
                    showSettingsExportPassphraseDialog = false
                    launchSettingsExportPicker(passphrase, showMessage)
                },
                onDismiss = { showSettingsExportPassphraseDialog = false },
            )
        }
        val backupState by viewModel.settingsBackupState.collectAsStateWithLifecycle()
        when (val state = backupState) {
            is SettingsBackupUiState.PassphraseRequired -> {
                BackupPassphraseUnlockDialog(
                    bodyText = stringResource(R.string.settings_backup_passphrase_unlock_body),
                    wrongPassphrase = state.wrongPassphrase,
                    onSubmit = viewModel::submitSettingsImportPassphrase,
                    onDismiss = viewModel::cancelSettingsBackup,
                )
            }
            is SettingsBackupUiState.Preview -> {
                SettingsBackupPreviewDialog(
                    state = state,
                    onSelectMode = viewModel::setSettingsImportMode,
                    onConfirm = viewModel::confirmSettingsImport,
                    onDismiss = viewModel::cancelSettingsBackup,
                )
            }
            is SettingsBackupUiState.Finished -> {
                AlertDialog(
                    onDismissRequest = viewModel::acknowledgeSettingsBackupResult,
                    title = {
                        Text(
                            stringResource(
                                if (state.success) {
                                    R.string.settings_backup_done
                                } else {
                                    R.string.settings_backup_failed
                                },
                            ),
                        )
                    },
                    text = { Text(state.message) },
                    confirmButton = {
                        TextButton(onClick = viewModel::acknowledgeSettingsBackupResult) {
                            Text(stringResource(R.string.common_confirm))
                        }
                    },
                )
            }
            else -> Unit
        }
    }

    @Composable
    private fun RuleUpdateDialogHost() {
        val ruleState by viewModel.ruleState.collectAsStateWithLifecycle()
        ruleState.pendingUpdateDialog?.let { manifest ->
            RuleUpdatePromptDialog(
                manifest = manifest,
                onConfirmInstall = viewModel::installPendingRuleUpdate,
                onDismiss = viewModel::dismissRuleUpdateDialog,
            )
        }
    }

    @Composable
    private fun SensitiveAuthDialogHost(showMessage: (String) -> Unit) {
        val healthState by viewModel.healthState.collectAsStateWithLifecycle()
        SensitiveNotificationAuthDialog(
            sensitiveGranted = healthState.sensitiveNotificationsGranted,
            shizukuAvailability = shizukuAvailability,
            shizukuGrantInProgress = shizukuGrantInProgress,
            onGrantViaShizuku = ::handleShizukuSensitiveGrant,
            onOpenShizukuApp = {
                if (!SensitiveNotificationGrantManager.openShizukuApp(this)) {
                    showMessage(getString(R.string.snackbar_shizuku_open_failed))
                }
            },
            onOpenShizukuWebsite = {
                if (!SensitiveNotificationGrantManager.openShizukuWebsite(this)) {
                    showMessage(getString(R.string.snackbar_browser_not_found_shizuku))
                }
            },
            onCopyAdbCommand = { command ->
                viewModel.copyTextToClipboard(
                    getString(R.string.clipboard_label_adb_command),
                    command,
                    sensitive = false,
                )
                showMessage(getString(R.string.snackbar_adb_command_copied))
            },
            onOpenDeveloperOptions = {
                if (!SystemHealthChecker.openDeveloperOptionsSettings(this)) {
                    showMessage(getString(R.string.snackbar_open_settings_failed))
                }
            },
            onOpenAppDetails = {
                if (!SystemHealthChecker.openAppDetailsSettings(this)) {
                    showMessage(getString(R.string.snackbar_open_app_details_failed))
                }
            },
            onRefreshStatus = {
                viewModel.refreshHealth()
                refreshShizukuAvailability()
                showMessage(getString(R.string.snackbar_permissions_shizuku_refreshed))
            },
            onDismiss = {
                if (!shizukuGrantInProgress) {
                    showSensitiveAuthDialog = false
                }
            },
        )
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener)
        Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionResultListener)
        super.onDestroy()
    }

    private fun refreshShizukuAvailability() {
        shizukuAvailability = SensitiveNotificationGrantManager.checkAvailability(this)
    }

    private fun handleShizukuSensitiveGrant() {
        if (shizukuGrantInProgress) return
        refreshShizukuAvailability()
        when (shizukuAvailability) {
            ShizukuAvailability.READY -> executeShizukuSensitiveGrant()
            ShizukuAvailability.PERMISSION_REQUIRED -> {
                pendingGrantAfterShizukuPermission = true
                if (!SensitiveNotificationGrantManager.requestShizukuPermission()) {
                    pendingGrantAfterShizukuPermission = false
                    showSnackbar(getString(R.string.snackbar_shizuku_request_failed))
                }
            }
            ShizukuAvailability.NOT_RUNNING -> {
                showSnackbar(getString(R.string.snackbar_shizuku_not_running))
            }
            ShizukuAvailability.NOT_INSTALLED -> {
                showSnackbar(getString(R.string.snackbar_shizuku_not_installed))
            }
            ShizukuAvailability.UNSUPPORTED_VERSION -> {
                showSnackbar(getString(R.string.snackbar_shizuku_unsupported))
            }
        }
    }

    private fun executeShizukuSensitiveGrant() {
        if (shizukuGrantInProgress) return
        shizukuGrantInProgress = true
        lifecycleScope.launch {
            try {
                val outcome = SensitiveNotificationGrantManager.grantViaShizuku(this@MainActivity)
                if (outcome is SensitiveGrantOutcome.Granted && outcome.listenerRebound) {
                    delay(350L)
                }
                val refreshedHealth = viewModel.refreshHealthSuspend()
                refreshShizukuAvailability()
                when (outcome) {
                    is SensitiveGrantOutcome.Granted -> {
                        if (refreshedHealth.sensitiveNotificationsGranted) {
                            showSensitiveAuthDialog = false
                            showSnackbar(
                                getString(
                                    if (outcome.listenerRebound) {
                                        R.string.snackbar_shizuku_granted_rebound
                                    } else {
                                        R.string.snackbar_shizuku_granted_only
                                    },
                                ),
                            )
                        } else {
                            showSnackbar(getString(R.string.snackbar_shizuku_grant_pending))
                        }
                    }
                    is SensitiveGrantOutcome.Failed -> {
                        showSnackbar(getString(R.string.snackbar_shizuku_grant_failed, outcome.message))
                    }
                }
            } finally {
                shizukuGrantInProgress = false
            }
        }
    }

    private fun openGitHubRepository(showMessage: (String) -> Unit) {
        val intent = Intent(Intent.ACTION_VIEW, "https://github.com/Venompool888/FluidCapsule".toUri())
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            showMessage(getString(R.string.snackbar_browser_not_found_repo))
        }
    }

    private fun showSnackbar(message: String) {
        pendingSnackbarMessage?.invoke(message)
    }

    private fun pickHistoryDocument(
        action: HistoryTransferAction,
        showMessage: (String) -> Unit,
        exportPassphrase: CharArray? = null,
    ) {
        val started = if (action == HistoryTransferAction.EXPORT && exportPassphrase != null && exportPassphrase.isNotEmpty()) {
            viewModel.historyTransfer.beginExport(exportPassphrase)
        } else {
            viewModel.historyTransfer.beginPicking(action)
        }
        if (!started) return
        val exporting = action == HistoryTransferAction.EXPORT
        val intent = Intent(
            if (exporting) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT,
        ).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            if (exporting) {
                val date = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                putExtra(Intent.EXTRA_TITLE, "FluidCapsule-history-$date.json")
            }
        }
        try {
            if (exporting) {
                exportDocumentLauncher.launch(intent)
            } else {
                importDocumentLauncher.launch(intent)
            }
        } catch (_: ActivityNotFoundException) {
            viewModel.historyTransfer.acceptDocument(null)
            showMessage(getString(R.string.snackbar_file_picker_unavailable))
        } catch (_: SecurityException) {
            viewModel.historyTransfer.acceptDocument(null)
            showMessage(getString(R.string.snackbar_file_picker_denied))
        }
    }

    private fun launchSettingsExportPicker(
        passphrase: CharArray?,
        showMessage: (String) -> Unit,
    ) {
        if (!viewModel.prepareSettingsExport(passphrase)) return
        val date = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "FluidCapsule-settings-$date.json")
        }
        try {
            settingsExportDocumentLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel.cancelPendingSettingsExport()
            showMessage(getString(R.string.snackbar_file_picker_unavailable))
        } catch (_: SecurityException) {
            viewModel.cancelPendingSettingsExport()
            showMessage(getString(R.string.snackbar_file_picker_denied))
        }
    }

    private fun launchSettingsImportPicker(showMessage: (String) -> Unit) {
        if (viewModel.settingsBackupState.value.isBusy) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
        try {
            settingsImportDocumentLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            showMessage(getString(R.string.snackbar_file_picker_unavailable))
        } catch (_: SecurityException) {
            showMessage(getString(R.string.snackbar_file_picker_denied))
        }
    }

    private fun requestNotificationPermissionOrOpenSettings() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.areNotificationsEnabled()) {
            if (!SystemHealthChecker.openAppNotificationSettings(this)) {
                showSnackbar(getString(R.string.snackbar_notification_settings_unavailable))
            }
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            postNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (!SystemHealthChecker.openAppNotificationSettings(this)) {
                showSnackbar(getString(R.string.snackbar_notification_settings_unavailable))
            }
        }
    }

    private fun handleKeepAliveToggle(enabled: Boolean, showMessage: (String) -> Unit) {
        if (enabled) {
            val manager = getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingEnableKeepAliveAfterPermission = true
                    postNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    showMessage(getString(R.string.snackbar_keepalive_need_permission))
                } else {
                    if (SystemHealthChecker.openAppNotificationSettings(this)) {
                        showMessage(getString(R.string.snackbar_keepalive_allow_in_settings))
                    } else {
                        showMessage(getString(R.string.snackbar_notification_settings_unavailable))
                    }
                }
                return
            }
        }
        pendingEnableKeepAliveAfterPermission = false
        viewModel.setKeepAliveEnabled(enabled)
        showMessage(
            getString(
                if (enabled) R.string.snackbar_keepalive_on else R.string.snackbar_keepalive_off,
            ),
        )
    }

    private fun handleOtpOverlayToggle(enabled: Boolean, showMessage: (String) -> Unit) {
        val hasOverlayChannel = canEnableOtpOverlayDirectly(
            accessibilityActive = KeepAliveAccessibilityService.activeInstance() != null,
            canDrawOverlays = Settings.canDrawOverlays(this),
        )
        if (enabled && !hasOverlayChannel) {
            pendingEnableOtpOverlayAfterPermission = true
            if (SystemHealthChecker.openOverlayPermissionSettings(this)) {
                showMessage(getString(R.string.snackbar_otp_overlay_grant_prompt))
            } else {
                pendingEnableOtpOverlayAfterPermission = false
                showMessage(getString(R.string.snackbar_otp_overlay_settings_failed))
            }
            return
        }
        pendingEnableOtpOverlayAfterPermission = false
        viewModel.setOtpOverlayEnabled(enabled)
        showMessage(
            getString(
                if (enabled) R.string.snackbar_otp_overlay_on else R.string.snackbar_otp_overlay_off,
            ),
        )
    }

    private fun openPromotionSettingsSafely(showMessage: (String) -> Unit) {
        when (SystemHealthChecker.openPromotionSettingsSafely(this)) {
            PromotionSettingsLaunchResult.OpenedPromotionSettings -> Unit
            PromotionSettingsLaunchResult.FallbackToAppNotificationSettings -> {
                showMessage(getString(R.string.snackbar_promotion_fallback))
            }
            PromotionSettingsLaunchResult.Unavailable -> {
                showMessage(getString(R.string.snackbar_notification_settings_unavailable))
            }
        }
    }

    companion object {
        private const val KEY_PENDING_KEEP_ALIVE = "main.pendingKeepAlive"
        private const val KEY_PENDING_OTP_OVERLAY = "main.pendingOtpOverlay"
        private const val KEY_PENDING_SHIZUKU_GRANT = "main.pendingShizukuGrant"
        private const val KEY_SHOW_SENSITIVE_DIALOG = "main.showSensitiveDialog"

        internal fun canEnableOtpOverlayDirectly(
            accessibilityActive: Boolean,
            canDrawOverlays: Boolean,
        ): Boolean = accessibilityActive || canDrawOverlays
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryTransferDialogs(
    transferState: HistoryTransferState,
    onSubmitPassphrase: (CharArray) -> Unit,
    onConfirmImport: (Boolean) -> Unit,
    onCancelPreview: () -> Unit,
    onAcknowledgeResult: () -> Unit,
) {
    val context = LocalContext.current
    val locale = context.activeLocale()
    when (transferState) {
        is HistoryTransferState.PassphraseRequired -> {
            BackupPassphraseUnlockDialog(
                bodyText = stringResource(R.string.history_backup_passphrase_unlock_body),
                wrongPassphrase = transferState.wrongPassphrase,
                onSubmit = onSubmitPassphrase,
                onDismiss = onCancelPreview,
            )
        }
        is HistoryTransferState.Preview -> {
            val expired = transferState.expired > 0
            val summary = stringResource(
                R.string.history_transfer_preview_summary,
                transferState.metadata.count,
                transferState.policy.localizedLabel(locale),
                transferState.expired,
            ) + if (transferState.encrypted) {
                stringResource(R.string.history_transfer_preview_encrypted_note)
            } else {
                ""
            }
            val message = if (expired) {
                summary + stringResource(R.string.history_transfer_preview_forever_hint)
            } else {
                summary
            }
            if (expired) {
                AlertDialog(
                    onDismissRequest = onCancelPreview,
                    title = { Text(stringResource(R.string.history_transfer_import_title)) },
                    text = { Text(message) },
                    confirmButton = {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(onClick = onCancelPreview) {
                                Text(stringResource(R.string.common_cancel))
                            }
                            TextButton(onClick = { onConfirmImport(false) }) {
                                Text(stringResource(R.string.history_transfer_import_within_policy))
                            }
                            TextButton(onClick = { onConfirmImport(true) }) {
                                Text(stringResource(R.string.history_transfer_import_all_forever))
                            }
                        }
                    },
                )
            } else {
                AlertDialog(
                    onDismissRequest = onCancelPreview,
                    title = { Text(stringResource(R.string.history_transfer_import_title)) },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { onConfirmImport(false) }) {
                            Text(stringResource(R.string.history_transfer_import_action))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onCancelPreview) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                )
            }
        }
        is HistoryTransferState.Finished -> {
            AlertDialog(
                onDismissRequest = onAcknowledgeResult,
                title = {
                    Text(
                        stringResource(
                            if (transferState.success) {
                                R.string.history_transfer_done
                            } else {
                                R.string.history_transfer_failed
                            },
                        ),
                    )
                },
                text = { Text(transferState.message) },
                confirmButton = {
                    TextButton(onClick = onAcknowledgeResult) {
                        Text(stringResource(R.string.common_confirm))
                    }
                },
            )
        }
        else -> Unit
    }
}

@Composable
private fun RuleUpdatePromptDialog(
    manifest: VerifiedManifest,
    onConfirmInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val version = manifest.manifest.version
    val notes = manifest.manifest.notes.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rule_update_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rule_update_dialog_body, version))
                if (notes.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.rule_update_dialog_notes, notes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirmInstall) {
                Text(stringResource(R.string.rule_update_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.rule_update_dialog_dismiss))
            }
        },
    )
}
