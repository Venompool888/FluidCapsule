package io.github.venompool888.fluidcapsule.ui.state

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleDownloadProgress
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.core.DownloadStatus
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsStore
import io.github.venompool888.fluidcapsule.history.HistoryTransferAction
import io.github.venompool888.fluidcapsule.history.HistoryTransferState
import io.github.venompool888.fluidcapsule.history.NotificationHistoryAppGroup
import io.github.venompool888.fluidcapsule.history.NotificationHistoryEntry
import io.github.venompool888.fluidcapsule.history.NotificationHistoryStore
import io.github.venompool888.fluidcapsule.history.NotificationHistoryTransfer
import io.github.venompool888.fluidcapsule.integration.DownloadDisplayFormatter
import io.github.venompool888.fluidcapsule.integration.NotificationStageClassifier
import io.github.venompool888.fluidcapsule.integration.SpeedtestTextParser
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveAccessibilityService
import io.github.venompool888.fluidcapsule.keepalive.KeepAliveService
import io.github.venompool888.fluidcapsule.notification.TencentMessageAccumulator
import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.parser.OtpParser
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator
import io.github.venompool888.fluidcapsule.publisher.PublisherRouter
import io.github.venompool888.fluidcapsule.rules.RuleCheckResult
import io.github.venompool888.fluidcapsule.rules.RuleInstallResult
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.rules.RuleSubscriptionPrefs
import io.github.venompool888.fluidcapsule.rules.RuleUpdateGateway
import io.github.venompool888.fluidcapsule.rules.RuleUpdateGatewayProvider
import io.github.venompool888.fluidcapsule.rules.VerifiedManifest
import io.github.venompool888.fluidcapsule.settings.AppLanguage
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.AppRuleStore
import io.github.venompool888.fluidcapsule.settings.ApplicationListCache
import io.github.venompool888.fluidcapsule.settings.CachedApplicationEntry
import io.github.venompool888.fluidcapsule.settings.CapsuleDisplayDuration
import io.github.venompool888.fluidcapsule.settings.CapsuleSkin
import io.github.venompool888.fluidcapsule.settings.DownloadRingMode
import io.github.venompool888.fluidcapsule.settings.EmailAppClassifier
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.NotificationWhitelist
import io.github.venompool888.fluidcapsule.settings.ResolvedCapsuleSkin
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.sync.SyncConfig
import io.github.venompool888.fluidcapsule.sync.SyncRealtimeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class MainTab(@param:StringRes val labelRes: Int) {
    OVERVIEW(R.string.tab_overview),
    APPS_AND_RULES(R.string.tab_apps_and_rules),
    HISTORY(R.string.tab_history),
    SETTINGS(R.string.tab_settings),
}

enum class AppFilter(@param:StringRes val labelRes: Int) {
    ALL(R.string.apps_filter_all),
    ENABLED(R.string.apps_filter_enabled),
    CUSTOM_RULE(R.string.apps_filter_custom),
    PROGRESS_OR_REPLY(R.string.apps_filter_progress_reply),
    EMAIL(R.string.apps_filter_email),
}

enum class HistorySortMode(val storageValue: String, @param:StringRes val labelRes: Int) {
    TIME("time", R.string.history_sort_time),
    APP_COUNT("app_count", R.string.history_sort_app_count),
    ;

    companion object {
        fun fromStorageValue(value: String): HistorySortMode =
            entries.firstOrNull { it.storageValue == value } ?: TIME
    }
}

enum class HistoryDecisionFilter(@param:StringRes val labelRes: Int, val dbDecision: String?) {
    ALL(R.string.history_filter_all, null),
    PUBLISHED(R.string.history_filter_published, "PUBLISHED"),
    HAS_OTP(R.string.history_filter_has_otp, null),
    FILTERED(R.string.history_filter_filtered, "FILTERED"),
    SKIPPED(R.string.history_filter_skipped, "SKIPPED"),
}

@Immutable
data class AppEntryUi(
    val packageName: String,
    val label: String,
    val isEmailApp: Boolean,
    val isDefaultSms: Boolean,
    val isEnabled: Boolean,
    val otpOnly: Boolean,
    val rule: AppRule,
    val capabilityTagResIds: List<Int>,
    val supportsProgressOrReply: Boolean,
) {
    val hasCustomRule: Boolean
        get() = otpOnly || rule != AppRule()
}

@Immutable
data class CloudSmsRuleSummary(
    val packageName: String,
    val rule: AppRule,
    val otpOnly: Boolean,
)

@Immutable
data class AppsUiState(
    val entries: List<AppEntryUi> = emptyList(),
    val searchQuery: String = "",
    val filter: AppFilter = AppFilter.ALL,
    val selectedCount: Int = 0,
    val defaultSmsPackage: String? = null,
    val defaultSmsLabel: String? = null,
    val cloudSmsRule: CloudSmsRuleSummary? = null,
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    @param:StringRes val refreshWarningRes: Int? = null,
) {
    val visibleEntries: List<AppEntryUi>
        get() {
            val query = searchQuery.trim().lowercase()
            return entries.filter { entry ->
                val matchesFilter = when (filter) {
                    AppFilter.ALL -> true
                    AppFilter.ENABLED -> entry.isEnabled
                    AppFilter.CUSTOM_RULE -> entry.hasCustomRule
                    AppFilter.PROGRESS_OR_REPLY -> entry.supportsProgressOrReply
                    AppFilter.EMAIL -> entry.isEmailApp
                }
                val matchesQuery = query.isEmpty() ||
                    entry.label.lowercase().contains(query) ||
                    entry.packageName.lowercase().contains(query)
                matchesFilter && matchesQuery
            }
        }
}

@Immutable
sealed interface RuleStatusState {
    data object NeverChecked : RuleStatusState
    data object SubscriptionEnabled : RuleStatusState
    data object SubscriptionDisabled : RuleStatusState
    data object Checking : RuleStatusState
    data class Available(val version: Int) : RuleStatusState
    data object UpToDate : RuleStatusState
    data class IncompatibleCheck(val version: Int) : RuleStatusState
    data object Offline : RuleStatusState
    data object CheckFailed : RuleStatusState
    data object Disabled : RuleStatusState
    data object Installing : RuleStatusState
    data object Installed : RuleStatusState
    data object InstallIncompatible : RuleStatusState
    data object InstallFailed : RuleStatusState
    data object Restoring : RuleStatusState
    data object Restored : RuleStatusState
    data object RestoreFailed : RuleStatusState
}

@Immutable
data class RuleSubscriptionUiState(
    val subscriptionEnabled: Boolean = true,
    val installedVersion: Int = 1,
    val isBuiltInSource: Boolean = true,
    val statusState: RuleStatusState = RuleStatusState.NeverChecked,
    val checkInFlight: Boolean = false,
    val installInFlight: Boolean = false,
    val restoreInFlight: Boolean = false,
    val availableManifest: VerifiedManifest? = null,
    val pendingUpdateDialog: VerifiedManifest? = null,
) {
    val isBusy: Boolean
        get() = checkInFlight || installInFlight || restoreInFlight
}

@Immutable
data class SyncSummaryState(
    val isConnected: Boolean = false,
    val isLive: Boolean = false,
    val reconnecting: Boolean = false,
    val account: String = "",
    val server: String = "",
    val lastError: String = "",
    val summaryText: String = "",
)

