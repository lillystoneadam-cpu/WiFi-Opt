package com.westhockey.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * The West site fills its lists from England Hockey's data service (ehdwapi.englandhockey.co.uk):
 * each list is a <div data-url="…/api/competitiongroups/<id>" data-url-key="…">. This reads those
 * placeholders and turns the service's JSON into divisions, without assuming exact field names.
 */
object JsonData {

    /** One data-url placeholder: the endpoint, its key and the heading shown above it. */
    data class Source(val url: String, val key: String?, val heading: String?)

    fun sources(doc: Document): List<Source> {
        val anyKey = doc.selectFirst("[data-url-key]")?.attr("data-url-key")?.ifBlank { null }
        return doc.select("[data-url]").mapNotNull { el ->
            val url = el.absUrl("data-url").ifEmpty { el.attr("data-url") }
            if (!url.startsWith("http") || !url.contains("/api/")) return@mapNotNull null
            val key = el.attr("data-url-key").ifBlank { null } ?: el.parents().firstNotNullOfOrNull {
                it.attr("data-url-key").ifBlank { null }
            } ?: anyKey
            Source(url, key, headingFor(el))
        }.distinctBy { it.url }
    }

    private fun headingFor(el: Element): String? {
        var cur: Element? = el
        var depth = 0
        while (cur != null && depth < 10) {
            var sib = cur.previousElementSibling()
            while (sib != null) {
                val h = if (sib.tagName().matches(Regex("h[1-6]"))) sib else sib.select("h1, h2, h3, h4, h5, h6").lastOrNull()
                h?.text()?.trim()?.takeIf { it.length in 2..80 }?.let { return it }
                sib = sib.previousElementSibling()
            }
            cur = cur.parent(); depth++
        }
        return null
    }

    fun parse(text: String): Any? = runCatching { JSONTokener(text.trim()).nextValue() }.getOrNull()

    private val nameKeys = listOf("name", "title", "displayName", "competitionName", "shortName", "label")
    private val linkKeys = listOf("slug", "urlSlug", "urlName", "seoName", "url", "link", "href", "path", "id", "competitionId", "guid", "key")

    private fun JSONObject.firstString(keys: List<String>): String? {
        for (k in keys) {
            // Field names vary in case between services ("Name", "name").
            val actual = keys().asSequence().firstOrNull { it.equals(k, ignoreCase = true) } ?: continue
            val v = opt(actual)
            if (v is String && v.isNotBlank()) return v
            if (v is Number) return v.toString()
        }
        return null
    }

    /**
     * Divisions from a competition-group response: the first list of named objects with an id or
     * link, searching breadth-first (so the group's own name is not taken as a division).
     */
    fun divisions(json: Any?, heading: String?, siteBase: String): List<Division> {
        val queue = ArrayDeque<Pair<Any?, Int>>()
        queue += json to 0
        var groupName: String? = (json as? JSONObject)?.firstString(nameKeys)
        while (queue.isNotEmpty()) {
            val (node, depth) = queue.removeFirst()
            if (depth > 6) continue
            when (node) {
                is JSONArray -> {
                    val objs = (0 until node.length()).mapNotNull { node.opt(it) as? JSONObject }
                    val named = objs.filter { it.firstString(nameKeys) != null && it.firstString(linkKeys) != null }
                    if (named.isNotEmpty() && named.size * 2 >= objs.size) {
                        val group = heading ?: groupName
                        return named.map { o ->
                            val name = o.firstString(nameKeys)!!
                            val url = divisionUrl(o.firstString(linkKeys)!!, siteBase)
                            val genderText = "$name ${url.substringAfterLast('/')}"
                            val own = Names.genderOf(genderText)
                            val gender = if (own != Gender.MIXED) own else Names.genderOf(group ?: "")
                            Division(name, url, gender, Names.tierOf(name), group)
                        }.distinctBy { it.url }
                    }
                    objs.forEach { queue += it to depth + 1 }
                }
                is JSONObject -> {
                    if (depth > 0 && groupName == null) groupName = node.firstString(nameKeys)
                    node.keys().forEach { k -> queue += node.opt(k) to depth + 1 }
                }
            }
        }
        return emptyList()
    }

    private fun divisionUrl(v: String, siteBase: String): String {
        val clean = v.trim().trimEnd('/').replace(Regex("/(table|fixtures|results|stats|statistics)$"), "")
        return when {
            clean.startsWith("http") -> clean
            clean.startsWith("/") -> siteBase.trimEnd('/') + clean
            else -> "${siteBase.trimEnd('/')}/competitions/$clean"
        }
    }

