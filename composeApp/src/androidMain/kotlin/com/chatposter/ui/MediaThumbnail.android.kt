package com.chatposter.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.math.max

private const val MAX_THUMB_PX = 256
private const val MAX_FULL_PX = 1280

actual fun loadMediaThumbnail(localPath: String, isVideo: Boolean): ImageBitmap? = runCatching {
    if (isVideo) {
        loadVideoFrame(localPath)
    } else {
        loadDownscaledImage(localPath, MAX_THUMB_PX)
    }
}.getOrNull()

actual fun loadFullImage(localPath: String): ImageBitmap? = runCatching {
    loadDownscaledImage(localPath, MAX_FULL_PX)
}.getOrNull()

actual fun openVideoExternally(localPath: String): Boolean = false

@Composable
actual fun VideoPreviewPlayer(localPath: String, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            VideoView(ctx).apply {
                val controller = MediaController(ctx)
                controller.setAnchorView(this)
                setMediaController(controller)
                setVideoURI(Uri.fromFile(File(localPath)))
                setOnPreparedListener { mp ->
                    mp.isLooping = true
                    start()
                }
            }
        },
        onRelease = { view ->
            runCatching { view.stopPlayback() }
        },
    )
}

private fun loadDownscaledImage(path: String, maxPx: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    val maxSide = max(bounds.outWidth, bounds.outHeight)
    while (maxSide / sampleSize > maxPx * 2) {
        sampleSize *= 2
    }

    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
    return scaleIfNeeded(bmp, maxPx).asImageBitmap()
}

private fun loadVideoFrame(path: String): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.frameAtTime
            ?: return null
        scaleIfNeeded(frame, MAX_THUMB_PX).asImageBitmap()
    } finally {
        runCatching { retriever.release() }
    }
}

private fun scaleIfNeeded(bmp: Bitmap, maxPx: Int): Bitmap {
    val maxSide = max(bmp.width, bmp.height)
    if (maxSide <= maxPx) return bmp
    val ratio = maxPx.toFloat() / maxSide
    val w = max(1, (bmp.width * ratio).toInt())
    val h = max(1, (bmp.height * ratio).toInt())
    return Bitmap.createScaledBitmap(bmp, w, h, true)
}
