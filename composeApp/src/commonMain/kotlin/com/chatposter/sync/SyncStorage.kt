package com.chatposter.sync

import com.chatposter.db.ChatPosterRepository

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
            return@runCatching "Первый экспорт выполнен (${local.recipients.size} контактов, ${local.audienceGroups.size} групп)."
        }

        val remote = SyncEngine.decode(remoteRaw)
        val outcome = SyncEngine.merge(local, remote, ChatPosterRepository.nowMillis())
        repository.applyMergedSnapshot(outcome.merged)

        val encoded = SyncEngine.encode(outcome.merged)
        storage.writeJson(encoded).getOrThrow()

        val s = outcome.stats
        if (s.totalChanges == 0) {
            "Синхронизировано: база актуальна (локальные изменения записаны в sync_data.json)."
        } else {
            "Синхронизировано (слияние): контактов +${s.recipientsUpdated}, групп +${s.groupsUpdated}, " +
                "каналов +${s.channelsUpdated}, связей +${s.linksUpdated}."
        }
    }
}
