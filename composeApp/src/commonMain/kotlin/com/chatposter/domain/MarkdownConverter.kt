package com.chatposter.domain

/**
 * Converts standard Markdown entered in the composer into platform-specific
 * formatting for Telegram, WhatsApp, and MAX.
 */
object MarkdownConverter {

    private val boldRegex = Regex("""\*\*(.+?)\*\*""")
    private val strikeRegex = Regex("""~~(.+?)~~""")
    private val linkRegex = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")

    fun convert(markdown: String, platform: MessengerPlatform): String {
        val normalized = markdown.replace("\r\n", "\n").trim()
        if (normalized.isEmpty()) return ""

        return when (platform) {
            MessengerPlatform.TELEGRAM -> toTelegramHtml(normalized)
            MessengerPlatform.WHATSAPP -> toWhatsApp(normalized)
            MessengerPlatform.MAX -> toMaxMarkdown(normalized)
        }
    }

    /**
     * Telegram HTML parse_mode is safer and cleaner than MarkdownV2 escaping.
     */
    private fun toTelegramHtml(text: String): String {
        var result = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        result = linkRegex.replace(result) { m ->
            """<a href="${m.groupValues[2]}">${m.groupValues[1]}</a>"""
        }
        result = boldRegex.replace(result) { m -> "<b>${m.groupValues[1]}</b>" }
        result = strikeRegex.replace(result) { m -> "<s>${m.groupValues[1]}</s>" }
        // Single *italic* or _italic_
        result = Regex("""(?<!\*)\*(?!\*)(.+?)(?<!\*)\*(?!\*)""").replace(result) { m ->
            "<i>${m.groupValues[1]}</i>"
        }
        result = Regex("""(?<!_)_(?!_)(.+?)(?<!_)_(?!_)""").replace(result) { m ->
            "<i>${m.groupValues[1]}</i>"
        }
        result = Regex("""`([^`]+)`""").replace(result) { m ->
            "<code>${m.groupValues[1]}</code>"
        }
        return result
    }

    /**
     * WhatsApp dialect: *bold*, _italic_, ~strikethrough~, `code`.
     * Hidden links are expanded to "label (url)".
     */
    private fun toWhatsApp(text: String): String {
        var result = text
        result = linkRegex.replace(result) { m ->
            "${m.groupValues[1]} (${m.groupValues[2]})"
        }
        // Temporarily mark bold so single *italic* conversion doesn't collide
        result = boldRegex.replace(result) { m -> "\u0001${m.groupValues[1]}\u0002" }
        result = Regex("""(?<!\*)\*(?!\*)(.+?)(?<!\*)\*(?!\*)""").replace(result) { m ->
            "_${m.groupValues[1]}_"
        }
        result = result.replace("\u0001", "*").replace("\u0002", "*")
        result = strikeRegex.replace(result) { m -> "~${m.groupValues[1]}~" }
        return result
    }

    /**
     * MAX supports standard Markdown (**bold**, *italic*, ~~strike~~, [label](url)).
     */
    private fun toMaxMarkdown(text: String): String = text
}
