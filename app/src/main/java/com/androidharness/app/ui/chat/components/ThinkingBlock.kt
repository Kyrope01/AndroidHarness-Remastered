package com.androidharness.app.ui.chat.components

import androidx.compose.runtime.Composable
import com.androidharness.app.agent.ThinkingTiming
import com.androidharness.app.core.ChatMessage
import com.androidharness.app.core.GenerationMetadata
import com.androidharness.app.core.Role

/**
 * The thinking of one finished turn, as the same disclosure the chat shows live: the orb and
 * "Thought for N seconds" in the header, the reasoning as points under the rail in the body.
 *
 * While live the block stays collapsed with compact metrics (fast streams would otherwise
 * fight the layout); expanding mid-stream shows a height-capped, auto-following view that
 * stops following if the user scrolls up.
 */
@Composable
internal fun ThinkingBlock(
    thinking: String,
    live: Boolean = false,
    thinkingMs: Long = 0,
    reasoningTokens: Int? = null,
    timing: ThinkingTiming? = null,
    autoExpand: Boolean = true,
) {
    if (thinking.isBlank() && !live && (reasoningTokens ?: 0) <= 0) return
    ChatActivity(
        messages = if (live) emptyList() else listOf(ChatMessage(
            role = Role.ASSISTANT,
            thinking = thinking,
            thinkingMs = timing?.durationMs(ThinkingTiming.now()) ?: thinkingMs,
            generation = GenerationMetadata(reasoningTokens = reasoningTokens),
        )),
        live = live,
        streamingThinking = if (live) thinking else "",
        showThinkingMetrics = true,
        thinkingTiming = timing.takeIf { live },
        reasoningTokens = reasoningTokens.takeIf { live },
        autoExpand = autoExpand,
    )
}
