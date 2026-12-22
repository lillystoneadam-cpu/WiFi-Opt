package com.lillystone.under30.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class Deal(
    val id: String,
    val from: String,
    val fromName: String,
    val to: String,
    val city: String,
    val country: String,
    val cc: String,
    val price: Double,
    val airline: String,
    val date: LocalDate?,
    val source: String,
    val sourceUrl: String,
    val foundAt: LocalDate?,
    val scene: String,
    val hue: Float,
    val lang: String,
    val currency: String,
    val flight: String,
    val weather: String,
    val transfer: String,
    val fact: String,
    val things: List<String>,
    val expired: Boolean,
    val lat: Double? = null,
    val lon: Double? = null,
    val isReturn: Boolean = false,
    val returnDate: LocalDate? = null,
) {
    /** Nights away on a return trip, when both dates are known. */
    val nights: Int? get() = if (date != null && returnDate != null) ChronoUnit.DAYS.between(date, returnDate).toInt() else null
}

data class Feed(val updated: LocalDate?, val deals: List<Deal>)

/** Departure groups shown as filters. London covers every London airport. */
data class Airport(val code: String, val name: String, val codes: Set<String>)

val AIRPORTS = listOf(
    Airport("BRS", "Bristol", setOf("BRS")),
    Airport("BHX", "Birmingham", setOf("BHX")),
    Airport("LON", "London", setOf("LHR", "LGW", "STN", "LTN", "SEN", "LCY")),
)

fun airportGroupOf(code: String): String =
    AIRPORTS.firstOrNull { code.uppercase() in it.codes }?.code ?: code.uppercase()

object FeedParser {
    /** Highest price shown: one way £100, return £250 (both flights together). */
    const val MAX_ONE_WAY = 100
    const val MAX_RETURN = 250
    val TIERS = listOf(30, 40, 50, 60, 70, 80, 90, 100)
    val RETURN_TIERS = listOf(50, 60, 80, 100, 120, 150, 200, 250)
    fun tiers(isReturn: Boolean) = if (isReturn) RETURN_TIERS else TIERS
    val DEFAULT_EXCLUDED = setOf("GB", "FR")

    fun parse(text: String): Feed {
        val root = JSONObject(text)
        val arr = root.optJSONArray("deals") ?: JSONArray()
        val list = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { o -> runCatching { deal(o) }.getOrNull() }
        }
        return Feed(date(root.optString("updated")), list)
    }

    private fun date(s: String?): LocalDate? =
        s?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.substring(0, 10)) }.getOrNull() }

    private fun deal(o: JSONObject): Deal? {
        val to = o.optString("to")
        val city = o.optString("city")
        if (to.isBlank() || city.isBlank()) return null
        val from = o.optString("from").uppercase()
        val dateStr = o.optString("date")
        val things = o.optJSONArray("things")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()
        return Deal(
            id = o.optString("id").ifBlank { "$from-$to-$dateStr".lowercase() },
            from = from,
            fromName = o.optString("fromName").ifBlank { from },
            to = to.uppercase(),
            city = city,
            country = o.optString("country"),
            cc = o.optString("cc").uppercase().let { if (it == "UK") "GB" else it },
            price = o.optDouble("price", 0.0),
            airline = o.optString("airline").ifBlank { "Various airlines" },
            date = date(dateStr),
            source = o.optString("source"),
            sourceUrl = o.optString("sourceUrl").takeIf { it.startsWith("https://") } ?: "",
            foundAt = date(o.optString("foundAt")),
            scene = o.optString("scene").ifBlank { "city" },
            hue = o.optDouble("hue", 200.0).toFloat(),
            lang = o.optString("lang"),
            currency = o.optString("currency"),
            flight = o.optString("flight"),
            weather = o.optString("weather"),
            transfer = o.optString("transfer"),
            fact = o.optString("fact"),
            things = things,
            expired = o.optString("status") == "expired",
            lat = o.optDouble("lat").takeIf { !it.isNaN() },
            lon = o.optDouble("lon").takeIf { !it.isNaN() },
            isReturn = o.optString("trip") == "return",
            returnDate = date(o.optString("returnDate")),
        )
    }

    /** A deal worth showing today: at or under [max], not in a hidden country, dated within the next 10 months. */
    fun isLive(d: Deal, max: Int = if (d.isReturn) MAX_RETURN else MAX_ONE_WAY, excluded: Set<String> = emptySet(), today: LocalDate = LocalDate.now()): Boolean {
        if (d.expired || d.cc in excluded) return false
        if (d.price <= 0.0 || d.price > max) return false
        val date = d.date ?: return true
        return !date.isBefore(today) && !date.isAfter(today.plusMonths(10))
    }
}
