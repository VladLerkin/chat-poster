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
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.roundToInt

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
private data class DesktopMediaMeta(
    @SerialName("thumbnail_jpeg_base64") val thumbnailJpegBase64: String = "",
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
)

@Serializable
private data class UploadMediaPayload(
    val platform: MessengerPlatform,
    @SerialName("file_paths") val filePaths: List<String>,
    val meta: Map<String, DesktopMediaMeta> = emptyMap(),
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

    override suspend fun uploadMedia(platform: MessengerPlatform, filePaths: List<String>): Result<List<UploadedMedia>> {
        val meta = if (platform == MessengerPlatform.WHATSAPP) {
            withContext(Dispatchers.IO) {
                buildMap {
                    for (path in filePaths) {
                        extractDesktopMediaMeta(path)?.let { put(path, it) }
                    }
                }
            }
        } else {
            emptyMap()
        }
        return call("upload_media", json.encodeToJsonElement(UploadMediaPayload(platform, filePaths, meta)))
    }

    private fun extractDesktopMediaMeta(path: String): DesktopMediaMeta? = runCatching {
        val file = File(path)
        if (!file.exists()) return@runCatching null
        val ext = file.extension.lowercase()
        val isVideo = ext in setOf("mp4", "mov", "mkv", "avi", "webm", "m4v", "3gp")
        if (isVideo) {
            val thumbBytes = extractDesktopVideoThumbJpeg(file)
            val (w, h, dur) = probeDesktopVideoInfo(file)
            if (thumbBytes == null && w == 0 && h == 0 && dur == 0) return@runCatching null
            DesktopMediaMeta(
                thumbnailJpegBase64 = thumbBytes?.let { Base64.getEncoder().encodeToString(it) }.orEmpty(),
                width = w,
                height = h,
                durationSeconds = dur,
            )
        } else if (ext in setOf("jpg", "jpeg", "png", "webp")) {
            val img = ImageIO.read(file) ?: return@runCatching null
            val thumbBytes = encodeBufferedImageToJpeg(img, maxPx = 320)
            DesktopMediaMeta(
                thumbnailJpegBase64 = thumbBytes?.let { Base64.getEncoder().encodeToString(it) }.orEmpty(),
                width = img.width,
                height = img.height,
            )
        } else {
            null
        }
    }.getOrNull()

    private fun extractDesktopVideoThumbJpeg(videoFile: File): ByteArray? {
        // 1. Try ffmpeg (cross-platform)
        val tmpJpg = Files.createTempFile("chatposter-wa-thumb-", ".jpg").toFile()
        try {
            val proc = ProcessBuilder(
                "ffmpeg", "-y", "-ss", "00:00:00.5", "-i", videoFile.absolutePath,
                "-frames:v", "1", "-vf", "scale=320:-2", "-q:v", "6", tmpJpg.absolutePath,
            ).redirectErrorStream(true).start()
            if (proc.waitFor(8, TimeUnit.SECONDS) && tmpJpg.exists() && tmpJpg.length() > 0L) {
                return tmpJpg.readBytes()
            }
            proc.destroyForcibly()
        } catch (_: Throwable) {
            // ffmpeg not installed — fall through to macOS QuickLook
        } finally {
            tmpJpg.delete()
        }

        // 2. Fallback on macOS: built-in QuickLook (`qlmanage`) -> convert PNG to JPEG
        if (System.getProperty("os.name").lowercase().contains("mac")) {
            val tmpDir = Files.createTempDirectory("chatposter-wa-ql").toFile()
            try {
                val proc = ProcessBuilder(
                    "qlmanage", "-t", "-s", "320", "-o", tmpDir.absolutePath, videoFile.absolutePath,
                ).redirectErrorStream(true).start()
                if (proc.waitFor(8, TimeUnit.SECONDS)) {
                    val png = tmpDir.listFiles()?.firstOrNull { it.name.endsWith(".png") }
                    if (png != null) {
                        val img = ImageIO.read(png)
                        if (img != null) return encodeBufferedImageToJpeg(img, maxPx = 320)
                    }
                } else {
                    proc.destroyForcibly()
                }
            } catch (_: Throwable) {
                // ignore
            } finally {
                tmpDir.deleteRecursively()
            }
        }
        return null
    }

    private fun probeDesktopVideoInfo(videoFile: File): Triple<Int, Int, Int> {
        // 1. Try ffprobe
        try {
            val proc = ProcessBuilder(
                "ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=width,height:format=duration",
                "-of", "default=noprint_wrappers=1:nokey=0", videoFile.absolutePath,
            ).redirectErrorStream(true).start()
            if (proc.waitFor(5, TimeUnit.SECONDS)) {
                val out = proc.inputStream.bufferedReader().readText()
                var w = 0
                var h = 0
                var dur = 0
                for (line in out.lineSequence()) {
                    when {
                        line.startsWith("width=") -> w = line.substringAfter('=').trim().toIntOrNull() ?: w
                        line.startsWith("height=") -> h = line.substringAfter('=').trim().toIntOrNull() ?: h
                        line.startsWith("duration=") -> {
                            val d = line.substringAfter('=').trim().toDoubleOrNull()
                            if (d != null && d > 0) dur = max(1, d.roundToInt())
                        }
                    }
                }
                if (w > 0 || h > 0 || dur > 0) return Triple(w, h, dur)
            } else {
                proc.destroyForcibly()
            }
        } catch (_: Throwable) {
            // ffprobe not installed
        }

        // 2. Fallback on macOS: mdls
        if (System.getProperty("os.name").lowercase().contains("mac")) {
            try {
                val proc = ProcessBuilder(
                    "mdls", "-name", "kMDItemPixelWidth", "-name", "kMDItemPixelHeight",
                    "-name", "kMDItemDurationSeconds", videoFile.absolutePath,
                ).redirectErrorStream(true).start()
                if (proc.waitFor(5, TimeUnit.SECONDS)) {
                    val out = proc.inputStream.bufferedReader().readText()
                    var w = 0
                    var h = 0
                    var dur = 0
                    for (line in out.lineSequence()) {
                        when {
                            line.contains("kMDItemPixelWidth") -> w = line.substringAfter('=').trim().toIntOrNull() ?: w
                            line.contains("kMDItemPixelHeight") -> h = line.substringAfter('=').trim().toIntOrNull() ?: h
                            line.contains("kMDItemDurationSeconds") -> {
                                val d = line.substringAfter('=').trim().toDoubleOrNull()
                                if (d != null && d > 0) dur = max(1, d.roundToInt())
                            }
                        }
                    }
                    return Triple(w, h, dur)
                } else {
                    proc.destroyForcibly()
                }
            } catch (_: Throwable) {
                // ignore
            }
        }
        return Triple(0, 0, 0)
    }

    private fun encodeBufferedImageToJpeg(src: BufferedImage, maxPx: Int): ByteArray? = runCatching {
        val maxSide = max(src.width, src.height)
        val (w, h) = if (maxSide > maxPx) {
            val ratio = maxPx.toDouble() / maxSide
            max(1, (src.width * ratio).toInt()) to max(1, (src.height * ratio).toInt())
        } else {
            src.width to src.height
        }
        val rgb = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = rgb.createGraphics()
        try {
            val scaled = if (w != src.width || h != src.height) {
                src.getScaledInstance(w, h, Image.SCALE_SMOOTH)
            } else {
                src
            }
            g.drawImage(scaled, 0, 0, null)
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(rgb, "jpg", out)
        out.toByteArray()
    }.getOrNull()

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
