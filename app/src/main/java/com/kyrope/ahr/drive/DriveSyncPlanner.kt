package com.kyrope.ahr.drive

import kotlinx.serialization.Serializable

/** One chat as it exists on Google Drive, taken from the tiny <id>.json next to its archive. */
@Serializable
data class DriveChatRecord(
    val id: String,
    val updatedAt: Long,
    val title: String = "",
)

/** What a sync owes this chat, chosen from when each side last changed. */
enum class DriveChatAction { UPLOAD, DOWNLOAD, NOTHING }

/**
 * The merge rules, kept pure so they can be reasoned about (and tested) without a
 * phone: a chat that only one side has moves to the other side, and a chat both
 * sides have moves from whichever side changed last. Nothing is ever deleted,
 * so deleting a chat on one phone simply lets it come back on the next sync.
 */
object DriveSyncPlanner {
    fun chatAction(localUpdatedAt: Long?, remote: DriveChatRecord?): DriveChatAction = when {
        localUpdatedAt == null && remote == null -> DriveChatAction.NOTHING
        remote == null -> DriveChatAction.UPLOAD
        localUpdatedAt == null -> DriveChatAction.DOWNLOAD
        remote.updatedAt > localUpdatedAt -> DriveChatAction.DOWNLOAD
        localUpdatedAt > remote.updatedAt -> DriveChatAction.UPLOAD
        else -> DriveChatAction.NOTHING
    }

    /** Session ids double as Drive file names, so only safe ones are used. */
    fun isSafeSessionId(id: String): Boolean =
        id.isNotBlank() && id.length <= 64 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }

    fun chatFileName(id: String): String = "$id.zip"
    fun chatRecordFileName(id: String): String = "$id.json"

    /** The session id a Drive file name belongs to, or null for anything else. */
    fun sessionIdFromFileName(name: String?): String? {
        val base = name?.substringBeforeLast('.') ?: return null
        val suffix = name?.substringAfterLast('.', "") ?: return null
        if (suffix != "zip" && suffix != "json") return null
        return base.takeIf(::isSafeSessionId)
    }
}