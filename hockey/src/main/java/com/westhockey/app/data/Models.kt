package com.westhockey.app.data

/** Men's, women's or mixed. Taken from the division's name or web address. */
enum class Gender(val label: String) { MEN("Men / Open"), WOMEN("Women"), JUNIOR("Junior"), MIXED("Mixed / Other") }

/**
 * One league division, e.g. "West Open - Men's Piran Division 2".
 * [url] is the division's base page on englandhockey.co.uk, without /table, /fixtures or /stats.
 */
data class Division(
    val name: String,
    val url: String,
    val gender: Gender,
    /** Lower is higher in the pyramid: Premier = 0, Division 1 = 1 ... Unknown = 99. */
    val tier: Int,
    /** Heading the division was listed under on the website, e.g. "Women's Leagues 2026/27". */
    val group: String? = null,
) {
    val tableUrl get() = "$url/table"
    val fixturesUrl get() = "$url/fixtures"
    val statsUrl get() = "$url/stats"
    val shortName: String get() = Names.shortDivisionName(name)
}

data class Standing(
    val position: Int,
    val team: String,
    val teamUrl: String?,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val goalDifference: Int,
    val points: Int,
)

data class Match(
    val home: String,
    val away: String,
    val homeUrl: String?,
    val awayUrl: String?,
    /** Epoch day (days since 1970-01-01) of the match, or null if no date was found. */
    val epochDay: Long?,
    /** "14:30", or null. */
    val time: String?,
    val venue: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    /** "Postponed", "Cancelled", "Void" ... when the site says so. */
    val status: String?,
) {
    val played get() = homeScore != null && awayScore != null
    /** Stable id, used to remember which results were already notified. */
    val id get() = "${epochDay ?: 0}|${Names.key(home)}|${Names.key(away)}"

    fun involves(team: String) = Names.same(home, team) || Names.same(away, team)

    /** "W", "D" or "L" from [team]'s point of view, or null if not played / not involved. */
    fun outcomeFor(team: String): Char? {
        if (!played) return null
        val (mine, theirs) = when {
            Names.same(home, team) -> homeScore!! to awayScore!!
            Names.same(away, team) -> awayScore!! to homeScore!!
            else -> return null
        }
        return when {
            mine > theirs -> 'W'
            mine < theirs -> 'L'
            else -> 'D'
        }
    }

    fun opponentOf(team: String) = if (Names.same(home, team)) away else home
    fun isHome(team: String) = Names.same(home, team)
}

/** A row from the division's stats page: top scorers, appearances, cards ... */
data class PlayerStat(val player: String, val team: String?, val value: Int)

data class StatTable(val title: String, val rows: List<PlayerStat>) {
    val kind: StatKind get() = StatKind.of(title)
}

enum class StatKind {
    GOALS, APPEARANCES, CARDS, CLEAN_SHEETS, OTHER;

    companion object {
        fun of(title: String): StatKind {
            val t = title.lowercase()
            return when {
                "appear" in t || "apps" in t -> APPEARANCES
                "clean" in t -> CLEAN_SHEETS
                "card" in t || "suspen" in t -> CARDS
                "goal" in t || "scor" in t -> GOALS
                else -> OTHER
            }
        }
    }
}

data class DivisionStats(val tables: List<StatTable>) {
    fun of(kind: StatKind) = tables.firstOrNull { it.kind == kind }
}

/** One line of the form table: results of the last [results] games, newest first. */
data class FormRow(
    val team: String,
    val results: List<Char>,
    val points: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
) {
    val goalDifference get() = goalsFor - goalsAgainst
}

/** What the team / club page tells us. Every field is optional because pages vary. */
data class TeamInfo(
    val name: String,
    val colours: String?,
    val venueName: String?,
    val address: String?,
    val postcode: String?,
    val clubUrl: String?,
    val websiteUrl: String?,
)
