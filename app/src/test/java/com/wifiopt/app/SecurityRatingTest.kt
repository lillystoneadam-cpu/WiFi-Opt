package com.wifiopt.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SecurityRatingTest {
    private fun ap(name: String, caps: String) = AccessPoint(name, name, -60, 2437, capabilities = caps)

    @Test fun ranksWeakestFirst() {
        val ranked = SecurityRating.rank(listOf(
            ap("wpa3", "[RSN-SAE-CCMP][ESS]"),
            ap("open", "[ESS]"),
            ap("wpa2wps", "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS][WPS]"),
            ap("wep", "[WEP][ESS]"),
            ap("wpa2", "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"),
            ap("mixed", "[RSN-PSK+SAE-CCMP][ESS]"),
        )).map { it.ap.ssid }
        assertEquals(listOf("open", "wep", "wpa2wps", "wpa2", "mixed", "wpa3"), ranked)
    }

    @Test fun levels() {
        assertEquals(RiskLevel.CRITICAL, SecurityRating.assess(ap("o", "[ESS]")).level)
        assertEquals(RiskLevel.MINIMAL, SecurityRating.assess(ap("s", "[RSN-SAE-CCMP][ESS]")).level)
        assertEquals("Enhanced Open (OWE)", SecurityRating.assess(ap("e", "[RSN-OWE-CCMP][ESS]")).protocol)
    }
}
