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
