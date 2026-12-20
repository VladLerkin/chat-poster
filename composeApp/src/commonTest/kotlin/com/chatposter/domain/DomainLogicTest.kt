package com.chatposter.domain

import com.chatposter.bridge.EngineStatus
import com.chatposter.bridge.MessengerBridge
import com.chatposter.bridge.PhoneCheckResult
import com.chatposter.bridge.RemoteChat
import com.chatposter.bridge.UploadedMedia
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DomainLogicTest {

    @Test
    fun markdownConvertsPerPlatform() {
        val md = "Привет **мир**, это *тест* ~~удалено~~ и [ссылка](https://example.com)"

        assertEquals(
            """Привет <b>мир</b>, это <i>тест</i> <s>удалено</s> и <a href="https://example.com">ссылка</a>""",
            MarkdownConverter.convert(md, MessengerPlatform.TELEGRAM),
        )
        assertEquals(
            "Привет *мир*, это _тест_ ~удалено~ и ссылка (https://example.com)",
            MarkdownConverter.convert(md, MessengerPlatform.WHATSAPP),
        )
        assertEquals(
            md,
            MarkdownConverter.convert(md, MessengerPlatform.MAX),
        )
    }

    @Test
    fun deliveryPlannerDeduplicatesAndRespectsPreferences() {
        val prefMaxWa = PreferenceProfile(
            id = "pref-max-wa",
            name = "MAX + WhatsApp",
            platforms = listOf(MessengerPlatform.MAX, MessengerPlatform.WHATSAPP),
            updatedAt = 1L,
        )

        val ivan = Recipient(
            id = "r1",
            name = "Иван",
            phoneE164 = "+79991112233",
            isGroup = false,
            preferenceProfileId = prefMaxWa.id,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel("c1", "r1", MessengerPlatform.TELEGRAM, "tg1", "@ivan", isAvailable = true, isEnabled = false, updatedAt = 1L),
                MessengerPlatform.WHATSAPP to RecipientChannel("c2", "r1", MessengerPlatform.WHATSAPP, "wa1", "+79991112233", isAvailable = true, isEnabled = true, updatedAt = 1L),
                MessengerPlatform.MAX to RecipientChannel("c3", "r1", MessengerPlatform.MAX, "max1", "", isAvailable = true, isEnabled = true, updatedAt = 1L),
            ),
            groupIds = setOf("g-friends", "g-family"),
            updatedAt = 1L,
        )

        val foreignContact = Recipient(
            id = "r2",
            name = "Alex (DE)",
            phoneE164 = "+491512345678",
            isGroup = false,
            preferenceProfileId = prefMaxWa.id,
            notes = "",
            channels = mapOf(
                MessengerPlatform.WHATSAPP to RecipientChannel("c4", "r2", MessengerPlatform.WHATSAPP, "wa2", "+491512345678", isAvailable = true, isEnabled = true, updatedAt = 1L),
                MessengerPlatform.MAX to RecipientChannel("c5", "r2", MessengerPlatform.MAX, "", "", isAvailable = false, isEnabled = false, updatedAt = 1L),
            ),
            groupIds = setOf("g-friends"),
            updatedAt = 1L,
        )

        assertTrue(ivan.isEligibleForMaxLookup())
        assertFalse(foreignContact.isEligibleForMaxLookup())

        // Both groups selected -> Ivan must only appear once (2 channels: WA + MAX, NOT TG)
        val plan = DeliveryPlanner.buildPlan(
            selectedGroupIds = setOf("g-friends", "g-family"),
            allRecipients = listOf(ivan, foreignContact),
            profilesById = mapOf(prefMaxWa.id to prefMaxWa),
        )

        assertEquals(2, plan.uniqueRecipientCount)
        assertEquals(3, plan.targets.size) // Ivan (WA + MAX) + Alex (WA)
        assertEquals(2, plan.countByPlatform[MessengerPlatform.WHATSAPP])
        assertEquals(1, plan.countByPlatform[MessengerPlatform.MAX])
        assertEquals(null, plan.countByPlatform[MessengerPlatform.TELEGRAM])
        assertTrue(plan.skippedRecipients.isEmpty())
    }

    @Test
    fun plus7RecipientPrefersTelegramOverWhatsAppWhenBothAvailable() {
        val ruBoth = Recipient(
            id = "r-ru-both",
            name = "Анна",
            phoneE164 = "+79161234567",
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel("c1", "r-ru-both", MessengerPlatform.TELEGRAM, "user:1:2", "@anna", isAvailable = true, isEnabled = false, updatedAt = 1L),
                MessengerPlatform.WHATSAPP to RecipientChannel("c2", "r-ru-both", MessengerPlatform.WHATSAPP, "79161234567@s.whatsapp.net", "+79161234567", isAvailable = true, isEnabled = true, updatedAt = 1L),
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )
        val ruViaWaJidOnly = Recipient(
            id = "r-ru-jid",
            name = "Борис",
            phoneE164 = null,
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel("c3", "r-ru-jid", MessengerPlatform.TELEGRAM, "user:3:4", "@boris", isAvailable = true, isEnabled = false, updatedAt = 1L),
                MessengerPlatform.WHATSAPP to RecipientChannel("c4", "r-ru-jid", MessengerPlatform.WHATSAPP, "79990001122@s.whatsapp.net", "", isAvailable = true, isEnabled = true, updatedAt = 1L),
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )
        val foreignBoth = Recipient(
            id = "r-de-both",
            name = "Hans",
            phoneE164 = "+491512345678",
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel("c5", "r-de-both", MessengerPlatform.TELEGRAM, "user:5:6", "@hans", isAvailable = true, isEnabled = false, updatedAt = 1L),
                MessengerPlatform.WHATSAPP to RecipientChannel("c6", "r-de-both", MessengerPlatform.WHATSAPP, "491512345678@s.whatsapp.net", "+491512345678", isAvailable = true, isEnabled = true, updatedAt = 1L),
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )
        val ruOnlyWa = Recipient(
            id = "r-ru-wa",
            name = "Олег",
            phoneE164 = "+79160000000",
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.WHATSAPP to RecipientChannel("c7", "r-ru-wa", MessengerPlatform.WHATSAPP, "79160000000@s.whatsapp.net", "+79160000000", isAvailable = true, isEnabled = true, updatedAt = 1L),
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )

        assertTrue(ruBoth.hasPlus7PhoneOrWhatsApp())
        assertTrue(ruBoth.shouldPreferTelegramOverWhatsApp())
        assertTrue(ruViaWaJidOnly.hasPlus7PhoneOrWhatsApp())
        assertTrue(ruViaWaJidOnly.shouldPreferTelegramOverWhatsApp())
        assertFalse(foreignBoth.hasPlus7PhoneOrWhatsApp())
        assertFalse(foreignBoth.shouldPreferTelegramOverWhatsApp())
        assertTrue(ruOnlyWa.hasPlus7PhoneOrWhatsApp())
        assertFalse(ruOnlyWa.shouldPreferTelegramOverWhatsApp())
    }

    private data class SentCall(
        val platform: MessengerPlatform,
        val chatId: String,
        val text: String,
        val mediaPaths: List<String>,
    )

    private class FakeBridge(
        private val failOnCallIndex: Int? = null,
        private val failMessage: String = "simulated network error",
    ) : MessengerBridge {
        val uploadCalls = mutableListOf<Pair<MessengerPlatform, List<String>>>()
        val sentCalls = mutableListOf<SentCall>()
        private var uploadSeq = 0

        override suspend fun getStatus(): Result<EngineStatus> = error("unused")
        override suspend fun testConnection(platform: MessengerPlatform): Result<com.chatposter.bridge.ConnectionTestResult> =
            Result.success(com.chatposter.bridge.ConnectionTestResult(platform = platform, ok = true, latencyMs = 10))
        override suspend fun startWhatsAppLogin(): Result<String> = error("unused")
        override suspend fun pairWhatsAppByPhone(phone: String): Result<String> = error("unused")
        override suspend fun startTelegramLogin(apiId: Int, apiHash: String, phone: String): Result<Unit> = error("unused")
        override suspend fun submitTelegramCode(code: String, password: String): Result<Unit> = error("unused")
        override suspend fun startMaxQrLogin(): Result<String> = error("unused")
        override suspend fun startMaxLogin(phone: String): Result<Unit> = error("unused")
        override suspend fun submitMaxCode(code: String): Result<Unit> = error("unused")
        override suspend fun logout(platform: MessengerPlatform): Result<Unit> = error("unused")
        override suspend fun getChats(platform: MessengerPlatform): Result<List<RemoteChat>> = error("unused")
        override suspend fun checkPhones(platform: MessengerPlatform, phones: List<String>): Result<List<PhoneCheckResult>> = error("unused")

        override suspend fun uploadMedia(platform: MessengerPlatform, filePaths: List<String>): Result<List<UploadedMedia>> {
            uploadCalls += platform to filePaths
            return Result.success(
                filePaths.map { p ->
                    val seq = uploadSeq++
                    UploadedMedia(localPath = p, handle = "${platform.name}-$seq", mimeType = "image/jpeg", isVideo = p.endsWith(".mp4"))
                }
            )
        }

        override suspend fun sendPost(
            platform: MessengerPlatform,
            chatId: String,
            formattedText: String,
            media: List<UploadedMedia>,
        ): Result<Unit> {
            val callIdx = sentCalls.size
            sentCalls += SentCall(platform, chatId, formattedText, media.map { it.localPath })
            if (failOnCallIndex != null && callIdx == failOnCallIndex) {
                return Result.failure(RuntimeException(failMessage))
            }
            return Result.success(Unit)
        }

        override fun shutdown() = Unit
    }

    private fun target(
        id: String,
        name: String,
        platform: MessengerPlatform,
        chatId: String,
        textOnly: Boolean = false,
    ): DeliveryTarget {
        val ch = RecipientChannel("ch-$id-$platform", id, platform, chatId, name, isAvailable = true, isEnabled = true, updatedAt = 1L)
        val r = Recipient(id, name, null, false, null, "", mapOf(platform to ch), emptySet(), 1L, textOnly = textOnly)
        return DeliveryTarget(r, platform, ch)
    }

    @Test
    fun sendQueueRunnerPreservesBlockOrderAcrossPlatformsAndRecipients() = runBlocking {
        val bridge = FakeBridge()
        val blocks = listOf(
            PostBlock.Text("b1", "**Начало**"),
            PostBlock.Text("empty-text", "   "),
            PostBlock.Media(
                "b2",
                listOf(
                    MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false),
                    MediaAttachment("/p/2.jpg", "2.jpg", isVideo = false),
                ),
            ),
            PostBlock.Media("empty-media", emptyList()),
            PostBlock.Text("b3", "Середина"),
            PostBlock.Media(
                "b4",
                listOf(
                    MediaAttachment("/p/3.mp4", "3.mp4", isVideo = true),
                    MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false), // duplicate path reused
                ),
            ),
            PostBlock.Text("b5", "Финал"),
        )

        val targets = listOf(
            target("r1", "Анна", MessengerPlatform.TELEGRAM, "tg-1"),
            target("r2", "Борис", MessengerPlatform.WHATSAPP, "wa-2"),
        )

        val progressEvents = mutableListOf<SendBatchProgress>()
        SendQueueRunner.run(
            targets = targets,
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = { progressEvents += it },
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )
        val lastProgress = progressEvents.lastOrNull()

        // Media uploaded once per platform (deduplicated), one file at a time for live upload progress
        assertEquals(
            listOf(
                MessengerPlatform.TELEGRAM to listOf("/p/1.jpg"),
                MessengerPlatform.TELEGRAM to listOf("/p/2.jpg"),
                MessengerPlatform.TELEGRAM to listOf("/p/3.mp4"),
                MessengerPlatform.WHATSAPP to listOf("/p/1.jpg"),
                MessengerPlatform.WHATSAPP to listOf("/p/2.jpg"),
                MessengerPlatform.WHATSAPP to listOf("/p/3.mp4"),
            ),
            bridge.uploadCalls,
        )

        val uploadEvents = progressEvents.filter { it.stage == SendBatchStage.UPLOADING_MEDIA }
        assertEquals(6, uploadEvents.size)
        assertEquals(6, uploadEvents.first().totalUploadFiles)
        assertEquals(0, uploadEvents.first().uploadedFilesCount)
        assertEquals(5, uploadEvents.last().uploadedFilesCount)
        assertEquals(MessengerPlatform.TELEGRAM, uploadEvents.first().uploadPlatform)
        assertEquals("1.jpg", uploadEvents.first().uploadFileName)
        assertEquals(MessengerPlatform.WHATSAPP, uploadEvents.last().uploadPlatform)
        assertEquals("3.mp4", uploadEvents.last().uploadFileName)
        assertTrue(progressEvents.any { it.stage == SendBatchStage.SENDING_MESSAGES })
        assertEquals(SendBatchStage.FINISHED, lastProgress?.stage)

        // 5 non-empty blocks * 2 targets = 10 calls in exact narrative order per recipient
        assertEquals(
            listOf(
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "<b>Начало</b>", emptyList()),
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "", listOf("/p/1.jpg", "/p/2.jpg")),
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "Середина", emptyList()),
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "", listOf("/p/3.mp4", "/p/1.jpg")),
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "Финал", emptyList()),
                SentCall(MessengerPlatform.WHATSAPP, "wa-2", "*Начало*", emptyList()),
                SentCall(MessengerPlatform.WHATSAPP, "wa-2", "", listOf("/p/1.jpg", "/p/2.jpg")),
                SentCall(MessengerPlatform.WHATSAPP, "wa-2", "Середина", emptyList()),
                SentCall(MessengerPlatform.WHATSAPP, "wa-2", "", listOf("/p/3.mp4", "/p/1.jpg")),
                SentCall(MessengerPlatform.WHATSAPP, "wa-2", "Финал", emptyList()),
            ),
            bridge.sentCalls,
        )

        assertEquals(2, lastProgress?.sentCount)
        assertEquals(0, lastProgress?.failedCount)
        assertFalse(lastProgress?.isRunning ?: true)
    }

    @Test
    fun sendQueueRunnerStopsFailedRecipientMidNarrativeAndContinuesToNext() = runBlocking {
        // Fail on call index 1 (block 2 of recipient 1)
        val bridge = FakeBridge(failOnCallIndex = 1)
        val blocks = listOf(
            PostBlock.Text("b1", "Привет"),
            PostBlock.Media("b2", listOf(MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false))),
            PostBlock.Text("b3", "Конец"),
        )
        val targets = listOf(
            target("r1", "Анна", MessengerPlatform.MAX, "max-1"),
            target("r2", "Борис", MessengerPlatform.MAX, "max-2"),
        )

        var lastProgress: SendBatchProgress? = null
        SendQueueRunner.run(
            targets = targets,
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = { lastProgress = it },
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )

        // Recipient 1 stops after block 2 fails (does NOT send block 3); Recipient 2 gets all 3 blocks
        assertEquals(
            listOf(
                SentCall(MessengerPlatform.MAX, "max-1", "Привет", emptyList()),
                SentCall(MessengerPlatform.MAX, "max-1", "", listOf("/p/1.jpg")),
                SentCall(MessengerPlatform.MAX, "max-2", "Привет", emptyList()),
                SentCall(MessengerPlatform.MAX, "max-2", "", listOf("/p/1.jpg")),
                SentCall(MessengerPlatform.MAX, "max-2", "Конец", emptyList()),
            ),
            bridge.sentCalls,
        )
        assertEquals(1, lastProgress?.sentCount)
        assertEquals(1, lastProgress?.failedCount)
        assertEquals(SendItemStatus.FAILED, lastProgress?.items?.get(0)?.status)
        assertEquals(SendItemStatus.SENT, lastProgress?.items?.get(1)?.status)
    }

    @Test
    fun sendQueueRunnerReusesUploadedMediaAcrossSubsequentBatchesWhilePostRemainsOpen() = runBlocking {
        val bridge = FakeBridge()
        val cache = PostMediaUploadCache()
        val blocks = listOf(
            PostBlock.Text("b1", "Пост"),
            PostBlock.Media(
                "b2",
                listOf(
                    MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false),
                    MediaAttachment("/p/2.mp4", "2.mp4", isVideo = true),
                ),
            ),
        )

        // Batch 1: send to Telegram + WhatsApp
        SendQueueRunner.run(
            targets = listOf(
                target("r1", "Группа 1 TG", MessengerPlatform.TELEGRAM, "tg-1"),
                target("r2", "Группа 1 WA", MessengerPlatform.WHATSAPP, "wa-1"),
            ),
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = {},
            uploadedMediaCache = cache,
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )
        assertEquals(4, bridge.uploadCalls.size)

        // Batch 2: send same open post to another group on Telegram + WhatsApp -> zero new uploads
        val batch2Progress = mutableListOf<SendBatchProgress>()
        SendQueueRunner.run(
            targets = listOf(
                target("r3", "Группа 2 TG", MessengerPlatform.TELEGRAM, "tg-2"),
                target("r4", "Группа 2 WA", MessengerPlatform.WHATSAPP, "wa-2"),
            ),
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = { batch2Progress += it },
            uploadedMediaCache = cache,
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )
        assertEquals(4, bridge.uploadCalls.size)
        assertTrue(batch2Progress.none { it.stage == SendBatchStage.UPLOADING_MEDIA })
        assertEquals(2, batch2Progress.last().sentCount)

        // Batch 3: add one new file and include MAX -> uploads only new file for TG, and all 3 files for MAX
        val updatedBlocks = listOf(
            PostBlock.Text("b1", "Пост"),
            PostBlock.Media(
                "b2",
                listOf(
                    MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false),
                    MediaAttachment("/p/2.mp4", "2.mp4", isVideo = true),
                    MediaAttachment("/p/3.jpg", "3.jpg", isVideo = false),
                ),
            ),
        )
        SendQueueRunner.run(
            targets = listOf(
                target("r5", "Группа 3 TG", MessengerPlatform.TELEGRAM, "tg-3"),
                target("r6", "Группа 3 MAX", MessengerPlatform.MAX, "max-3"),
            ),
            blocks = updatedBlocks,
            bridge = bridge,
            repository = null,
            onProgress = {},
            uploadedMediaCache = cache,
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )
        assertEquals(
            listOf(
                MessengerPlatform.TELEGRAM to listOf("/p/3.jpg"),
                MessengerPlatform.MAX to listOf("/p/1.jpg"),
                MessengerPlatform.MAX to listOf("/p/2.mp4"),
                MessengerPlatform.MAX to listOf("/p/3.jpg"),
            ),
            bridge.uploadCalls.drop(4),
        )

        // Retaining only /p/1.jpg evicts /p/2.mp4 and /p/3.jpg; clearing MAX invalidates only MAX
        cache.retainPaths(setOf("/p/1.jpg"))
        cache.clearPlatform(MessengerPlatform.MAX)
        assertTrue(cache.get(MessengerPlatform.TELEGRAM, "/p/1.jpg") != null)
        assertEquals(null, cache.get(MessengerPlatform.TELEGRAM, "/p/2.mp4"))
        assertEquals(null, cache.get(MessengerPlatform.MAX, "/p/1.jpg"))
    }

    @Test
    fun sendQueueRunnerReuploadsWhenCachedHandleIsStale() = runBlocking {
        // Call index 0 is the first sendPost using the pre-cached stale handle -> fails with "handle not found"
        // Runner should re-upload and retry sendPost (call index 1) -> succeeds
        val bridge = FakeBridge(
            failOnCallIndex = 0,
            failMessage = "uploaded Telegram media handle not found: old-handle",
        )
        val cache = PostMediaUploadCache().apply {
            put(
                MessengerPlatform.TELEGRAM,
                "/p/1.jpg",
                UploadedMedia("/p/1.jpg", "old-handle", "image/jpeg", false),
            )
        }
        val blocks = listOf(
            PostBlock.Media("b1", listOf(MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false))),
        )

        var lastProgress: SendBatchProgress? = null
        SendQueueRunner.run(
            targets = listOf(target("r1", "Группа TG", MessengerPlatform.TELEGRAM, "tg-1")),
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = { lastProgress = it },
            uploadedMediaCache = cache,
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )

        assertEquals(1, bridge.uploadCalls.size)
        assertEquals(MessengerPlatform.TELEGRAM to listOf("/p/1.jpg"), bridge.uploadCalls.first())
        assertEquals(2, bridge.sentCalls.size)
        assertEquals(1, lastProgress?.sentCount)
        assertEquals(0, lastProgress?.failedCount)
        assertTrue(cache.get(MessengerPlatform.TELEGRAM, "/p/1.jpg")?.handle != "old-handle")
    }

    @Test
    fun groupPickerGroupsTelegramTopicsAndWhatsAppCommunities() {
        val tgGeneral = Recipient(
            id = "tg-t1",
            name = "Клуб / General",
            phoneE164 = null,
            isGroup = true,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel(
                    id = "c1",
                    recipientId = "tg-t1",
                    platform = MessengerPlatform.TELEGRAM,
                    externalChatId = "channel:1001:2002:topic:1",
                    displayHandle = "Клуб",
                    isAvailable = true,
                    isEnabled = true,
                    updatedAt = 1L,
                )
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )
        val tgNews = Recipient(
            id = "tg-t2",
            name = "Клуб / Новости",
            phoneE164 = null,
            isGroup = true,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel(
                    id = "c2",
                    recipientId = "tg-t2",
                    platform = MessengerPlatform.TELEGRAM,
                    externalChatId = "channel:1001:2002:topic:42",
                    displayHandle = "Клуб",
                    isAvailable = true,
                    isEnabled = true,
                    updatedAt = 1L,
                )
            ),
            groupIds = setOf("grp-1"),
            updatedAt = 1L,
        )
        val waSub1 = Recipient(
            id = "wa-s1",
            name = "Школа / 5А",
            phoneE164 = null,
            isGroup = true,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.WHATSAPP to RecipientChannel(
                    id = "c3",
                    recipientId = "wa-s1",
                    platform = MessengerPlatform.WHATSAPP,
                    externalChatId = "1203630001@g.us",
                    displayHandle = "Школа",
                    isAvailable = true,
                    isEnabled = true,
                    updatedAt = 1L,
                )
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )
        val waSub2 = Recipient(
            id = "wa-s2",
            name = "Школа / Объявления",
            phoneE164 = null,
            isGroup = true,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(
                MessengerPlatform.WHATSAPP to RecipientChannel(
                    id = "c4",
                    recipientId = "wa-s2",
                    platform = MessengerPlatform.WHATSAPP,
                    externalChatId = "1203630002@g.us",
                    displayHandle = "Школа",
                    isAvailable = true,
                    isEnabled = true,
                    updatedAt = 1L,
                )
            ),
            groupIds = emptySet(),
            updatedAt = 1L,
        )
        val regularContact = Recipient(
            id = "u1",
            name = "Иван",
            phoneE164 = "+79991112233",
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = emptyMap(),
            groupIds = emptySet(),
            updatedAt = 1L,
        )

        assertEquals("channel:1001:2002", parseTelegramTopicParentKey("channel:1001:2002:topic:42"))
        assertEquals(null, parseTelegramTopicParentKey("channel:1001:2002"))

        val entries = buildGroupPickerEntries(
            recipients = listOf(regularContact, waSub1, waSub2, tgGeneral, tgNews),
            groupId = "grp-1",
            query = "",
        )

        assertEquals(3, entries.size)
        // Selected Telegram forum group sorts first
        val first = entries[0] as GroupPickerEntry.TopicGroup
        assertEquals("Клуб", first.parentTitle)
        assertEquals(MessengerPlatform.TELEGRAM, first.platform)
        assertEquals(1, first.selectedCount)
        assertEquals(listOf("Новости", "General"), first.topics.map { it.topicTitle })

        val waGroup = entries.filterIsInstance<GroupPickerEntry.TopicGroup>()
            .first { it.platform == MessengerPlatform.WHATSAPP }
        assertEquals("Школа", waGroup.parentTitle)
        assertEquals(2, waGroup.topics.size)

        // Filtering by topic name narrows down the group
        val filtered = buildGroupPickerEntries(
            recipients = listOf(regularContact, waSub1, waSub2, tgGeneral, tgNews),
            groupId = "grp-1",
            query = "новост",
        )
        assertEquals(1, filtered.size)
        val filteredTg = filtered.single() as GroupPickerEntry.TopicGroup
        assertEquals(listOf("Новости"), filteredTg.topics.map { it.topicTitle })
    }

    @Test
    fun sendQueueRunnerSkipsMediaForTextOnlyRecipientsAndAvoidsUnusedUploads() = runBlocking {
        val bridge = FakeBridge()
        val blocks = listOf(
            PostBlock.Text("b1", "**Привет**"),
            PostBlock.Media(
                "b2",
                listOf(MediaAttachment("/p/1.jpg", "1.jpg", isVideo = false)),
            ),
            PostBlock.Text("b3", "До встречи"),
        )
        val targets = listOf(
            // Telegram has a normal recipient -> media should upload for Telegram
            target("r1", "Анна", MessengerPlatform.TELEGRAM, "tg-1", textOnly = false),
            // Telegram also has a text-only recipient -> receives only text blocks
            target("r2", "Дедушка", MessengerPlatform.TELEGRAM, "tg-2", textOnly = true),
            // WhatsApp only has a text-only recipient -> WhatsApp should NOT upload media at all
            target("r3", "Бабушка", MessengerPlatform.WHATSAPP, "wa-3", textOnly = true),
        )

        var lastProgress: SendBatchProgress? = null
        SendQueueRunner.run(
            targets = targets,
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = { lastProgress = it },
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )

        assertEquals(
            listOf(MessengerPlatform.TELEGRAM to listOf("/p/1.jpg")),
            bridge.uploadCalls,
        )
        assertEquals(
            listOf(
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "<b>Привет</b>", emptyList()),
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "", listOf("/p/1.jpg")),
                SentCall(MessengerPlatform.TELEGRAM, "tg-1", "До встречи", emptyList()),
                SentCall(MessengerPlatform.TELEGRAM, "tg-2", "<b>Привет</b>", emptyList()),
                SentCall(MessengerPlatform.TELEGRAM, "tg-2", "До встречи", emptyList()),
                SentCall(MessengerPlatform.WHATSAPP, "wa-3", "*Привет*", emptyList()),
                SentCall(MessengerPlatform.WHATSAPP, "wa-3", "До встречи", emptyList()),
            ),
            bridge.sentCalls,
        )
        assertEquals(3, lastProgress?.sentCount)
        assertEquals(0, lastProgress?.skippedCount)
        assertEquals(0, lastProgress?.failedCount)
    }

    @Test
    fun sendQueueRunnerSkipsTextOnlyRecipientOnMediaOnlyPost() = runBlocking {
        val bridge = FakeBridge()
        val blocks = listOf(
            PostBlock.Media(
                "b1",
                listOf(MediaAttachment("/p/photo.jpg", "photo.jpg", isVideo = false)),
            ),
        )
        val targets = listOf(
            target("r1", "Обычный", MessengerPlatform.TELEGRAM, "tg-1", textOnly = false),
            target("r2", "Только текст", MessengerPlatform.WHATSAPP, "wa-2", textOnly = true),
        )

        var lastProgress: SendBatchProgress? = null
        SendQueueRunner.run(
            targets = targets,
            blocks = blocks,
            bridge = bridge,
            repository = null,
            onProgress = { lastProgress = it },
            blockDelayMs = { 0L },
            targetDelayMs = { 0L },
        )

        assertEquals(listOf(MessengerPlatform.TELEGRAM to listOf("/p/photo.jpg")), bridge.uploadCalls)
        assertEquals(
            listOf(SentCall(MessengerPlatform.TELEGRAM, "tg-1", "", listOf("/p/photo.jpg"))),
            bridge.sentCalls,
        )
        assertEquals(1, lastProgress?.sentCount)
        assertEquals(1, lastProgress?.skippedCount)
        assertEquals(0, lastProgress?.failedCount)
        assertEquals(SendItemStatus.SENT, lastProgress?.items?.get(0)?.status)
        assertEquals(SendItemStatus.SKIPPED, lastProgress?.items?.get(1)?.status)
    }

    @Test
    fun deliveryPlannerFiltersByAllowedPlatforms() {
        val tgChannel = RecipientChannel("c1", "r1", MessengerPlatform.TELEGRAM, "tg-1", "@alice", isAvailable = true, isEnabled = true, updatedAt = 1L)
        val waChannel = RecipientChannel("c2", "r1", MessengerPlatform.WHATSAPP, "79990001122@s.whatsapp.net", "+79990001122", isAvailable = true, isEnabled = true, updatedAt = 1L)
        val maxChannel = RecipientChannel("c3", "r2", MessengerPlatform.MAX, "max-2", "+79990003344", isAvailable = true, isEnabled = true, updatedAt = 1L)

        val r1 = Recipient(
            id = "r1",
            name = "Alice",
            phoneE164 = "+79990001122",
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(MessengerPlatform.TELEGRAM to tgChannel, MessengerPlatform.WHATSAPP to waChannel),
            groupIds = setOf("g1"),
            updatedAt = 1L,
        )
        val r2 = Recipient(
            id = "r2",
            name = "Bob",
            phoneE164 = "+79990003344",
            isGroup = false,
            preferenceProfileId = null,
            notes = "",
            channels = mapOf(MessengerPlatform.MAX to maxChannel),
            groupIds = setOf("g1"),
            updatedAt = 1L,
        )

        val waOnly = DeliveryPlanner.buildPlan(
            selectedGroupIds = setOf("g1"),
            allRecipients = listOf(r1, r2),
            profilesById = emptyMap(),
            allowedPlatforms = setOf(MessengerPlatform.WHATSAPP),
        )
        assertEquals(1, waOnly.targets.size)
        assertEquals(MessengerPlatform.WHATSAPP, waOnly.targets.single().platform)
        assertEquals("r1", waOnly.targets.single().recipient.id)
        assertEquals(listOf("r2"), waOnly.skippedRecipients.map { it.id })

        val maxOnly = DeliveryPlanner.buildPlan(
            selectedGroupIds = setOf("g1"),
            allRecipients = listOf(r1, r2),
            profilesById = emptyMap(),
            allowedPlatforms = setOf(MessengerPlatform.MAX),
        )
        assertEquals(1, maxOnly.targets.size)
        assertEquals(MessengerPlatform.MAX, maxOnly.targets.single().platform)
        assertEquals("r2", maxOnly.targets.single().recipient.id)
    }
}
