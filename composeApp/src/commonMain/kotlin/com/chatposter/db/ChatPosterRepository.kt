package com.chatposter.db

import com.chatposter.bridge.PhoneCheckResult
import com.chatposter.bridge.RemoteChat
import com.chatposter.domain.AudienceGroup
import com.chatposter.domain.MessengerPlatform
import com.chatposter.domain.PreferenceProfile
import com.chatposter.domain.Recipient
import com.chatposter.domain.RecipientChannel
import com.chatposter.sync.SyncAudienceGroup
import com.chatposter.sync.SyncPreferenceProfile
import com.chatposter.sync.SyncRecipient
import com.chatposter.sync.SyncRecipientChannel
import com.chatposter.sync.SyncRecipientGroupLink
import com.chatposter.sync.SyncSnapshot
import kotlin.time.Clock
import kotlin.random.Random

class ChatPosterRepository(
    private val database: ChatPosterDatabase,
) {
    private val queries = database.chatPosterQueries

    fun ensureDefaultData() {
        if (queries.selectActivePreferenceProfiles().executeAsList().isEmpty()) {
            val now = nowMillis()
            val defaults = listOf(
                PreferenceProfile("pref-tg", "Только Telegram", listOf(MessengerPlatform.TELEGRAM), now),
                PreferenceProfile("pref-max", "Только MAX", listOf(MessengerPlatform.MAX), now),
                PreferenceProfile("pref-wa", "Только WhatsApp", listOf(MessengerPlatform.WHATSAPP), now),
                PreferenceProfile(
                    "pref-tg-wa",
                    "Telegram + WhatsApp",
                    listOf(MessengerPlatform.TELEGRAM, MessengerPlatform.WHATSAPP),
                    now,
                ),
                PreferenceProfile(
                    "pref-max-wa",
                    "MAX + WhatsApp",
                    listOf(MessengerPlatform.MAX, MessengerPlatform.WHATSAPP),
                    now,
                ),
                PreferenceProfile(
                    "pref-tg-max",
                    "Telegram + MAX",
                    listOf(MessengerPlatform.TELEGRAM, MessengerPlatform.MAX),
                    now,
                ),
            )
            defaults.forEach { savePreferenceProfile(it) }
        }
    }

    fun getPreferenceProfiles(): List<PreferenceProfile> =
        queries.selectActivePreferenceProfiles().executeAsList().map { row ->
            PreferenceProfile(
                id = row.id,
                name = row.name,
                platforms = row.platforms_csv
                    .split(",")
                    .mapNotNull { MessengerPlatform.fromNameOrNull(it) },
                updatedAt = row.updated_at,
            )
        }

    fun savePreferenceProfile(profile: PreferenceProfile) {
        queries.upsertPreferenceProfile(
            id = profile.id,
            name = profile.name,
            platforms_csv = profile.platforms.joinToString(",") { it.name },
            updated_at = profile.updatedAt,
            deleted_at = null,
        )
    }

    fun getAudienceGroups(): List<AudienceGroup> =
        queries.selectActiveAudienceGroups().executeAsList().map { row ->
            AudienceGroup(
                id = row.id,
                name = row.name,
                colorHex = row.color_hex,
                updatedAt = row.updated_at,
            )
        }

    fun createAudienceGroup(name: String, colorHex: String = "#2563EB"): AudienceGroup {
        val now = nowMillis()
        val group = AudienceGroup(
            id = newId(),
            name = name.trim(),
            colorHex = colorHex,
            updatedAt = now,
        )
        queries.upsertAudienceGroup(
            id = group.id,
            name = group.name,
            color_hex = group.colorHex,
            updated_at = group.updatedAt,
            deleted_at = null,
        )
        return group
    }

    fun renameAudienceGroup(groupId: String, newName: String): AudienceGroup? {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return null
        val existing = getAudienceGroups().firstOrNull { it.id == groupId } ?: return null
        val now = nowMillis()
        val updated = existing.copy(
            name = trimmed,
            updatedAt = now,
        )
        queries.renameAudienceGroup(
            name = updated.name,
            updated_at = updated.updatedAt,
            id = updated.id,
        )
        return updated
    }

    fun deleteAudienceGroup(groupId: String) {
        val now = nowMillis()
        queries.softDeleteAudienceGroup(deleted_at = now, updated_at = now, id = groupId)
    }

    fun setRecipientInGroup(
        recipientId: String,
        groupId: String,
        member: Boolean,
        preferTelegramForPlus7: Boolean = false,
    ) {
        val now = nowMillis()
        if (member) {
            val recipientToAdjust = if (preferTelegramForPlus7) {
                getRecipients().firstOrNull { it.id == recipientId }
                    ?.takeIf { it.shouldPreferTelegramOverWhatsApp() }
            } else {
                null
            }
            queries.transaction {
                queries.upsertRecipientGroupLink(
                    recipient_id = recipientId,
                    group_id = groupId,
                    updated_at = now,
                    deleted_at = null,
                )
                if (recipientToAdjust != null) {
                    val tg = recipientToAdjust.channels[MessengerPlatform.TELEGRAM]
                    val wa = recipientToAdjust.channels[MessengerPlatform.WHATSAPP]
                    if (tg != null && wa != null) {
                        queries.upsertRecipientChannel(
                            id = tg.id,
                            recipient_id = recipientId,
                            platform = MessengerPlatform.TELEGRAM.name,
                            external_chat_id = tg.externalChatId,
                            display_handle = tg.displayHandle,
                            is_available = 1L,
                            is_enabled = 1L,
                            updated_at = now,
                            deleted_at = null,
                        )
                        queries.upsertRecipientChannel(
                            id = wa.id,
                            recipient_id = recipientId,
                            platform = MessengerPlatform.WHATSAPP.name,
                            external_chat_id = wa.externalChatId,
                            display_handle = wa.displayHandle,
                            is_available = 1L,
                            is_enabled = 0L,
                            updated_at = now,
                            deleted_at = null,
                        )
                    }
                }
            }
        } else {
            queries.softDeleteRecipientGroupLink(
                deleted_at = now,
                updated_at = now,
                recipient_id = recipientId,
                group_id = groupId,
            )
        }
    }

    fun getRecipients(): List<Recipient> {
        val channelsByRecipient = queries.selectActiveChannels().executeAsList()
            .mapNotNull { row ->
                val platform = MessengerPlatform.fromNameOrNull(row.platform) ?: return@mapNotNull null
                RecipientChannel(
                    id = row.id,
                    recipientId = row.recipient_id,
                    platform = platform,
                    externalChatId = row.external_chat_id,
                    displayHandle = row.display_handle,
                    isAvailable = row.is_available != 0L,
                    isEnabled = row.is_enabled != 0L,
                    updatedAt = row.updated_at,
                )
            }
            .groupBy { it.recipientId }
            .mapValues { (_, list) -> list.associateBy { it.platform } }

        val groupsByRecipient = queries.selectActiveRecipientGroupLinks().executeAsList()
            .groupBy { it.recipient_id }
            .mapValues { (_, list) -> list.map { it.group_id }.toSet() }

        return queries.selectActiveRecipients().executeAsList().map { row ->
            Recipient(
                id = row.id,
                name = row.name,
                phoneE164 = row.phone_e164,
                isGroup = row.is_group != 0L,
                preferenceProfileId = row.preference_profile_id,
                notes = row.notes,
                channels = channelsByRecipient[row.id].orEmpty(),
                groupIds = groupsByRecipient[row.id].orEmpty(),
                updatedAt = row.updated_at,
                textOnly = row.text_only != 0L,
            )
        }
    }

    fun saveRecipient(
        id: String = newId(),
        name: String,
        phoneE164: String?,
        isGroup: Boolean,
        preferenceProfileId: String?,
        notes: String = "",
        groupIds: Set<String>,
        channels: Map<MessengerPlatform, Pair<Boolean, Boolean>>, // platform -> (isAvailable, isEnabled)
        textOnly: Boolean = false,
    ): String {
        val now = nowMillis()
        val normalizedPhone = phoneE164?.trim()?.takeIf { it.isNotEmpty() }

        queries.transaction {
            queries.upsertRecipient(
                id = id,
                name = name.trim(),
                phone_e164 = normalizedPhone,
                is_group = if (isGroup) 1L else 0L,
                preference_profile_id = preferenceProfileId,
                notes = notes.trim(),
                text_only = if (textOnly) 1L else 0L,
                updated_at = now,
                deleted_at = null,
            )

            // Update channels
            val existingChannels = queries.selectChannelsForRecipient(id).executeAsList()
                .associateBy { it.platform }

            for (platform in MessengerPlatform.entries) {
                val (available, enabled) = channels[platform] ?: (false to false)
                val existing = existingChannels[platform.name]
                queries.upsertRecipientChannel(
                    id = existing?.id ?: newId(),
                    recipient_id = id,
                    platform = platform.name,
                    external_chat_id = existing?.external_chat_id ?: "",
                    display_handle = existing?.display_handle ?: "",
                    is_available = if (available) 1L else 0L,
                    is_enabled = if (available && enabled) 1L else 0L,
                    updated_at = now,
                    deleted_at = null,
                )
            }

            // Update group memberships (soft-delete removed links, upsert selected links)
            val currentLinks = queries.selectActiveRecipientGroupLinks().executeAsList()
                .filter { it.recipient_id == id }
                .map { it.group_id }
                .toSet()

            for (removedGroupId in currentLinks - groupIds) {
                queries.softDeleteRecipientGroupLink(
                    deleted_at = now,
                    updated_at = now,
                    recipient_id = id,
                    group_id = removedGroupId,
                )
            }
            for (addedGroupId in groupIds) {
                queries.upsertRecipientGroupLink(
                    recipient_id = id,
                    group_id = addedGroupId,
                    updated_at = now,
                    deleted_at = null,
                )
            }
        }
        return id
    }

    fun deleteRecipient(recipientId: String) {
        val now = nowMillis()
        queries.softDeleteRecipient(deleted_at = now, updated_at = now, id = recipientId)
    }

    /**
     * Merges remote chats pulled from Telegram/WhatsApp/MAX into local SQLite.
     * Matches existing contacts by external_chat_id or normalized phone_e164.
     * Returns count of imported/updated chats.
     */
    fun importRemoteChats(chats: List<RemoteChat>): Int {
        if (chats.isEmpty()) return 0
        val now = nowMillis()
        val existing = getRecipients()
        val byChatKey = mutableMapOf<Pair<MessengerPlatform, String>, Recipient>()
        val byPhone = mutableMapOf<String, Recipient>()

        for (r in existing) {
            r.phoneE164?.let { byPhone[normalizePhone(it)] = r }
            for ((platform, ch) in r.channels) {
                if (ch.externalChatId.isNotBlank()) {
                    byChatKey[platform to ch.externalChatId] = r
                }
            }
        }

        var count = 0
        queries.transaction {
            for (chat in chats) {
                val normPhone = chat.phoneE164.takeIf { it.isNotBlank() }?.let { normalizePhone(it) }
                val matched = byChatKey[chat.platform to chat.chatId]
                    ?: normPhone?.let { byPhone[it] }

                val recipientId = if (matched != null) {
                    if (matched.phoneE164 == null && normPhone != null) {
                        queries.upsertRecipient(
                            id = matched.id,
                            name = matched.name,
                            phone_e164 = normPhone,
                            is_group = if (matched.isGroup) 1L else 0L,
                            preference_profile_id = matched.preferenceProfileId,
                            notes = matched.notes,
                            text_only = if (matched.textOnly) 1L else 0L,
                            updated_at = now,
                            deleted_at = null,
                        )
                    }
                    matched.id
                } else {
                    val newRecipientId = newId()
                    queries.upsertRecipient(
                        id = newRecipientId,
                        name = chat.name.ifBlank { chat.displayHandle.ifBlank { chat.chatId } },
                        phone_e164 = normPhone,
                        is_group = if (chat.isGroup) 1L else 0L,
                        preference_profile_id = null,
                        notes = "",
                        text_only = 0L,
                        updated_at = now,
                        deleted_at = null,
                    )
                    newRecipientId
                }

                val existingCh = matched?.channels?.get(chat.platform)
                val enableByDefault = existingCh?.isEnabled ?: (matched == null)
                queries.upsertRecipientChannel(
                    id = existingCh?.id ?: newId(),
                    recipient_id = recipientId,
                    platform = chat.platform.name,
                    external_chat_id = chat.chatId,
                    display_handle = chat.displayHandle.ifBlank { existingCh?.displayHandle.orEmpty() },
                    is_available = 1L,
                    is_enabled = if (enableByDefault) 1L else 0L,
                    updated_at = now,
                    deleted_at = null,
                )
                count++
            }
        }
        return count
    }

    fun importPhoneBookEntries(entries: List<Pair<String, String>>): Int {
        if (entries.isEmpty()) return 0
        val now = nowMillis()
        val existingByPhone = getRecipients()
            .filter { !it.phoneE164.isNullOrBlank() }
            .associateBy { normalizePhone(it.phoneE164!!) }

        var added = 0
        queries.transaction {
            val seen = mutableSetOf<String>()
            for ((name, rawPhone) in entries) {
                val phone = normalizePhone(rawPhone)
                if (!seen.add(phone)) continue
                if (phone in existingByPhone) continue
                queries.upsertRecipient(
                    id = newId(),
                    name = name.trim(),
                    phone_e164 = phone,
                    is_group = 0L,
                    preference_profile_id = null,
                    notes = "",
                    text_only = 0L,
                    updated_at = now,
                    deleted_at = null,
                )
                added++
            }
        }
        return added
    }

    fun applyPhoneCheckResults(platform: MessengerPlatform, results: List<PhoneCheckResult>): Int {
        if (results.isEmpty()) return 0
        val now = nowMillis()
        val byPhone = getRecipients()
            .filter { !it.phoneE164.isNullOrBlank() }
            .associateBy { normalizePhone(it.phoneE164!!) }

        var updated = 0
        queries.transaction {
            for (res in results) {
                val r = byPhone[normalizePhone(res.phone)] ?: continue
                val existingCh = r.channels[platform]
                queries.upsertRecipientChannel(
                    id = existingCh?.id ?: newId(),
                    recipient_id = r.id,
                    platform = platform.name,
                    external_chat_id = res.chatId.ifBlank { existingCh?.externalChatId.orEmpty() },
                    display_handle = existingCh?.displayHandle.orEmpty().ifBlank { res.phone },
                    is_available = if (res.available) 1L else 0L,
                    is_enabled = if (res.available && (existingCh?.isEnabled == true)) 1L else 0L,
                    updated_at = now,
                    deleted_at = null,
                )
                updated++
            }
        }
        return updated
    }

    fun logSendResult(
        batchId: String,
        recipientId: String,
        platform: MessengerPlatform,
        status: String,
        errorMessage: String?,
    ) {
        queries.insertSendLog(
            id = newId(),
            batch_id = batchId,
            recipient_id = recipientId,
            platform = platform.name,
            status = status,
            error_message = errorMessage,
            created_at = nowMillis(),
        )
    }

    fun exportSyncSnapshot(): SyncSnapshot = SyncSnapshot(
        schemaVersion = 1,
        exportedAt = nowMillis(),
        preferenceProfiles = queries.selectAllPreferenceProfilesForSync().executeAsList().map { r ->
            SyncPreferenceProfile(
                id = r.id,
                name = r.name,
                platformsCsv = r.platforms_csv,
                updatedAt = r.updated_at,
                deletedAt = r.deleted_at,
            )
        },
        audienceGroups = queries.selectAllAudienceGroupsForSync().executeAsList().map { r ->
            SyncAudienceGroup(
                id = r.id,
                name = r.name,
                colorHex = r.color_hex,
                updatedAt = r.updated_at,
                deletedAt = r.deleted_at,
            )
        },
        recipients = queries.selectAllRecipientsForSync().executeAsList().map { r ->
            SyncRecipient(
                id = r.id,
                name = r.name,
                phoneE164 = r.phone_e164,
                isGroup = r.is_group != 0L,
                preferenceProfileId = r.preference_profile_id,
                notes = r.notes,
                textOnly = r.text_only != 0L,
                updatedAt = r.updated_at,
                deletedAt = r.deleted_at,
            )
        },
        recipientChannels = queries.selectAllChannelsForSync().executeAsList().map { r ->
            SyncRecipientChannel(
                id = r.id,
                recipientId = r.recipient_id,
                platform = r.platform,
                externalChatId = r.external_chat_id,
                displayHandle = r.display_handle,
                isAvailable = r.is_available != 0L,
                isEnabled = r.is_enabled != 0L,
                updatedAt = r.updated_at,
                deletedAt = r.deleted_at,
            )
        },
        recipientGroupLinks = queries.selectAllRecipientGroupLinksForSync().executeAsList().map { r ->
            SyncRecipientGroupLink(
                recipientId = r.recipient_id,
                groupId = r.group_id,
                updatedAt = r.updated_at,
                deletedAt = r.deleted_at,
            )
        },
    )

    fun applyMergedSnapshot(snapshot: SyncSnapshot) {
        queries.transaction {
            for (p in snapshot.preferenceProfiles) {
                queries.upsertPreferenceProfile(
                    id = p.id,
                    name = p.name,
                    platforms_csv = p.platformsCsv,
                    updated_at = p.updatedAt,
                    deleted_at = p.deletedAt,
                )
            }
            for (g in snapshot.audienceGroups) {
                queries.upsertAudienceGroup(
                    id = g.id,
                    name = g.name,
                    color_hex = g.colorHex,
                    updated_at = g.updatedAt,
                    deleted_at = g.deletedAt,
                )
            }
            for (r in snapshot.recipients) {
                queries.upsertRecipient(
                    id = r.id,
                    name = r.name,
                    phone_e164 = r.phoneE164,
                    is_group = if (r.isGroup) 1L else 0L,
                    preference_profile_id = r.preferenceProfileId,
                    notes = r.notes,
                    text_only = if (r.textOnly) 1L else 0L,
                    updated_at = r.updatedAt,
                    deleted_at = r.deletedAt,
                )
            }
            for (c in snapshot.recipientChannels) {
                queries.upsertRecipientChannel(
                    id = c.id,
                    recipient_id = c.recipientId,
                    platform = c.platform,
                    external_chat_id = c.externalChatId,
                    display_handle = c.displayHandle,
                    is_available = if (c.isAvailable) 1L else 0L,
                    is_enabled = if (c.isEnabled) 1L else 0L,
                    updated_at = c.updatedAt,
                    deleted_at = c.deletedAt,
                )
            }
            for (l in snapshot.recipientGroupLinks) {
                queries.upsertRecipientGroupLink(
                    recipient_id = l.recipientId,
                    group_id = l.groupId,
                    updated_at = l.updatedAt,
                    deleted_at = l.deletedAt,
                )
            }
        }
    }

    private fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.isEmpty()) raw.trim() else "+$digits"
    }

    companion object {
        fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

        fun newId(): String {
            val bytes = Random.nextBytes(16)
            return bytes.joinToString("") { b ->
                val v = b.toInt() and 0xFF
                val hex = v.toString(16)
                if (hex.length == 1) "0$hex" else hex
            }
        }
    }
}
