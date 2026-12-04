package com.westhockey.app.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.time.LocalDate
import java.time.Month
import java.util.Locale

/**
 * Reads the England Hockey league pages (division list, table, fixtures, stats, team pages).
 *
 * The site's markup is not documented and changes, so each parser looks for the meaning of
 * the page (a header with "Pts", two team links in one row, a score like "3 - 1") rather
 * than for fixed class names. Everything here is plain Kotlin + Jsoup so it is unit tested.
 */
object Parsers {

    fun parse(html: String, url: String): Document = Jsoup.parse(html, url)

    // ---------------------------------------------------------------- divisions

    private val competitionPath = Regex("^(https?://[^/]+)/competitions/([^/?#]+)")
    private val tabWords = setOf("table", "fixtures", "results", "stats", "statistics", "view", "more", "here", "click here")

    /** Every division linked from a league page (e.g. the West Hockey League page). */
    fun parseDivisions(doc: Document): List<Division> {
        data class Found(val url: String, val slug: String, var name: String, val heading: String?)
        val found = LinkedHashMap<String, Found>()
        for (a in doc.select("a[href]")) {
            val abs = a.absUrl("href").ifEmpty { a.attr("href") }
            val m = competitionPath.find(abs) ?: continue
            val slug = m.groupValues[2]
            if (slug.isBlank()) continue
            val base = "${m.groupValues[1]}/competitions/$slug"
            val text = a.text().trim()
            val usable = text.length > 3 && text.lowercase(Locale.UK) !in tabWords
            val existing = found[base]
            if (existing == null) {
                found[base] = Found(base, slug, if (usable) text else Names.nameFromSlug(slug), sectionHeading(a))
            } else if (usable && existing.name == Names.nameFromSlug(slug)) {
                existing.name = text
            }
        }
        // Keep only the newest season when the page links to several.
        val seasons = found.values.mapNotNull { Names.seasonOf(it.slug) }.toSet()
        val newest = seasons.maxOrNull()
        return found.values
            .filter { newest == null || Names.seasonOf(it.slug).let { s -> s == null || s == newest } }
            .map {
                // The link text ("Premier Division") often lacks men/women: the heading above has it.
                val own = Names.genderOf(it.name + " " + it.slug)
                val gender = if (own != Gender.MIXED) own else Names.genderOf(it.heading ?: "")
                Division(it.name, it.url, gender, Names.tierOf(it.name), it.heading)
            }
            .sortedWith(compareBy({ it.gender.ordinal }, { it.tier }, { it.name }))
    }

    /** Text of the nearest h1–h6 above [el] in the page. */
    private fun sectionHeading(el: Element): String? {
        var cur: Element? = el
        var depth = 0
        while (cur != null && depth < 15) {
            var sib = cur.previousElementSibling()
            var hops = 0
            while (sib != null && hops < 200) {
                val h = if (sib.tagName().matches(Regex("h[1-6]"))) sib else sib.select("h1, h2, h3, h4, h5, h6").lastOrNull()
                h?.text()?.trim()?.takeIf { it.length in 2..80 }?.let { return it }
                sib = sib.previousElementSibling(); hops++
            }
            cur = cur.parent(); depth++
        }
        return null
    }

    // ---------------------------------------------------------------- generic grids

    data class Cell(val text: String, val href: String?)

    /** Rows of cells from every <table> and every div/ARIA grid on the page. */
    internal fun grids(doc: Element): List<Pair<Element, List<List<Cell>>>> {
        val out = mutableListOf<Pair<Element, List<List<Cell>>>>()
        for (table in doc.select("table")) {
            val rows = table.select("tr").filter { it.closest("table") == table }.map { tr ->
                tr.children().filter { it.tagName() == "td" || it.tagName() == "th" }.map { cellOf(it) }
            }.filter { it.isNotEmpty() }
            if (rows.isNotEmpty()) out += table to rows
        }
        // Grids made of divs: role="row", or repeated siblings with class "row".
        val rowEls = doc.select("[role=row], [class~=(?i)(^|[-_ ])row($|[-_ ])], li[class~=(?i)row]")
            .filter { it.closest("table") == null }
        rowEls.groupBy { it.parent() }.forEach { (parent, rs) ->
            if (parent == null || rs.size < 2) return@forEach
            val rows = rs.map { r ->
                val kids = r.children().filter { it.text().isNotBlank() }
                if (kids.size >= 2) kids.map { cellOf(it) } else listOf(cellOf(r))
            }
            out += parent to rows
        }
        return out
    }

