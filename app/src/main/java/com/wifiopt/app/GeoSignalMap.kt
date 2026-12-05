package com.wifiopt.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One reading pinned to where the phone was (GPS), for the street-map heat map. */
data class GeoReading(
    val lat: Double,
    val lon: Double,
    /** GPS accuracy radius in metres. */
    val accuracy: Float,
    val wifi: Int?,
    val ssid: String?,
    val lte: Int?,
    val nr: Int?,
    val time: Long = System.currentTimeMillis(),
) {
    fun value(layer: MapLayer): Int? = when (layer) {
        MapLayer.WIFI -> wifi
        MapLayer.LTE -> lte
        MapLayer.NR -> nr
    }
}

/** How a reading rates on a layer. */
enum class Coverage(val label: String) { STRONG("Strong"), OK("OK"), WEAK("Weak"), NONE("No signal") }

object GeoMath {
    private const val EARTH_M = 6_371_000.0

    /** Distance in metres between two points (haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_M * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Metres covered by one screen pixel at [lat] and web-map zoom [zoom]. */
    fun metresPerPixel(lat: Double, zoom: Double): Double =
        156_543.03392 * cos(Math.toRadians(lat)) / 2.0.pow(zoom)

    fun coverage(dbm: Int?, layer: MapLayer): Coverage {
        if (dbm == null) return Coverage.NONE
        val t = SignalMapMath.normalise(dbm.toDouble(), layer)
        return when {
            t >= 0.6f -> Coverage.STRONG
            t >= 0.35f -> Coverage.OK
            else -> Coverage.WEAK
        }
    }

