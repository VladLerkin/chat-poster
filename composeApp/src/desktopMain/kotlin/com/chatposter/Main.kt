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
import com.chatposter.i18n.AppLanguage
import com.chatposter.i18n.AppLocalization
import com.chatposter.i18n.detectSystemLanguageTag
import com.chatposter.sync.DesktopSyncStorage
import com.chatposter.ui.ChatPosterApp
import com.chatposter.update.AppUpdateManager
import com.chatposter.update.DesktopAppUpdateInstaller
import org.jetbrains.skia.Image
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

private val videoExtensions = setOf("mp4", "mov", "mkv", "avi", "webm", "m4v")
private val languageConfigFile = File(System.getProperty("user.home"), ".chat-poster/language.txt")
private val preferTelegramPlus7ConfigFile = File(System.getProperty("user.home"), ".chat-poster/prefer_telegram_plus7.txt")

private fun loadDesktopPreferTelegramForPlus7(): Boolean {
    val saved = runCatching {
        if (preferTelegramPlus7ConfigFile.exists()) preferTelegramPlus7ConfigFile.readText(Charsets.UTF_8).trim() else null
    }.getOrNull()
    return when (saved?.lowercase()) {
        "false", "0" -> false
        "true", "1" -> true
        else -> true
    }
}

private fun saveDesktopPreferTelegramForPlus7(enabled: Boolean) {
    runCatching {
        preferTelegramPlus7ConfigFile.parentFile?.mkdirs()
        preferTelegramPlus7ConfigFile.writeText(enabled.toString(), Charsets.UTF_8)
    }
}

private fun loadDesktopLanguage(): AppLanguage {
    val saved = runCatching {
        if (languageConfigFile.exists()) languageConfigFile.readText(Charsets.UTF_8) else null
    }.getOrNull()
    return AppLanguage.fromCodeOrNull(saved)
        ?: AppLanguage.fromSystemLanguageTag(detectSystemLanguageTag())
}

private fun saveDesktopLanguage(language: AppLanguage) {
    runCatching {
        languageConfigFile.parentFile?.mkdirs()
        languageConfigFile.writeText(language.code, Charsets.UTF_8)
    }
}

fun main() = application {
    val initialLanguage = remember {
        loadDesktopLanguage().also { AppLocalization.setLanguage(it) }
    }
    val initialPreferTelegramForPlus7 = remember {
        loadDesktopPreferTelegramForPlus7()
    }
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
            initialLanguage = initialLanguage,
            onLanguageChange = { saveDesktopLanguage(it) },
            initialPreferTelegramForPlus7 = initialPreferTelegramForPlus7,
            onPreferTelegramForPlus7Change = { saveDesktopPreferTelegramForPlus7(it) },
            onPickMedia = { pickDesktopMediaFiles() },
        )
    }
}

private fun pickDesktopMediaFiles(): List<MediaAttachment> {
    val dialog = FileDialog(null as Frame?, AppLocalization.strings.pickMediaDialogTitle, FileDialog.LOAD).apply {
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
