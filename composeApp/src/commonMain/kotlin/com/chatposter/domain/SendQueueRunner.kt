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
    SKIPPED,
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
    val skippedCount: Int get() = items.count { it.status == SendItemStatus.SKIPPED }
    val failedCount: Int get() = items.count { it.status == SendItemStatus.FAILED }
}

/**
 * In-memory cache of already uploaded media handles for the currently open post,
 * keyed by platform and attachment localPath. Allows sending the same open post to
 * additional groups/recipients without re-uploading already uploaded media files.
 */
class PostMediaUploadCache {
    private val byPlatform = mutableMapOf<MessengerPlatform, MutableMap<String, UploadedMedia>>()

    fun get(platform: MessengerPlatform, localPath: String): UploadedMedia? =
        byPlatform[platform]?.get(localPath)

    fun put(platform: MessengerPlatform, localPath: String, uploaded: UploadedMedia) {
        val map = byPlatform.getOrPut(platform) { LinkedHashMap() }
        if (uploaded.localPath.isNotBlank()) {
            map[uploaded.localPath] = uploaded
        }
        map[localPath] = uploaded
    }

    fun remove(platform: MessengerPlatform, localPath: String) {
        byPlatform[platform]?.remove(localPath)
    }

    fun clearPlatform(platform: MessengerPlatform) {
        byPlatform.remove(platform)
    }

    fun retainPaths(activePaths: Set<String>) {
        if (activePaths.isEmpty()) {
            byPlatform.clear()
            return
        }
        val iterator = byPlatform.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.keys.retainAll(activePaths)
            if (entry.value.isEmpty()) {
                iterator.remove()
            }
        }
    }

    fun clear() {
        byPlatform.clear()
    }
}

/**
 * Executes a broadcast batch of ordered [PostBlock]s:
 * 1. Uploads all unique media across all blocks ONCE per platform involved in the batch,
 *    reusing already uploaded handles from [uploadedMediaCache] while the post remains open.
 * 2. Converts Markdown per platform for each text block.
 * 3. Sends blocks sequentially in exact order to each target (with a short pause between
 *    blocks to preserve server-side ordering, and a 2-4s anti-spam pause between targets).
 * 4. Logs every outcome to SQLite.
 */
object SendQueueRunner {

    private fun isStaleMediaHandleError(message: String): Boolean =
        message.contains("media handle not found", ignoreCase = true) ||
            message.contains("FILE_REFERENCE_EXPIRED", ignoreCase = true) ||
            message.contains("FILE_REFERENCE_INVALID", ignoreCase = true)

