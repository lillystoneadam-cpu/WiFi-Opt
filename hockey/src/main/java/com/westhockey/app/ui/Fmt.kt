package com.westhockey.app.ui

import com.westhockey.app.data.Match
import com.westhockey.app.data.Names
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Text formatting shared by the screens and notifications. */
object Fmt {
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val longFmt = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK)

    fun today() = LocalDate.now().toEpochDay()

    fun day(epochDay: Long?): String = epochDay?.let { LocalDate.ofEpochDay(it).format(dayFmt) } ?: "Date to be confirmed"
    fun longDay(epochDay: Long?): String = epochDay?.let { LocalDate.ofEpochDay(it).format(longFmt) } ?: "Date to be confirmed"

    fun relative(epochDay: Long?): String? {
        epochDay ?: return null
        return when (val d = epochDay - today()) {
            0L -> "Today"
            1L -> "Tomorrow"
            -1L -> "Yesterday"
            in 2..13 -> "In $d days"
            in -13..-2 -> "${-d} days ago"
            else -> null
        }
    }

    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    fun ago(ms: Long): String {
        val mins = (System.currentTimeMillis() - ms) / 60_000
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "$mins min ago"
            mins < 48 * 60 -> "${mins / 60} h ago"
            else -> "${mins / (24 * 60)} days ago"
        }
    }

    fun score(m: Match) = if (m.played) "${m.homeScore} – ${m.awayScore}" else (m.time ?: "v")

    fun matchLine(m: Match) = "${m.home} ${score(m)} ${m.away}"

    fun shareText(m: Match, division: String): String = buildString {
        if (m.played) append("${m.home} ${m.homeScore}–${m.awayScore} ${m.away}")
        else append("${m.home} v ${m.away}, ${longDay(m.epochDay)}${m.time?.let { " at $it" } ?: ""}")
        if (!m.venue.isNullOrBlank()) append("\n📍 ${m.venue}")
        append("\n🏑 $division")
    }

    fun signed(n: Int) = if (n > 0) "+$n" else "$n"

    /** Kit colour names we can recognise in "Colours: navy and sky blue". Order matters: longer names first. */
    val kitColours: List<Pair<String, Long>> = listOf(
        "sky blue" to 0xFF64B5F6, "light blue" to 0xFF81D4FA, "royal blue" to 0xFF1E40C8, "navy" to 0xFF0D1B4C,
        "bottle green" to 0xFF0B4D2C, "dark green" to 0xFF1B5E20, "lime" to 0xFF9CCC65, "green" to 0xFF2E7D32,
        "maroon" to 0xFF6D1B2B, "claret" to 0xFF7B1E3A, "burgundy" to 0xFF6A1B2A, "red" to 0xFFD32F2F,
        "amber" to 0xFFFFB300, "gold" to 0xFFD4AF37, "yellow" to 0xFFFDD835, "orange" to 0xFFF57C00,
        "purple" to 0xFF6A1B9A, "violet" to 0xFF7E57C2, "pink" to 0xFFEC407A, "cerise" to 0xFFDE3163,
        "black" to 0xFF111111, "white" to 0xFFFAFAFA, "grey" to 0xFF9E9E9E, "gray" to 0xFF9E9E9E,
        "silver" to 0xFFC0C0C0, "teal" to 0xFF00897B, "turquoise" to 0xFF26C6DA, "cyan" to 0xFF00BCD4,
        "blue" to 0xFF1565C0, "brown" to 0xFF6D4C41,
    )

    /** Colours mentioned in a "Colours" line, in the order they appear (at most 3). */
    fun coloursFromText(text: String?): List<Long> {
        if (text.isNullOrBlank()) return emptyList()
        var t = " " + text.lowercase(Locale.UK) + " "
        val found = mutableListOf<Pair<Int, Long>>()
        for ((name, argb) in kitColours) {
            var i = t.indexOf(name)
            while (i >= 0) {
                found += i to argb
                t = t.substring(0, i) + " ".repeat(name.length) + t.substring(i + name.length)
                i = t.indexOf(name)
            }
        }
        return found.sortedBy { it.first }.map { it.second }.distinct().take(3)
    }

    fun initials(team: String): String {
        val words = Names.key(team).split(" ").filter { w -> w.isNotEmpty() && w.any { it.isLetter() } }
        return when {
            words.isEmpty() -> "?"
            words.size == 1 -> words[0].take(2).uppercase(Locale.UK)
            else -> (words[0].take(1) + words[1].take(1)).uppercase(Locale.UK)
        }
    }
}
