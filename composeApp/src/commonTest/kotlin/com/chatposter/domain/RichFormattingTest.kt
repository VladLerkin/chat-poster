package com.chatposter.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RichFormattingTest {

    @Test
    fun htmlToMarkdownConvertsGeminiTableAndFormatting() {
        val html = """
            <!--StartFragment-->
            <h2>Comparison</h2>
            <p>Here is <strong>bold</strong>, <em>italic</em>, and a <a href="https://example.com/a_b">link</a>.</p>
            <table>
              <thead><tr><th>Model</th><th>Speed</th></tr></thead>
              <tbody>
                <tr><td><strong>Gemini</strong></td><td>Fast</td></tr>
                <tr><td>Claude</td><td>Balanced</td></tr>
              </tbody>
            </table>
            <ul><li>First item</li><li>Second item</li></ul>
            <!--EndFragment-->
        """.trimIndent()

        val md = HtmlToMarkdown.convert(html)
        assertTrue(md.contains("## Comparison"), "Expected heading in: $md")
        assertTrue(md.contains("**bold**"), "Expected bold in: $md")
        assertTrue(md.contains("*italic*"), "Expected italic in: $md")
        assertTrue(md.contains("[link](https://example.com/a_b)"), "Expected link in: $md")
        assertTrue(md.contains("| Model | Speed |"), "Expected table header in: $md")
        assertTrue(md.contains("| --- | --- |"), "Expected table separator in: $md")
        assertTrue(md.contains("| **Gemini** | Fast |"), "Expected table row in: $md")
        assertTrue(md.contains("- First item\n- Second item"), "Expected bullet list in: $md")
    }

    @Test
    fun markdownConverterRendersTablesAcrossAllThreePlatforms() {
        val md = """
            ## Report

            | Name | Score |
            | --- | --- |
            | **Alice** | 100 |
            | Bob | 95 |
        """.trimIndent()

        val tg = MarkdownConverter.convert(md, MessengerPlatform.TELEGRAM)
        assertTrue(tg.contains("<b>Report</b>"), "Telegram heading failed: $tg")
        assertTrue(tg.contains("<pre>Name  │ Score\n──────┼──────\nAlice │ 100\nBob   │ 95</pre>"), "Telegram table failed: $tg")

        val wa = MarkdownConverter.convert(md, MessengerPlatform.WHATSAPP)
        assertTrue(wa.contains("*Report*"), "WhatsApp heading failed: $wa")
        assertTrue(wa.contains("```\nName  │ Score\n──────┼──────\nAlice │ 100\nBob   │ 95\n```"), "WhatsApp table failed: $wa")

        val mx = MarkdownConverter.convert(md, MessengerPlatform.MAX)
        assertTrue(mx.contains("**Report**"), "MAX heading failed: $mx")
        assertTrue(mx.contains("```\nName  │ Score\n──────┼──────\nAlice │ 100\nBob   │ 95\n```"), "MAX table failed: $mx")
    }

    @Test
    fun markdownConverterProtectsCodeAndUrlsFromUnderscoreMangling() {
        val md = """
            Check [docs](https://example.com/my_cool_page) and `my_var_name`!

            ```kotlin
            val foo_bar = 1 * 2
            ```
        """.trimIndent()

        val tg = MarkdownConverter.convert(md, MessengerPlatform.TELEGRAM)
        assertEquals(
            """Check <a href="https://example.com/my_cool_page">docs</a> and <code>my_var_name</code>!

<pre>val foo_bar = 1 * 2</pre>""",
            tg,
        )

        val wa = MarkdownConverter.convert(md, MessengerPlatform.WHATSAPP)
        assertTrue(wa.contains("docs (https://example.com/my_cool_page)"), "WhatsApp URL mangled: $wa")
        assertTrue(wa.contains("`my_var_name`"), "WhatsApp inline code mangled: $wa")
        assertTrue(wa.contains("```\nval foo_bar = 1 * 2\n```"), "WhatsApp code block mangled: $wa")
    }

    @Test
    fun tsvTablesAreNormalizedAndRenderedAcrossAllThreePlatforms() {
        val tsv = "Project\tVersion\nChat Poster\t1.0.33\nJob Filter\t2.10.3"
        val normalized = MarkdownConverter.normalizePastedPlainText(tsv)
        assertEquals(
            "| Project | Version |\n| --- | --- |\n| Chat Poster | 1.0.33 |\n| Job Filter | 2.10.3 |",
            normalized,
        )

        // Even if raw TSV is pasted directly (e.g. Android keyboard paste), MarkdownConverter formats it!
        val tg = MarkdownConverter.convert(tsv, MessengerPlatform.TELEGRAM)
        assertTrue(tg.startsWith("<pre>") && tg.contains("Chat Poster │ 1.0.33"), "TG TSV failed: $tg")

        val wa = MarkdownConverter.convert(tsv, MessengerPlatform.WHATSAPP)
        assertTrue(wa.startsWith("```\n") && wa.contains("Chat Poster │ 1.0.33"), "WA TSV failed: $wa")

        val mx = MarkdownConverter.convert(tsv, MessengerPlatform.MAX)
        assertTrue(mx.startsWith("```\n") && mx.contains("Chat Poster │ 1.0.33"), "MAX TSV failed: $mx")
    }

    @Test
    fun wideTablesRenderAsReadableCardsAcrossAllThreePlatforms() {
        val md = """
            | Категория (с НДС) | Тбилиси (GWP) | Боржоми (Водоснабжение) | Где удар сильнее |
            | --- | --- | --- | --- |
            | По счётчику: до 10 м³/мес | 0,50 → 0,601 ₾ | 0,50 → 0,60 ₾ | Почти одинаково |
            | Бизнес (коммерческий) | 8,808 ₾ (0%) | 4,31 → 8,81 ₾ (+104%) | В Боржоми |
        """.trimIndent()

        val tg = MarkdownConverter.convert(md, MessengerPlatform.TELEGRAM)
        assertTrue(!tg.contains("<pre>"), "Wide table should not use <pre>: $tg")
        assertTrue(tg.contains("<b>По счётчику: до 10 м³/мес</b>"), "TG card title missing: $tg")
        assertTrue(tg.contains("• Тбилиси (GWP): 0,50 → 0,601 ₾"), "TG card row missing: $tg")

        val wa = MarkdownConverter.convert(md, MessengerPlatform.WHATSAPP)
        assertTrue(!wa.contains("```"), "Wide table should not use ``` in WA: $wa")
        assertTrue(wa.contains("*По счётчику: до 10 м³/мес*"), "WA card title missing: $wa")
        assertTrue(wa.contains("• Где удар сильнее: Почти одинаково"), "WA card row missing: $wa")

        val mx = MarkdownConverter.convert(md, MessengerPlatform.MAX)
        assertTrue(!mx.contains("```"), "Wide table should not use ``` in MAX: $mx")
        assertTrue(mx.contains("**Бизнес (коммерческий)**"), "MAX card title missing: $mx")
    }
}
