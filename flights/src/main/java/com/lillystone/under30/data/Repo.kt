package com.lillystone.under30.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Wikipedia summary used for the photo and the "About" text on a destination. */
data class Wiki(val extract: String, val image: String?, val pageUrl: String?)

/**
 * One place for the deals list and every filter choice, so the Deals, Calendar and Map tabs
 * always show the same thing and update together the moment a choice changes.
 */
class Repo private constructor(private val ctx: Context) {
    private val cacheFile = File(ctx.filesDir, "deals.json")
    private val prefs = Prefs(ctx)

    init { World.init(ctx) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetchLock = Mutex()
    private var autoJob: Job? = null
    private val wikiCache = ConcurrentHashMap<String, Wiki>()

    /** The list built into this version of the app; never shown older than this. */
    private val bundled: Feed? = runCatching {
        FeedParser.parse(ctx.assets.open("deals.json").bufferedReader().use { it.readText() })
    }.getOrNull()

    private val _feed = MutableStateFlow(pickNewer(bundled, runCatching { FeedParser.parse(cacheFile.readText()) }.getOrNull()))
    val feed: StateFlow<Feed?> = _feed
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _lastRefresh = MutableStateFlow(0L)
    val lastRefresh: StateFlow<Long> = _lastRefresh

    // Shared filter choices.
    private val _tier = MutableStateFlow(prefs.tier)
    val tier: StateFlow<Int> = _tier
    private val _excluded = MutableStateFlow(prefs.excluded)
    val excluded: StateFlow<Set<String>> = _excluded
    private val _from = MutableStateFlow(prefs.filterFrom)
    val from: StateFlow<String> = _from
    private val _to = MutableStateFlow(prefs.filterTo)
    val to: StateFlow<String> = _to
    private val _sort = MutableStateFlow(prefs.sort)
    val sort: StateFlow<String> = _sort
    private val _max = MutableStateFlow(prefs.tier)
    val max: StateFlow<Int> = _max

    fun setTier(t: Int) {
        if (t == _tier.value) return
        _tier.value = t; prefs.tier = t; _max.value = t
        autoRefresh()
    }
    fun setExcluded(s: Set<String>) { _excluded.value = s; prefs.excluded = s; autoRefresh() }
    fun setFrom(f: String) {
        if (f == _from.value) return
        _from.value = f; prefs.filterFrom = f
        autoRefresh()
    }
    fun setTo(t: String) {
        if (t == _to.value) return
        _to.value = t; prefs.filterTo = t
        autoRefresh()
    }
    fun setSort(s: String) { _sort.value = s; prefs.sort = s }
    fun setMax(m: Int) { _max.value = m.coerceIn(10, _tier.value) }

    /** Deals that pass every current filter. */
    fun visible(feed: Feed?, tier: Int, excluded: Set<String>, from: String, to: String, max: Int = tier): List<Deal> =
        feed?.deals.orEmpty().filter {
            FeedParser.isLive(it, minOf(tier, max), excluded) && Match.from(it.from, from) && Match.to(it, to)
        }

    /** Fetches fresh deals shortly after a choice changes (several quick taps make one request). */
    fun autoRefresh(delayMs: Long = 350) {
        autoJob?.cancel()
        autoJob = scope.launch { delay(delayMs); refresh() }
    }

    /** Downloads the latest deals list. Returns null and keeps the current list if offline. */
    suspend fun refresh(): Feed? = withContext(Dispatchers.IO) {
        fetchLock.withLock {
            _loading.value = true
            try {
                val text = get("$FEED_URL?t=${System.currentTimeMillis()}")
                val fresh = FeedParser.parse(text)
                val best = pickNewer(_feed.value, fresh)
                if (best === fresh) cacheFile.writeText(text)
                _feed.value = best
                _error.value = null
                _lastRefresh.value = System.currentTimeMillis()
                best
            } catch (e: Exception) {
                _error.value = "Couldn't reach the deals feed. Showing saved deals."
                null
            } finally {
                _loading.value = false
            }
        }
    }

    /** Keeps whichever list is newer, so an old saved or cached copy never hides newer deals. */
    private fun pickNewer(a: Feed?, b: Feed?): Feed? {
        if (a == null) return b
        if (b == null) return a
        val da = a.updated ?: LocalDate.MIN
        val db = b.updated ?: LocalDate.MIN
        return when {
            db.isAfter(da) -> b
            da.isAfter(db) -> a
            b.deals.size >= a.deals.size -> b
            else -> a
        }
    }

    suspend fun wiki(city: String, country: String): Wiki? {
        wikiCache[city]?.let { return it }
        return withContext(Dispatchers.IO) {
            val w = fetchWiki(city) ?: fetchWiki("$city, $country")
            if (w != null) wikiCache[city] = w
            w
        }
    }

    private fun fetchWiki(title: String): Wiki? = runCatching {
        val t = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "_")
        val o = JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/$t"))
        if (o.optString("type") == "disambiguation") return@runCatching null
        val extract = o.optString("extract")
        if (extract.isBlank()) return@runCatching null
        val orig = o.optJSONObject("originalimage")
        val thumb = o.optJSONObject("thumbnail")?.optString("source")
        val image = when {
            thumb.isNullOrBlank() -> orig?.optString("source")
            (orig?.optInt("width") ?: 0) > 960 -> thumb.replace(Regex("/\\d+px-"), "/960px-")
            else -> orig?.optString("source") ?: thumb
        }
        val page = o.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page")
        Wiki(extract, image?.takeIf { it.startsWith("https://") }, page)
    }.getOrNull()

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.useCaches = false
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val FEED_URL = "https://raw.githubusercontent.com/lillystoneadam-cpu/WiFi-Opt/under30-flights/flights/data/deals.json"
        const val USER_AGENT = "FlightsUnder/1.2 (Android app; github.com/lillystoneadam-cpu/WiFi-Opt)"

        @Volatile private var instance: Repo? = null
        fun get(ctx: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(ctx.applicationContext).also { instance = it }
        }
    }
}
