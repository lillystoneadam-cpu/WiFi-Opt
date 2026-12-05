package com.wifiopt.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoSignalMapTest {
    private fun r(lat: Double, lon: Double, wifi: Int?, t: Long) = GeoReading(lat, lon, 5f, wifi, "Home", null, null, t)

    @Test
    fun distanceIsMetres() {
        // 0.001° of latitude is about 111 m.
        val d = GeoMath.distance(51.0, -2.0, 51.001, -2.0)
        assertEquals(111.2, d, 0.5)
    }

    @Test
    fun coverageBands() {
        assertEquals(Coverage.STRONG, GeoMath.coverage(-50, MapLayer.WIFI))
        assertEquals(Coverage.OK, GeoMath.coverage(-68, MapLayer.WIFI))
        assertEquals(Coverage.WEAK, GeoMath.coverage(-82, MapLayer.WIFI))
        assertEquals(Coverage.NONE, GeoMath.coverage(null, MapLayer.WIFI))
    }

    @Test
    fun weakAreasGroupNearbyReadings() {
        val rs = listOf(
            r(51.0, -2.0, -50, 1),
            r(51.0003, -2.0, -84, 2),   // weak, ~33 m north
            r(51.00032, -2.0, -88, 3),  // weak, 2 m further: same area
            r(51.002, -2.0, -86, 4),    // weak, far away: second area
        )
        val areas = GeoMath.weakAreas(rs, MapLayer.WIFI)
        assertEquals(2, areas.size)
        assertEquals(-88, areas[0].worst)
        assertEquals(2, areas[0].readings)
        assertTrue(GeoMath.pathLength(rs) > 200)
    }

    @Test
    fun heatColoursRunRedToGreen() {
        val red = GeoMath.heatArgb(0f)
        val green = GeoMath.heatArgb(1f)
        assertEquals(0xFFD32F2F.toInt(), red)
        assertEquals(0xFF2E7D32.toInt(), green)
        assertEquals(0, GeoMath.heatArgb(0.5f, 0) ushr 24)
    }
}
