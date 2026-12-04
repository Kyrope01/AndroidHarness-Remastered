package com.kyrope.aht.ui.chat.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyrope.aht.R
import com.kyrope.aht.data.ChatAgentProfile
import com.kyrope.aht.ui.common.ExpressiveDropdownMenu
import com.kyrope.aht.ui.common.HarnessWordmark
import com.kyrope.aht.ui.theme.expressiveSpatialSpec

/**
 * New Chat / new Code conversation screen.
 *
 * The identity sits in the upper part as an engraved AH wordmark with a light band
 * sweeping across it, and nothing else: no starter prompts. The conversation's
 * controls (personalization, agent, and the Code workspace) live in one small row
 * at the top, where they are out of the way of the composer.
 */
@Composable
internal fun ChatEmptyState(
    agent: ChatAgentProfile?,
    enabled: Boolean,
    onSelectPersonalization: (Boolean) -> Unit,
    personalized: Boolean,
    modifier: Modifier = Modifier,
    /** Code adds the workspace picker to the same top row. */
    code: Boolean = false,
    workspaces: List<com.kyrope.aht.data.db.ProjectEntity> = emptyList(),
    selectedWorkspaceId: String? = null,
    describeWorkspace: (com.kyrope.aht.data.db.ProjectEntity) -> com.kyrope.aht.workspace.WorkspaceDescription = {
        com.kyrope.aht.workspace.WorkspaceDescription("", "", false)
    },
    onSelectWorkspace: (String) -> Unit = {},
    onAddWorkspace: () -> Unit = {},
    agents: List<ChatAgentProfile> = emptyList(),
    onSelectAgent: (ChatAgentProfile?) -> Unit = {},
    onCreateAgent: () -> Unit = {},
    onManageAgents: () -> Unit = {},
    showWorkspace: Boolean = false,
) {
    Box(modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                StartControls(
                    agent = agent, agents = agents, enabled = enabled,
                    personalized = personalized, onSelectPersonalization = onSelectPersonalization,
                    onSelectAgent = onSelectAgent, onCreateAgent = onCreateAgent, onManageAgents = onManageAgents,
                    code = code, workspaces = workspaces, selectedWorkspaceId = selectedWorkspaceId,
                    describeWorkspace = describeWorkspace, onSelectWorkspace = onSelectWorkspace,
                    onAddWorkspace = onAddWorkspace, showWorkspace = showWorkspace,
                )
            }
            // The wordmark centers in the band under the controls, which keeps it clear of
            // the floating composer rather than sitting in the middle of the whole screen.
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // A fraction of the pane, so the letters scale with the screen.
                    HarnessWordmark(fillFraction = 0.86f)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(if (code) R.string.ui_what_do_you_want_to_build else R.string.chat_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    ChatSupportLinks()
                }
            }
        }
    }
}

/** The row of conversation controls that used to sit above the composer. */
@Composable
private fun StartControls(
    agent: ChatAgentProfile?,
    agents: List<ChatAgentProfile>,
    enabled: Boolean,
    personalized: Boolean,
    onSelectPersonalization: (Boolean) -> Unit,
    onSelectAgent: (ChatAgentProfile?) -> Unit,
    onCreateAgent: () -> Unit,
    onManageAgents: () -> Unit,
    code: Boolean,
    workspaces: List<com.kyrope.aht.data.db.ProjectEntity>,
    selectedWorkspaceId: String?,
    describeWorkspace: (com.kyrope.aht.data.db.ProjectEntity) -> com.kyrope.aht.workspace.WorkspaceDescription,
    onSelectWorkspace: (String) -> Unit,
    onAddWorkspace: () -> Unit,
    showWorkspace: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (code) {
            if (showWorkspace) StartDropdown<com.kyrope.aht.data.db.ProjectEntity>(
                label = workspaces.firstOrNull { it.id == selectedWorkspaceId }?.name
                    ?: stringResource(R.string.ui_choose_workspace),
                enabled = enabled,
                modifier = Modifier.widthIn(max = 168.dp),
                entries = workspaces.sortedBy { it.name.lowercase() },
                entryLabel = { it.name },
                entryDetail = { workspace ->
                    val description = describeWorkspace(workspace)
                    description.kindLabel + " · " + stringResource(
                        if (description.shellCapable) R.string.wp_full_shell else R.string.wp_file_tools,
                    )
                },
                selected = { it.id == selectedWorkspaceId },
                onSelect = { onSelectWorkspace(it.id) },
                footerLabel = stringResource(R.string.wp_add_workspace),
                footerDetail = stringResource(R.string.wp_add_sheet_sub),
                onFooter = onAddWorkspace,
            )
        } else {
            StartDropdown<Boolean>(
                label = stringResource(if (personalized) R.string.chat_personalized else R.string.chat_unpersonalized),
                enabled = enabled,
                entries = listOf(true, false),
                entryLabel = { stringResource(if (it) R.string.chat_personalized else R.string.chat_unpersonalized) },
                entryDetail = {
                    stringResource(if (it) R.string.chat_settings_personalization_desc else R.string.chat_unpersonalized_desc)
                },
                selected = { it == personalized },
                onSelect = onSelectPersonalization,
            )
            StartDropdown<ChatAgentProfile?>(
                label = agent?.name ?: stringResource(R.string.chat_agents_choose),
                enabled = enabled,
                modifier = Modifier.widthIn(max = 168.dp),
                entries = listOf<ChatAgentProfile?>(null) + agents,
                entryLabel = { it?.name ?: stringResource(R.string.chat_agents_regular) },
                entryDetail = { it?.description ?: stringResource(R.string.chat_agents_regular_desc) },
                selected = { it?.id == agent?.id },
                onSelect = { if (it?.id != agent?.id) onSelectAgent(it) },
                footerLabel = if (agents.size < ChatAgentProfile.MAX_AGENTS) stringResource(R.string.chat_agents_new) else null,
                footerDetail = stringResource(R.string.chat_agents_description),
                onFooter = onCreateAgent,
                extra = if (agents.isNotEmpty()) stringResource(R.string.chat_agents_manage) to onManageAgents else null,
            )
        }
    }
}

