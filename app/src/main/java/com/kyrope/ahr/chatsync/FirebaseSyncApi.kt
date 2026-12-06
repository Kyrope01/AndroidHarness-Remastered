package com.kyrope.ahr.chatsync

import com.kyrope.ahr.data.KeyStoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class FirebaseNotConfigured : IOException("Chat sync is not configured in this build.")
class FirebaseSyncError(message: String) : IOException(message)

/** A chat document in Firestore, unwrapped from its typed JSON fields. */
data class FirebaseChatDocument(
    val id: String,
    val updatedAt: Long,
    val archive: ByteArray?,
)

/**
 * Minimal Firebase REST client for chat sync. No Play Services, Firebase SDK or
 * user-visible account is involved: anonymous Auth issues a refresh token per
 * device, and Firestore rules keep every chat readable and writable only inside
 * the group that device linked to. See firestore.rules for the rules themselves.
 */
class FirebaseSyncApi(
    private val webApiKey: String,
    private val projectId: String,
    private val keys: KeyStoreManager,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    val configured get() = webApiKey.isNotBlank() && projectId.isNotBlank()
    val enabled get() = keys.localSecret(SESSION_SLOT) != null
    val groupId: String? get() = keys.localSecret(GROUP_SLOT)

    /** Anonymous sign-in; calling it again on a linked device changes nothing. */
    suspend fun enable() = lock.withLock { signUpIfNeeded() }

    suspend fun disable() = lock.withLock {
        keys.removeLocalSecret(SESSION_SLOT)
        keys.removeLocalSecret(GROUP_SLOT)
    }

    /**
     * Creates a private group for this device and a single-use code that adds
     * exactly one other device to it.
     */
    suspend fun startLinking(codeLifetimeMs: Long = DeviceLinkCodec.CODE_LIFETIME_MS): String = lock.withLock {
        ensureConfigured()
        signUpIfNeeded()
        val uid = currentSession().uid
        val groupId = DeviceLinkCodec.newGroupId()
        val code = DeviceLinkCodec.newCode()
        val token = accessTokenLocked()
        firestore("PATCH", "groups/$groupId", groupFields(uid), token)
        firestore("PATCH", "groups/$groupId/members/$uid", buildJsonObject {
            put("fields", buildJsonObject { put("joinedAt", FirestoreValues.integer(nowSeconds())) })
        }, token)
        firestore("PATCH", "linkCodes/${DeviceLinkCodec.hash(code)}", buildJsonObject {
            put("fields", buildJsonObject {
                put("groupId", FirestoreValues.string(groupId))
                put("createdBy", FirestoreValues.string(uid))
                put("expiresAt", FirestoreValues.integer((System.currentTimeMillis() + codeLifetimeMs) / 1000))
            })
        }, token)
        code
    }

    /** Exchanges a code for membership of the group it points at. */
    suspend fun linkWithCode(code: String) = lock.withLock {
        ensureConfigured()
        signUpIfNeeded()
        val uid = currentSession().uid
        val token = accessTokenLocked()
        val hash = DeviceLinkCodec.hash(code)
        val claim = firestore("GET", "linkCodes/$hash", null, token).fieldsOrNull()
            ?: throw FirebaseSyncError("That code does not work. Check it, or make a new one.")
        val expiresAt = claim.longOrNull("expiresAt") ?: 0L
        if (DeviceLinkCodec.isExpired(expiresAt, System.currentTimeMillis())) {
            firestore("DELETE", "linkCodes/$hash", null, token)
            throw FirebaseSyncError("That code has expired. Make a new one.")
        }
        val groupId = claim.stringOrNull("groupId")
            ?: throw FirebaseSyncError("That code does not work. Check it, or make a new one.")
        // Joining the group is what makes its chats readable, so the code burns.
        firestore("PATCH", "groups/$groupId/members/$uid", buildJsonObject {
            put("fields", buildJsonObject { put("joinedAt", FirestoreValues.integer(nowSeconds())) })
        }, token)
        firestore("DELETE", "linkCodes/$hash", null, token)
        keys.putLocalSecret(GROUP_SLOT, groupId)
    }

    suspend fun uploadChat(id: String, updatedAt: Long, archive: ByteArray) {
        val fields = buildJsonObject {
            put("updatedAt", FirestoreValues.integer(updatedAt))
            keys.localSecret(DEVICE_SLOT)?.let { put("source", FirestoreValues.string(it)) }
            put("archive", FirestoreValues.bytes(archive))
        }
        firestore("PATCH", "groups/${groupIdOrThrow()}/chats/$id", buildJsonObject { put("fields", fields) }, accessToken())
    }

    /** Every chat in the group, one page at a time. */
    suspend fun listChatDocuments(): List<FirebaseChatDocument> {
        val documents = mutableListOf<FirebaseChatDocument>()
        var pageToken: String? = null
        do {
            val response = firestore("GET", "groups/${groupIdOrThrow()}/chats", null, accessToken(), pageToken = pageToken)
            response["documents"]?.let { documents_ ->
                (documents_ as? kotlinx.serialization.json.JsonArray)?.forEach { entry ->
                    val document = entry as JsonObject
                    val fields = document.fieldsOrNull()
                    documents += FirebaseChatDocument(
                        id = document.stringOrNull("name")?.substringAfterLast('/') ?: return@forEach,
                        updatedAt = fields?.longOrNull("updatedAt") ?: 0L,
                        archive = fields?.bytesOrNull("archive"),
                    )
                }
            }
            pageToken = (response["nextPageToken"] as? JsonPrimitive)?.content
        } while (pageToken != null)
        return documents
    }

    private fun groupIdOrThrow(): String = keys.localSecret(GROUP_SLOT)
        ?: throw FirebaseSyncError("Link this device before syncing chats.")

    private fun groupFields(uid: String) = buildJsonObject {
        put("fields", buildJsonObject { put("ownerUid", FirestoreValues.string(uid)) })
    }

    private suspend fun signUpIfNeeded() {
        ensureConfigured()
        if (enabled) return
        val response = postJson(
            "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$webApiKey",
            buildJsonObject { put("returnSecureToken", JsonPrimitive(true)) },
            token = null,
        )
        writeSession(
            Session(
                idToken = response.string("idToken"),
                refreshToken = response.string("refreshToken"),
                uid = response.string("localId"),
                expiresAt = System.currentTimeMillis() + response.string("expiresIn").toLong() * 1000,
            ),
        )
    }

    private suspend fun accessToken(): String = lock.withLock { accessTokenLocked() }

    /** Token for a caller that already holds [lock]; never takes the lock again. */
    private suspend fun accessTokenForLockedCaller(): String {
        ensureConfigured()
        signUpIfNeeded()
        return accessTokenLocked()
    }

    private suspend fun accessTokenLocked(): String {
        ensureConfigured()
        signUpIfNeeded()
        val session = currentSession()
        if (System.currentTimeMillis() + 60_000 < session.expiresAt) return session.idToken
        val response = form(
            "https://securetoken.googleapis.com/v1/token?key=$webApiKey",
            okhttp3.FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", session.refreshToken)
                .build(),
        )
        val updated = session.copy(
            idToken = response.string("id_token"),
            refreshToken = response.string("refresh_token"),
            uid = response.string("user_id"),
            expiresAt = System.currentTimeMillis() + response.string("expires_in").toLong() * 1000,
        )
        writeSession(updated)
        return updated.idToken
    }

    private suspend fun firestore(
        method: String,
        path: String,
        body: JsonObject?,
        token: String,
        pageToken: String? = null,
    ): JsonObject {
        ensureConfigured()
        var url = "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/$path"
        if (pageToken != null) url += (if ('?' in url) '&' else '?') + "pageToken=$pageToken"
        val builder = Request.Builder().url(url).header("Authorization", "Bearer $token")
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            else -> builder.patch(requireNotNull(body).toString().toRequestBody(JSON))
        }
        return execute(builder.build())
    }

    private suspend fun postJson(url: String, body: JsonObject, token: String?): JsonObject {
        val builder = Request.Builder().url(url).post(body.toString().toRequestBody(JSON))
        if (token != null) builder.header("Authorization", "Bearer $token")
        return execute(builder.build())
    }

    private suspend fun form(url: String, body: okhttp3.FormBody): JsonObject =
        execute(Request.Builder().url(url).post(body).build())

    private suspend fun execute(request: Request): JsonObject = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    (json.parseToJsonElement(body) as? JsonObject)?.obj("error")?.string("message")
                }.getOrNull() ?: "Chat sync failed (HTTP ${response.code})."
                throw FirebaseSyncError(message)
            }
            if (body.isBlank()) JsonObject(emptyMap())
            else (json.parseToJsonElement(body) as? JsonObject)
                ?: throw FirebaseSyncError("Firebase returned an unexpected response.")
        }
    }

    private fun currentSession(): Session = keys.localSecret(SESSION_SLOT)?.let {
        json.decodeFromString(Session.serializer(), it)
    } ?: throw FirebaseSyncError("Enable chat sync first.")

    private fun writeSession(session: Session) {
        keys.putLocalSecret(SESSION_SLOT, json.encodeToString(Session.serializer(), session))
    }

    private fun ensureConfigured() {
        if (!configured) throw FirebaseNotConfigured()
    }

    private fun nowSeconds() = System.currentTimeMillis() / 1000

    @Serializable
    private data class Session(val idToken: String, val refreshToken: String, val uid: String, val expiresAt: Long)

    companion object {
        private const val SESSION_SLOT = "firebase_chat_sync_session"
        private const val GROUP_SLOT = "firebase_chat_sync_group"
        private const val DEVICE_SLOT = "firebase_chat_sync_device"
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

private fun JsonObject.string(key: String): String = (this[key] as? JsonPrimitive)?.content
    ?: throw FirebaseSyncError("Firebase returned an unexpected response.")

private fun JsonObject.obj(key: String): JsonObject =
    (this[key] as? JsonObject) ?: throw FirebaseSyncError("Firebase returned an unexpected response.")

private fun JsonObject.fieldsOrNull(): JsonObject? = (this["fields"] as? JsonObject)
