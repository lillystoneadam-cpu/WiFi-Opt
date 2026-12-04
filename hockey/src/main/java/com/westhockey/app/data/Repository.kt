package com.westhockey.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.jsoup.nodes.Document
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Data plus where it came from, so screens can say "saved copy from 2 hours ago". */
data class Loaded<T>(
    val data: T,
    val fetchedAt: Long,
    val fromCache: Boolean,
    /** Set when the newest download failed and an older saved copy is shown. */
    val error: String? = null,
)

class LoadException(message: String) : Exception(message)

/**
 * Gets league data. Pages are saved on the phone, so screens open instantly and still work
 * offline; they are downloaded again when older than [maxAgeMs] or when the user refreshes.
 */
class Repository(private val context: Context, private val loader: HtmlLoader = HtmlLoader(context)) {

    private val dir = File(context.filesDir, "pages").apply { mkdirs() }
    private val memory = ConcurrentHashMap<String, Loaded<*>>()

    /** Parses a page; falls back to the rendered page when the plain one has no data. */
    private suspend fun <T> load(
        url: String,
        force: Boolean,
        maxAgeMs: Long,
        allowRender: Boolean = true,
        parse: (Document) -> T,
        isEmpty: (T) -> Boolean,
    ): Loaded<T> {
        @Suppress("UNCHECKED_CAST")
        val mem = memory[url] as Loaded<T>?
        val now = System.currentTimeMillis()
        if (!force && mem != null && now - mem.fetchedAt < maxAgeMs) return mem

        val file = cacheFile(url)
        val saved: Loaded<T>? = if (file.exists()) withContext(Dispatchers.Default) {
            runCatching { Loaded(parse(Parsers.parse(file.readText(), url)), file.lastModified(), true) }.getOrNull()
        } else null
        if (!force && saved != null && now - saved.fetchedAt < maxAgeMs && !isEmpty(saved.data)) {
            memory[url] = saved; return saved
        }

        var problem: String? = null
        var html: String? = null
        var data: T? = null
        try {
            val fetched = loader.fetch(url)
            html = fetched
            data = withContext(Dispatchers.Default) { parse(Parsers.parse(fetched, url)) }
        } catch (e: Exception) {
            problem = friendly(e)
        }
        // The plain download failed (e.g. the site blocks apps) or had no data (the page fills
        // itself in with JavaScript): load it in an invisible browser and wait for the data.
        if ((data == null || isEmpty(data)) && allowRender) {
            val rendered = runCatching {
                loader.render(url) { h -> runCatching { !isEmpty(parse(Parsers.parse(h, url))) }.getOrDefault(false) }
            }.getOrNull()
            if (rendered != null) {
                val d2 = withContext(Dispatchers.Default) { runCatching { parse(Parsers.parse(rendered, url)) }.getOrNull() }
                if (d2 != null && (data == null || !isEmpty(d2))) {
                    html = rendered; data = d2
                    if (!isEmpty(d2)) problem = null
                }
            }
        }
        lastPages[url] = PageReport(html, problem)
        val page = html
        val result = data
        if (result != null && page != null && (!isEmpty(result) || saved == null || isEmpty(saved.data))) {
            withContext(Dispatchers.IO) { file.writeText(page) }
            return Loaded<T>(result, System.currentTimeMillis(), false).also { memory[url] = it }
        }
        if (data != null) problem = problem ?: "The page loaded but had no data. Showing the saved copy."
        if (saved != null) return saved.copy(error = problem).also { memory[url] = it }
        throw LoadException(problem ?: "Could not load the page.")
    }

    private class PageReport(val html: String?, val error: String?)
    private val lastPages = ConcurrentHashMap<String, PageReport>()

    /** Text report of what the app received for [urls], for the user to send when a page won't read. */
    fun diagnose(urls: List<String>): String = buildString {
        appendLine("West Hockey app report (version ${appVersion()})")
        for (u in urls) {
            val p = lastPages[u]
            val html = p?.html ?: cacheFile(u).takeIf { it.exists() }?.readText()
            append(Diagnostics.report(u, html, p?.error ?: if (p == null && html == null) "Not loaded yet" else null))
            appendLine()
        }
    }

    /** Every page tried since the app started. */
    fun triedUrls(): List<String> = lastPages.keys.toList()

    private fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"

    private fun friendly(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "No internet connection."
        is java.net.SocketTimeoutException -> "The England Hockey site took too long to answer."
        is org.jsoup.HttpStatusException -> "The England Hockey site answered with error ${e.statusCode}."
        else -> e.message ?: "Could not load the page."
    }

