package com.lillystone.under30.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/** Length-of-stay choices for return trips. "" means any length. */
object Nights {
    val OPTIONS = listOf("", "2-3", "3-5", "6-8", "12-16")

    fun label(k: String): String = when (k) {
        "2-3" -> "2–3 nights"
        "3-5" -> "3–5 nights"
        "6-8" -> "About a week"
        "12-16" -> "About 2 weeks"
        else -> "Any nights"
    }

    fun range(k: String): IntRange? {
        val p = k.split('-').mapNotNull { it.toIntOrNull() }
        return if (p.size == 2) p[0]..p[1] else null
    }

    /** One-way deals always pass; a return must have a stay inside the chosen range. */
    fun ok(d: Deal, k: String): Boolean {
        if (!d.isReturn) return true
        val r = range(k) ?: return true
        return d.nights?.let { it in r } ?: false
    }
}

/** The filter choices a live scan runs with. */
data class ScanFilter(
    val isReturn: Boolean,
    val nights: String,
    val from: String,
    val to: String,
    val max: Int,
    val excluded: Set<String>,
    val dates: DatePick = DatePick(),
) {
    fun matches(d: Deal): Boolean =
        d.isReturn == isReturn && Match.from(d.from, from) && Match.to(d, to) && dates.ok(d) &&
            (dates.fixesStay(isReturn) || Nights.ok(d, nights)) &&
            d.price > 0 && d.price <= max && d.cc !in excluded
}

/** Where a live scan has got to. [message] is the result line once it has finished. */
data class ScanState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val message: String? = null)

/**
 * Live fares from Ryanair's public fare finder: the cheapest fare to each destination, in pounds,
 * for one departure airport at a time. It needs no account or key. Other airlines have no open equivalent,
 * so the Deals tab offers Skyscanner and Google Flights with the same filters.
 */
object Scan {
    /** UK airports asked when the choice is "any UK airport". One with no Ryanair flights just answers with nothing. */
    private val UK = listOf(
        "BRS", "BHX", "MAN", "STN", "LTN", "LGW", "SEN", "EDI", "GLA", "PIK", "LPL", "EMA", "LBA", "NCL",
        "BFS", "LDY", "CWL", "EXT", "BOH", "SOU", "NQY", "NWI", "MME", "ABZ", "INV",
    )

    fun airports(from: String): List<String> = when (from) {
        "ALL", "UK" -> UK
        "LON" -> UK.filter { it in Match.LONDON }
        else -> listOf(from.uppercase())
    }

    /** Return searches answer with at most this many destinations, and ignore any request for a second page. */
    const val RETURN_LIMIT = 20

    /**
     * Address for one request. [country] (ISO-2) or [dest] (airport code) narrow it further;
     * [asReturn] false on a return filter lists the airport's outbound fares.
     */
    fun url(airport: String, f: ScanFilter, today: LocalDate, country: String? = null, dest: String? = null, asReturn: Boolean = f.isReturn): String {
        val last = today.plusMonths(10)
        val out = f.dates.out(f.isReturn) ?: today..last
        val back = f.dates.back(f.isReturn) ?: out.start..last
        val stay = f.dates.stay()?.takeIf { f.dates.fixesStay(f.isReturn) } ?: Nights.range(f.nights) ?: 1..30
        fun day(d: LocalDate) = d.coerceIn(today, last)
        return buildString {
            append("https://services-api.ryanair.com/farfnd/v4/")
            append(if (asReturn) "roundTripFares" else "oneWayFares")
            append("?departureAirportIataCode=$airport&outboundDepartureDateFrom=${day(out.start)}&outboundDepartureDateTo=${day(out.endInclusive)}")
            if (asReturn) {
                append("&inboundDepartureDateFrom=${day(back.start)}&inboundDepartureDateTo=${day(back.endInclusive)}&durationFrom=${stay.first}&durationTo=${stay.last}")
            }
            val cc = country ?: f.to.takeIf { it.startsWith("C:") }?.substring(2)
            if (dest != null) append("&arrivalAirportIataCode=$dest") else if (cc != null) append("&arrivalCountryCode=${cc.lowercase()}")
            append("&currency=GBP&priceValueTo=${f.max}&limit=${if (asReturn) RETURN_LIMIT else 500}")
        }
    }

    /** What one departure airport answered. [reached]: at least one request worked. [complete]: all of them did. */
    class Answer(val fares: JSONArray, val reached: Boolean, val complete: Boolean)

