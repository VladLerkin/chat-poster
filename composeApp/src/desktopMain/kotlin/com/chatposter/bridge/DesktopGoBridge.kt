package com.chatposter.bridge

import com.chatposter.domain.MessengerPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicInteger

@Serializable
private data class BridgeRequest(
    val id: String,
    val method: String,
    val payload: JsonElement? = null,
)

@Serializable
private data class BridgeResponse(
    val id: String = "",
    val ok: Boolean = false,
    val data: JsonElement? = null,
    val error: String? = null,
)

@Serializable
private data class PlatformPayload(val platform: MessengerPlatform)

@Serializable
private data class TgLoginPayload(
    @SerialName("api_id") val apiId: Int,
    @SerialName("api_hash") val apiHash: String,
    val phone: String,
)

@Serializable
private data class TgCodePayload(val code: String, val password: String = "")

@Serializable
private data class MaxLoginPayload(val phone: String)

@Serializable
private data class MaxCodePayload(val code: String)

@Serializable
private data class CheckPhonesPayload(val platform: MessengerPlatform, val phones: List<String>)

@Serializable
private data class UploadMediaPayload(
    val platform: MessengerPlatform,
    @SerialName("file_paths") val filePaths: List<String>,
)

@Serializable
private data class SendPostPayload(
    val platform: MessengerPlatform,
    @SerialName("chat_id") val chatId: String,
    @SerialName("formatted_text") val formattedText: String,
    val media: List<UploadedMedia> = emptyList(),
)

@Serializable
private data class QrResponse(
    @SerialName("qr_png_base64") val qrPngBase64: String = "",
)

@Serializable
private data class WaPairPayload(val phone: String)

@Serializable
private data class WaPairResponse(
    @SerialName("pairing_code") val pairingCode: String = "",
)

/**
 * Launches the bundled Go `desktop-bridge` binary as a child process
 * and communicates over stdin/stdout JSON lines.
 */