    /** 0 = weak (red) → yellow → 1 = strong (green), as an ARGB int with the given alpha. */
    fun heatArgb(t: Float, alpha: Int = 255): Int {
        val (r, g, b) = if (t < 0.5f) {
            val k = t * 2f
            Triple(lerp(0xD3, 0xFB, k), lerp(0x2F, 0xC0, k), lerp(0x2F, 0x2D, k))
        } else {
            val k = (t - 0.5f) * 2f
            Triple(lerp(0xFB, 0x2E, k), lerp(0xC0, 0x7D, k), lerp(0x2D, 0x32, k))
        }
        return (alpha.coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun lerp(a: Int, b: Int, t: Float) = (a + (b - a) * t.coerceIn(0f, 1f)).toInt()

    /** Walking distance along the readings in time order, in metres. */
    fun pathLength(readings: List<GeoReading>): Double =
        readings.sortedBy { it.time }.zipWithNext { a, b -> distance(a.lat, a.lon, b.lat, b.lon) }
            .filter { it < 500 } // gaps between separate sessions are not walked
            .sum()

    /**
     * Weak spots: weak readings grouped into areas (readings within [joinMetres] of each other),
     * worst first. Each area is reported by its centre, size and weakest value.
     */
    fun weakAreas(readings: List<GeoReading>, layer: MapLayer, joinMetres: Double = 25.0): List<WeakArea> {
        val weak = readings.filter { coverage(it.value(layer), layer) == Coverage.WEAK }
        val groups = mutableListOf<MutableList<GeoReading>>()
        for (r in weak) {
            val g = groups.firstOrNull { grp -> grp.any { distance(it.lat, it.lon, r.lat, r.lon) <= joinMetres } }
            if (g != null) g += r else groups += mutableListOf(r)
        }
        return groups.map { g ->
            WeakArea(g.map { it.lat }.average(), g.map { it.lon }.average(), g.size, g.minOf { it.value(layer)!! })
        }.sortedBy { it.worst }
    }

    fun summary(readings: List<GeoReading>, layer: MapLayer): String {
        val with = readings.filter { it.value(layer) != null }
        if (readings.isEmpty()) return "No readings yet. Tap Record here, or turn on Auto and walk around."
        if (with.isEmpty()) return "${readings.size} readings, but none had a ${layer.label} signal."
        val byCov = with.groupingBy { coverage(it.value(layer), layer) }.eachCount()
        fun pct(c: Coverage) = (100.0 * (byCov[c] ?: 0) / with.size).toInt()
        val avg = with.map { it.value(layer)!! }.average().toInt()
        val walked = pathLength(readings)
        return buildString {
            append("${with.size} ${layer.label} readings")
            if (walked >= 20) append(" over ${if (walked >= 1000) "%.1f km".format(walked / 1000) else "${walked.toInt()} m"}")
            append(". Average $avg dBm. ")
            append("Strong ${pct(Coverage.STRONG)}% · OK ${pct(Coverage.OK)}% · Weak ${pct(Coverage.WEAK)}%.")
            val none = readings.size - with.size
            if (none > 0) append(" $none reading(s) had no ${layer.label} signal at all.")
        }
    }
}

data class WeakArea(val lat: Double, val lon: Double, val readings: Int, val worst: Int)

/** Saves street-map readings on the phone, and exports them for other apps. */
class GeoSignalStore(private val context: Context) {
    private val file = File(context.filesDir, "geo_signal_map.json")

    fun load(): List<GeoReading> = try {
        if (!file.exists()) emptyList() else fromJson(file.readText())
    } catch (e: Exception) {
        emptyList()
    }

    fun save(readings: List<GeoReading>) {
        runCatching { file.writeText(toJson(readings)) }
    }

    companion object {
        fun toJson(readings: List<GeoReading>): String {
            val arr = JSONArray()
            readings.forEach { r ->
                arr.put(JSONObject().apply {
                    put("lat", r.lat); put("lon", r.lon); put("acc", r.accuracy.toDouble()); put("t", r.time)
                    r.wifi?.let { put("wifi", it) }; r.ssid?.let { put("ssid", it) }
                    r.lte?.let { put("lte", it) }; r.nr?.let { put("nr", it) }
                })
            }
            return arr.toString()
        }

        fun fromJson(text: String): List<GeoReading> {
            val arr = JSONArray(text)
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                GeoReading(
                    lat = o.getDouble("lat"), lon = o.getDouble("lon"), accuracy = o.optDouble("acc", 0.0).toFloat(),
                    wifi = if (o.has("wifi")) o.getInt("wifi") else null,
                    ssid = if (o.has("ssid")) o.getString("ssid") else null,
                    lte = if (o.has("lte")) o.getInt("lte") else null,
                    nr = if (o.has("nr")) o.getInt("nr") else null,
                    time = o.optLong("t"),
                )
            }
        }

        /** GeoJSON (opens in Google Earth, QGIS, geojson.io …). */
        fun toGeoJson(readings: List<GeoReading>): String {
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.UK)
            val features = JSONArray()
            readings.forEach { r ->
                features.put(JSONObject().apply {
                    put("type", "Feature")
                    put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(r.lon).put(r.lat)))
                    put("properties", JSONObject().apply {
                        put("time", iso.format(Date(r.time))); put("accuracy_m", r.accuracy.toDouble())
                        r.wifi?.let { put("wifi_dbm", it) }; r.ssid?.let { put("wifi_ssid", it) }
                        r.lte?.let { put("lte_dbm", it) }; r.nr?.let { put("nr_dbm", it) }
                    })
                })
            }
            return JSONObject().put("type", "FeatureCollection").put("features", features).toString(2)
        }

        fun toCsv(readings: List<GeoReading>): String = buildString {
            val iso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.UK)
            appendLine("time,latitude,longitude,accuracy_m,wifi_dbm,wifi_ssid,lte_dbm,nr_dbm")
            readings.forEach { r ->
                val ssid = r.ssid?.replace("\"", "\"\"")?.let { "\"$it\"" } ?: ""
                appendLine("${iso.format(Date(r.time))},${r.lat},${r.lon},${r.accuracy},${r.wifi ?: ""},$ssid,${r.lte ?: ""},${r.nr ?: ""}")
            }
        }
    }
}
