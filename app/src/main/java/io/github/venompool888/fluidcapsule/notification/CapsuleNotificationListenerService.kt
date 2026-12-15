package io.github.venompool888.fluidcapsule.notification

import android.app.Notification
import android.content.ComponentName
import android.os.Build
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.core.CapsuleAction
import io.github.venompool888.fluidcapsule.core.CapsuleEvent
import io.github.venompool888.fluidcapsule.core.CapsuleKind
import io.github.venompool888.fluidcapsule.core.CapsulePrivacy
import io.github.venompool888.fluidcapsule.diagnostics.DiagnosticsStore
import io.github.venompool888.fluidcapsule.history.NotificationHistoryStore
import io.github.venompool888.fluidcapsule.integration.DownloadProgressParser
import io.github.venompool888.fluidcapsule.integration.DownloadProgressTracker
import io.github.venompool888.fluidcapsule.integration.KnownNotificationAdapter
import io.github.venompool888.fluidcapsule.integration.KnownNotificationDecision
import io.github.venompool888.fluidcapsule.integration.NotificationStageClassifier
import io.github.venompool888.fluidcapsule.parser.OtpParseResult
import io.github.venompool888.fluidcapsule.parser.OtpParser
import io.github.venompool888.fluidcapsule.parser.OtpPresentationFormatter
import io.github.venompool888.fluidcapsule.parser.VerificationLinkParser
import io.github.venompool888.fluidcapsule.parser.VerificationLinkRequest
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator
import io.github.venompool888.fluidcapsule.publisher.NotificationFactory
import io.github.venompool888.fluidcapsule.publisher.PublisherRouter
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.settings.AppRuleStore
import io.github.venompool888.fluidcapsule.settings.NotificationWhitelist
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import java.util.concurrent.Executors

internal class PendingDismissalQueue(
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val maxSize: Int = DEFAULT_MAX_SIZE,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val entries = LinkedHashMap<String, Long>()

    @Synchronized
    fun enqueue(key: String): Boolean {
        if (!isDismissibleSourceKey(key)) return false
        val now = clock()
        pruneExpiredLocked(now)
        entries.remove(key)
        entries[key] = now + ttlMillis
        while (entries.size > maxSize) {
            val oldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(oldestKey)
        }
        return true
    }

    @Synchronized
    fun consumeIfPending(key: String): Boolean {
        val now = clock()
        pruneExpiredLocked(now)
        val expiresAt = entries.remove(key) ?: return false
        return expiresAt > now
    }

    @Synchronized
    fun drainForActiveKeys(activeKeys: Set<String>): List<String> {
        val now = clock()
        pruneExpiredLocked(now)
        val toCancel = entries.entries
            .filter { (key, expiresAt) -> expiresAt > now && key in activeKeys }
            .map { it.key }
        entries.clear()
        return toCancel
    }

    @Synchronized
    fun size(): Int {
        pruneExpiredLocked(clock())
        return entries.size
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    private fun pruneExpiredLocked(now: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value <= now) {
                iterator.remove()
            }
        }
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 30_000L
        const val DEFAULT_MAX_SIZE = 64

        fun isDismissibleSourceKey(key: String?): Boolean {
            if (key.isNullOrBlank()) return false
            if (key.startsWith("sync:")) return false
            return key.contains('|')
        }
    }
}

class CapsuleNotificationListenerService : NotificationListenerService() {
    private var lastMirroredSourceKey: String? = null
    private var lastSmartReplies: List<String> = emptyList()
    private val tencentMessages = TencentMessageAccumulator()
    private val downloadProgressTracker = DownloadProgressTracker()
    private val historyExecutor = Executors.newSingleThreadExecutor()

    override fun onListenerConnected() {
        super.onListenerConnected()
        connectedInstance = this
        NotificationFactory.ensureChannels(this)
        DiagnosticsStore.markListenerConnected(this, true)
        val recentCutoff = System.currentTimeMillis() -
            UserSettings.capsuleDisplayDurationMillis(this)
        val currentNotifications = runCatching { activeNotifications.orEmpty().toList() }
            .getOrDefault(emptyList())
        drainPendingDismissals(currentNotifications)
        runHistoryTask {
            NotificationHistoryStore.reconcileActiveNotifications(
                applicationContext,
                currentNotifications.mapTo(mutableSetOf()) { it.key },
            )
        }
        currentNotifications
            .asSequence()
            .filter { it.packageName != packageName && (it.isOngoing || it.postTime >= recentCutoff) }
            .sortedBy { it.postTime }
            .forEach { processNotification(it, currentRanking, recordHistory = true) }
    }

