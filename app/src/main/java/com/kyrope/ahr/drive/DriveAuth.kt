package com.kyrope.ahr.drive

import android.util.Log
import com.kyrope.ahr.BuildConfig
import com.kyrope.ahr.data.KeyStoreManager
import com.kyrope.ahr.ui.common.openOAuthBrowser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google sign-in state, exactly as the Google Drive & Sync settings screen shows it.
 * Tokens themselves never leave [DriveAuth]; the screen only reads this.
 */
data class DriveAuthState(
    val linked: Boolean = false,
    val email: String? = null,
    val signingIn: Boolean = false,
    val error: String? = null,
)

/**
 * The parts of the Google OAuth loopback flow that carry no Android types, so the
 * tricky bits (PKCE, state checks, callback parsing) stay unit-testable.
 */
object DriveOAuth {
    const val AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    const val USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"

    /** A fresh PKCE verifier: high-entropy, URL-safe, no padding. */
    fun newVerifier(): String {
        val bytes = ByteArray(48)
        java.security.SecureRandom().nextBytes(bytes)
        return base64Url(bytes)
    }

    fun challenge(verifier: String): String =
        base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    fun authorizeUrl(clientId: String, redirectUri: String, state: String, verifier: String): String =
        "$AUTHORIZE_URL?client_id=${url(clientId)}" +
            "&redirect_uri=${url(redirectUri)}" +
            "&response_type=code" +
            "&scope=${url("$SCOPE openid email")}" +
            "&state=${url(state)}" +
            "&code_challenge=${url(challenge(verifier))}" +
            "&code_challenge_method=S256" +
            "&access_type=offline" +
            "&prompt=consent"

    /**
     * Reads the code out of the loopback redirect's query string, refusing
     * anything whose state is missing, duplicated or different from ours.
     */
    fun parseCallback(query: String, expectedState: String): Result<String> {
        val params = query.split('&').mapNotNull { part ->
            if (part.isBlank()) null
            else {
                val key = part.substringBefore('=')
                val value = part.substringAfter('=', "")
                key to java.net.URLDecoder.decode(value, "UTF-8")
            }
        }
        val states = params.filter { it.first == "state" }
        if (states.size != 1 || states[0].second != expectedState) {
            return Result.failure(IOException("Invalid sign-in response. Please try again."))
        }
        val error = params.firstOrNull { it.first == "error" }?.second
        if (error != null) {
            return Result.failure(
                if (error == "access_denied") IOException("Google sign-in was cancelled.")
                else IOException("Google sign-in failed: $error"),
            )
        }
        val codes = params.filter { it.first == "code" }
        val code = codes.singleOrNull()?.second?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IOException("Sign-in did not return a code."))
        return Result.success(code)
    }

    private fun base64Url(bytes: ByteArray): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun url(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")
}

/** A loopback-only receiver for the Google redirect; invalid callbacks never end the attempt. */
internal class DriveLoopback : AutoCloseable {
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 1000 }
    val redirectUri: String = "http://127.0.0.1:${server.localPort}"
    override fun close() = server.close()

    suspend fun receive(expectedState: String): String = withContext(Dispatchers.IO) {
        while (true) {
            currentCoroutineContext().ensureActive()
            val socket = try { server.accept() } catch (_: SocketTimeoutException) { continue }
            socket.use {
                it.soTimeout = 3000
                try {
                    val input = it.getInputStream()
                    val line = StringBuilder()
                    while (line.length < 8192) {
                        val ch = input.read()
                        if (ch == -1 || ch == 10) break
                        line.append(ch.toChar())
                    }
                    val parts = line.toString().trim().split(' ')
                    val target = parts.getOrNull(1).orEmpty()
                    val query = target.substringAfter('?', "")
                    val result = if (parts.getOrNull(0) == "GET") {
                        DriveOAuth.parseCallback(query, expectedState)
                    } else null
                    val settled = result?.isSuccess == true || result?.isFailure == true
                    val body = if (settled) {
                        "<h2>Return to AndroidHarness</h2><p>The app is finishing your Google Drive connection.</p>"
                    } else {
                        "<h2>Invalid sign-in response</h2><p>Please return to AndroidHarness and try again.</p>"
                    }
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    it.getOutputStream().write(
                        ("HTTP/1.1 ${if (settled) "200 OK" else "400 Bad Request"}\r\n" +
                            "Content-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
                            "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray() + bytes,
                    )
                    result?.getOrNull()?.let { code -> return@withContext code }
                    result?.exceptionOrNull()?.let { throw it }
                } catch (_: IOException) { /* Retry a malformed or stalled connection. */ }
            }
        }
        @Suppress("UNREACHABLE_CODE") error("Sign-in stopped.")
    }
}

