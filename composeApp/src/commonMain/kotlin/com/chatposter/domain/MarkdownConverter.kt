package com.chatposter.domain

/**
 * Converts standard Markdown entered in the composer (including tables, fenced code blocks,
 * headings, bold, italic, strikethrough, inline code, and links) into platform-specific
 * formatting for Telegram, WhatsApp, and MAX.
 */
object MarkdownConverter {

    private val fencedCodeRegex = Regex("""```([a-zA-Z0-9_+-]*)\n([\s\S]*?)```""")
    private val inlineCodeRegex = Regex("""`([^`\n]+)`""")
    private val boldRegex = Regex("""\*\*(.+?)\*\*""")
    private val strikeRegex = Regex("""~~(.+?)~~""")
    private val linkRegex = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")
    private val headingRegex = Regex("""^#{1,6}\s+(.+)$""", RegexOption.MULTILINE)
    private val bulletStarRegex = Regex("""^\*\s+""", RegexOption.MULTILINE)
    private val tableSepRegex = Regex("""^\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)+\|?$""")

    /**
     * Mobile messengers (Telegram, WhatsApp, MAX) hard-wrap <pre>/``` blocks at ~36–40 chars
     * without horizontal scrolling. Tables wider than this threshold are rendered as structured
     * per-row cards so they remain 100% readable on both mobile and desktop.
     */
    private const val MAX_MONO_TABLE_WIDTH = 36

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
     * Markdown tables and fenced code blocks are rendered as aligned <pre> blocks.
     */
    private fun toTelegramHtml(text: String): String {
        val placeholders = mutableListOf<String>()
        fun stash(renderedHtml: String): String {
            val idx = placeholders.size
            placeholders.add(renderedHtml)
            return "\u0000TG${idx}\u0000"
        }

        // 1. Stash fenced code blocks first
        var result = fencedCodeRegex.replace(text) { m ->
            val code = escapeHtml(m.groupValues[2].trimEnd('\n'))
            stash("<pre>$code</pre>")
        }

        // 2. Convert Markdown pipe tables and TSV (tab-separated) tables (narrow -> <pre>, wide -> cards)
        result = replaceMarkdownTables(result) { rows ->
            stash(renderTable(rows, MessengerPlatform.TELEGRAM))
        }
        result = replaceTsvTables(result) { rows ->
            stash(renderTable(rows, MessengerPlatform.TELEGRAM))
        }

        // 3. Stash inline code
        result = inlineCodeRegex.replace(result) { m ->
            stash("<code>${escapeHtml(m.groupValues[1])}</code>")
        }

        // 4. Stash links before escaping/italic (so underscores in URLs are never mangled)
        result = linkRegex.replace(result) { m ->
            val label = escapeHtml(m.groupValues[1])
            val url = escapeHtml(m.groupValues[2])
            stash("""<a href="$url">$label</a>""")
        }

        // 5. Escape remaining HTML characters
        result = escapeHtml(result)

        // 6. Headings -> bold; leading "* " bullets -> "• "
        result = headingRegex.replace(result) { m -> "<b>${m.groupValues[1].trim()}</b>" }
        result = bulletStarRegex.replace(result, "• ")

        // 7. Inline formatting
        result = boldRegex.replace(result) { m -> "<b>${m.groupValues[1]}</b>" }
        result = strikeRegex.replace(result) { m -> "<s>${m.groupValues[1]}</s>" }
        result = Regex("""(?<!\*)\*(?!\*)(.+?)(?<!\*)\*(?!\*)""").replace(result) { m ->
            "<i>${m.groupValues[1]}</i>"
        }
        result = Regex("""(?<!\w)_(?!_)(.+?)(?<!_)_(?!\w)""").replace(result) { m ->
            "<i>${m.groupValues[1]}</i>"
        }

        return restorePlaceholders(result, placeholders, "TG")
    }

