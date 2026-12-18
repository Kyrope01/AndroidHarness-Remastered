package com.kyrope.ahr.accessibility

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * The block Android puts in front of screen control for apps it did not install.
 *
 * An app that came from outside the Play Store cannot turn on an accessibility
 * service until the user allows it in "Allow restricted settings". The app
 * cannot grant that to itself, but it can take the user straight to the place
 * where the switch is, and it can spell out the path.
 */
object RestrictedSettings {
    /** The package names of the stores whose apps are not restricted. */
    private val trustedInstallers = setOf(
        "com.android.vending",
        "com.google.android.feedback",
        "com.amazon.venezia",
        "com.sec.android.app.samsungapps",
        "com.huawei.appmarket",
        "com.xiaomi.mipicks",
        "com.oppo.market",
        "com.oneplus.market",
    )

    /** True when this app was installed from somewhere other than a store. */
    fun sideloaded(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val source = runCatching {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        }.getOrNull()
        return !isTrustedInstaller(source)
    }

    /**
     * Whether an installer is one of the stores whose apps are not restricted.
     *
     * A null source means a package installer that does not say who it is,
     * which is the same as an unknown source for this purpose.
     */
    fun isTrustedInstaller(source: String?): Boolean =
        source != null && source in trustedInstallers

    /** The accessibility service's full component name, as Android knows it. */
    fun serviceComponent(context: Context): String =
        ComponentName(context, AhrAccessibilityService::class.java).flattenToString()

    /** The full component in the short form Android's settings use. */
    fun serviceComponentShort(context: Context): String =
        "${context.packageName}/${AhrAccessibilityService::class.java.name}"

    /**
     * The commands that turn the service on from a computer.
     *
     * This is the way past Android's block when the phone will not let the user
     * switch the service on by hand.
     */
    fun adbCommands(context: Context): String = adbCommandsFor(context.packageName)

    /** The same commands, for a package name given directly. */
    fun adbCommandsFor(packageName: String): String = buildString {
        appendLine("adb shell settings put secure enabled_accessibility_services $packageName/${AhrAccessibilityService::class.java.name}")
        appendLine("adb shell settings put secure accessibility_enabled 1")
    }

    /** Opens the phone's app information page, where the switch lives. */
    fun openAppInfo(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Opens the list of accessibility services. */
    fun openAccessibilitySettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * Opens Android's own warning about the block.
     *
     * Android shows this same dialog when it refuses to turn a service on for a
     * restricted app; asking for it directly saves the user from finding it.
     */
    fun openBlockWarning(context: Context): Boolean {
        val intent = Intent("android.settings.SHOW_RESTRICTED_SETTING_DIALOG")
            .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
            .putExtra(Intent.EXTRA_UID, Process.myUid())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
