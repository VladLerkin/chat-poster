package com.chatposter

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.chatposter.android.AndroidContactsImporter
import com.chatposter.bridge.AndroidGoBridge
import com.chatposter.db.ChatPosterDatabase
import com.chatposter.db.ChatPosterRepository
import com.chatposter.db.DatabaseDriverFactory
import com.chatposter.domain.MediaAttachment
import com.chatposter.ui.ChatPosterApp
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var bridge: AndroidGoBridge
    private lateinit var repository: ChatPosterRepository

    private var pendingMediaCallback: ((List<MediaAttachment>) -> Unit)? = null
    private var pendingContactsCallback: ((Result<Int>) -> Unit)? = null

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        val attachments = uris.mapNotNull { copyUriToCache(it) }
        pendingMediaCallback?.invoke(attachments)
        pendingMediaCallback = null
    }

    private val contactsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted: Boolean ->
        val cb = pendingContactsCallback
        pendingContactsCallback = null
        if (cb == null) return@registerForActivityResult
        if (granted) {
            cb(runCatching { AndroidContactsImporter.importFromAddressBook(this, repository) })
        } else {
            cb(Result.failure(SecurityException("Нет разрешения на чтение контактов")))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bridge = AndroidGoBridge(applicationContext)
        val driver = DatabaseDriverFactory(applicationContext).createDriver()
        repository = ChatPosterRepository(ChatPosterDatabase(driver))

        setContent {
            ChatPosterApp(
                repository = repository,
                bridge = bridge,
                onPickMediaAsync = { onPicked ->
                    pendingMediaCallback = onPicked
                    pickMediaLauncher.launch(arrayOf("image/*", "video/*"))
                },
                onImportDeviceContacts = { onResult ->
                    val granted = checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        onResult(runCatching { AndroidContactsImporter.importFromAddressBook(this, repository) })
                    } else {
                        pendingContactsCallback = onResult
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
            )
        }
    }

    private fun copyUriToCache(uri: Uri): MediaAttachment? = runCatching {
        val mime = contentResolver.getType(uri).orEmpty()
        val fileName = resolveFileName(uri) ?: "media_${System.currentTimeMillis()}"
        val cacheDir = File(cacheDir, "picked_media").apply { mkdirs() }
        val target = File(cacheDir, "${System.currentTimeMillis()}_$fileName")
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null

        val isVideo = mime.startsWith("video/") ||
            target.extension.lowercase() in setOf("mp4", "mov", "mkv", "avi", "webm", "m4v")
        MediaAttachment(
            localPath = target.absolutePath,
            fileName = fileName,
            isVideo = isVideo,
        )
    }.getOrNull()

    private fun resolveFileName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    override fun onDestroy() {
        bridge.shutdown()
        super.onDestroy()
    }
}
