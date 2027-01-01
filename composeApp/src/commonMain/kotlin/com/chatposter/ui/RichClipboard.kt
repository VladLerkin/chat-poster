package com.chatposter.ui

import androidx.compose.runtime.Composable

/**
 * Returns a lambda that reads the OS clipboard, converting rich HTML (e.g. copied from
 * Gemini, ChatGPT, or web pages with tables/bold/links) into Markdown when present,
 * or falling back to plain text.
 */
@Composable
expect fun rememberRichClipboardReader(): () -> String?
