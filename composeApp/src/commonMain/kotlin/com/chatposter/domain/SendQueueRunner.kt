package com.chatposter.domain

import com.chatposter.bridge.MessengerBridge
import com.chatposter.bridge.UploadedMedia
import com.chatposter.db.ChatPosterRepository
import com.chatposter.i18n.AppLocalization
import kotlinx.coroutines.delay
import kotlin.random.Random

enum class SendItemStatus {
    PENDING,
    SENDING,
    SENT,
    FAILED,
}

data class SendItemState(
    val target: DeliveryTarget,
    val status: SendItemStatus = SendItemStatus.PENDING,
    val error: String? = null,
)

data class SendBatchProgress(
    val batchId: String,
    val phaseLabel: String,
    val items: List<SendItemState>,
    val isRunning: Boolean,
) {
    val sentCount: Int get() = items.count { it.status == SendItemStatus.SENT }
    val failedCount: Int get() = items.count { it.status == SendItemStatus.FAILED }
}

/**
 * Executes a broadcast batch:
 * 1. Uploads media ONCE per platform involved in the batch.
 * 2. Converts Markdown per platform.
 * 3. Sends to each target with human-like random pauses (2-4s) to reduce anti-spam risk.
 * 4. Logs every outcome to SQLite.
 */
object SendQueueRunner {

    suspend fun run(
        targets: List<DeliveryTarget>,
        markdownText: String,
        attachments: List<MediaAttachment>,
        bridge: MessengerBridge,
        repository: ChatPosterRepository,
        onProgress: (SendBatchProgress) -> Unit,
    ) {
        val batchId = ChatPosterRepository.newId()
        val states = targets.map { SendItemState(it) }.toMutableList()
        val platformsInvolved = targets.map { it.platform }.distinct()

        fun emit(phase: String, running: Boolean) {
            onProgress(
                SendBatchProgress(
                    batchId = batchId,
                    phaseLabel = phase,
                    items = states.toList(),
                    isRunning = running,
                )
            )
        }

        // Step 1: Upload media ONCE per platform
        val uploadedByPlatform = mutableMapOf<MessengerPlatform, List<UploadedMedia>>()
        val uploadErrorsByPlatform = mutableMapOf<MessengerPlatform, String>()

        if (attachments.isNotEmpty()) {
            val filePaths = attachments.map { it.localPath }
            for (platform in platformsInvolved) {
                emit(AppLocalization.strings.sendUploadingMedia(attachments.size, platform.label), true)
                val res = bridge.uploadMedia(platform, filePaths)
                res.onSuccess { uploadedByPlatform[platform] = it }
                    .onFailure { uploadErrorsByPlatform[platform] = it.message ?: it.toString() }
            }
        }

        // Step 2: Send to each target with random anti-ban delay
        val formattedByPlatform = platformsInvolved.associateWith { p ->
            MarkdownConverter.convert(markdownText, p)
        }

        for (i in states.indices) {
            val item = states[i]
            val platform = item.target.platform
            val chatId = item.target.channel.externalChatId.ifBlank {
                item.target.recipient.phoneE164.orEmpty()
            }

            val uploadErr = uploadErrorsByPlatform[platform]
            if (uploadErr != null) {
                states[i] = item.copy(status = SendItemStatus.FAILED, error = AppLocalization.strings.sendMediaUploadError(uploadErr))
                repository.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", uploadErr)
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true)
                continue
            }

            if (chatId.isBlank()) {
                val msg = AppLocalization.strings.sendMissingChatIdOrPhone(platform.label)
                states[i] = item.copy(status = SendItemStatus.FAILED, error = msg)
                repository.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", msg)
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true)
                continue
            }

            states[i] = item.copy(status = SendItemStatus.SENDING)
            emit(AppLocalization.strings.sendToRecipientStep(platform.label, item.target.recipient.name, i + 1, states.size), true)

            val result = bridge.sendPost(
                platform = platform,
                chatId = chatId,
                formattedText = formattedByPlatform[platform].orEmpty(),
                media = uploadedByPlatform[platform].orEmpty(),
            )

            result.onSuccess {
                states[i] = item.copy(status = SendItemStatus.SENT, error = null)
                repository.logSendResult(batchId, item.target.recipient.id, platform, "SENT", null)
            }.onFailure { err ->
                val msg = err.message ?: err.toString()
                states[i] = item.copy(status = SendItemStatus.FAILED, error = msg)
                repository.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", msg)
            }

            emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true)

            // Human-like delay between sends (2.0 - 4.0 sec), skip after last item
            if (i < states.lastIndex) {
                delay(Random.nextLong(2000L, 4000L))
            }
        }

        emit(AppLocalization.strings.sendFinished(states.count { it.status == SendItemStatus.SENT }, states.size), false)
    }
}
