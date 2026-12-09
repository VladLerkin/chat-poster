package com.chatposter.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import java.util.Base64

actual fun decodeBase64Png(base64: String): ImageBitmap? = runCatching {
    val bytes = Base64.getDecoder().decode(base64)
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()
