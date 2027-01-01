package com.chatposter.bridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Base64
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
private data class AndroidBridgeRequest(
    val id: String,
    val method: String,
    val payload: JsonElement? = null,
)

@Serializable
private data class AndroidBridgeResponse(
    val id: String = "",
    val ok: Boolean = false,
    val data: JsonElement? = null,
    val error: String? = null,
)

@Serializable
private data class AndroidPlatformPayload(val platform: MessengerPlatform)

@Serializable
private data class AndroidTgLoginPayload(
    @SerialName("api_id") val apiId: Int,
    @SerialName("api_hash") val apiHash: String,
    val phone: String,
)

@Serializable
private data class AndroidTgCodePayload(val code: String, val password: String = "")

@Serializable
private data class AndroidMaxLoginPayload(val phone: String)

@Serializable
private data class AndroidMaxCodePayload(val code: String)

@Serializable
private data class AndroidCheckPhonesPayload(val platform: MessengerPlatform, val phones: List<String>)

@Serializable
private data class AndroidMediaMeta(
    @SerialName("thumbnail_jpeg_base64") val thumbnailJpegBase64: String = "",
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
)

@Serializable
private data class AndroidUploadMediaPayload(
    val platform: MessengerPlatform,
    @SerialName("file_paths") val filePaths: List<String>,
    val meta: Map<String, AndroidMediaMeta> = emptyMap(),
)

@Serializable
private data class AndroidSendPostPayload(
    val platform: MessengerPlatform,
    @SerialName("chat_id") val chatId: String,
    @SerialName("formatted_text") val formattedText: String,
    val media: List<UploadedMedia> = emptyList(),
)

@Serializable
private data class AndroidQrResponse(
    @SerialName("qr_png_base64") val qrPngBase64: String = "",
)

@Serializable
private data class AndroidWaPairPayload(val phone: String)

@Serializable
private data class AndroidWaPairResponse(
    @SerialName("pairing_code") val pairingCode: String = "",
)

/**
 * Runs the pure-Go messenger engine packaged as `libmessenger_bridge.so` in Android's
 * nativeLibraryDir (extracted with execute permissions on Android 10-16+) and communicates
 * over stdin/stdout JSON lines — identical to DesktopGoBridge.
 */