    // ---------------------------------------------------------------- table & fixtures

    /** Object flattened to "hometeam.name" → value (lower-case keys, nested objects up to 3 deep). */
    private fun flat(o: JSONObject, prefix: String = "", out: MutableMap<String, Any> = LinkedHashMap(), depth: Int = 0): Map<String, Any> {
        for (k in o.keys()) {
            val key = prefix + k.lowercase()
            when (val v = o.opt(k)) {
                is JSONObject -> if (depth < 3) flat(v, "$key.", out, depth + 1)
                is JSONArray, null, JSONObject.NULL -> {}
                else -> out[key] = v
            }
        }
        return out
    }

    private fun Map<String, Any>.pickKey(
        tokens: List<String>,
        exclude: List<String> = emptyList(),
        accept: (Any) -> Boolean = { true },
    ): String? = keys.filter { k ->
        tokens.any { it in k } && exclude.none { it in k } && accept(getValue(k))
    }.minByOrNull { it.length }

    private fun Any.asInt(): Int? = when (this) {
        is Number -> toInt()
        is String -> trim().toIntOrNull()
        else -> null
    }

    private fun Map<String, Any>.int(tokens: List<String>, exclude: List<String> = emptyList()): Int? =
        pickKey(tokens, exclude) { it.asInt() != null }?.let { get(it)!!.asInt() }

    private fun Map<String, Any>.str(tokens: List<String>, exclude: List<String> = emptyList(), alsoAll: List<String> = emptyList()): String? =
        keys.filter { k -> tokens.any { it in k } && alsoAll.all { it in k } && exclude.none { it in k } && (get(k) as? String)?.isNotBlank() == true }
            .minByOrNull { it.length }?.let { get(it) as String }

    /** Every list of objects in [json], breadth-first. */
    private fun objectLists(json: Any?): List<List<JSONObject>> {
        val out = mutableListOf<List<JSONObject>>()
        val queue = ArrayDeque<Pair<Any?, Int>>(); queue += json to 0
        while (queue.isNotEmpty()) {
            val (n, d) = queue.removeFirst()
            if (d > 6) continue
            when (n) {
                is JSONArray -> {
                    val objs = (0 until n.length()).mapNotNull { n.opt(it) as? JSONObject }
                    if (objs.isNotEmpty()) out += objs
                    objs.forEach { queue += it to d + 1 }
                }
                is JSONObject -> n.keys().forEach { queue += n.opt(it) to d + 1 }
            }
        }
        return out
    }

    private val sideWords = listOf("home", "away")

    fun table(json: Any?): List<Standing> {
        for (list in objectLists(json)) {
            val rows = list.map { flat(it) }
            if (rows.none { r -> r.int(listOf("points", "pts")) != null }) continue
            val out = rows.mapNotNull { r ->
                val team = r.str(listOf("teamname"), sideWords) ?: r.str(listOf("name"), sideWords + listOf("club", "competition", "group", "season"), alsoAll = listOf("team"))
                    ?: r.str(listOf("name"), sideWords + listOf("club", "competition", "group", "season", "short"))
                    ?: return@mapNotNull null
                val gf = r.int(listOf("goalsfor", "for", "scored"), sideWords + listOf("form", "forfeit"))
                val ga = r.int(listOf("goalsagainst", "against", "conceded"), sideWords)
                Standing(
                    position = r.int(listOf("position", "rank", "pos"), sideWords) ?: 0,
                    team = team,
                    teamUrl = teamUrl(r),
                    played = r.int(listOf("played"), sideWords) ?: 0,
                    won = r.int(listOf("won", "wins", "win"), sideWords) ?: 0,
                    drawn = r.int(listOf("drawn", "draws", "draw", "tied"), sideWords) ?: 0,
                    lost = r.int(listOf("lost", "losses", "loss"), sideWords) ?: 0,
                    goalsFor = gf ?: 0,
                    goalsAgainst = ga ?: 0,
                    goalDifference = r.int(listOf("goaldifference", "difference", "gd"), sideWords) ?: ((gf ?: 0) - (ga ?: 0)),
                    points = r.int(listOf("points", "pts"), sideWords + listOf("deduct", "adjust", "penalt")) ?: 0,
                )
            }
            if (out.isEmpty()) continue
            val sorted = if (out.all { it.position > 0 }) out.sortedBy { it.position }
            else out.sortedWith(compareBy({ -it.points }, { -it.goalDifference }, { -it.goalsFor }))
            return sorted.mapIndexed { i, st -> if (st.position > 0) st else st.copy(position = i + 1) }
        }
        return emptyList()
    }