    override fun onListenerDisconnected() {
        if (connectedInstance === this) connectedInstance = null
        DiagnosticsStore.markListenerConnected(this, false)
        runCatching {
            requestRebind(ComponentName(this, CapsuleNotificationListenerService::class.java))
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (dismissIfPending(sbn)) return
        processNotification(sbn, currentRanking, recordHistory = true)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        if (dismissIfPending(sbn)) return
        processNotification(sbn, rankingMap, recordHistory = true)
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) {
        runCatching {
            val sourceKey = lastMirroredSourceKey ?: return
            val features = rankingFeatures(rankingMap, sourceKey)
            if (features.smartReplies.isEmpty() || features.smartReplies == lastSmartReplies) return
            activeNotifications.orEmpty().firstOrNull { it.key == sourceKey }
                ?.let { processNotification(it, rankingMap, recordHistory = false) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        handleNotificationRemoved(sbn, reason = null)
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification,
        rankingMap: RankingMap,
        reason: Int,
    ) {
        handleNotificationRemoved(sbn, reason = reason)
    }

    private fun handleNotificationRemoved(sbn: StatusBarNotification, reason: Int?) {
        if (sbn.packageName != packageName) {
            tencentMessages.remove(sbn.key)
            val removedDownload = downloadProgressTracker.onRemoved(sbn.key)
            if (shouldMorphRemovedDownloadToComplete(removedDownload?.lastFraction, reason)) {
                CapsuleCoordinator.finishDownloadSourceEvent(this, sbn.key)
            } else {
                CapsuleCoordinator.removeSourceEvent(this, sbn.key)
            }
            runHistoryTask {
                NotificationHistoryStore.markRemoved(applicationContext, sbn.key)
            }
        }
        if (sbn.key == lastMirroredSourceKey) {
            lastMirroredSourceKey = null
            lastSmartReplies = emptyList()
        }
    }

    override fun onDestroy() {
        if (connectedInstance === this) connectedInstance = null
        historyExecutor.shutdown()
        super.onDestroy()
    }

    private fun processNotification(
        sbn: StatusBarNotification,
        rankingMap: RankingMap,
        recordHistory: Boolean,
    ) {
        if (sbn.packageName == packageName) return

        val normalized = NotificationNormalizer.normalize(sbn)
        val appRule = AppRuleStore.get(this, sbn.packageName)
        val defaultSmsPackage = Telephony.Sms.getDefaultSmsPackage(this)
        val isDefaultSms = defaultSmsPackage != null && sbn.packageName == defaultSmsPackage
        val isWhitelisted = NotificationWhitelist.contains(this, sbn.packageName)
        val shouldRecordHistory = shouldRecordHistoryForNotification(
            recordHistory = recordHistory,
            historyEnabled = UserSettings.notificationHistoryEnabled(this),
            appRuleRecordHistory = appRule.recordHistory,
            isWhitelisted = isWhitelisted,
            isDefaultSms = isDefaultSms,
            recordNonWhitelisted = UserSettings.historyRecordNonWhitelisted(this),
        )
        if (shouldRecordHistory) {
            runHistoryTask {
                NotificationHistoryStore.record(applicationContext, normalized)
                NotificationHistoryStore.purgeExpiredForCurrentPolicy(applicationContext)
            }
        }
        val appLabel = runCatching {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(normalized.packageName, 0),
            ).toString()
        }.getOrDefault(normalized.packageName)
        val locale = activeLocale()

        if (!normalized.isGroupSummary && UserSettings.downloadCapsuleEnabled(this)) {
            val downloadRuleMatch = evaluateDownloadAppRule(appRule, normalized, locale)
            if (!downloadRuleMatch.matches) {
                downloadProgressTracker.onRemoved(normalized.notificationKey)
                if (DownloadProgressParser.parse(normalized, wasTracked = false) != null) {
                    DiagnosticsStore.markParse(this, "SKIPPED_DOWNLOAD_APP_RULE")
                    recordDecision(
                        shouldRecordHistory,
                        normalized.notificationKey,
                        "FILTERED",
                        downloadRuleMatch.detail,
                    )
                    return
                }
            } else {
                val downloadEvent = downloadProgressTracker.process(
                    context = this,
                    notification = normalized,
                    appLabel = appLabel,
                )
                if (downloadEvent != null) {
                    DiagnosticsStore.markNotificationAndParse(
                        this,
                        normalized.packageName,
                        "DOWNLOAD_PROGRESS_${normalized.packageName}",
                    )
                    PublisherRouter.publish(
                        this,
                        if (appRule.priority != 0) {
                            downloadEvent.copy(priorityAdjustment = appRule.priority)
                        } else {
                            downloadEvent
                        },
                    )
                    recordDecision(
                        shouldRecordHistory,
                        normalized.notificationKey,
                        "PUBLISHED",
                        getString(R.string.listener_detail_download),
                    )
                    return
                }
            }
        }

        if (!isDefaultSms && !isWhitelisted) {
            // Avoid persisting non-whitelisted package names into diagnostics preferences.
            DiagnosticsStore.markParse(this, "SKIPPED_NOT_WHITELISTED")
            recordDecision(
                shouldRecordHistory,
                normalized.notificationKey,
                "SKIPPED",
                getString(R.string.listener_detail_not_whitelisted),
            )
            return
        }

        if (normalized.isGroupSummary || normalized.combinedText.isBlank()) {
            DiagnosticsStore.markNotificationAndParse(
                this,
                normalized.packageName,
                "SKIPPED_EMPTY_OR_GROUP_SUMMARY",
            )
            recordDecision(
                shouldRecordHistory,
                normalized.notificationKey,
                "SKIPPED",
                getString(R.string.listener_detail_empty),
            )
            return
        }
        val ruleMatch = appRule.matches(normalized.combinedText, locale)
        if (!ruleMatch.matches) {
            DiagnosticsStore.markNotificationAndParse(this, normalized.packageName, "SKIPPED_APP_RULE")
            recordDecision(shouldRecordHistory, normalized.notificationKey, "FILTERED", ruleMatch.detail)
            return
        }
        // Parse the current message (and title when needed for email subjects or split title/body
        // OTPs), while still excluding stale historic MessagingStyle entries from combinedText.
        val rules = RuleRuntime.current(this)
        val otpResult = parseOtpForNotification(normalized.title, normalized.primaryText, rules)
        val verificationRequest = parseVerificationForNotification(
            normalized.title,
            normalized.primaryText,
            rules,
        )
        when (val result = otpResult) {
            is OtpParseResult.Success -> {
                DiagnosticsStore.markNotificationAndParse(
                    this,
                    normalized.packageName,
                    "OTP_SUCCESS_${result.confidence}",
                )
                val now = System.currentTimeMillis()
                val ttlMinutes = appRule.ttlMinutes.takeIf { it > 0 }
                    ?: result.validForMinutes?.coerceIn(1, 30)
                    ?: 5
                val showDirectly = UserSettings.showOtpDirectly(this)
                val presentation = OtpPresentationFormatter.format(appLabel, normalized.title, locale)
                PublisherRouter.publish(
                    this,
                    CapsuleEvent(
                        sourcePackage = normalized.packageName,
                        sourceLabel = presentation.sourceLabel,
                        sourceSmallIcon = normalized.smallIcon,
                        sourceLargeIcon = normalized.preferredLargeIcon,
                        eventId = normalized.notificationKey,
                        kind = CapsuleKind.OTP,
                        title = presentation.title,
                        shortText = result.code,
                        body = if (result.validForMinutes != null) {
                            getString(R.string.listener_otp_valid_fmt, result.validForMinutes)
                        } else {
                            getString(R.string.listener_otp_tap_copy)
                        },
                        action = CapsuleAction.CopySensitiveText(result.code),
                        privacy = if (showDirectly) CapsulePrivacy.SHOW_FULL else CapsulePrivacy.HIDE_SENSITIVE,
                        createdAtMillis = now,
                        expiresAtMillis = now + ttlMinutes * 60_000L,
                        dedupeKey = "${normalized.packageName}:${result.code}",
                        priorityAdjustment = appRule.priority,
                        verificationUrl = verificationRequest?.url,
                        accentColor = normalized.accentColor,
                        sourcePostedAtMillis = normalized.postedAtMillis,
                    ),
                )
                recordDecision(
                    shouldRecordHistory,
                    normalized.notificationKey,
                    "PUBLISHED",
                    getString(R.string.listener_detail_otp_published),
                )
                return
            }
            is OtpParseResult.Ambiguous -> {
                DiagnosticsStore.markNotificationAndParse(
                    this,
                    normalized.packageName,
                    "OTP_AMBIGUOUS_${result.candidateCount}",
                )
            }
            OtpParseResult.None -> DiagnosticsStore.markNotificationAndParse(
                this,
                normalized.packageName,
                "NO_OTP",
            )
        }

        val suppressedPromoStage = verificationRequest != null &&
            verificationRequest.url == null &&
            NotificationStageClassifier.classify(
                normalized.packageName,
                normalized.combinedText,
                locale,
            )?.suppress == true
        if (verificationRequest != null && !suppressedPromoStage) {
            val action = verificationRequest.url?.let(CapsuleAction::OpenVerificationLink)
                ?: normalized.contentIntent?.let(CapsuleAction::OpenOriginal)
            if (action != null) {
                val now = System.currentTimeMillis()
                PublisherRouter.publish(
                    this,
                    CapsuleEvent(
                        sourcePackage = normalized.packageName,
                        sourceLabel = appLabel,
                        sourceSmallIcon = normalized.smallIcon,
                        sourceLargeIcon = normalized.preferredLargeIcon,
                        eventId = normalized.notificationKey,
                        kind = CapsuleKind.VERIFICATION,
                        title = getString(R.string.listener_verify_title_fmt, appLabel),
                        shortText = getString(R.string.listener_verify_short),
                        body = getString(
                            if (verificationRequest.url != null) {
                                R.string.listener_verify_body_link
                            } else {
                                R.string.listener_verify_body_msg
                            },
                        ),
                        action = action,
                        privacy = CapsulePrivacy.HIDE_SENSITIVE,
                        createdAtMillis = now,
                        expiresAtMillis = now + AppRuleStore.effectiveTtlMinutes(this, normalized.packageName) * 60_000L,
                        dedupeKey = normalized.notificationKey,
                        priorityAdjustment = appRule.priority,
                        accentColor = normalized.accentColor,
                        sourcePostedAtMillis = normalized.postedAtMillis,
                    ),
                )
                recordDecision(
                    shouldRecordHistory,
                    normalized.notificationKey,
                    "PUBLISHED",
                    getString(
                        if (verificationRequest.url != null) {
                            R.string.listener_detail_link_published
                        } else {
                            R.string.listener_detail_verify_published
                        },
                    ),
                )
                return
            }
        }

        if (!isWhitelisted) {
            recordDecision(
                shouldRecordHistory,
                normalized.notificationKey,
                "SKIPPED",
                getString(
                    if (otpResult is OtpParseResult.Ambiguous) {
                        R.string.listener_detail_sms_ambiguous
                    } else {
                        R.string.listener_detail_sms_no_otp
                    },
                ),
            )
            return
        }
        if (NotificationWhitelist.isOtpOnly(this, normalized.packageName)) {
            DiagnosticsStore.markParse(this, "SKIPPED_OTP_ONLY_NON_OTP")
            recordDecision(
                shouldRecordHistory,
                normalized.notificationKey,
                "FILTERED",
                getString(R.string.listener_detail_otp_only_filtered),
            )
            return
        }

        val now = System.currentTimeMillis()
        val showContent = AppRuleStore.showContent(this, normalized.packageName)
        when (val decision = KnownNotificationAdapter.adapt(this, normalized, showContent, now)) {
            is KnownNotificationDecision.Publish -> {
                DiagnosticsStore.markParse(this, "KNOWN_APP_${normalized.packageName}")
                PublisherRouter.publish(
                    this,
                    KnownNotificationAdapter.applyAppRule(decision.event, appRule, now),
                )
                recordDecision(
                    shouldRecordHistory,
                    normalized.notificationKey,
                    "PUBLISHED",
                    getString(R.string.listener_detail_known_published),
                )
                return
            }
            KnownNotificationDecision.Suppress -> {
                DiagnosticsStore.markParse(this, "KNOWN_APP_SUPPRESSED_${normalized.packageName}")
                recordDecision(
                    shouldRecordHistory,
                    normalized.notificationKey,
                    "FILTERED",
                    getString(R.string.listener_detail_known_suppressed),
                )
                return
            }
            null -> Unit
        }

        val tencentPresentation = tencentMessages.update(
            packageName = normalized.packageName,
            notificationKey = normalized.notificationKey,
            title = normalized.title,
            primaryText = normalized.primaryText,
            nowMillis = now,
        )
        val displayTitle = (tencentPresentation?.conversationTitle ?: normalized.title)
            .takeIf { it.isNotBlank() && !it.equals(appLabel, ignoreCase = true) }
            ?: appLabel
        val formattedDisplay = MessageDisplayFormatter.formatDisplay(
            messageTexts = tencentPresentation?.messages ?: normalized.messageTexts,
            primaryText = normalized.primaryText,
            combinedText = normalized.combinedText,
            appLabel = appLabel,
            displayTitle = displayTitle,
            maxChars = appRule.maxBodyChars,
            locale = locale,
        )
        val rankingFeatures = rankingFeatures(rankingMap, normalized.notificationKey)
        val sourceActions = (normalized.actions + rankingFeatures.smartActions)
            .distinctBy { "${it.semanticAction}:${it.title}" }
        lastMirroredSourceKey = normalized.notificationKey
        lastSmartReplies = rankingFeatures.smartReplies
        DiagnosticsStore.markParse(this, "WHITELIST_NOTIFICATION")
        PublisherRouter.publish(
            this,
            CapsuleEvent(
                sourcePackage = normalized.packageName,
                sourceLabel = appLabel,
                sourceSmallIcon = normalized.smallIcon,
                sourceLargeIcon = normalized.preferredLargeIcon,
                sourceActions = sourceActions,
                smartReplies = rankingFeatures.smartReplies,
                eventId = normalized.notificationKey,
                kind = CapsuleKind.NOTIFICATION,
                title = displayTitle,
                shortText = MessageDisplayFormatter.compactChipText(displayTitle),
                body = formattedDisplay.body,
                action = normalized.contentIntent
                    ?.let(CapsuleAction::OpenOriginal)
                    ?: CapsuleAction.None,
                privacy = if (showContent) CapsulePrivacy.SHOW_FULL else CapsulePrivacy.HIDE_SENSITIVE,
                createdAtMillis = now,
                expiresAtMillis = now + AppRuleStore.effectiveTtlMinutes(this, normalized.packageName) * 60_000L,
                dedupeKey = normalized.notificationKey,
                priorityAdjustment = appRule.priority,
                accentColor = normalized.accentColor,
                expandedBody = formattedDisplay.expandedBody,
                sourcePostedAtMillis = normalized.postedAtMillis,
            ),
        )
        recordDecision(
            shouldRecordHistory,
            normalized.notificationKey,
            "PUBLISHED",
            getString(R.string.listener_detail_whitelist_published),
        )
    }

    private fun dismissIfPending(sbn: StatusBarNotification): Boolean {
        if (!pendingDismissals.consumeIfPending(sbn.key)) return false
        runCatching { cancelNotification(sbn.key) }
        return true
    }

    private fun drainPendingDismissals(currentNotifications: List<StatusBarNotification>) {
        val activeKeys = currentNotifications.mapTo(mutableSetOf()) { it.key }
        pendingDismissals.drainForActiveKeys(activeKeys).forEach { key ->
            runCatching { cancelNotification(key) }
        }
    }

    private fun dismissSourceNotificationNow(notificationKey: String): Boolean {
        val isActive = runCatching {
            activeNotifications.orEmpty().any { it.key == notificationKey }
        }.getOrDefault(false)
        if (!isActive) return false
        return runCatching {
            cancelNotification(notificationKey)
            true
        }.getOrDefault(false)
    }

    private fun recordDecision(enabled: Boolean, key: String, decision: String, detail: String) {
        if (!enabled) return
        runHistoryTask {
            NotificationHistoryStore.updateDecision(applicationContext, key, decision, detail)
        }
    }

    private fun runHistoryTask(block: () -> Unit) {
        if (historyExecutor.isShutdown) return
        runCatching { historyExecutor.execute(block) }
    }

    private fun rankingFeatures(rankingMap: RankingMap, key: String): RankingFeatures {
        if (Build.VERSION.SDK_INT < 29) return RankingFeatures()
        val ranking = Ranking()
        if (!rankingMap.getRanking(key, ranking)) return RankingFeatures()
        return RankingFeatures(
            smartReplies = ranking.smartReplies
                .map { it.toString().trim() }
                .filter(String::isNotEmpty)
                .distinct()
                .take(3),
            smartActions = ranking.smartActions,
        )
    }

    private data class RankingFeatures(
        val smartReplies: List<String> = emptyList(),
        val smartActions: List<Notification.Action> = emptyList(),
    )

    companion object {
        @Volatile
        private var connectedInstance: CapsuleNotificationListenerService? = null
        private val pendingDismissals = PendingDismissalQueue()

        fun requestSourceNotificationDismissal(
            context: android.content.Context,
            notificationKey: String?,
        ): Boolean = dispatchSourceNotificationDismissal(
            notificationKey = notificationKey,
            connectedDismissNow = connectedInstance?.let { instance ->
                { key -> instance.dismissSourceNotificationNow(key) }
            },
            pendingQueue = pendingDismissals,
            requestRebind = {
                runCatching {
                    requestRebind(ComponentName(context, CapsuleNotificationListenerService::class.java))
                }
            },
        )

        internal fun dispatchSourceNotificationDismissal(
            notificationKey: String?,
            connectedDismissNow: ((String) -> Boolean)?,
            pendingQueue: PendingDismissalQueue,
            requestRebind: () -> Unit,
        ): Boolean {
            val key = notificationKey?.takeIf(PendingDismissalQueue::isDismissibleSourceKey)
                ?: return false
            // When the listener is connected, an absent key means the source notification is
            // already gone. Never enqueue it into pendingDismissals or trigger requestRebind(),
            // or a future notification reusing the same key would be silently killed.
            if (connectedDismissNow != null) {
                return connectedDismissNow(key)
            }
            if (!pendingQueue.enqueue(key)) return false
            requestRebind()
            return true
        }

        internal fun shouldRecordHistoryForNotification(
            recordHistory: Boolean,
            historyEnabled: Boolean,
            appRuleRecordHistory: Boolean,
            isWhitelisted: Boolean,
            isDefaultSms: Boolean,
            recordNonWhitelisted: Boolean,
        ): Boolean {
            if (!recordHistory || !historyEnabled || !appRuleRecordHistory) return false
            return isWhitelisted || isDefaultSms || recordNonWhitelisted
        }

        internal fun evaluateDownloadAppRule(
            appRule: io.github.venompool888.fluidcapsule.settings.AppRule,
            notification: NormalizedNotification,
            locale: java.util.Locale = java.util.Locale.ENGLISH,
        ): io.github.venompool888.fluidcapsule.settings.RuleMatchResult {
            val downloadRuleText = listOf(
                notification.combinedText,
                notification.subText,
                notification.infoText,
            ).filter(String::isNotBlank).joinToString("\n")
            return appRule.matches(downloadRuleText, locale)
        }

        internal fun shouldMorphRemovedDownloadToComplete(
            lastFraction: Float?,
            removalReason: Int?,
        ): Boolean = lastFraction != null &&
            lastFraction >= 0.90f &&
            (removalReason == REASON_APP_CANCEL || removalReason == REASON_APP_CANCEL_ALL)

        internal fun parseOtpForNotification(
            title: String,
            primaryText: String,
            rules: RulePack = RulePack.EMPTY,
        ): OtpParseResult {
            val primaryResult = OtpParser.parse(primaryText, rules)
            if (primaryResult != OtpParseResult.None) return primaryResult
            val titleAndPrimary = NotificationNormalizer.buildParseText(title, primaryText)
            if (titleAndPrimary == primaryText.trim()) return primaryResult
            return OtpParser.parse(titleAndPrimary, rules)
        }

        internal fun parseVerificationForNotification(
            title: String,
            primaryText: String,
            rules: RulePack = RulePack.EMPTY,
        ): VerificationLinkRequest? {
            val primaryResult = VerificationLinkParser.parse(primaryText, rules)
            if (primaryResult?.url != null) return primaryResult
            val titleAndPrimary = NotificationNormalizer.buildParseText(title, primaryText)
            if (titleAndPrimary == primaryText.trim()) return primaryResult
            return VerificationLinkParser.parse(titleAndPrimary, rules) ?: primaryResult
        }
    }
}
