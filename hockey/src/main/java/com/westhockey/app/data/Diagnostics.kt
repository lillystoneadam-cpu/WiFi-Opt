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
        appendLine("Parsed: divisions=${Parsers.parseDivisions(doc).size}, table rows=${Parsers.parseTable(doc).size}, " +
            "matches=${Parsers.parseFixtures(doc).size}, stat tables=${Parsers.parseStats(doc).tables.size}")
        appendLine("Text start: ${text.take(500)}")
    }
}