class DesktopGoBridge(
    private val sessionsDir: File = File(System.getProperty("user.home"), ".chat-poster/sessions"),
) : MessengerBridge {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val nextId = AtomicInteger(1)

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    private fun findBridgeBinary(): File? {
        val isWin = System.getProperty("os.name").lowercase().contains("win")
        val binName = if (isWin) "desktop-bridge.exe" else "desktop-bridge"
        val candidates = buildList {
            System.getProperty("compose.application.resources.dir")?.let { dir ->
                add(File(dir, binName))
            }
            add(File("composeApp/build/go-bridge/$binName"))
            add(File("build/go-bridge/$binName"))
            add(File("messenger-core/bin/$binName"))
        }
        return candidates.firstOrNull { it.exists() && it.canExecute() }
    }

    private fun ensureStarted(): Result<Unit> {
        if (process?.isAlive == true) return Result.success(Unit)

        val binary = findBridgeBinary()
            ?: return Result.failure(
                IllegalStateException(
                    "Go-движок desktop-bridge не найден. Запустите ./gradlew :composeApp:buildGoDesktopBridge"
                )
            )

        sessionsDir.mkdirs()
        return runCatching {
            val proc = ProcessBuilder(
                binary.absolutePath,
                "-data-dir",
                sessionsDir.absolutePath,
            )
                .redirectErrorStream(false)
                .start()

            // Drain stderr on a daemon thread so Go logs never fill the OS pipe buffer and deadlock.
            Thread({
                runCatching {
                    proc.errorStream.bufferedReader(Charsets.UTF_8).use { errReader ->
                        while (errReader.readLine() != null) {
                            // discard stderr
                        }
                    }
                }
            }, "go-bridge-stderr").apply {
                isDaemon = true
                start()
            }

            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
        }
    }

    private fun resetProcess() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { process?.destroy() }
        writer = null
        reader = null
        process = null
    }

    private suspend inline fun <reified T> call(method: String, payload: JsonElement? = null): Result<T> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureStarted().onFailure { return@withContext Result.failure(it) }

                runCatching {
                    val req = BridgeRequest(
                        id = nextId.getAndIncrement().toString(),
                        method = method,
                        payload = payload,
                    )
                    val w = requireNotNull(writer)
                    val r = requireNotNull(reader)

                    w.write(json.encodeToString(BridgeRequest.serializer(), req))
                    w.newLine()
                    w.flush()

                    val resp = readMatchingResponse(r, req.id)
                    if (!resp.ok || resp.data == null) {
                        error(resp.error ?: "Неизвестная ошибка Go-движка")
                    }
                    json.decodeFromJsonElement<T>(resp.data)
                }
            }
        }

    private fun readMatchingResponse(r: BufferedReader, expectedId: String): BridgeResponse {
        while (true) {
            val line = try {
                r.readLine()
            } catch (e: Exception) {
                resetProcess()
                throw e
            } ?: run {
                resetProcess()
                error("Go-движок закрыл соединение")
            }
            if (line.isBlank()) continue
            val parsed = runCatching {
                json.decodeFromString(BridgeResponse.serializer(), line)
            }.getOrNull() ?: continue
            if (parsed.id == expectedId || (parsed.id.isEmpty() && !parsed.ok)) {
                return parsed
            }
            // Stale response from an earlier request — discard and keep reading
        }
    }

    override suspend fun getStatus(): Result<EngineStatus> = call("status")

    override suspend fun testConnection(platform: MessengerPlatform): Result<ConnectionTestResult> =
        call("test_connection", json.encodeToJsonElement(PlatformPayload(platform)))

    override suspend fun startWhatsAppLogin(): Result<String> =
        call<QrResponse>("wa_start_login").map { it.qrPngBase64 }

    override suspend fun pairWhatsAppByPhone(phone: String): Result<String> =
        call<WaPairResponse>("wa_pair_phone", json.encodeToJsonElement(WaPairPayload(phone)))
            .map { it.pairingCode }

    override suspend fun startTelegramLogin(apiId: Int, apiHash: String, phone: String): Result<Unit> =
        call<JsonElement>("tg_start_login", json.encodeToJsonElement(TgLoginPayload(apiId, apiHash, phone))).map { }

    override suspend fun submitTelegramCode(code: String, password: String): Result<Unit> =
        call<JsonElement>("tg_submit_code", json.encodeToJsonElement(TgCodePayload(code, password))).map { }

    override suspend fun startMaxQrLogin(): Result<String> =
        call<QrResponse>("max_start_qr").map { it.qrPngBase64 }

    override suspend fun startMaxLogin(phone: String): Result<Unit> =
        call<JsonElement>("max_start_login", json.encodeToJsonElement(MaxLoginPayload(phone))).map { }

    override suspend fun submitMaxCode(code: String): Result<Unit> =
        call<JsonElement>("max_submit_code", json.encodeToJsonElement(MaxCodePayload(code))).map { }

    override suspend fun logout(platform: MessengerPlatform): Result<Unit> =
        call<JsonElement>("logout", json.encodeToJsonElement(PlatformPayload(platform))).map { }

    override suspend fun getChats(platform: MessengerPlatform): Result<List<RemoteChat>> =
        call("get_chats", json.encodeToJsonElement(PlatformPayload(platform)))

    override suspend fun checkPhones(platform: MessengerPlatform, phones: List<String>): Result<List<PhoneCheckResult>> =
        call("check_phones", json.encodeToJsonElement(CheckPhonesPayload(platform, phones)))

    override suspend fun uploadMedia(platform: MessengerPlatform, filePaths: List<String>): Result<List<UploadedMedia>> =
        call("upload_media", json.encodeToJsonElement(UploadMediaPayload(platform, filePaths)))

    override suspend fun sendPost(
        platform: MessengerPlatform,
        chatId: String,
        formattedText: String,
        media: List<UploadedMedia>,
    ): Result<Unit> =
        call<JsonElement>(
            "send_post",
            json.encodeToJsonElement(SendPostPayload(platform, chatId, formattedText, media)),
        ).map { }

    override fun shutdown() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        process?.destroy()
        process = null
    }
}
