package com.chatposter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.chatposter.android.AndroidContactsImporter
import com.chatposter.bridge.AndroidGoBridge
import com.chatposter.db.ChatPosterDatabase
import com.chatposter.db.ChatPosterRepository
import com.chatposter.db.DatabaseDriverFactory
import com.chatposter.domain.MediaAttachment
import com.chatposter.sync.SyncFileStorage
import com.chatposter.ui.ChatPosterApp
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var bridge: AndroidGoBridge
    private lateinit var repository: ChatPosterRepository

    private var pendingMediaCallback: ((List<MediaAttachment>) -> Unit)? = null
    private var pendingContactsCallback: ((Result<Int>) -> Unit)? = null
    private var pendingSyncUriCallback: ((Result<String>) -> Unit)? = null

    private val prefs by lazy { getSharedPreferences("chat_poster_prefs", MODE_PRIVATE) }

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

    private val openSyncFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        handlePickedSyncUri(uri)
    }

    private val createSyncFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        handlePickedSyncUri(uri)
    }

    private fun handlePickedSyncUri(uri: Uri?) {
        val cb = pendingSyncUriCallback
        pendingSyncUriCallback = null
        if (uri == null) return
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        prefs.edit().putString(KEY_SYNC_URI, uri.toString()).apply()
        val label = resolveFileName(uri) ?: uri.toString()
        cb?.invoke(Result.success(label))
    }

    private fun savedSyncUri(): Uri? =
        prefs.getString(KEY_SYNC_URI, null)?.let { Uri.parse(it) }

    private val androidSyncStorage = object : SyncFileStorage {
        override fun currentLocationLabel(): String? {
            val uri = savedSyncUri() ?: return null
            return resolveFileName(uri) ?: uri.lastPathSegment ?: uri.toString()
        }

        override fun chooseExistingFile(onChosen: (Result<String>) -> Unit) {
            pendingSyncUriCallback = onChosen
            openSyncFileLauncher.launch(arrayOf("application/json", "*/*"))
        }

        override fun createNewFile(onCreated: (Result<String>) -> Unit) {
            pendingSyncUriCallback = onCreated
            createSyncFileLauncher.launch("sync_data.json")
        }

        override fun readJson(): Result<String?> = runCatching {
            val uri = savedSyncUri() ?: error("Сначала выберите или создайте sync_data.json на Google Диске")
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }

        override fun writeJson(content: String): Result<Unit> = runCatching {
            val uri = savedSyncUri() ?: error("Сначала выберите или создайте sync_data.json на Google Диске")
            contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                ?: error("Не удалось открыть файл для записи")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BridgeKeepAliveService.start(applicationContext)
        bridge = AndroidGoBridge(applicationContext)
        val driver = DatabaseDriverFactory(applicationContext).createDriver()
        repository = ChatPosterRepository(ChatPosterDatabase(driver))

        setContent {
            ChatPosterApp(
                repository = repository,
                bridge = bridge,
                syncStorage = androidSyncStorage,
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
                onShareQrPng = { base64Png, label ->
                    shareQrPng(base64Png, label)
                },
            )
        }
    }

    private fun shareQrPng(base64Png: String, label: String) {
        runCatching {
            val bytes = Base64.decode(base64Png, Base64.DEFAULT)
            val dir = File(cacheDir, "shared_qr").apply { mkdirs() }
            val safeName = label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            val file = File(dir, "${safeName.ifEmpty { "qr" }}.png")
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Отправить QR-код ($label)"))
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
        BridgeKeepAliveService.stop(applicationContext)
        super.onDestroy()
    }

    companion object {
        private const val KEY_SYNC_URI = "sync_data_uri"
    }
}
