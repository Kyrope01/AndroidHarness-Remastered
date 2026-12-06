package com.kyrope.ahr.drive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One file in Google Drive, with only the fields the sync feature needs. */
@Serializable
data class DriveFile(
    val id: String,
    val name: String? = null,
    val mimeType: String? = null,
    val size: String? = null,
)

@Serializable
private data class DriveFileList(val files: List<DriveFile> = emptyList())

/**
 * Google Drive REST v3 calls used by the sync feature. Everything the app writes
 * lives inside the single AndroidHarness folder, so with the drive.file scope
 * the app only ever sees its own files.
 */
class DriveApi(private val auth: DriveAuth) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    /** Finds a folder by exact name under [parentId], creating it when it is not there. */
    suspend fun ensureFolder(name: String, parentId: String): String =
        findFile(parentId, name)?.id ?: createFolder(name, parentId)

    suspend fun findFile(parentId: String, name: String): DriveFile? {
        val url = FILES.toHttpUrl().newBuilder()
            .addQueryParameter("q", "name = '${escape(name)}' and '$parentId' in parents and trashed = false")
            .addQueryParameter("fields", "files(id,name,mimeType,size)")
            .addQueryParameter("pageSize", "10")
            .build()
        return execute(url, null).use { response ->
            response.requireSuccessful()
            val body = response.readBody()
            val list = json.decodeFromString(DriveFileList.serializer(), body)
            list.files.firstOrNull { it.name == name }
        }
    }

    private suspend fun createFolder(name: String, parentId: String): String {
        val metadata = folderMetadata(name, parentId)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("metadata", null, metadata.toRequestBody(JSON))
            .build()
        return upload(body).id
    }

    /** Every child of a folder, folders and files alike. */
    suspend fun listChildren(folderId: String): List<DriveFile> {
        val url = FILES.toHttpUrl().newBuilder()
            .addQueryParameter("q", "'$folderId' in parents and trashed = false")
            .addQueryParameter("fields", "files(id,name,mimeType,size)")
            .addQueryParameter("pageSize", "1000")
            .build()
        return execute(url, null).use { response ->
            response.requireSuccessful()
            json.decodeFromString(DriveFileList.serializer(), response.readBody()).files
        }
    }

    /** Uploads bytes as a new file, replacing any same-named file in the folder. */
    suspend fun uploadBytes(
        folderId: String,
        name: String,
        bytes: ByteArray,
        contentType: String = APPLICATION_ZIP,
    ): DriveFile {
        findFile(folderId, name)?.let { existing -> delete(existing.id) }
        val metadata = """{"name":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(name))},"parents":["$folderId"]}"""
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("metadata", null, metadata.toRequestBody(JSON))
            .addFormDataPart("media", name, bytes.toRequestBody(contentType.toMediaType()))
            .build()
        return upload(body)
    }

    suspend fun download(fileId: String): ByteArray {
        val url = "$FILES/$fileId".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        return execute(url, null).use { response ->
            response.requireSuccessful()
            response.body?.bytes() ?: throw DriveException("Google Drive returned an empty file.")
        }
    }

    suspend fun delete(fileId: String) {
        execute("$FILES/$fileId".toHttpUrl(), "DELETE").use { }
    }

    private suspend fun upload(body: RequestBody): DriveFile {
        val url = FILES.toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", "id,name")
            .build()
        return execute(url, "POST", body).use { response ->
            response.requireSuccessful()
            val parsed = json.parseToJsonElement(response.readBody()) as? JsonObject
                ?: throw DriveException("Google Drive did not accept the upload.")
            val id = parsed["id"]?.jsonPrimitive?.content
                ?: throw DriveException("Google Drive did not accept the upload.")
            DriveFile(id)
        }
    }

    private suspend fun execute(
        url: HttpUrl,
        method: String?,
        body: RequestBody? = null,
    ): okhttp3.Response {
        var refreshed = false
        while (true) {
            val token = auth.accessToken() ?: throw DriveNotLinked()
            val builder = Request.Builder().url(url).header("Authorization", "Bearer $token")
            when (method) {
                "DELETE" -> builder.delete()
                "POST" -> builder.post(requireNotNull(body))
                null -> builder.get()
            }
            val response = withContext(Dispatchers.IO) { client.newCall(builder.build()).execute() }
            if (response.code != 401 || refreshed) return response
            // One retry after a forced refresh covers a token that expired early.
            response.close()
            refreshed = true
            auth.forceRefresh()
        }
    }

    private fun okhttp3.Response.readBody(): String =
        body?.string() ?: throw IOException("Google Drive returned an empty response.")

    /** Turns a Drive error payload into a [DriveException] that carries Google's message. */
    private fun okhttp3.Response.requireSuccessful(): okhttp3.Response {
        if (isSuccessful) return this
        val parsed = runCatching { json.parseToJsonElement(readBody()) as? JsonObject }.getOrNull()
        val nested = parsed?.get("error") as? JsonObject
        val message = (nested?.get("message") as? JsonPrimitive)?.content
            ?: (parsed?.get("error_description") as? JsonPrimitive)?.content
            ?: "Google Drive request failed (HTTP $code)."
        throw DriveException(message)
    }

    private fun folderMetadata(name: String, parentId: String): String =
        """{"name":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(name))},""" +
            """"mimeType":"application/vnd.google-apps.folder","parents":["$parentId"]}"""

    private fun escape(name: String): String = name.replace("\\", "\\\\").replace("'", "\\'")

    companion object {
        private const val FILES = "https://www.googleapis.com/drive/v3/files"
        private const val APPLICATION_ZIP = "application/zip"
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}