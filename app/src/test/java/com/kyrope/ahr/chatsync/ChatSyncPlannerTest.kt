package com.kyrope.ahr.chatsync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSyncPlannerTest {

    @Test
    fun `a chat the group is missing uploads`() {
        assertTrue(ChatSyncPlanner.needsUpload(100L, null))
    }

    @Test
    fun `a chat whose archive is missing uploads`() {
        assertTrue(ChatSyncPlanner.needsUpload(100L, FirebaseChatDocument("a", 100L, null)))
    }

    @Test
    fun `a newer local chat uploads`() {
        assertTrue(ChatSyncPlanner.needsUpload(200L, FirebaseChatDocument("a", 100L, byteArrayOf(1))))
    }

    @Test
    fun `an unchanged chat does not upload`() {
        assertFalse(ChatSyncPlanner.needsUpload(100L, FirebaseChatDocument("a", 100L, byteArrayOf(1))))
    }

    @Test
    fun `a newer remote chat is left alone locally`() {
        assertFalse(ChatSyncPlanner.needsUpload(100L, FirebaseChatDocument("a", 200L, byteArrayOf(1))))
    }
}