@Immutable
data class HistoryUiState(
    val recordingEnabled: Boolean = false,
    val retentionPolicy: HistoryRetentionPolicy = HistoryRetentionPolicy.DEFAULT,
    val sortMode: HistorySortMode = HistorySortMode.TIME,
    val searchQuery: String = "",
    val decisionFilter: HistoryDecisionFilter = HistoryDecisionFilter.ALL,
    val privacyBlurEnabled: Boolean = false,
    val totalCount: Long = 0L,
    val timelineEntries: List<NotificationHistoryEntry> = emptyList(),
    val timelineHasMore: Boolean = false,
    val timelineReachedHardCap: Boolean = false,
    val appGroups: List<NotificationHistoryAppGroup> = emptyList(),
    val expandedPackages: Set<String> = emptySet(),
    val loadingGroupPackages: Set<String> = emptySet(),
    val expandedGroupEntries: Map<String, List<NotificationHistoryEntry>> = emptyMap(),
    val groupHasMore: Map<String, Boolean> = emptyMap(),
    val groupReachedHardCap: Map<String, Boolean> = emptyMap(),
    val entryOtps: Map<Long, String> = emptyMap(),
    val packageRecordHistory: Map<String, Boolean> = emptyMap(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
)

@Immutable
data class SettingsUiState(
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val capsuleSkin: CapsuleSkin = CapsuleSkin.AUTO,
    val resolvedCapsuleSkin: ResolvedCapsuleSkin = CapsuleSkin.AUTO.resolveCurrent(),
    val dynamicColorEnabled: Boolean = false,
    val capsuleDurationMinutes: Int = 5,
    val showOtpDirectly: Boolean = true,
    val otpOverlayEnabled: Boolean = false,
    val downloadCapsuleEnabled: Boolean = true,
    val downloadRingMode: DownloadRingMode = DownloadRingMode.PERCENT,
    val maskOtpClipboardPreview: Boolean = false,
    val showWhitelistContent: Boolean = true,
    val keepAliveEnabled: Boolean = false,
)

class AppsCatalogController(
    private val context: Context,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    private val _state = MutableStateFlow(AppsUiState())
    val state: StateFlow<AppsUiState> = _state.asStateFlow()

    @Volatile
    private var cachedOrder: List<CachedApplicationEntry> = emptyList()
    @Volatile
    private var scanInFlight = false
    private val rebuildSeq = AtomicLong(0L)

    init {
        loadInitialFromCache()
    }

    fun loadInitialFromCache() {
        scope.launch(Dispatchers.IO) {
            val cached = ApplicationListCache.load(context)
            if (cached.isNotEmpty()) {
                val selected = NotificationWhitelist.packages(context)
                cachedOrder = sortEntriesInitial(cached, selected)
                rebuildEntriesOnIo(isInitialLoading = false)
            }
            withContext(Dispatchers.Main.immediate) {
                refreshAppsFromPackageManager(reSortAfterScan = cached.isEmpty())
            }
        }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun setFilter(filter: AppFilter) {
        _state.update { it.copy(filter = filter) }
    }

    /** Toggles whitelist membership in place so the list never jumps out from under the user's finger. */
    fun setAppEnabled(packageName: String, enabled: Boolean) {
        _state.update { current ->
            var changed = false
            val updatedEntries = current.entries.map { entry ->
                if (entry.packageName == packageName && entry.isEnabled != enabled) {
                    changed = true
                    entry.copy(isEnabled = enabled)
                } else {
                    entry
                }
            }
            val nextCount = if (changed) {
                (current.selectedCount + if (enabled) 1 else -1).coerceAtLeast(0)
            } else {
                current.selectedCount
            }
            current.copy(
                selectedCount = nextCount,
                entries = updatedEntries,
            )
        }
        scope.launch(Dispatchers.IO) {
            NotificationWhitelist.setEnabled(context, packageName, enabled)
            val updatedCount = NotificationWhitelist.packages(context).size
            _state.update { current -> current.copy(selectedCount = updatedCount) }
        }
    }

    /** Re-reads whitelist/rules on resume without disrupting current scroll order. */
    fun refreshRulesInPlace() {
        scope.launch(Dispatchers.IO) {
            if (cachedOrder.isEmpty()) {
                val cached = ApplicationListCache.load(context)
                if (cached.isNotEmpty()) {
                    cachedOrder = sortEntriesInitial(cached, NotificationWhitelist.packages(context))
                }
            }
            if (cachedOrder.isNotEmpty()) {
                rebuildEntriesOnIo(isInitialLoading = false)
            } else {
                refreshCloudSmsOnlyOnIo()
            }
        }
    }

    /** Explicitly scans installed applications and sorts enabled apps to the top. */
    fun refreshAndSortApps() {
        refreshAppsFromPackageManager(reSortAfterScan = true)
    }

    private fun refreshAppsFromPackageManager(reSortAfterScan: Boolean) {
        if (scanInFlight) return
        scanInFlight = true
        val refreshStartedAtMs = SystemClock.elapsedRealtime()
        _state.update { it.copy(isRefreshing = true, refreshWarningRes = null) }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { scanInstalledApplications(context) }
            }
            val elapsed = SystemClock.elapsedRealtime() - refreshStartedAtMs
            val remaining = (MIN_REFRESH_INDICATOR_MS - elapsed).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            scanInFlight = false
            result.onSuccess { scanned ->
                withContext(Dispatchers.IO) {
                    ApplicationListCache.save(context, scanned)
                    val selected = NotificationWhitelist.packages(context)
                    val currentOrder = cachedOrder
                    cachedOrder = if (reSortAfterScan || currentOrder.isEmpty()) {
                        sortEntriesInitial(scanned, selected)
                    } else {
                        val existingRank = currentOrder.withIndex().associate { it.value.packageName to it.index }
                        scanned.sortedWith(
                            compareBy<CachedApplicationEntry> { existingRank[it.packageName] ?: Int.MAX_VALUE }
                                .thenByDescending { it.packageName in selected }
                                .thenBy { it.label.lowercase() },
                        )
                    }
                    rebuildEntriesOnIo(isInitialLoading = false, clearWarning = true)
                }
            }.onFailure {
                _state.update { current ->
                    current.copy(
                        isInitialLoading = false,
                        isRefreshing = false,
                        refreshWarningRes = if (current.entries.isEmpty()) {
                            R.string.apps_scan_failed_empty
                        } else {
                            R.string.apps_scan_failed_cached
                        },
                    )
                }
            }
        }
    }

    private fun refreshCloudSmsOnlyOnIo() {
        val seq = rebuildSeq.incrementAndGet()
        val pkg = context.packageName
        val selectedCount = NotificationWhitelist.packages(context).size
        val defaultSmsPkg = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val defaultSmsLabel = defaultSmsPkg?.let { resolveAppLabel(context, it) }
        val cloudRule = CloudSmsRuleSummary(
            packageName = pkg,
            rule = AppRuleStore.get(context, pkg),
            otpOnly = NotificationWhitelist.isOtpOnly(context, pkg),
        )
        if (seq != rebuildSeq.get()) return
        _state.update {
            it.copy(
                selectedCount = selectedCount,
                defaultSmsPackage = defaultSmsPkg,
                defaultSmsLabel = defaultSmsLabel,
                cloudSmsRule = cloudRule,
            )
        }
    }

    private fun rebuildEntriesOnIo(isInitialLoading: Boolean, clearWarning: Boolean = false) {
        val seq = rebuildSeq.incrementAndGet()
        val orderSnapshot = cachedOrder
        val selected = NotificationWhitelist.packages(context)
        val otpOnlyPackages = NotificationWhitelist.otpOnlyPackages(context)
        val allRules = AppRuleStore.getAll(context)
        val defaultSmsPkg = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val defaultSmsLabel = defaultSmsPkg?.let { resolveAppLabel(context, it) }
        val builtEntries = orderSnapshot.map { cached ->
            val rule = allRules[cached.packageName] ?: AppRule()
            val isDefaultSms = defaultSmsPkg != null && cached.packageName == defaultSmsPkg
            val capabilities = buildCapabilities(cached.packageName, cached.isEmailApp, isDefaultSms)
            AppEntryUi(
                packageName = cached.packageName,
                label = cached.label,
                isEmailApp = cached.isEmailApp,
                isDefaultSms = isDefaultSms,
                isEnabled = cached.packageName in selected,
                otpOnly = cached.packageName in otpOnlyPackages,
                rule = rule,
                capabilityTagResIds = capabilities,
                supportsProgressOrReply = cached.packageName in PROGRESS_OR_REPLY_PACKAGES,
            )
        }
        val selfPkg = context.packageName
        val cloudRule = CloudSmsRuleSummary(
            packageName = selfPkg,
            rule = allRules[selfPkg] ?: AppRule(),
            otpOnly = selfPkg in otpOnlyPackages,
        )
        if (seq != rebuildSeq.get()) return
        _state.update { current ->
            current.copy(
                entries = builtEntries,
                selectedCount = selected.size,
                defaultSmsPackage = defaultSmsPkg,
                defaultSmsLabel = defaultSmsLabel,
                cloudSmsRule = cloudRule,
                isInitialLoading = isInitialLoading,
                isRefreshing = scanInFlight,
                refreshWarningRes = if (clearWarning) null else current.refreshWarningRes,
            )
        }
    }

    private fun sortEntriesInitial(
        entries: List<CachedApplicationEntry>,
        selected: Set<String>,
    ): List<CachedApplicationEntry> = entries.sortedWith(
        compareByDescending<CachedApplicationEntry> { it.packageName in selected }
            .thenBy { it.label.lowercase() },
    )

    companion object {
        private const val MIN_REFRESH_INDICATOR_MS = 600L
        private val PROGRESS_OR_REPLY_PACKAGES = setOf(
            NotificationStageClassifier.MEITUAN_PACKAGE,
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            SpeedtestTextParser.SPEEDTEST_PACKAGE,
            TencentMessageAccumulator.WECHAT_PACKAGE,
            TencentMessageAccumulator.QQ_PACKAGE,
        )

        private fun buildCapabilities(
            packageName: String,
            isEmailApp: Boolean,
            isDefaultSms: Boolean,
        ): List<Int> = buildList {
            if (isDefaultSms) add(R.string.apps_cap_default_sms)
            if (isEmailApp) add(R.string.apps_cap_email)
            when (packageName) {
                NotificationStageClassifier.MEITUAN_PACKAGE,
                NotificationStageClassifier.LOCALSEND_PACKAGE,
                -> add(R.string.apps_cap_progress)
                SpeedtestTextParser.SPEEDTEST_PACKAGE -> add(R.string.apps_cap_speedtest)
                TencentMessageAccumulator.WECHAT_PACKAGE,
                TencentMessageAccumulator.QQ_PACKAGE,
                -> add(R.string.apps_cap_tencent)
            }
        }

        private fun resolveAppLabel(context: Context, packageName: String): String = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)

        private fun scanInstalledApplications(context: Context): List<CachedApplicationEntry> {
            val pm = context.packageManager
            val selected = NotificationWhitelist.packages(context)
            val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
            val mailtoIntent = Intent(Intent.ACTION_SENDTO, "mailto:test@example.com".toUri())
            val mailtoHandlers = if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(mailtoIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mailtoIntent, 0)
            }.asSequence().map { it.activityInfo.packageName }.toHashSet()

            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launchablePackages = if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }.asSequence().map { it.activityInfo.packageName }.toHashSet()

            val installed = if (Build.VERSION.SDK_INT >= 33) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
            return installed.asSequence()
                .filter { it.packageName != context.packageName }
                .filter { app ->
                    app.packageName in launchablePackages ||
                        app.packageName == defaultSms ||
                        app.packageName in selected ||
                        app.flags and ApplicationInfo.FLAG_SYSTEM == 0
                }
                .map { app ->
                    CachedApplicationEntry(
                        packageName = app.packageName,
                        label = pm.getApplicationLabel(app).toString(),
                        isEmailApp = EmailAppClassifier.isEmailApp(app.packageName, mailtoHandlers),
                    )
                }
                .distinctBy { it.packageName }
                .toList()
        }
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app: Application get() = getApplication()
    private val rulesExecutor = Executors.newSingleThreadExecutor()
    /** History deletes wait their turn here instead of racing the listener's writes on the main thread. */
    private val historyMutationExecutor = Executors.newSingleThreadExecutor()
    private val rulePrefs = RuleSubscriptionPrefs(app)
    private val ruleGateway: RuleUpdateGateway = RuleUpdateGatewayProvider.create(app)
    private var promptedRuleVersion = 0
    private var savedStateRestored = false
    private val historyQuerySeq = AtomicLong(0L)
    private val healthRefreshSeq = AtomicLong(0L)
    private val syncRefreshSeq = AtomicLong(0L)
    private val permissionsFocusSeq = AtomicInteger(0)
    private val testDownloadSessionCounter = AtomicLong(100_000L)
    private var testDownloadJob: Job? = null
    private var historyQueryJob: Job? = null
    private var historySearchDebounceJob: Job? = null
    private val groupLoadJobs = mutableMapOf<String, Job>()
    private var timelineDisplayLimit = HISTORY_DISPLAY_LIMIT
    private val groupDisplayLimits = mutableMapOf<String, Int>()
    private var activeTestDownloadEventId: String? = null

    private val _testDownloadRunning = MutableStateFlow(false)
    val testDownloadRunning: StateFlow<Boolean> = _testDownloadRunning.asStateFlow()

    private val historyTransferLock = Any()
    @Volatile
    private var _historyTransfer: NotificationHistoryTransfer? = null
    @Volatile
    private var viewModelCleared = false

    val historyTransfer: NotificationHistoryTransfer
        get() = _historyTransfer ?: synchronized(historyTransferLock) {
            _historyTransfer ?: createAndAttachHistoryTransfer().also { _historyTransfer = it }
        }

    val appsCatalog = AppsCatalogController(app, viewModelScope)

    private val _currentTab = MutableStateFlow(MainTab.OVERVIEW)
    val currentTab: StateFlow<MainTab> = _currentTab.asStateFlow()

    private val _settingsPermissionsFocusRequest = MutableStateFlow(0)
    val settingsPermissionsFocusRequest: StateFlow<Int> = _settingsPermissionsFocusRequest.asStateFlow()

    private val _historyTransferState = MutableStateFlow<HistoryTransferState>(HistoryTransferState.Idle)
    val historyTransferState: StateFlow<HistoryTransferState> = _historyTransferState.asStateFlow()

    private val _healthState = MutableStateFlow(SystemHealthState.EMPTY)
    val healthState: StateFlow<SystemHealthState> = _healthState.asStateFlow()

    private val _rawDiagnosticsText = MutableStateFlow("")
    val rawDiagnosticsText: StateFlow<String> = _rawDiagnosticsText.asStateFlow()

    private val _settingsState = MutableStateFlow(readSettingsState())
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    private val _syncSummary = MutableStateFlow(SyncSummaryState())
    val syncSummary: StateFlow<SyncSummaryState> = _syncSummary.asStateFlow()

    private val _ruleState = MutableStateFlow(RuleSubscriptionUiState())
    val ruleState: StateFlow<RuleSubscriptionUiState> = _ruleState.asStateFlow()

    private val _historyState = MutableStateFlow(
        HistoryUiState(
            recordingEnabled = UserSettings.notificationHistoryEnabled(app),
            retentionPolicy = UserSettings.notificationHistoryRetentionPolicy(app),
            sortMode = HistorySortMode.fromStorageValue(UserSettings.notificationHistorySortMode(app)),
            isLoading = true,
        ),
    )
    val historyState: StateFlow<HistoryUiState> = _historyState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Warm up NotificationHistoryTransfer off the main thread so cacheDir orphan cleanup
            // never blocks cold startup.
            val transfer = historyTransfer
            if (viewModelCleared) {
                transfer.detach()
                transfer.close()
            }
        }
        refreshHealth()
        refreshSyncSummary()
        refreshRuleRuntimeAsync(triggerAutoCheck = false)
        refreshHistory()
    }

    private fun createAndAttachHistoryTransfer(): NotificationHistoryTransfer {
        return NotificationHistoryTransfer(app).apply {
            attach { state ->
                _historyTransferState.value = state
                if (state is HistoryTransferState.Finished) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val latestPolicy = UserSettings.notificationHistoryRetentionPolicy(app)
                        withContext(Dispatchers.Main.immediate) {
                            _historyState.update { it.copy(retentionPolicy = latestPolicy) }
                            if (state.success) {
                                refreshHistory()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        viewModelCleared = true
        testDownloadJob?.cancel()
        historySearchDebounceJob?.cancel()
        historyQueryJob?.cancel()
        groupLoadJobs.values.forEach { it.cancel() }
        groupLoadJobs.clear()
        val transfer = synchronized(historyTransferLock) {
            _historyTransfer.also { _historyTransfer = null }
        }
        transfer?.detach()
        transfer?.close()
        rulesExecutor.shutdownNow()
        historyMutationExecutor.shutdown()
    }

    fun selectTab(tab: MainTab) {
        _settingsPermissionsFocusRequest.value = 0
        if (_currentTab.value == tab) return
        _currentTab.value = tab
        when (tab) {
            MainTab.OVERVIEW -> {
                refreshHealth()
                refreshSyncSummary()
                refreshHistoryCountOnly()
            }
            MainTab.APPS_AND_RULES -> {
                appsCatalog.refreshRulesInPlace()
            }
            MainTab.HISTORY -> refreshHistory()
            MainTab.SETTINGS -> {
                refreshHealth()
                refreshSyncSummary()
            }
        }
    }

    fun navigateToSettingsPermissions() {
        selectTab(MainTab.SETTINGS)
        _settingsPermissionsFocusRequest.value = permissionsFocusSeq.incrementAndGet()
    }

    fun restoreSavedState(savedInstanceState: Bundle?) {
        if (savedStateRestored || savedInstanceState == null) return
        savedStateRestored = true
        savedInstanceState.getString(KEY_CURRENT_PAGE)?.let { savedTab ->
            MainTab.entries.firstOrNull { it.name == savedTab }?.let { _currentTab.value = it }
        }
        if (historyTransfer.state == HistoryTransferState.Idle) {
            val picker = savedInstanceState.getString(KEY_HISTORY_PICKER)
            if (picker != null) {
                HistoryTransferAction.entries.firstOrNull { it.name == picker }
                    ?.let(historyTransfer::beginPicking)
            } else if (savedInstanceState.getBoolean(KEY_HISTORY_BUSY, false)) {
                historyTransfer.interrupted()
            }
        }
    }

    fun saveState(outState: Bundle) {
        outState.putString(KEY_CURRENT_PAGE, _currentTab.value.name)
        val currentTransferState = _historyTransfer?.state ?: HistoryTransferState.Idle
        outState.putString(
            KEY_HISTORY_PICKER,
            (currentTransferState as? HistoryTransferState.Picking)?.action?.name,
        )
        outState.putBoolean(KEY_HISTORY_BUSY, currentTransferState != HistoryTransferState.Idle)
    }

    fun refreshOnResume() {
        refreshHealth()
        refreshSyncSummary()
        appsCatalog.refreshRulesInPlace()
        refreshHistory()
        refreshRuleRuntimeAsync(triggerAutoCheck = true)
    }

    fun refreshHealth() {
        val seq = healthRefreshSeq.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            val health = SystemHealthChecker.check(app)
            val rawDiagnostics = DiagnosticsStore.snapshot(app)
            val settings = readSettingsState()
            withContext(Dispatchers.Main.immediate) {
                if (seq != healthRefreshSeq.get()) return@withContext
                _healthState.value = health
                _rawDiagnosticsText.value = rawDiagnostics
                _settingsState.value = settings
            }
        }
    }

    suspend fun refreshHealthSuspend(): SystemHealthState {
        val seq = healthRefreshSeq.incrementAndGet()
        val (health, rawDiagnostics, settings) = withContext(Dispatchers.IO) {
            Triple(
                SystemHealthChecker.check(app),
                DiagnosticsStore.snapshot(app),
                readSettingsState(),
            )
        }
        withContext(Dispatchers.Main.immediate) {
            if (seq >= healthRefreshSeq.get()) {
                _healthState.value = health
                _rawDiagnosticsText.value = rawDiagnostics
                _settingsState.value = settings
            }
        }
        return health
    }

    fun refreshSyncSummary() {
        val seq = syncRefreshSeq.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            val summary = readSyncSummary()
            withContext(Dispatchers.Main.immediate) {
                if (seq != syncRefreshSeq.get()) return@withContext
                _syncSummary.value = summary
            }
        }
    }

    private fun refreshRuleRuntimeAsync(triggerAutoCheck: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val subEnabled = rulePrefs.subscriptionEnabled
            val currentVersion = runCatching { RuleRuntime.current(app).version }.getOrDefault(1)
            withContext(Dispatchers.Main.immediate) {
                _ruleState.update {
                    it.copy(
                        subscriptionEnabled = subEnabled,
                        installedVersion = currentVersion,
                        isBuiltInSource = currentVersion <= 1,
                    )
                }
                if (triggerAutoCheck && subEnabled) {
                    checkRuleUpdates(force = false)
                }
            }
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        if (AppLanguage.current(app) == language) return
        AppLanguage.apply(app, language)
        _settingsState.update { it.copy(appLanguage = language) }
        refreshHealth()
        refreshSyncSummary()
        appsCatalog.refreshRulesInPlace()
    }

    fun setThemeMode(mode: ThemeMode) {
        if (UserSettings.themeMode(app) == mode) return
        UserSettings.setThemeMode(app, mode)
        _settingsState.update { it.copy(themeMode = mode) }
    }

    fun setCapsuleSkin(skin: CapsuleSkin) {
        if (UserSettings.capsuleSkin(app) == skin) return
        UserSettings.setCapsuleSkin(app, skin)
        _settingsState.update {
            it.copy(
                capsuleSkin = skin,
                resolvedCapsuleSkin = UserSettings.resolvedCapsuleSkin(app),
                dynamicColorEnabled = UserSettings.dynamicColorEnabled(app),
            )
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        UserSettings.setDynamicColorEnabled(app, enabled)
        _settingsState.update { it.copy(dynamicColorEnabled = enabled) }
    }

    fun setCapsuleDurationMinutes(minutes: Int) {
        UserSettings.setCapsuleDisplayDurationMinutes(app, minutes)
        _settingsState.update {
            it.copy(capsuleDurationMinutes = UserSettings.capsuleDisplayDurationMinutes(app))
        }
    }

    fun setShowOtpDirectly(enabled: Boolean) {
        UserSettings.setShowOtpDirectly(app, enabled)
        _settingsState.update { it.copy(showOtpDirectly = enabled) }
    }

    fun setOtpOverlayEnabled(enabled: Boolean) {
        UserSettings.setOtpOverlayEnabled(app, enabled)
        _settingsState.update { it.copy(otpOverlayEnabled = enabled) }
    }

    fun setDownloadCapsuleEnabled(enabled: Boolean) {
        UserSettings.setDownloadCapsuleEnabled(app, enabled)
        _settingsState.update { it.copy(downloadCapsuleEnabled = enabled) }
    }

    fun setDownloadRingMode(mode: DownloadRingMode) {
        if (UserSettings.downloadRingMode(app) == mode) return
        UserSettings.setDownloadRingMode(app, mode)
        _settingsState.update { it.copy(downloadRingMode = mode) }
    }

    fun setMaskOtpClipboardPreview(enabled: Boolean) {
        UserSettings.setMaskOtpClipboardPreview(app, enabled)
        _settingsState.update { it.copy(maskOtpClipboardPreview = enabled) }
    }

    fun setShowWhitelistContent(enabled: Boolean) {
        UserSettings.setShowWhitelistContent(app, enabled)
        _settingsState.update { it.copy(showWhitelistContent = enabled) }
    }

    fun setKeepAliveEnabled(enabled: Boolean) {
        UserSettings.setKeepAliveEnabled(app, enabled)
        val intent = Intent(app, KeepAliveService::class.java)
        if (enabled) {
            app.startForegroundService(intent)
        } else {
            app.stopService(intent)
        }
        _settingsState.update { it.copy(keepAliveEnabled = enabled) }
        refreshHealth()
    }

    fun publishTestOtp(): String {
        val now = System.currentTimeMillis()
        val showDirectly = UserSettings.showOtpDirectly(app)
        PublisherRouter.publish(
            app,
            CapsuleEvent(
                sourcePackage = app.packageName,
                sourceLabel = app.getString(R.string.app_name),
                eventId = UUID.randomUUID().toString(),
                kind = CapsuleKind.OTP,
                title = app.getString(R.string.vm_test_otp_title),
                shortText = "482913",
                body = app.getString(R.string.listener_otp_valid_fmt, 5),
                action = CapsuleAction.CopySensitiveText("482913"),
                privacy = if (showDirectly) CapsulePrivacy.SHOW_FULL else CapsulePrivacy.HIDE_SENSITIVE,
                createdAtMillis = now,
                expiresAtMillis = now + 5 * 60_000L,
                dedupeKey = "test:482913",
            ),
        )
        refreshHealth()
        return if (UserSettings.otpOverlayEnabled(app) &&
            (KeepAliveAccessibilityService.activeInstance() != null || Settings.canDrawOverlays(app))
        ) {
            app.getString(R.string.vm_test_otp_sent_island)
        } else {
            app.getString(R.string.vm_test_otp_sent_system)
        }
    }

    fun toggleTestDownload(): String {
        if (testDownloadJob?.isActive == true) {
            testDownloadJob?.cancel()
            testDownloadJob = null
            _testDownloadRunning.value = false
            val existingId = activeTestDownloadEventId
            activeTestDownloadEventId = null
            if (existingId != null) {
                CapsuleCoordinator.consume(app, existingId)
            }
            refreshHealth()
            return app.getString(R.string.vm_test_dl_stopped)
        }

        val eventId = "test:download:${UUID.randomUUID()}"
        val sessionId = testDownloadSessionCounter.getAndIncrement()
        val totalBytes = 1_200_000_000L
        val downloadIcon = Icon.createWithResource(app, R.drawable.ic_download)
        activeTestDownloadEventId = eventId
        _testDownloadRunning.value = true

        testDownloadJob = viewModelScope.launch {
            try {
                // Step 1: initial indeterminate preparation stage
                publishSimulatedDownloadEvent(
                    eventId = eventId,
                    sessionId = sessionId,
                    icon = downloadIcon,
                    status = DownloadStatus.ACTIVE,
                    fraction = null,
                    downloadedBytes = null,
                    totalBytes = totalBytes,
                    etaSeconds = null,
                    indeterminate = true,
                )
                refreshHealth()
                delay(700L)

                // Step 2: active determinate progress ticks
                val totalSteps = 16
                val stepDelayMs = 450L
                for (step in 1..totalSteps) {
                    val fraction = (0.04f + 0.94f * (step.toFloat() / totalSteps.toFloat())).coerceIn(0.04f, 0.98f)
                    val downloadedBytes = (totalBytes.toDouble() * fraction.toDouble()).roundToLong()
                    val remainingSeconds = ceil((totalSteps - step + 1) * stepDelayMs / 1000.0).toLong().coerceAtLeast(1L)
                    publishSimulatedDownloadEvent(
                        eventId = eventId,
                        sessionId = sessionId,
                        icon = downloadIcon,
                        status = DownloadStatus.ACTIVE,
                        fraction = fraction,
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        etaSeconds = remainingSeconds,
                        indeterminate = false,
                    )
                    val latestMode = UserSettings.downloadRingMode(app)
                    if (_settingsState.value.downloadRingMode != latestMode) {
                        _settingsState.update { it.copy(downloadRingMode = latestMode) }
                    }
                    delay(stepDelayMs)
                }

                // Step 3: completion morph
                publishSimulatedDownloadEvent(
                    eventId = eventId,
                    sessionId = sessionId,
                    icon = downloadIcon,
                    status = DownloadStatus.COMPLETED,
                    fraction = 1f,
                    downloadedBytes = totalBytes,
                    totalBytes = totalBytes,
                    etaSeconds = 0L,
                    indeterminate = false,
                )
                refreshHealth()
            } finally {
                _testDownloadRunning.value = false
                if (activeTestDownloadEventId == eventId) {
                    activeTestDownloadEventId = null
                }
            }
        }

        return if (UserSettings.downloadCapsuleEnabled(app) &&
            (KeepAliveAccessibilityService.activeInstance() != null || Settings.canDrawOverlays(app))
        ) {
            app.getString(R.string.vm_test_dl_started_island)
        } else {
            app.getString(R.string.vm_test_dl_started_system)
        }
    }

    private fun publishSimulatedDownloadEvent(
        eventId: String,
        sessionId: Long,
        icon: Icon,
        status: DownloadStatus,
        fraction: Float?,
        downloadedBytes: Long?,
        totalBytes: Long,
        etaSeconds: Long?,
        indeterminate: Boolean,
    ) {
        val now = System.currentTimeMillis()
        val locale = app.activeLocale()
        val ringMode = UserSettings.downloadRingMode(app)
        val percent = when {
            status == DownloadStatus.COMPLETED -> 100
            fraction != null -> (fraction * 100f).roundToInt().coerceIn(0, 100)
            else -> null
        }
        val progressModel = CapsuleDownloadProgress(
            status = status,
            fraction = fraction,
            percent = percent,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            etaSeconds = etaSeconds,
            itemLabel = "4K_Demo.mp4",
            sessionId = sessionId,
        )
        val etaText = DownloadDisplayFormatter.formatEtaCompact(etaSeconds, status, indeterminate, locale)
        val sizeSummary = DownloadDisplayFormatter.formatSizeSummary(downloadedBytes, totalBytes, locale)
        val body = listOfNotNull(
            etaText,
            percent?.let { if (status == DownloadStatus.ACTIVE) "$it%" else null },
            sizeSummary,
        ).joinToString(" · ")
        val shortText = DownloadDisplayFormatter.formatShortChipText(progressModel, ringMode, indeterminate, locale)
        val ttlMillis = if (status == DownloadStatus.ACTIVE) 5 * 60_000L else 8_000L

        PublisherRouter.publish(
            app,
            CapsuleEvent(
                sourcePackage = app.packageName,
                sourceLabel = app.getString(R.string.vm_test_dl_source),
                sourceSmallIcon = icon,
                eventId = eventId,
                kind = CapsuleKind.CUSTOM,
                title = if (status == DownloadStatus.COMPLETED) {
                    app.getString(R.string.vm_test_dl_title_done)
                } else {
                    app.getString(R.string.vm_test_dl_title_active)
                },
                shortText = shortText,
                body = body,
                action = CapsuleAction.None,
                privacy = CapsulePrivacy.SHOW_FULL,
                createdAtMillis = now,
                expiresAtMillis = now + ttlMillis,
                dedupeKey = eventId,
                progress = fraction?.let { (it * 1_000f).roundToInt().coerceIn(0, 1_000) },
                progressMax = 1_000,
                progressIndeterminate = indeterminate && fraction == null,
                sourcePostedAtMillis = now,
                downloadProgress = progressModel,
            ),
        )
    }

    fun copyTextToClipboard(label: String, value: String, sensitive: Boolean): String {
        val masked = sensitive && UserSettings.maskOtpClipboardPreview(app)
        val clip = ClipData.newPlainText(label, value)
        if (masked && Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        app.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        return when {
            sensitive && masked -> app.getString(R.string.vm_copied_otp_masked, value)
            sensitive -> app.getString(R.string.vm_copied_otp, value)
            else -> app.getString(R.string.common_content_copied)
        }
    }

    // ---- Rule subscription ----

    fun setRuleSubscriptionEnabled(enabled: Boolean) {
        rulePrefs.subscriptionEnabled = enabled
        _ruleState.update {
            it.copy(
                subscriptionEnabled = enabled,
                statusState = if (enabled) {
                    RuleStatusState.SubscriptionEnabled
                } else {
                    RuleStatusState.SubscriptionDisabled
                },
            )
        }
        if (enabled) checkRuleUpdates(force = false)
    }

    fun checkRuleUpdates(force: Boolean) {
        val current = _ruleState.value
        if (current.checkInFlight || (!force && !rulePrefs.subscriptionEnabled)) return
        _ruleState.update { it.copy(checkInFlight = true, statusState = RuleStatusState.Checking) }
        rulesExecutor.execute {
            val result = runCatching { ruleGateway.check(force) }.getOrDefault(RuleCheckResult.Failed)
            viewModelScope.launch(Dispatchers.Main.immediate) {
                when (result) {
                    is RuleCheckResult.Available -> {
                        val version = result.manifest.manifest.version
                        val showDialog = result.shouldPrompt &&
                            rulePrefs.subscriptionEnabled &&
                            !force &&
                            promptedRuleVersion != version &&
                            _ruleState.value.pendingUpdateDialog == null
                        if (showDialog) {
                            promptedRuleVersion = version
                            ruleGateway.dismiss(version)
                        }
                        _ruleState.update { state ->
                            state.copy(
                                checkInFlight = false,
                                availableManifest = result.manifest,
                                statusState = RuleStatusState.Available(version),
                                pendingUpdateDialog = if (showDialog) result.manifest else state.pendingUpdateDialog,
                            )
                        }
                    }
                    is RuleCheckResult.UpToDate -> {
                        _ruleState.update {
                            it.copy(
                                checkInFlight = false,
                                availableManifest = null,
                                installedVersion = result.version,
                                isBuiltInSource = result.version <= 1 && it.isBuiltInSource,
                                statusState = RuleStatusState.UpToDate,
                            )
                        }
                    }
                    is RuleCheckResult.Incompatible -> {
                        _ruleState.update {
                            it.copy(
                                checkInFlight = false,
                                statusState = RuleStatusState.IncompatibleCheck(result.version),
                            )
                        }
                    }
                    RuleCheckResult.Offline -> {
                        _ruleState.update { it.copy(checkInFlight = false, statusState = RuleStatusState.Offline) }
                    }
                    RuleCheckResult.Failed -> {
                        _ruleState.update { it.copy(checkInFlight = false, statusState = RuleStatusState.CheckFailed) }
                    }
                    RuleCheckResult.Disabled -> {
                        _ruleState.update { it.copy(checkInFlight = false, statusState = RuleStatusState.Disabled) }
                    }
                }
            }
        }
    }

    fun installRuleUpdate(manifest: VerifiedManifest) {
        if (_ruleState.value.installInFlight) return
        _ruleState.update {
            it.copy(
                installInFlight = true,
                pendingUpdateDialog = null,
                statusState = RuleStatusState.Installing,
            )
        }
        rulesExecutor.execute {
            val result = runCatching { ruleGateway.install(manifest) }.getOrDefault(RuleInstallResult.Failed)
            viewModelScope.launch(Dispatchers.Main.immediate) {
                _ruleState.update { current ->
                    when (result) {
                        is RuleInstallResult.Installed -> current.copy(
                            installInFlight = false,
                            availableManifest = null,
                            installedVersion = result.version,
                            isBuiltInSource = false,
                            statusState = RuleStatusState.Installed,
                        )
                        RuleInstallResult.Incompatible -> current.copy(
                            installInFlight = false,
                            statusState = RuleStatusState.InstallIncompatible,
                        )
                        RuleInstallResult.Failed -> current.copy(
                            installInFlight = false,
                            statusState = RuleStatusState.InstallFailed,
                        )
                    }
                }
            }
        }
    }

    fun installPendingRuleUpdate() {
        val manifest = _ruleState.value.pendingUpdateDialog ?: return
        installRuleUpdate(manifest)
    }

    fun dismissRuleUpdateDialog() {
        _ruleState.update { it.copy(pendingUpdateDialog = null) }
    }

    fun restoreBuiltInRules() {
        if (_ruleState.value.restoreInFlight) return
        _ruleState.update { it.copy(restoreInFlight = true, statusState = RuleStatusState.Restoring) }
        rulesExecutor.execute {
            val success = runCatching { ruleGateway.restoreBuiltIn() }.isSuccess
            viewModelScope.launch(Dispatchers.Main.immediate) {
                _ruleState.update { current ->
                    if (success) {
                        current.copy(
                            restoreInFlight = false,
                            availableManifest = null,
                            installedVersion = 1,
                            isBuiltInSource = true,
                            statusState = RuleStatusState.Restored,
                        )
                    } else {
                        current.copy(
                            restoreInFlight = false,
                            statusState = RuleStatusState.RestoreFailed,
                        )
                    }
                }
            }
        }
    }

    // ---- History ----

    fun setNotificationHistoryEnabled(enabled: Boolean): String {
        UserSettings.setNotificationHistoryEnabled(app, enabled)
        _historyState.update { it.copy(recordingEnabled = enabled) }
        refreshHistory()
        return app.getString(
            if (enabled) R.string.history_recording_on else R.string.history_recording_off,
        )
    }

    fun setRetentionPolicy(policy: HistoryRetentionPolicy, onResult: (String) -> Unit) {
        mutateHistory(
            work = { NotificationHistoryStore.setRetentionPolicy(app, policy) },
            onSuccess = {
                _historyState.update { it.copy(retentionPolicy = policy) }
                refreshHistory()
                if (policy.unit == io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit.FOREVER) {
                    app.getString(R.string.history_retention_saved_forever)
                } else {
                    app.getString(
                        R.string.history_retention_saved,
                        policy.localizedLabel(app.activeLocale()),
                    )
                }
            },
            onResult = onResult,
        )
    }

    fun setHistorySortMode(mode: HistorySortMode) {
        if (_historyState.value.sortMode == mode) return
        historySearchDebounceJob?.cancel()
        timelineDisplayLimit = HISTORY_DISPLAY_LIMIT
        groupDisplayLimits.clear()
        UserSettings.setNotificationHistorySortMode(app, mode.storageValue)
        _historyState.update {
            it.copy(
                sortMode = mode,
                expandedPackages = emptySet(),
                loadingGroupPackages = emptySet(),
                expandedGroupEntries = emptyMap(),
                groupHasMore = emptyMap(),
                groupReachedHardCap = emptyMap(),
            )
        }
        refreshHistory()
    }

    fun setHistorySearchQuery(query: String) {
        if (_historyState.value.searchQuery == query) return
        timelineDisplayLimit = HISTORY_DISPLAY_LIMIT
        groupDisplayLimits.clear()
        _historyState.update { it.copy(searchQuery = query, isLoading = true) }
        historySearchDebounceJob?.cancel()
        historyQueryJob?.cancel()
        historySearchDebounceJob = viewModelScope.launch {
            if (query.isNotEmpty()) {
                delay(HISTORY_SEARCH_DEBOUNCE_MS)
            }
            refreshHistory()
        }
    }

    fun setHistoryDecisionFilter(filter: HistoryDecisionFilter) {
        if (_historyState.value.decisionFilter == filter) return
        historySearchDebounceJob?.cancel()
        timelineDisplayLimit = HISTORY_DISPLAY_LIMIT
        groupDisplayLimits.clear()
        _historyState.update { it.copy(decisionFilter = filter) }
        refreshHistory()
    }

    fun loadMoreHistory() {
        val current = _historyState.value
        if (current.sortMode != HistorySortMode.TIME) return
        if (current.isLoading || current.isLoadingMore || !current.timelineHasMore) return
        if (timelineDisplayLimit >= HISTORY_MAX_FETCH_LIMIT) return
        timelineDisplayLimit = (timelineDisplayLimit + HISTORY_DISPLAY_LIMIT)
            .coerceAtMost(HISTORY_MAX_FETCH_LIMIT)
        refreshHistory(loadingMore = true)
    }

    fun loadMoreGroupHistory(sourcePackage: String) {
        val currentLimit = groupDisplayLimits[sourcePackage] ?: HISTORY_DISPLAY_LIMIT
        if (currentLimit >= HISTORY_MAX_FETCH_LIMIT) return
        groupDisplayLimits[sourcePackage] = (currentLimit + HISTORY_DISPLAY_LIMIT)
            .coerceAtMost(HISTORY_MAX_FETCH_LIMIT)
        loadExpandedPackageEntries(sourcePackage)
    }

    fun togglePrivacyBlur() {
        _historyState.update { it.copy(privacyBlurEnabled = !it.privacyBlurEnabled) }
    }

    fun toggleAppGroupExpanded(sourcePackage: String) {
        val current = _historyState.value
        if (sourcePackage in current.expandedPackages) {
            groupLoadJobs.remove(sourcePackage)?.cancel()
            _historyState.update {
                it.copy(
                    expandedPackages = it.expandedPackages - sourcePackage,
                    loadingGroupPackages = it.loadingGroupPackages - sourcePackage,
                )
            }
            return
        }
        _historyState.update {
            it.copy(
                expandedPackages = it.expandedPackages + sourcePackage,
                loadingGroupPackages = it.loadingGroupPackages + sourcePackage,
            )
        }
        loadExpandedPackageEntries(sourcePackage)
    }

    fun setPackageRecordHistory(sourcePackage: String, recordHistory: Boolean): String {
        val existing = AppRuleStore.get(app, sourcePackage)
        AppRuleStore.set(app, sourcePackage, existing.copy(recordHistory = recordHistory))
        _historyState.update {
            it.copy(packageRecordHistory = it.packageRecordHistory + (sourcePackage to recordHistory))
        }
        appsCatalog.refreshRulesInPlace()
        return app.getString(
            if (recordHistory) R.string.history_pkg_record_on else R.string.history_pkg_record_off,
        )
    }

    fun deleteHistoryEntry(id: Long, onResult: (String) -> Unit) {
        mutateHistory(
            work = { NotificationHistoryStore.deleteEntry(app, id) },
            onSuccess = {
                refreshHistory()
                app.getString(R.string.history_entry_deleted)
            },
            onResult = onResult,
        )
    }

    fun deleteHistoryPackage(sourcePackage: String, onResult: (String) -> Unit) {
        mutateHistory(
            work = { NotificationHistoryStore.deletePackage(app, sourcePackage) },
            onSuccess = { deleted ->
                groupLoadJobs.remove(sourcePackage)?.cancel()
                groupDisplayLimits.remove(sourcePackage)
                _historyState.update {
                    it.copy(
                        expandedPackages = it.expandedPackages - sourcePackage,
                        loadingGroupPackages = it.loadingGroupPackages - sourcePackage,
                        expandedGroupEntries = it.expandedGroupEntries - sourcePackage,
                        groupHasMore = it.groupHasMore - sourcePackage,
                        groupReachedHardCap = it.groupReachedHardCap - sourcePackage,
                    )
                }
                refreshHistory()
                app.resources.getQuantityString(R.plurals.history_deleted_count, deleted, deleted)
            },
            onResult = onResult,
        )
    }

    fun clearAllHistory(onResult: (String) -> Unit) {
        mutateHistory(
            work = { NotificationHistoryStore.clear(app) },
            onSuccess = { deleted ->
                groupLoadJobs.values.forEach { it.cancel() }
                groupLoadJobs.clear()
                groupDisplayLimits.clear()
                timelineDisplayLimit = HISTORY_DISPLAY_LIMIT
                _historyState.update {
                    it.copy(
                        expandedPackages = emptySet(),
                        loadingGroupPackages = emptySet(),
                        expandedGroupEntries = emptyMap(),
                        groupHasMore = emptyMap(),
                        groupReachedHardCap = emptyMap(),
                    )
                }
                refreshHistory()
                app.resources.getQuantityString(R.plurals.history_deleted_count, deleted, deleted)
            },
            onResult = onResult,
        )
    }

    private fun <T> mutateHistory(
        work: () -> T,
        onSuccess: (T) -> String,
        onResult: (String) -> Unit,
    ) {
        if ((_historyTransfer?.state ?: HistoryTransferState.Idle) != HistoryTransferState.Idle) {
            onResult(app.getString(R.string.history_busy_retry))
            return
        }
        historyMutationExecutor.execute {
            val result = runCatching(work)
            viewModelScope.launch(Dispatchers.Main.immediate) {
                val message = result.fold(
                    onSuccess = onSuccess,
                    onFailure = { it.message ?: app.getString(R.string.history_operation_failed) },
                )
                onResult(message)
            }
        }
    }

    fun isHistoryMutationBlocked(): Boolean =
        (_historyTransfer?.state ?: HistoryTransferState.Idle) != HistoryTransferState.Idle

    fun refreshHistory(loadingMore: Boolean = false) {
        historyQueryJob?.cancel()
        val seq = historyQuerySeq.incrementAndGet()
        val snapshot = _historyState.value
        val query = snapshot.searchQuery.trim()
        val filter = snapshot.decisionFilter
        val sortMode = snapshot.sortMode
        val expanded = snapshot.expandedPackages
        val currentTimelineLimit = timelineDisplayLimit
        val currentGroupLimits = groupDisplayLimits.toMap()

        _historyState.update {
            it.copy(
                isLoading = !loadingMore,
                isLoadingMore = loadingMore,
            )
        }

        historyQueryJob = viewModelScope.launch(Dispatchers.IO) {
            val recordingEnabled = UserSettings.notificationHistoryEnabled(app)
            val retentionPolicy = UserSettings.notificationHistoryRetentionPolicy(app)
            val rulePack = runCatching { RuleRuntime.current(app) }.getOrDefault(
                io.github.venompool888.fluidcapsule.rules.RulePack.EMPTY,
            )
            if (!isActive) return@launch
            val total = NotificationHistoryStore.count(app)
            val otpMap = mutableMapOf<Long, String>()

            var timeline: List<NotificationHistoryEntry> = emptyList()
            var timelineHasMore = false
            var timelineReachedHardCap = false
            var groups: List<NotificationHistoryAppGroup> = emptyList()
            val groupEntries = mutableMapOf<String, List<NotificationHistoryEntry>>()
            val groupMoreMap = mutableMapOf<String, Boolean>()
            val groupHardCapMap = mutableMapOf<String, Boolean>()
            val recordMap = mutableMapOf<String, Boolean>()

            if (sortMode == HistorySortMode.TIME) {
                val probeLimit = (currentTimelineLimit + 1).coerceAtMost(HISTORY_MAX_FETCH_LIMIT)
                if (query.isEmpty() && filter == HistoryDecisionFilter.ALL) {
                    val raw = NotificationHistoryStore.recent(app, probeLimit)
                    timeline = raw.take(currentTimelineLimit)
                    timeline.forEach { entry ->
                        extractOtpCode(entry, rulePack)?.let { otpMap[entry.id] = it }
                    }
                    timelineHasMore = raw.size > currentTimelineLimit || total > timeline.size
                    timelineReachedHardCap = timelineHasMore && currentTimelineLimit >= HISTORY_MAX_FETCH_LIMIT
                } else if (filter == HistoryDecisionFilter.HAS_OTP) {
                    val scanLimit = (currentTimelineLimit * 2 + 1).coerceAtMost(HISTORY_MAX_FETCH_LIMIT)
                    val raw = NotificationHistoryStore.search(app, query, null, scanLimit)
                    val matched = ArrayList<NotificationHistoryEntry>(currentTimelineLimit + 1)
                    for (entry in raw) {
                        if (!isActive) return@launch
                        val code = extractOtpCode(entry, rulePack)
                        if (code != null) {
                            otpMap[entry.id] = code
                            matched.add(entry)
                            if (matched.size > currentTimelineLimit) break
                        }
                    }
                    timeline = matched.take(currentTimelineLimit)
                    timelineHasMore = matched.size > currentTimelineLimit ||
                        (raw.size >= scanLimit && scanLimit < HISTORY_MAX_FETCH_LIMIT)
                    timelineReachedHardCap = (matched.size > currentTimelineLimit &&
                        currentTimelineLimit >= HISTORY_MAX_FETCH_LIMIT) ||
                        (raw.size >= HISTORY_MAX_FETCH_LIMIT && matched.size >= currentTimelineLimit)
                } else {
                    val raw = NotificationHistoryStore.search(app, query, filter.dbDecision, probeLimit)
                    timeline = raw.take(currentTimelineLimit)
                    timeline.forEach { entry ->
                        if (!isActive) return@launch
                        extractOtpCode(entry, rulePack)?.let { otpMap[entry.id] = it }
                    }
                    timelineHasMore = raw.size > currentTimelineLimit
                    timelineReachedHardCap = (raw.size >= HISTORY_MAX_FETCH_LIMIT) &&
                        (currentTimelineLimit >= HISTORY_MAX_FETCH_LIMIT)
                }
            } else {
                val allGroups = NotificationHistoryStore.appGroups(app)
                val allRules = AppRuleStore.getAll(app)
                val matchingPackages: Set<String>? = if (query.isNotEmpty() || filter != HistoryDecisionFilter.ALL) {
                    val matchedEntries = if (filter == HistoryDecisionFilter.HAS_OTP) {
                        NotificationHistoryStore.search(app, query, null, 500).filter {
                            extractOtpCode(it, rulePack) != null
                        }
                    } else {
                        NotificationHistoryStore.search(app, query, filter.dbDecision, 500)
                    }
                    val fromEntries = matchedEntries.mapTo(mutableSetOf()) { it.sourcePackage }
                    val fromLabels = if (filter == HistoryDecisionFilter.ALL && query.isNotEmpty()) {
                        allGroups.filter {
                            it.sourceLabel.contains(query, ignoreCase = true) ||
                                it.sourcePackage.contains(query, ignoreCase = true)
                        }.mapTo(mutableSetOf()) { it.sourcePackage }
                    } else {
                        emptySet()
                    }
                    fromEntries + fromLabels
                } else {
                    null
                }
                groups = if (matchingPackages == null) {
                    allGroups
                } else {
                    allGroups.filter { it.sourcePackage in matchingPackages }
                }
                groups.forEach { group ->
                    recordMap[group.sourcePackage] = (allRules[group.sourcePackage] ?: AppRule()).recordHistory
                }
                expanded.forEach { pkg ->
                    if (!isActive) return@launch
                    val pkgLimit = currentGroupLimits[pkg] ?: HISTORY_DISPLAY_LIMIT
                    val page = loadFilteredPackageEntries(pkg, query, filter, rulePack, otpMap, pkgLimit)
                    groupEntries[pkg] = page.entries
                    groupMoreMap[pkg] = page.hasMore
                    groupHardCapMap[pkg] = page.reachedHardCap
                }
            }

            if (!isActive) return@launch
            withContext(Dispatchers.Main.immediate) {
                if (seq != historyQuerySeq.get()) return@withContext
                _historyState.update { current ->
                    current.copy(
                        recordingEnabled = recordingEnabled,
                        retentionPolicy = retentionPolicy,
                        totalCount = total,
                        timelineEntries = timeline,
                        timelineHasMore = timelineHasMore,
                        timelineReachedHardCap = timelineReachedHardCap,
                        appGroups = groups,
                        loadingGroupPackages = emptySet(),
                        expandedGroupEntries = groupEntries,
                        groupHasMore = groupMoreMap,
                        groupReachedHardCap = groupHardCapMap,
                        entryOtps = otpMap,
                        packageRecordHistory = recordMap,
                        isLoading = false,
                        isLoadingMore = false,
                    )
                }
            }
        }
    }

    private fun refreshHistoryCountOnly() {
        viewModelScope.launch(Dispatchers.IO) {
            val total = NotificationHistoryStore.count(app)
            val enabled = UserSettings.notificationHistoryEnabled(app)
            withContext(Dispatchers.Main.immediate) {
                _historyState.update { it.copy(totalCount = total, recordingEnabled = enabled) }
            }
        }
    }

    private fun loadExpandedPackageEntries(sourcePackage: String) {
        val snapshot = _historyState.value
        val query = snapshot.searchQuery.trim()
        val filter = snapshot.decisionFilter
        val pkgLimit = groupDisplayLimits[sourcePackage] ?: HISTORY_DISPLAY_LIMIT
        groupLoadJobs.remove(sourcePackage)?.cancel()
        groupLoadJobs[sourcePackage] = viewModelScope.launch(Dispatchers.IO) {
            val rulePack = runCatching { RuleRuntime.current(app) }.getOrDefault(
                io.github.venompool888.fluidcapsule.rules.RulePack.EMPTY,
            )
            if (!isActive) return@launch
            val otpMap = mutableMapOf<Long, String>()
            val page = loadFilteredPackageEntries(sourcePackage, query, filter, rulePack, otpMap, pkgLimit)
            val recordHistory = AppRuleStore.get(app, sourcePackage).recordHistory
            if (!isActive) return@launch
            withContext(Dispatchers.Main.immediate) {
                _historyState.update { current ->
                    current.copy(
                        loadingGroupPackages = current.loadingGroupPackages - sourcePackage,
                        expandedGroupEntries = current.expandedGroupEntries + (sourcePackage to page.entries),
                        groupHasMore = current.groupHasMore + (sourcePackage to page.hasMore),
                        groupReachedHardCap = current.groupReachedHardCap + (sourcePackage to page.reachedHardCap),
                        entryOtps = current.entryOtps + otpMap,
                        packageRecordHistory = current.packageRecordHistory + (sourcePackage to recordHistory),
                    )
                }
            }
        }
    }

    private data class FilteredPackagePage(
        val entries: List<NotificationHistoryEntry>,
        val hasMore: Boolean,
        val reachedHardCap: Boolean,
    )

    private fun loadFilteredPackageEntries(
        sourcePackage: String,
        query: String,
        filter: HistoryDecisionFilter,
        rulePack: io.github.venompool888.fluidcapsule.rules.RulePack,
        otpMap: MutableMap<Long, String>,
        displayLimit: Int,
    ): FilteredPackagePage {
        val probeLimit = (displayLimit + 1).coerceAtMost(HISTORY_MAX_FETCH_LIMIT)
        val raw = NotificationHistoryStore.forPackage(app, sourcePackage, probeLimit)
        val filtered = raw.filter { entry ->
            val matchesQuery = query.isEmpty() ||
                entry.title.contains(query, ignoreCase = true) ||
                entry.primaryText.contains(query, ignoreCase = true) ||
                entry.combinedText.contains(query, ignoreCase = true) ||
                entry.sourceLabel.contains(query, ignoreCase = true) ||
                entry.sourcePackage.contains(query, ignoreCase = true)
            val otp = extractOtpCode(entry, rulePack)
            if (otp != null) otpMap[entry.id] = otp
            val matchesFilter = when (filter) {
                HistoryDecisionFilter.ALL -> true
                HistoryDecisionFilter.HAS_OTP -> otp != null
                else -> entry.decision == filter.dbDecision
            }
            matchesQuery && matchesFilter
        }
        val pageEntries = filtered.take(displayLimit)
        val hasMore = filtered.size > displayLimit ||
            (raw.size >= probeLimit && probeLimit < HISTORY_MAX_FETCH_LIMIT)
        val reachedHardCap = raw.size >= HISTORY_MAX_FETCH_LIMIT && displayLimit >= HISTORY_MAX_FETCH_LIMIT
        return FilteredPackagePage(
            entries = pageEntries,
            hasMore = hasMore,
            reachedHardCap = reachedHardCap,
        )
    }

    private fun extractOtpCode(
        entry: NotificationHistoryEntry,
        rulePack: io.github.venompool888.fluidcapsule.rules.RulePack,
    ): String? {
        val primary = entry.primaryText.ifBlank { entry.combinedText }
        val result = OtpParser.parse(primary, rulePack)
        if (result is OtpParseResult.Success) return result.code
        if (entry.combinedText.isNotBlank() && entry.combinedText != primary) {
            val fallback = OtpParser.parse(entry.combinedText, rulePack)
            if (fallback is OtpParseResult.Success) return fallback.code
        }
        return null
    }

    private fun readSettingsState(): SettingsUiState = SettingsUiState(
        appLanguage = AppLanguage.current(app),
        themeMode = UserSettings.themeMode(app),
        capsuleSkin = UserSettings.capsuleSkin(app),
        resolvedCapsuleSkin = UserSettings.resolvedCapsuleSkin(app),
        dynamicColorEnabled = UserSettings.dynamicColorEnabled(app),
        capsuleDurationMinutes = UserSettings.capsuleDisplayDurationMinutes(app),
        showOtpDirectly = UserSettings.showOtpDirectly(app),
        otpOverlayEnabled = UserSettings.otpOverlayEnabled(app),
        downloadCapsuleEnabled = UserSettings.downloadCapsuleEnabled(app),
        downloadRingMode = UserSettings.downloadRingMode(app),
        maskOtpClipboardPreview = UserSettings.maskOtpClipboardPreview(app),
        showWhitelistContent = UserSettings.showWhitelistContent(app),
        keepAliveEnabled = UserSettings.keepAliveEnabled(app),
    )

    private fun readSyncSummary(): SyncSummaryState {
        val config = SyncConfig(app)
        val connected = config.isConnected
        val live = connected && SyncRealtimeService.connected
        val reconnecting = connected && !live && config.lastError.isNotBlank()
        val summary = when {
            !connected -> app.getString(R.string.sync_summary_disconnected)
            live -> app.getString(R.string.sync_summary_live)
            reconnecting -> app.getString(R.string.sync_summary_reconnecting, config.lastError)
            else -> app.getString(R.string.sync_summary_connecting)
        }
        return SyncSummaryState(
            isConnected = connected,
            isLive = live,
            reconnecting = reconnecting,
            account = config.account,
            server = config.server,
            lastError = config.lastError,
            summaryText = summary,
        )
    }

    companion object {
        const val HISTORY_DISPLAY_LIMIT = 250
        const val HISTORY_MAX_FETCH_LIMIT = 1_000
        const val HISTORY_SEARCH_DEBOUNCE_MS = 250L
        private const val KEY_CURRENT_PAGE = "history.currentPage"
        private const val KEY_HISTORY_PICKER = "history.picker"
        private const val KEY_HISTORY_BUSY = "history.busy"
    }
}