    private fun cacheFile(url: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.html")
    }

    // ------------------------------------------------------------------ public API

    /** All West divisions, from the league pages plus any division links the user added. */
    suspend fun divisions(force: Boolean = false, custom: List<String> = emptyList()): Loaded<List<Division>> = coroutineScope {
        val loads = LEAGUE_PAGES.map { url ->
            async { runCatching { load(url, force, DAY, parse = { Parsers.parseDivisions(it) }, isEmpty = { it.isEmpty() }) } }
        }.map { it.await() }
        val ok = loads.mapNotNull { it.getOrNull() }
        val fromSite = ok.flatMap { it.data }.filter { isWest(it) }
        val extra = custom.map { divisionFromLink(it) }
        val all = (fromSite + extra).distinctBy { it.url }
            .sortedWith(compareBy({ it.gender.ordinal }, { it.tier }, { it.name }))
        if (all.isEmpty()) {
            throw LoadException(loads.firstNotNullOfOrNull { it.exceptionOrNull()?.message } ?: "No divisions found on the West Hockey League pages.")
        }
        Loaded(all, ok.minOfOrNull { it.fetchedAt } ?: System.currentTimeMillis(), ok.all { it.fromCache }, ok.firstNotNullOfOrNull { it.error })
    }

    suspend fun table(div: Division, force: Boolean = false) =
        load(div.tableUrl, force, HOUR, parse = { Parsers.parseTable(it) }, isEmpty = { it.isEmpty() })

    suspend fun fixtures(div: Division, force: Boolean = false, allowRender: Boolean = true) =
        load(div.fixturesUrl, force, HOUR, allowRender, parse = { Parsers.parseFixtures(it) }, isEmpty = { it.isEmpty() })

    suspend fun stats(div: Division, force: Boolean = false) =
        load(div.statsUrl, force, 3 * HOUR, parse = { Parsers.parseStats(it) }, isEmpty = { it.tables.isEmpty() })

    suspend fun teamInfo(name: String, url: String, force: Boolean = false): Loaded<TeamInfo> {
        val team = load(url, force, DAY, parse = { Parsers.parseTeamInfo(it, name) },
            isEmpty = { it.colours == null && it.postcode == null && it.venueName == null && it.clubUrl == null })
        val t = team.data
        // The club page usually has the ground and colours when the team page does not.
        if ((t.colours == null || t.postcode == null) && t.clubUrl != null) {
            runCatching {
                val club = load(t.clubUrl, force, DAY, parse = { Parsers.parseTeamInfo(it, name) },
                    isEmpty = { it.colours == null && it.postcode == null && it.venueName == null })
                val c = club.data
                return team.copy(data = t.copy(
                    colours = t.colours ?: c.colours,
                    venueName = t.venueName ?: c.venueName,
                    address = t.address ?: c.address,
                    postcode = t.postcode ?: c.postcode,
                    websiteUrl = t.websiteUrl ?: c.websiteUrl,
                ))
            }
        }
        return team
    }

    fun clearCache() {
        memory.clear()
        dir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        private const val HOUR = 60 * 60 * 1000L
        private const val DAY = 24 * HOUR

        const val WEST_LEAGUE_PAGE = "https://west.englandhockey.co.uk/adult-leagues-competitions/west-hockey-league"
        val LEAGUE_PAGES = listOf(
            WEST_LEAGUE_PAGE,
            "https://west.englandhockey.co.uk/adult-leagues-competitions",
            "https://west.englandhockey.co.uk/competitions",
        )

        /** Slugs like "2026-2027-123-adult-north-west-mens-group-..." belong to other areas. */
        fun isWest(d: Division): Boolean {
            val slug = d.url.substringAfterLast('/')
            val group = Regex("^\\d{4}-\\d{4}-\\d+-(?:adult-)?(.+?)-group-").find(slug)?.groupValues?.get(1)
                ?: return true
            return group.startsWith("west")
        }

        /** A division from a link the user pasted, e.g. a ".../competitions/<name>/table" page. */
        fun divisionFromLink(link: String): Division {
            val clean = link.trim().substringBefore('?').substringBefore('#').trimEnd('/')
                .replace(Regex("/(table|fixtures|results|stats|statistics)$"), "")
            val slug = clean.substringAfterLast('/')
            val name = Names.nameFromSlug(slug)
            return Division(name, clean, Names.genderOf("$name $slug"), Names.tierOf(name))
        }

        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository =
            instance ?: synchronized(this) { instance ?: Repository(context.applicationContext).also { instance = it } }
    }
}
