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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyrope.ahr.AppContainer
import com.kyrope.ahr.R
import com.kyrope.ahr.chatsync.DeviceLinkCodec
import com.kyrope.ahr.data.AppSettings
import com.kyrope.ahr.ui.common.Button
import com.kyrope.ahr.ui.common.OutlinedButton
import com.kyrope.ahr.ui.common.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Settings → Chat Sync. One device starts a group, the others join it with a
 * short code, and chats then travel between the devices that share it whenever a
 * reply finishes or the app opens. There is no account to create.
 */
@Composable
internal fun ChatSyncSection(container: AppContainer) {
    val state by container.chatSync.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableStateOf(false) }
    val linked = settings.chatSyncEnabled
    val busy = state.busy || state.linking

    fun rollCode(action: suspend () -> String) {
        scope.launch {
            try {
                action()
                message = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message
            }
        }
    }

    SettingsPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.settings_page_chat_sync_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.chat_sync_note), style = MaterialTheme.typography.bodySmall)

            if (!container.chatSync.configured) {
                Text(
                    stringResource(R.string.chat_sync_unconfigured),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            SettingsItemRow(
                title = stringResource(if (linked) R.string.chat_sync_on else R.string.chat_sync_off),
                leading = { SettingsIconBadge(settingsIcon(SettingsPage.CHAT_SYNC), tone = SettingsTone.SECONDARY) },
                trailing = {
                    SettingsStatusPill(text = stringResource(if (linked) R.string.chat_sync_on else R.string.chat_sync_off), ok = linked)
                },
            )

            when {
                linked -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { rollCode { container.chatSync.syncNow(); "ok" } },
                        enabled = busy.not(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (busy) stringResource(R.string.chat_sync_syncing) else stringResource(R.string.chat_sync_now))
                    }

                    if (state.codeActive) {
                        Text(stringResource(R.string.chat_sync_share_code), style = MaterialTheme.typography.bodySmall)
                        Text(DeviceLinkCodec.format(state.code!!), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            stringResource(R.string.chat_sync_code_expires, DeviceLinkCodec.format(state.code!!)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (state.code != null) {
                        Text(stringResource(R.string.chat_sync_code_expired), style = MaterialTheme.typography.bodySmall)
                        Button(
                            onClick = { rollCode { container.chatSync.createLinkCode() } },
                            enabled = busy.not(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.chat_sync_new_code)) }
                    } else {
                        Text(stringResource(R.string.chat_sync_linked_body), style = MaterialTheme.typography.bodySmall)
                        Button(
                            onClick = { rollCode { container.chatSync.createLinkCode() } },
                            enabled = busy.not(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.chat_sync_add_device)) }
                    }

                    OutlinedButton(onClick = { off = true }, enabled = busy.not()) {
                        Text(stringResource(R.string.chat_sync_off))
                    }
                }

                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            message = null
                            scope.launch {
                                try {
                                    container.chatSync.enable()
                                    container.chatSync.createLinkCode()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    message = e.message
                                }
                            }
                        },
                        enabled = container.chatSync.configured && busy.not(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.chat_sync_start)) }
                }
            }

            if (state.uploaded > 0 || state.downloaded > 0) {
                Text(
                    stringResource(R.string.chat_sync_result, state.uploaded, state.downloaded),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (settings.chatSyncLastSynced > 0L) {
                Text(
                    android.text.format.DateUtils.getRelativeTimeSpanString(
                        settings.chatSyncLastSynced, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
                    ).toString(),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.error?.let { error ->
                Text(
                    stringResource(R.string.chat_sync_error, error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            message?.let { text ->
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (off) {
        AlertDialog(
            onDismissRequest = { off = false },
            title = { Text(stringResource(R.string.chat_sync_off_title)) },
            text = { Text(stringResource(R.string.chat_sync_off_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        off = false
                        scope.launch { container.chatSync.disable() }
                    },
                ) { Text(stringResource(R.string.settings_action_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { off = false }) { Text(stringResource(R.string.settings_action_cancel)) }
            },
        )
    }
}
