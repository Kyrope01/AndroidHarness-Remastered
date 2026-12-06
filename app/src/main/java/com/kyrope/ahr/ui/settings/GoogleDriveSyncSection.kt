package com.kyrope.ahr.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyrope.ahr.AppContainer
import com.kyrope.ahr.R
import com.kyrope.ahr.drive.DriveAuth
import com.kyrope.ahr.drive.DrivePhase
import com.kyrope.ahr.ui.common.Button
import com.kyrope.ahr.ui.common.OutlinedButton
import com.kyrope.ahr.ui.common.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Settings → Google Drive & Sync: sign the phone into a Google account that owns
 * the AndroidHarness folder, then let chats flow between this phone and that
 * folder. Linking only grants this app access to what it itself creates.
 */
@Composable
internal fun GoogleDriveSyncSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authState by container.drive.auth.state.collectAsStateWithLifecycle()
    val syncStatus by container.drive.status.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = com.kyrope.ahr.data.AppSettings())
    var unlinkAsk by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    SettingsPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.settings_page_google_drive_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.drive_folder_note), style = MaterialTheme.typography.bodySmall)

            if (!DriveAuth.isConfigured()) {
                Text(
                    stringResource(R.string.drive_unconfigured),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            SettingsItemRow(
                title = authState.email?.let { stringResource(R.string.drive_connected_as, it) }
                    ?: stringResource(R.string.drive_not_connected),
                subtitle = if (authState.linked) stringResource(R.string.drive_link_note) else null,
                leading = { SettingsIconBadge(settingsIcon(SettingsPage.GOOGLE_DRIVE), tone = SettingsTone.SECONDARY) },
                trailing = {
                    SettingsStatusPill(
                        text = stringResource(if (authState.linked) R.string.drive_connected else R.string.drive_not_connected),
                        ok = authState.linked,
                    )
                },
            )

            when {
                authState.signingIn -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.drive_syncing), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { container.drive.auth.cancelSignIn() },
                    ) { Text(stringResource(R.string.settings_action_cancel)) }
                }

                authState.linked -> Button(
                    onClick = { unlinkAsk = true },
                ) { Text(stringResource(R.string.drive_unlink)) }

                else -> Button(
                    onClick = { message = null; container.drive.auth.startSignIn() },
                    enabled = DriveAuth.isConfigured(),
                ) { Text(stringResource(R.string.drive_link)) }
            }

            authState.error?.let { error ->
                Text(
                    stringResource(R.string.drive_error, error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            SettingsItemRow(
                title = stringResource(R.string.drive_sync_chats),
                subtitle = stringResource(R.string.drive_sync_chats_sub),
                trailing = {
                    Switch(
                        checked = settings.syncChatsToDrive,
                        enabled = authState.linked,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                container.settings.setSyncChatsToDrive(enabled)
                                if (enabled) runCatching { container.drive.syncChats() }
                            }
                        },
                    )
                },
            )

            Button(
                onClick = {
                    message = null
                    scope.launch {
                        try {
                            container.drive.syncChats()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = e.message
                        }
                    }
                },
                enabled = authState.linked && !syncStatus.busy,
            ) { Text(if (syncStatus.busy) stringResource(R.string.drive_syncing) else stringResource(R.string.drive_sync_now)) }

            val lastSync = settings.driveLastChatSync
            Text(
                text = if (lastSync == 0L) {
                    stringResource(R.string.drive_last_sync_never)
                } else {
                    android.text.format.DateUtils.getRelativeTimeSpanString(
                        lastSync, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
                    ).toString()
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (syncStatus.phase == DrivePhase.DONE && (syncStatus.uploaded > 0 || syncStatus.downloaded > 0)) {
                Text(
                    stringResource(R.string.drive_sync_result, syncStatus.uploaded, syncStatus.downloaded),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            syncStatus.error?.let { error ->
                Text(
                    stringResource(R.string.drive_error, error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            message?.let { text ->
                Text(
                    stringResource(R.string.drive_error, text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (unlinkAsk) {
        AlertDialog(
            onDismissRequest = { unlinkAsk = false },
            title = { Text(stringResource(R.string.drive_unlink_title)) },
            text = { Text(stringResource(R.string.drive_unlink_body)) },
            confirmButton = {
                TextButton(onClick = {
                    unlinkAsk = false
                    container.drive.auth.signOut()
                    scope.launch { container.settings.setSyncChatsToDrive(false) }
                }) { Text(stringResource(R.string.settings_action_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { unlinkAsk = false }) { Text(stringResource(R.string.settings_action_cancel)) }
            },
        )
    }
}