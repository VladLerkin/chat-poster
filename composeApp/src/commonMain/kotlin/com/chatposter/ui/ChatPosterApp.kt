package com.chatposter.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.chatposter.bridge.ConnectionTestResult
import com.chatposter.bridge.EngineStatus
import com.chatposter.bridge.MessengerBridge
import com.chatposter.db.ChatPosterRepository
import com.chatposter.domain.AudienceGroup
import com.chatposter.domain.DeliveryPlanner
import com.chatposter.domain.GroupPickerEntry
import com.chatposter.domain.MarkdownConverter
import com.chatposter.domain.MediaAttachment
import com.chatposter.domain.MessengerPlatform
import com.chatposter.domain.PostBlock
import com.chatposter.domain.PreferenceProfile
import com.chatposter.domain.Recipient
import com.chatposter.domain.PostMediaUploadCache
import com.chatposter.domain.SendBatchProgress
import com.chatposter.domain.SendBatchStage
import com.chatposter.domain.SendItemStatus
import com.chatposter.domain.buildGroupPickerEntries
import com.chatposter.domain.SendQueueRunner
import com.chatposter.domain.allAttachments
import com.chatposter.domain.nonEmptyBlocks
import com.chatposter.i18n.AppLanguage
import com.chatposter.i18n.AppLocalization
import com.chatposter.i18n.AppStrings
import com.chatposter.i18n.LocalStrings
import com.chatposter.sync.SyncCoordinator
import com.chatposter.sync.SyncFileStorage
import com.chatposter.update.AppUpdateInfo
import com.chatposter.update.AppUpdateManager
import com.chatposter.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppTab {
    COMPOSER,
    GROUPS,
    CONTACTS,
    CONNECTIONS,
    ;

    fun label(s: AppStrings): String = when (this) {
        COMPOSER -> s.tabComposer
        GROUPS -> s.tabGroups
        CONTACTS -> s.tabContacts
        CONNECTIONS -> s.tabConnections
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPosterApp(
    repository: ChatPosterRepository,
    bridge: MessengerBridge,
    syncStorage: SyncFileStorage? = null,
    updateManager: AppUpdateManager? = null,
    appVersion: String? = null,
    initialLanguage: AppLanguage = AppLocalization.currentLanguage,
    onLanguageChange: (AppLanguage) -> Unit = {},
    initialPreferTelegramForPlus7: Boolean = true,
    onPreferTelegramForPlus7Change: (Boolean) -> Unit = {},
    onPickMedia: () -> List<MediaAttachment> = { emptyList() },
    onPickMediaAsync: (((List<MediaAttachment>) -> Unit) -> Unit)? = null,
    onImportDeviceContacts: (((Result<Int>) -> Unit) -> Unit)? = null,
    onShareQrPng: ((base64Png: String, label: String) -> Unit)? = null,
    incomingSharedMedia: List<MediaAttachment> = emptyList(),
    incomingSharedText: String? = null,
    onIncomingShareConsumed: () -> Unit = {},
) {
    val appScope = rememberCoroutineScope()
    var language by remember(initialLanguage) { mutableStateOf(initialLanguage) }
    val strings = remember(language) {
        AppLocalization.setLanguage(language)
        AppStrings.forLanguage(language)
    }

    fun selectLanguage(newLanguage: AppLanguage) {
        if (language != newLanguage) {
            language = newLanguage
            AppLocalization.setLanguage(newLanguage)
            onLanguageChange(newLanguage)
        }
    }

    var preferTelegramForPlus7 by remember(initialPreferTelegramForPlus7) {
        mutableStateOf(initialPreferTelegramForPlus7)
    }

    fun setPreferTelegramForPlus7(enabled: Boolean) {
        if (preferTelegramForPlus7 != enabled) {
            preferTelegramForPlus7 = enabled
            onPreferTelegramForPlus7Change(enabled)
        }
    }

    var activeTab by remember { mutableStateOf(AppTab.COMPOSER) }
    var preselectedGroupIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPlatforms by remember { mutableStateOf(MessengerPlatform.entries.toSet()) }
    var sendProgress by remember { mutableStateOf<SendBatchProgress?>(null) }
    var postBlocks by remember {
        mutableStateOf<List<PostBlock>>(listOf(PostBlock.Text(id = ChatPosterRepository.newId())))
    }
    val uploadedMediaCache = remember { PostMediaUploadCache() }
    LaunchedEffect(postBlocks) {
        uploadedMediaCache.retainPaths(postBlocks.allAttachments().map { it.localPath }.toSet())
    }
    var groups by remember { mutableStateOf<List<AudienceGroup>>(emptyList()) }
    var profiles by remember { mutableStateOf<List<PreferenceProfile>>(emptyList()) }
    var recipients by remember { mutableStateOf<List<Recipient>>(emptyList()) }
    var currentVersion by remember(appVersion) { mutableStateOf(appVersion.orEmpty()) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(incomingSharedMedia, incomingSharedText) {
        if (incomingSharedMedia.isNotEmpty() || !incomingSharedText.isNullOrBlank()) {
            var updated = postBlocks
            val isSingleEmptyText = updated.size == 1 &&
                updated.first() is PostBlock.Text &&
                (updated.first() as PostBlock.Text).markdown.isBlank()

            if (!incomingSharedText.isNullOrBlank()) {
                updated = if (isSingleEmptyText) {
                    listOf((updated.first() as PostBlock.Text).copy(markdown = incomingSharedText))
                } else {
                    updated + PostBlock.Text(
                        id = ChatPosterRepository.newId(),
                        markdown = incomingSharedText,
                    )
                }
            }
            if (incomingSharedMedia.isNotEmpty()) {
                val uniqueMedia = incomingSharedMedia.distinctBy { it.localPath }
                val stillSingleEmptyText = updated.size == 1 &&
                    updated.first() is PostBlock.Text &&
                    (updated.first() as PostBlock.Text).markdown.isBlank()
                updated = if (stillSingleEmptyText) {
                    listOf(PostBlock.Media(id = ChatPosterRepository.newId(), attachments = uniqueMedia))
                } else {
                    updated + PostBlock.Media(id = ChatPosterRepository.newId(), attachments = uniqueMedia)
                }
            }
            postBlocks = updated
            activeTab = AppTab.COMPOSER
            onIncomingShareConsumed()
        }
    }

    fun reloadData() {
        groups = repository.getAudienceGroups()
        profiles = repository.getPreferenceProfiles()
        recipients = repository.getRecipients()
    }

    fun checkForUpdates(manual: Boolean) {
        val manager = updateManager ?: return
        appScope.launch {
            if (manual) updateState = UpdateState.Checking
            val version = currentVersion.ifBlank {
                bridge.getStatus().getOrNull()?.engineVersion.orEmpty().also {
                    if (it.isNotBlank()) currentVersion = it
                }
            }
            manager.checkForUpdate(version)
                .onSuccess { info ->
                    if (info != null) {
                        updateState = UpdateState.Available(info)
                        if (manual) showUpdateDialog = true
                    } else if (manual) {
                        updateState = UpdateState.UpToDate(version)
                    }
                }
                .onFailure { err ->
                    if (manual) {
                        updateState = UpdateState.Error(err.message ?: AppLocalization.strings.updateCheckError)
                    }
                }
        }
    }

    fun startUpdateInstall(info: AppUpdateInfo) {
        val manager = updateManager ?: return
        appScope.launch {
            updateState = UpdateState.Downloading(info, progress = null)
            manager.downloadAndInstall(info) { progress ->
                updateState = UpdateState.Downloading(info, progress = progress)
            }.onSuccess { msg ->
                updateState = UpdateState.ReadyToInstall(info, msg)
            }.onFailure { err ->
                updateState = UpdateState.Error(err.message ?: AppLocalization.strings.updateInstallError, info = info)
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.ensureDefaultData()
        reloadData()
        // Warm up Go bridge immediately on startup so WhatsApp/Telegram auto-reconnect in background
        val engineStatus = bridge.getStatus().getOrNull()
        if (currentVersion.isBlank() && !engineStatus?.engineVersion.isNullOrBlank()) {
            currentVersion = engineStatus.engineVersion
        }
        checkForUpdates(manual = false)
    }

    CompositionLocalProvider(LocalStrings provides strings) {
        val s = LocalStrings.current
        MaterialTheme {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = "Chat Poster",
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        actions = {
                            val availableInfo = when (val st = updateState) {
                                is UpdateState.Available -> st.info
                                is UpdateState.Downloading -> st.info
                                is UpdateState.ReadyToInstall -> st.info
                                is UpdateState.Error -> st.info
                                else -> null
                            }
                            if (availableInfo != null) {
                                val label = when (val st = updateState) {
                                    is UpdateState.Downloading -> {
                                        val pct = st.progress?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                                        "${s.downloadingShort}$pct"
                                    }
                                    else -> "v${availableInfo.version}"
                                }
                                AssistChip(
                                    onClick = { showUpdateDialog = true },
                                    label = { Text(label) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.CloudDownload,
                                            contentDescription = s.updateAvailableDescription,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    modifier = Modifier.padding(end = 6.dp),
                                )
                            }
                            AssistChip(
                                onClick = { selectLanguage(language.toggled()) },
                                label = { Text(language.shortLabel) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Language,
                                        contentDescription = s.languageSwitchDescription,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        },
                    )
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = activeTab == AppTab.COMPOSER,
                            onClick = { activeTab = AppTab.COMPOSER },
                            icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            label = { Text(AppTab.COMPOSER.label(s)) },
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.GROUPS,
                            onClick = { activeTab = AppTab.GROUPS },
                            icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                            label = { Text(AppTab.GROUPS.label(s)) },
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.CONTACTS,
                            onClick = { activeTab = AppTab.CONTACTS },
                            icon = { Icon(Icons.Default.Contacts, contentDescription = null) },
                            label = { Text(AppTab.CONTACTS.label(s)) },
                        )
                        NavigationBarItem(
                            selected = activeTab == AppTab.CONNECTIONS,
                            onClick = { activeTab = AppTab.CONNECTIONS },
                            icon = { Icon(Icons.Default.Hub, contentDescription = null) },
                            label = { Text(AppTab.CONNECTIONS.label(s)) },
                        )
                    }
                },
            ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                when (activeTab) {
                    AppTab.COMPOSER -> ComposerScreen(
                        groups = groups,
                        recipients = recipients,
                        profiles = profiles,
                        selectedGroupIds = preselectedGroupIds,
                        onSelectedGroupIdsChange = { preselectedGroupIds = it },
                        selectedPlatforms = selectedPlatforms,
                        onSelectedPlatformsChange = { selectedPlatforms = it },
                        sendProgress = sendProgress,
                        onSendProgressChange = { sendProgress = it },
                        sendScope = appScope,
                        blocks = postBlocks,
                        onBlocksChange = { postBlocks = it },
                        uploadedMediaCache = uploadedMediaCache,
                        bridge = bridge,
                        repository = repository,
                        onPickMedia = onPickMedia,
                        onPickMediaAsync = onPickMediaAsync,
                    )

                    AppTab.GROUPS -> GroupsScreen(
                        groups = groups,
                        recipients = recipients,
                        profiles = profiles,
                        repository = repository,
                        onDataChanged = { reloadData() },
                        preferTelegramForPlus7 = preferTelegramForPlus7,
                        onComposeForGroup = { groupId ->
                            preselectedGroupIds = setOf(groupId)
                            activeTab = AppTab.COMPOSER
                        },
                        onCreateGroup = { name ->
                            repository.createAudienceGroup(name)
                            reloadData()
                        },
                        onRenameGroup = { groupId, newName ->
                            repository.renameAudienceGroup(groupId, newName)
                            reloadData()
                        },
                        onDeleteGroup = { groupId ->
                            repository.deleteAudienceGroup(groupId)
                            reloadData()
                        },
                        onSaveRecipient = { id, name, phone, isGroup, profileId, notes, groupIds, channels, textOnly ->
                            repository.saveRecipient(
                                id = id ?: ChatPosterRepository.newId(),
                                name = name,
                                phoneE164 = phone,
                                isGroup = isGroup,
                                preferenceProfileId = profileId,
                                notes = notes,
                                groupIds = groupIds,
                                channels = channels,
                                textOnly = textOnly,
                            )
                            reloadData()
                        },
                    )

                    AppTab.CONTACTS -> ContactsDirectoryScreen(
                        groups = groups,
                        recipients = recipients,
                        profiles = profiles,
                        bridge = bridge,
                        repository = repository,
                        onDataChanged = { reloadData() },
                        preferTelegramForPlus7 = preferTelegramForPlus7,
                        onImportDeviceContacts = onImportDeviceContacts,
                        onSaveRecipient = { id, name, phone, isGroup, profileId, notes, groupIds, channels, textOnly ->
                            repository.saveRecipient(
                                id = id ?: ChatPosterRepository.newId(),
                                name = name,
                                phoneE164 = phone,
                                isGroup = isGroup,
                                preferenceProfileId = profileId,
                                notes = notes,
                                groupIds = groupIds,
                                channels = channels,
                                textOnly = textOnly,
                            )
                            reloadData()
                        },
                        onDeleteRecipient = { recipientId ->
                            repository.deleteRecipient(recipientId)
                            reloadData()
                        },
                    )

                    AppTab.CONNECTIONS -> ConnectionsScreen(
                        bridge = bridge,
                        repository = repository,
                        syncStorage = syncStorage,
                        onDataSynced = { reloadData() },
                        onShareQrPng = onShareQrPng,
                        updateState = updateState,
                        canCheckUpdates = updateManager != null,
                        onCheckUpdates = { checkForUpdates(manual = true) },
                        onOpenUpdateDialog = { showUpdateDialog = true },
                        preferTelegramForPlus7 = preferTelegramForPlus7,
                        onPreferTelegramForPlus7Change = { setPreferTelegramForPlus7(it) },
                        onPlatformLoggedOut = { uploadedMediaCache.clearPlatform(it) },
                    )
                }
            }
        }

        if (showUpdateDialog && updateManager != null) {
            AppUpdateDialog(
                currentVersion = currentVersion,
                updateState = updateState,
                installButtonLabel = updateManager.installer.installButtonLabel,
                onInstall = { info -> startUpdateInstall(info) },
                onDismiss = { showUpdateDialog = false },
            )
        }
        }
    }
}

@Composable
private fun AppUpdateDialog(
    currentVersion: String,
    updateState: UpdateState,
    installButtonLabel: String,
    onInstall: (AppUpdateInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val uriHandler = LocalUriHandler.current
    val info = when (updateState) {
        is UpdateState.Available -> updateState.info
        is UpdateState.Downloading -> updateState.info
        is UpdateState.ReadyToInstall -> updateState.info
        is UpdateState.Error -> updateState.info
        else -> null
    } ?: return

    val isDownloading = updateState is UpdateState.Downloading
    val assetSizeLabel = info.asset?.sizeBytes?.takeIf { it > 0L }?.let { bytes ->
        val tenths = (bytes * 10L) / (1024L * 1024L)
        s.sizeMbSuffix(tenths / 10, tenths % 10)
    }.orEmpty()

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = { Text(s.updateAvailableTitle(info.version)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentVersion.isNotBlank()) {
                    Text(
                        s.updateVersionComparison(currentVersion, info.version),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                info.asset?.let { asset ->
                    Text(
                        s.updateFileLabel(asset.name, assetSizeLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (info.releaseNotes.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        info.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                when (updateState) {
                    is UpdateState.Downloading -> {
                        val p = updateState.progress
                        if (p != null) {
                            LinearProgressIndicator(
                                progress = { p },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                s.downloadingPercent((p * 100).toInt()),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(s.downloadingEllipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    is UpdateState.ReadyToInstall -> {
                        Text(
                            updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    is UpdateState.Error -> {
                        Text(
                            updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onInstall(info) },
                enabled = !isDownloading,
            ) {
                Text(if (isDownloading) s.loadingEllipsis else installButtonLabel)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { try { uriHandler.openUri(info.releaseUrl) } catch (_: Throwable) {} },
                    enabled = !isDownloading,
                ) {
                    Text("GitHub")
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isDownloading,
                ) {
                    Text(s.later)
                }
            }
        },
    )
}

private fun quickEmojiGroups(s: AppStrings): List<Pair<String, List<String>>> = listOf(
    s.emojiGestures to listOf("👋", "🙏", "🙌", "👏", "👍", "🤝", "✌️", "🫶"),
    s.emojiSmileys to listOf("😊", "😄", "🥰", "😍", "🤗", "😘", "😉", "🥳", "😎", "😅"),
    s.emojiFlowers to listOf("🌸", "🌷", "🌹", "🌺", "🌻", "🌼", "💐", "🍀", "🌿", "☀️", "🌈", "✨"),
    s.emojiCelebration to listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🤍", "🎉", "🎂", "🎁", "🥂", "🔥", "⭐"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComposerScreen(
    groups: List<AudienceGroup>,
    recipients: List<Recipient>,
    profiles: List<PreferenceProfile>,
    selectedGroupIds: Set<String>,
    onSelectedGroupIdsChange: (Set<String>) -> Unit,
    selectedPlatforms: Set<MessengerPlatform>,
    onSelectedPlatformsChange: (Set<MessengerPlatform>) -> Unit,
    sendProgress: SendBatchProgress?,
    onSendProgressChange: (SendBatchProgress?) -> Unit,
    sendScope: kotlinx.coroutines.CoroutineScope,
    blocks: List<PostBlock>,
    onBlocksChange: (List<PostBlock>) -> Unit,
    uploadedMediaCache: PostMediaUploadCache,
    bridge: MessengerBridge,
    repository: ChatPosterRepository,
    onPickMedia: () -> List<MediaAttachment>,
    onPickMediaAsync: (((List<MediaAttachment>) -> Unit) -> Unit)?,
) {
    val s = LocalStrings.current
    var emojiPickerBlockId by remember { mutableStateOf<String?>(null) }
    val readRichClipboard = rememberRichClipboardReader()
    var textFieldsById by remember { mutableStateOf<Map<String, TextFieldValue>>(emptyMap()) }
    var previewPlatformIndex by remember { mutableStateOf(0) }
    var showConfirmSendDialog by remember { mutableStateOf(false) }
    var previewAttachment by remember { mutableStateOf<Pair<String, MediaAttachment>?>(null) }

    val sendableBlocks = remember(blocks) { blocks.nonEmptyBlocks() }
    val totalUniqueAttachments = remember(blocks) { blocks.allAttachments().size }

    fun currentTextField(block: PostBlock.Text): TextFieldValue {
        val existing = textFieldsById[block.id]
        return if (existing != null && existing.text == block.markdown) {
            existing
        } else {
            TextFieldValue(block.markdown, TextRange(block.markdown.length))
        }
    }

    fun updateTextBlock(blockId: String, newValue: TextFieldValue) {
        textFieldsById = textFieldsById + (blockId to newValue)
        onBlocksChange(
            blocks.map { b ->
                if (b is PostBlock.Text && b.id == blockId) b.copy(markdown = newValue.text) else b
            }
        )
    }

    fun insertAtCursor(block: PostBlock.Text, snippet: String) {
        val tf = currentTextField(block)
        val text = tf.text
        val start = tf.selection.min.coerceIn(0, text.length)
        val end = tf.selection.max.coerceIn(0, text.length)
        val updated = text.substring(0, start) + snippet + text.substring(end)
        val newCursor = start + snippet.length
        updateTextBlock(block.id, TextFieldValue(updated, TextRange(newCursor)))
    }

    fun wrapSelection(block: PostBlock.Text, prefix: String, suffix: String, placeholder: String) {
        val tf = currentTextField(block)
        val text = tf.text
        val start = tf.selection.min.coerceIn(0, text.length)
        val end = tf.selection.max.coerceIn(0, text.length)
        val inner = if (end > start) text.substring(start, end) else placeholder
        val snippet = "$prefix$inner$suffix"
        val updated = text.substring(0, start) + snippet + text.substring(end)
        val newCursor = start + snippet.length
        updateTextBlock(block.id, TextFieldValue(updated, TextRange(newCursor)))
    }

    fun moveBlock(index: Int, delta: Int) {
        val target = index + delta
        if (target !in blocks.indices) return
        val mutable = blocks.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        onBlocksChange(mutable)
    }

    fun removeBlock(blockId: String) {
        if (emojiPickerBlockId == blockId) emojiPickerBlockId = null
        textFieldsById = textFieldsById - blockId
        onBlocksChange(blocks.filterNot { it.id == blockId })
    }

    fun updateMediaBlock(blockId: String, transform: (List<MediaAttachment>) -> List<MediaAttachment>) {
        onBlocksChange(
            blocks.map { b ->
                if (b is PostBlock.Media && b.id == blockId) {
                    b.copy(attachments = transform(b.attachments))
                } else {
                    b
                }
            }
        )
    }

    fun pickMediaWithCallback(onPicked: (List<MediaAttachment>) -> Unit) {
        if (onPickMediaAsync != null) {
            onPickMediaAsync { picked ->
                if (picked.isNotEmpty()) onPicked(picked)
            }
        } else {
            val picked = onPickMedia()
            if (picked.isNotEmpty()) onPicked(picked)
        }
    }

    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val unfilteredPlan = remember(selectedGroupIds, recipients, profilesById) {
        DeliveryPlanner.buildPlan(selectedGroupIds, recipients, profilesById)
    }
    val deliveryPlan = remember(selectedGroupIds, recipients, profilesById, selectedPlatforms) {
        DeliveryPlanner.buildPlan(selectedGroupIds, recipients, profilesById, allowedPlatforms = selectedPlatforms)
    }

    val isSending = sendProgress?.isRunning == true
    val scrollState = rememberScrollState()

    LaunchedEffect(sendProgress?.batchId) {
        if (sendProgress != null) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(s.composerStep1Title, style = MaterialTheme.typography.titleMedium)

            if (groups.isEmpty()) {
                Text(
                    s.composerNoGroupsHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (group in groups) {
                        val selected = group.id in selectedGroupIds
                        FilterChip(
                            selected = selected,
                            enabled = !isSending,
                            onClick = {
                                val updated = if (selected) {
                                    selectedGroupIds - group.id
                                } else {
                                    selectedGroupIds + group.id
                                }
                                onSelectedGroupIdsChange(updated)
                            },
                            label = { Text(group.name) },
                        )
                    }
                }
            }

            if (selectedGroupIds.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        s.composerPlatformFilterLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (platform in MessengerPlatform.entries) {
                            val selected = platform in selectedPlatforms
                            val countInGroup = unfilteredPlan.countByPlatform[platform] ?: 0
                            FilterChip(
                                selected = selected,
                                enabled = !isSending,
                                onClick = {
                                    val updated = if (selected) {
                                        selectedPlatforms - platform
                                    } else {
                                        selectedPlatforms + platform
                                    }
                                    onSelectedPlatformsChange(updated)
                                },
                                label = { Text("${platform.label} ($countInGroup)") },
                            )
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val tgCount = deliveryPlan.countByPlatform[MessengerPlatform.TELEGRAM] ?: 0
                        val waCount = deliveryPlan.countByPlatform[MessengerPlatform.WHATSAPP] ?: 0
                        val maxCount = deliveryPlan.countByPlatform[MessengerPlatform.MAX] ?: 0
                        Text(
                            s.composerSummaryLine(
                                deliveryPlan.uniqueRecipientCount,
                                deliveryPlan.targets.size,
                                tgCount,
                                waCount,
                                maxCount,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        if (deliveryPlan.targets.isNotEmpty()) {
                            val previewList = deliveryPlan.targets.take(12)
                                .joinToString(", ") {
                                    val suffix = if (it.recipient.textOnly) s.textOnlySuffix else ""
                                    "[${it.platform.shortLabel}] ${it.recipient.name}$suffix"
                                }
                            val more = if (deliveryPlan.targets.size > 12) s.composerAndMore(deliveryPlan.targets.size - 12) else ""
                            Text(
                                text = s.composerWillSendTo("$previewList$more"),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (deliveryPlan.skippedRecipients.isNotEmpty()) {
                            Text(
                                s.composerSkippedNoMessengers(deliveryPlan.skippedRecipients.joinToString { it.name }),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(s.composerStep2Title, style = MaterialTheme.typography.titleMedium)
                if (totalUniqueAttachments > 0) {
                    Text(
                        s.attachedFilesCount(totalUniqueAttachments),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Ordered narrative blocks
            blocks.forEachIndexed { index, block ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val headerLabel = when (block) {
                                is PostBlock.Text -> s.blockTextTitle(index + 1)
                                is PostBlock.Media -> s.blockMediaTitle(index + 1, block.attachments.size)
                            }
                            Text(
                                text = headerLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { moveBlock(index, -1) },
                                    enabled = !isSending && index > 0,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Default.ArrowUpward,
                                        contentDescription = s.moveBlockUpDescription,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { moveBlock(index, 1) },
                                    enabled = !isSending && index < blocks.lastIndex,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Default.ArrowDownward,
                                        contentDescription = s.moveBlockDownDescription,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { removeBlock(block.id) },
                                    enabled = !isSending,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = s.deleteBlockDescription,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        when (block) {
                            is PostBlock.Text -> {
                                val tfValue = currentTextField(block)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    AssistChip(
                                        enabled = !isSending,
                                        onClick = { wrapSelection(block, "**", "**", s.formatBoldPlaceholder) },
                                        label = { Text(s.formatBoldLabel) },
                                    )
                                    AssistChip(
                                        enabled = !isSending,
                                        onClick = { wrapSelection(block, "*", "*", s.formatItalicPlaceholder) },
                                        label = { Text(s.formatItalicLabel) },
                                    )
                                    AssistChip(
                                        enabled = !isSending,
                                        onClick = { wrapSelection(block, "~~", "~~", s.formatStrikePlaceholder) },
                                        label = { Text(s.formatStrikeLabel) },
                                    )
                                    AssistChip(
                                        enabled = !isSending,
                                        onClick = { insertAtCursor(block, s.formatLinkSnippet) },
                                        label = { Text(s.formatLinkLabel) },
                                    )
                                    FilterChip(
                                        selected = emojiPickerBlockId == block.id,
                                        enabled = !isSending,
                                        onClick = {
                                            emojiPickerBlockId = if (emojiPickerBlockId == block.id) null else block.id
                                        },
                                        label = { Text(s.emojiPickerButton) },
                                    )
                                    AssistChip(
                                        enabled = !isSending,
                                        onClick = {
                                            readRichClipboard()?.takeIf { it.isNotEmpty() }?.let { pasted ->
                                                insertAtCursor(block, pasted)
                                            }
                                        },
                                        label = { Text(s.pasteFormattedButton) },
                                    )
                                }

                                if (emojiPickerBlockId == block.id) {
                                    Surface(
                                        tonalElevation = 2.dp,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            for ((category, emojis) in quickEmojiGroups(s)) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(
                                                        text = category,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        for (emoji in emojis) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .clickable(enabled = !isSending) {
                                                                        insertAtCursor(block, emoji)
                                                                    }
                                                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Text(text = emoji, fontSize = 22.sp)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = tfValue,
                                    onValueChange = { updateTextBlock(block.id, it) },
                                    enabled = !isSending,
                                    label = { Text(s.messageTextLabel) },
                                    minLines = 3,
                                    maxLines = 10,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type == KeyEventType.KeyDown &&
                                                ev.key == Key.V &&
                                                (ev.isMetaPressed || ev.isCtrlPressed)
                                            ) {
                                                val pasted = readRichClipboard()
                                                if (!pasted.isNullOrEmpty()) {
                                                    insertAtCursor(block, pasted)
                                                    return@onPreviewKeyEvent true
                                                }
                                            }
                                            false
                                        },
                                )
                            }

                            is PostBlock.Media -> {
                                if (block.attachments.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        block.attachments.forEachIndexed { attIdx, att ->
                                            MediaThumbnailTile(
                                                attachment = att,
                                                enabled = !isSending,
                                                canMoveLeft = attIdx > 0,
                                                canMoveRight = attIdx < block.attachments.lastIndex,
                                                onMoveLeft = {
                                                    updateMediaBlock(block.id) { list ->
                                                        val m = list.toMutableList()
                                                        val moved = m.removeAt(attIdx)
                                                        m.add(attIdx - 1, moved)
                                                        m
                                                    }
                                                },
                                                onMoveRight = {
                                                    updateMediaBlock(block.id) { list ->
                                                        val m = list.toMutableList()
                                                        val moved = m.removeAt(attIdx)
                                                        m.add(attIdx + 1, moved)
                                                        m
                                                    }
                                                },
                                                onClick = {
                                                    if (att.isVideo) {
                                                        if (!openVideoExternally(att.localPath)) {
                                                            previewAttachment = block.id to att
                                                        }
                                                    } else {
                                                        previewAttachment = block.id to att
                                                    }
                                                },
                                                onRemove = {
                                                    updateMediaBlock(block.id) { list ->
                                                        list.filterNot { it.localPath == att.localPath }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    enabled = !isSending,
                                    onClick = {
                                        pickMediaWithCallback { picked ->
                                            updateMediaBlock(block.id) { existing ->
                                                (existing + picked).distinctBy { it.localPath }
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.addMoreMediaButton)
                                }
                            }
                        }
                    }
                }
            }

            // Add new block buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    enabled = !isSending,
                    onClick = {
                        onBlocksChange(blocks + PostBlock.Text(id = ChatPosterRepository.newId()))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(s.addTextBlockButton)
                }
                OutlinedButton(
                    enabled = !isSending,
                    onClick = {
                        pickMediaWithCallback { picked ->
                            onBlocksChange(
                                blocks + PostBlock.Media(
                                    id = ChatPosterRepository.newId(),
                                    attachments = picked.distinctBy { it.localPath },
                                )
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(s.addMediaBlockButton)
                }
            }

            if (sendableBlocks.isNotEmpty()) {
                Text(s.formattingPreviewTitle, style = MaterialTheme.typography.titleSmall)
                val platforms = MessengerPlatform.entries
                PrimaryTabRow(selectedTabIndex = previewPlatformIndex) {
                    platforms.forEachIndexed { idx, platform ->
                        Tab(
                            selected = previewPlatformIndex == idx,
                            onClick = { previewPlatformIndex = idx },
                            text = { Text(platform.label) },
                        )
                    }
                }
                Surface(
                    tonalElevation = 2.dp,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val previewPlatform = platforms[previewPlatformIndex]
                        sendableBlocks.forEachIndexed { idx, block ->
                            if (idx > 0) {
                                HorizontalDivider()
                            }
                            when (block) {
                                is PostBlock.Text -> {
                                    PlatformFormattedPreview(
                                        formatted = MarkdownConverter.convert(block.markdown, previewPlatform),
                                        platform = previewPlatform,
                                    )
                                }

                                is PostBlock.Media -> {
                                    val previewNames = block.attachments.take(3).joinToString(", ") { it.fileName }
                                    val suffix = if (block.attachments.size > 3) " +${block.attachments.size - 3}" else ""
                                    Text(
                                        text = s.previewMediaBlockLine(block.attachments.size, "$previewNames$suffix"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            sendProgress?.let { progress ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val stageTitle = when (progress.stage) {
                            SendBatchStage.UPLOADING_MEDIA -> s.sendStageUploadingTitle
                            SendBatchStage.SENDING_MESSAGES -> if (progress.totalUploadFiles > 0) s.sendStageSendingTitle else null
                            SendBatchStage.FINISHED -> s.sendStageFinishedTitle
                        }
                        if (stageTitle != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (progress.isRunning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                }
                                Text(
                                    text = stageTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (progress.isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Text(progress.phaseLabel, fontWeight = FontWeight.Medium)

                        if (!progress.isRunning && progress.failedCount > 0) {
                            Button(
                                onClick = {
                                    val failedTargets = progress.items
                                        .filter { it.status == SendItemStatus.FAILED }
                                        .map { it.target }
                                    sendScope.launch {
                                        SendQueueRunner.run(
                                            targets = failedTargets,
                                            blocks = sendableBlocks,
                                            bridge = bridge,
                                            repository = repository,
                                            onProgress = onSendProgressChange,
                                            uploadedMediaCache = uploadedMediaCache,
                                        )
                                    }
                                },
                            ) {
                                Text(s.retryFailedButton(progress.failedCount))
                            }
                        }

                        if (progress.stage == SendBatchStage.UPLOADING_MEDIA) {
                            Text(
                                text = s.sendUploadingMediaHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            if (progress.totalUploadFiles > 1) {
                                Text(
                                    text = s.sendUploadedFilesCounter(progress.uploadedFilesCount, progress.totalUploadFiles),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            val done = progress.sentCount + progress.skippedCount + progress.failedCount
                            val fraction = if (progress.items.isEmpty()) 0f else done.toFloat() / progress.items.size
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        }

                        for (item in progress.items) {
                            val icon = when (item.status) {
                                SendItemStatus.PENDING -> "⏳"
                                SendItemStatus.SENDING -> "📤"
                                SendItemStatus.SENT -> "✅"
                                SendItemStatus.SKIPPED -> "⏭️"
                                SendItemStatus.FAILED -> "❌"
                            }
                            Text(
                                text = buildString {
                                    append("$icon [${item.target.platform.shortLabel}] ${item.target.recipient.name}")
                                    if (item.target.recipient.textOnly && item.status != SendItemStatus.SKIPPED) {
                                        append(s.textOnlySuffix)
                                    }
                                    if (item.error != null) append(" — ${item.error}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        if (!progress.isRunning && progress.failedCount > 0) {
                            OutlinedButton(
                                onClick = {
                                    val failedTargets = progress.items
                                        .filter { it.status == SendItemStatus.FAILED }
                                        .map { it.target }
                                    sendScope.launch {
                                        SendQueueRunner.run(
                                            targets = failedTargets,
                                            blocks = sendableBlocks,
                                            bridge = bridge,
                                            repository = repository,
                                            onProgress = onSendProgressChange,
                                            uploadedMediaCache = uploadedMediaCache,
                                        )
                                    }
                                },
                            ) {
                                Text(s.retryFailedButton(progress.failedCount))
                            }
                        }
                    }
                }
            }
        }

        // Sticky send bar always visible at the bottom of the Composer screen
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val activeProgress = sendProgress?.takeIf { it.isRunning }
                if (activeProgress != null) {
                    if (activeProgress.stage == SendBatchStage.UPLOADING_MEDIA) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        val done = activeProgress.sentCount + activeProgress.skippedCount + activeProgress.failedCount
                        val fraction = if (activeProgress.items.isEmpty()) 0f else done.toFloat() / activeProgress.items.size
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Button(
                        onClick = { showConfirmSendDialog = true },
                        enabled = !isSending && deliveryPlan.targets.isNotEmpty() && sendableBlocks.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                        }
                        Spacer(Modifier.width(8.dp))
                        val sendingLabel = activeProgress?.let { p ->
                            when (p.stage) {
                                SendBatchStage.UPLOADING_MEDIA -> s.sendBarUploadingMedia(
                                    p.uploadPlatform?.label.orEmpty(),
                                    minOf(p.uploadedFilesCount + 1, maxOf(p.totalUploadFiles, 1)),
                                    maxOf(p.totalUploadFiles, 1),
                                )
                                SendBatchStage.SENDING_MESSAGES -> s.sendBarSendingProgress(
                                    p.sentCount + p.skippedCount + p.failedCount,
                                    p.items.size,
                                )
                                SendBatchStage.FINISHED -> s.sendBarSending
                            }
                        } ?: s.sendBarSending
                        Text(
                            text = when {
                                isSending -> sendingLabel
                                selectedGroupIds.isEmpty() -> s.sendBarSelectGroupFirst
                                deliveryPlan.targets.isEmpty() -> s.sendBarNoActiveChats
                                sendableBlocks.isEmpty() -> s.sendBarEnterTextOrFile
                                else -> s.sendBarSendCount(deliveryPlan.targets.size)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    previewAttachment?.let { (blockId, att) ->
        MediaPreviewDialog(
            attachment = att,
            canRemove = !isSending,
            onRemove = {
                updateMediaBlock(blockId) { list -> list.filterNot { it.localPath == att.localPath } }
                previewAttachment = null
            },
            onDismiss = { previewAttachment = null },
        )
    }

    if (showConfirmSendDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmSendDialog = false },
            title = { Text(s.confirmSendTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        s.confirmSendBody(deliveryPlan.targets.size, deliveryPlan.uniqueRecipientCount),
                        fontWeight = FontWeight.Medium,
                    )
                    if (sendableBlocks.size > 1) {
                        Text(
                            s.confirmSendBlocksSummary(sendableBlocks.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    for (t in deliveryPlan.targets.take(15)) {
                        val suffix = if (t.recipient.textOnly) s.textOnlySuffix else ""
                        Text("• [${t.platform.shortLabel}] ${t.recipient.name}$suffix", style = MaterialTheme.typography.bodySmall)
                    }
                    if (deliveryPlan.targets.size > 15) {
                        Text(s.confirmSendMore(deliveryPlan.targets.size - 15), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showConfirmSendDialog = false
                    sendScope.launch {
                        SendQueueRunner.run(
                            targets = deliveryPlan.targets,
                            blocks = sendableBlocks,
                            bridge = bridge,
                            repository = repository,
                            onProgress = onSendProgressChange,
                            uploadedMediaCache = uploadedMediaCache,
                        )
                    }
                }) {
                    Text(s.confirmSendButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSendDialog = false }) {
                    Text(s.cancel)
                }
            },
        )
    }
}

@Composable
private fun PlatformFormattedPreview(
    formatted: String,
    platform: MessengerPlatform,
) {
    val blockRegex = if (platform == MessengerPlatform.TELEGRAM) {
        Regex("""<pre>([\s\S]*?)</pre>""")
    } else {
        Regex("""```\n?([\s\S]*?)\n?```""")
    }

    val segments = mutableListOf<Pair<Boolean, String>>()
    var lastEnd = 0
    for (m in blockRegex.findAll(formatted)) {
        if (m.range.first > lastEnd) {
            val before = formatted.substring(lastEnd, m.range.first).trim('\n')
            if (before.isNotEmpty()) segments.add(false to before)
        }
        val rawBlock = m.groupValues[1].let { content ->
            if (platform == MessengerPlatform.TELEGRAM) {
                content.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
            } else {
                content
            }
        }
        segments.add(true to rawBlock)
        lastEnd = m.range.last + 1
    }
    if (lastEnd < formatted.length) {
        val after = formatted.substring(lastEnd).trim('\n')
        if (after.isNotEmpty()) segments.add(false to after)
    }

    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant

    if (segments.isEmpty()) {
        Text(
            text = buildPlatformAnnotatedString(formatted, platform, linkColor, codeBg),
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((isMono, content) in segments) {
            if (isMono) {
                Surface(
                    tonalElevation = 4.dp,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                    ) {
                        Text(
                            text = content,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            softWrap = false,
                        )
                    }
                }
            } else {
                Text(
                    text = buildPlatformAnnotatedString(content, platform, linkColor, codeBg),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private fun buildPlatformAnnotatedString(
    text: String,
    platform: MessengerPlatform,
    linkColor: Color,
    codeBg: Color,
): AnnotatedString = buildAnnotatedString {
    val unescapeHtml: (String) -> String = { s ->
        if (platform == MessengerPlatform.TELEGRAM) {
            s.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&quot;", "\"")
        } else {
            s
        }
    }

    val tokenRegex = when (platform) {
        MessengerPlatform.TELEGRAM -> Regex(
            """<b>([\s\S]*?)</b>|<i>([\s\S]*?)</i>|<s>([\s\S]*?)</s>|<code>([\s\S]*?)</code>|<a\s+href="[^"]*">([\s\S]*?)</a>""",
        )
        MessengerPlatform.WHATSAPP -> Regex(
            """`([^`\n]+)`|\*([^*\n]+)\*|_([^_\n]+)_|~([^~\n]+)~""",
        )
        MessengerPlatform.MAX -> Regex(
            """`([^`\n]+)`|\[([^\]]+)]\(https?://[^)\s]+\)|\*\*([^*]+?)\*\*|~~([^~]+?)~~|(?<!\*)\*(?!\*)([^*\n]+?)(?<!\*)\*(?!\*)|(?<!\w)_(?!_)([^_\n]+?)(?<!_)_(?!\w)""",
        )
    }

    var cursor = 0
    for (m in tokenRegex.findAll(text)) {
        if (m.range.first > cursor) {
            append(unescapeHtml(text.substring(cursor, m.range.first)))
        }
        when (platform) {
            MessengerPlatform.TELEGRAM -> {
                val (content, style) = when {
                    m.groups[1] != null -> m.groupValues[1] to SpanStyle(fontWeight = FontWeight.Bold)
                    m.groups[2] != null -> m.groupValues[2] to SpanStyle(fontStyle = FontStyle.Italic)
                    m.groups[3] != null -> m.groupValues[3] to SpanStyle(textDecoration = TextDecoration.LineThrough)
                    m.groups[4] != null -> m.groupValues[4] to SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)
                    else -> m.groupValues[5] to SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                }
                pushStyle(style)
                append(unescapeHtml(content))
                pop()
            }
            MessengerPlatform.WHATSAPP -> {
                val (content, style) = when {
                    m.groups[1] != null -> m.groupValues[1] to SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)
                    m.groups[2] != null -> m.groupValues[2] to SpanStyle(fontWeight = FontWeight.Bold)
                    m.groups[3] != null -> m.groupValues[3] to SpanStyle(fontStyle = FontStyle.Italic)
                    else -> m.groupValues[4] to SpanStyle(textDecoration = TextDecoration.LineThrough)
                }
                pushStyle(style)
                append(content)
                pop()
            }
            MessengerPlatform.MAX -> {
                val (content, style) = when {
                    m.groups[1] != null -> m.groupValues[1] to SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)
                    m.groups[2] != null -> m.groupValues[2] to SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                    m.groups[3] != null -> m.groupValues[3] to SpanStyle(fontWeight = FontWeight.Bold)
                    m.groups[4] != null -> m.groupValues[4] to SpanStyle(textDecoration = TextDecoration.LineThrough)
                    m.groups[5] != null -> m.groupValues[5] to SpanStyle(fontStyle = FontStyle.Italic)
                    else -> m.groupValues[6] to SpanStyle(fontStyle = FontStyle.Italic)
                }
                pushStyle(style)
                append(content)
                pop()
            }
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) {
        append(unescapeHtml(text.substring(cursor)))
    }
}

@Composable
private fun MediaThumbnailTile(
    attachment: MediaAttachment,
    enabled: Boolean,
    canMoveLeft: Boolean = false,
    canMoveRight: Boolean = false,
    onMoveLeft: () -> Unit = {},
    onMoveRight: () -> Unit = {},
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val s = LocalStrings.current
    var thumbnail by remember(attachment.localPath) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(attachment.localPath, attachment.isVideo) {
        thumbnail = withContext(Dispatchers.IO) {
            loadMediaThumbnail(attachment.localPath, attachment.isVideo)
        }
    }

    Box(
        modifier = Modifier
            .size(104.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        val bmp = thumbnail
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = attachment.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (attachment.isVideo) Icons.Default.Videocam else Icons.Default.AttachFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        if (attachment.isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = s.videoContentDescription,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (enabled && (canMoveLeft || canMoveRight)) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (canMoveLeft) {
                    IconButton(
                        onClick = onMoveLeft,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = s.moveMediaLeftDescription,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (canMoveRight) {
                    IconButton(
                        onClick = onMoveRight,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = s.moveMediaRightDescription,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        if (enabled) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f)),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = s.removeContentDescription,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = attachment.fileName,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MediaPreviewDialog(
    attachment: MediaAttachment,
    canRemove: Boolean,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var fullImage by remember(attachment.localPath) { mutableStateOf<ImageBitmap?>(null) }
    if (!attachment.isVideo) {
        LaunchedEffect(attachment.localPath) {
            fullImage = withContext(Dispatchers.IO) { loadFullImage(attachment.localPath) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = attachment.fileName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (attachment.isVideo) {
                    VideoPreviewPlayer(
                        localPath = attachment.localPath,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    val bmp = fullImage
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = attachment.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(s.loadingEllipsis, color = Color.White)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(s.close)
            }
        },
        dismissButton = {
            if (canRemove) {
                TextButton(onClick = onRemove) {
                    Text(s.removeFromPost)
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupsScreen(
    groups: List<AudienceGroup>,
    recipients: List<Recipient>,
    profiles: List<PreferenceProfile>,
    repository: ChatPosterRepository,
    onDataChanged: () -> Unit,
    preferTelegramForPlus7: Boolean,
    onComposeForGroup: (String) -> Unit,
    onCreateGroup: (String) -> Unit,
    onRenameGroup: (groupId: String, newName: String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onSaveRecipient: (
        id: String?,
        name: String,
        phone: String?,
        isGroup: Boolean,
        profileId: String?,
        notes: String,
        groupIds: Set<String>,
        channels: Map<MessengerPlatform, Pair<Boolean, Boolean>>,
        textOnly: Boolean,
    ) -> Unit,
) {
    val s = LocalStrings.current
    var newGroupName by remember { mutableStateOf("") }
    var selectedGroupId by remember { mutableStateOf<String?>(groups.firstOrNull()?.id) }
    var editingRecipient by remember { mutableStateOf<Recipient?>(null) }
    var manageMembersGroup by remember { mutableStateOf<AudienceGroup?>(null) }
    var groupPendingRename by remember { mutableStateOf<AudienceGroup?>(null) }
    var groupPendingDelete by remember { mutableStateOf<AudienceGroup?>(null) }

    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val groupsById = remember(groups) { groups.associateBy { it.id } }

    if (selectedGroupId == null || selectedGroupId !in groupsById) {
        selectedGroupId = groups.firstOrNull()?.id
    }
    val selectedGroup = selectedGroupId?.let { groupsById[it] }

    val memberCountByGroup = remember(recipients) {
        val counts = mutableMapOf<String, Int>()
        for (r in recipients) {
            for (gid in r.groupIds) {
                counts[gid] = (counts[gid] ?: 0) + 1
            }
        }
        counts
    }

    val groupMembers = remember(recipients, selectedGroupId) {
        if (selectedGroupId == null) emptyList()
        else recipients.filter { selectedGroupId in it.groupIds }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = newGroupName,
                onValueChange = { newGroupName = it },
                label = { Text(s.newGroupLabel) },
                placeholder = { Text(s.newGroupPlaceholder) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    if (newGroupName.isNotBlank()) {
                        onCreateGroup(newGroupName)
                        newGroupName = ""
                    }
                },
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(s.createButton)
            }
        }

        if (groups.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    s.groupsEmptyHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (group in groups) {
                    val count = memberCountByGroup[group.id] ?: 0
                    FilterChip(
                        selected = selectedGroupId == group.id,
                        onClick = { selectedGroupId = group.id },
                        label = { Text("${group.name} ($count)") },
                    )
                }
            }

            selectedGroup?.let { grp ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = s.groupHeaderSummary(grp.name, groupMembers.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { groupPendingRename = grp }) {
                                    Icon(Icons.Default.Edit, contentDescription = s.renameGroupDescription)
                                }
                                IconButton(onClick = { groupPendingDelete = grp }) {
                                    Icon(Icons.Default.Delete, contentDescription = s.deleteGroupDescription)
                                }
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Button(onClick = { onComposeForGroup(grp.id) }) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(s.writePostButton, maxLines = 1)
                            }
                            OutlinedButton(onClick = { manageMembersGroup = grp }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(s.membersButton, maxLines = 1)
                            }
                        }
                    }
                }

                if (groupMembers.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            s.groupEmptyMembersHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(groupMembers, key = { it.id }) { recipient ->
                            RecipientRowCard(
                                recipient = recipient,
                                groupsById = groupsById,
                                profilesById = profilesById,
                                showRemoveFromGroup = true,
                                onRemoveFromGroup = {
                                    repository.setRecipientInGroup(recipient.id, grp.id, member = false)
                                    onDataChanged()
                                },
                                onEdit = { editingRecipient = recipient },
                                onDelete = null,
                            )
                        }
                    }
                }
            }
        }
    }

    manageMembersGroup?.let { grp ->
        GroupMembersPickerDialog(
            group = grp,
            allRecipients = recipients,
            onToggleMember = { recipientId, member ->
                repository.setRecipientInGroup(
                    recipientId = recipientId,
                    groupId = grp.id,
                    member = member,
                    preferTelegramForPlus7 = preferTelegramForPlus7,
                )
                onDataChanged()
            },
            onDismiss = { manageMembersGroup = null },
        )
    }

    groupPendingRename?.let { grp ->
        var draftName by remember(grp.id) { mutableStateOf(grp.name) }
        AlertDialog(
            onDismissRequest = { groupPendingRename = null },
            title = { Text(s.renameGroupDialogTitle) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text(s.groupNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = draftName.trim().isNotEmpty(),
                    onClick = {
                        onRenameGroup(grp.id, draftName.trim())
                        groupPendingRename = null
                    },
                ) {
                    Text(s.saveButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { groupPendingRename = null }) {
                    Text(s.cancel)
                }
            },
        )
    }

    groupPendingDelete?.let { grp ->
        AlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            title = { Text(s.deleteGroupDialogTitle(grp.name)) },
            text = { Text(s.deleteGroupDialogBody) },
            confirmButton = {
                Button(onClick = {
                    onDeleteGroup(grp.id)
                    if (selectedGroupId == grp.id) selectedGroupId = null
                    groupPendingDelete = null
                }) {
                    Text(s.deleteButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { groupPendingDelete = null }) {
                    Text(s.cancel)
                }
            },
        )
    }

    editingRecipient?.let { rec ->
        RecipientEditorDialog(
            initial = rec,
            groups = groups,
            profiles = profiles,
            preferTelegramForPlus7 = preferTelegramForPlus7,
            onDismiss = { editingRecipient = null },
            onSave = { name, phone, isGroup, profileId, notes, groupIds, channels, textOnly ->
                onSaveRecipient(rec.id, name, phone, isGroup, profileId, notes, groupIds, channels, textOnly)
                editingRecipient = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactsDirectoryScreen(
    groups: List<AudienceGroup>,
    recipients: List<Recipient>,
    profiles: List<PreferenceProfile>,
    bridge: MessengerBridge,
    repository: ChatPosterRepository,
    onDataChanged: () -> Unit,
    preferTelegramForPlus7: Boolean,
    onImportDeviceContacts: (((Result<Int>) -> Unit) -> Unit)?,
    onSaveRecipient: (
        id: String?,
        name: String,
        phone: String?,
        isGroup: Boolean,
        profileId: String?,
        notes: String,
        groupIds: Set<String>,
        channels: Map<MessengerPlatform, Pair<Boolean, Boolean>>,
        textOnly: Boolean,
    ) -> Unit,
    onDeleteRecipient: (String) -> Unit,
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var platformFilter by remember { mutableStateOf<MessengerPlatform?>(null) }
    var onlyGroupChats by remember { mutableStateOf(false) }
    var editingRecipient by remember { mutableStateOf<Recipient?>(null) }
    var showAddRecipientDialog by remember { mutableStateOf(false) }
    var syncNotice by remember { mutableStateOf<String?>(null) }

    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val groupsById = remember(groups) { groups.associateBy { it.id } }

    val filteredRecipients = remember(recipients, searchQuery, platformFilter, onlyGroupChats) {
        val q = searchQuery.trim().lowercase()
        recipients.filter { r ->
            val matchesPlatform = platformFilter == null || r.channels[platformFilter]?.isAvailable == true
            val matchesType = !onlyGroupChats || r.isGroup
            val matchesSearch = q.isEmpty() ||
                r.name.lowercase().contains(q) ||
                (r.phoneE164?.lowercase()?.contains(q) == true) ||
                r.channels.values.any { it.displayHandle.lowercase().contains(q) }
            matchesPlatform && matchesType && matchesSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = {
                editingRecipient = null
                showAddRecipientDialog = true
            }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(s.addContactButton)
            }

            if (onImportDeviceContacts != null) {
                OutlinedButton(onClick = {
                    syncNotice = s.importingPhoneContacts
                    onImportDeviceContacts { res ->
                        res.onSuccess { count ->
                            onDataChanged()
                            syncNotice = s.phoneBookImported(count)
                        }.onFailure {
                            syncNotice = s.phoneBookError(it.message.orEmpty())
                        }
                    }
                }) {
                    Icon(Icons.Default.Contacts, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(s.importFromPhoneButton)
                }
            }

            OutlinedButton(onClick = {
                scope.launch {
                    syncNotice = s.loadingChatsFrom("Telegram")
                    bridge.getChats(MessengerPlatform.TELEGRAM)
                        .onSuccess { chats ->
                            val n = repository.importRemoteChats(chats)
                            onDataChanged()
                            syncNotice = s.chatsImported("Telegram", n)
                        }
                        .onFailure { syncNotice = "Telegram: ${it.message}" }
                }
            }) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Telegram")
            }

            OutlinedButton(onClick = {
                scope.launch {
                    syncNotice = s.loadingChatsFrom("WhatsApp")
                    bridge.getChats(MessengerPlatform.WHATSAPP)
                        .onSuccess { chats ->
                            val n = repository.importRemoteChats(chats)
                            onDataChanged()
                            syncNotice = s.chatsImported("WhatsApp", n)
                        }
                        .onFailure { syncNotice = "WhatsApp: ${it.message}" }
                }
            }) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("WhatsApp")
            }

            OutlinedButton(onClick = {
                scope.launch {
                    syncNotice = s.loadingChatsFrom("MAX")
                    bridge.getChats(MessengerPlatform.MAX)
                        .onSuccess { chats ->
                            val n = repository.importRemoteChats(chats)
                            onDataChanged()
                            syncNotice = s.chatsImported("MAX", n)
                        }
                        .onFailure { syncNotice = "MAX: ${it.message}" }
                }
            }) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("MAX")
            }

            OutlinedButton(onClick = {
                scope.launch {
                    val phones = recipients.mapNotNull { it.phoneE164?.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (phones.isEmpty()) {
                        syncNotice = s.noPhonesToCheck
                        return@launch
                    }
                    syncNotice = s.checkingWaPhones(phones.size)
                    bridge.checkPhones(MessengerPlatform.WHATSAPP, phones)
                        .onSuccess { results ->
                            val updated = repository.applyPhoneCheckResults(MessengerPlatform.WHATSAPP, results)
                            val found = results.count { it.available }
                            onDataChanged()
                            syncNotice = s.waCheckResult(found, phones.size, updated)
                        }
                        .onFailure { syncNotice = s.waCheckError(it.message.orEmpty()) }
                }
            }) {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(s.checkWaButton)
            }
        }

        syncNotice?.let { notice ->
            Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text(s.searchContactsLabel(recipients.size)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = s.clearDescription)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = platformFilter == null && !onlyGroupChats,
                onClick = { platformFilter = null; onlyGroupChats = false },
                label = { Text(s.filterAll(recipients.size)) },
            )
            for (p in MessengerPlatform.entries) {
                val cnt = remember(recipients, p) { recipients.count { it.channels[p]?.isAvailable == true } }
                FilterChip(
                    selected = platformFilter == p,
                    onClick = { platformFilter = if (platformFilter == p) null else p },
                    label = { Text("${p.shortLabel} ($cnt)") },
                )
            }
            FilterChip(
                selected = onlyGroupChats,
                onClick = { onlyGroupChats = !onlyGroupChats },
                label = { Text(s.filterOnlyGroupChats) },
            )
        }

        Text(
            text = s.shownCount(filteredRecipients.size, recipients.size),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filteredRecipients, key = { it.id }) { recipient ->
                RecipientRowCard(
                    recipient = recipient,
                    groupsById = groupsById,
                    profilesById = profilesById,
                    showRemoveFromGroup = false,
                    onRemoveFromGroup = {},
                    onEdit = {
                        editingRecipient = recipient
                        showAddRecipientDialog = true
                    },
                    onDelete = { onDeleteRecipient(recipient.id) },
                )
            }
        }
    }

    if (showAddRecipientDialog) {
        RecipientEditorDialog(
            initial = editingRecipient,
            groups = groups,
            profiles = profiles,
            preferTelegramForPlus7 = preferTelegramForPlus7,
            onDismiss = { showAddRecipientDialog = false },
            onSave = { name, phone, isGroup, profileId, notes, groupIds, channels, textOnly ->
                onSaveRecipient(
                    editingRecipient?.id,
                    name,
                    phone,
                    isGroup,
                    profileId,
                    notes,
                    groupIds,
                    channels,
                    textOnly,
                )
                showAddRecipientDialog = false
            },
        )
    }
}

@Composable
private fun RecipientRowCard(
    recipient: Recipient,
    groupsById: Map<String, AudienceGroup>,
    profilesById: Map<String, PreferenceProfile>,
    showRemoveFromGroup: Boolean,
    onRemoveFromGroup: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val s = LocalStrings.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val kindTag = if (recipient.isGroup) s.groupChatBadge else ""
                val textOnlyTag = if (recipient.textOnly) s.textOnlyBadge else ""
                Text(
                    text = "$kindTag$textOnlyTag${recipient.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                recipient.phoneE164?.let { phone ->
                    val maxHint = if (!recipient.isEligibleForMaxLookup()) s.nonRuPhoneHint else ""
                    Text(
                        text = "$phone$maxHint",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val groupNames = recipient.groupIds.mapNotNull { groupsById[it]?.name }
                if (groupNames.isNotEmpty()) {
                    Text(
                        text = s.groupsPrefix(groupNames.joinToString()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val activeChannels = MessengerPlatform.entries.mapNotNull { p ->
                    val ch = recipient.channels[p] ?: return@mapNotNull null
                    when {
                        ch.isAvailable && ch.isEnabled -> "✅ ${p.shortLabel}"
                        ch.isAvailable -> "⚪ ${p.shortLabel}"
                        else -> null
                    }
                }
                val prefName = recipient.preferenceProfileId?.let { profilesById[it] }?.let { s.preferenceProfileName(it) }
                Text(
                    text = buildString {
                        append(s.channelsPrefix)
                        append(if (activeChannels.isEmpty()) s.channelsNone else activeChannels.joinToString("  "))
                        if (prefName != null) append(s.profileSuffix(prefName))
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showRemoveFromGroup) {
                    TextButton(onClick = onRemoveFromGroup) {
                        Text(s.removeFromGroupButton)
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = s.editDescription)
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = s.deleteDescription)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupMembersPickerDialog(
    group: AudienceGroup,
    allRecipients: List<Recipient>,
    onToggleMember: (recipientId: String, member: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }

    val pickerEntries = remember(allRecipients, query, group.id) {
        buildGroupPickerEntries(
            recipients = allRecipients,
            groupId = group.id,
            query = query,
        )
    }

    var expandedParents by remember(group.id) {
        mutableStateOf(
            pickerEntries
                .filterIsInstance<GroupPickerEntry.TopicGroup>()
                .filter { it.selectedCount > 0 }
                .map { it.parentKey }
                .toSet()
        )
    }

    val matchedCount = remember(pickerEntries) {
        pickerEntries.sumOf { entry ->
            when (entry) {
                is GroupPickerEntry.Single -> 1
                is GroupPickerEntry.TopicGroup -> entry.topics.size
            }
        }
    }

    val selectedCount = remember(allRecipients, group.id) {
        allRecipients.count { group.id in it.groupIds }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.groupMembersDialogTitle(group.name, selectedCount)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(s.searchByNameOrPhone) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = s.clearDescription)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    s.foundCount(matchedCount, allRecipients.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(
                        items = pickerEntries,
                        key = { entry ->
                            when (entry) {
                                is GroupPickerEntry.Single -> "single:${entry.recipient.id}"
                                is GroupPickerEntry.TopicGroup -> "topicGroup:${entry.parentKey}"
                            }
                        },
                    ) { entry ->
                        when (entry) {
                            is GroupPickerEntry.Single -> {
                                val recipient = entry.recipient
                                val isMember = entry.sortSelected
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onToggleMember(recipient.id, !isMember) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = isMember,
                                        onCheckedChange = { checked -> onToggleMember(recipient.id, checked) },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        val prefix = if (recipient.isGroup) s.chatPrefix else ""
                                        Text(
                                            text = "$prefix${recipient.name}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isMember) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                        recipient.phoneE164?.let { phone ->
                                            Text(
                                                text = phone,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }

                            is GroupPickerEntry.TopicGroup -> {
                                val isExpanded = query.isNotBlank() || entry.parentKey in expandedParents
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                expandedParents = if (entry.parentKey in expandedParents) {
                                                    expandedParents - entry.parentKey
                                                } else {
                                                    expandedParents + entry.parentKey
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (isExpanded) {
                                                Icons.Default.KeyboardArrowDown
                                            } else {
                                                Icons.AutoMirrored.Filled.KeyboardArrowRight
                                            },
                                            contentDescription = if (isExpanded) {
                                                s.collapseTopicsDescription
                                            } else {
                                                s.expandTopicsDescription
                                            },
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${s.chatPrefix}${entry.parentTitle}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (entry.selectedCount > 0) FontWeight.SemiBold else FontWeight.Medium,
                                            )
                                            Text(
                                                text = "${entry.platform.shortLabel} · ${s.topicsSummary(entry.selectedCount, entry.topics.size)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (entry.selectedCount > 0) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                            )
                                        }
                                    }
                                    if (isExpanded) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 24.dp),
                                        ) {
                                            entry.topics.forEach { topic ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable { onToggleMember(topic.recipient.id, !topic.isMember) }
                                                        .padding(vertical = 1.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Checkbox(
                                                        checked = topic.isMember,
                                                        onCheckedChange = { checked ->
                                                            onToggleMember(topic.recipient.id, checked)
                                                        },
                                                    )
                                                    Text(
                                                        text = "# ${topic.topicTitle}",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (topic.isMember) FontWeight.SemiBold else FontWeight.Normal,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(s.doneButton)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientEditorDialog(
    initial: Recipient?,
    groups: List<AudienceGroup>,
    profiles: List<PreferenceProfile>,
    preferTelegramForPlus7: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        phone: String?,
        isGroup: Boolean,
        profileId: String?,
        notes: String,
        groupIds: Set<String>,
        channels: Map<MessengerPlatform, Pair<Boolean, Boolean>>,
        textOnly: Boolean,
    ) -> Unit,
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phoneE164 ?: "") }
    var isGroup by remember { mutableStateOf(initial?.isGroup ?: false) }
    var textOnly by remember { mutableStateOf(initial?.textOnly ?: false) }
    var selectedProfileId by remember { mutableStateOf(initial?.preferenceProfileId) }
    var selectedGroups by remember { mutableStateOf(initial?.groupIds ?: emptySet()) }

    var tgAvailable by remember { mutableStateOf(initial?.channels?.get(MessengerPlatform.TELEGRAM)?.isAvailable ?: true) }
    var tgEnabled by remember { mutableStateOf(initial?.channels?.get(MessengerPlatform.TELEGRAM)?.isEnabled ?: true) }
    var waAvailable by remember { mutableStateOf(initial?.channels?.get(MessengerPlatform.WHATSAPP)?.isAvailable ?: false) }
    var waEnabled by remember { mutableStateOf(initial?.channels?.get(MessengerPlatform.WHATSAPP)?.isEnabled ?: false) }
    var maxAvailable by remember { mutableStateOf(initial?.channels?.get(MessengerPlatform.MAX)?.isAvailable ?: false) }
    var maxEnabled by remember { mutableStateOf(initial?.channels?.get(MessengerPlatform.MAX)?.isEnabled ?: false) }

    val phoneTrimmed = phone.trim()
    val nonRuPhone = phoneTrimmed.isNotEmpty() && !phoneTrimmed.startsWith("+7")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) s.newContactDialogTitle else s.editContactDialogTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.nameOrChatLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(s.phoneLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (nonRuPhone) {
                    Text(
                        s.nonRuMaxAutoHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isGroup, onCheckedChange = { isGroup = it })
                    Text(s.isGroupChatLabel)
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = textOnly, onCheckedChange = { textOnly = it })
                        Text(s.textOnlyLabel)
                    }
                    if (textOnly) {
                        Text(
                            text = s.textOnlyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }

                Text(s.preferenceProfileSectionTitle, style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (profile in profiles) {
                        FilterChip(
                            selected = selectedProfileId == profile.id,
                            onClick = {
                                selectedProfileId = profile.id
                                tgEnabled = tgAvailable && (MessengerPlatform.TELEGRAM in profile.platforms)
                                waEnabled = waAvailable && (MessengerPlatform.WHATSAPP in profile.platforms)
                                maxEnabled = maxAvailable && (MessengerPlatform.MAX in profile.platforms)
                            },
                            label = { Text(s.preferenceProfileName(profile)) },
                        )
                    }
                }

                Text(s.channelsSectionTitle, style = MaterialTheme.typography.labelLarge)
                ChannelToggleRow(
                    label = "Telegram",
                    available = tgAvailable,
                    enabled = tgEnabled,
                    onAvailableChange = { tgAvailable = it; if (!it) tgEnabled = false },
                    onEnabledChange = { tgEnabled = it },
                )
                ChannelToggleRow(
                    label = "WhatsApp",
                    available = waAvailable,
                    enabled = waEnabled,
                    onAvailableChange = { waAvailable = it; if (!it) waEnabled = false },
                    onEnabledChange = { waEnabled = it },
                )
                ChannelToggleRow(
                    label = "MAX",
                    available = maxAvailable,
                    enabled = maxEnabled,
                    onAvailableChange = { maxAvailable = it; if (!it) maxEnabled = false },
                    onEnabledChange = { maxEnabled = it },
                )

                if (groups.isNotEmpty()) {
                    Text(s.audienceGroupsSectionTitle, style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (g in groups) {
                            val selected = g.id in selectedGroups
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val wasEmpty = selectedGroups.isEmpty()
                                    selectedGroups = if (selected) selectedGroups - g.id else selectedGroups + g.id
                                    if (!selected && wasEmpty && preferTelegramForPlus7 && tgAvailable && waAvailable) {
                                        val isPlus7 = phone.trim().startsWith("+7") ||
                                            (initial?.hasPlus7PhoneOrWhatsApp() == true)
                                        if (isPlus7) {
                                            tgEnabled = true
                                            waEnabled = false
                                        }
                                    }
                                },
                                label = { Text(g.name) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            name,
                            phone.takeIf { it.isNotBlank() },
                            isGroup,
                            selectedProfileId,
                            initial?.notes ?: "",
                            selectedGroups,
                            mapOf(
                                MessengerPlatform.TELEGRAM to (tgAvailable to tgEnabled),
                                MessengerPlatform.WHATSAPP to (waAvailable to waEnabled),
                                MessengerPlatform.MAX to (maxAvailable to maxEnabled),
                            ),
                            textOnly,
                        )
                    }
                },
            ) {
                Text(s.saveButton)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        },
    )
}

@Composable
private fun ChannelToggleRow(
    label: String,
    available: Boolean,
    enabled: Boolean,
    onAvailableChange: (Boolean) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
) {
    val s = LocalStrings.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.width(88.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = available, onCheckedChange = onAvailableChange)
            Text(s.channelAvailableLabel, style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = enabled, enabled = available, onCheckedChange = onEnabledChange)
            Text(s.channelSendLabel, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionsScreen(
    bridge: MessengerBridge,
    repository: ChatPosterRepository,
    syncStorage: SyncFileStorage?,
    onDataSynced: () -> Unit,
    onShareQrPng: ((base64Png: String, label: String) -> Unit)? = null,
    updateState: UpdateState = UpdateState.Idle,
    canCheckUpdates: Boolean = false,
    onCheckUpdates: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    preferTelegramForPlus7: Boolean = true,
    onPreferTelegramForPlus7Change: (Boolean) -> Unit = {},
    onPlatformLoggedOut: (MessengerPlatform) -> Unit = {},
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var status by remember { mutableStateOf<EngineStatus?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var infoText by remember { mutableStateOf<String?>(null) }
    var syncPathLabel by remember { mutableStateOf(syncStorage?.currentLocationLabel()) }
    var syncStatusText by remember { mutableStateOf<String?>(null) }
    var syncIsError by remember { mutableStateOf(false) }

    // WhatsApp pairing code (no QR needed on phone)
    var waPhone by remember { mutableStateOf("") }
    var waBusy by remember { mutableStateOf(false) }
    var waFeedback by remember { mutableStateOf<String?>(null) }
    var waIsError by remember { mutableStateOf(false) }

    // Telegram login form fields
    var tgApiId by remember { mutableStateOf("") }
    var tgApiHash by remember { mutableStateOf("") }
    var tgPhone by remember { mutableStateOf("") }
    var tgCode by remember { mutableStateOf("") }
    var tgPassword by remember { mutableStateOf("") }

    // MAX login state
    var maxFeedback by remember { mutableStateOf<String?>(null) }
    var maxIsError by remember { mutableStateOf(false) }
    var maxBusy by remember { mutableStateOf(false) }

    // Live connection test state per platform
    var testingPlatforms by remember { mutableStateOf<Set<MessengerPlatform>>(emptySet()) }
    var testResults by remember { mutableStateOf<Map<MessengerPlatform, ConnectionTestResult>>(emptyMap()) }

    fun refresh() {
        scope.launch {
            errorText = null
            bridge.getStatus()
                .onSuccess { status = it }
                .onFailure { errorText = it.message ?: it.toString() }
        }
    }

    fun runConnectionTest(platform: MessengerPlatform) {
        if (platform in testingPlatforms) return
        scope.launch {
            testingPlatforms = testingPlatforms + platform
            val result = bridge.testConnection(platform).fold(
                onSuccess = { it },
                onFailure = {
                    ConnectionTestResult(
                        platform = platform,
                        ok = false,
                        error = it.message ?: it.toString(),
                    )
                },
            )
            testResults = testResults + (platform to result)
            testingPlatforms = testingPlatforms - platform
            bridge.getStatus().onSuccess { status = it }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    // Auto-poll while waiting for WhatsApp or MAX QR scan
    val waState = status?.platforms?.get(MessengerPlatform.WHATSAPP) ?: "DISCONNECTED"
    val maxStatePoll = status?.platforms?.get(MessengerPlatform.MAX) ?: "DISCONNECTED"
    LaunchedEffect(waState, maxStatePoll) {
        if (waState == "WAITING_QR" || maxStatePoll == "WAITING_QR") {
            while (true) {
                delay(2500L)
                bridge.getStatus().onSuccess { status = it }
                val curWa = status?.platforms?.get(MessengerPlatform.WHATSAPP)
                val curMax = status?.platforms?.get(MessengerPlatform.MAX)
                if (curWa != "WAITING_QR" && curMax != "WAITING_QR") break
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(s.connectionsTitle, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = testingPlatforms.isEmpty(),
                    onClick = {
                        val connected = MessengerPlatform.entries.filter {
                            status?.platforms?.get(it) == "CONNECTED"
                        }
                        val toTest = connected.ifEmpty { MessengerPlatform.entries }
                        for (p in toTest) {
                            runConnectionTest(p)
                        }
                    },
                ) {
                    Text(if (testingPlatforms.isNotEmpty()) s.testingConnectionEllipsis else s.testAllConnectionsButton)
                }
                OutlinedButton(onClick = { refresh() }) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(s.refreshButton)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                status?.let { s.goEngineVersion(it.engineVersion) } ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canCheckUpdates) {
                val hasUpdate = updateState is UpdateState.Available ||
                    updateState is UpdateState.Downloading ||
                    updateState is UpdateState.ReadyToInstall
                TextButton(
                    onClick = { if (hasUpdate) onOpenUpdateDialog() else onCheckUpdates() },
                    enabled = updateState !is UpdateState.Checking,
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when (updateState) {
                            is UpdateState.Checking -> s.checkingUpdates
                            is UpdateState.Available -> s.updateToVersion(updateState.info.version)
                            is UpdateState.Downloading -> s.loadingEllipsis
                            is UpdateState.ReadyToInstall -> s.installVersion(updateState.info.version)
                            else -> s.checkForUpdates
                        },
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        s.preferTelegramPlus7Label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        s.preferTelegramPlus7Hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = preferTelegramForPlus7,
                    onCheckedChange = onPreferTelegramForPlus7Change,
                )
            }
        }

        when (updateState) {
            is UpdateState.UpToDate -> Text(
                s.upToDateMessage(updateState.currentVersion),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            is UpdateState.Error -> if (updateState.info == null) {
                Text(
                    s.updatesErrorPrefix(updateState.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            else -> Unit
        }

        errorText?.let { err ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(err, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        infoText?.let { info ->
            Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        // --- WhatsApp Card ---
        val waUser = status?.whatsAppUser.orEmpty()
        val waQrBase64 = status?.whatsAppQrPngBase64.orEmpty()
        val waPairCode = status?.whatsAppPairingCode.orEmpty()
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("WhatsApp", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (waUser.isNotBlank()) "$waState ($waUser)" else waState,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                if (waState == "CONNECTED") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            enabled = MessengerPlatform.WHATSAPP !in testingPlatforms,
                            onClick = { runConnectionTest(MessengerPlatform.WHATSAPP) },
                        ) {
                            Text(
                                if (MessengerPlatform.WHATSAPP in testingPlatforms) {
                                    s.testingConnectionEllipsis
                                } else {
                                    s.testConnectionButton
                                },
                            )
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                bridge.logout(MessengerPlatform.WHATSAPP)
                                    .onSuccess {
                                        onPlatformLoggedOut(MessengerPlatform.WHATSAPP)
                                        testResults = testResults - MessengerPlatform.WHATSAPP
                                        waIsError = false
                                        waFeedback = s.waDisconnected
                                        refresh()
                                    }
                                    .onFailure { waIsError = true; waFeedback = s.errorPrefix(it.message.orEmpty()) }
                            }
                        }) {
                            Text(s.disconnectWhatsApp)
                        }
                    }
                } else {
                    Text(
                        s.waLoginHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = waPhone,
                        onValueChange = { waPhone = it },
                        label = { Text(s.waPhoneLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            enabled = !waBusy && waPhone.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    waBusy = true
                                    waIsError = false
                                    waFeedback = s.waRequestingCode
                                    bridge.pairWhatsAppByPhone(waPhone)
                                        .onSuccess { code ->
                                            waIsError = false
                                            waFeedback = s.waEnterCodeHint
                                            if (code.isNotBlank()) {
                                                clipboard.setText(AnnotatedString(code.replace("-", "")))
                                            }
                                            refresh()
                                        }
                                        .onFailure { waIsError = true; waFeedback = s.waErrorPrefix(it.message.orEmpty()) }
                                    waBusy = false
                                }
                            },
                        ) {
                            Text(if (waBusy) s.requestingEllipsis else s.waPairingCodeButton)
                        }
                        OutlinedButton(
                            enabled = !waBusy,
                            onClick = {
                                scope.launch {
                                    waBusy = true
                                    waIsError = false
                                    waFeedback = s.waRequestingQr
                                    bridge.startWhatsAppLogin()
                                        .onSuccess {
                                            waIsError = false
                                            waFeedback = s.waScanQrHint
                                            refresh()
                                        }
                                        .onFailure { waIsError = true; waFeedback = s.waErrorPrefix(it.message.orEmpty()) }
                                    waBusy = false
                                }
                            },
                        ) {
                            Text(s.showQrCodeButton)
                        }
                    }

                    if (waPairCode.isNotBlank() && waState == "WAITING_QR") {
                        Surface(
                            tonalElevation = 3.dp,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = waPairCode,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                OutlinedButton(onClick = {
                                    clipboard.setText(AnnotatedString(waPairCode.replace("-", "")))
                                    waIsError = false
                                    waFeedback = s.codeCopiedToClipboard(waPairCode)
                                }) {
                                    Text(s.copyButton)
                                }
                            }
                        }
                    }

                    if (waQrBase64.isNotBlank() && waState == "WAITING_QR") {
                        val bitmap = remember(waQrBase64) { decodeBase64Png(waQrBase64) }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "WhatsApp QR",
                                modifier = Modifier.size(220.dp),
                            )
                        }
                        if (onShareQrPng != null) {
                            OutlinedButton(onClick = { onShareQrPng(waQrBase64, "WhatsApp QR") }) {
                                Text(s.shareQrCodeButton)
                            }
                        }
                    }

                    waFeedback?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (waIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }

                testResults[MessengerPlatform.WHATSAPP]?.let { res ->
                    Text(
                        text = if (res.ok) s.connectionTestOk(res.latencyMs) else s.connectionTestFailed(res.error),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // --- Telegram Card ---
        val tgState = status?.platforms?.get(MessengerPlatform.TELEGRAM) ?: "DISCONNECTED"
        val tgUser = status?.telegramUser.orEmpty()
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Telegram (MTProto)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (tgUser.isNotBlank()) "$tgState ($tgUser)" else tgState,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                if (tgState == "CONNECTED") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            enabled = MessengerPlatform.TELEGRAM !in testingPlatforms,
                            onClick = { runConnectionTest(MessengerPlatform.TELEGRAM) },
                        ) {
                            Text(
                                if (MessengerPlatform.TELEGRAM in testingPlatforms) {
                                    s.testingConnectionEllipsis
                                } else {
                                    s.testConnectionButton
                                },
                            )
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                bridge.logout(MessengerPlatform.TELEGRAM)
                                    .onSuccess {
                                        onPlatformLoggedOut(MessengerPlatform.TELEGRAM)
                                        testResults = testResults - MessengerPlatform.TELEGRAM
                                        infoText = s.tgDisconnected
                                        refresh()
                                    }
                                    .onFailure { errorText = it.message }
                            }
                        }) {
                            Text(s.disconnectTelegram)
                        }
                    }
                } else {
                    Text(
                        s.tgApiHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = tgApiId,
                            onValueChange = { tgApiId = it.filter { ch -> ch.isDigit() } },
                            label = { Text("api_id") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = tgApiHash,
                            onValueChange = { tgApiHash = it },
                            label = { Text("api_hash") },
                            singleLine = true,
                            modifier = Modifier.weight(2f),
                        )
                    }
                    OutlinedTextField(
                        value = tgPhone,
                        onValueChange = { tgPhone = it },
                        label = { Text(s.tgPhoneLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = {
                        scope.launch {
                            errorText = null
                            val id = tgApiId.toIntOrNull() ?: 0
                            bridge.startTelegramLogin(id, tgApiHash, tgPhone)
                                .onSuccess {
                                    infoText = s.tgCodeSentHint
                                    refresh()
                                }
                                .onFailure { errorText = it.message }
                        }
                    }) {
                        Text(s.getCodeButton)
                    }

                    if (tgState == "WAITING_CODE") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = tgCode,
                                onValueChange = { tgCode = it },
                                label = { Text(s.tgCodeLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = tgPassword,
                                onValueChange = { tgPassword = it },
                                label = { Text(s.tg2faPasswordLabel) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Button(onClick = {
                            scope.launch {
                                errorText = null
                                bridge.submitTelegramCode(tgCode, tgPassword)
                                    .onSuccess {
                                        infoText = s.tgConnectedSuccess
                                        tgCode = ""
                                        tgPassword = ""
                                        refresh()
                                    }
                                    .onFailure { errorText = it.message }
                            }
                        }) {
                            Text(s.confirmLoginButton)
                        }
                    }
                }

                testResults[MessengerPlatform.TELEGRAM]?.let { res ->
                    Text(
                        text = if (res.ok) s.connectionTestOk(res.latencyMs) else s.connectionTestFailed(res.error),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // --- MAX Card (WebSocket web.max.ru — SMS & QR auth) ---
        val maxState = status?.platforms?.get(MessengerPlatform.MAX) ?: "DISCONNECTED"
        val maxUser = status?.maxUser.orEmpty()
        val maxQrBase64 = status?.maxQrPngBase64.orEmpty()
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("MAX (VK MAX)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (maxUser.isNotBlank()) "$maxState ($maxUser)" else maxState,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                if (maxState == "CONNECTED") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            enabled = MessengerPlatform.MAX !in testingPlatforms,
                            onClick = { runConnectionTest(MessengerPlatform.MAX) },
                        ) {
                            Text(
                                if (MessengerPlatform.MAX in testingPlatforms) {
                                    s.testingConnectionEllipsis
                                } else {
                                    s.testConnectionButton
                                },
                            )
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                bridge.logout(MessengerPlatform.MAX)
                                    .onSuccess {
                                        onPlatformLoggedOut(MessengerPlatform.MAX)
                                        testResults = testResults - MessengerPlatform.MAX
                                        maxIsError = false
                                        maxFeedback = s.maxDisconnected
                                        refresh()
                                    }
                                    .onFailure { maxIsError = true; maxFeedback = s.maxErrorPrefix(it.message.orEmpty()) }
                            }
                        }) {
                            Text(s.disconnectMax)
                        }
                    }
                } else {
                    Text(
                        s.maxQrHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            enabled = !maxBusy,
                            onClick = {
                                scope.launch {
                                    maxBusy = true
                                    maxIsError = false
                                    maxFeedback = s.maxRequestingQr
                                    errorText = null
                                    bridge.startMaxQrLogin()
                                        .onSuccess {
                                            maxIsError = false
                                            maxFeedback = s.maxScanQrHint
                                            refresh()
                                        }
                                        .onFailure {
                                            maxIsError = true
                                            maxFeedback = s.maxErrorPrefix(it.message.orEmpty())
                                        }
                                    maxBusy = false
                                }
                            },
                        ) {
                            Text(if (maxBusy) s.requestingEllipsis else s.connectMaxQrButton)
                        }
                        if (onShareQrPng != null && maxQrBase64.isNotBlank() && maxState == "WAITING_QR") {
                            OutlinedButton(onClick = { onShareQrPng(maxQrBase64, "MAX QR") }) {
                                Text(s.shareQrCodeButton)
                            }
                        }
                    }

                    if (maxQrBase64.isNotBlank() && maxState == "WAITING_QR") {
                        val bitmap = remember(maxQrBase64) { decodeBase64Png(maxQrBase64) }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "MAX QR",
                                modifier = Modifier.size(220.dp),
                            )
                        }
                    }

                    maxFeedback?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (maxIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }

                testResults[MessengerPlatform.MAX]?.let { res ->
                    Text(
                        text = if (res.ok) s.connectionTestOk(res.latencyMs) else s.connectionTestFailed(res.error),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // --- Google Drive / JSON Sync Card ---
        if (syncStorage != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        s.syncCardTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        s.syncCardDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = s.syncFileLabel(syncPathLabel),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            enabled = syncPathLabel != null,
                            onClick = {
                                SyncCoordinator.syncNow(repository, syncStorage)
                                    .onSuccess { msg ->
                                        syncIsError = false
                                        syncStatusText = msg
                                        onDataSynced()
                                    }
                                    .onFailure { err ->
                                        syncIsError = true
                                        syncStatusText = s.syncErrorPrefix(err.message.orEmpty())
                                    }
                            },
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(s.syncNowButton)
                        }
                        OutlinedButton(onClick = {
                            syncStorage.chooseExistingFile { res ->
                                res.onSuccess { label ->
                                    syncPathLabel = label
                                    syncIsError = false
                                    syncStatusText = s.syncFileSelectedHint
                                }.onFailure { err ->
                                    syncIsError = true
                                    syncStatusText = s.errorPrefix(err.message.orEmpty())
                                }
                            }
                        }) {
                            Text(s.chooseSyncFileButton)
                        }
                        OutlinedButton(onClick = {
                            syncStorage.createNewFile { res ->
                                res.onSuccess { label ->
                                    syncPathLabel = label
                                    SyncCoordinator.syncNow(repository, syncStorage)
                                        .onSuccess { msg ->
                                            syncIsError = false
                                            syncStatusText = msg
                                            onDataSynced()
                                        }
                                        .onFailure { err ->
                                            syncIsError = true
                                            syncStatusText = s.errorPrefix(err.message.orEmpty())
                                        }
                                }.onFailure { err ->
                                    syncIsError = true
                                    syncStatusText = s.errorPrefix(err.message.orEmpty())
                                }
                            }
                        }) {
                            Text(s.createOnDriveButton)
                        }
                    }
                    syncStatusText?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (syncIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }
        }

        val supportUriHandler = LocalUriHandler.current
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = Color(0xFFF57507),
                    )
                    Text(
                        s.supportProjectTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    s.supportProjectDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { supportUriHandler.openUri("https://www.donationalerts.com/r/vladlerkin") },
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color(0xFFF57507),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(s.supportProjectButton)
                }
            }
        }
    }
}
