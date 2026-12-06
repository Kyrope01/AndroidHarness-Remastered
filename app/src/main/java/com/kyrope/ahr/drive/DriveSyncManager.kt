package com.kyrope.ahr.drive

import com.kyrope.ahr.data.BackupChatInfo
import com.kyrope.ahr.data.BackupSession
import com.kyrope.ahr.data.ChatBackupArchive
import com.kyrope.ahr.data.ChatBackupManager
import com.kyrope.ahr.data.SettingsRepository
import com.kyrope.ahr.workspace.WorkspaceFs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream

/** What the last sync did, for the settings screen and any screen that shows Drive state. */
enum class DrivePhase { IDLE, SYNCING, DONE, NOT_LINKED, ERROR }

data class DriveSyncStatus(
    val phase: DrivePhase = DrivePhase.IDLE,
    val progress: String = "",
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val failed: Int = 0,
    val error: String? = null,
) {
    val busy: Boolean get() = phase == DrivePhase.SYNCING
}

sealed class DriveSyncOutcome {
    data object NotLinked : DriveSyncOutcome()
    data class Done(val uploaded: Int, val downloaded: Int, val failed: Int) : DriveSyncOutcome()
}

/**
 * Keeps chats in sync between this phone and the single AndroidHarness folder in
 * Google Drive: pulls chats the phone does not have, replaces ones the other
 * device changed later, pushes local changes, and never deletes anything.
 * Chats ride one zip archive each under AndroidHarness/chats/<session id>.zip,
 * with a small <session id>.json next to it holding the last-changed timestamp.
 */
