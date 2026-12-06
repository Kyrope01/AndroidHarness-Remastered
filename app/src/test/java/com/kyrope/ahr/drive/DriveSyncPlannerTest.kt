package com.kyrope.ahr.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSyncPlannerTest {

    @Test
    fun `chat only on the phone uploads`() {
        assertEquals(DriveChatAction.UPLOAD, DriveSyncPlanner.chatAction(100L, null))
    }

    @Test
    fun `chat only in drive downloads`() {
        assertEquals(DriveChatAction.DOWNLOAD, DriveSyncPlanner.chatAction(null, DriveChatRecord("a", 100L)))
    }

    @Test
    fun `newer drive copy downloads`() {
        assertEquals(
            DriveChatAction.DOWNLOAD,
            DriveSyncPlanner.chatAction(100L, DriveChatRecord("a", 200L)),
        )
    }

    @Test
    fun `newer local copy uploads`() {
        assertEquals(
            DriveChatAction.UPLOAD,
            DriveSyncPlanner.chatAction(200L, DriveChatRecord("a", 100L)),
        )
    }

    @Test
    fun `same timestamp does nothing`() {
        assertEquals(
            DriveChatAction.NOTHING,
            DriveSyncPlanner.chatAction(100L, DriveChatRecord("a", 100L)),
        )
        assertEquals(DriveChatAction.NOTHING, DriveSyncPlanner.chatAction(null, null))
    }

    @Test
    fun `chat file names carry the session id`() {
        val id = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"
        assertEquals("$id.zip", DriveSyncPlanner.chatFileName(id))
        assertEquals("$id.json", DriveSyncPlanner.chatRecordFileName(id))
        assertEquals(id, DriveSyncPlanner.sessionIdFromFileName("$id.zip"))
        assertEquals(id, DriveSyncPlanner.sessionIdFromFileName("$id.json"))
    }

    @Test
    fun `other drive file names are ignored`() {
        // "memories" is a legal-looking record name that no local chat id will ever
        // match, so it can never pull an archive that is not there.
        assertEquals("memories", DriveSyncPlanner.sessionIdFromFileName("memories.json"))
        assertNull(DriveSyncPlanner.sessionIdFromFileName("../escape.zip"))
        assertNull(DriveSyncPlanner.sessionIdFromFileName("chat.zip.txt"))
        assertNull(DriveSyncPlanner.sessionIdFromFileName(null))
    }

    @Test
    fun `unsafe session ids are refused`() {
        assertTrue(DriveSyncPlanner.isSafeSessionId("abc_DEF-123.4"))
        assertFalse(DriveSyncPlanner.isSafeSessionId("../etc/passwd"))
        assertFalse(DriveSyncPlanner.isSafeSessionId("a b"))
        assertFalse(DriveSyncPlanner.isSafeSessionId(""))
    }
}

class DriveOAuthCallbackTest {

    @Test
    fun `a valid callback returns the code`() {
        val result = DriveOAuth.parseCallback("code=abc123&state=state-1&scope=drive.file", "state-1")
        assertEquals("abc123", result.getOrNull())
    }

    @Test
    fun `a foreign state is refused`() {
        assertTrue(DriveOAuth.parseCallback("code=abc&state=other", "state-1").isFailure)
        assertTrue(DriveOAuth.parseCallback("code=abc", "state-1").isFailure)
        assertTrue(DriveOAuth.parseCallback("code=abc&state=state-1&state=state-2", "state-1").isFailure)
    }

    @Test
    fun `a denied sign-in explains itself`() {
        val result = DriveOAuth.parseCallback("error=access_denied&state=state-1", "state-1")
        assertEquals("Google sign-in was cancelled.", result.exceptionOrNull()?.message)
        assertEquals(
            "Google sign-in failed: server_error",
            DriveOAuth.parseCallback("error=server_error&state=state-1", "state-1").exceptionOrNull()?.message,
        )
    }

    @Test
    fun `a callback without a code fails`() {
        assertTrue(DriveOAuth.parseCallback("state=state-1", "state-1").isFailure)
        assertTrue(DriveOAuth.parseCallback("code=&state=state-1", "state-1").isFailure)
    }

    @Test
    fun `the authorize url carries pkce and the drive scope`() {
        val url = DriveOAuth.authorizeUrl("client-1", "http://127.0.0.1:9000", "state-1", "verifier-1")
        assertTrue(url.startsWith(DriveOAuth.AUTHORIZE_URL))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("client_id=client-1"))
        assertTrue(url.contains("redirect_uri=http%3A%2F%2F127.0.0.1%3A9000"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("access_type=offline"))
        assertTrue(url.contains("prompt=consent"))
        assertTrue(url.contains(java.net.URLEncoder.encode(DriveOAuth.SCOPE, "UTF-8")))
        assertTrue(url.contains("state=state-1"))
        assertTrue(url.contains("code_challenge="))
    }
}