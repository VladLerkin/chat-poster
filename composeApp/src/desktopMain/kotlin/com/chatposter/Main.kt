package com.chatposter

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.chatposter.bridge.DesktopGoBridge
import com.chatposter.db.ChatPosterDatabase
import com.chatposter.db.ChatPosterRepository
import com.chatposter.db.DatabaseDriverFactory
import com.chatposter.domain.MediaAttachment
import com.chatposter.sync.DesktopSyncStorage
import com.chatposter.ui.ChatPosterApp
import java.awt.FileDialog
import java.awt.Frame

private val videoExtensions = setOf("mp4", "mov", "mkv", "avi", "webm", "m4v")

fun main() = application {
    val driver = DatabaseDriverFactory().createDriver()
    val repository = ChatPosterRepository(ChatPosterDatabase(driver))
    val bridge = DesktopGoBridge()
    val syncStorage = DesktopSyncStorage()

    Window(
        onCloseRequest = {
            bridge.shutdown()
            exitApplication()
        },
        title = "Chat Poster",
        state = rememberWindowState(width = 960.dp, height = 720.dp),
    ) {
        ChatPosterApp(
            repository = repository,
            bridge = bridge,
            syncStorage = syncStorage,
            onPickMedia = { pickDesktopMediaFiles() },
        )
    }
}

private fun pickDesktopMediaFiles(): List<MediaAttachment> {
    val dialog = FileDialog(null as Frame?, "Выберите фото или видео", FileDialog.LOAD).apply {
        isMultipleMode = true
        isVisible = true
    }
    return dialog.files.map { file ->
        val ext = file.extension.lowercase()
        MediaAttachment(
            localPath = file.absolutePath,
            fileName = file.name,
            isVideo = ext in videoExtensions,
        )
    }
}
