package com.wifiopt.app

import kotlin.math.abs
import kotlin.math.max

enum class Band(val label: String) {
    GHZ_2_4("2.4 GHz"), GHZ_5("5 GHz"), GHZ_6("6 GHz"), UNKNOWN("?")
}

/** A nearby access point, independent of Android classes so the logic can be unit tested. */
data class AccessPoint(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    /** Channel width in MHz (20, 40, 80, 160, 320). */
    val widthMhz: Int = 20,
    /** Centre frequency of the whole (possibly bonded) channel, or 0 if unknown. */
    val centerFreqMhz: Int = 0,
    val security: String = "",
    val standard: String = "",
    /** Raw capability string from Android, e.g. "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS][WPS]". */
    val capabilities: String = "",
) {
    val band: Band get() = bandOf(frequencyMhz)
    val channel: Int get() = channelOf(frequencyMhz)

    /** Frequency range this AP actually occupies. */
    val occupiedRange: IntRange
        get() {
            val centre = if (centerFreqMhz > 0) centerFreqMhz else frequencyMhz
            val half = max(widthMhz, 20) / 2
            return (centre - half)..(centre + half)
        }
}

data class ChannelScore(
    val channel: Int,
    val band: Band,
    /** Higher = more crowded. Roughly "number of strong networks overlapping". */
    val congestion: Double,
    val networks: Int,
    val dfs: Boolean = false,
)

data class Recommendation(
    val band: Band,
    val bestChannel: Int?,
    val currentChannel: Int?,
    val scores: List<ChannelScore>,
    val summary: String,
)

fun bandOf(freq: Int): Band = when (freq) {
    in 2400..2500 -> Band.GHZ_2_4
    in 4900..5899 -> Band.GHZ_5
    in 5925..7125 -> Band.GHZ_6
    else -> Band.UNKNOWN
}

fun channelOf(freq: Int): Int = when {
    freq == 2484 -> 14
    freq in 2412..2472 -> (freq - 2407) / 5
    freq in 4900..5899 -> (freq - 5000) / 5
    freq == 5935 -> 2
    freq in 5950..7125 -> (freq - 5950) / 5
    else -> -1
}

fun freqOf2g(channel: Int): Int = if (channel == 14) 2484 else 2407 + channel * 5
fun freqOf5g(channel: Int): Int = 5000 + channel * 5

/**
 * How much a network "counts" towards congestion, based on how loudly we hear it.
 * -90 dBm and below barely matters, -40 dBm and above counts fully.
 */
fun signalWeight(rssi: Int): Double = ((rssi + 95).coerceIn(0, 55)) / 55.0

/** Human description of signal strength. */
fun signalQuality(rssi: Int): String = when {
    rssi >= -50 -> "Excellent"
    rssi >= -60 -> "Very good"
    rssi >= -67 -> "Good"
    rssi >= -75 -> "Fair"
    rssi >= -82 -> "Weak"
    else -> "Very weak"
}

object ChannelAdvisor {

    /** Non-overlapping 2.4 GHz channels, which are the only sensible choices. */
    val CHANNELS_2G = listOf(1, 6, 11)

