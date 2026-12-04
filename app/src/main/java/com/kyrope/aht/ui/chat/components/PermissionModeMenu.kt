package com.kyrope.aht.ui.chat.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyrope.aht.R
import com.kyrope.aht.agent.AgentMode
import com.kyrope.aht.agent.PermissionMode
import com.kyrope.aht.ui.common.BiometricAuth
import com.kyrope.aht.ui.common.ExpressiveDropdownMenu as DropdownMenu
import com.kyrope.aht.ui.common.ExpressiveDropdownMenuItem as DropdownMenuItem
import com.kyrope.aht.ui.common.localizedOption

/** One glyph per mode, from most careful to least: a raised hand, a shield, a bolt, an open lock. */
internal val PermissionMode.icon: ImageVector
    get() = when (this) {
        PermissionMode.CONFIRM_ALL -> Icons.Outlined.PanTool
        PermissionMode.CONFIRM_RISKY -> Icons.Outlined.Shield
        PermissionMode.FULL_AUTO -> Icons.Outlined.Bolt
        PermissionMode.FULL_ACCESS -> Icons.Outlined.LockOpen
    }

@Composable
internal fun PermissionMode.tint(): Color = when (this) {
    PermissionMode.CONFIRM_ALL -> MaterialTheme.colorScheme.onSurfaceVariant
    PermissionMode.CONFIRM_RISKY -> MaterialTheme.colorScheme.primary
    PermissionMode.FULL_AUTO -> MaterialTheme.colorScheme.error
    PermissionMode.FULL_ACCESS -> FullAccessOrange
}

@Composable
internal fun PermissionMode.description(): String = when (this) {
    PermissionMode.CONFIRM_ALL -> stringResource(R.string.settings_agent_perm_confirm_all)
    PermissionMode.CONFIRM_RISKY -> stringResource(R.string.settings_agent_perm_confirm_risky)
    PermissionMode.FULL_AUTO -> stringResource(R.string.settings_agent_perm_full_auto)
    PermissionMode.FULL_ACCESS -> stringResource(R.string.settings_agent_perm_full_access)
}

/**
 * One menu for how the agent works: Mode (Plan / Build) at the top, then the
 * permission levels. Plan keeps the agent read-only, so it belongs above the
 * permissions rather than in a separate picker beside the composer.
 *
 * Full access still needs the device credential. The composer's + menu opens this
 * from its Permissions row.
 */
@Composable
internal fun PermissionModeMenu(
    mode: PermissionMode,
    onSetMode: (PermissionMode) -> Unit,
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    agentMode: AgentMode? = null,
    onSetAgentMode: (AgentMode) -> Unit = {},
) {
    val uiContext = LocalContext.current
    val haptics = LocalHapticFeedback.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest,
        modifier = Modifier.widthIn(max = 320.dp).testTag("permission-menu")) {
        if (agentMode != null) {
            ModeSection(agentMode = agentMode, onPick = { picked ->
                if (picked != agentMode) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onSetAgentMode(picked)
                }
            })
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        Text(stringResource(R.string.settings_agent_group_permissions),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        PermissionMode.entries.forEach { entry ->
            val selected = entry == mode
            val entryTint = entry.tint()
            DropdownMenuItem(
                text = {
                    Column {
                        Text(localizedOption(entry.label),
                            color = if (entry == PermissionMode.FULL_ACCESS) FullAccessOrange
                            else MaterialTheme.colorScheme.onSurface)
                        Text(entry.description(), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                leadingIcon = { Icon(entry.icon, contentDescription = null, tint = entryTint) },
                trailingIcon = {
                    if (selected) Icon(Icons.Filled.Check, stringResource(R.string.settings_selected), tint = entryTint)
                },
                modifier = Modifier.semantics { this.selected = selected },
                onClick = {
                    onDismissRequest()
                    if (selected) return@DropdownMenuItem
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    if (entry == PermissionMode.FULL_ACCESS) {
                        BiometricAuth.requireFullAccessApproval(
                            uiContext,
                            uiContext.getString(R.string.settings_full_access_auth_title),
                            uiContext.getString(R.string.settings_full_access_auth_subtitle),
                            onApproved = { onSetMode(entry) },
                        )
                    } else {
                        onSetMode(entry)
                    }
                },
            )
        }
    }
}

/** Plan (read-only) or Build: the two ways the agent can approach a task. */
@Composable
private fun ModeSection(agentMode: AgentMode, onPick: (AgentMode) -> Unit) {
    Text(stringResource(R.string.ui_mode_group),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    AgentMode.entries.forEach { entry ->
        val selected = entry == agentMode
        val tint = if (entry == AgentMode.PLAN) MaterialTheme.colorScheme.tertiary
        else MaterialTheme.colorScheme.primary
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button) { onPick(entry) }
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .semantics { this.selected = selected },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (entry == AgentMode.PLAN) Icons.Outlined.Visibility else Icons.Outlined.Bolt,
                contentDescription = null, tint = tint)
            Column(Modifier.padding(start = 16.dp).fillMaxWidth().weight(1f)) {
                Text(
                    stringResource(if (entry == AgentMode.PLAN) R.string.ui_mode_plan else R.string.ui_mode_build),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(if (entry == AgentMode.PLAN) R.string.ui_mode_plan_desc else R.string.ui_mode_build_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) Icon(Icons.Filled.Check, stringResource(R.string.settings_selected), tint = tint)
        }
    }
}
