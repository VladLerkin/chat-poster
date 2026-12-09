package com.chatposter.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Loads a downscaled thumbnail for an attached photo or video file.
 * Runs off the main thread when called from Dispatchers.IO.
 */
expect fun loadMediaThumbnail(localPath: String, isVideo: Boolean): ImageBitmap?

/**
 * Loads a higher-resolution preview of a photo for the in-app preview dialog.
 */
expect fun loadFullImage(localPath: String): ImageBitmap?

/**
 * Attempts to open a video in the OS native player (used on Desktop).
 * Returns true if handled externally, false if the app should render [VideoPreviewPlayer].
 */
expect fun openVideoExternally(localPath: String): Boolean

@Composable
expect fun VideoPreviewPlayer(localPath: String, modifier: Modifier = Modifier)
