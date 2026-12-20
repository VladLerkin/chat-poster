package com.chatposter.bridge

import com.chatposter.domain.MessengerPlatform
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class EngineStatus(
    @SerialName("engine_version") val engineVersion: String,
    val platforms: Map<MessengerPlatform, String>,
    @SerialName("whatsapp_qr_png_base64") val whatsAppQrPngBase64: String? = null,
    @SerialName("whatsapp_pairing_code") val whatsAppPairingCode: String? = null,
    @SerialName("whatsapp_user") val whatsAppUser: String? = null,
    @SerialName("telegram_user") val telegramUser: String? = null,
    @SerialName("max_qr_png_base64") val maxQrPngBase64: String? = null,
    @SerialName("max_qr_link") val maxQrLink: String? = null,
    @SerialName("max_user") val maxUser: String? = null,
)

@Serializable
data class RemoteChat(
    val platform: MessengerPlatform,
    @SerialName("chat_id") val chatId: String,
    val name: String,
    @SerialName("phone_e164") val phoneE164: String = "",
    @SerialName("display_handle") val displayHandle: String = "",
    @SerialName("is_group") val isGroup: Boolean = false,
)

@Serializable
data class PhoneCheckResult(
    val phone: String,
    val available: Boolean,
    @SerialName("chat_id") val chatId: String = "",
    val reason: String = "",
)

@Serializable
data class UploadedMedia(
    @SerialName("local_path") val localPath: String,
    val handle: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("is_video") val isVideo: Boolean = false,
)

@Serializable
data class ConnectionTestResult(
    val platform: MessengerPlatform,
    val ok: Boolean,
    @SerialName("latency_ms") val latencyMs: Long = 0,
    val user: String = "",
    val details: String = "",
    val error: String = "",
)

interface MessengerBridge {
    suspend fun getStatus(): Result<EngineStatus>
    suspend fun testConnection(platform: MessengerPlatform): Result<ConnectionTestResult>
    suspend fun startWhatsAppLogin(): Result<String>
    suspend fun pairWhatsAppByPhone(phone: String): Result<String>
    suspend fun startTelegramLogin(apiId: Int, apiHash: String, phone: String): Result<Unit>
    suspend fun submitTelegramCode(code: String, password: String = ""): Result<Unit>
    suspend fun startMaxQrLogin(): Result<String>
    suspend fun startMaxLogin(phone: String): Result<Unit>
    suspend fun submitMaxCode(code: String): Result<Unit>
    suspend fun logout(platform: MessengerPlatform): Result<Unit>
    suspend fun getChats(platform: MessengerPlatform): Result<List<RemoteChat>>
    suspend fun checkPhones(platform: MessengerPlatform, phones: List<String>): Result<List<PhoneCheckResult>>
    suspend fun uploadMedia(platform: MessengerPlatform, filePaths: List<String>): Result<List<UploadedMedia>>
    suspend fun sendPost(
        platform: MessengerPlatform,
        chatId: String,
        formattedText: String,
        media: List<UploadedMedia>,
    ): Result<Unit>

    fun shutdown()
}
