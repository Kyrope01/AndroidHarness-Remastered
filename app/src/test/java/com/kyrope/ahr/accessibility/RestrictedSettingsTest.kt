package com.kyrope.ahr.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestrictedSettingsTest {
    @Test fun theAdbCommandsNameTheServiceThisAppActuallyHas() {
        // The commands must match the package the build installs, so the debug
        // build and the release build each get their own.
        val commands = RestrictedSettings.adbCommandsFor("com.kyrope.ahr.debug")
        assertTrue(commands.contains("enabled_accessibility_services"))
        assertTrue(commands.contains("com.kyrope.ahr.debug/com.kyrope.ahr.accessibility.AhrAccessibilityService"))
        assertTrue(commands.contains("accessibility_enabled 1"))
    }

    @Test fun theStoreAppsAreNotTreatedAsRestricted() {
        // A store's apps may turn on the service straight away.
        assertTrue(RestrictedSettings.isTrustedInstaller("com.android.vending"))
        assertTrue(RestrictedSettings.isTrustedInstaller("com.google.android.feedback"))
        // Anything else, and an installer that does not say who it is, is restricted.
        assertTrue(!RestrictedSettings.isTrustedInstaller("com.example.sideloader"))
        assertTrue(!RestrictedSettings.isTrustedInstaller(null))
    }
}
