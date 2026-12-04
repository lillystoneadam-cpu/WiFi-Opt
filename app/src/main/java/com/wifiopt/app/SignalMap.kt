package com.wifiopt.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt

enum class MapLayer(val label: String, val strong: Int, val weak: Int) {
    // dBm values treated as "full green" and "full red" for each kind of signal.
    WIFI("WiFi", -45, -85),
    LTE("4G", -80, -118),
    NR("5G", -80, -118),
}

/** One spot the user stood at and tapped, with the signals measured there. Coordinates are 0..1. */
data class MapPoint(
    val x: Float,
    val y: Float,
    val wifi: Int?,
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

object SignalMapMath {
    /**
     * Inverse-distance-weighted estimate of the signal at (x, y), from the measured points.
     * Returns null if there's no data for this layer. Areas far from any measurement fade
     * out (see [confidence]) rather than being guessed.
     */
    fun estimate(points: List<MapPoint>, layer: MapLayer, x: Float, y: Float): Double? {
        var num = 0.0
        var den = 0.0
        for (p in points) {
            val v = p.value(layer) ?: continue
            val dx = (p.x - x).toDouble()
            val dy = (p.y - y).toDouble()
            val d2 = dx * dx + dy * dy
            if (d2 < 1e-6) return v.toDouble()
            val w = 1.0 / (d2 * d2) // power 4: keeps each measurement's own area distinct
            num += w * v
            den += w
        }
        return if (den == 0.0) null else num / den
    }

    /** 1 near a measurement, falling to 0 at about a quarter of the map away. */
    fun confidence(points: List<MapPoint>, layer: MapLayer, x: Float, y: Float): Float {
        var nearest = Double.MAX_VALUE
        for (p in points) {
            if (p.value(layer) == null) continue
            val dx = (p.x - x).toDouble(); val dy = (p.y - y).toDouble()
            nearest = minOf(nearest, sqrt(dx * dx + dy * dy))
        }
        if (nearest == Double.MAX_VALUE) return 0f
        return (1.0 - (nearest / 0.28)).coerceIn(0.0, 1.0).toFloat()
    }

    /** 0 = weak (red), 1 = strong (green). */
    fun normalise(dbm: Double, layer: MapLayer): Float =
        ((dbm - layer.weak) / (layer.strong - layer.weak)).coerceIn(0.0, 1.0).toFloat()

    /** Short written summary of the map for one layer. */
    fun summary(points: List<MapPoint>, layer: MapLayer): String {
        val withValue = points.filter { it.value(layer) != null }
        if (withValue.isEmpty()) return "No ${layer.label} readings yet."
        val best = withValue.maxBy { it.value(layer)!! }
        val worst = withValue.minBy { it.value(layer)!! }
        val avg = withValue.map { it.value(layer)!! }.average()
        val weakCount = withValue.count { normalise(it.value(layer)!!.toDouble(), layer) < 0.35f }
        return buildString {
            append("${withValue.size} spots measured. Average ${avg.toInt()} dBm. ")
            append("Strongest ${best.value(layer)} dBm, weakest ${worst.value(layer)} dBm. ")
            if (weakCount > 0) append("$weakCount spot(s) are in the weak (red) range. ")
            if (layer == MapLayer.WIFI && weakCount > 0)
                append("Move the router towards the red area, or add a mesh node/extender halfway between the router and it.")
            if (layer != MapLayer.WIFI && weakCount > 0)
                append("For calls in red areas, turn on WiFi Calling. Mobile signal is usually best near windows facing the mast.")
        }
    }
}

/** Saves the map on the phone (no cloud). */
class SignalMapStore(context: Context) {
    private val prefs = context.getSharedPreferences("signal_map", Context.MODE_PRIVATE)

    fun load(): List<MapPoint> {
        val raw = prefs.getString("points", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                MapPoint(
                    x = o.getDouble("x").toFloat(), y = o.getDouble("y").toFloat(),
                    wifi = o.optIntOrNull("wifi"), lte = o.optIntOrNull("lte"), nr = o.optIntOrNull("nr"),
                    time = o.optLong("t"),
                )
            }
        } catch (e: Exception) { emptyList() }
    }

    fun save(points: List<MapPoint>) {
        val arr = JSONArray()
        points.forEach { p ->
            arr.put(JSONObject().apply {
                put("x", p.x.toDouble()); put("y", p.y.toDouble()); put("t", p.time)
                p.wifi?.let { put("wifi", it) }; p.lte?.let { put("lte", it) }; p.nr?.let { put("nr", it) }
            })
        }
        prefs.edit().putString("points", arr.toString()).apply()
    }

    private fun JSONObject.optIntOrNull(key: String): Int? = if (has(key)) getInt(key) else null
}
