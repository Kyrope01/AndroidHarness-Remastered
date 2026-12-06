package com.kyrope.ahr.chatsync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLinkCodecTest {

    @Test
    fun `code characters exclude ambiguous glyphs`() {
        val allowed = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        repeat(20) {
            val code = DeviceLinkCodec.newCode()
            assertEquals(12, code.length)
            code.forEach { char -> assertTrue("ambiguous glyph '$char'", char in allowed) }
        }
    }

    @Test
    fun `format groups the code in fours`() {
        val code = DeviceLinkCodec.newCode()
        val formatted = DeviceLinkCodec.format(code)
        assertEquals("${code.take(4)} ${code.drop(4).take(4)} ${code.drop(8)}", formatted)
        assertEquals(code, DeviceLinkCodec.normalize(formatted))
        assertEquals(code, DeviceLinkCodec.normalize(" ${code.take(4)}-${code.drop(4)} "))
        assertEquals(code, DeviceLinkCodec.normalize(code.lowercase()))
    }

    @Test
    fun `the same code always hashes the same way`() {
        val code = DeviceLinkCodec.newCode()
        val hash = DeviceLinkCodec.hash(code)
        assertEquals(64, hash.length)
        assertEquals(hash, DeviceLinkCodec.hash(code.lowercase()))
        assertEquals(hash, DeviceLinkCodec.hash(" ${code.take(4)} ${code.drop(4)} "))
    }

    @Test
    fun `different codes have different hashes`() {
        val codes = (1..50).map { DeviceLinkCodec.newCode() }
        assertEquals(codes.size, codes.map { DeviceLinkCodec.hash(it) }.toSet().size)
    }

    @Test
    fun `expiry is measured in whole seconds`() {
        assertFalse(DeviceLinkCodec.isExpired(1000L, 999_000L))
        assertTrue(DeviceLinkCodec.isExpired(1000L, 1_000_000L))
        assertTrue(DeviceLinkCodec.isExpired(0L, 0L))
    }
}

class FirestoreValuesTest {

    @Test
    fun `typed values are written in the envelope firestore reads`() {
        val json = Json.encodeToString(JsonObject.serializer(), FirestoreValues.string("hello"))
        assertEquals("""{"stringValue":"hello"}""", json)
        assertEquals("""{"integerValue":"42"}""", Json.encodeToString(JsonObject.serializer(), FirestoreValues.integer(42)))
        val bytes = FirestoreValues.bytes(byteArrayOf(1, 2, 3))
        assertTrue(Json.encodeToString(JsonObject.serializer(), bytes).contains("bytesValue"))
    }

    @Test
    fun `values read back the way they were written`() {
        val written = mapOf(
            "name" to FirestoreValues.string("Bob"),
            "count" to FirestoreValues.integer(7),
            "blob" to FirestoreValues.bytes(byteArrayOf(9, 8, 7)),
        )
        val document = Json.decodeFromString(JsonObject.serializer(), Json.encodeToString(JsonObject.serializer(), JsonObject(written)))
        assertEquals("Bob", document.stringOrNull("name"))
        assertEquals(7L, document.longOrNull("count"))
        assertEquals(listOf(9.toByte(), 8.toByte(), 7.toByte()), document.bytesOrNull("blob")!!.toList())
    }

    @Test
    fun `a missing or badly typed field reads as null`() {
        val document = Json.decodeFromString(JsonObject.serializer(), """{"a":{"stringValue":"x"}}""")
        assertTrue(document.stringOrNull("missing") == null)
        assertTrue(document.longOrNull("a") == null)
        assertTrue(document.bytesOrNull("a") == null)
    }
}