    private fun teamUrl(r: Map<String, Any>, side: String? = null): String? {
        val slug = r.keys.filter { k -> "slug" in k && (side == null || side in k) && (side != null || sideWords.none { it in k }) }
            .minByOrNull { it.length }?.let { r[it] as? String } ?: return null
        return if (slug.startsWith("http")) slug else "https://west.englandhockey.co.uk/teams/$slug"
    }

    fun fixtures(json: Any?): List<Match> {
        for (list in objectLists(json)) {
            val rows = list.map { flat(it) }
            val out = rows.mapNotNull { r -> matchOf(r) }
            if (out.size * 2 >= rows.size && out.isNotEmpty()) return out
        }
        return emptyList()
    }

    private fun matchOf(r: Map<String, Any>): Match? {
        fun teamName(side: String): String? =
            r.str(listOf(side), listOf("slug", "id", "club.", "logo", "colour", "color", "url", "score", "abbrev"), alsoAll = listOf("name"))
                ?: r.str(listOf("${side}team"), listOf("slug", "id", "url"))
        val home = teamName("home") ?: return null
        val away = teamName("away") ?: return null
        val excludeScore = listOf("half", "penalt", "shootout", "slug", "id", "name")
        fun score(side: String): Int? = r.keys.filter { k ->
            side in k && ("score" in k || "goals" in k || "result" in k) && excludeScore.none { it in k }
        }.minByOrNull { it.length }?.let { r[it]?.asInt() }
        var hs = score("home"); var aw = score("away")
        val statusText = r.str(listOf("status", "state"), listOf("id"))
        val bad = statusText?.let { Regex("(?i)postpon|cancel|void|abandon|walkover|forfeit|conced").find(it)?.value }
        if (bad != null && hs == 0 && aw == 0) { hs = null; aw = null }
        if (hs == null || aw == null) { hs = null; aw = null }
        val stamp = r.keys.filter { k -> listOf("date", "time", "start", "kickoff", "pushback").any { it in k } && "update" !in k && "create" !in k }
            .mapNotNull { k -> (r[k] as? String)?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").containsMatchIn(it) }?.let { k to it } }
            .minByOrNull { it.first.length }?.second
        val (day, time) = parseStamp(stamp)
        val venue = r.str(listOf("venue", "pitch", "location", "ground"), listOf("id", "slug", "url", "postcode", "lat", "long"), alsoAll = listOf("name"))
            ?: r.str(listOf("venue", "pitch", "location", "ground"), listOf("id", "slug", "url", "lat", "long"))
        return Match(
            home, away, teamUrl(r, "home"), teamUrl(r, "away"), day, time,
            venue, hs, aw, bad?.replaceFirstChar { it.uppercase() }?.let { statusText },
        )
    }

    /** "2026-12-06T14:30:00Z" → (epoch day, "14:30") in UK time. */
    private fun parseStamp(s: String?): Pair<Long?, String?> {
        s ?: return null to null
        val zone = java.time.ZoneId.of("Europe/London")
        runCatching { java.time.OffsetDateTime.parse(s).atZoneSameInstant(zone) }.getOrNull()?.let { z ->
            return z.toLocalDate().toEpochDay() to (if (z.hour == 0 && z.minute == 0) null else "%02d:%02d".format(z.hour, z.minute))
        }
        runCatching { java.time.LocalDateTime.parse(s.take(19)) }.getOrNull()?.let { t ->
            return t.toLocalDate().toEpochDay() to (if (t.hour == 0 && t.minute == 0) null else "%02d:%02d".format(t.hour, t.minute))
        }
        val d = Regex("(\\d{4})-(\\d{2})-(\\d{2})").find(s) ?: return null to null
        return runCatching { java.time.LocalDate.of(d.groupValues[1].toInt(), d.groupValues[2].toInt(), d.groupValues[3].toInt()).toEpochDay() }.getOrNull() to null
    }

    /** The data-service id of a division page "…/competitions/<guid>", or null. */
    fun competitionId(divisionUrl: String): String? =
        Regex("/competitions/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})").find(divisionUrl)?.groupValues?.get(1)
}
