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
import com.kyrope.ahr.ui.common.Button
import com.kyrope.ahr.ui.common.OutlinedButton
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
    val on = connected || state == AccessibilityState.Connected || state == AccessibilityState.Enabled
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
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                }) { Text(stringResource(R.string.settings_screen_control_open_settings)) }
                OutlinedButton(onClick = { state = AccessibilityBridge.state(context) }) {
                    Text(stringResource(R.string.settings_screen_control_check))
                }
            }
        }
    }
}
