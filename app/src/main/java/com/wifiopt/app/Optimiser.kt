package com.wifiopt.app

enum class Status { GOOD, WARN, BAD, INFO }

/** Which settings screen a recommendation's button opens. Mapped to intents in the UI. */
enum class SettingsAction(val label: String) {
    WIFI("Open WiFi settings"),
    MOBILE_NETWORK("Open mobile network settings"),
    WIRELESS("Open connection settings"),
    AIRPLANE("Open airplane mode"),
    DATA_USAGE("Open data usage"),
    BATTERY("Open battery settings"),
    LOCATION("Open location settings"),
    BLUETOOTH("Open Bluetooth settings"),
    SYSTEM_UPDATE("Check for updates"),
    ROUTER("Open router page"),
    CHANNELS_TAB("See channel advice"),
    MAP_TAB("Open signal map"),
}

data class Tip(
    val category: String,
    val title: String,
    val detail: String,
    val status: Status,
    val action: SettingsAction? = null,
)

/**
 * Builds a prioritised list of things to do, from everything the app measured.
 * Samsung menu paths are for One UI 5/6 (Galaxy S22) and may differ slightly by version.
 */
object Optimiser {

    fun tips(wifi: WifiUiState, signals: SignalsState, connectedAp: AccessPoint?): List<Tip> {
        val out = mutableListOf<Tip>()
        val c = wifi.connection

        // ---- WiFi ----
        if (c == null) {
            out += Tip("WiFi", "Not connected to WiFi", "Connect to your WiFi to get WiFi advice. Mobile tips are below.", Status.INFO, SettingsAction.WIFI)
        } else {
            when {
                c.rssi >= -60 -> out += Tip("WiFi", "WiFi signal is strong (${c.rssi} dBm)", "No action needed where you are now.", Status.GOOD)
                c.rssi >= -70 -> out += Tip("WiFi", "WiFi signal is OK (${c.rssi} dBm)",
                    "Fine for browsing and HD video. Use the Signal map to find weak rooms.", Status.WARN, SettingsAction.MAP_TAB)
                else -> out += Tip("WiFi", "WiFi signal is weak (${c.rssi} dBm)",
                    "Move closer to the router, or move the router somewhere central, high and in the open. " +
                        "Thick walls, mirrors, fish tanks and microwaves block WiFi. A mesh system fixes dead zones best.",
                    Status.BAD, SettingsAction.MAP_TAB)
            }
            if (c.band == Band.GHZ_2_4) {
                val has5 = wifi.aps.any { it.ssid == c.ssid && it.band != Band.GHZ_2_4 }
                out += if (has5) Tip("WiFi", "You're on 2.4 GHz but 5 GHz is available",
                    "Your router also broadcasts on 5 GHz, which is usually several times faster nearby. " +
                        "Forget the 2.4 GHz network or give the bands different names on the router so your phone picks 5 GHz.",
                    Status.WARN, SettingsAction.WIFI)
                else Tip("WiFi", "You're on 2.4 GHz", "If your router supports 5 GHz, turn it on for faster speeds.", Status.WARN, SettingsAction.ROUTER)
            }
            val rec = if (c.band == Band.GHZ_2_4) ChannelAdvisor.recommend2g(wifi.aps, c.ssid, c.channel)
            else if (c.band == Band.GHZ_5) ChannelAdvisor.recommend5g(wifi.aps, c.ssid, c.channel) else null
            if (rec?.bestChannel != null && rec.bestChannel != c.channel) {
                out += Tip("WiFi", "A quieter channel is available", rec.summary, Status.WARN, SettingsAction.CHANNELS_TAB)
            }
            connectedAp?.let { ap ->
                val sec = SecurityRating.assess(ap)
                if (sec.level == RiskLevel.CRITICAL || sec.level == RiskLevel.HIGH || sec.level == RiskLevel.MEDIUM) {
                    out += Tip("Security", "Your network's security is ${sec.level.label.lowercase()} risk (${sec.protocol})",
                        sec.issues.joinToString(" ") + " Change it on your router's wireless security page.", Status.BAD, SettingsAction.ROUTER)
                } else if ("WPS" in ap.capabilities.uppercase()) {
                    out += Tip("Security", "Turn off WPS on your router", "WPS is on. It's rarely needed and is a known weak point.", Status.WARN, SettingsAction.ROUTER)
                }
            }
        }

        // ---- Mobile ----
        val serving = signals.serving
        val lte = signals.servingLte
        val nr = signals.servingNr
        if (serving == null) {
            out += Tip("Mobile", "No mobile signal reading", "Insert a SIM, or allow Location and Phone permissions so the app can read mobile signal.", Status.INFO)
        } else {
            val main = nr?.dbm ?: lte?.dbm ?: serving.dbm
            when {
                main == null -> {}
                main >= -90 -> out += Tip("Mobile", "Mobile signal is good (${signals.networkLabel}, $main dBm)", "No action needed here.", Status.GOOD)
                main >= -105 -> out += Tip("Mobile", "Mobile signal is fair (${signals.networkLabel}, $main dBm)",
                    "Indoors, signal is usually best near a window. Use the Signal map's 4G/5G layers to find your best spot.", Status.WARN, SettingsAction.MAP_TAB)
                else -> out += Tip("Mobile", "Mobile signal is weak ($main dBm)",
                    "Turn on WiFi Calling so calls and texts go over WiFi (Samsung: Phone app > ⋮ > Settings > Wi-Fi Calling). " +
                        "If signal stays poor, toggling airplane mode for 10 seconds makes the phone search for a better mast.",
                    Status.BAD, SettingsAction.AIRPLANE)
            }
            val sinr = (nr ?: lte)?.sinr
            if (sinr != null && sinr < 3) {
                out += Tip("Mobile", "Lots of interference on your mobile signal (SINR $sinr dB)",
                    "Even with bars, high interference slows data. Moving a few metres or to another room often helps.", Status.WARN)
            }
            if (nr == null && lte != null) {
                out += Tip("Mobile", "You're on 4G, not 5G",
                    "If your plan includes 5G, set Settings > Connections > Mobile networks > Network mode to \"5G/LTE/3G/2G (auto connect)\". " +
                        "5G may simply not reach this spot.", Status.INFO, SettingsAction.MOBILE_NETWORK)
            }
            if (c != null && main != null && main >= -95 && c.rssi < -75) {
                out += Tip("Mobile", "Mobile data may beat WiFi here",
                    "Your WiFi is weak but mobile is decent. On Samsung, turn on Settings > Connections > Wi-Fi > Intelligent Wi-Fi > " +
                        "\"Switch to mobile data\" so the phone swaps automatically when WiFi is poor.", Status.WARN, SettingsAction.WIFI)
            }
        }

        // ---- Phone settings that help everywhere (always shown, lower priority) ----
        out += Tip("Phone", "Use a fast, private DNS",
            "Settings > Connections > More connection settings > Private DNS > enter \"one.one.one.one\" (Cloudflare) or \"dns.google\". " +
                "Pages often start loading faster and lookups are encrypted.", Status.INFO, SettingsAction.WIRELESS)
        out += Tip("Phone", "Let WiFi turn on automatically at home",
            "Settings > Connections > Wi-Fi > Intelligent Wi-Fi > \"Turn on Wi-Fi automatically\". Saves mobile data and battery.", Status.INFO, SettingsAction.WIFI)
        out += Tip("Phone", "Check Data Saver is off when you want full speed",
            "Data Saver limits background data and can make apps seem slow.", Status.INFO, SettingsAction.DATA_USAGE)
        out += Tip("Phone", "Avoid power saving while you need full speed",
            "Power saving can restrict 5G and background data on Galaxy phones.", Status.INFO, SettingsAction.BATTERY)
        out += Tip("Phone", "Keep the phone updated",
            "Software updates often include modem and WiFi fixes. Settings > Software update.", Status.INFO, SettingsAction.SYSTEM_UPDATE)
        out += Tip("Phone", "Forget networks you don't use",
            "Old saved networks (especially open ones) can make your phone join weak or unsafe WiFi automatically.", Status.INFO, SettingsAction.WIFI)
        out += Tip("Phone", "Remove thick or metal cases if signal is borderline",
            "Metal plates (for magnetic mounts) and thick rugged cases can cost several dB of signal.", Status.INFO)
        out += Tip("Router", "Restart your router occasionally and update its firmware",
            "Firmware updates fix bugs and security holes. Many routers can schedule a weekly restart.", Status.INFO, SettingsAction.ROUTER)

        return out.sortedBy { when (it.status) { Status.BAD -> 0; Status.WARN -> 1; Status.INFO -> 2; Status.GOOD -> 3 } }
    }

    /** 0..100 overall score shown at the top of the Optimise tab. */
    fun score(tips: List<Tip>): Int {
        val bad = tips.count { it.status == Status.BAD }
        val warn = tips.count { it.status == Status.WARN }
        return (100 - bad * 20 - warn * 8).coerceIn(5, 100)
    }
}
