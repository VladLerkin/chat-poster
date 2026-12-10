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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.chatposter.bridge.EngineStatus
import com.chatposter.bridge.MessengerBridge
import com.chatposter.db.ChatPosterRepository
import com.chatposter.domain.AudienceGroup
import com.chatposter.domain.DeliveryPlanner
import com.chatposter.domain.MarkdownConverter
import com.chatposter.domain.MediaAttachment
import com.chatposter.domain.MessengerPlatform
import com.chatposter.domain.PreferenceProfile
import com.chatposter.domain.Recipient
import com.chatposter.domain.SendBatchProgress
import com.chatposter.domain.SendItemStatus
import com.chatposter.domain.SendQueueRunner
import com.chatposter.sync.SyncCoordinator
import com.chatposter.sync.SyncFileStorage
import com.chatposter.update.AppUpdateInfo
import com.chatposter.update.AppUpdateManager
import com.chatposter.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppTab(val label: String) {
    COMPOSER("Пост"),
    GROUPS("Группы"),
    CONTACTS("Контакты"),
    CONNECTIONS("Подключения"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPosterApp(
    repository: ChatPosterRepository,
    bridge: MessengerBridge,
    syncStorage: SyncFileStorage? = null,
    updateManager: AppUpdateManager? = null,
    appVersion: String? = null,
    onPickMedia: () -> List<MediaAttachment> = { emptyList() },
    onPickMediaAsync: (((List<MediaAttachment>) -> Unit) -> Unit)? = null,
    onImportDeviceContacts: (((Result<Int>) -> Unit) -> Unit)? = null,
    onShareQrPng: ((base64Png: String, label: String) -> Unit)? = null,
    incomingSharedMedia: List<MediaAttachment> = emptyList(),
    incomingSharedText: String? = null,
    onIncomingShareConsumed: () -> Unit = {},
) {
    val appScope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(AppTab.COMPOSER) }
    var preselectedGroupIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var postField by remember { mutableStateOf(TextFieldValue("")) }
    var attachments by remember { mutableStateOf<List<MediaAttachment>>(emptyList()) }
    var groups by remember { mutableStateOf<List<AudienceGroup>>(emptyList()) }
    var profiles by remember { mutableStateOf<List<PreferenceProfile>>(emptyList()) }
    var recipients by remember { mutableStateOf<List<Recipient>>(emptyList()) }
    var currentVersion by remember(appVersion) { mutableStateOf(appVersion.orEmpty()) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(incomingSharedMedia, incomingSharedText) {
        if (incomingSharedMedia.isNotEmpty() || !incomingSharedText.isNullOrBlank()) {
            if (incomingSharedMedia.isNotEmpty()) {
                attachments = (attachments + incomingSharedMedia).distinctBy { it.localPath }
            }
            if (!incomingSharedText.isNullOrBlank()) {
                val cur = postField.text
                val combined = if (cur.isBlank()) incomingSharedText else "$cur\n$incomingSharedText"
                postField = TextFieldValue(combined, TextRange(combined.length))
            }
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
                        updateState = UpdateState.Error(err.message ?: "Ошибка проверки обновлений")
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
                updateState = UpdateState.Error(err.message ?: "Ошибка установки обновления", info = info)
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
                                    "Загрузка$pct"
                                }
                                else -> "v${availableInfo.version}"
                            }
                            AssistChip(
                                onClick = { showUpdateDialog = true },
                                label = { Text(label) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.CloudDownload,
                                        contentDescription = "Доступно обновление",
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = activeTab == AppTab.COMPOSER,
                        onClick = { activeTab = AppTab.COMPOSER },
                        icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        label = { Text(AppTab.COMPOSER.label) },
                    )
                    NavigationBarItem(
                        selected = activeTab == AppTab.GROUPS,
                        onClick = { activeTab = AppTab.GROUPS },
                        icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                        label = { Text(AppTab.GROUPS.label) },
                    )
                    NavigationBarItem(
                        selected = activeTab == AppTab.CONTACTS,
                        onClick = { activeTab = AppTab.CONTACTS },
                        icon = { Icon(Icons.Default.Contacts, contentDescription = null) },
                        label = { Text(AppTab.CONTACTS.label) },
                    )
                    NavigationBarItem(
                        selected = activeTab == AppTab.CONNECTIONS,
                        onClick = { activeTab = AppTab.CONNECTIONS },
                        icon = { Icon(Icons.Default.Hub, contentDescription = null) },
                        label = { Text(AppTab.CONNECTIONS.label) },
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
                        postField = postField,
                        onPostFieldChange = { postField = it },
                        attachments = attachments,
                        onAttachmentsChange = { attachments = it },
                        bridge = bridge,
                        repository = repository,
                        onPickMedia = onPickMedia,
                        onPickMediaAsync = onPickMediaAsync,
                    )

                    AppTab.GROUPS -> GroupsScreen(
                        groups = groups,
                        recipients = recipients,
                        profiles = profiles,
                        bridge = bridge,
                        repository = repository,
                        onDataChanged = { reloadData() },
                        onComposeForGroup = { groupId ->
                            preselectedGroupIds = setOf(groupId)
                            activeTab = AppTab.COMPOSER
                        },
                        onCreateGroup = { name ->
                            repository.createAudienceGroup(name)
                            reloadData()
                        },
                        onDeleteGroup = { groupId ->
                            repository.deleteAudienceGroup(groupId)
                            reloadData()
                        },
                        onSaveRecipient = { id, name, phone, isGroup, profileId, notes, groupIds, channels ->
                            repository.saveRecipient(
                                id = id ?: ChatPosterRepository.newId(),
                                name = name,
                                phoneE164 = phone,
                                isGroup = isGroup,
                                preferenceProfileId = profileId,
                                notes = notes,
                                groupIds = groupIds,
                                channels = channels,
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
                        onImportDeviceContacts = onImportDeviceContacts,
                        onSaveRecipient = { id, name, phone, isGroup, profileId, notes, groupIds, channels ->
                            repository.saveRecipient(
                                id = id ?: ChatPosterRepository.newId(),
                                name = name,
                                phoneE164 = phone,
                                isGroup = isGroup,
                                preferenceProfileId = profileId,
                                notes = notes,
                                groupIds = groupIds,
                                channels = channels,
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

@Composable
private fun AppUpdateDialog(
    currentVersion: String,
    updateState: UpdateState,
    installButtonLabel: String,
    onInstall: (AppUpdateInfo) -> Unit,
    onDismiss: () -> Unit,
) {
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
        " (${tenths / 10}.${tenths % 10} МБ)"
    }.orEmpty()

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        title = { Text("Доступно обновление v${info.version}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentVersion.isNotBlank()) {
                    Text(
                        "Текущая версия: v$currentVersion → Новая: v${info.version}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                info.asset?.let { asset ->
                    Text(
                        "Файл: ${asset.name}$assetSizeLabel",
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
                                "Скачивание: ${(p * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Скачивание...", style = MaterialTheme.typography.bodySmall)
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
                Text(if (isDownloading) "Загрузка..." else installButtonLabel)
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
                    Text("Позже")
                }
            }
        },
    )
}

private val quickEmojiGroups: List<Pair<String, List<String>>> = listOf(
    "Жесты" to listOf("👋", "🙏", "🙌", "👏", "👍", "🤝", "✌️", "🫶"),
    "Смайлы" to listOf("😊", "😄", "🥰", "😍", "🤗", "😘", "😉", "🥳", "😎", "😅"),
    "Цветы" to listOf("🌸", "🌷", "🌹", "🌺", "🌻", "🌼", "💐", "🍀", "🌿", "☀️", "🌈", "✨"),
    "Праздник" to listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🤍", "🎉", "🎂", "🎁", "🥂", "🔥", "⭐"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComposerScreen(
    groups: List<AudienceGroup>,
    recipients: List<Recipient>,
    profiles: List<PreferenceProfile>,
    selectedGroupIds: Set<String>,
    onSelectedGroupIdsChange: (Set<String>) -> Unit,
    postField: TextFieldValue,
    onPostFieldChange: (TextFieldValue) -> Unit,
    attachments: List<MediaAttachment>,
    onAttachmentsChange: (List<MediaAttachment>) -> Unit,
    bridge: MessengerBridge,
    repository: ChatPosterRepository,
    onPickMedia: () -> List<MediaAttachment>,
    onPickMediaAsync: (((List<MediaAttachment>) -> Unit) -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    val postText = postField.text
    var showEmojiPicker by remember { mutableStateOf(false) }
    var previewPlatformIndex by remember { mutableStateOf(0) }
    var sendProgress by remember { mutableStateOf<SendBatchProgress?>(null) }
    var showConfirmSendDialog by remember { mutableStateOf(false) }
    var previewAttachment by remember { mutableStateOf<MediaAttachment?>(null) }

    fun insertAtCursor(snippet: String) {
        val text = postField.text
        val start = postField.selection.min.coerceIn(0, text.length)
        val end = postField.selection.max.coerceIn(0, text.length)
        val updated = text.substring(0, start) + snippet + text.substring(end)
        val newCursor = start + snippet.length
        onPostFieldChange(TextFieldValue(updated, TextRange(newCursor)))
    }

    fun wrapSelection(prefix: String, suffix: String, placeholder: String) {
        val text = postField.text
        val start = postField.selection.min.coerceIn(0, text.length)
        val end = postField.selection.max.coerceIn(0, text.length)
        val inner = if (end > start) text.substring(start, end) else placeholder
        val snippet = "$prefix$inner$suffix"
        val updated = text.substring(0, start) + snippet + text.substring(end)
        val newCursor = start + snippet.length
        onPostFieldChange(TextFieldValue(updated, TextRange(newCursor)))
    }

    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val deliveryPlan = remember(selectedGroupIds, recipients, profilesById) {
        DeliveryPlanner.buildPlan(selectedGroupIds, recipients, profilesById)
    }

    val isSending = sendProgress?.isRunning == true

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        Text("1. Выберите группы рассылки", style = MaterialTheme.typography.titleMedium)

        if (groups.isEmpty()) {
            Text(
                "Пока нет ни одной группы. Создайте группы и добавьте контакты на вкладке «Контакты и группы».",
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
                        "Уйдёт ${deliveryPlan.uniqueRecipientCount} получателям (${deliveryPlan.targets.size} сообщений): " +
                            "TG: $tgCount · WA: $waCount · MAX: $maxCount",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (deliveryPlan.targets.isNotEmpty()) {
                        val previewList = deliveryPlan.targets.take(12)
                            .joinToString(", ") { "[${it.platform.shortLabel}] ${it.recipient.name}" }
                        val more = if (deliveryPlan.targets.size > 12) " и ещё ${deliveryPlan.targets.size - 12}" else ""
                        Text(
                            text = "Кому уйдёт: $previewList$more",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (deliveryPlan.skippedRecipients.isNotEmpty()) {
                        Text(
                            "Пропущено (нет активных мессенджеров): " +
                                deliveryPlan.skippedRecipients.joinToString { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        Text("2. Текст поста (Markdown)", style = MaterialTheme.typography.titleMedium)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssistChip(onClick = { wrapSelection("**", "**", "жирный") }, label = { Text("Ж") })
            AssistChip(onClick = { wrapSelection("*", "*", "курсив") }, label = { Text("К") })
            AssistChip(onClick = { wrapSelection("~~", "~~", "зачёркнутый") }, label = { Text("З") })
            AssistChip(onClick = { insertAtCursor("[текст](https://example.com)") }, label = { Text("Ссылка") })
            FilterChip(
                selected = showEmojiPicker,
                onClick = { showEmojiPicker = !showEmojiPicker },
                label = { Text("😊 Эмодзи") },
            )
        }

        if (showEmojiPicker) {
            Surface(
                tonalElevation = 2.dp,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((category, emojis) in quickEmojiGroups) {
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
                                            .clickable(enabled = !isSending) { insertAtCursor(emoji) }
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
            value = postField,
            onValueChange = onPostFieldChange,
            enabled = !isSending,
            label = { Text("Текст сообщения") },
            minLines = 4,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                enabled = !isSending,
                onClick = {
                    if (onPickMediaAsync != null) {
                        onPickMediaAsync { picked ->
                            if (picked.isNotEmpty()) {
                                onAttachmentsChange((attachments + picked).distinctBy { it.localPath })
                            }
                        }
                    } else {
                        val picked = onPickMedia()
                        if (picked.isNotEmpty()) {
                            onAttachmentsChange((attachments + picked).distinctBy { it.localPath })
                        }
                    }
                },
            ) {
                Icon(Icons.Default.AttachFile, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Прикрепить фото / видео")
            }
            if (attachments.isNotEmpty()) {
                Text(
                    "Файлов: ${attachments.size} (загрузятся 1 раз на мессенджер)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (attachments.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (att in attachments) {
                    MediaThumbnailTile(
                        attachment = att,
                        enabled = !isSending,
                        onClick = {
                            if (att.isVideo) {
                                if (!openVideoExternally(att.localPath)) {
                                    previewAttachment = att
                                }
                            } else {
                                previewAttachment = att
                            }
                        },
                        onRemove = {
                            onAttachmentsChange(attachments.filterNot { it.localPath == att.localPath })
                        },
                    )
                }
            }
        }

        if (postText.isNotBlank()) {
            Text("Предпросмотр форматирования", style = MaterialTheme.typography.titleSmall)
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
                Text(
                    text = MarkdownConverter.convert(postText, platforms[previewPlatformIndex]),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        sendProgress?.let { progress ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(progress.phaseLabel, fontWeight = FontWeight.Medium)
                    val done = progress.sentCount + progress.failedCount
                    val fraction = if (progress.items.isEmpty()) 0f else done.toFloat() / progress.items.size
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())

                    for (item in progress.items) {
                        val icon = when (item.status) {
                            SendItemStatus.PENDING -> "⏳"
                            SendItemStatus.SENDING -> "📤"
                            SendItemStatus.SENT -> "✅"
                            SendItemStatus.FAILED -> "❌"
                        }
                        Text(
                            text = buildString {
                                append("$icon [${item.target.platform.shortLabel}] ${item.target.recipient.name}")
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
                                scope.launch {
                                    SendQueueRunner.run(
                                        targets = failedTargets,
                                        markdownText = postText,
                                        attachments = attachments,
                                        bridge = bridge,
                                        repository = repository,
                                        onProgress = { sendProgress = it },
                                    )
                                }
                            },
                        ) {
                            Text("Повторить неуспешные (${progress.failedCount})")
                        }
                    }
                }
            }
        }
        }

        // Sticky send bar always visible at the bottom of the Composer screen
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Button(
                    onClick = { showConfirmSendDialog = true },
                    enabled = !isSending && deliveryPlan.targets.isNotEmpty() && (postText.isNotBlank() || attachments.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            isSending -> "Идёт отправка..."
                            selectedGroupIds.isEmpty() -> "Сначала выберите группу рассылки сверху"
                            deliveryPlan.targets.isEmpty() -> "В выбранной группе нет активных чатов"
                            postText.isBlank() && attachments.isEmpty() -> "Введите текст или прикрепите файл"
                            else -> "Отправить (${deliveryPlan.targets.size} сообщ.)"
                        }
                    )
                }
            }
        }
    }

    previewAttachment?.let { att ->
        MediaPreviewDialog(
            attachment = att,
            canRemove = !isSending,
            onRemove = {
                onAttachmentsChange(attachments.filterNot { it.localPath == att.localPath })
                previewAttachment = null
            },
            onDismiss = { previewAttachment = null },
        )
    }

    if (showConfirmSendDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmSendDialog = false },
            title = { Text("Подтвердите отправку") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Будет отправлено ${deliveryPlan.targets.size} сообщений " +
                            "(${deliveryPlan.uniqueRecipientCount} получателям):",
                        fontWeight = FontWeight.Medium,
                    )
                    for (t in deliveryPlan.targets.take(15)) {
                        Text("• [${t.platform.shortLabel}] ${t.recipient.name}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (deliveryPlan.targets.size > 15) {
                        Text("...и ещё ${deliveryPlan.targets.size - 15}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showConfirmSendDialog = false
                    scope.launch {
                        SendQueueRunner.run(
                            targets = deliveryPlan.targets,
                            markdownText = postText,
                            attachments = attachments,
                            bridge = bridge,
                            repository = repository,
                            onProgress = { sendProgress = it },
                        )
                    }
                }) {
                    Text("Да, отправить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSendDialog = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun MediaThumbnailTile(
    attachment: MediaAttachment,
    enabled: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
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
                    contentDescription = "Видео",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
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
                    contentDescription = "Убрать",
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
                        Text("Загрузка...", color = Color.White)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Закрыть")
            }
        },
        dismissButton = {
            if (canRemove) {
                TextButton(onClick = onRemove) {
                    Text("Убрать из поста")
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
    bridge: MessengerBridge,
    repository: ChatPosterRepository,
    onDataChanged: () -> Unit,
    onComposeForGroup: (String) -> Unit,
    onCreateGroup: (String) -> Unit,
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
    ) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var newGroupName by remember { mutableStateOf("") }
    var selectedGroupId by remember { mutableStateOf<String?>(groups.firstOrNull()?.id) }
    var editingRecipient by remember { mutableStateOf<Recipient?>(null) }
    var manageMembersGroup by remember { mutableStateOf<AudienceGroup?>(null) }
    var groupPendingDelete by remember { mutableStateOf<AudienceGroup?>(null) }
    var groupNotice by remember { mutableStateOf<String?>(null) }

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
                label = { Text("Новая группа") },
                placeholder = { Text("Напр. Друзья") },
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
                Text("Создать")
            }
        }

        if (groups.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Создайте первую группу сверху, чтобы собрать в неё контакты для рассылки.",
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
                        onClick = {
                            selectedGroupId = group.id
                            groupNotice = null
                        },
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
                                text = "«${grp.name}» · участников: ${groupMembers.size}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { groupPendingDelete = grp }) {
                                Icon(Icons.Default.Delete, contentDescription = "Удалить группу")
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
                                Text("Написать пост", maxLines = 1)
                            }
                            OutlinedButton(onClick = { manageMembersGroup = grp }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Участники", maxLines = 1)
                            }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val ruPhones = groupMembers
                                        .filter { it.isEligibleForMaxLookup() && it.channels[MessengerPlatform.MAX]?.isAvailable != true }
                                        .mapNotNull { it.phoneE164?.trim() }
                                        .distinct()
                                    if (ruPhones.isEmpty()) {
                                        groupNotice = "В группе «${grp.name}» нет непроверенных номеров на +7 для MAX"
                                        return@launch
                                    }
                                    groupNotice = "Проверяю ${ruPhones.size} номеров (+7) в MAX..."
                                    bridge.checkPhones(MessengerPlatform.MAX, ruPhones)
                                        .onSuccess { results ->
                                            val updated = repository.applyPhoneCheckResults(MessengerPlatform.MAX, results)
                                            val found = results.count { it.available }
                                            val limited = results.any { it.reason == "rate_limited" }
                                            onDataChanged()
                                            groupNotice = buildString {
                                                append("MAX: найдено $found из ${ruPhones.size} (обновлено $updated)")
                                                if (limited) append(". MAX временно ограничил поиск по номерам — попробуйте позже.")
                                            }
                                        }
                                        .onFailure { groupNotice = "MAX: ${it.message}" }
                                }
                            }) {
                                Icon(Icons.Default.PhoneAndroid, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Проверить MAX", maxLines = 1)
                            }
                        }
                    }
                }

                groupNotice?.let { notice ->
                    Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                if (groupMembers.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "В группе пока пусто — нажмите «Участники», чтобы найти и добавить контакты.",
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
                repository.setRecipientInGroup(recipientId, grp.id, member)
                onDataChanged()
            },
            onDismiss = { manageMembersGroup = null },
        )
    }

    groupPendingDelete?.let { grp ->
        AlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            title = { Text("Удалить группу «${grp.name}»?") },
            text = { Text("Сами контакты останутся в базе, удалится только группа рассылки.") },
            confirmButton = {
                Button(onClick = {
                    onDeleteGroup(grp.id)
                    if (selectedGroupId == grp.id) selectedGroupId = null
                    groupPendingDelete = null
                }) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { groupPendingDelete = null }) {
                    Text("Отмена")
                }
            },
        )
    }

    editingRecipient?.let { rec ->
        RecipientEditorDialog(
            initial = rec,
            groups = groups,
            profiles = profiles,
            onDismiss = { editingRecipient = null },
            onSave = { name, phone, isGroup, profileId, notes, groupIds, channels ->
                onSaveRecipient(rec.id, name, phone, isGroup, profileId, notes, groupIds, channels)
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
    ) -> Unit,
    onDeleteRecipient: (String) -> Unit,
) {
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
                Text("Контакт")
            }

            if (onImportDeviceContacts != null) {
                OutlinedButton(onClick = {
                    syncNotice = "Импортирую контакты из телефонной книги..."
                    onImportDeviceContacts { res ->
                        res.onSuccess { count ->
                            onDataChanged()
                            syncNotice = "Телефонная книга: добавлено $count новых контактов"
                        }.onFailure {
                            syncNotice = "Телефонная книга: ${it.message}"
                        }
                    }
                }) {
                    Icon(Icons.Default.Contacts, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Из телефона")
                }
            }

            OutlinedButton(onClick = {
                scope.launch {
                    syncNotice = "Загружаю чаты из Telegram..."
                    bridge.getChats(MessengerPlatform.TELEGRAM)
                        .onSuccess { chats ->
                            val n = repository.importRemoteChats(chats)
                            onDataChanged()
                            syncNotice = "Telegram: импортировано/обновлено $n чатов"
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
                    syncNotice = "Загружаю чаты из WhatsApp..."
                    bridge.getChats(MessengerPlatform.WHATSAPP)
                        .onSuccess { chats ->
                            val n = repository.importRemoteChats(chats)
                            onDataChanged()
                            syncNotice = "WhatsApp: импортировано/обновлено $n чатов"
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
                    syncNotice = "Загружаю чаты из MAX..."
                    bridge.getChats(MessengerPlatform.MAX)
                        .onSuccess { chats ->
                            val n = repository.importRemoteChats(chats)
                            onDataChanged()
                            syncNotice = "MAX: импортировано/обновлено $n чатов"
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
                        syncNotice = "Нет контактов с номерами телефонов для проверки"
                        return@launch
                    }
                    syncNotice = "Тихо проверяю ${phones.size} номеров в WhatsApp (без приглашений)..."
                    bridge.checkPhones(MessengerPlatform.WHATSAPP, phones)
                        .onSuccess { results ->
                            val updated = repository.applyPhoneCheckResults(MessengerPlatform.WHATSAPP, results)
                            val found = results.count { it.available }
                            onDataChanged()
                            syncNotice = "WhatsApp проверка: найдено $found из ${phones.size} (обновлено $updated)"
                        }
                        .onFailure { syncNotice = "Проверка WhatsApp: ${it.message}" }
                }
            }) {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Проверить WA")
            }
        }

        syncNotice?.let { notice ->
            Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Поиск среди ${recipients.size} контактов по имени, телефону или @нику") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Очистить")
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
                label = { Text("Все (${recipients.size})") },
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
                label = { Text("Только чат-группы") },
            )
        }

        Text(
            text = "Показано: ${filteredRecipients.size} из ${recipients.size}",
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
            onDismiss = { showAddRecipientDialog = false },
            onSave = { name, phone, isGroup, profileId, notes, groupIds, channels ->
                onSaveRecipient(
                    editingRecipient?.id,
                    name,
                    phone,
                    isGroup,
                    profileId,
                    notes,
                    groupIds,
                    channels,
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
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val kindTag = if (recipient.isGroup) "[Чат-группа] " else ""
                Text(
                    text = "$kindTag${recipient.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                recipient.phoneE164?.let { phone ->
                    val maxHint = if (!recipient.isEligibleForMaxLookup()) " · не +7 (без MAX)" else ""
                    Text(
                        text = "$phone$maxHint",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val groupNames = recipient.groupIds.mapNotNull { groupsById[it]?.name }
                if (groupNames.isNotEmpty()) {
                    Text(
                        text = "Группы: ${groupNames.joinToString()}",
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
                val prefName = recipient.preferenceProfileId?.let { profilesById[it]?.name }
                Text(
                    text = buildString {
                        append("Каналы: ")
                        append(if (activeChannels.isEmpty()) "не заданы" else activeChannels.joinToString("  "))
                        if (prefName != null) append("  ·  Профиль: $prefName")
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showRemoveFromGroup) {
                    TextButton(onClick = onRemoveFromGroup) {
                        Text("Убрать")
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Редактировать")
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Удалить")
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
    var query by remember { mutableStateOf("") }

    val visibleRecipients = remember(allRecipients, query, group.id) {
        val q = query.trim().lowercase()
        val matched = if (q.isEmpty()) {
            allRecipients
        } else {
            allRecipients.filter { r ->
                r.name.lowercase().contains(q) ||
                    (r.phoneE164?.lowercase()?.contains(q) == true) ||
                    r.channels.values.any { it.displayHandle.lowercase().contains(q) }
            }
        }
        // Show current members first so it's easy to review who's already in the group
        matched.sortedByDescending { group.id in it.groupIds }
    }

    val selectedCount = remember(allRecipients, group.id) {
        allRecipients.count { group.id in it.groupIds }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Участники группы «${group.name}» ($selectedCount)") },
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
                    label = { Text("Поиск по имени или телефону...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Очистить")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Найдено: ${visibleRecipients.size} из ${allRecipients.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(visibleRecipients, key = { it.id }) { recipient ->
                        val isMember = group.id in recipient.groupIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = isMember,
                                onCheckedChange = { checked -> onToggleMember(recipient.id, checked) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                val prefix = if (recipient.isGroup) "[Чат] " else ""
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
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Готово")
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
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        phone: String?,
        isGroup: Boolean,
        profileId: String?,
        notes: String,
        groupIds: Set<String>,
        channels: Map<MessengerPlatform, Pair<Boolean, Boolean>>,
    ) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phoneE164 ?: "") }
    var isGroup by remember { mutableStateOf(initial?.isGroup ?: false) }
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
        title = { Text(if (initial == null) "Новый контакт / чат" else "Редактирование") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Имя или название чата") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Телефон (+7...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (nonRuPhone) {
                    Text(
                        "Номер не на +7: MAX не будет проверяться автоматически.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isGroup, onCheckedChange = { isGroup = it })
                    Text("Это групповой чат")
                }

                Text("Профиль предпочтений (обычно 1–2 канала)", style = MaterialTheme.typography.labelLarge)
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
                            label = { Text(profile.name) },
                        )
                    }
                }

                Text("Наличие и отправка по каналам", style = MaterialTheme.typography.labelLarge)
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
                    Text("Группы рассылки", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (g in groups) {
                            val selected = g.id in selectedGroups
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedGroups = if (selected) selectedGroups - g.id else selectedGroups + g.id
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
                        )
                    }
                },
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.width(88.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = available, onCheckedChange = onAvailableChange)
            Text("Есть", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = enabled, enabled = available, onCheckedChange = onEnabledChange)
            Text("Слать", style = MaterialTheme.typography.bodySmall)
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
) {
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

    // Telegram login form fields
    var tgApiId by remember { mutableStateOf("") }
    var tgApiHash by remember { mutableStateOf("") }
    var tgPhone by remember { mutableStateOf("") }
    var tgCode by remember { mutableStateOf("") }
    var tgPassword by remember { mutableStateOf("") }

    // MAX login state
    var maxFeedback by remember { mutableStateOf<String?>(null) }
    var maxBusy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            errorText = null
            bridge.getStatus()
                .onSuccess { status = it }
                .onFailure { errorText = it.message ?: it.toString() }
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
            Text("Подключения мессенджеров", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { refresh() }) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Обновить")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                status?.let { "Go-движок: v${it.engineVersion}" } ?: "",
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
                            is UpdateState.Checking -> "Проверка..."
                            is UpdateState.Available -> "Обновить до v${updateState.info.version}"
                            is UpdateState.Downloading -> "Загрузка..."
                            is UpdateState.ReadyToInstall -> "Установить v${updateState.info.version}"
                            else -> "Проверить обновления"
                        },
                    )
                }
            }
        }

        when (updateState) {
            is UpdateState.UpToDate -> Text(
                "Установлена последняя версия (v${updateState.currentVersion})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            is UpdateState.Error -> if (updateState.info == null) {
                Text(
                    "Обновления: ${updateState.message}",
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
                    OutlinedButton(onClick = {
                        scope.launch {
                            bridge.logout(MessengerPlatform.WHATSAPP)
                                .onSuccess { waFeedback = "WhatsApp отключён"; refresh() }
                                .onFailure { waFeedback = "Ошибка: ${it.message}" }
                        }
                    }) {
                        Text("Отключить WhatsApp")
                    }
                } else {
                    Text(
                        "На телефоне можно войти по 8-значному коду без камеры, а на Mac — по QR-коду.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = waPhone,
                        onValueChange = { waPhone = it },
                        label = { Text("Номер для входа по коду (+7...)") },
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
                                    waFeedback = "Запрашиваю 8-значный код привязки WhatsApp..."
                                    bridge.pairWhatsAppByPhone(waPhone)
                                        .onSuccess { code ->
                                            waFeedback = "Введите этот код в WhatsApp → Связанные устройства → Связать по номеру телефона"
                                            if (code.isNotBlank()) {
                                                clipboard.setText(AnnotatedString(code.replace("-", "")))
                                            }
                                            refresh()
                                        }
                                        .onFailure { waFeedback = "Ошибка WhatsApp: ${it.message}" }
                                    waBusy = false
                                }
                            },
                        ) {
                            Text(if (waBusy) "Запрашиваю..." else "Код привязки (без QR)")
                        }
                        OutlinedButton(
                            enabled = !waBusy,
                            onClick = {
                                scope.launch {
                                    waBusy = true
                                    waFeedback = "Запрашиваю QR-код WhatsApp..."
                                    bridge.startWhatsAppLogin()
                                        .onSuccess {
                                            waFeedback = "Отсканируйте QR-код в WhatsApp → Связанные устройства"
                                            refresh()
                                        }
                                        .onFailure { waFeedback = "Ошибка WhatsApp: ${it.message}" }
                                    waBusy = false
                                }
                            },
                        ) {
                            Text("Показать QR-код")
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
                                    waFeedback = "Код $waPairCode скопирован в буфер обмена"
                                }) {
                                    Text("Копировать")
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
                                Text("Поделиться QR-кодом")
                            }
                        }
                    }

                    waFeedback?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (msg.startsWith("Ошибка")) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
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
                    OutlinedButton(onClick = {
                        scope.launch {
                            bridge.logout(MessengerPlatform.TELEGRAM)
                                .onSuccess { infoText = "Telegram отключён"; refresh() }
                                .onFailure { errorText = it.message }
                        }
                    }) {
                        Text("Отключить Telegram")
                    }
                } else {
                    Text(
                        "Получите личные api_id и api_hash на my.telegram.org (сохраняются только локально).",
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
                        label = { Text("Номер телефона (+7...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = {
                        scope.launch {
                            errorText = null
                            val id = tgApiId.toIntOrNull() ?: 0
                            bridge.startTelegramLogin(id, tgApiHash, tgPhone)
                                .onSuccess {
                                    infoText = "Код отправлен в Telegram! Введите его ниже."
                                    refresh()
                                }
                                .onFailure { errorText = it.message }
                        }
                    }) {
                        Text("Получить код")
                    }

                    if (tgState == "WAITING_CODE") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = tgCode,
                                onValueChange = { tgCode = it },
                                label = { Text("Код из Telegram") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = tgPassword,
                                onValueChange = { tgPassword = it },
                                label = { Text("2FA пароль (если есть)") },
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
                                        infoText = "Telegram успешно подключён!"
                                        tgCode = ""
                                        tgPassword = ""
                                        refresh()
                                    }
                                    .onFailure { errorText = it.message }
                            }
                        }) {
                            Text("Подтвердить вход")
                        }
                    }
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
                    OutlinedButton(onClick = {
                        scope.launch {
                            bridge.logout(MessengerPlatform.MAX)
                                .onSuccess { maxFeedback = "MAX отключён"; refresh() }
                                .onFailure { maxFeedback = "Ошибка MAX: ${it.message}" }
                        }
                    }) {
                        Text("Отключить MAX")
                    }
                } else {
                    Text(
                        "MAX блокирует SMS-вход антибот-проверкой, поэтому используется вход по QR-коду (как в web.max.ru). " +
                            "На телефоне нажмите «Поделиться QR-кодом», отправьте картинку на компьютер/второй экран и отсканируйте в MAX → Настройки → Устройства → Привязать устройство.",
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
                                    maxFeedback = "Запрашиваю QR-код MAX..."
                                    errorText = null
                                    bridge.startMaxQrLogin()
                                        .onSuccess {
                                            maxFeedback = "Отсканируйте QR-код в приложении MAX (Настройки → Устройства)"
                                            refresh()
                                        }
                                        .onFailure {
                                            maxFeedback = "Ошибка MAX: ${it.message}"
                                        }
                                    maxBusy = false
                                }
                            },
                        ) {
                            Text(if (maxBusy) "Запрашиваю..." else "Подключить MAX по QR-коду")
                        }
                        if (onShareQrPng != null && maxQrBase64.isNotBlank() && maxState == "WAITING_QR") {
                            OutlinedButton(onClick = { onShareQrPng(maxQrBase64, "MAX QR") }) {
                                Text("Поделиться QR-кодом")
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
                            color = if (msg.startsWith("Ошибка")) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }
        }

        // --- Google Drive / JSON Sync Card ---
        if (syncStorage != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Синхронизация базы (Google Диск / sync_data.json)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Объединяет контакты, группы и предпочтения между Mac и Android по UUID и времени правки (Last-Write-Wins). " +
                            "Сессии мессенджеров остаются строго локальными на каждом устройстве.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Файл синхронизации: ${syncPathLabel ?: "не выбран"}",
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
                                        syncStatusText = "Ошибка синхронизации: ${err.message}"
                                    }
                            },
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Синхронизировать сейчас")
                        }
                        OutlinedButton(onClick = {
                            syncStorage.chooseExistingFile { res ->
                                res.onSuccess { label ->
                                    syncPathLabel = label
                                    syncIsError = false
                                    syncStatusText = "Файл выбран. Нажмите «Синхронизировать сейчас»."
                                }.onFailure { err ->
                                    syncIsError = true
                                    syncStatusText = "Ошибка: ${err.message}"
                                }
                            }
                        }) {
                            Text("Выбрать sync_data.json")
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
                                            syncStatusText = "Ошибка: ${err.message}"
                                        }
                                }.onFailure { err ->
                                    syncIsError = true
                                    syncStatusText = "Ошибка: ${err.message}"
                                }
                            }
                        }) {
                            Text("Создать на Диске")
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
    }
}
