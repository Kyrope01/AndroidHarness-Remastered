package com.kyrope.ahr.chatsync

/** Where the device's sync is right now, as the settings page shows it. */
enum class ChatSyncPhase { DISABLED, READY, SYNCING, DONE, ERROR }

data class ChatSyncStatus(
    val phase: ChatSyncPhase = ChatSyncPhase.DISABLED,
    val linked: Boolean = false,
    val busy: Boolean = false,
    val linking: Boolean = false,
    /** The code this device is offering to the other one, while it is unused. */
    val code: String? = null,
    val codeExpiresAt: Long = 0L,
    val error: String? = null,
    val uploaded: Int = 0,
    val downloaded: Int = 0,
) {
    val codeActive: Boolean get() = code != null && !DeviceLinkCodec.isExpired(codeExpiresAt, System.currentTimeMillis())
}