/** Thrown when a Drive call needs a linked account but none exists. */
class DriveNotLinked : IOException("Google Drive is not linked.")

/** A Drive call that Google refused, with Google's own message where there is one. */
class DriveException(message: String, val code: String? = null) : IOException(message)

@Serializable
private data class StoredTokens(
    val accessToken: String = "",
    val refreshToken: String? = null,
    val expiresAt: Long = 0,
    val email: String? = null,
)

/**
 * Google account connection for the Drive & Sync feature: loopback PKCE sign-in in a
 * Custom Tab, refresh tokens, and credentials sealed in the app's KeyStore-backed
 * prefs. Everything that touches the network runs on [Dispatchers.IO].
 */
class DriveAuth(
    private val context: android.content.Context,
    private val keys: KeyStoreManager,
    private val clientId: String = BuildConfig.DRIVE_CLIENT_ID,
    private val clientSecret: String = BuildConfig.DRIVE_CLIENT_SECRET,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow(DriveAuthState())
    val state: StateFlow<DriveAuthState> = _state.asStateFlow()

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshLock = Mutex()
    private var signInJob: Job? = null
    private var loopback: DriveLoopback? = null

    val configured: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()
    val linked: Boolean get() = _state.value.linked

    init {
        val stored = readTokens()
        _state.value = DriveAuthState(
            linked = stored?.refreshToken != null,
            email = stored?.email,
        )
    }

    fun startSignIn() {
        if (_state.value.signingIn) return
        if (!configured) {
            _state.value = DriveAuthState(error = "This build has no Google Drive client configured.")
            return
        }
        _state.value = _state.value.copy(signingIn = true, error = null)
        signInJob = scope.launch {
            var receiver: DriveLoopback? = null
            try {
                withTimeout(SIGN_IN_TIMEOUT_MS) {
                    val verifier = DriveOAuth.newVerifier()
                    val state = DriveOAuth.newVerifier()
                    receiver = DriveLoopback().also { loopback = it }
                    val redirectUri = receiver.redirectUri
                    openOAuthBrowser(
                        context,
                        android.net.Uri.parse(DriveOAuth.authorizeUrl(clientId, redirectUri, state, verifier)),
                    )
                    val code = receiver.receive(state)
                    val tokens = tokenRequest(
                        FormBody.Builder()
                            .add("grant_type", "authorization_code")
                            .add("code", code)
                            .add("client_id", clientId)
                            .add("client_secret", clientSecret)
                            .add("redirect_uri", redirectUri)
                            .add("code_verifier", verifier)
                            .build(),
                    )
                    val email = fetchEmail(tokens.accessToken)
                    writeTokens(
                        StoredTokens(
                            accessToken = tokens.accessToken,
                            refreshToken = tokens.refreshToken,
                            expiresAt = System.currentTimeMillis() + tokens.expiresIn * 1000,
                            email = email,
                        ),
                    )
                    _state.value = DriveAuthState(linked = true, email = email)
                }
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                _state.value = _state.value.copy(signingIn = false, error = "Google sign-in timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w("DriveAuth", "sign-in failed", e)
                _state.value = _state.value.copy(signingIn = false, error = e.message ?: "Google sign-in failed.")
            } finally {
                receiver?.close()
                if (loopback === receiver) loopback = null
                signInJob = null
                _state.value = _state.value.copy(signingIn = false)
            }
        }
    }

    fun cancelSignIn() {
        signInJob?.cancel()
        runCatching { loopback?.close() }
        loopback = null
        signInJob = null
        _state.value = _state.value.copy(signingIn = false)
    }

    fun signOut() {
        cancelSignIn()
        keys.removeLocalSecret(TOKENS_SLOT)
        _state.value = DriveAuthState()
    }

    /**
     * A valid access token, refreshing first when the stored one is close to
     * expiring. Returns null when no account is linked.
     */
    suspend fun accessToken(): String? {
        val stored = readTokens() ?: return null
        val refresh = stored.refreshToken ?: return null
        if (System.currentTimeMillis() + REFRESH_MARGIN_MS < stored.expiresAt && stored.accessToken.isNotBlank()) {
            return stored.accessToken
        }
        return refreshLock.withLock {
            val current = readTokens() ?: return@withLock null
            val token = current.refreshToken ?: return@withLock null
            if (System.currentTimeMillis() + REFRESH_MARGIN_MS < current.expiresAt && current.accessToken.isNotBlank()) {
                return@withLock current.accessToken
            }
            try {
                val response = tokenRequest(
                    FormBody.Builder()
                        .add("grant_type", "refresh_token")
                        .add("refresh_token", token)
                        .add("client_id", clientId)
                        .add("client_secret", clientSecret)
                        .build(),
                )
                writeTokens(
                    current.copy(
                        accessToken = response.accessToken,
                        refreshToken = response.refreshToken ?: token,
                        expiresAt = System.currentTimeMillis() + response.expiresIn * 1000,
                    ),
                )
                response.accessToken
            } catch (e: Exception) {
                // A revoked grant (password change, account access removed) can never recover.
                if (e is DriveException && e.code == "invalid_grant") {
                    Log.w("DriveAuth", "refresh token revoked; unlinking", e)
                    signOut()
                }
                throw e
            }
        }
    }

    /** Drops the cached expiry so the next [accessToken] refreshes over the network. */
    suspend fun forceRefresh() {
        val stored = readTokens() ?: return
        writeTokens(stored.copy(accessToken = "", expiresAt = 0))
    }

    private suspend fun fetchEmail(accessToken: String): String? = try {
        val request = Request.Builder().url(DriveOAuth.USERINFO_URL)
            .header("Authorization", "Bearer $accessToken").build()
        execute(request) { body ->
            json.parseToJsonElement(body).let { it as? JsonObject }?.get("email")?.jsonPrimitive?.content
        }
    } catch (_: Exception) { null }

    private suspend fun tokenRequest(body: FormBody): TokenResponse {
        val request = Request.Builder().url(DriveOAuth.TOKEN_URL).post(body).build()
        return execute(request) { raw ->
            val parsed = json.parseToJsonElement(raw) as? JsonObject
                ?: throw DriveException("Google sign-in failed. Please try again.")
            val error = (parsed["error"] as? JsonPrimitive)?.content
            if (error != null) throw DriveException(error)
            TokenResponse(
                accessToken = parsed["access_token"]?.jsonPrimitive?.content.orEmpty(),
                refreshToken = parsed["refresh_token"]?.jsonPrimitive?.content,
                expiresIn = parsed["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 3600L,
            )
        }
    }

    private suspend fun <T> execute(request: Request, parse: (String) -> T): T = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val body = it.body?.string().orEmpty()
                        if (!it.isSuccessful) {
                            val parsed = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                            val code = (parsed?.get("error") as? JsonPrimitive)?.content
                            val message = (parsed?.get("error_description") as? JsonPrimitive)?.content
                                ?: code
                                ?: "Google Drive request failed (HTTP ${it.code})."
                            if (continuation.isActive) continuation.resumeWithException(DriveException(message, code))
                            return
                        }
                        try {
                            if (continuation.isActive) continuation.resume(parse(body))
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                        }
                    }
                }
            })
        }
    }

    private fun readTokens(): StoredTokens? {
        val raw = keys.localSecret(TOKENS_SLOT) ?: return null
        return runCatching { json.decodeFromString(StoredTokens.serializer(), raw) }.getOrNull()
    }

    private fun writeTokens(tokens: StoredTokens) {
        keys.putLocalSecret(TOKENS_SLOT, json.encodeToString(StoredTokens.serializer(), tokens))
    }

    private data class TokenResponse(
        val accessToken: String,
        val refreshToken: String?,
        val expiresIn: Long,
    )

    companion object {
        private const val TOKENS_SLOT = "drive_account"
        private const val SIGN_IN_TIMEOUT_MS = 5L * 60L * 1000L
        private const val REFRESH_MARGIN_MS = 60_000L

        /** True when this build embeds a Google OAuth desktop client. */
        fun isConfigured(): Boolean =
            BuildConfig.DRIVE_CLIENT_ID.isNotBlank() && BuildConfig.DRIVE_CLIENT_SECRET.isNotBlank()
    }
}