class DriveSyncManager(
    val auth: DriveAuth,
    private val chatBackup: ChatBackupManager,
    private val settings: SettingsRepository,
) {
    private val api = DriveApi(auth)
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val _status = MutableStateFlow(DriveSyncStatus())
    val status: StateFlow<DriveSyncStatus> = _status.asStateFlow()

    val linked: Boolean get() = auth.linked

    /**
     * A full chat sync: push local chats the folder is missing or behind on (plus
     * anything an earlier failed round left behind), and pull the rest. Chats that
     * cannot be reached are retried on the next sync.
     */
    suspend fun syncChats(): DriveSyncOutcome = mutex.withLock {
        if (!auth.linked) {
            _status.value = DriveSyncStatus(phase = DrivePhase.NOT_LINKED)
            return DriveSyncOutcome.NotLinked
        }
        _status.value = _status.value.copy(phase = DrivePhase.SYNCING, error = null, progress = "")
        try {
            val chatsId = chatsFolderId()
            val local = chatBackup.chatsForExport()
            val localById = local.associateBy { it.id }
            val remote = api.listChildren(chatsId)
            val zipIds = mutableMapOf<String, String>()
            val metaIds = mutableMapOf<String, String>()
            remote.forEach { file ->
                val id = DriveSyncPlanner.sessionIdFromFileName(file.name) ?: return@forEach
                when (file.name?.substringAfterLast('.')) {
                    "zip" -> zipIds[id] = file.id
                    "json" -> metaIds[id] = file.id
                }
            }
            val pending = settings.settings.first().drivePendingChatUploads
            val metas = mutableMapOf<String, DriveChatRecord>()
            localById.keys.filter { it in metaIds }.forEach { id ->
                runCatching {
                    metas[id] = json.decodeFromString(
                        DriveChatRecord.serializer(),
                        String(api.download(metaIds.getValue(id))),
                    )
                }
            }
            fun actionOf(id: String) = DriveSyncPlanner.chatAction(localById[id]?.updatedAt, metas[id])
            val toUpload = (localById.keys.filter { actionOf(it) == DriveChatAction.UPLOAD } +
                pending.filter { it in localById && actionOf(it) != DriveChatAction.DOWNLOAD }).distinct()
            val toDownload = (zipIds.keys - toUpload.toSet()).filter { id ->
                id !in localById || actionOf(id) == DriveChatAction.DOWNLOAD
            }
            var uploaded = 0
            var downloaded = 0
            val failed = mutableSetOf<String>()
            for (id in toUpload) {
                _status.value = _status.value.copy(progress = localById[id]?.title.orEmpty())
                if (uploadChat(chatsId, id, localById.getValue(id))) uploaded++ else failed += id
            }
            for (id in toDownload) {
                if (pullChat(zipIds.getValue(id))) downloaded++ else failed += id
            }
            settings.setDrivePendingChatUploads(failed.filter { it in localById || it in pending }.toSet())
            val outcome = DriveSyncOutcome.Done(uploaded, downloaded, failed.size)
            _status.value = DriveSyncStatus(
                phase = if (failed.isEmpty()) DrivePhase.DONE else DrivePhase.ERROR,
                uploaded = uploaded, downloaded = downloaded, failed = failed.size,
                error = if (failed.isEmpty()) null else "Could not sync ${failed.size} chat(s); they will be retried.",
            )
            if (failed.isEmpty()) settings.setDriveLastChatSync(System.currentTimeMillis())
            outcome
        } catch (e: Exception) {
            if (e is DriveNotLinked) {
                _status.value = DriveSyncStatus(phase = DrivePhase.NOT_LINKED)
                return DriveSyncOutcome.NotLinked
            }
            _status.value = DriveSyncStatus(phase = DrivePhase.ERROR, error = e.message ?: "Google Drive sync failed.")
            throw e
        }
    }

    /**
     * Called when a chat turn finishes: uploads just that chat, and leaves it in
     * the pending set when the upload cannot reach Google, so the next sync retries.
     */
    suspend fun onChatTurnFinished(sessionId: String) {
        if (!auth.linked) return
        if (!settings.settings.first().syncChatsToDrive) return
        runCatching {
            mutex.withLock {
                if (!auth.linked) return@withLock
                val chatsId = chatsFolderId()
                val info = chatBackup.chatsForExport().firstOrNull { it.id == sessionId } ?: return@withLock
                check(uploadChat(chatsId, sessionId, info)) { "upload failed" }
            }
        }.onFailure {
            val pending = settings.settings.first().drivePendingChatUploads
            if (sessionId !in pending) settings.setDrivePendingChatUploads(pending + sessionId)
        }
    }

    /** App-open entry point: syncs only when the user turned chat sync on. */
    suspend fun syncOnAppOpen() {
        if (!auth.linked) return
        if (!settings.settings.first().syncChatsToDrive) return
        runCatching { syncChats() }
    }

    /**
     * Copies a workspace into AndroidHarness/workspaces/<name>/, folder structure
     * and all. Files the app cannot read are skipped rather than failing the copy.
     */
    suspend fun uploadWorkspace(
        name: String,
        fs: WorkspaceFs,
        onProgress: (done: Int, total: Int, label: String) -> Unit,
    ): Int {
        val rootId = api.ensureFolder(ROOT_FOLDER, "root")
        val workspacesId = api.ensureFolder(WORKSPACES_FOLDER, rootId)
        val target = api.ensureFolder(safeName(name), workspacesId)
        val relPaths = runCatching {
            fs.walk("/").filter { it.isFile }.map { it.relPath }.filter { it != "." && it.isNotBlank() }.toList()
        }.getOrElse { emptyList() }
        var done = 0
        onProgress(0, relPaths.size, "")
        for (relPath in relPaths) {
            val bytes = runCatching {
                fs.resolve(relPath).let { node -> if (node.isFile) node.openInputStream()?.use { it.readBytes() } else null }
            }.getOrNull()?.takeIf { it.isNotEmpty() } ?: continue
            val segments = relPath.split('/', '\\').filter { it.isNotBlank() }
            var folderId = target
            for (segment in segments.dropLast(1)) folderId = api.ensureFolder(safeName(segment), folderId)
            api.uploadBytes(folderId, safeName(segments.last()), bytes)
            done++
            onProgress(done, relPaths.size, relPath)
        }
        return done
    }

    private suspend fun chatsFolderId(): String =
        api.ensureFolder(CHATS_FOLDER, api.ensureFolder(ROOT_FOLDER, "root"))

    private suspend fun uploadChat(chatsId: String, sessionId: String, info: BackupChatInfo): Boolean = runCatching {
        val bytes = chatBackup.archiveBytes(
            ChatBackupManager.ExportOptions(chatIds = setOf(sessionId), memories = false, snippets = false),
        )
        api.uploadBytes(chatsId, DriveSyncPlanner.chatFileName(sessionId), bytes)
        val meta = DriveChatRecord(id = sessionId, updatedAt = info.updatedAt, title = info.title)
        api.uploadBytes(
            chatsId,
            DriveSyncPlanner.chatRecordFileName(sessionId),
            json.encodeToString(DriveChatRecord.serializer(), meta).toByteArray(Charsets.UTF_8),
            "application/json",
        )
        true
    }.getOrDefault(false)

    private suspend fun pullChat(zipFileId: String): Boolean {
        val bytes = api.download(zipFileId)
        var session: BackupSession? = null
        val images = mutableMapOf<String, ByteArray>()
        ChatBackupArchive.read(bytes.inputStream(), object : ChatBackupArchive.Visitor {
            override suspend fun chat(incoming: BackupSession) { session = incoming }
            override suspend fun image(name: String, original: Boolean, input: InputStream) {
                images[if (original) "originals/$name" else name] = input.readBytes()
            }
        })
        val incoming = session ?: return false
        return chatBackup.restoreRemoteSession(incoming, images)
    }

    private fun safeName(name: String): String =
        name.trim().replace(Regex("[^A-Za-z0-9-_. ]"), "_").take(100).ifBlank { "unnamed" }

    companion object {
        const val ROOT_FOLDER = "AndroidHarness"
        const val CHATS_FOLDER = "chats"
        const val WORKSPACES_FOLDER = "workspaces"
    }
}