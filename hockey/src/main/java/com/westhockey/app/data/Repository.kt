package com.westhockey.app.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    /** Downloads run here, so leaving a screen does not cancel a slow page half way. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val inFlight = ConcurrentHashMap<String, Deferred<Loaded<*>>>()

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
        if (!force && mem != null && System.currentTimeMillis() - mem.fetchedAt < maxAgeMs) return mem
        // One download per page at a time; a second screen asking for it waits for the first.
        val job = synchronized(inFlight) {
            inFlight[url] ?: scope.async(start = CoroutineStart.LAZY) {
                loadNow(url, force, maxAgeMs, allowRender, parse, isEmpty) as Loaded<*>
            }.also { d ->
                inFlight[url] = d
                d.invokeOnCompletion { inFlight.remove(url, d) }
            }
        }
        job.start()
        @Suppress("UNCHECKED_CAST")
        return job.await() as Loaded<T>
    }

    private suspend fun <T> loadNow(
        url: String,
        force: Boolean,
        maxAgeMs: Long,
        allowRender: Boolean,
        parse: (Document) -> T,
        isEmpty: (T) -> Boolean,
    ): Loaded<T> {
        val now = System.currentTimeMillis()
        val file = cacheFile(url)
        val saved: Loaded<T>? = if (file.exists()) {
            runCatching { Loaded(parse(Parsers.parse(file.readText(), url)), file.lastModified(), true) }.getOrNull()
        } else null
        if (!force && saved != null && now - saved.fetchedAt < maxAgeMs && !isEmpty(saved.data)) {
            memory[url] = saved; return saved
        }

        val report = PageReport()
        lastPages[url] = report
        var problem: String? = null
        var html: String? = null
        var data: T? = null
        try {
            val fetched = loader.fetch(url)
            report.staticHtml = fetched
            html = fetched
            data = parse(Parsers.parse(fetched, url))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = friendly(e)
        }
        report.fetchError = problem
        val staticEmpty = data == null || isEmpty(data)
        val staticHtml = report.staticHtml
        if (staticEmpty && staticHtml != null) staticHtml.let { h ->
            runCatching {
                val doc = Parsers.parse(h, url)
                noteAppScript(doc)
                JsonData.sources(doc).take(3).forEach { src -> serviceJson(src.url, src.key, force) }
            }
        }
        // The plain download failed (e.g. the site blocks apps) or had no data (the page fills
        // itself in with JavaScript): load it in an invisible browser and wait for the data.
        if ((data == null || isEmpty(data)) && allowRender) {
            val r = try {
                loader.render(url) { h -> runCatching { !isEmpty(parse(Parsers.parse(h, url))) }.getOrDefault(false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.renderStatus = "failed: ${e.message}"; null
            }
            if (r != null) {
                report.renderedHtml = r.html
                report.renderStatus = r.status
                report.requests = r.requests
                report.console = r.console
                val rendered = r.html
                val d2 = rendered?.let { h -> runCatching { parse(Parsers.parse(h, url)) }.getOrNull() }
                if (rendered != null && d2 != null && (data == null || !isEmpty(d2))) {
                    html = rendered; data = d2
                    if (!isEmpty(d2)) problem = null
                }
            }
        }
        val page = html
        val result = data
        if (result != null && page != null && (!isEmpty(result) || saved == null || isEmpty(saved.data))) {
            if (!isEmpty(result)) withContext(Dispatchers.IO) { file.writeText(page) }
            return Loaded<T>(result, System.currentTimeMillis(), false).also { if (!isEmpty(result)) memory[url] = it }
        }
        if (data != null) problem = problem ?: "The page loaded but had no data. Showing the saved copy."
        if (saved != null) return saved.copy(error = problem).also { memory[url] = it }
        throw LoadException(problem ?: "Could not load the page.")
    }

    private class PageReport {
        @Volatile var staticHtml: String? = null
        @Volatile var renderedHtml: String? = null
        @Volatile var fetchError: String? = null
        @Volatile var renderStatus: String? = null
        @Volatile var requests: List<String> = emptyList()
        @Volatile var console: List<String> = emptyList()
    }
    private val lastPages = ConcurrentHashMap<String, PageReport>()

    /** Text report of what the app received for [urls], for the user to send when a page won't read. */
    fun diagnose(urls: List<String>): String = buildString {
        appendLine("West Hockey app report (version ${appVersion()})")
        append(diagnoseService())
        for (u in urls) {
            val p = lastPages[u]
            if (p == null) {
                val cached = cacheFile(u).takeIf { it.exists() }?.readText()
                append(Diagnostics.report(u, cached, if (cached == null) "Not loaded yet" else "(saved copy)"))
            } else {
                append(Diagnostics.report(u, p.staticHtml, p.fetchError))
                if (p.renderStatus != null) {
                    appendLine("-- in-app browser: ${p.renderStatus}")
                    p.renderedHtml?.let { append(Diagnostics.report("$u (browser)", it, null)) }
                    if (p.requests.isNotEmpty()) {
                        appendLine("Requests made by the page (${p.requests.size}):")
                        p.requests.take(40).forEach { appendLine("  $it") }
                    }
                    if (p.console.isNotEmpty()) {
                        appendLine("Browser console:")
                        p.console.take(15).forEach { appendLine("  $it") }
                    }
                }
            }
            appendLine()
        }
    }

    /** The data-service part of a problem report. */
    fun diagnoseService(): String = buildString {
        if (serviceCalls.isEmpty()) return@buildString
        appendLine("== Data service calls (${serviceCalls.size})")
        serviceCalls.entries.take(6).forEach { (u, v) ->
            appendLine("-- $u")
            v.first.forEach { appendLine("   $it") }
            v.second?.let { appendLine("   body: " + it.take(1500).replace(Regex("\\s+"), " ")) }
        }
        appScriptNotes?.let { notes ->
            appendLine("== app.js")
            notes.forEach { appendLine("   …$it…") }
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
            async {
                runCatching {
                    // The West pages fill their lists from the data service: ask it directly first.
                    val api = runCatching { divisionsFromService(url, force) }.getOrNull()
                    if (api != null && api.data.isNotEmpty()) api
                    else load(url, force, DAY, parse = { Parsers.parseDivisions(it) }, isEmpty = { it.isEmpty() })
                }
            }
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

    /** Divisions from the data-service lists on a West page (one list per heading). */
    private suspend fun divisionsFromService(pageUrl: String, force: Boolean): Loaded<List<Division>> {
        val key = "service:$pageUrl"
        @Suppress("UNCHECKED_CAST")
        (memory[key] as Loaded<List<Division>>?)?.let { if (!force && System.currentTimeMillis() - it.fetchedAt < DAY) return it }
        val html = rawPage(pageUrl, force)
        val doc = Parsers.parse(html, pageUrl)
        noteAppScript(doc)
        JsonData.sources(doc).firstNotNullOfOrNull { it.key }?.let { rememberKey(it) }
        val divisions = JsonData.sources(doc).flatMap { src ->
            val json = serviceJson(src.url, src.key, force) ?: return@flatMap emptyList<Division>()
            JsonData.divisions(JsonData.parse(json), src.heading, SITE)
        }
        return Loaded(divisions, System.currentTimeMillis(), false).also { if (divisions.isNotEmpty()) memory[key] = it }
    }

    /** Page HTML, downloaded (and saved) or the saved copy when offline. */
    private suspend fun rawPage(url: String, force: Boolean): String {
        val file = cacheFile("raw:$url")
        if (!force && file.exists() && System.currentTimeMillis() - file.lastModified() < DAY) return file.readText()
        return try {
            loader.fetch(url).also { withContext(Dispatchers.IO) { file.writeText(it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (file.exists()) file.readText() else throw e
        }
    }

    /** JSON from the data service, saved for offline use; attempts are kept for problem reports. */
    private suspend fun serviceJson(url: String, key: String?, force: Boolean): String? {
        val file = cacheFile("json:$url")
        if (!force && file.exists() && System.currentTimeMillis() - file.lastModified() < HOUR) return file.readText()
        val r = loader.fetchApi(url, key)
        serviceCalls[url] = r.attempts to r.body
        if (r.body != null) withContext(Dispatchers.IO) { file.writeText(r.body) }
        return r.body ?: file.takeIf { it.exists() }?.readText()
    }

    private val serviceCalls = ConcurrentHashMap<String, Pair<List<String>, String?>>()
    @Volatile private var appScriptNotes: List<String>? = null

    /** Once: the parts of the site's app.js that use data-url / data-url-key, for problem reports. */
    private suspend fun noteAppScript(doc: Document) {
        if (appScriptNotes != null) return
        val src = doc.select("script[src]").map { it.absUrl("src") }.firstOrNull { "/assets/js/app" in it } ?: return
        appScriptNotes = runCatching {
            val js = loader.fetch(src)
            Regex("urlKey|url-key|UrlKey|ehdwapi|Subscription-Key|x-api-key|apikey|headers\\s*:", RegexOption.IGNORE_CASE)
                .findAll(js).map { it.range.first }.distinctBy { it / 300 }.take(8)
                .map { i -> js.substring(maxOf(0, i - 150), minOf(js.length, i + 250)).replace(Regex("\\s+"), " ") }.toList()
        }.getOrElse { listOf("could not read app.js: ${it.message}") }
    }

    suspend fun table(div: Division, force: Boolean = false): Loaded<List<Standing>> =
        fromService(div, "table", force) { JsonData.table(it) }
            ?: load(div.tableUrl, force, HOUR, parse = { Parsers.parseTable(it) }, isEmpty = { it.isEmpty() })

    suspend fun fixtures(div: Division, force: Boolean = false, allowRender: Boolean = true): Loaded<List<Match>> =
        fromService(div, "fixtures", force) { JsonData.fixtures(it) }
            ?: load(div.fixturesUrl, force, HOUR, allowRender, parse = { Parsers.parseFixtures(it) }, isEmpty = { it.isEmpty() })

    /** A division's table or fixtures straight from the data service; null to fall back to the page. */
    private suspend fun <R> fromService(div: Division, path: String, force: Boolean, parse: (Any?) -> List<R>): Loaded<List<R>>? {
        val id = JsonData.competitionId(div.url) ?: return null
        val key = apiKey() ?: return null
        val json = try {
            serviceJson("$API/competitions/$id/$path", key, force)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        val data = runCatching { parse(JsonData.parse(json)) }.getOrDefault(emptyList())
        if (data.isEmpty()) return null
        return Loaded(data, cacheFile("json:$API/competitions/$id/$path").lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(), false)
    }

    @Volatile private var key: String? = null

    /** The data-service key the West pages carry (data-url-key), remembered between runs. */
    private suspend fun apiKey(): String? {
        key?.let { return it }
        val file = File(dir, "service-key")
        if (file.exists()) return file.readText().trim().ifEmpty { null }?.also { key = it }
        val found = runCatching {
            JsonData.sources(Parsers.parse(rawPage(WEST_LEAGUE_PAGE, false), WEST_LEAGUE_PAGE)).firstNotNullOfOrNull { it.key }
        }.getOrNull()
        found?.let { rememberKey(it) }
        return found
    }

    private fun rememberKey(k: String) {
        if (k == key) return
        key = k
        runCatching { File(dir, "service-key").writeText(k) }
    }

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
        key = null
        dir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        private const val HOUR = 60 * 60 * 1000L
        private const val DAY = 24 * HOUR

        /** The West site's list of every division (filled in by JavaScript after loading). */
        const val SITE = "https://west.englandhockey.co.uk"
        const val API = "https://ehdwapi.englandhockey.co.uk/api"
        const val WEST_LEAGUE_PAGE = "https://west.englandhockey.co.uk/competitions"
        val LEAGUE_PAGES = listOf(
            WEST_LEAGUE_PAGE,
            "https://west.englandhockey.co.uk/adult-leagues-competitions",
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
