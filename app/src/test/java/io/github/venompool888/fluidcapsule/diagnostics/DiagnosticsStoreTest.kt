package io.github.venompool888.fluidcapsule.diagnostics

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class DiagnosticsStoreTest {
    private class RecordingPrefs {
        val values = linkedMapOf<String, Any?>()
        var editCount = 0
        var applyCount = 0

        val proxy: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "edit" -> {
                    editCount++
                    createEditor()
                }
                "getString" -> values[args[0] as String] as? String ?: args[1]
                "getLong" -> values[args[0] as String] as? Long ?: args[1]
                "getBoolean" -> values[args[0] as String] as? Boolean ?: args[1]
                else -> null
            }
        } as SharedPreferences

        private fun createEditor(): SharedPreferences.Editor {
            val staged = linkedMapOf<String, Any?>()
            lateinit var editorProxy: SharedPreferences.Editor
            editorProxy = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString", "putLong", "putBoolean" -> {
                        staged[args[0] as String] = args[1]
                        editorProxy
                    }
                    "apply" -> {
                        applyCount++
                        values.putAll(staged)
                        null
                    }
                    "commit" -> {
                        applyCount++
                        values.putAll(staged)
                        true
                    }
                    else -> editorProxy
                }
            } as SharedPreferences.Editor
            return editorProxy
        }
    }

    @Test
    fun eachDiagnosticsWriteBatchesAllFieldsIntoSingleEditAndApply() {
        val recording = RecordingPrefs()

        DiagnosticsStore.writeListenerConnected(recording.proxy, true, 100L)
        assertEquals(1, recording.editCount)
        assertEquals(1, recording.applyCount)
        assertEquals(true, recording.values["listener_connected"])
        assertEquals(100L, recording.values["listener_changed_at"])

        DiagnosticsStore.writeNotificationAndParse(recording.proxy, "com.example.chat", "OTP_SUCCESS_95", 200L)
        assertEquals(2, recording.editCount)
        assertEquals(2, recording.applyCount)
        assertEquals("com.example.chat", recording.values["last_notification_package"])
        assertEquals(200L, recording.values["last_notification_at"])
        assertEquals("OTP_SUCCESS_95", recording.values["last_parse_outcome"])
        assertEquals(200L, recording.values["last_parse_at"])

        DiagnosticsStore.writePublish(recording.proxy, "AOSP_LIVE_UPDATE", "posted", 300L)
        assertEquals(3, recording.editCount)
        assertEquals(3, recording.applyCount)
        assertEquals("AOSP_LIVE_UPDATE", recording.values["last_publisher"])
        assertEquals("posted", recording.values["last_publish_detail"])
        assertEquals(300L, recording.values["last_publish_at"])

        DiagnosticsStore.writeParse(recording.proxy, "SKIPPED_NOT_WHITELISTED", 400L)
        assertEquals(4, recording.editCount)
        assertEquals(4, recording.applyCount)
        // Non-whitelisted skip leaves last_notification_package untouched.
        assertEquals("com.example.chat", recording.values["last_notification_package"])
        assertEquals("SKIPPED_NOT_WHITELISTED", recording.values["last_parse_outcome"])
    }
}
