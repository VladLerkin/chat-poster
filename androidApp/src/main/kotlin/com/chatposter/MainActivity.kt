package com.chatposter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.chatposter.android.AndroidContactsImporter
import com.chatposter.bridge.AndroidGoBridge
import com.chatposter.db.ChatPosterDatabase
import com.chatposter.db.ChatPosterRepository
import com.chatposter.db.DatabaseDriverFactory
import com.chatposter.domain.MediaAttachment
import com.chatposter.i18n.AppLanguage
import com.chatposter.i18n.AppLocalization
import com.chatposter.i18n.detectSystemLanguageTag
import com.chatposter.sync.SyncFileStorage
import com.chatposter.ui.ChatPosterApp
import com.chatposter.update.AndroidAppUpdateInstaller
import com.chatposter.update.AppUpdateManager
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var bridge: AndroidGoBridge
    private lateinit var repository: ChatPosterRepository

    private var pendingMediaCallback: ((List<MediaAttachment>) -> Unit)? = null
    private var pendingContactsCallback: ((Result<Int>) -> Unit)? = null
    private var pendingSyncUriCallback: ((Result<String>) -> Unit)? = null

    private var incomingSharedMedia by mutableStateOf<List<MediaAttachment>>(emptyList())
    private var incomingSharedText by mutableStateOf<String?>(null)

    private val prefs by lazy { getSharedPreferences("chat_poster_prefs", MODE_PRIVATE) }

    // Modern Android Photo Picker: shows unified Camera + Gallery timeline with real video thumbnails
    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(),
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
            cb(Result.failure(SecurityException(AppLocalization.strings.contactsPermissionDenied)))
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
            val uri = savedSyncUri() ?: error(AppLocalization.strings.syncSelectOrCreateOnDriveFirst)
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }

        override fun writeJson(content: String): Result<Unit> = runCatching {
            val uri = savedSyncUri() ?: error(AppLocalization.strings.syncSelectOrCreateOnDriveFirst)
            contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                ?: error(AppLocalization.strings.syncCannotOpenForWrite)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialLanguage = AppLanguage.fromCodeOrNull(prefs.getString(KEY_APP_LANGUAGE, null))
            ?: AppLanguage.fromSystemLanguageTag(detectSystemLanguageTag())
        val initialPreferTelegramForPlus7 = prefs.getBoolean(KEY_PREFER_TELEGRAM_PLUS7, true)
        AppLocalization.setLanguage(initialLanguage)
        BridgeKeepAliveService.start(applicationContext)
        bridge = AndroidGoBridge(applicationContext)
        val driver = DatabaseDriverFactory(applicationContext).createDriver()
        repository = ChatPosterRepository(ChatPosterDatabase(driver))
        val updateManager = AppUpdateManager(AndroidAppUpdateInstaller(applicationContext))
        val appVersion = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull()

        handleShareIntent(intent)

        setContent {
            ChatPosterApp(
                repository = repository,
                bridge = bridge,
                syncStorage = androidSyncStorage,
                updateManager = updateManager,
                appVersion = appVersion,
                initialLanguage = initialLanguage,
                onLanguageChange = { lang ->
                    prefs.edit().putString(KEY_APP_LANGUAGE, lang.code).apply()
                },
                initialPreferTelegramForPlus7 = initialPreferTelegramForPlus7,
                onPreferTelegramForPlus7Change = { enabled ->
                    prefs.edit().putBoolean(KEY_PREFER_TELEGRAM_PLUS7, enabled).apply()
                },
                onPickMediaAsync = { onPicked ->
                    pendingMediaCallback = onPicked
                    pickMediaLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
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
                incomingSharedMedia = incomingSharedMedia,
                incomingSharedText = incomingSharedText,
                onIncomingShareConsumed = {
                    incomingSharedMedia = emptyList()
                    incomingSharedText = null
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
                val streamUri = getParcelableUri(intent, Intent.EXTRA_STREAM)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                val attachment = streamUri?.let { copyUriToCache(it) }
                if (attachment != null) {
                    incomingSharedMedia = incomingSharedMedia + attachment
                }
                if (sharedText != null) {
                    incomingSharedText = sharedText
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
                val uris = getParcelableUriList(intent, Intent.EXTRA_STREAM).ifEmpty {
                    buildList {
                        val clip = intent.clipData ?: return@buildList
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { add(it) }
                        }
                    }
                }
                val attachments = uris.mapNotNull { copyUriToCache(it) }
                if (attachments.isNotEmpty()) {
                    incomingSharedMedia = incomingSharedMedia + attachments
                }
                if (sharedText != null) {
                    incomingSharedText = sharedText
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent, key: String): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    @Suppress("DEPRECATION")
    private fun getParcelableUriList(intent: Intent, key: String): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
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
            startActivity(Intent.createChooser(intent, AppLocalization.strings.shareQrChooserTitle(label)))
        }
    }

    private fun copyUriToCache(uri: Uri): MediaAttachment? = runCatching {
        val mime = contentResolver.getType(uri).orEmpty()
        val rawName = resolveFileName(uri) ?: "media_${System.currentTimeMillis()}"
        val fileName = if (rawName.contains('.')) {
            rawName
        } else {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?: if (mime.startsWith("video/")) "mp4" else "jpg"
            "$rawName.$ext"
        }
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
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_PREFER_TELEGRAM_PLUS7 = "prefer_telegram_plus7"
    }
}
