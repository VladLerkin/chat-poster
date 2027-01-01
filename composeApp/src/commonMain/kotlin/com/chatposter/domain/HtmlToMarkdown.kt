package com.chatposter.domain

/**
 * Lightweight, dependency-free HTML-to-Markdown converter for rich clipboard paste
 * (e.g. answers copied from Gemini, ChatGPT, Google Docs, or web pages).
 */
object HtmlToMarkdown {

    private val stripBlockRegex = Regex(
        """<(head|style|script|noscript|svg|title)\b[^>]*>[\s\S]*?</\1>""",
        RegexOption.IGNORE_CASE,
    )
    private val commentRegex = Regex("""<!--[\s\S]*?-->""")
    private val preCodeRegex = Regex(
        """<pre\b[^>]*>\s*(?:<code\b[^>]*>)?([\s\S]*?)(?:</code>)?\s*</pre>""",
        RegexOption.IGNORE_CASE,
    )
    private val tableRegex = Regex("""<table\b[^>]*>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val trRegex = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val cellRegex = Regex("""<(t[hd])\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val listRegex = Regex("""<(ul|ol)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val liRegex = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
    private val headingRegex = Regex("""<h([1-6])\b[^>]*>([\s\S]*?)</h\1>""", RegexOption.IGNORE_CASE)
    private val linkRegex = Regex(
        """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE,
    )
    private val inlineCodeRegex = Regex("""<code\b[^>]*>([\s\S]*?)</code>""", RegexOption.IGNORE_CASE)
    private val boldRegex = Regex("""<(strong|b)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val italicRegex = Regex("""<(em|i)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val strikeRegex = Regex("""<(del|s|strike)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val boldSpanRegex = Regex(
        """<span\b[^>]*style\s*=\s*["'][^"']*font-weight\s*:\s*(?:bold|[6-9]00)[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE,
    )
    private val brRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val blockCloseRegex = Regex("""</(?:p|div|section|article|blockquote|header|footer|tr)>""", RegexOption.IGNORE_CASE)
    private val anyTagRegex = Regex("""<[^>]+>""")
    private val numericEntityRegex = Regex("""&#(x?[0-9a-fA-F]+);""")

    private val richTagCheckRegex = Regex(
        """<(?:table|strong|b|em|i|del|s|strike|code|pre|h[1-6]|ul|ol|li|a\s)""",
        RegexOption.IGNORE_CASE,
    )

    fun hasRichFormatting(html: String?): Boolean =
        !html.isNullOrBlank() && richTagCheckRegex.containsMatchIn(html)

    fun convert(html: String): String {
        var text = html.replace("\r\n", "\n").replace("\r", "\n")
        text = stripBlockRegex.replace(text, "")
        text = commentRegex.replace(text, "")

        val placeholders = mutableListOf<String>()
        fun stash(value: String): String {
            val idx = placeholders.size
            placeholders.add(value)
            return "\u0000PH${idx}\u0000"
        }

        // 1. Preserve <pre><code> blocks verbatim
        text = preCodeRegex.replace(text) { m ->
            val raw = decodeEntities(anyTagRegex.replace(m.groupValues[1], "")).trim('\n')
            "\n\n" + stash("```\n$raw\n```") + "\n\n"
        }

        // 2. Convert HTML <table> into Markdown pipe table
        text = tableRegex.replace(text) { m ->
            val mdTable = convertTable(m.groupValues[1])
            if (mdTable.isBlank()) "" else "\n\n" + stash(mdTable) + "\n\n"
        }

        // 3. Convert <ul> / <ol> lists
        text = listRegex.replace(text) { m ->
            val ordered = m.groupValues[1].equals("ol", ignoreCase = true)
            val items = liRegex.findAll(m.groupValues[2]).mapIndexed { idx, li ->
                val content = convertInline(li.groupValues[1]).replace(Regex("""\s*\n\s*"""), " ").trim()
                if (content.isEmpty()) "" else if (ordered) "${idx + 1}. $content" else "- $content"
            }.filter { it.isNotEmpty() }.toList()
            if (items.isEmpty()) "" else "\n\n" + items.joinToString("\n") + "\n\n"
        }

        // 4. Headings
        text = headingRegex.replace(text) { m ->
            val level = m.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 2
            val inner = convertInline(m.groupValues[2]).replace("\n", " ").trim()
            if (inner.isEmpty()) "" else "\n\n${"#".repeat(level)} $inner\n\n"
        }

        // 5. Inline formatting and line breaks
        text = convertInline(text)
        text = brRegex.replace(text, "\n")
        text = blockCloseRegex.replace(text, "\n\n")
        text = anyTagRegex.replace(text, "")
        text = decodeEntities(text)

        // Restore stashed code blocks & tables
        for (i in placeholders.indices) {
            text = text.replace("\u0000PH${i}\u0000", placeholders[i])
        }

        // Clean up excessive blank lines & trailing spaces per line
        return text
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun convertTable(tableHtml: String): String {
        val rows = trRegex.findAll(tableHtml).mapNotNull { tr ->
            val cells = cellRegex.findAll(tr.groupValues[1]).map { cell ->
                convertInline(cell.groupValues[2])
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), " ")
                    .let { anyTagRegex.replace(it, "") }
                    .let { decodeEntities(it) }
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .replace("|", "\\|")
            }.toList()
            cells.takeIf { it.isNotEmpty() }
        }.toList()

        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }
        val normalized = rows.map { row ->
            if (row.size < colCount) row + List(colCount - row.size) { "" } else row
        }

        val sb = StringBuilder()
        sb.append("| ").append(normalized[0].joinToString(" | ")).append(" |\n")
        sb.append("| ").append(List(colCount) { "---" }.joinToString(" | ")).append(" |")
        for (r in 1 until normalized.size) {
            sb.append("\n| ").append(normalized[r].joinToString(" | ")).append(" |")
        }
        return sb.toString()
    }

    private fun convertInline(html: String): String {
        var s = html
        s = inlineCodeRegex.replace(s) { m ->
            val code = decodeEntities(anyTagRegex.replace(m.groupValues[1], "")).trim()
            if (code.isEmpty()) "" else "`$code`"
        }
        s = linkRegex.replace(s) { m ->
            val href = decodeEntities(m.groupValues[1]).trim()
            val label = decodeEntities(anyTagRegex.replace(m.groupValues[2], "")).trim()
            when {
                href.startsWith("http://") || href.startsWith("https://") -> {
                    if (label.isEmpty() || label == href) href else "[$label]($href)"
                }
                else -> label
            }
        }
        s = boldRegex.replace(s) { m ->
            val inner = convertInline(m.groupValues[2]).trim()
            if (inner.isEmpty()) "" else "**$inner**"
        }
        s = boldSpanRegex.replace(s) { m ->
            val inner = convertInline(m.groupValues[1]).trim()
            if (inner.isEmpty()) "" else "**$inner**"
        }
        s = italicRegex.replace(s) { m ->
            val inner = convertInline(m.groupValues[2]).trim()
            if (inner.isEmpty()) "" else "*$inner*"
        }
        s = strikeRegex.replace(s) { m ->
            val inner = convertInline(m.groupValues[2]).trim()
            if (inner.isEmpty()) "" else "~~$inner~~"
        }
        return s
    }

    private fun decodeEntities(s: String): String {
        var out = s
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
        out = numericEntityRegex.replace(out) { m ->
            val raw = m.groupValues[1]
            val code = if (raw.startsWith("x", ignoreCase = true)) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (code != null && code in 1..0x10FFFF) {
                code.toChar().toString()
            } else {
                m.value
            }
        }
        return out
    }
}