    /**
     * Every matching destination from one airport. One way takes a single request. Returns are capped per request,
     * so busy airports are asked country by country, then once more for each destination the cap left out.
     * [get] returns the response text, or null if the request failed.
     */
    suspend fun search(airport: String, f: ScanFilter, today: LocalDate, get: suspend (String) -> String?): Answer = coroutineScope {
        val outText = get(url(airport, f, today, asReturn = false)) ?: return@coroutineScope Answer(JSONArray(), false, false)
        val out = parse(outText, false, today)
        if (!f.isReturn || out.length() == 0) return@coroutineScope Answer(out, true, true)

        val places = (0 until out.length()).map { out.getJSONObject(it) }.map { it.getString("to") to it.getString("cc") }
            .filter { (_, cc) -> cc !in f.excluded && (!f.to.startsWith("R:") || World.region(cc) == f.to.substring(2)) }
        val all = JSONArray()
        var complete = true

        /** Runs one return request; gives the destinations it covered, or null if it failed. */
        suspend fun ask(country: String?, dest: String?, expected: Set<String>): Set<String>? {
            val text = get(url(airport, f, today, country, dest)) ?: return null
            val a = parse(text, true, today)
            val got = (0 until a.length()).map { a.getJSONObject(it) }
            synchronized(all) { got.forEach { all.put(it) } }
            // With no further page, a destination that is missing simply has no fare that fits.
            return if (JSONObject(text).isNull("nextPage")) expected else got.map { it.getString("to") }.toSet()
        }

        val groups: List<Pair<String?, Set<String>>> =
            if (places.size <= RETURN_LIMIT && places.size == out.length()) listOf(null to places.map { it.first }.toSet())
            else places.groupBy({ it.second }, { it.first }).map { (cc, codes) -> cc to codes.toSet() }
        groups.map { (cc, codes) ->
            async {
                val covered = ask(cc, null, codes)
                if (covered == null) false
                else (codes - covered).map { d -> async { ask(null, d, setOf(d)) != null } }.awaitAll().all { it }
            }
        }.awaitAll().forEach { if (!it) complete = false }
        Answer(all, true, complete)
    }

    /** Turns one answer into deals in the same JSON shape as the deals feed. Only prices quoted in pounds are kept. */
    fun parse(text: String, isReturn: Boolean, today: LocalDate): JSONArray {
        val out = JSONArray()
        val fares = JSONObject(text).optJSONArray("fares") ?: return out
        for (i in 0 until fares.length()) {
            val o = fares.optJSONObject(i) ?: continue
            val go = o.optJSONObject("outbound") ?: continue
            val back = o.optJSONObject("inbound")
            if (isReturn && back == null) continue
            val price = o.optJSONObject("summary")?.optJSONObject("price") ?: continue
            if (price.optString("currencyCode") != "GBP") continue
            val dep = go.optJSONObject("departureAirport") ?: continue
            val arr = go.optJSONObject("arrivalAirport") ?: continue
            val from = dep.optString("iataCode")
            val to = arr.optString("iataCode")
            val date = go.optString("departureDate").take(10)
            val ret = if (isReturn) back!!.optString("departureDate").take(10) else ""
            if (from.length != 3 || to.length != 3 || date.length != 10 || (isReturn && ret.length != 10)) continue
            val city = arr.optJSONObject("city")
            out.put(
                JSONObject()
                    .put("id", "scan-$from-$to-$date${if (isReturn) "-rt-$ret" else ""}".lowercase())
                    .put("trip", if (isReturn) "return" else "oneway")
                    .put("from", from).put("fromName", dep.optString("name"))
                    .put("to", to).put("city", city?.optString("name").orEmpty().ifBlank { arr.optString("name") })
                    .put("country", arr.optString("countryName")).put("cc", city?.optString("countryCode").orEmpty().uppercase())
                    .put("price", price.optDouble("value", 0.0)).put("airline", "Ryanair")
                    .put("date", date).put("returnDate", ret)
                    .put("source", "Ryanair").put("sourceUrl", bookingUrl(from, to, date, ret))
                    .put("foundAt", today.toString()),
            )
        }
        return out
    }

    private fun bookingUrl(from: String, to: String, date: String, ret: String): String =
        "https://www.ryanair.com/gb/en/trip/flights/select?adults=1&teens=0&children=0&infants=0&dateOut=$date&dateIn=$ret" +
            "&isConnectedFlight=false&discount=0&isReturn=${ret.isNotBlank()}&promoCode=&originIata=$from&destinationIata=$to"

    class HttpError(val code: Int) : Exception("HTTP $code")

    fun fetch(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", Repo.USER_AGENT)
        try {
            if (c.responseCode !in 200..299) throw HttpError(c.responseCode)
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Copies the destination guide from the daily list on to a scanned fare going to the same airport. */
    fun withGuide(d: Deal, guides: Map<String, Deal>): Deal {
        val g = guides[d.to] ?: return d
        return d.copy(
            scene = g.scene, hue = g.hue, lang = g.lang, currency = g.currency, transfer = g.transfer, fact = g.fact, things = g.things,
            flight = if (g.from == d.from) g.flight else d.flight, lat = g.lat, lon = g.lon,
        )
    }

    /**
     * Daily deals plus scanned ones. A scanned Ryanair fare replaces a listed Ryanair fare for the same flights,
     * because its price is newer.
     */
    fun merge(base: Feed?, scanned: List<Deal>): Feed? {
        if (scanned.isEmpty()) return base
        val listed = base?.deals.orEmpty()
        val guides = listed.filter { it.fact.isNotBlank() }.associateBy { it.to }
        fun key(d: Deal) = listOf(d.isReturn, d.from, d.to, d.date, d.returnDate)
        val fresh = scanned.map(::key).toSet()
        val kept = listed.filterNot { it.date != null && it.airline.contains("Ryanair", true) && key(it) in fresh }
        return Feed(base?.updated, kept + scanned.map { withGuide(it, guides) })
    }
}
