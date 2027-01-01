package com.chatposter.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.chatposter.domain.HtmlToMarkdown
import com.chatposter.domain.MarkdownConverter

@Composable
actual fun rememberRichClipboardReader(): () -> String? {
    val context = LocalContext.current
    return remember(context) {
        {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val item = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                    ?: return@runCatching null
                val html = item.htmlText
                if (HtmlToMarkdown.hasRichFormatting(html)) {
                    val md = HtmlToMarkdown.convert(html!!)
                    if (md.isNotBlank()) return@runCatching md
                }
                item.coerceToText(context)?.toString()?.let { MarkdownConverter.normalizePastedPlainText(it) }
            }.getOrNull()
        }
    }
}