/**
 * A compact text trigger with a chevron, opening the same anchored menu the old
 * start controls used. Pills hug the top row instead of stretching across it.
 */
@Composable
private fun <T> StartDropdown(
    label: String,
    enabled: Boolean,
    entries: List<T>,
    entryLabel: @Composable (T) -> String,
    entryDetail: @Composable (T) -> String,
    selected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    footerLabel: String? = null,
    footerDetail: String = "",
    onFooter: (() -> Unit)? = null,
    extra: Pair<String, () -> Unit>? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, expressiveSpatialSpec(), label = "startChevron")
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(50)
    Box(modifier) {
        Row(
            Modifier
                .clip(shape)
                .clickable(enabled = enabled, role = Role.Button) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    expanded = true
                }
                .heightIn(min = 40.dp)
                .padding(start = 12.dp, end = 8.dp)
                .semantics { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown, null,
                Modifier.size(18.dp).graphicsLayer { rotationZ = chevron },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ExpressiveDropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            entries.forEach { entry ->
                val isSelected = selected(entry)
                ChatStartDropdownItem(entryLabel(entry), entryDetail(entry), isSelected) {
                    expanded = false
                    onSelect(entry)
                }
            }
            if (footerLabel != null || extra != null) HorizontalDivider()
            if (footerLabel != null && onFooter != null) {
                ChatStartDropdownItem(footerLabel, footerDetail, false) {
                    expanded = false
                    onFooter()
                }
            }
            extra?.let { (extraLabel, action) ->
                ChatStartDropdownItem(extraLabel, "", false) {
                    expanded = false
                    action()
                }
            }
        }
    }
}

/** Donation and community stay available but quiet, under the wordmark. */
@Composable
private fun ChatSupportLinks() {
    val context = LocalContext.current
    val noBrowserCoffee = stringResource(R.string.ui_no_browser_available_visit_buymeacoffee_com_sanuj7)
    val noBrowserDiscord = stringResource(R.string.discord_no_browser)
    fun open(url: String, fallback: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, fallback, Toast.LENGTH_LONG).show()
        }
    }
    Column(Modifier.fillMaxWidth().widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DonationFundingNotice()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
            SupportChip(
                painterResource(R.drawable.ic_buy_me_a_coffee), Color(0xFFFFDD00), null,
                stringResource(R.string.ui_donate), stringResource(R.string.ui_open_buy_me_a_coffee),
            ) { open(DONATION_URL, noBrowserCoffee) }
            SupportChip(
                painterResource(R.drawable.ic_discord), DiscordBlurple, Color.White,
                stringResource(R.string.chat_support_discord), stringResource(R.string.discord_open_invite),
            ) { open(DISCORD_INVITE_URL, noBrowserDiscord) }
        }
    }
}

@Composable
private fun SupportChip(icon: Painter, badge: Color, tint: Color?, label: String, clickLabel: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(start = 8.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).background(badge, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            if (tint != null) Icon(icon, null, Modifier.size(14.dp), tint = tint)
            else Image(icon, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
    }
}
