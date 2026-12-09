package com.lillystone.under30.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** Wikipedia summary used for the photo and the "About" text on a destination. */
data class Wiki(val extract: String, val image: String?, val pageUrl: String?)

class Repo private constructor(private val ctx: Context) {
    private val cacheFile = File(ctx.filesDir, "deals.json")
    private val _feed = MutableStateFlow<Feed?>(null)
    val feed: StateFlow<Feed?> = _feed
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val wikiCache = ConcurrentHashMap<String, Wiki>()
    private val prefs = Prefs(ctx)
    private val _tier = MutableStateFlow(prefs.tier)
    val tier: StateFlow<Int> = _tier
    private val _excluded = MutableStateFlow(prefs.excluded)
    val excluded: StateFlow<Set<String>> = _excluded

    fun setTier(t: Int) { _tier.value = t; prefs.tier = t }
    fun setExcluded(s: Set<String>) { _excluded.value = s; prefs.excluded = s }

    init {
        loadLocal()
    }

    private fun loadLocal() {
        val text = runCatching { if (cacheFile.exists()) cacheFile.readText() else null }.getOrNull()
            ?: runCatching { ctx.assets.open("deals.json").bufferedReader().use { it.readText() } }.getOrNull()
        _feed.value = text?.let { runCatching { FeedParser.parse(it) }.getOrNull() }
    }

    /** Downloads the latest deals list. Returns null and keeps the saved list if offline. */
    suspend fun refresh(): Feed? = withContext(Dispatchers.IO) {
        _loading.value = true
        try {
            val text = get("$FEED_URL?t=${System.currentTimeMillis() / 300_000}")
            val feed = FeedParser.parse(text)
            cacheFile.writeText(text)
            _feed.value = feed
            _error.value = null
            feed
        } catch (e: Exception) {
            _error.value = "Couldn't reach the deals feed. Showing saved deals."
            null
        } finally {
            _loading.value = false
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
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val FEED_URL = "https://raw.githubusercontent.com/lillystoneadam-cpu/WiFi-Opt/under30-flights/flights/data/deals.json"
        const val USER_AGENT = "Under30Flights/1.0 (Android app; github.com/lillystoneadam-cpu/WiFi-Opt)"

        @Volatile private var instance: Repo? = null
        fun get(ctx: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(ctx.applicationContext).also { instance = it }
        }
    }
}