    private fun cellOf(el: Element): Cell {
        val link = el.selectFirst("a[href]")
        return Cell(el.text().trim(), link?.absUrl("href")?.ifEmpty { link.attr("href") })
    }

    private fun Cell.int(): Int? = text.replace("+", "").replace("−", "-").trim().toIntOrNull()

    // ---------------------------------------------------------------- league table

    private enum class Col { POS, TEAM, P, W, D, L, GF, GA, GD, PTS }

    /**
     * Column for a header cell. Responsive pages put the short and long label in one cell
     * ("P Played", "F For", "GD GD"), so the last word is tried first, then the whole text.
     */
    private fun headerCol(h: String): Col? {
        val t = h.lowercase(Locale.UK).replace(".", "").trim()
        val words = t.split(Regex("\\s+"))
        if (words.size == 2) headerColOne(words[1])?.let { return it }
        return headerColOne(t)
    }

    private fun headerColOne(t: String): Col? {
        return when (t) {
            "pos", "position", "#", "rank", "no" -> Col.POS
            "team", "club", "name", "teams" -> Col.TEAM
            "p", "pl", "pld", "played", "gp", "mp", "games" -> Col.P
            "w", "won", "wins" -> Col.W
            "d", "drawn", "draws", "t", "drew" -> Col.D
            "l", "lost", "losses" -> Col.L
            "gf", "f", "for", "goals for", "+" -> Col.GF
            "ga", "a", "against", "goals against", "-" -> Col.GA
            "gd", "diff", "+/-", "difference", "goal difference" -> Col.GD
            "pts", "points", "pt" -> Col.PTS
            else -> null
        }
    }

    fun parseTable(doc: Element): List<Standing> =
        grids(doc).map { (_, rows) -> standingsFrom(rows) }.maxByOrNull { it.size } ?: emptyList()

