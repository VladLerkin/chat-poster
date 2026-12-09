package com.chatposter.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import java.awt.Desktop
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

actual fun loadMediaThumbnail(localPath: String, isVideo: Boolean): ImageBitmap? = runCatching {
    val file = File(localPath)
    if (!file.exists()) return@runCatching null

    if (!isVideo) {
        return@runCatching Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap()
    }

    // Video thumbnail on macOS via built-in QuickLook (`qlmanage`), or via `ffmpeg` if installed
    extractVideoThumbViaQuickLook(file) ?: extractVideoThumbViaFfmpeg(file)
}.getOrNull()

actual fun loadFullImage(localPath: String): ImageBitmap? = runCatching {
    val file = File(localPath)
    if (!file.exists()) return@runCatching null
    Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap()
}.getOrNull()

actual fun openVideoExternally(localPath: String): Boolean = runCatching {
    val file = File(localPath)
    if (!file.exists()) return@runCatching false
    if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().open(file)
        true
    } else {
        false
    }
}.getOrDefault(false)

@Composable
actual fun VideoPreviewPlayer(localPath: String, modifier: Modifier) {
    // Desktop opens videos in the native OS player via openVideoExternally()
}

private fun extractVideoThumbViaQuickLook(videoFile: File): ImageBitmap? {
    if (!System.getProperty("os.name").lowercase().contains("mac")) return null
    val tmpDir = Files.createTempDirectory("chatposter-thumb").toFile()
    return try {
        val proc = ProcessBuilder(
            "qlmanage", "-t", "-s", "256", "-o", tmpDir.absolutePath, videoFile.absolutePath,
        )
            .redirectErrorStream(true)
            .start()
        if (!proc.waitFor(5, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            return null
        }
        val png = tmpDir.listFiles()?.firstOrNull { it.name.endsWith(".png") } ?: return null
        Image.makeFromEncoded(png.readBytes()).toComposeImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        tmpDir.deleteRecursively()
    }
}

private fun extractVideoThumbViaFfmpeg(videoFile: File): ImageBitmap? {
    val tmpPng = Files.createTempFile("chatposter-vthumb-", ".png").toFile()
    return try {
        val proc = ProcessBuilder(
            "ffmpeg", "-y", "-ss", "00:00:00.5", "-i", videoFile.absolutePath,
            "-frames:v", "1", "-vf", "scale=256:-1", tmpPng.absolutePath,
        )
            .redirectErrorStream(true)
            .start()
        if (!proc.waitFor(5, TimeUnit.SECONDS) || !tmpPng.exists() || tmpPng.length() == 0L) {
            proc.destroyForcibly()
            return null
        }
        Image.makeFromEncoded(tmpPng.readBytes()).toComposeImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        tmpPng.delete()
    }
}
