package com.lillystone.under30.data

import android.content.Context
import org.json.JSONArray
import java.text.Normalizer

data class AirportInfo(val code: String, val city: String, val cc: String, val lat: Double, val lon: Double)
data class CountryInfo(val cc: String, val name: String, val region: String = "")

/** A search result: an airport or a whole country. */
sealed class PlaceHit {
    data class Airport(val a: AirportInfo) : PlaceHit()
    data class Country(val c: CountryInfo) : PlaceHit()
}

/** Every country in the world and the main airports of almost all of them, bundled with the app. */
object World {
    @Volatile private var loaded = false
    var airports: List<AirportInfo> = emptyList(); private set
    var countries: List<CountryInfo> = emptyList(); private set
    private var byCode: Map<String, AirportInfo> = emptyMap()
    private var names: Map<String, String> = emptyMap()
    private var regions: Map<String, String> = emptyMap()

    /** World regions, in the order shown in the app. */
    val REGIONS = listOf("Europe", "Africa", "Middle East", "Asia", "North America", "Caribbean & Central America", "South America", "Oceania")
    fun region(cc: String): String = regions[cc.uppercase()] ?: ""
    /** Every airport in the UK, Channel Islands and Isle of Man. */
    fun ukAirports(): List<AirportInfo> = airports.filter { it.cc in Match.UK_CC }

    fun init(ctx: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val a = JSONArray(ctx.assets.open("airports.json").bufferedReader().use { it.readText() })
                airports = (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    AirportInfo(o.getString("code"), o.getString("city"), o.getString("cc"), o.getDouble("lat"), o.getDouble("lon"))
                }
                val c = JSONArray(ctx.assets.open("countries.json").bufferedReader().use { it.readText() })
                countries = (0 until c.length()).map { i -> c.getJSONObject(i).let { CountryInfo(it.getString("cc"), it.getString("name"), it.optString("region")) } }
                byCode = airports.associateBy { it.code }
                names = countries.associate { it.cc to it.name }
                regions = countries.associate { it.cc to it.region }
            }
            loaded = true
        }
    }

    fun airport(code: String): AirportInfo? = byCode[code.uppercase()]
    fun countryName(cc: String): String? = names[cc.uppercase()]
    fun airportsIn(cc: String): List<AirportInfo> = airports.filter { it.cc == cc }

    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    /** Airports and countries matching what was typed: code, city or country name. */
    fun search(query: String, includeCountries: Boolean, limit: Int = 60): List<PlaceHit> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        val countryHits = if (includeCountries) countries.filter {
            fold(it.name).startsWith(q) || fold(it.name).contains(" $q") || it.cc.equals(q, true)
        }.map { PlaceHit.Country(it) } else emptyList()
        val scored = airports.mapNotNull { a ->
            val city = fold(a.city)
            val country = fold(names[a.cc] ?: "")
            val score = when {
                a.code.equals(q, true) -> 0
                city.startsWith(q) -> 1
                city.contains(q) -> 2
                country.startsWith(q) -> 3
                else -> -1
            }
            if (score < 0) null else score to a
        }.sortedWith(compareBy({ it.first }, { it.second.city })).map { PlaceHit.Airport(it.second) }
        return (countryHits.take(8) + scored).take(limit)
    }
}
