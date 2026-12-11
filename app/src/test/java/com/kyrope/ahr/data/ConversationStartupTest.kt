package com.kyrope.ahr.data

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ConversationStartupTest {
    @Test fun resumeDefaultsToResumingTheLastSession() {
        val settings = AppSettings()
        assertTrue(settings.resumeLastChat)
        assertEquals("previous", ConversationStartup.resolve(settings, "previous").sessionId)
    }

    @Test fun turningResumeOffStartsFresh() {
        val settings = AppSettings(resumeLastChat = false, lastActiveSessionId = "previous")
        assertNull(ConversationStartup.resolve(settings, "previous").sessionId)
    }

    @Test fun noPreviousSessionStartsFresh() {
        assertNull(ConversationStartup.resolve(AppSettings(), null).sessionId)
    }

    @Test fun missingOrArchivedLastSessionStartsFresh() {
        // The caller filters the remembered id against the session table and archive list.
        assertNull(ConversationStartup.resolve(AppSettings(lastActiveSessionId = null), null).sessionId)
    }

    @Test fun settingsRoundTripKeepsResumeFlag() {
        val settings = AppSettings(resumeLastChat = false)
        assertEquals(settings, Json.decodeFromString<AppSettings>(Json.encodeToString(AppSettings.serializer(), settings)))
    }

    @Test fun legacyBackupsCarryTheResumeToggle() {
        val json = Json { encodeDefaults = true }
        val old = """{"version":1,"settings":{"resumeLastChat":false}}"""
        assertFalse(json.decodeFromString(SettingsBackupFile.serializer(), old).settings.resumeLastChat)
    }
}
