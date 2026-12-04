package com.wifiopt.app

enum class RiskLevel(val label: String) { CRITICAL("Critical"), HIGH("High"), MEDIUM("Medium"), LOW("Low"), MINIMAL("Minimal") }

data class SecurityAssessment(
    val ap: AccessPoint,
    /** 0 (best) to 100 (no protection at all). */
    val score: Int,
    val level: RiskLevel,
    val protocol: String,
    val issues: List<String>,
    val advice: String,
)

/**
 * Rates how well a network protects the people who use it, from what it advertises in its beacon.
 * This is informational: it helps you avoid unsafe networks and fix your own.
 */
object SecurityRating {

    fun assess(ap: AccessPoint): SecurityAssessment {
        val caps = ap.capabilities.uppercase()
        val issues = mutableListOf<String>()
        val hasSae = "SAE" in caps
        val hasPsk = "PSK" in caps
        val hasEap = "EAP" in caps
        val hasRsn = "RSN" in caps || "WPA2" in caps
        val hasWpa1 = Regex("\\[WPA-").containsMatchIn(caps)
        val tkip = "TKIP" in caps
        val wps = "WPS" in caps
        val owe = "OWE" in caps
        val wep = "WEP" in caps
        val open = !hasRsn && !hasWpa1 && !wep && !owe && !hasEap && !hasSae

        var score: Int
        val protocol: String
        when {
            open -> {
                score = 100; protocol = "Open (no encryption)"
                issues += "Traffic isn't encrypted, so anyone nearby can read unencrypted data sent over it."
                issues += "Anyone can join, including someone imitating a trusted network."
            }
            wep -> {
                score = 95; protocol = "WEP"
                issues += "WEP was broken in the early 2000s and offers almost no protection."
            }
            hasWpa1 && !hasRsn -> {
                score = 78; protocol = if (tkip) "WPA (TKIP)" else "WPA"
                issues += "Original WPA is retired and has known weaknesses."
            }
            owe -> {
                score = 40; protocol = "Enhanced Open (OWE)"
                issues += "Encrypted, but there's no password, so you can't be sure who runs it."
            }
            hasEap -> {
                score = if (hasSae || "SUITE_B" in caps) 5 else 12
                protocol = if ("SUITE_B" in caps || "EAP_SUITE_B" in caps) "WPA3-Enterprise" else "WPA2/3-Enterprise"
            }
            hasSae && !hasPsk -> { score = 5; protocol = "WPA3-Personal" }
            hasSae && hasPsk -> {
                score = 18; protocol = "WPA2/WPA3 mixed"
                issues += "Older devices still connect with WPA2, so it's only as strong as WPA2 for them."
            }
            else -> { score = 30; protocol = "WPA2-Personal" }
        }
        if (hasRsn && tkip) {
            score += 20
            issues += "Uses TKIP encryption, which is outdated. AES (CCMP) only is recommended."
        }
        if (hasRsn && hasWpa1) {
            score += 8
            issues += "Still allows old WPA devices (WPA/WPA2 mixed mode)."
        }
        if (wps && !open) {
            score += 20
            issues += "WPS is switched on. Its PIN mode has well-known weaknesses; it's safest turned off."
        }
        score = score.coerceIn(0, 100)
        val level = when {
            score >= 90 -> RiskLevel.CRITICAL
            score >= 65 -> RiskLevel.HIGH
            score >= 35 -> RiskLevel.MEDIUM
            score >= 15 -> RiskLevel.LOW
            else -> RiskLevel.MINIMAL
        }
        val advice = when (level) {
            RiskLevel.CRITICAL, RiskLevel.HIGH ->
                "Avoid using this network for anything private. If it's yours, switch the router to WPA2-AES or WPA3 and turn off WPS."
            RiskLevel.MEDIUM ->
                "OK for browsing secure (https) sites. If it's yours, upgrade the security settings listed above."
            RiskLevel.LOW -> "Reasonably secure. Use a strong, unique password."
            RiskLevel.MINIMAL -> "Strong, modern security."
        }
        return SecurityAssessment(ap, score, level, protocol, issues, advice)
    }

    /** Most vulnerable first; ties broken by signal strength (closer networks first). */
    fun rank(aps: List<AccessPoint>): List<SecurityAssessment> =
        aps.distinctBy { it.ssid + "|" + it.bssid }
            .map { assess(it) }
            .sortedWith(compareByDescending<SecurityAssessment> { it.score }.thenByDescending { it.ap.rssi })
}
