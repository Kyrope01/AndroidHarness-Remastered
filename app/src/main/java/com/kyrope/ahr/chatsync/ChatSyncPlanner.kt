package com.kyrope.ahr.chatsync

/** Which copy of a chat travels. A local chat is never removed by a sync. */
object ChatSyncPlanner {
    fun needsUpload(localUpdatedAt: Long, remote: FirebaseChatDocument?): Boolean =
        remote == null || remote.archive == null || localUpdatedAt > remote.updatedAt
}
