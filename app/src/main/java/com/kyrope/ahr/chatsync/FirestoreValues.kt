package com.kyrope.ahr.chatsync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Firestore wraps values in a typed envelope ({"stringValue": ...}) rather than
 * sending bare JSON, so writing and reading a document goes through these two
 * halves. Keeping them together avoids the mismatch that rules for chat sync
 * depends on.
 */
object FirestoreValues {
    fun string(value: String) = buildJsonObject { put("stringValue", JsonPrimitive(value)) }
    fun integer(value: Long) = buildJsonObject { put("integerValue", JsonPrimitive(value.toString())) }
    fun bytes(value: ByteArray) = buildJsonObject {
        put("bytesValue", JsonPrimitive(java.util.Base64.getEncoder().encodeToString(value)))
    }
}

fun JsonObject.stringOrNull(key: String): String? = ((this[key] as? JsonObject)?.get("stringValue") as? JsonPrimitive)?.content

fun JsonObject.longOrNull(key: String): Long? = ((this[key] as? JsonObject)?.get("integerValue") as? JsonPrimitive)?.content?.toLongOrNull()

fun JsonObject.bytesOrNull(key: String): ByteArray? =
    ((this[key] as? JsonObject)?.get("bytesValue") as? JsonPrimitive)?.content?.let {
        java.util.Base64.getDecoder().decode(it)
    }
