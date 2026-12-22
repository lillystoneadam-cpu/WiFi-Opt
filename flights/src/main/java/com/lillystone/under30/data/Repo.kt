package com.lillystone.under30.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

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

    /** Fares found with Scan now, kept on the phone in the same format as the deals list. */
    private val scanFile = File(ctx.filesDir, "scan.json")
    @Volatile private var base: Feed? = pickNewer(bundled, runCatching { FeedParser.parse(cacheFile.readText()) }.getOrNull())
    @Volatile private var scanned: List<Deal> = loadScan()

    private val _feed = MutableStateFlow(Scan.merge(base, scanned))
    val feed: StateFlow<Feed?> = _feed
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _lastRefresh = MutableStateFlow(0L)
    val lastRefresh: StateFlow<Long> = _lastRefresh

    // Shared filter choices.
    private val _isReturn = MutableStateFlow(prefs.trip == "return")
    val isReturn: StateFlow<Boolean> = _isReturn
    private val _nights = MutableStateFlow(prefs.nights)
    val nights: StateFlow<String> = _nights
    private val _dates = MutableStateFlow(DatePick.load(prefs.dates, LocalDate.now()))
    val dates: StateFlow<DatePick> = _dates
    private val _tier = MutableStateFlow(savedTier(_isReturn.value))
    val tier: StateFlow<Int> = _tier
    private val _excluded = MutableStateFlow(prefs.excluded)
    val excluded: StateFlow<Set<String>> = _excluded
    private val _from = MutableStateFlow(prefs.filterFrom)
    val from: StateFlow<String> = _from
    private val _to = MutableStateFlow(prefs.filterTo)
    val to: StateFlow<String> = _to
    private val _sort = MutableStateFlow(prefs.sort)
    val sort: StateFlow<String> = _sort
    private val _max = MutableStateFlow(_tier.value)
    val max: StateFlow<Int> = _max

    private var scanJob: Job? = null
    private val _scan = MutableStateFlow(ScanState())
    val scan: StateFlow<ScanState> = _scan

    fun setTier(t: Int) {
        if (t == _tier.value) return
        _tier.value = t; _max.value = t
        if (_isReturn.value) prefs.tierReturn = t else prefs.tier = t
        filtersChanged()
    }

    /** One way and Return each remember their own price band. */
    fun setReturn(r: Boolean) {
        if (r == _isReturn.value) return
        val t = savedTier(r)
        _isReturn.value = r; prefs.trip = if (r) "return" else "oneway"
        _tier.value = t; _max.value = t
        filtersChanged()
    }
    fun setNights(n: String) {
        if (n == _nights.value) return
        _nights.value = n; prefs.nights = n
        filtersChanged()
    }
    fun setDates(d: DatePick) {
        if (d == _dates.value) return
        _dates.value = d; prefs.dates = d.save()
        filtersChanged()
    }
    private fun savedTier(r: Boolean): Int = FeedParser.tiers(r).let { list ->
        (if (r) prefs.tierReturn else prefs.tier).takeIf { it in list } ?: list.first()
    }

    private fun filtersChanged() {
        clearScan()
        autoRefresh()
    }
    fun setExcluded(s: Set<String>) { _excluded.value = s; prefs.excluded = s; filtersChanged() }
    fun setFrom(f: String) {
        if (f == _from.value) return
        _from.value = f; prefs.filterFrom = f
        filtersChanged()
    }
    fun setTo(t: String) {
        if (t == _to.value) return
        _to.value = t; prefs.filterTo = t
        filtersChanged()
    }
    fun setSort(s: String) { _sort.value = s; prefs.sort = s }
    fun setMax(m: Int) {
        val v = m.coerceIn(10, _tier.value)
        if (v == _max.value) return
        _max.value = v
        clearScan()
    }

    /** Deals that pass every current filter. */
    fun visible(feed: Feed?, tier: Int, excluded: Set<String>, from: String, to: String,
        isReturn: Boolean, nights: String, max: Int = tier, dates: DatePick = DatePick()): List<Deal> =
        feed?.deals.orEmpty().filter {
            FeedParser.isLive(it, minOf(tier, max), excluded) && it.isReturn == isReturn && dates.ok(it) &&
                (dates.fixesStay(isReturn) || Nights.ok(it, nights)) &&
                Match.from(it.from, from) && Match.to(it, to)
        }

    /** Live deals for the current trip type, for the counts next to countries and airports. */
    fun countable(feed: Feed?, isReturn: Boolean): List<Deal> =
        feed?.deals.orEmpty().filter { it.isReturn == isReturn && FeedParser.isLive(it) }

    // ---------- Scan now ----------

    fun currentFilter() = ScanFilter(_isReturn.value, _nights.value, _from.value, _to.value, minOf(_tier.value, _max.value), _excluded.value, _dates.value)

    /** Searches live fares with the current filters and adds what it finds to every tab. */
    fun scanNow() {
        if (_scan.value.running) return
        val f = currentFilter()
        val codes = Scan.airports(f.from)
        _scan.value = ScanState(running = true, total = codes.size)
        scanJob = scope.launch {
            val today = LocalDate.now()
            val gate = Semaphore(6)
            val refused = AtomicBoolean(false)
            // One request, a few at a time. If the service says to slow down, the rest of the scan is dropped.
            suspend fun ask(url: String): String? = gate.withPermit {
                currentCoroutineContext().ensureActive()
                if (refused.get()) return@withPermit null
                try {
                    Scan.fetch(url)
                } catch (e: Exception) {
                    if (e is Scan.HttpError && e.code in setOf(403, 429)) refused.set(true)
                    Log.w("FlightsUnder", "Scan request failed: ${e.message}")
                    null
                }
            }
            val answers: List<Pair<String, Scan.Answer>> = coroutineScope {
                codes.map { code ->
                    async {
                        val a = Scan.search(code, f, today, ::ask)
                        ensureActive()
                        _scan.update { it.copy(done = it.done + 1) }
                        code to a
                    }
                }.awaitAll()
            }
            if (answers.none { it.second.reached }) {
                _scan.value = ScanState(
                    message = if (refused.get()) "Ryanair's fare search is turning requests away just now. Try again later, or check other airlines:"
                    else "Couldn't reach the live fares. Check your connection and try again.",
                )
                return@launch
            }
            val ok = answers.filter { it.second.complete }.map { it.first }.toSet()
            val all = JSONArray()
            answers.forEach { (_, a) -> for (i in 0 until a.fares.length()) all.put(a.fares.get(i)) }
            val found = FeedParser.parse(JSONObject().put("deals", all).toString()).deals
                .filter { f.matches(it) && FeedParser.isLive(it) }.distinctBy { it.id }
            ensureActive()
            // These answers replace earlier finds for the same filters, so sold-out fares drop off.
            scanned = scanned.filterNot { it.from in ok && f.matches(it) } + found
            scanned = scanned.asReversed().distinctBy { it.id }.asReversed()
            saveScan(all)
            publish()
            val missed = codes.size - ok.size
            val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            val extra = if (missed > 0) " $missed airport${if (missed == 1) " was" else "s were"} only partly checked." else ""
            _scan.value = ScanState(
                message = if (found.isEmpty()) "No live Ryanair fares match these filters right now.$extra Try a higher price${if (f.dates.isSet) " or nearby dates" else ""}, or check other airlines:"
                else "Found ${found.size} live Ryanair fare${if (found.size == 1) "" else "s"} at $time.$extra Check other airlines too:",
            )
        }
    }

    fun clearScan() {
        scanJob?.cancel()
        _scan.value = ScanState()
    }

    private fun publish() { _feed.value = Scan.merge(base, scanned) }

    private fun readScan(): List<JSONObject> = runCatching {
        val a = JSONObject(scanFile.readText()).getJSONArray("deals")
        (0 until a.length()).map { a.getJSONObject(it) }
    }.getOrDefault(emptyList())

    /** Fares go stale quickly, so finds are dropped after two days. */
    private fun loadScan(): List<Deal> {
        val oldest = LocalDate.now().minusDays(2)
        return runCatching { FeedParser.parse(scanFile.readText()).deals }.getOrDefault(emptyList())
            .filter { it.foundAt != null && !it.foundAt.isBefore(oldest) }
    }

    private fun saveScan(raw: JSONArray) {
        val ids = scanned.map { it.id }.toSet()
        val byId = LinkedHashMap<String, JSONObject>()
        readScan().forEach { byId[it.optString("id")] = it }
        for (i in 0 until raw.length()) raw.getJSONObject(i).let { byId[it.optString("id")] = it }
        runCatching { scanFile.writeText(JSONObject().put("deals", JSONArray(byId.values.filter { it.optString("id") in ids })).toString()) }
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
                val best = pickNewer(base, fresh)
                if (best === fresh) cacheFile.writeText(text)
                base = best
                publish()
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
        const val USER_AGENT = "FlightsUnder/1.6 (Android app; github.com/lillystoneadam-cpu/WiFi-Opt)"

        @Volatile private var instance: Repo? = null
        fun get(ctx: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(ctx.applicationContext).also { instance = it }
        }
    }
}