class AndroidGoBridge(
    private val context: Context,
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

    private fun ensureStarted(): Result<Unit> {
        if (process?.isAlive == true) return Result.success(Unit)

        val binary = File(context.applicationInfo.nativeLibraryDir, "libmessenger_bridge.so")
        if (!binary.exists()) {
            return Result.failure(
                IllegalStateException("Go-движок libmessenger_bridge.so не найден в ${binary.parent}")
            )
        }

        val sessionsDir = File(context.filesDir, "sessions").apply { mkdirs() }
        return runCatching {
            val pb = ProcessBuilder(
                binary.absolutePath,
                "-data-dir",
                sessionsDir.absolutePath,
            ).redirectErrorStream(false)

            // Pure-Go binary is built with GOOS=linux (CGO_ENABLED=0), which looks only in
            // standard Linux CA paths that do not exist on Android. Export Android's trusted
            // CA store (system + user certs across all API levels) into a PEM bundle for Go's
            // crypto/x509, with Android's system CA directories as a fallback.
            exportAndroidCaBundle()?.let { caBundle ->
                pb.environment()["SSL_CERT_FILE"] = caBundle.absolutePath
            }
            pb.environment()["SSL_CERT_DIR"] =
                "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
            // Android has no /etc/resolv.conf; provide reliable anycast DNS servers so
            // pure-Go DNS resolution never falls back to [::1]:53 across Wi-Fi/LTE switches.
            pb.environment()["CHAT_POSTER_DNS_SERVERS"] = "8.8.8.8:53,1.1.1.1:53,77.88.8.8:53"

            val proc = pb.start()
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

    private fun exportAndroidCaBundle(): File? = runCatching {
        val caFile = File(context.cacheDir, "android_ca_bundle.pem")
        val keyStore = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        val sb = StringBuilder()
        val aliases = keyStore.aliases()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            val cert = keyStore.getCertificate(alias) as? X509Certificate ?: continue
            val encoded = Base64.encodeToString(cert.encoded, Base64.NO_WRAP)
            sb.append("-----BEGIN CERTIFICATE-----\n")
            var i = 0
            while (i < encoded.length) {
                val end = minOf(i + 64, encoded.length)
                sb.append(encoded, i, end).append('\n')
                i = end
            }
            sb.append("-----END CERTIFICATE-----\n")
        }
        if (sb.isNotEmpty()) {
            caFile.writeText(sb.toString(), Charsets.UTF_8)
            caFile
        } else {
            null
        }
    }.getOrNull()

    private suspend inline fun <reified T> call(method: String, payload: JsonElement? = null): Result<T> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureStarted().onFailure { return@withContext Result.failure(it) }

                runCatching {
                    val req = AndroidBridgeRequest(
                        id = nextId.getAndIncrement().toString(),
                        method = method,
                        payload = payload,
                    )
                    val w = requireNotNull(writer)
                    val r = requireNotNull(reader)

                    w.write(json.encodeToString(AndroidBridgeRequest.serializer(), req))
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

    private fun readMatchingResponse(r: BufferedReader, expectedId: String): AndroidBridgeResponse {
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
                json.decodeFromString(AndroidBridgeResponse.serializer(), line)
            }.getOrNull() ?: continue
            if (parsed.id == expectedId || (parsed.id.isEmpty() && !parsed.ok)) {
                return parsed
            }
            // Stale response from an earlier request — discard and keep reading
        }
    }

    override suspend fun getStatus(): Result<EngineStatus> = call("status")

    override suspend fun testConnection(platform: MessengerPlatform): Result<ConnectionTestResult> =
        call("test_connection", json.encodeToJsonElement(AndroidPlatformPayload(platform)))

    override suspend fun startWhatsAppLogin(): Result<String> =
        call<AndroidQrResponse>("wa_start_login").map { it.qrPngBase64 }

    override suspend fun pairWhatsAppByPhone(phone: String): Result<String> =
        call<AndroidWaPairResponse>("wa_pair_phone", json.encodeToJsonElement(AndroidWaPairPayload(phone)))
            .map { it.pairingCode }

    override suspend fun startTelegramLogin(apiId: Int, apiHash: String, phone: String): Result<Unit> =
        call<JsonElement>("tg_start_login", json.encodeToJsonElement(AndroidTgLoginPayload(apiId, apiHash, phone))).map { }

    override suspend fun submitTelegramCode(code: String, password: String): Result<Unit> =
        call<JsonElement>("tg_submit_code", json.encodeToJsonElement(AndroidTgCodePayload(code, password))).map { }

    override suspend fun startMaxQrLogin(): Result<String> =
        call<AndroidQrResponse>("max_start_qr").map { it.qrPngBase64 }

    override suspend fun startMaxLogin(phone: String): Result<Unit> =
        call<JsonElement>("max_start_login", json.encodeToJsonElement(AndroidMaxLoginPayload(phone))).map { }

    override suspend fun submitMaxCode(code: String): Result<Unit> =
        call<JsonElement>("max_submit_code", json.encodeToJsonElement(AndroidMaxCodePayload(code))).map { }

    override suspend fun logout(platform: MessengerPlatform): Result<Unit> =
        call<JsonElement>("logout", json.encodeToJsonElement(AndroidPlatformPayload(platform))).map { }

    override suspend fun getChats(platform: MessengerPlatform): Result<List<RemoteChat>> =
        call("get_chats", json.encodeToJsonElement(AndroidPlatformPayload(platform)))

    override suspend fun checkPhones(platform: MessengerPlatform, phones: List<String>): Result<List<PhoneCheckResult>> =
        call("check_phones", json.encodeToJsonElement(AndroidCheckPhonesPayload(platform, phones)))

    override suspend fun uploadMedia(platform: MessengerPlatform, filePaths: List<String>): Result<List<UploadedMedia>> {
        val meta = if (platform == MessengerPlatform.WHATSAPP) {
            withContext(Dispatchers.IO) {
                buildMap {
                    for (path in filePaths) {
                        extractAndroidMediaMeta(path)?.let { put(path, it) }
                    }
                }
            }
        } else {
            emptyMap()
        }
        return call("upload_media", json.encodeToJsonElement(AndroidUploadMediaPayload(platform, filePaths, meta)))
    }

    private fun extractAndroidMediaMeta(path: String): AndroidMediaMeta? = runCatching {
        val file = File(path)
        if (!file.exists()) return@runCatching null
        val ext = file.extension.lowercase()
        val isVideo = ext in setOf("mp4", "mov", "mkv", "avi", "webm", "m4v", "3gp")
        if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val durationSec = if (durationMs > 0L) max(1, (durationMs / 1000.0).roundToInt()) else 0
                val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val (w, h) = if (rotation == 90 || rotation == 270) rawH to rawW else rawW to rawH
                val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                val thumbB64 = frame?.let { encodeBitmapToJpegBase64(it, maxPx = 320, quality = 70) }.orEmpty()
                AndroidMediaMeta(
                    thumbnailJpegBase64 = thumbB64,
                    width = w,
                    height = h,
                    durationSeconds = durationSec,
                )
            } finally {
                runCatching { retriever.release() }
            }
        } else if (ext in setOf("jpg", "jpeg", "png", "webp", "heic", "heif")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val w = bounds.outWidth.coerceAtLeast(0)
            val h = bounds.outHeight.coerceAtLeast(0)
            if (w <= 0 || h <= 0) return@runCatching null
            var sampleSize = 1
            val maxSide = max(w, h)
            while (maxSide / sampleSize > 640) sampleSize *= 2
            val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sampleSize })
            val thumbB64 = bmp?.let { encodeBitmapToJpegBase64(it, maxPx = 320, quality = 65) }.orEmpty()
            AndroidMediaMeta(thumbnailJpegBase64 = thumbB64, width = w, height = h)
        } else {
            null
        }
    }.getOrNull()

    private fun encodeBitmapToJpegBase64(bmp: Bitmap, maxPx: Int, quality: Int): String {
        val maxSide = max(bmp.width, bmp.height)
        val scaled = if (maxSide > maxPx) {
            val ratio = maxPx.toFloat() / maxSide
            Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * ratio).toInt()), max(1, (bmp.height * ratio).toInt()), true)
        } else {
            bmp
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    override suspend fun sendPost(
        platform: MessengerPlatform,
        chatId: String,
        formattedText: String,
        media: List<UploadedMedia>,
    ): Result<Unit> =
        call<JsonElement>(
            "send_post",
            json.encodeToJsonElement(AndroidSendPostPayload(platform, chatId, formattedText, media)),
        ).map { }

    override fun shutdown() {
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        process?.destroy()
        process = null
    }
}
