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

enum class SendBatchStage {
    UPLOADING_MEDIA,
    SENDING_MESSAGES,
    FINISHED,
}

data class SendBatchProgress(
    val batchId: String,
    val phaseLabel: String,
    val items: List<SendItemState>,
    val isRunning: Boolean,
    val stage: SendBatchStage = if (isRunning) SendBatchStage.SENDING_MESSAGES else SendBatchStage.FINISHED,
    val uploadPlatform: MessengerPlatform? = null,
    val uploadFileName: String? = null,
    val uploadedFilesCount: Int = 0,
    val totalUploadFiles: Int = 0,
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

        val uniqueAttachments = sendableBlocks.allAttachments()
        val totalUploadFiles = uniqueAttachments.size * platformsInvolved.size
        var uploadedFilesCount = 0

        fun emit(
            phase: String,
            running: Boolean,
            stage: SendBatchStage,
            uploadPlatform: MessengerPlatform? = null,
            uploadFileName: String? = null,
        ) {
            onProgress(
                SendBatchProgress(
                    batchId = batchId,
                    phaseLabel = phase,
                    items = states.toList(),
                    isRunning = running,
                    stage = stage,
                    uploadPlatform = uploadPlatform,
                    uploadFileName = uploadFileName,
                    uploadedFilesCount = uploadedFilesCount,
                    totalUploadFiles = totalUploadFiles,
                )
            )
        }

        // Step 1: Upload all unique media across all blocks ONCE per platform (one file at a time for live progress)
        val uploadedByPlatform = mutableMapOf<MessengerPlatform, Map<String, UploadedMedia>>()
        val uploadErrorsByPlatform = mutableMapOf<MessengerPlatform, String>()

        if (uniqueAttachments.isNotEmpty()) {
            for (platform in platformsInvolved) {
                val byPath = LinkedHashMap<String, UploadedMedia>(uniqueAttachments.size)
                var platformFailed = false
                for ((idx, attachment) in uniqueAttachments.withIndex()) {
                    emit(
                        phase = AppLocalization.strings.sendUploadingMediaFile(
                            platform.label,
                            idx + 1,
                            uniqueAttachments.size,
                            attachment.fileName,
                        ),
                        running = true,
                        stage = SendBatchStage.UPLOADING_MEDIA,
                        uploadPlatform = platform,
                        uploadFileName = attachment.fileName,
                    )
                    val res = bridge.uploadMedia(platform, listOf(attachment.localPath))
                    res.onSuccess { uploadedList ->
                        val uploaded = uploadedList.firstOrNull()
                        if (uploaded == null) {
                            uploadErrorsByPlatform[platform] = "Empty upload response for ${attachment.fileName}"
                            platformFailed = true
                        } else {
                            if (uploaded.localPath.isNotBlank()) {
                                byPath[uploaded.localPath] = uploaded
                            }
                            byPath.putIfAbsent(attachment.localPath, uploaded)
                            uploadedFilesCount++
                        }
                    }.onFailure {
                        uploadErrorsByPlatform[platform] = it.message ?: it.toString()
                        platformFailed = true
                    }
                    if (platformFailed) {
                        // Advance counter past skipped files for this platform so totals stay consistent
                        uploadedFilesCount += (uniqueAttachments.size - idx)
                        break
                    }
                }
                if (!platformFailed) {
                    uploadedByPlatform[platform] = byPath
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
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true, SendBatchStage.SENDING_MESSAGES)
                continue
            }

            if (chatId.isBlank()) {
                val msg = AppLocalization.strings.sendMissingChatIdOrPhone(platform.label)
                states[i] = item.copy(status = SendItemStatus.FAILED, error = msg)
                repository?.logSendResult(batchId, item.target.recipient.id, platform, "FAILED", msg)
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true, SendBatchStage.SENDING_MESSAGES)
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
                emit(stepLabel, true, SendBatchStage.SENDING_MESSAGES)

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

            emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true, SendBatchStage.SENDING_MESSAGES)

            // Human-like delay between sends to different targets (2.0 - 4.0 sec), skip after last item
            if (i < states.lastIndex) {
                val pause = targetDelayMs()
                if (pause > 0L) delay(pause)
            }
        }

        emit(AppLocalization.strings.sendFinished(states.count { it.status == SendItemStatus.SENT }, states.size), false, SendBatchStage.FINISHED)
    }
}
