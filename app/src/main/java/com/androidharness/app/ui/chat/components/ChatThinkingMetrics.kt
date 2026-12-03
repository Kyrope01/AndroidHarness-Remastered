package com.androidharness.app.ui.chat.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.androidharness.app.R
import com.androidharness.app.agent.ThinkingTiming
import com.androidharness.app.core.ChatMessage
import com.androidharness.app.core.ChatThinkingTotals
import com.androidharness.app.core.Role
import com.androidharness.app.core.chatThinkingTotals
import com.androidharness.app.core.compactThinkingTokenCount
import com.androidharness.app.ui.common.formatDuration
import kotlinx.coroutines.delay

/**
 * How long a turn thought: the reasoning its messages reported, plus the span still running.
 * Tool rounds between thoughts are not thinking time, so the wall-clock span of a turn is not used.
 */
internal fun thinkingElapsedMs(messages: List<ChatMessage>, timing: ThinkingTiming?, now: Long): Long =
    messages.filter { it.role == Role.ASSISTANT && it.toolCallId == null }.sumOf { it.thinkingMs.coerceAtLeast(0) } +
        (timing?.durationMs(now) ?: 0)

/** A turn's committed reasoning time and tokens. Nothing here ticks, so the transcript never recomposes with a clock. */
@Composable
internal fun rememberThinkingTotals(messages: List<ChatMessage>, streamingThinking: String, reasoningTokens: Int?): ChatThinkingTotals =
    remember(messages, streamingThinking, reasoningTokens) {
        chatThinkingTotals(messages, streamingThinking, null, reasoningTokens, 0)
    }

/**
 * The header's token count. A live turn also shows its running clock; a finished one has the
 * duration in its title ("Thought for 37s") and keeps only the tokens here.
 */
@Composable
internal fun ThinkingMetricsLabel(
    messages: List<ChatMessage>,
    streamingThinking: String,
    timing: ThinkingTiming?,
    reasoningTokens: Int?,
    live: Boolean,
    turnStartedAt: Long? = null,
    streamId: String = "live",
) {
    var now by remember(timing) { mutableLongStateOf(ThinkingTiming.now()) }
    LaunchedEffect(live, timing, turnStartedAt) {
        if (live && (timing?.startedAt != null || turnStartedAt != null)) while (true) {
            now = ThinkingTiming.now()
            delay(200)
        }
    }
    val totals = rememberThinkingTotals(messages, streamingThinking, reasoningTokens)
    // The visible total only grows during a turn: the estimate-to-reported swap
    // and the commit hand-off must not make the number jump backwards.
    var tokenFloor by remember(streamId, live) { mutableLongStateOf(0L) }
    val tokensShown = totals.tokens.coerceAtLeast(tokenFloor)
    SideEffect { if (live && tokensShown > tokenFloor) tokenFloor = tokensShown }
    // One clock for the whole live turn, thinking and tool calls alike; a saved
    // turn reports the reasoning time in its title and in the description here.
    val elapsedMs = if (live && turnStartedAt != null) (now - turnStartedAt).coerceAtLeast(0)
        else thinkingElapsedMs(messages, timing, now)
    val duration = formatDuration(elapsedMs).ifEmpty { "0s" }
    val count = compactThinkingTokenCount(tokensShown)
    val tokens = stringResource(R.string.chat_thinking_tokens_compact, if (totals.estimated) "~$count" else count)
    val description = duration + " · " + stringResource(
        if (totals.estimated) R.string.ui_thinking_estimated_tokens else R.string.ui_thinking_tokens, tokensShown)
    Text(
        if (live) "$duration · $tokens" else tokens,
        Modifier.semantics { contentDescription = description },
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
