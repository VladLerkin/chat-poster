package com.chatposter.ui

import androidx.compose.ui.graphics.ImageBitmap

expect fun decodeBase64Png(base64: String): ImageBitmap?