    /**
     * WhatsApp dialect: *bold*, _italic_, ~strikethrough~, `code`, ```monospace```.
     * Markdown tables are rendered as aligned monospace ``` blocks.
     * Hidden links are expanded to "label (url)".
     */
    private fun toWhatsApp(text: String): String {
        val placeholders = mutableListOf<String>()
        fun stash(value: String): String {
            val idx = placeholders.size
            placeholders.add(value)
            return "\u0000WA${idx}\u0000"
        }

        // 1. Preserve fenced code blocks
        var result = fencedCodeRegex.replace(text) { m ->
            val code = m.groupValues[2].trimEnd('\n')
            stash("```\n$code\n```")
        }

        // 2. Convert Markdown pipe tables and TSV tables (narrow -> ```, wide -> cards)
        result = replaceMarkdownTables(result) { rows ->
            stash(renderTable(rows, MessengerPlatform.WHATSAPP))
        }
        result = replaceTsvTables(result) { rows ->
            stash(renderTable(rows, MessengerPlatform.WHATSAPP))
        }

        // 3. Preserve inline code
        result = inlineCodeRegex.replace(result) { m ->
            stash("`${m.groupValues[1]}`")
        }

        // 4. Expand links and stash so underscores in URLs aren't touched
        result = linkRegex.replace(result) { m ->
            stash("${m.groupValues[1]} (${m.groupValues[2]})")
        }

        // 5. Headings -> *Heading*; leading "* " bullets -> "• "
        result = headingRegex.replace(result) { m -> "\u0001${m.groupValues[1].trim()}\u0002" }
        result = bulletStarRegex.replace(result, "• ")

        // 6. Temporarily mark bold so single *italic* conversion doesn't collide
        result = boldRegex.replace(result) { m -> "\u0001${m.groupValues[1]}\u0002" }
        result = Regex("""(?<!\*)\*(?!\*)(.+?)(?<!\*)\*(?!\*)""").replace(result) { m ->
            "_${m.groupValues[1]}_"
        }
        result = result.replace("\u0001", "*").replace("\u0002", "*")
        result = strikeRegex.replace(result) { m -> "~${m.groupValues[1]}~" }

        return restorePlaceholders(result, placeholders, "WA")
    }

    /**
     * MAX supports standard Markdown (**bold**, *italic*, ~~strike~~, [label](url), ```code```).
     * Markdown pipe tables are rendered as aligned monospace ``` blocks, and # headings as **bold**.
     */
    private fun toMaxMarkdown(text: String): String {
        val placeholders = mutableListOf<String>()
        fun stash(value: String): String {
            val idx = placeholders.size
            placeholders.add(value)
            return "\u0000MX${idx}\u0000"
        }

        var result = fencedCodeRegex.replace(text) { m ->
            val code = m.groupValues[2].trimEnd('\n')
            stash("```\n$code\n```")
        }

        result = replaceMarkdownTables(result) { rows ->
            stash(renderTable(rows, MessengerPlatform.MAX))
        }
        result = replaceTsvTables(result) { rows ->
            stash(renderTable(rows, MessengerPlatform.MAX))
        }

        result = headingRegex.replace(result) { m -> "**${m.groupValues[1].trim()}**" }
        result = bulletStarRegex.replace(result, "• ")

        return restorePlaceholders(result, placeholders, "MX")
    }

