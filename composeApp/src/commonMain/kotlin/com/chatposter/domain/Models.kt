package com.chatposter.domain

import kotlinx.serialization.Serializable

@Serializable
enum class MessengerPlatform(val label: String, val shortLabel: String) {
    TELEGRAM("Telegram", "TG"),
    WHATSAPP("WhatsApp", "WA"),
    MAX("MAX", "MAX");

    companion object {
        fun fromNameOrNull(value: String): MessengerPlatform? =
            entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
    }
}

@Serializable
data class PreferenceProfile(
    val id: String,
    val name: String,
    val platforms: List<MessengerPlatform>,
    val updatedAt: Long,
)

@Serializable
data class AudienceGroup(
    val id: String,
    val name: String,
    val colorHex: String,
    val updatedAt: Long,
)

@Serializable
data class RecipientChannel(
    val id: String,
    val recipientId: String,
    val platform: MessengerPlatform,
    val externalChatId: String,
    val displayHandle: String,
    val isAvailable: Boolean,
    val isEnabled: Boolean,
    val updatedAt: Long,
)

@Serializable
data class Recipient(
    val id: String,
    val name: String,
    val phoneE164: String?,
    val isGroup: Boolean,
    val preferenceProfileId: String?,
    val notes: String,
    val channels: Map<MessengerPlatform, RecipientChannel>,
    val groupIds: Set<String>,
    val updatedAt: Long,
    val textOnly: Boolean = false,
) {
    /**
     * Domain rule: if a phone number is present and does NOT start with +7,
     * MAX is not eligible for automatic lookup.
     */
    fun isEligibleForMaxLookup(): Boolean {
        val phone = phoneE164?.trim() ?: return false
        return phone.startsWith("+7")
    }

    /**
     * Checks whether the recipient's phone number or WhatsApp handle/JID starts with +7.
     */
    fun hasPlus7PhoneOrWhatsApp(): Boolean {
        val phone = phoneE164?.trim()
        if (phone != null && phone.startsWith("+7")) return true
        val wa = channels[MessengerPlatform.WHATSAPP] ?: return false
        val handle = wa.displayHandle.trim()
        if (handle.startsWith("+7")) return true
        val chatId = wa.externalChatId.trim()
        val jidUser = chatId.substringBefore('@')
        if (chatId.contains("@s.whatsapp.net", ignoreCase = true) &&
            jidUser.startsWith("7") &&
            jidUser.length >= 10 &&
            jidUser.all { it.isDigit() }
        ) {
            return true
        }
        return false
    }

    /**
     * True when the recipient has a +7 phone/WhatsApp and both Telegram and WhatsApp are available.
     */
    fun shouldPreferTelegramOverWhatsApp(): Boolean {
        if (!hasPlus7PhoneOrWhatsApp()) return false
        val tgAvailable = channels[MessengerPlatform.TELEGRAM]?.isAvailable == true
        val waAvailable = channels[MessengerPlatform.WHATSAPP]?.isAvailable == true
        return tgAvailable && waAvailable
    }

    /**
     * Returns parent-group metadata if this recipient represents a Telegram forum topic
     * (`channel:<id>:<hash>:topic:<topicId>`) or a WhatsApp community subgroup.
     */
    fun topicParentInfo(): TopicParentInfo? {
        val tg = channels[MessengerPlatform.TELEGRAM]
        if (tg != null) {
            val baseChannelKey = parseTelegramTopicParentKey(tg.externalChatId)
            if (baseChannelKey != null) {
                val parentTitle = tg.displayHandle.trim().ifEmpty {
                    name.substringBefore(" / ").trim()
                }
                val topicTitle = if (name.contains(" / ")) {
                    name.substringAfter(" / ").trim().ifEmpty { name }
                } else {
                    name
                }
                return TopicParentInfo(
                    parentKey = "TELEGRAM:$baseChannelKey",
                    parentTitle = parentTitle.ifEmpty { name },
                    topicTitle = topicTitle,
                    platform = MessengerPlatform.TELEGRAM,
                )
            }
        }

        val wa = channels[MessengerPlatform.WHATSAPP]
        if (isGroup && wa != null && wa.displayHandle.isNotBlank() &&
            wa.externalChatId.endsWith("@g.us", ignoreCase = true)
        ) {
            val parentTitle = wa.displayHandle.trim()
            val prefix = "$parentTitle / "
            val topicTitle = if (name.startsWith(prefix)) {
                name.removePrefix(prefix).trim().ifEmpty { name }
            } else {
                name
            }
            return TopicParentInfo(
                parentKey = "WHATSAPP:${parentTitle.lowercase()}",
                parentTitle = parentTitle,
                topicTitle = topicTitle,
                platform = MessengerPlatform.WHATSAPP,
            )
        }

        return null
    }
}

data class TopicParentInfo(
    val parentKey: String,
    val parentTitle: String,
    val topicTitle: String,
    val platform: MessengerPlatform,
)

