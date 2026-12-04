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
}
