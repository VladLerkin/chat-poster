package com.chatposter.sync

import com.chatposter.i18n.AppLocalization
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

class DesktopSyncStorage : SyncFileStorage {

    private val configFile = File(System.getProperty("user.home"), ".chat-poster/sync_path.txt")

    private var selectedFile: File? = loadSavedOrAutoDetect()

    private fun loadSavedOrAutoDetect(): File? {
        if (configFile.exists()) {
            val path = configFile.readText(Charsets.UTF_8).trim()
            if (path.isNotEmpty()) return File(path)
        }
        // Auto-detect Google Drive for Desktop on macOS (~/Library/CloudStorage/GoogleDrive-*/My Drive/ChatPoster/sync_data.json)
        val cloudStorage = File(System.getProperty("user.home"), "Library/CloudStorage")
        val gdrive = cloudStorage.listFiles()
            ?.firstOrNull { it.isDirectory && it.name.startsWith("GoogleDrive-") }
        if (gdrive != null) {
            val myDrive = listOf("My Drive", "Мой диск")
                .map { File(gdrive, it) }
                .firstOrNull { it.exists() && it.isDirectory }
            if (myDrive != null) {
                return File(myDrive, "ChatPoster/sync_data.json")
            }
        }
        return null
    }

    private fun persistPath(file: File) {
        selectedFile = file
        configFile.parentFile?.mkdirs()
        configFile.writeText(file.absolutePath, Charsets.UTF_8)
    }

    override fun currentLocationLabel(): String? = selectedFile?.absolutePath

    override fun chooseExistingFile(onChosen: (Result<String>) -> Unit) {
        val dialog = FileDialog(null as Frame?, AppLocalization.strings.syncChooseFileDialogTitle, FileDialog.LOAD).apply {
            file = "sync_data.json"
            isVisible = true
        }
        val dir = dialog.directory
        val name = dialog.file
        if (dir != null && name != null) {
            val file = File(dir, name)
            persistPath(file)
            onChosen(Result.success(file.absolutePath))
        }
    }

    override fun createNewFile(onCreated: (Result<String>) -> Unit) {
        val dialog = FileDialog(null as Frame?, AppLocalization.strings.syncSaveFileDialogTitle, FileDialog.SAVE).apply {
            file = "sync_data.json"
            isVisible = true
        }
        val dir = dialog.directory
        val name = dialog.file
        if (dir != null && name != null) {
            val finalName = if (name.endsWith(".json")) name else "$name.json"
            val file = File(dir, finalName)
            persistPath(file)
            onCreated(Result.success(file.absolutePath))
        }
    }

    override fun readJson(): Result<String?> = runCatching {
        val file = selectedFile ?: error(AppLocalization.strings.syncSelectOrCreateFileFirst)
        if (!file.exists()) null else file.readText(Charsets.UTF_8)
    }

    override fun writeJson(content: String): Result<Unit> = runCatching {
        val file = selectedFile ?: error(AppLocalization.strings.syncSelectOrCreateFileFirst)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
    }
}
