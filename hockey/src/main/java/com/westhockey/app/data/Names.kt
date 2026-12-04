package com.westhockey.app.data

import java.util.Locale

/** Name helpers: matching team names, naming divisions, sorting divisions. */
object Names {

    /** Comparison key: lower case, "&" as "and", letters and digits only. */
    fun key(name: String): String =
        name.lowercase(Locale.UK)
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    fun same(a: String, b: String) = key(a) == key(b)

    fun genderOf(text: String): Gender {
        val t = text.lowercase(Locale.UK)
        return when {
            Regex("\\bboys?\\b|\\bgirls?\\b|junior|\\bu1\\d\\b|under[ -]?1\\d").containsMatchIn(t) -> Gender.JUNIOR
            Regex("women|ladies|womens|\\bladies\\b|\\bwmn\\b").containsMatchIn(t) -> Gender.WOMEN
            Regex("\\bmen\\b|\\bmens\\b|men's|\\bmen-|-mens-|-mens$|---mens").containsMatchIn(t) -> Gender.MEN
            else -> Gender.MIXED
        }
    }

    /** Premier = 0, Division 1 = 1, ..., unknown = 99. Used to list higher divisions first. */
    fun tierOf(name: String): Int {
        val t = name.lowercase(Locale.UK)
        if ("premier" in t) return 0
        Regex("(?:division|div|tier|league)\\s*(\\d+)").find(t)?.let { return it.groupValues[1].toInt() }
        Regex("(?:division|div)\\s*(one|two|three|four|five|six|seven|eight|nine)").find(t)?.let {
            return listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
                .indexOf(it.groupValues[1]) + 1
        }
        return 99
    }

    /**
     * Turns a competition slug into a readable name.
     * "2026-2027-4714903-adult-west-open---mens-group-4716505-west-open---mens-piran-division-2"
     * becomes "West Open - Men's Piran Division 2".
     */
    fun nameFromSlug(slug: String): String {
        var s = slug
        Regex("-group-\\d+-(.+)$").find(s)?.let { s = it.groupValues[1] }
        s = s.replace(Regex("^\\d{4}-\\d{4}-\\d+-"), "").replace(Regex("^adult-"), "")
        val words = s.replace("---", " \u0000 ").replace("-", " ").replace("\u0000", "-").split(" ").filter { it.isNotEmpty() }
        return words.joinToString(" ") { w ->
            when (w.lowercase(Locale.UK)) {
                "mens" -> "Men's"
                "womens" -> "Women's"
                "-" -> "-"
                else -> w.replaceFirstChar { it.titlecase(Locale.UK) }
            }
        }
    }

    /** Name without the repeated league/gender prefix, for lists under a Men / Women heading. */
    fun shortDivisionName(name: String): String {
        var s = name
        s = s.replace(Regex("(?i)^west\\s+(open\\s*)?-?\\s*"), "")
        s = s.replace(Regex("(?i)^(men's|mens|men|women's|womens|women|ladies)\\s*-?\\s*"), "")
        s = s.trim().trimStart('-').trim()
        return s.ifEmpty { name }
    }

    /**
     * Club part of a team or club name: "Caradon 1" and "Caradon HC" both give "caradon",
     * "Bath Buccaneers Men's 2" gives "bath buccaneers".
     */
    fun clubBase(name: String): String =
        key(name)
            .replace(Regex("\\b(m|l|w|men|mens|ladies|women|womens)?\\d+(st|nd|rd|th|s|xi)?\\b"), " ")
            .replace(Regex("\\b(hockey club|hockey|club|hc|the|mens|men|ladies|womens|women|vets|veterans)\\b"), " ")
            .replace(Regex("\\b(i{1,3}|iv|v|vi{1,3}|a|b|c)$"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** True when a stats row's team/club name is [team]'s club. */
    fun statBelongsTo(team: String, statTeam: String?): Boolean {
        if (statTeam.isNullOrBlank()) return false
        if (same(team, statTeam)) return true
        val a = clubBase(team); val b = clubBase(statTeam)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || a.startsWith("$b ") || b.startsWith("$a ")
    }

    /** "2026-2027-..." season prefix of a competition slug, or null. */
    fun seasonOf(slug: String): String? = Regex("^(\\d{4})-(\\d{4})").find(slug)?.value
}
