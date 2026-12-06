package com.kyrope.ahr.chatsync

import java.security.MessageDigest
import java.util.UUID

/**
 * The link code a user carries between devices. Only a hash of it is stored on
 * the server: someone reading the database learns neither the code nor anything
 * that lets them mint one. A code is single use and stops working after
 * [CODE_LIFETIME_MS], which is why a screenshot is only a risk for a quarter of
 * an hour.
 */
object DeviceLinkCodec {

    /** The alphabet excludes 0/O and 1/I/L so a code can be read aloud. */
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val CODE_LENGTH = 12

    fun newGroupId(): String = UUID.randomUUID().toString()

    fun newCode(): String = buildString(CODE_LENGTH) {
        repeat(CODE_LENGTH) { append(ALPHABET.random()) }
    }

    fun normalize(code: String): String = code.uppercase().filterNot { it.isWhitespace() || it == '-' }

    fun hash(code: String): String =
        MessageDigest.getInstance("SHA-256").digest(normalize(code).toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** The code as the screen shows it, in groups of four. */
    fun format(code: String): String = normalize(code).chunked(4).joinToString(" ")

    fun isExpired(expiresAt: Long, now: Long): Boolean = expiresAt <= now / 1000

    const val CODE_LIFETIME_MS = 15L * 60L * 1000L
}
