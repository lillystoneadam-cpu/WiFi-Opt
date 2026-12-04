package com.westhockey.app.data

import org.jsoup.Jsoup
import java.util.Locale

/**
 * A short, shareable summary of a downloaded page: what links, tables and rows it has, and
 * what the parsers made of it. Lets a user send "what the app saw" when a page won't read.
 */
object Diagnostics {

    fun report(url: String, html: String?, error: String?): String = buildString {
        appendLine("== $url")
        error?.let { appendLine("Error: $it") }
        if (html == null) { appendLine("No page received."); return@buildString }
        val doc = Jsoup.parse(html, url)
        appendLine("Title: ${doc.title()} | ${html.length} chars")
        val text = doc.body()?.text().orEmpty()
        val lower = html.lowercase(Locale.UK)
        listOf("cloudflare", "captcha", "enable javascript", "access denied", "cookie").filter { it in lower }
            .takeIf { it.isNotEmpty() }?.let { appendLine("Mentions: ${it.joinToString()}") }
        val links = doc.select("a[href]")
        appendLine("Links: ${links.size} | tables: ${doc.select("table").size} | rows: ${doc.select("tr").size} | iframes: ${doc.select("iframe").size}")
        doc.select("iframe[src]").take(3).forEach { appendLine("iframe: ${it.absUrl("src")}") }
        val comp = links.map { it.absUrl("href") }.filter { "/competitions" in it || "league" in it.lowercase(Locale.UK) }.distinct()
        appendLine("Competition links (${comp.size}):")
        comp.take(12).forEach { appendLine("  $it") }
        val teams = links.filter { Regex("/teams?/|/clubs?/").containsMatchIn(it.absUrl("href")) }
        appendLine("Team/club links (${teams.size}):")
        teams.take(6).forEach { appendLine("  ${it.text().take(40)} -> ${it.absUrl("href")}") }
        doc.select("table").take(3).forEachIndexed { i, t ->
            appendLine("Table ${i + 1} rows:")
            t.select("tr").take(4).forEach { appendLine("  " + it.children().joinToString(" | ") { c -> c.text().take(30) }) }
        }
        // Structure hints when there are no tables: classes of repeated elements.
        val classes = doc.select("[class]").flatMap { it.classNames() }.groupingBy { it }.eachCount()
            .filter { it.value >= 5 }.entries.sortedByDescending { it.value }.take(15)
        appendLine("Common classes: " + classes.joinToString { "${it.key}×${it.value}" })
        // How the page loads its data: placeholders, data-* attributes, scripts.
        doc.select(":containsOwn(Please wait), :containsOwn(Loading)").take(2).forEach { el ->
            appendLine("Placeholder: " + (el.parent() ?: el).outerHtml().replace(Regex("\\s+"), " ").take(600))
        }
        val dataAttrs = doc.select("*").flatMap { e ->
            e.attributes().filter { it.key.startsWith("data-") && it.key !in setOf("data-src", "data-srcset") }
                .map { "${e.tagName()}[${it.key}=${it.value.take(250)}]" }
        }.distinct()
        if (dataAttrs.isNotEmpty()) appendLine("data- attributes: " + dataAttrs.take(20).joinToString("  "))
        doc.select("script[src]").map { it.absUrl("src") }.filter { "google" !in it }.take(12)
            .forEach { appendLine("script: $it") }
        doc.select("script:not([src])").map { it.data() }
            .filter { d -> listOf("api", "competition", "fixture", "league").any { d.contains(it, true) } }
            .take(4).forEach { d ->
                val i = listOf("api", "competition", "fixture", "league").map { d.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.min()
                appendLine("inline script: " + d.substring(maxOf(0, i - 120), minOf(d.length, i + 280)).replace(Regex("\\s+"), " "))
            }
        val divisionLike = doc.select("a, button, [onclick], [role=button], li, td").filter { e ->
            e.ownText().length in 3..60 && Regex("(?i)division|premier|conference|league|tier").containsMatchIn(e.ownText())
        }.take(25)
        if (divisionLike.isNotEmpty()) {
            appendLine("Division-like items (${divisionLike.size}):")
            divisionLike.forEach { e ->
                val attrs = e.attributes().joinToString(" ") { "${it.key}=${it.value.take(90)}" }
                appendLine("  <${e.tagName()} $attrs> ${e.ownText()}")
            }
        }
        appendLine("Parsed: divisions=${Parsers.parseDivisions(doc).size}, table rows=${Parsers.parseTable(doc).size}, " +
            "matches=${Parsers.parseFixtures(doc).size}, stat tables=${Parsers.parseStats(doc).tables.size}")
        appendLine("Text start: ${text.take(500)}")
    }
}
