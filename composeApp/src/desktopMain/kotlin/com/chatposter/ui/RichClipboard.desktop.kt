package com.chatposter.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.chatposter.domain.HtmlToMarkdown
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor

private val htmlStringFlavor = DataFlavor("text/html;class=java.lang.String")

@Composable
actual fun rememberRichClipboardReader(): () -> String? = remember {
    { readDesktopClipboardAsMarkdown() }
}

fun readDesktopClipboardAsMarkdown(): String? = runCatching {
    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
    val contents = clipboard.getContents(null) ?: return@runCatching null

    if (contents.isDataFlavorSupported(htmlStringFlavor)) {
        val html = contents.getTransferData(htmlStringFlavor) as? String
        if (HtmlToMarkdown.hasRichFormatting(html)) {
            val md = HtmlToMarkdown.convert(html!!)
            if (md.isNotBlank()) return@runCatching md
        }
    }

    if (contents.isDataFlavorSupported(DataFlavor.stringFlavor)) {
        return@runCatching contents.getTransferData(DataFlavor.stringFlavor) as? String
    }
    null
}.getOrNull()
