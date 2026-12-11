package com.kyrope.ahr.data

/** Where the app lands when it opens. There is one conversation mode now, so this is just "resume or fresh". */
internal data class ConversationStartup(val sessionId: String?) {
    companion object {
        /** [lastActiveValid] must be the last active session id, filtered to an existing, unarchived chat. */
        fun resolve(settings: AppSettings, lastActiveValid: String?): ConversationStartup =
            ConversationStartup(if (settings.resumeLastChat) lastActiveValid else null)
    }
}