    /** 5 GHz channels that need no radar detection (DFS); usable in most countries. */
    val CHANNELS_5G_NON_DFS = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)

    /** 5 GHz DFS channels: often empty, but the router must vacate them if radar is detected. */
    val CHANNELS_5G_DFS = listOf(52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144)

    /**
     * Score 2.4 GHz channels 1-13. A 20 MHz 2.4 GHz signal bleeds into channels up to 4 away,
     * so overlap falls off linearly with channel distance.
     * @param ownSsid networks with this SSID (your own router / mesh) are ignored.
     */
    fun score2g(aps: List<AccessPoint>, ownSsid: String?): List<ChannelScore> {
        val others = aps.filter { it.band == Band.GHZ_2_4 && !isOwn(it, ownSsid) }
        return (1..13).map { ch ->
            var congestion = 0.0
            var count = 0
            for (ap in others) {
                // A 40 MHz 2.4 GHz network spreads about 4 channels further.
                val spread = if (ap.widthMhz >= 40) 8 else 5
                val centreCh = if (ap.centerFreqMhz > 0) channelOf(ap.centerFreqMhz) else ap.channel
                val distance = abs(ch - centreCh)
                val overlap = max(0.0, 1.0 - distance.toDouble() / spread)
                if (overlap > 0) {
                    congestion += overlap * signalWeight(ap.rssi)
                    if (distance == 0 || ap.channel == ch) count++
                }
            }
            ChannelScore(ch, Band.GHZ_2_4, congestion, count)
        }
    }

    /** Score 5 GHz 20 MHz channels, counting any network whose (bonded) range covers them. */
    fun score5g(aps: List<AccessPoint>, ownSsid: String?): List<ChannelScore> {
        val others = aps.filter { it.band == Band.GHZ_5 && !isOwn(it, ownSsid) }
        val dfs = CHANNELS_5G_DFS.toSet()
        return (CHANNELS_5G_NON_DFS + CHANNELS_5G_DFS).sorted().map { ch ->
            val f = freqOf5g(ch)
            val overlapping = others.filter { f in it.occupiedRange }
            ChannelScore(
                channel = ch,
                band = Band.GHZ_5,
                congestion = overlapping.sumOf { signalWeight(it.rssi) },
                networks = overlapping.size,
                dfs = ch in dfs,
            )
        }
    }

    fun recommend2g(aps: List<AccessPoint>, ownSsid: String?, currentChannel: Int?): Recommendation {
        val scores = score2g(aps, ownSsid)
        val candidates = scores.filter { it.channel in CHANNELS_2G }
        val best = candidates.minByOrNull { it.congestion }
        val current = scores.firstOrNull { it.channel == currentChannel }
        val summary = when {
            best == null -> "No 2.4 GHz data yet. Run a scan."
            current != null && current.channel == best.channel ->
                "Your router is already on the best 2.4 GHz channel (${best.channel})."
            current != null && current.channel !in CHANNELS_2G ->
                "Your router is on channel ${current.channel}, which overlaps two of 1/6/11. Switch to channel ${best.channel}."
            current != null && current.congestion - best.congestion < 0.3 ->
                "Channel ${best.channel} is only slightly quieter than your current ${current.channel}. Changing is optional."
            current != null ->
                "Switch your router's 2.4 GHz radio from channel ${current.channel} to ${best.channel}."
            else -> "Best 2.4 GHz channel here: ${best.channel} (only use 1, 6 or 11)."
        }
        return Recommendation(Band.GHZ_2_4, best?.channel, currentChannel, scores, summary)
    }

    fun recommend5g(aps: List<AccessPoint>, ownSsid: String?, currentChannel: Int?): Recommendation {
        val scores = score5g(aps, ownSsid)
        val nonDfs = scores.filter { !it.dfs }
        val best = nonDfs.minWithOrNull(compareBy<ChannelScore> { it.congestion }.thenBy { it.channel })
        val bestDfs = scores.filter { it.dfs }.minByOrNull { it.congestion }
        val current = scores.firstOrNull { it.channel == currentChannel }
        val base = when {
            best == null -> "No 5 GHz data yet. Run a scan."
            current != null && current.congestion <= best.congestion + 0.3 ->
                "Your router's 5 GHz channel ($currentChannel) is already a good choice."
            current != null ->
                "Switch your router's 5 GHz radio from channel $currentChannel to ${best.channel}."
            else -> "Best 5 GHz channel here: ${best.channel}."
        }
        val dfsNote = if (best != null && bestDfs != null && bestDfs.congestion + 0.5 < best.congestion)
            " DFS channel ${bestDfs.channel} is even quieter, but some devices can't use DFS channels and the router may jump away if it detects radar."
        else ""
        return Recommendation(Band.GHZ_5, best?.channel, currentChannel, scores, base + dfsNote)
    }

    /** General tips based on what the scan shows. Each tip is a short sentence. */
    fun tips(aps: List<AccessPoint>, connected: AccessPoint?): List<String> {
        val tips = mutableListOf<String>()
        if (connected != null) {
            if (connected.band == Band.GHZ_2_4) {
                val sibling5g = aps.firstOrNull {
                    it.ssid == connected.ssid && it.band != Band.GHZ_2_4 && it.rssi >= -72
                }
                if (sibling5g != null) {
                    tips += "Your router also broadcasts \"${connected.ssid}\" on ${sibling5g.band.label} with a usable signal. " +
                        "5/6 GHz is usually much faster when you're in the same or next room."
                } else {
                    tips += "You're on 2.4 GHz. If your router supports 5 GHz, enable it for faster speeds at short range."
                }
            }
            if (connected.rssi < -72) {
                tips += "Your signal (${connected.rssi} dBm) is weak. Move the router somewhere central and high, away from " +
                    "walls, microwaves and metal, or add a mesh node / access point."
            }
            if (connected.band == Band.GHZ_2_4 && connected.widthMhz >= 40) {
                tips += "Your router uses 40 MHz on 2.4 GHz. In busy areas, 20 MHz is usually more reliable."
            }
            if (connected.security.contains("WEP") || connected.security.isBlank() || connected.security == "Open") {
                tips += "Your network has weak or no encryption. Switch your router to WPA2 or WPA3."
            }
        }
        val count2g = aps.count { it.band == Band.GHZ_2_4 }
        if (count2g >= 15) {
            tips += "There are $count2g networks on 2.4 GHz around you, so that band is crowded. Prefer 5 GHz wherever possible."
        }
        if (aps.any { it.band == Band.GHZ_6 }) {
            tips += "6 GHz (WiFi 6E/7) networks are around. If your phone and router support 6 GHz, it's the least crowded band."
        }
        return tips
    }

    private fun isOwn(ap: AccessPoint, ownSsid: String?) =
        !ownSsid.isNullOrBlank() && ap.ssid == ownSsid
}
