package com.kyrope.ahr.data

/** Conversations are one unified mode now; one toggle gates cross-chat recall. */
object ChatHistoryPolicy {
    fun canRead(from: ConversationConfig, target: ConversationConfig, settings: AppSettings): Boolean =
        from.personalizationEnabled && ChatAgentPolicy.canReadHistory(from, target) && settings.chatSearchCodeChats
}
