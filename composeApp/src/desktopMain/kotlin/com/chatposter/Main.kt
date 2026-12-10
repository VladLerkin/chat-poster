package com.chatposter

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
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
import com.chatposter.update.AppUpdateManager
import com.chatposter.update.DesktopAppUpdateInstaller
import org.jetbrains.skia.Image
import java.awt.FileDialog
import java.awt.Frame

private val videoExtensions = setOf("mp4", "mov", "mkv", "avi", "webm", "m4v")

fun main() = application {
    val driver = DatabaseDriverFactory().createDriver()
    val repository = ChatPosterRepository(ChatPosterDatabase(driver))
    val bridge = DesktopGoBridge()
    val syncStorage = DesktopSyncStorage()
    val appVersion = remember { System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } }
    val updateManager = remember {
        AppUpdateManager(
            installer = DesktopAppUpdateInstaller(
                onRequestAppExit = {
                    bridge.shutdown()
                    exitApplication()
                },
            ),
        )
    }

    val windowIcon = remember {
        runCatching {
            val bytes = Thread.currentThread().contextClassLoader
                ?.getResourceAsStream("app_icon.png")
                ?.readBytes()
                ?: return@runCatching null
            BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
        }.getOrNull()
    }

    Window(
        onCloseRequest = {
            bridge.shutdown()
            exitApplication()
        },
        title = "Chat Poster",
        icon = windowIcon,
        state = rememberWindowState(width = 960.dp, height = 720.dp),
    ) {
        ChatPosterApp(
            repository = repository,
            bridge = bridge,
            syncStorage = syncStorage,
            updateManager = updateManager,
            appVersion = appVersion,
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
