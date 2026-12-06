package com.kyrope.ahr.chatsync

import com.kyrope.ahr.data.BackupSession
import com.kyrope.ahr.data.ChatBackupArchive
import com.kyrope.ahr.data.ChatBackupManager
import com.kyrope.ahr.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream

/**
 * Anonymous, code-linked chat sync. Each device has its own Firebase identity;
 * the first device makes a group and a short code adds exactly one more device to
 * it. Chats then move between the devices that share the group whenever a reply
 * finishes or the app opens, and nothing local is ever deleted.
 */
class ChatSyncManager(
    private val api: FirebaseSyncApi,
    private val chatBackup: ChatBackupManager,
    private val settings: SettingsRepository,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(ChatSyncStatus(phase = ChatSyncPhase.DISABLED, linked = api.groupId != null))
    val state: StateFlow<ChatSyncStatus> = _state.asStateFlow()

    val configured get() = api.configured
    val linked get() = api.groupId != null

    suspend fun enable() {
        if (!api.configured) return
        _state.value = _state.value.copy(busy = true, error = null, phase = ChatSyncPhase.SYNCING)
        try {
            api.enable()
            settings.setChatSyncEnabled(true)
            _state.value = _state.value.copy(phase = ChatSyncPhase.READY)
            syncNow()
        } catch (e: Exception) {
            _state.value = _state.value.copy(phase = ChatSyncPhase.ERROR, error = e.message)
            throw e
        } finally {
            _state.value = _state.value.copy(busy = false)
        }
    }

    suspend fun disable() {
        api.disable()
        settings.setChatSyncEnabled(false)
        settings.setChatSyncPendingUploads(emptySet())
        _state.value = ChatSyncStatus()
    }

    /** Starts a group on this device and returns the code to share. */
    suspend fun createLinkCode(): String {
        _state.value = _state.value.copy(linking = true, error = null)
        return try {
            val code = api.startLinking()
            _state.value = _state.value.copy(
                phase = ChatSyncPhase.READY,
                linked = true,
                code = code,
                codeExpiresAt = System.currentTimeMillis() + DeviceLinkCodec.CODE_LIFETIME_MS,
            )
            settings.setChatSyncEnabled(true)
            code
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = e.message)
            throw e
        } finally {
            _state.value = _state.value.copy(linking = false)
        }
    }

    /** Joins the group a code points at, then pulls that group's chats. */
    suspend fun linkWithCode(code: String) {
        _state.value = _state.value.copy(linking = true, error = null)
        try {
            api.linkWithCode(code)
            _state.value = _state.value.copy(phase = ChatSyncPhase.READY, linked = true, code = null)
            settings.setChatSyncEnabled(true)
            syncNow()
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = e.message)
            throw e
        } finally {
            _state.value = _state.value.copy(linking = false)
        }
    }

    suspend fun syncOnAppOpen() {
        if (!linked || !settings.settings.first().chatSyncEnabled) return
        runCatching { syncNow() }
    }

    suspend fun onChatTurnFinished(sessionId: String) {
        if (!linked || !settings.settings.first().chatSyncEnabled) return
        runCatching {
            mutex.withLock {
                val info = chatBackup.chatsForExport().firstOrNull { it.id == sessionId } ?: return@withLock
                api.uploadChat(sessionId, info.updatedAt, archive(sessionId))
            }
        }.onFailure {
            val pending = settings.settings.first().chatSyncPendingUploads
            if (sessionId !in pending) settings.setChatSyncPendingUploads(pending + sessionId)
        }
    }

    suspend fun syncNow() = mutex.withLock {
        if (!linked || !settings.settings.first().chatSyncEnabled) return
        _state.value = _state.value.copy(busy = true, phase = ChatSyncPhase.SYNCING, error = null)
        try {
            val local = chatBackup.chatsForExport().associateBy { it.id }
            val remote = api.listChatDocuments().associateBy { it.id }
            var uploaded = 0
            var downloaded = 0
            for ((id, info) in local) {
                if (ChatSyncPlanner.needsUpload(info.updatedAt, remote[id])) {
                    api.uploadChat(id, info.updatedAt, archive(id))
                    uploaded++
                }
            }
            for ((id, document) in remote) {
                val info = local[id]
                if (document.archive != null && (info == null || document.updatedAt > info.updatedAt)) {
                    if (restore(document.archive)) downloaded++
                }
            }
            settings.setChatSyncPendingUploads(emptySet())
            settings.setChatSyncLastSynced(System.currentTimeMillis())
            _state.value = _state.value.copy(phase = ChatSyncPhase.DONE, uploaded = uploaded, downloaded = downloaded)
        } catch (e: Exception) {
            _state.value = _state.value.copy(phase = ChatSyncPhase.ERROR, error = e.message)
            throw e
        } finally {
            _state.value = _state.value.copy(busy = false)
        }
    }

    private suspend fun archive(id: String): ByteArray = chatBackup.archiveBytes(
        ChatBackupManager.ExportOptions(chatIds = setOf(id), memories = false, snippets = false),
    )

    private suspend fun restore(bytes: ByteArray): Boolean {
        var session: BackupSession? = null
        val images = mutableMapOf<String, ByteArray>()
        ChatBackupArchive.read(bytes.inputStream(), object : ChatBackupArchive.Visitor {
            override suspend fun chat(incoming: BackupSession) { session = incoming }
            override suspend fun image(name: String, original: Boolean, input: InputStream) {
                images[if (original) "originals/$name" else name] = input.readBytes()
            }
        })
        return chatBackup.restoreRemoteSession(session ?: return false, images)
    }
}
