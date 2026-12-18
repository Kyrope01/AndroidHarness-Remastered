package com.kyrope.ahr.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyrope.ahr.R
import com.kyrope.ahr.accessibility.AccessibilityBridge
import com.kyrope.ahr.accessibility.AccessibilityState
import com.kyrope.ahr.accessibility.AhrAccessibilityService
import com.kyrope.ahr.accessibility.RestrictedSettings
import com.kyrope.ahr.ui.common.Button
import com.kyrope.ahr.ui.common.OutlinedButton
import com.kyrope.ahr.ui.theme.HarnessMono
import kotlinx.coroutines.delay

/**
 * Screen control: the assistant reading and driving the phone.
 *
 * The permission is Android's own accessibility service, so the button opens
 * the place where the user turns it on and can see it again there.
 */
@Composable
internal fun ScreenControlCard() {
    val context = LocalContext.current
    var state by remember { mutableStateOf(AccessibilityBridge.state(context)) }
    // The service is bound and unbound by Android, not by this screen, so the
    // card keeps itself in step with what the system says.
    LaunchedEffect(Unit) {
        while (true) {
            state = AccessibilityBridge.state(context)
            delay(1_500)
        }
    }
    val connected by AhrAccessibilityService.connected.collectAsStateWithLifecycle()
    // Working means the service is really running, not merely marked on. A
    // service Android accepted but never bound is not working, and saying so
    // is the difference between a useful message and a confusing one.
    val on = connected
    val marked = state == AccessibilityState.Connected || state == AccessibilityState.Enabled
    SettingsPanel(Modifier.fillMaxWidth().settingsAnchor(R.string.settings_screen_control_title)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.settings_screen_control_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(if (on) R.string.settings_screen_control_on else R.string.settings_screen_control_off),
                style = MaterialTheme.typography.bodySmall,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stringResource(R.string.settings_screen_control_explanation), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (!RestrictedSettings.openAccessibilitySettings(context)) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }) { Text(stringResource(R.string.settings_screen_control_open_settings)) }
                OutlinedButton(onClick = { state = AccessibilityBridge.state(context) }) {
                    Text(stringResource(R.string.settings_screen_control_check))
                }
            }
            // While the service is not running, say what stops it and take the
            // user straight there. Android refuses the service for an app it
            // did not install until the user allows restricted settings, and
            // that is the step most people cannot find on their own.
            if (!on) {
                val restricted = RestrictedSettings.sideloaded(context)
                Text(
                    stringResource(when {
                        restricted -> R.string.settings_screen_control_restricted
                        marked -> R.string.settings_screen_control_not_running
                        else -> R.string.settings_screen_control_not_on
                    }),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (restricted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (restricted) {
                    Text(
                        stringResource(R.string.settings_screen_control_restricted_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { RestrictedSettings.openAppInfo(context) }) {
                        Text(stringResource(R.string.settings_screen_control_open_app_info))
                    }
                    if (restricted) {
                        OutlinedButton(onClick = { RestrictedSettings.openBlockWarning(context) }) {
                            Text(stringResource(R.string.settings_screen_control_why_blocked))
                        }
                    }
                }
                // The way past the block from a computer, for when the phone will
                // not let the user switch it on by hand.
                val commands = remember { RestrictedSettings.adbCommands(context) }
                Text(
                    stringResource(R.string.settings_screen_control_commands_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    commands,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HarnessMono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("AHR", commands))
                }) { Text(stringResource(R.string.settings_screen_control_copy_commands)) }
            }
        }
    }
}
