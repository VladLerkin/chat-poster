package com.chatposter.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.chatposter.domain.HtmlToMarkdown
import com.chatposter.domain.MarkdownConverter
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.io.InputStream
import java.io.Reader

@Composable
actual fun rememberRichClipboardReader(): () -> String? = remember {
    { readDesktopClipboardAsMarkdown() }
}

fun readDesktopClipboardAsMarkdown(): String? = runCatching {
    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
    val contents = clipboard.getContents(null) ?: return@runCatching null

    val html = extractHtmlFromTransferable(contents)
    if (HtmlToMarkdown.hasRichFormatting(html)) {
        val md = HtmlToMarkdown.convert(html!!)
        if (md.isNotBlank()) return@runCatching md
    }

    if (contents.isDataFlavorSupported(DataFlavor.stringFlavor)) {
        val plain = contents.getTransferData(DataFlavor.stringFlavor) as? String ?: return@runCatching null
        return@runCatching MarkdownConverter.normalizePastedPlainText(plain)
    }
    null
}.getOrNull()

private fun extractHtmlFromTransferable(contents: java.awt.datatransfer.Transferable): String? {
    val flavors = contents.transferDataFlavors ?: return null
    val htmlFlavors = flavors.filter { it.isMimeTypeEqual("text/html") }
    // Prefer String, then Reader, then InputStream
    htmlFlavors.firstOrNull { it.representationClass == String::class.java }?.let { flavor ->
        runCatching { contents.getTransferData(flavor) as? String }.getOrNull()?.let { return it }
    }
    htmlFlavors.firstOrNull { Reader::class.java.isAssignableFrom(it.representationClass) }?.let { flavor ->
        runCatching { (contents.getTransferData(flavor) as? Reader)?.use { it.readText() } }.getOrNull()?.let { return it }
    }
    htmlFlavors.firstOrNull { InputStream::class.java.isAssignableFrom(it.representationClass) }?.let { flavor ->
        runCatching {
            (contents.getTransferData(flavor) as? InputStream)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()?.let { return it }
    }
    return null
}
