package com.chatposter.bridge

import com.chatposter.domain.MessengerPlatform

/**
 * Placeholder bridge for Android until Stage 4 (gomobile .aar integration).
 */
class AndroidGoBridge : MessengerBridge {
    override suspend fun getStatus(): Result<EngineStatus> = Result.success(
        EngineStatus(
            engineVersion = "0.2.0-android-stub",
            platforms = mapOf(
                MessengerPlatform.TELEGRAM to "DISCONNECTED",
                MessengerPlatform.WHATSAPP to "DISCONNECTED",
                MessengerPlatform.MAX to "DISCONNECTED",
            ),
        )
    )

    override suspend fun startWhatsAppLogin(): Result<String> = notReady()
    override suspend fun startTelegramLogin(apiId: Int, apiHash: String, phone: String): Result<Unit> = notReady()
    override suspend fun submitTelegramCode(code: String, password: String): Result<Unit> = notReady()
    override suspend fun startMaxQrLogin(): Result<String> = notReady()
    override suspend fun startMaxLogin(phone: String): Result<Unit> = notReady()
    override suspend fun submitMaxCode(code: String): Result<Unit> = notReady()
    override suspend fun logout(platform: MessengerPlatform): Result<Unit> = notReady()
    override suspend fun getChats(platform: MessengerPlatform): Result<List<RemoteChat>> = notReady()
    override suspend fun checkPhones(platform: MessengerPlatform, phones: List<String>): Result<List<PhoneCheckResult>> = notReady()
    override suspend fun uploadMedia(platform: MessengerPlatform, filePaths: List<String>): Result<List<UploadedMedia>> = notReady()
    override suspend fun sendPost(
        platform: MessengerPlatform,
        chatId: String,
        formattedText: String,
        media: List<UploadedMedia>,
    ): Result<Unit> = notReady()

    private fun <T> notReady(): Result<T> =
        Result.failure(UnsupportedOperationException("Android gomobile .aar будет подключён на Этапе 4"))

    override fun shutdown() = Unit
}