    /**
     * Detects Markdown pipe tables (header row + separator row `| --- | --- |` + body rows)
     * and replaces each table using [renderRows].
     */
    private fun replaceMarkdownTables(text: String, renderRows: (List<List<String>>) -> String): String {
        val lines = text.split("\n")
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            if (i + 1 < lines.size &&
                lines[i].contains('|') &&
                tableSepRegex.matches(lines[i + 1].trim())
            ) {
                val header = parsePipeRow(lines[i])
                val rows = mutableListOf(header)
                i += 2
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                    rows.add(parsePipeRow(lines[i]))
                    i++
                }
                out.add(renderRows(rows))
            } else {
                out.add(lines[i])
                i++
            }
        }
        return out.joinToString("\n")
    }

    /**
     * Detects tab-separated tables (2+ consecutive lines containing '\t', e.g. plain-text
     * copies of tables from ChatGPT, Gemini, or spreadsheets) and formats them via [renderRows].
     */
    private fun replaceTsvTables(text: String, renderRows: (List<List<String>>) -> String): String {
        val lines = text.split("\n")
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].contains('\t')) {
                val start = i
                while (i < lines.size && lines[i].contains('\t')) {
                    i++
                }
                if (i - start >= 2) {
                    val rows = (start until i).map { idx ->
                        lines[idx].split('\t').map { stripCellMarkdown(it.trim()) }
                    }
                    out.add(renderRows(rows))
                } else {
                    out.add(lines[start])
                }
            } else {
                out.add(lines[i])
                i++
            }
        }
        return out.joinToString("\n")
    }

    private fun renderTable(rows: List<List<String>>, platform: MessengerPlatform): String {
        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }
        val normalized = rows.map { r ->
            if (r.size < colCount) r + List(colCount - r.size) { "" } else r
        }
        val widths = IntArray(colCount) { col ->
            normalized.maxOf { it[col].length }.coerceAtLeast(1)
        }
        val totalWidth = widths.sum() + (colCount - 1) * 3

        if (totalWidth <= MAX_MONO_TABLE_WIDTH || normalized.size <= 1) {
            val aligned = formatAlignedTable(normalized, widths)
            return when (platform) {
                MessengerPlatform.TELEGRAM -> "<pre>${escapeHtml(aligned)}</pre>"
                MessengerPlatform.WHATSAPP, MessengerPlatform.MAX -> "```\n$aligned\n```"
            }
        }

        // Wide table -> readable per-row cards that never break on mobile or desktop
        val header = normalized[0]
        fun fmtBold(s: String): String = when (platform) {
            MessengerPlatform.TELEGRAM -> "<b>${escapeHtml(s)}</b>"
            MessengerPlatform.WHATSAPP -> "*$s*"
            MessengerPlatform.MAX -> "**$s**"
        }
        fun fmtPlain(s: String): String = when (platform) {
            MessengerPlatform.TELEGRAM -> escapeHtml(s)
            MessengerPlatform.WHATSAPP, MessengerPlatform.MAX -> s
        }

        val cards = mutableListOf<String>()
        for (r in 1 until normalized.size) {
            val row = normalized[r]
            val cardLines = mutableListOf<String>()
            val title = row.getOrElse(0) { "" }.trim()
            if (title.isNotEmpty()) {
                cardLines.add(fmtBold(title))
            }
            for (c in 1 until colCount) {
                val value = row[c].trim()
                if (value.isEmpty()) continue
                val colLabel = header.getOrElse(c) { "" }.trim()
                if (colLabel.isNotEmpty()) {
                    cardLines.add("• ${fmtPlain(colLabel)}: ${fmtPlain(value)}")
                } else {
                    cardLines.add("• ${fmtPlain(value)}")
                }
            }
            if (cardLines.isNotEmpty()) {
                cards.add(cardLines.joinToString("\n"))
            }
        }
        return cards.joinToString("\n\n")
    }

    /**
     * Converts any tab-separated table blocks in plain clipboard text into Markdown pipe tables
     * so they are immediately readable and editable as tables in the composer.
     */
    fun normalizePastedPlainText(plain: String): String {
        val lines = plain.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].contains('\t')) {
                val start = i
                while (i < lines.size && lines[i].contains('\t')) {
                    i++
                }
                if (i - start >= 2) {
                    val rows = (start until i).map { idx ->
                        lines[idx].split('\t').map { it.trim().replace("|", "\\|") }
                    }
                    val colCount = rows.maxOf { it.size }
                    val norm = rows.map { r -> if (r.size < colCount) r + List(colCount - r.size) { "" } else r }
                    out.add("| " + norm[0].joinToString(" | ") + " |")
                    out.add("| " + List(colCount) { "---" }.joinToString(" | ") + " |")
                    for (r in 1 until norm.size) {
                        out.add("| " + norm[r].joinToString(" | ") + " |")
                    }
                } else {
                    out.add(lines[start])
                }
            } else {
                out.add(lines[i])
                i++
            }
        }
        return out.joinToString("\n")
    }

    private fun parsePipeRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) {
            trimmed = trimmed.substring(0, trimmed.length - 1)
        }
        // Split on unescaped '|'
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var idx = 0
        while (idx < trimmed.length) {
            if (trimmed[idx] == '\\' && idx + 1 < trimmed.length && trimmed[idx + 1] == '|') {
                cur.append('|')
                idx += 2
            } else if (trimmed[idx] == '|') {
                cells.add(stripCellMarkdown(cur.toString().trim()))
                cur.clear()
                idx++
            } else {
                cur.append(trimmed[idx])
                idx++
            }
        }
        cells.add(stripCellMarkdown(cur.toString().trim()))
        return cells
    }

    private fun stripCellMarkdown(cell: String): String =
        cell
            .let { linkRegex.replace(it) { m -> m.groupValues[1] } }
            .let { boldRegex.replace(it) { m -> m.groupValues[1] } }
            .let { strikeRegex.replace(it) { m -> m.groupValues[1] } }
            .let { inlineCodeRegex.replace(it) { m -> m.groupValues[1] } }
            .replace(Regex("""(?<!\*)\*(?!\*)(.+?)(?<!\*)\*(?!\*)"""), "$1")
            .trim()

    private fun formatAlignedTable(normalized: List<List<String>>, widths: IntArray): String {
        val colCount = widths.size

        val sb = StringBuilder()
        fun appendRow(row: List<String>) {
            for (c in 0 until colCount) {
                if (c > 0) sb.append(" │ ")
                val cell = row[c]
                sb.append(cell)
                if (c < colCount - 1) {
                    repeat(widths[c] - cell.length) { sb.append(' ') }
                }
            }
        }

        appendRow(normalized[0])
        if (normalized.size > 1) {
            sb.append('\n')
            for (c in 0 until colCount) {
                if (c > 0) sb.append("─┼─")
                repeat(widths[c]) { sb.append('─') }
            }
            for (r in 1 until normalized.size) {
                sb.append('\n')
                appendRow(normalized[r])
            }
        }
        return sb.toString()
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun restorePlaceholders(text: String, placeholders: List<String>, prefix: String): String {
        var out = text
        for (i in placeholders.indices) {
            out = out.replace("\u0000${prefix}${i}\u0000", placeholders[i])
        }
        return out
    }
}