    suspend fun run(
        targets: List<DeliveryTarget>,
        blocks: List<PostBlock>,
        bridge: MessengerBridge,
        repository: ChatPosterRepository?,
        onProgress: (SendBatchProgress) -> Unit,
        uploadedMediaCache: PostMediaUploadCache = PostMediaUploadCache(),
        blockDelayMs: () -> Long = { 600L },
        targetDelayMs: () -> Long = { Random.nextLong(2000L, 4000L) },
    ) {
        val sendableBlocks = blocks.nonEmptyBlocks()
        if (sendableBlocks.isEmpty()) return

        val batchId = ChatPosterRepository.newId()
        val states = targets.map { SendItemState(it) }.toMutableList()
        val platformsInvolved = targets.map { it.platform }.distinct()
        val platformsNeedingMedia = targets
            .filter { !it.recipient.textOnly }
            .map { it.platform }
            .distinct()

        val uniqueAttachments = sendableBlocks.allAttachments()
        val missingByPlatform = platformsNeedingMedia.associateWith { platform ->
            uniqueAttachments.filter { att -> uploadedMediaCache.get(platform, att.localPath) == null }
        }
        val totalUploadFiles = missingByPlatform.values.sumOf { it.size }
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

        // Step 1: Upload only missing unique media across all blocks ONCE per platform (reusing cache)
        val uploadedByPlatform = mutableMapOf<MessengerPlatform, MutableMap<String, UploadedMedia>>()
        val freshlyUploadedPathsByPlatform = mutableMapOf<MessengerPlatform, MutableSet<String>>()
        val uploadErrorsByPlatform = mutableMapOf<MessengerPlatform, String>()

        if (uniqueAttachments.isNotEmpty()) {
            for (platform in platformsNeedingMedia) {
                val byPath = LinkedHashMap<String, UploadedMedia>(uniqueAttachments.size)
                val freshlyUploaded = mutableSetOf<String>()
                for (attachment in uniqueAttachments) {
                    val cached = uploadedMediaCache.get(platform, attachment.localPath)
                    if (cached != null) {
                        byPath[attachment.localPath] = cached
                    }
                }

                val missingAttachments = missingByPlatform[platform].orEmpty()
                var platformFailed = false
                for ((idx, attachment) in missingAttachments.withIndex()) {
                    emit(
                        phase = AppLocalization.strings.sendUploadingMediaFile(
                            platform.label,
                            idx + 1,
                            missingAttachments.size,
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
                            uploadedMediaCache.put(platform, attachment.localPath, uploaded)
                            freshlyUploaded += attachment.localPath
                            uploadedFilesCount++
                        }
                    }.onFailure {
                        uploadErrorsByPlatform[platform] = it.message ?: it.toString()
                        platformFailed = true
                    }
                    if (platformFailed) {
                        // Advance counter past skipped files for this platform so totals stay consistent
                        uploadedFilesCount += (missingAttachments.size - idx)
                        break
                    }
                }
                if (!platformFailed) {
                    uploadedByPlatform[platform] = byPath
                    freshlyUploadedPathsByPlatform[platform] = freshlyUploaded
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

            val recipientBlocks = sendableBlocks.blocksForRecipient(item.target.recipient)
            if (recipientBlocks.isEmpty()) {
                val reason = AppLocalization.strings.sendSkippedTextOnlyNoText
                states[i] = item.copy(status = SendItemStatus.SKIPPED, error = reason)
                repository?.logSendResult(batchId, item.target.recipient.id, platform, "SKIPPED", reason)
                emit(AppLocalization.strings.sendProgressStep(i + 1, states.size), true, SendBatchStage.SENDING_MESSAGES)
                continue
            }

            val needsMediaForTarget = recipientBlocks.any { it is PostBlock.Media }
            val uploadErr = if (needsMediaForTarget) uploadErrorsByPlatform[platform] else null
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
            val platformMediaMap = uploadedByPlatform.getOrPut(platform) { LinkedHashMap() }
            val freshlyUploadedPaths = freshlyUploadedPathsByPlatform.getOrPut(platform) { mutableSetOf() }
            val platformTextMap = formattedTextByPlatformAndBlockId[platform].orEmpty()

            var failedError: String? = null

            for (blockIdx in recipientBlocks.indices) {
                val block = recipientBlocks[blockIdx]
                val stepLabel = if (recipientBlocks.size > 1) {
                    AppLocalization.strings.sendToRecipientBlockStep(
                        platform.label,
                        item.target.recipient.name,
                        i + 1,
                        states.size,
                        blockIdx + 1,
                        recipientBlocks.size,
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
                            val firstTry = bridge.sendPost(
                                platform = platform,
                                chatId = chatId,
                                formattedText = "",
                                media = blockMedia,
                            )
                            val firstErrMsg = firstTry.exceptionOrNull()?.message.orEmpty()
                            val usedCachedHandle = block.attachments.any { it.localPath !in freshlyUploadedPaths }
                            if (firstTry.isFailure && usedCachedHandle && isStaleMediaHandleError(firstErrMsg)) {
                                // Cached handle expired or was cleared on the engine side — re-upload once and retry
                                val uniqueBlockAttachments = block.attachments.distinctBy { it.localPath }
                                var reuploadError: Throwable? = null
                                for ((reIdx, att) in uniqueBlockAttachments.withIndex()) {
                                    emit(
                                        phase = AppLocalization.strings.sendUploadingMediaFile(
                                            platform.label,
                                            reIdx + 1,
                                            uniqueBlockAttachments.size,
                                            att.fileName,
                                        ),
                                        running = true,
                                        stage = SendBatchStage.UPLOADING_MEDIA,
                                        uploadPlatform = platform,
                                        uploadFileName = att.fileName,
                                    )
                                    val reRes = bridge.uploadMedia(platform, listOf(att.localPath))
                                    val uploaded = reRes.getOrNull()?.firstOrNull()
                                    if (reRes.isFailure || uploaded == null) {
                                        uploadedMediaCache.remove(platform, att.localPath)
                                        reuploadError = reRes.exceptionOrNull()
                                            ?: IllegalStateException("Empty upload response for ${att.fileName}")
                                        break
                                    }
                                    if (uploaded.localPath.isNotBlank()) {
                                        platformMediaMap[uploaded.localPath] = uploaded
                                    }
                                    platformMediaMap[att.localPath] = uploaded
                                    uploadedMediaCache.put(platform, att.localPath, uploaded)
                                    freshlyUploadedPaths += att.localPath
                                }
                                if (reuploadError != null) {
                                    Result.failure(reuploadError)
                                } else {
                                    emit(stepLabel, true, SendBatchStage.SENDING_MESSAGES)
                                    val refreshedMedia = block.attachments.mapNotNull { platformMediaMap[it.localPath] }
                                    bridge.sendPost(
                                        platform = platform,
                                        chatId = chatId,
                                        formattedText = "",
                                        media = refreshedMedia,
                                    )
                                }
                            } else {
                                firstTry
                            }
                        }
                    }
                }

                if (result.isFailure) {
                    val rawMsg = result.exceptionOrNull()?.message ?: result.exceptionOrNull().toString()
                    failedError = if (recipientBlocks.size > 1) {
                        AppLocalization.strings.sendBlockFailedPrefix(blockIdx + 1, recipientBlocks.size, rawMsg)
                    } else {
                        rawMsg
                    }
                    break
                }

                // Short pause between blocks of the same message narrative to guarantee ordering
                if (blockIdx < recipientBlocks.lastIndex) {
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

        val sentCount = states.count { it.status == SendItemStatus.SENT }
        val skippedCount = states.count { it.status == SendItemStatus.SKIPPED }
        val finishLabel = if (skippedCount > 0) {
            AppLocalization.strings.sendFinishedWithSkipped(sentCount, states.size, skippedCount)
        } else {
            AppLocalization.strings.sendFinished(sentCount, states.size)
        }
        emit(finishLabel, false, SendBatchStage.FINISHED)
    }
}
