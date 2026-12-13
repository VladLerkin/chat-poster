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
 * Executes a broadcast batch of ordered [PostBlock]s:
 * 1. Uploads all unique media across all blocks ONCE per platform involved in the batch.
 * 2. Converts Markdown per platform for each text block.
 * 3. Sends blocks sequentially in exact order to each target (with a short pause between
 *    blocks to preserve server-side ordering, and a 2-4s anti-spam pause between targets).
 * 4. Logs every outcome to SQLite.
 */
object SendQueueRunner {

    suspend fun run(
        targets: List<DeliveryTarget>,
        blocks: List<PostBlock>,
        bridge: MessengerBridge,
        repository: ChatPosterRepository?,
        onProgress: (SendBatchProgress) -> Unit,
        blockDelayMs: () -> Long = { 600L },
        targetDelayMs: () -> Long = { Random.nextLong(2000L, 4000L) },
    ) {
        val sendableBlocks = blocks.nonEmptyBlocks()
        if (sendableBlocks.isEmpty()) return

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

        // Step 1: Upload all unique media across all blocks ONCE per platform
        val uniqueAttachments = sendableBlocks.allAttachments()
        val uploadedByPlatform = mutableMapOf<MessengerPlatform, Map<String, UploadedMedia>>()
        val uploadErrorsByPlatform = mutableMapOf<MessengerPlatform, String>()

        if (uniqueAttachments.isNotEmpty()) {
            val filePaths = uniqueAttachments.map { it.localPath }
            for (platform in platformsInvolved) {
                emit(AppLocalization.strings.sendUploadingMedia(uniqueAttachments.size, platform.label), true)
                val res = bridge.uploadMedia(platform, filePaths)
                res.onSuccess { uploadedList ->
                    val byPath = LinkedHashMap<String, UploadedMedia>(uploadedList.size)
                    uploadedList.forEachIndexed { idx, uploaded ->
                        if (uploaded.localPath.isNotBlank()) {
                            byPath[uploaded.localPath] = uploaded
                        }
                        if (idx < filePaths.size) {
                            byPath.putIfAbsent(filePaths[idx], uploaded)
                        }
                    }
                    uploadedByPlatform[platform] = byPath
                }.onFailure {
                    uploadErrorsByPlatform[platform] = it.message ?: it.toString()
                }
            }
        }

        // Pre-format all text blocks per platform
        val formattedTextByPlatformAndBlockId = platformsInvolved.associateWith { platform ->
            sendableBlocks.filterIsInstance<PostBlock.Text>().associate { block ->
                block.id to MarkdownConverter.convert(block.markdown, platform)
            }
        }

        // Step 2: Send all blocks in order to each target
        for (i in states.indices) {
            val item = states[i]
            val platform = item.target.platform
            val chatId = item.target.channel.externalChatId.ifBlank {
                item.target.recipient.phoneE164.orEmpty()
            }

            val uploadErr = uploadErrorsByPlatform[platform]
            if (uploadErr != null) {
                states[i] = item.copy(
                    status = SendItemStatus.FAILED,
                    error = AppLocalization.strings.sendMediaUploadError(uploadErr),
                )
                repository?.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", uploadErr)
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true)
                continue
            }

            if (chatId.isBlank()) {
                val msg = AppLocalization.strings.sendMissingChatIdOrPhone(platform.label)
                states[i] = item.copy(status = SendItemStatus.FAILED, error = msg)
                repository?.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", msg)
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true)
                continue
            }

            states[i] = item.copy(status = SendItemStatus.SENDING)
            val platformMediaMap = uploadedByPlatform[platform].orEmpty()
            val platformTextMap = formattedTextByPlatformAndBlockId[platform].orEmpty()

            var failedError: String? = null

            for (blockIdx in sendableBlocks.indices) {
                val block = sendableBlocks[blockIdx]
                val stepLabel = if (sendableBlocks.size > 1) {
                    AppLocalization.strings.sendToRecipientBlockStep(
                        platform.label,
                        item.target.recipient.name,
                        i + 1,
                        states.size,
                        blockIdx + 1,
                        sendableBlocks.size,
                    )
                } else {
                    AppLocalization.strings.sendToRecipientStep(
                        platform.label,
                        item.target.recipient.name,
                        i + 1,
                        states.size,
                    )
                }
                emit(stepLabel, true)

                val result = when (block) {
                    is PostBlock.Text -> {
                        bridge.sendPost(
                            platform = platform,
                            chatId = chatId,
                            formattedText = platformTextMap[block.id].orEmpty(),
                            media = emptyList(),
                        )
                    }

                    is PostBlock.Media -> {
                        val blockMedia = block.attachments.mapNotNull { att ->
                            platformMediaMap[att.localPath]
                        }
                        if (blockMedia.size != block.attachments.size) {
                            Result.failure(IllegalStateException("Missing uploaded media handle for block ${blockIdx + 1}"))
                        } else {
                            bridge.sendPost(
                                platform = platform,
                                chatId = chatId,
                                formattedText = "",
                                media = blockMedia,
                            )
                        }
                    }
                }

                if (result.isFailure) {
                    val rawMsg = result.exceptionOrNull()?.message ?: result.exceptionOrNull().toString()
                    failedError = if (sendableBlocks.size > 1) {
                        AppLocalization.strings.sendBlockFailedPrefix(blockIdx + 1, sendableBlocks.size, rawMsg)
                    } else {
                        rawMsg
                    }
                    break
                }

                // Short pause between blocks of the same message narrative to guarantee ordering
                if (blockIdx < sendableBlocks.lastIndex) {
                    val pause = blockDelayMs()
                    if (pause > 0L) delay(pause)
                }
            }

            if (failedError == null) {
                states[i] = item.copy(status = SendItemStatus.SENT, error = null)
                repository?.logSendResult(batchId, item.target.recipient.id, platform, "SENT", null)
            } else {
                states[i] = item.copy(status = SendItemStatus.FAILED, error = failedError)
                repository?.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", failedError)
            }

            emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true)

            // Human-like delay between sends to different targets (2.0 - 4.0 sec), skip after last item
            if (i < states.lastIndex) {
                val pause = targetDelayMs()
                if (pause > 0L) delay(pause)
            }
        }

        emit(AppLocalization.strings.sendFinished(states.count { it.status == SendItemStatus.SENT }, states.size), false)
    }
}
