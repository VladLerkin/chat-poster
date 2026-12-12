package com.chatposter.update

import com.chatposter.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI

class DesktopAppUpdateInstaller(
    private val onRequestAppExit: () -> Unit = {},
) : AppUpdateInstaller {
    private enum class DesktopOs { MACOS, WINDOWS, LINUX }

    private val currentOs: DesktopOs by lazy {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        when {
            os.contains("mac") || os.contains("darwin") -> DesktopOs.MACOS
            os.contains("win") -> DesktopOs.WINDOWS
            else -> DesktopOs.LINUX
        }
    }

    override val platformLabel: String
        get() = when (currentOs) {
            DesktopOs.MACOS -> "macOS"
            DesktopOs.WINDOWS -> "Windows"
            DesktopOs.LINUX -> "Linux"
        }

    override val targetAssetExtensions: List<String>
        get() = when (currentOs) {
            DesktopOs.MACOS -> listOf(".dmg")
            DesktopOs.WINDOWS -> listOf(".msi")
            DesktopOs.LINUX -> listOf(".deb")
        }

    override val installButtonLabel: String
        get() = when (currentOs) {
            DesktopOs.MACOS -> AppLocalization.strings.updateDownloadAndOpenDmg
            DesktopOs.WINDOWS -> AppLocalization.strings.updateDownloadAndInstall
            DesktopOs.LINUX -> AppLocalization.strings.updateDownloadDeb
        }

    override suspend fun fetchLatestReleaseJson(apiUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = openConnectionFollowingRedirects(apiUrl, accept = "application/vnd.github+json")
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        error(AppLocalization.strings.updateGitHubHttpError(code))
                    }
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    conn.disconnect()
                }
            }
        }

    override suspend fun downloadAndInstall(
        info: AppUpdateInfo,
        onProgress: (Float?) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val s = AppLocalization.strings
            val asset = info.asset
                ?: run {
                    openUrl(info.releaseUrl)
                    return@runCatching s.updateAssetNotFound(platformLabel)
                }

            val updatesDir = File(System.getProperty("user.home"), ".chat-poster/updates").apply { mkdirs() }
            val safeName = File(asset.name).name
            val targetFile = File(updatesDir, safeName)

            if (!targetFile.exists() || (asset.sizeBytes > 0L && targetFile.length() != asset.sizeBytes)) {
                val tmpFile = File(updatesDir, "$safeName.part")
                downloadFile(asset.downloadUrl, tmpFile, asset.sizeBytes, onProgress)
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
            } else {
                onProgress(1f)
            }

            when (currentOs) {
                DesktopOs.MACOS -> {
                    ProcessBuilder("open", targetFile.absolutePath).start()
                    s.updateMacOpened(targetFile.name)
                }

                DesktopOs.WINDOWS -> {
                    ProcessBuilder("msiexec", "/i", targetFile.absolutePath, "/passive").start()
                    onRequestAppExit()
                    s.updateWindowsStarted(targetFile.name)
                }

                DesktopOs.LINUX -> {
                    val opened = runCatching {
                        ProcessBuilder("xdg-open", targetFile.absolutePath).start()
                        true
                    }.getOrDefault(false)
                    if (opened) {
                        s.updateLinuxOpened(targetFile.name, targetFile.absolutePath)
                    } else {
                        s.updateLinuxSaved(targetFile.absolutePath)
                    }
                }
            }
        }
    }

    private fun openUrl(url: String) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
        }
    }

    private fun downloadFile(
        url: String,
        dest: File,
        expectedSize: Long,
        onProgress: (Float?) -> Unit,
    ) {
        val conn = openConnectionFollowingRedirects(url, accept = "application/octet-stream")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error(AppLocalization.strings.updateDownloadHttpError(code))
            }
            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: expectedSize.takeIf { it > 0L }
            var downloaded = 0L
            onProgress(if (totalBytes != null) 0f else null)
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes != null) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnectionFollowingRedirects(url: String, accept: String): HttpURLConnection {
        var currentUrl = url
        repeat(6) {
            val conn = (URI(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "ChatPoster-Updater")
                setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) error(AppLocalization.strings.updateEmptyRedirect)
                currentUrl = URI(currentUrl).resolve(location).toString()
            } else {
                return conn
            }
        }
        error(AppLocalization.strings.updateTooManyRedirects)
    }
}
