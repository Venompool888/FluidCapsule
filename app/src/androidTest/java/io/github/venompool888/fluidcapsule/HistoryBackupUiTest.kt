package io.github.venompool888.fluidcapsule

import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.venompool888.fluidcapsule.history.HistoryTransferAction
import io.github.venompool888.fluidcapsule.history.HistoryTransferState
import io.github.venompool888.fluidcapsule.history.NotificationHistoryBackupCodec
import io.github.venompool888.fluidcapsule.history.NotificationHistoryBackupEntry
import io.github.venompool888.fluidcapsule.history.NotificationHistoryStore
import io.github.venompool888.fluidcapsule.history.NotificationHistoryTransfer
import io.github.venompool888.fluidcapsule.rules.RuleSubscriptionPrefs
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionPolicy
import io.github.venompool888.fluidcapsule.settings.HistoryRetentionUnit
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.settings.activeLocale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.StringWriter
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

@RunWith(AndroidJUnit4::class)
class HistoryBackupUiTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val source = "test.only.backup.ui.${UUID.randomUUID()}"
    private val oldPolicy = UserSettings.notificationHistoryRetentionPolicy(context)
    private val oldSubscription = RuleSubscriptionPrefs(context).subscriptionEnabled
    private val uris = mutableListOf<Uri>()

    @Before
    fun setup() {
        RuleSubscriptionPrefs(context).subscriptionEnabled = false
        UserSettings.setNotificationHistoryRetentionPolicy(context, HistoryRetentionPolicy.DEFAULT)
    }

    @After
    fun cleanup() {
        NotificationHistoryStore.deletePackage(context, source)
        UserSettings.setNotificationHistoryRetentionPolicy(context, oldPolicy)
        RuleSubscriptionPrefs(context).subscriptionEnabled = oldSubscription
        uris.forEach { context.contentResolver.delete(it, null, null) }
    }

    private fun archive(expired: Boolean): Uri {
        val entry = NotificationHistoryBackupEntry(
            UUID.randomUUID().toString(),
            UUID.randomUUID().toString().replace("-", "").repeat(2),
            source,
            "合成应用",
            "TEST ONLY",
            "TEST ONLY 正文",
            "TEST ONLY 完整正文",
            100L,
            if (expired) 0L else System.currentTimeMillis(),
            "SKIPPED",
            "合成原因",
        )
        val output = StringWriter()
        NotificationHistoryBackupCodec.write(output, "test", 300L, sequenceOf(entry))
        val uri = Uri.parse("content://io.github.venompool888.fluidcapsule.test.backup/backup-test-${UUID.randomUUID()}.json")
        uris += uri
        context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(output.toString()) }
        return uri
    }

    private fun controller(activity: MainActivity): NotificationHistoryTransfer = activity.historyTransfer

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun openHistoryTab() {
        composeRule.onNodeWithText(str(R.string.tab_history)).performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("history_manage_button").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun startImport(scenario: ActivityScenario<MainActivity>, uri: Uri) {
        openHistoryTab()
        scenario.onActivity { activity ->
            controller(activity).apply {
                assertTrue(beginPicking(HistoryTransferAction.IMPORT))
                acceptDocument(uri)
            }
        }
    }

    private fun awaitNodeText(text: String) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun await(scenario: ActivityScenario<MainActivity>, predicate: (MainActivity) -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            var ready = false
            scenario.onActivity { ready = predicate(it) }
            if (ready) return
            Thread.sleep(30)
        }
        fail("Timed out waiting for history UI")
    }

    @Test
    fun buttonsLaunchJsonDocumentPickersAndCancellationLeavesHistoryUntouched() {
        val intents = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action in listOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT)) {
                    intents += Intent(intent)
                    return Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
        val before = NotificationHistoryStore.count(context)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openHistoryTab()
                composeRule.onNodeWithTag("history_manage_button").performClick()
                awaitNodeText(str(R.string.history_export_btn))
                composeRule.onNodeWithText(str(R.string.history_import_btn)).performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithText(str(R.string.history_export_btn)).performScrollTo().performClick()
                await(scenario) { controller(it).state == HistoryTransferState.Idle }
                composeRule.onNodeWithText(str(R.string.history_import_btn)).performScrollTo().performClick()
                await(scenario) { controller(it).state == HistoryTransferState.Idle }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
        assertEquals(listOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT), intents.map { it.action })
        assertTrue(intents.all { it.type == "application/json" && Intent.CATEGORY_OPENABLE in it.categories })
        assertTrue(intents[0].getStringExtra(Intent.EXTRA_TITLE)!!.matches(Regex("FluidCapsule-history-[0-9]{8}-[0-9]{6}\\.json")))
        assertEquals(before, NotificationHistoryStore.count(context))
    }

    @Test
    fun expiredImportDialogSurvivesRecreationAndCancelDoesNotChangePolicy() {
        val uri = archive(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var previous: NotificationHistoryTransfer? = null
            startImport(scenario, uri)
            scenario.onActivity { previous = controller(it) }
            await(scenario) { controller(it).state is HistoryTransferState.Preview }
            awaitNodeText(str(R.string.history_transfer_import_within_policy))
            scenario.recreate()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertSame(previous, controller(activity))
            }
            composeRule.onNodeWithTag("history_list").assertIsDisplayed()
            composeRule.onNodeWithText(str(R.string.history_transfer_import_within_policy)).assertIsDisplayed()
            composeRule.onNodeWithText(str(R.string.history_transfer_import_all_forever)).assertIsDisplayed()
            composeRule.onNodeWithText(str(R.string.common_cancel)).performClick()
            await(scenario) { controller(it).state == HistoryTransferState.Idle }
            assertTrue(NotificationHistoryStore.forPackage(context, source).isEmpty())
            assertEquals(HistoryRetentionPolicy.DEFAULT, UserSettings.notificationHistoryRetentionPolicy(context))
        }
    }

    @Test
    fun expiryChoicesProduceCorrectResultAndRefreshRetentionLabel() {
        val uri = archive(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            startImport(scenario, uri)
            await(scenario) { controller(it).state is HistoryTransferState.Preview }
            awaitNodeText(str(R.string.history_transfer_import_within_policy))
            composeRule.onNodeWithText(str(R.string.history_transfer_import_within_policy)).performClick()
            await(scenario) { controller(it).state is HistoryTransferState.Finished }
            assertTrue(NotificationHistoryStore.forPackage(context, source).isEmpty())
            awaitNodeText(str(R.string.common_confirm))
            composeRule.onNodeWithText(str(R.string.common_confirm)).performClick()
            await(scenario) { controller(it).state == HistoryTransferState.Idle }

            startImport(scenario, uri)
            await(scenario) { controller(it).state is HistoryTransferState.Preview }
            awaitNodeText(str(R.string.history_transfer_import_all_forever))
            composeRule.onNodeWithText(str(R.string.history_transfer_import_all_forever)).performClick()
            await(scenario) { controller(it).state is HistoryTransferState.Finished }
            assertEquals(1, NotificationHistoryStore.forPackage(context, source).size)
            assertEquals(HistoryRetentionUnit.FOREVER, UserSettings.notificationHistoryRetentionPolicy(context).unit)
            awaitNodeText(str(R.string.common_confirm))
            composeRule.onNodeWithText(str(R.string.common_confirm)).performClick()
            await(scenario) { controller(it).state == HistoryTransferState.Idle }

            composeRule.onNodeWithTag("history_manage_button").performClick()
            awaitNodeText(str(R.string.history_retention_title))
            val foreverLabel = HistoryRetentionPolicy(0, HistoryRetentionUnit.FOREVER)
                .localizedLabel(context.activeLocale())
            composeRule.onNode(hasText(foreverLabel) and isSelected()).assertIsDisplayed()
        }
    }

    @Test
    fun currentRecordsHaveSimpleImportConfirmationAndResultSurvivesRecreation() {
        val uri = archive(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            startImport(scenario, uri)
            await(scenario) { controller(it).state is HistoryTransferState.Preview }
            awaitNodeText(str(R.string.history_transfer_import_action))
            composeRule.onNodeWithText(str(R.string.history_transfer_import_action)).assertIsDisplayed()
            composeRule.onNodeWithText(str(R.string.history_transfer_import_all_forever)).assertDoesNotExist()
            composeRule.onNodeWithText(str(R.string.history_transfer_import_action)).performClick()
            await(scenario) { controller(it).state is HistoryTransferState.Finished }
            scenario.recreate()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertTrue((controller(activity).state as HistoryTransferState.Finished).success)
            }
            awaitNodeText(str(R.string.common_confirm))
            composeRule.onNodeWithText(str(R.string.common_confirm)).assertIsDisplayed().performClick()
            await(scenario) { controller(it).state == HistoryTransferState.Idle }
        }
    }

    @Test
    fun pendingImportDefersConflictingUiActionsWithoutBlockingMainThread() {
        val uri = archive(false)
        val acquired = CountDownLatch(1)
        val release = CountDownLatch(1)
        val lock = NotificationHistoryStore::class.java
            .getDeclaredField("retentionLock")
            .apply { isAccessible = true }
            .get(null) as ReentrantLock
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            startImport(scenario, uri)
            await(scenario) { controller(it).state is HistoryTransferState.Preview }
            awaitNodeText(str(R.string.history_transfer_import_action))
            val holder = Thread {
                lock.lock()
                try {
                    acquired.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                } finally {
                    lock.unlock()
                }
            }
            holder.start()
            assertTrue(acquired.await(5, TimeUnit.SECONDS))
            try {
                composeRule.onNodeWithText(str(R.string.history_transfer_import_action)).performClick()
                await(scenario) { controller(it).state is HistoryTransferState.Working }
                composeRule.onNodeWithTag("history_manage_button").performClick()
                awaitNodeText(str(R.string.history_clear_all_btn))
                val sevenDaysLabel = HistoryRetentionPolicy(7, HistoryRetentionUnit.DAYS)
                    .localizedLabel(context.activeLocale())
                composeRule.onNodeWithText(sevenDaysLabel).performScrollTo().assertIsNotEnabled()
                composeRule.onNodeWithText(str(R.string.history_export_btn)).performScrollTo().assertIsNotEnabled()
                composeRule.onNodeWithText(str(R.string.history_import_btn)).performScrollTo().assertIsNotEnabled()
                composeRule.onNodeWithText(str(R.string.history_clear_all_btn)).performScrollTo().assertIsNotEnabled()
                composeRule.onNodeWithText(str(R.string.history_clear_all_title)).assertDoesNotExist()
            } finally {
                release.countDown()
                holder.join(5000)
            }
            await(scenario) { controller(it).state is HistoryTransferState.Finished }
        }
    }
}