    private fun standingsFrom(rows: List<List<Cell>>): List<Standing> {
        val headerIdx = rows.indexOfFirst { r ->
            val cols = r.mapNotNull { headerCol(it.text) }
            Col.TEAM in cols || (Col.PTS in cols && Col.P in cols)
        }
        val out = mutableListOf<Standing>()
        if (headerIdx >= 0) {
            val header = rows[headerIdx].map { headerCol(it.text) }
            for (r in rows.drop(headerIdx + 1)) {
                fun at(c: Col): Cell? = header.indexOf(c).takeIf { it >= 0 && it < r.size }?.let { r[it] }
                val teamCell = at(Col.TEAM) ?: r.firstOrNull { it.int() == null && it.text.isNotBlank() } ?: continue
                val team = cleanTeam(teamCell.text)
                if (team.isEmpty() || teamCell.int() != null) continue
                val p = at(Col.P)?.int(); val w = at(Col.W)?.int(); val d = at(Col.D)?.int(); val l = at(Col.L)?.int()
                val gf = at(Col.GF)?.int(); val ga = at(Col.GA)?.int(); val pts = at(Col.PTS)?.int()
                if (pts == null && p == null) continue
                out += Standing(
                    position = at(Col.POS)?.int() ?: (out.size + 1),
                    team = team, teamUrl = teamCell.href,
                    played = p ?: ((w ?: 0) + (d ?: 0) + (l ?: 0)),
                    won = w ?: 0, drawn = d ?: 0, lost = l ?: 0,
                    goalsFor = gf ?: 0, goalsAgainst = ga ?: 0,
                    goalDifference = at(Col.GD)?.int() ?: ((gf ?: 0) - (ga ?: 0)),
                    points = pts ?: 0,
                )
            }
            return out
        }
        // No header: team is the first text cell, then the numbers in the usual order.
        for (r in rows) {
            val ti = r.indexOfFirst { it.int() == null && it.text.isNotBlank() && it.text.length > 1 }
            if (ti < 0) continue
            val nums = r.drop(ti + 1).mapNotNull { it.int() }
            val pos = r.take(ti).firstNotNullOfOrNull { it.int() }
            val s = when {
                nums.size >= 8 -> listOf(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5], nums[6], nums[7])
                nums.size == 7 -> listOf(nums[0], nums[1], nums[2], nums[3], nums[4], nums[5], nums[4] - nums[5], nums[6])
                nums.size in 5..6 -> listOf(nums[0], nums[1], nums[2], nums[3], 0, 0, 0, nums.last())
                else -> null
            } ?: continue
            out += Standing(pos ?: (out.size + 1), cleanTeam(r[ti].text), r[ti].href,
                s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7])
        }
        return out
    }

    private fun cleanTeam(t: String) = t.replace(Regex("^\\d+\\.?\\s+"), "").trim()

    /** Builds a table from results when the site's own table cannot be read. */
    fun tableFromResults(matches: List<Match>): List<Standing> {
        data class Acc(var p: Int = 0, var w: Int = 0, var d: Int = 0, var l: Int = 0, var f: Int = 0, var a: Int = 0, var url: String? = null)
        val acc = LinkedHashMap<String, Acc>()
        val names = HashMap<String, String>()
        for (m in matches) {
            names.putIfAbsent(Names.key(m.home), m.home); names.putIfAbsent(Names.key(m.away), m.away)
            acc.getOrPut(Names.key(m.home)) { Acc() }.also { if (it.url == null) it.url = m.homeUrl }
            acc.getOrPut(Names.key(m.away)) { Acc() }.also { if (it.url == null) it.url = m.awayUrl }
            if (!m.played) continue
            val h = acc[Names.key(m.home)]!!; val a = acc[Names.key(m.away)]!!
            h.p++; a.p++; h.f += m.homeScore!!; h.a += m.awayScore!!; a.f += m.awayScore; a.a += m.homeScore
            when {
                m.homeScore > m.awayScore -> { h.w++; a.l++ }
                m.homeScore < m.awayScore -> { a.w++; h.l++ }
                else -> { h.d++; a.d++ }
            }
        }
        return acc.entries
            .map { (k, v) -> Standing(0, names[k]!!, v.url, v.p, v.w, v.d, v.l, v.f, v.a, v.f - v.a, v.w * 3 + v.d) }
            .sortedWith(compareBy({ -it.points }, { -it.goalDifference }, { -it.goalsFor }, { it.team }))
            .mapIndexed { i, s -> s.copy(position = i + 1) }
    }

    // ---------------------------------------------------------------- fixtures & results

    private val monthNames = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )
    private val dateNumeric = Regex("(?<!\\d)(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})(?!\\d)")
    private val dateIso = Regex("(?<!\\d)(20\\d{2})-(\\d{2})-(\\d{2})(?!\\d)")
    private val dateWords = Regex(
        "\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?,?(?:\\s+(\\d{4}))?",
        RegexOption.IGNORE_CASE,
    )
    private val dateWordsUs = Regex(
        "\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?(?:\\s+(\\d{4}))?",
        RegexOption.IGNORE_CASE,
    )
    private val timeRe = Regex("\\b([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b")
    private val scoreRe = Regex("(?<![\\d:.])(\\d{1,2})\\s*[-–—]\\s*(\\d{1,2})(?![\\d:.])")
    private val statusRe = Regex(
        "\\b(postponed|cancelled|canceled|void|abandoned|walkover|conceded|awarded|p-p|tbc|rearranged)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Finds a date in [text]. Years left out are guessed: the one that puts the date nearest [today]. */
    fun findDate(text: String, today: LocalDate): LocalDate? {
        dateIso.find(text)?.let { m ->
            return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
        }
        dateNumeric.find(text)?.let { m ->
            var y = m.groupValues[3].toInt(); if (y < 100) y += 2000
            return runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
        }
        dateWords.find(text)?.let { m ->
            val month = monthNames[m.groupValues[2].lowercase(Locale.UK).take(3)] ?: return null
            return withYear(m.groupValues[1].toInt(), month, m.groupValues[3].toIntOrNull(), today)
        }
        dateWordsUs.find(text)?.let { m ->
            val month = monthNames[m.groupValues[1].lowercase(Locale.UK).take(3)] ?: return null
            return withYear(m.groupValues[2].toInt(), month, m.groupValues[3].toIntOrNull(), today)
        }
        return null
    }

    private fun withYear(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
        if (year != null) return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        return listOf(today.year - 1, today.year, today.year + 1)
            .mapNotNull { runCatching { LocalDate.of(it, Month.of(month), day) }.getOrNull() }
            .minByOrNull { Math.abs(it.toEpochDay() - today.toEpochDay()) }
    }

    private fun isTeamLink(a: Element): Boolean {
        val h = a.absUrl("href").ifEmpty { a.attr("href") }
        return Regex("/teams?/[^/?#]+").containsMatchIn(h) && a.text().isNotBlank()
    }

    fun parseFixtures(doc: Element, today: LocalDate = LocalDate.now()): List<Match> {
        val fromLinks = fixturesFromTeamLinks(doc, today)
        val fromGrids = fixturesFromGrids(doc, today)
        return (if (fromLinks.size >= fromGrids.size) fromLinks else fromGrids)
            .distinctBy { it.id }
            .sortedWith(compareBy({ it.epochDay ?: Long.MAX_VALUE }, { it.time ?: "" }))
    }

    /** Each fixture row holds a link to the home team and a link to the away team. */
    private fun fixturesFromTeamLinks(doc: Element, today: LocalDate): List<Match> {
        val links = doc.select("a[href]").filter { isTeamLink(it) }
        if (links.size < 2) return emptyList()
        val rows = LinkedHashSet<Element>()
        for (a in links) {
            var el: Element? = a.parent()
            while (el != null) {
                val teams = el.select("a[href]").filter { isTeamLink(it) }.map { it.absUrl("href") }.distinct()
                if (teams.size >= 2) {
                    if (teams.size == 2) rows += el
                    break
                }
                el = el.parent()
            }
        }
        return rows.mapNotNull { row ->
            val teamLinks = row.select("a[href]").filter { isTeamLink(it) }.distinctBy { it.absUrl("href") }
            if (teamLinks.size != 2) return@mapNotNull null
            val home = teamLinks[0]; val away = teamLinks[1]
            matchFrom(row, home.text().trim(), away.text().trim(), home.absUrl("href"), away.absUrl("href"), today)
        }
    }

    /** Fixture rows in tables without team links: "Home | 3 - 1 | Away" or "Home | v | Away". */
    private fun fixturesFromGrids(doc: Element, today: LocalDate): List<Match> {
        val out = mutableListOf<Match>()
        for (tr in doc.select("tr, [role=row]")) {
            val cells = tr.children().map { it.text().trim() }
            val mid = cells.indexOfFirst { scoreRe.matches(it.trim()) || it.lowercase(Locale.UK) in setOf("v", "vs", "v.") }
            if (mid <= 0 || mid >= cells.size - 1) continue
            val home = cells.subList(0, mid).lastOrNull { it.isNotBlank() && findDate(it, today) == null && !timeRe.matches(it) } ?: continue
            val away = cells.subList(mid + 1, cells.size).firstOrNull { it.isNotBlank() } ?: continue
            matchFrom(tr, home, away, null, null, today)?.let { out += it }
        }
        return out
    }

    private fun matchFrom(row: Element, home: String, away: String, homeUrl: String?, awayUrl: String?, today: LocalDate): Match? {
        if (home.isBlank() || away.isBlank() || Names.same(home, away)) return null
        val text = row.text()
        var rest = text.replace(home, " ").replace(away, " ")
        val date = findDate(rest, today) ?: precedingDate(row, today)
        rest = rest.replace(dateIso, " ").replace(dateNumeric, " ")
            .replace(dateWords, " ").replace(dateWordsUs, " ")
        val time = timeRe.find(rest)?.let { "%02d:%s".format(it.groupValues[1].toInt(), it.groupValues[2]) }
        rest = rest.replace(timeRe, " ")
        var hs: Int? = null; var aw: Int? = null
        val score = scoreRe.find(rest)
        if (score != null) {
            hs = score.groupValues[1].toInt(); aw = score.groupValues[2].toInt()
        } else {
            // Scores shown as two separate numbers between the team names: "Bath 3 2 Bristol".
            val between = text.substringAfter(home, "").substringBefore(away, "")
            val nums = Regex("(?<![\\d:.])\\d{1,2}(?![\\d:.])").findAll(between).map { it.value.toInt() }.toList()
            if (nums.size == 2 && !timeRe.containsMatchIn(between) && findDate(between, today) == null) {
                hs = nums[0]; aw = nums[1]
            }
        }
        val status = statusRe.find(text)?.value?.replaceFirstChar { it.titlecase(Locale.UK) }
        if (status != null && status.lowercase(Locale.UK) in setOf("postponed", "cancelled", "canceled", "p-p", "void", "abandoned")) {
            // A postponed game has no real score, even if "0 - 0" placeholders are shown.
            if (hs == 0 && aw == 0) { hs = null; aw = null }
        }
        return Match(home, away, homeUrl, awayUrl, date?.toEpochDay(), time, venueOf(row), hs, aw, status)
    }

    private fun venueOf(row: Element): String? {
        row.selectFirst("[class*=venue], [class*=Venue], [class*=location], [class*=pitch]")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }?.let { return it.removePrefix("Venue").trim(':', ' ') }
        row.selectFirst("a[href*=/venues/], a[href*=maps.google], a[href*=google.com/maps], a[href*=goo.gl/maps]")
            ?.text()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        Regex("(?i)venue\\s*:?\\s*(.+)").find(row.text())?.let { return it.groupValues[1].trim().take(80) }
        return null
    }

    /** The nearest date heading before [row] ("Saturday 6 December 2026"). */
    private fun precedingDate(row: Element, today: LocalDate): LocalDate? {
        var el: Element? = row
        var depth = 0
        while (el != null && depth < 12) {
            var sib = el.previousElementSibling()
            var hops = 0
            while (sib != null && hops < 60) {
                val t = sib.text()
                if (t.length in 4..80) findDate(t, today)?.let { return it }
                sib = sib.previousElementSibling(); hops++
            }
            el = el.parent(); depth++
        }
        return null
    }

    // ---------------------------------------------------------------- stats

    fun parseStats(doc: Element): DivisionStats {
        val tables = mutableListOf<StatTable>()
        for ((el, rows) in grids(doc)) {
            val header = rows.first().map { it.text.lowercase(Locale.UK) }
            val hasHeader = header.any { h -> listOf("player", "name", "goals", "apps", "appear", "team", "club").any { it in h } }
            val body = if (hasHeader) rows.drop(1) else rows
            val playerCol = if (hasHeader) header.indexOfFirst { "player" in it || it == "name" } else -1
            val teamCol = if (hasHeader) header.indexOfFirst { "team" in it || "club" in it } else -1
            val valueCol = if (hasHeader) header.indexOfLast { h ->
                listOf("goal", "apps", "appear", "card", "clean", "total", "played", "green", "yellow", "red").any { it in h }
            } else -1
            val stats = body.mapNotNull { r ->
                val texts = r.map { it.text }
                val nonNum = texts.withIndex().filter { it.value.isNotBlank() && it.value.toIntOrNull() == null }
                val player = texts.getOrNull(playerCol)?.takeIf { it.isNotBlank() } ?: nonNum.firstOrNull()?.value ?: return@mapNotNull null
                val team = texts.getOrNull(teamCol)?.takeIf { it.isNotBlank() }
                    ?: nonNum.firstOrNull { it.value != player }?.value
                val value = texts.getOrNull(valueCol)?.toIntOrNull() ?: texts.lastOrNull { it.toIntOrNull() != null }?.toInt()
                    ?: return@mapNotNull null
                PlayerStat(player.replace(Regex("^\\d+\\.?\\s+"), ""), team, value)
            }
            if (stats.isEmpty()) continue
            val headerTitle = if (hasHeader && valueCol >= 0) rows.first()[valueCol].text else ""
            val heading = headingBefore(el)
            val title = when {
                heading != null && StatKind.of(heading) != StatKind.OTHER -> heading
                StatKind.of(headerTitle) != StatKind.OTHER -> headerTitle.replaceFirstChar { it.titlecase(Locale.UK) }
                heading != null -> heading
                else -> "Statistics ${tables.size + 1}"
            }
            tables += StatTable(title, stats.sortedByDescending { it.value })
        }
        return DivisionStats(tables)
    }

    private fun headingBefore(el: Element): String? {
        el.selectFirst("caption")?.text()?.takeIf { it.isNotBlank() }?.let { return it }
        var cur: Element? = el
        var depth = 0
        while (cur != null && depth < 6) {
            var sib = cur.previousElementSibling()
            var hops = 0
            while (sib != null && hops < 6) {
                val h = if (sib.tagName().matches(Regex("h[1-6]"))) sib
                else sib.select("h1, h2, h3, h4, h5, h6, [class*=title], [class*=heading]").lastOrNull()
                h?.text()?.trim()?.takeIf { it.length in 2..60 }?.let { return it }
                sib = sib.previousElementSibling(); hops++
            }
            cur = cur.parent(); depth++
        }
        return null
    }

    // ---------------------------------------------------------------- team / club page

    private val postcodeRe = Regex("\\b([A-Z]{1,2}\\d[A-Z\\d]?)\\s*(\\d[A-Z]{2})\\b")
    private val blockTags = setOf(
        "p", "div", "li", "tr", "h1", "h2", "h3", "h4", "h5", "h6", "br", "dt", "dd", "td", "th",
        "section", "article", "address", "header", "footer", "ul", "ol", "table", "label",
    )

    /** Page text split into lines at block elements, so "Colours: Blue" stays on one line. */
    internal fun lines(doc: Element): List<String> {
        val copy = doc.clone()
        copy.select("script, style, noscript, nav, svg").remove()
        for (e in copy.select("*")) if (e.tagName() in blockTags && e.parent() != null) e.after(TextNode("\n"))
        return copy.wholeText().split('\n').map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
    }

    fun parseTeamInfo(doc: Document, name: String): TeamInfo {
        val ls = lines(doc.body() ?: doc)
        fun labelled(label: Regex): String? {
            for ((i, l) in ls.withIndex()) {
                val m = label.find(l) ?: continue
                val after = l.substring(m.range.last + 1).trim().trimStart(':', '-', ' ').trim()
                if (after.length >= 2) return after.take(100)
                ls.getOrNull(i + 1)?.takeIf { it.length in 2..100 }?.let { return it }
            }
            return null
        }
        val colours = labelled(Regex("(?i)^(club\\s+|kit\\s+|playing\\s+|team\\s+)?colou?rs?\\b|^kit\\b|^shirt\\b"))
        val pcLineIdx = ls.indexOfFirst { postcodeRe.containsMatchIn(it) }
        val postcode = ls.getOrNull(pcLineIdx)?.let { postcodeRe.find(it)!!.let { m -> "${m.groupValues[1]} ${m.groupValues[2]}" } }
        val address = if (pcLineIdx >= 0) {
            val here = ls[pcLineIdx]
            if (here.length > 12) here.take(140) else listOfNotNull(ls.getOrNull(pcLineIdx - 1), here).joinToString(", ")
        } else null
        val venueLink = doc.selectFirst("a[href*=/venues/], a[href*=maps.google], a[href*=google.com/maps]")
        val venue = labelled(Regex("(?i)^(home\\s+)?(venue|ground|pitch|playing\\s+venue)s?\\b"))
            ?: venueLink?.text()?.trim()?.takeIf { it.isNotEmpty() }
        val clubUrl = doc.selectFirst("a[href*=/clubs/]")?.absUrl("href")
        val website = doc.select("a[href^=http]").firstOrNull { a ->
            val h = a.attr("href").lowercase(Locale.UK)
            ("website" in a.text().lowercase(Locale.UK) || "club site" in a.text().lowercase(Locale.UK)) &&
                listOf("englandhockey", "facebook", "twitter", "instagram", "x.com").none { it in h }
        }?.attr("href")
        return TeamInfo(name, colours, venue, address, postcode, clubUrl, website)
    }
}
