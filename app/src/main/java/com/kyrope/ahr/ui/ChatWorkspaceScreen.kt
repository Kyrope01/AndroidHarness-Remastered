package com.kyrope.ahr.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyrope.ahr.R
import com.kyrope.ahr.ui.chat.ChatScreen
import com.kyrope.ahr.ui.chat.ChatViewModel
import com.kyrope.ahr.ui.files.EditorNavigationGuard
import com.kyrope.ahr.ui.files.LocalWorkspaceToolLauncher
import com.kyrope.ahr.ui.files.WorkspaceCommand
import com.kyrope.ahr.ui.files.WorkspaceToolMode
import com.kyrope.ahr.ui.files.WorkspaceToolsSheet

/** Phone workspace: chat stays on its own screen, workspace tools open as separate destinations. */
@Composable
fun ChatWorkspaceScreen(
    viewModel: ChatViewModel,
    onOpenDrawer: () -> Unit,
    onOpenFile: (String, Int?) -> Unit,
    onNewChat: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenFiles: () -> Unit = {},
    onOpenSubagent: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onNavigateToSession: (String) -> Unit = {},
    searchMessageId: String? = null,
    onNavigateToMessage: (String, String?) -> Unit = { sid, _ -> onNavigateToSession(sid) },
) {
    val uiContext = androidx.compose.ui.platform.LocalContext.current
    val container = viewModel.container
    val chatState by viewModel.state.collectAsStateWithLifecycle()
    val project by viewModel.activeWorkspace.collectAsStateWithLifecycle(initialValue = null)
    val inputFocus = remember { FocusRequester() }
    val localGuard = remember { EditorNavigationGuard() }
    val guard = LocalDesktopNavigationGuard.current ?: localGuard
    var workspaceTools by remember(chatState.sessionId, project?.id) { mutableStateOf<WorkspaceToolMode?>(null) }

    fun handleKey(event: KeyEvent): Boolean {
        val mode = if (event.isCtrlPressed && !event.isAltPressed) when {
            event.key == Key.P && event.isShiftPressed -> WorkspaceToolMode.COMMANDS
            event.key == Key.P -> WorkspaceToolMode.FILES
            event.key == Key.F && event.isShiftPressed -> WorkspaceToolMode.SEARCH
            else -> null
        } else null
        if (mode != null) {
            if (event.type == KeyEventType.KeyDown) workspaceTools = mode
            return true
        }
        return false
    }

    workspaceTools?.let { mode ->
        WorkspaceToolsSheet(container, chatState.sessionId, null, mode, onDismiss = { workspaceTools = null },
            onOpenFile = { path, atLine ->
                workspaceTools = null
                onOpenFile(path, atLine)
            }, commands = listOf(
                WorkspaceCommand(uiContext.getString(R.string.ui_open_files_925), uiContext.getString(R.string.ui_browse_this_workspace), Icons.Outlined.Folder) { workspaceTools = null; onOpenFiles() },
                WorkspaceCommand(uiContext.getString(R.string.ui_open_terminal), uiContext.getString(R.string.ui_terminal_for_this_workspace), Icons.Outlined.Terminal) { workspaceTools = null; onOpenTerminal() },
                WorkspaceCommand(uiContext.getString(R.string.ui_open_settings), uiContext.getString(R.string.ui_app_preferences_and_connections), Icons.Outlined.Settings) { workspaceTools = null; guard.navigate(onOpenSettings) },
            ))
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalWorkspaceToolLauncher provides { workspaceTools = it },
        LocalDesktopLayout provides false,
        LocalDesktopInput provides false,
        LocalWorkspaceHeaderTools provides null,
        LocalComposerFocus provides inputFocus,
        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    ) {
        Box(Modifier.fillMaxSize().onPreviewKeyEvent(::handleKey)) {
            ChatScreen(viewModel, onOpenDrawer = onOpenDrawer,
                onOpenFile = onOpenFile,
                onNewChat = { guard.navigate(onNewChat) },
                onOpenTerminal = onOpenTerminal,
                onOpenFiles = onOpenFiles,
                onOpenSubagent = { guard.navigate { onOpenSubagent(it) } },
                onOpenSettings = { guard.navigate(onOpenSettings) },
                onNavigateToSession = { guard.navigate { onNavigateToSession(it) } }, searchMessageId = searchMessageId,
                onNavigateToMessage = { sid, mid -> guard.navigate { onNavigateToMessage(sid, mid) } })
        }
    }
}