data class TopicPickerItem(
    val recipient: Recipient,
    val topicTitle: String,
    val isMember: Boolean,
)

sealed interface GroupPickerEntry {
    val sortSelected: Boolean

    data class Single(
        val recipient: Recipient,
        override val sortSelected: Boolean,
    ) : GroupPickerEntry

    data class TopicGroup(
        val parentKey: String,
        val parentTitle: String,
        val platform: MessengerPlatform,
        val topics: List<TopicPickerItem>,
        val selectedCount: Int,
    ) : GroupPickerEntry {
        override val sortSelected: Boolean
            get() = selectedCount > 0
    }
}

fun parseTelegramTopicParentKey(externalChatId: String): String? {
    val parts = externalChatId.trim().split(":")
    if (parts.size != 5 || parts[0] != "channel" || parts[3] != "topic") return null
    val channelId = parts[1].toLongOrNull() ?: return null
    val accessHash = parts[2].toLongOrNull() ?: return null
    val topicId = parts[4].toIntOrNull() ?: return null
    if (topicId <= 0) return null
    return "channel:$channelId:$accessHash"
}

fun buildGroupPickerEntries(
    recipients: List<Recipient>,
    groupId: String,
    query: String,
): List<GroupPickerEntry> {
    val q = query.trim().lowercase()
    val matched = if (q.isEmpty()) {
        recipients
    } else {
        recipients.filter { r ->
            r.name.lowercase().contains(q) ||
                (r.phoneE164?.lowercase()?.contains(q) == true) ||
                r.channels.values.any { it.displayHandle.lowercase().contains(q) }
        }
    }

    val grouped = linkedMapOf<String, MutableList<Pair<Recipient, TopicParentInfo>>>()
    val standalone = mutableListOf<Recipient>()

    for (r in matched) {
        val info = r.topicParentInfo()
        if (info == null) {
            standalone += r
        } else {
            grouped.getOrPut(info.parentKey) { mutableListOf() } += (r to info)
        }
    }

    val entries = mutableListOf<GroupPickerEntry>()
    for ((parentKey, pairs) in grouped) {
        val firstInfo = pairs.first().second
        val shouldGroup = firstInfo.platform == MessengerPlatform.TELEGRAM || pairs.size >= 2
        if (!shouldGroup) {
            standalone += pairs.map { it.first }
            continue
        }
        val topics = pairs.map { (recipient, info) ->
            TopicPickerItem(
                recipient = recipient,
                topicTitle = info.topicTitle,
                isMember = groupId in recipient.groupIds,
            )
        }.sortedWith(
            compareByDescending<TopicPickerItem> { it.isMember }
                .thenBy { it.topicTitle.lowercase() }
        )
        entries += GroupPickerEntry.TopicGroup(
            parentKey = parentKey,
            parentTitle = firstInfo.parentTitle,
            platform = firstInfo.platform,
            topics = topics,
            selectedCount = topics.count { it.isMember },
        )
    }

    for (r in standalone) {
        entries += GroupPickerEntry.Single(
            recipient = r,
            sortSelected = groupId in r.groupIds,
        )
    }

    return entries.sortedByDescending { it.sortSelected }
}

data class MediaAttachment(
    val localPath: String,
    val fileName: String,
    val isVideo: Boolean,
)

sealed interface PostBlock {
    val id: String

    data class Text(
        override val id: String,
        val markdown: String = "",
    ) : PostBlock

    data class Media(
        override val id: String,
        val attachments: List<MediaAttachment> = emptyList(),
    ) : PostBlock
}

fun List<PostBlock>.nonEmptyBlocks(): List<PostBlock> = filter { block ->
    when (block) {
        is PostBlock.Text -> block.markdown.isNotBlank()
        is PostBlock.Media -> block.attachments.isNotEmpty()
    }
}

fun List<PostBlock>.allAttachments(): List<MediaAttachment> =
    filterIsInstance<PostBlock.Media>()
        .flatMap { it.attachments }
        .distinctBy { it.localPath }

fun List<PostBlock>.hasSendableContent(): Boolean = nonEmptyBlocks().isNotEmpty()

fun List<PostBlock>.blocksForRecipient(recipient: Recipient): List<PostBlock> =
    nonEmptyBlocks().filter { block ->
        !recipient.textOnly || block is PostBlock.Text
    }

data class DeliveryTarget(
    val recipient: Recipient,
    val platform: MessengerPlatform,
    val channel: RecipientChannel,
)

data class DeliveryPlan(
    val targets: List<DeliveryTarget>,
    val skippedRecipients: List<Recipient>,
) {
    val uniqueRecipientCount: Int
        get() = targets.map { it.recipient.id }.toSet().size

    val countByPlatform: Map<MessengerPlatform, Int>
        get() = targets.groupingBy { it.platform }.eachCount()
}
