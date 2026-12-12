package com.chatposter.sync

import com.chatposter.db.ChatPosterRepository
import com.chatposter.i18n.AppLocalization

/**
 * Platform abstraction for reading/writing `sync_data.json`
 * (e.g., inside Google Drive folder on Desktop or via Android SAF Google Drive picker).
 */
interface SyncFileStorage {
    fun currentLocationLabel(): String?
    fun chooseExistingFile(onChosen: (Result<String>) -> Unit)
    fun createNewFile(onCreated: (Result<String>) -> Unit)
    fun readJson(): Result<String?>
    fun writeJson(content: String): Result<Unit>
}

object SyncCoordinator {

    fun syncNow(
        repository: ChatPosterRepository,
        storage: SyncFileStorage,
    ): Result<String> = runCatching {
        val local = repository.exportSyncSnapshot()
        val remoteRaw = storage.readJson().getOrThrow()

        if (remoteRaw.isNullOrBlank()) {
            val encoded = SyncEngine.encode(local)
            storage.writeJson(encoded).getOrThrow()
            return@runCatching AppLocalization.strings.syncFirstExportDone(local.recipients.size, local.audienceGroups.size)
        }

        val remote = SyncEngine.decode(remoteRaw)
        val outcome = SyncEngine.merge(local, remote, ChatPosterRepository.nowMillis())
        repository.applyMergedSnapshot(outcome.merged)

        val encoded = SyncEngine.encode(outcome.merged)
        storage.writeJson(encoded).getOrThrow()

        val s = outcome.stats
        if (s.totalChanges == 0) {
            AppLocalization.strings.syncUpToDate
        } else {
            AppLocalization.strings.syncMergedStats(
                s.recipientsUpdated,
                s.groupsUpdated,
                s.channelsUpdated,
                s.linksUpdated,
            )
        }
    }
}
