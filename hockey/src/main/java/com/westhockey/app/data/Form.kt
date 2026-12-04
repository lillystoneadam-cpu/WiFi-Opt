package com.westhockey.app.data

/** Form table and team summaries worked out from a division's results. */
object Form {

    /** Played matches of [team], newest first. */
    fun resultsOf(team: String, matches: List<Match>): List<Match> =
        matches.filter { it.played && it.involves(team) }
            .sortedWith(compareByDescending<Match> { it.epochDay ?: Long.MIN_VALUE }.thenByDescending { it.time ?: "" })

    /** Matches of [team] not yet played, soonest first. */
    fun upcomingOf(team: String, matches: List<Match>, todayEpochDay: Long): List<Match> =
        matches.filter { !it.played && it.involves(team) && (it.epochDay ?: Long.MAX_VALUE) >= todayEpochDay }
            .sortedWith(compareBy<Match> { it.epochDay ?: Long.MAX_VALUE }.thenBy { it.time ?: "" })

    /**
     * Last [games] results for every team, ranked by points from those games (3 for a win,
     * 1 for a draw), then goal difference, then goals scored.
     */
    fun table(teams: List<String>, matches: List<Match>, games: Int = 5): List<FormRow> {
        val names = (teams + matches.flatMap { listOf(it.home, it.away) }).distinctBy { Names.key(it) }
        return names.map { team ->
            val recent = resultsOf(team, matches).take(games)
            var gf = 0; var ga = 0
            for (m in recent) {
                if (m.isHome(team)) { gf += m.homeScore!!; ga += m.awayScore!! } else { gf += m.awayScore!!; ga += m.homeScore!! }
            }
            val res = recent.mapNotNull { it.outcomeFor(team) }
            FormRow(team, res, res.sumOf { pointsFor(it) }, gf, ga)
        }.sortedWith(compareBy({ -it.points }, { -it.goalDifference }, { -it.goalsFor }, { it.team }))
    }

    fun pointsFor(outcome: Char) = when (outcome) { 'W' -> 3; 'D' -> 1; else -> 0 }

    /** Longest current run, e.g. "3 wins in a row" / "unbeaten in 6". */
    fun streak(team: String, matches: List<Match>): String? {
        val res = resultsOf(team, matches).mapNotNull { it.outcomeFor(team) }
        if (res.isEmpty()) return null
        val first = res.first()
        val same = res.takeWhile { it == first }.size
        val unbeaten = res.takeWhile { it != 'L' }.size
        val winless = res.takeWhile { it != 'W' }.size
        return when {
            first == 'W' && unbeaten > same && unbeaten >= 3 -> "Unbeaten in $unbeaten"
            first == 'W' -> if (same == 1) "Won last game" else "$same wins in a row"
            first == 'D' && unbeaten >= 3 -> "Unbeaten in $unbeaten"
            first == 'D' -> if (same == 1) "Drew last game" else "$same draws in a row"
            winless > same && winless >= 3 -> "No win in $winless"
            else -> if (same == 1) "Lost last game" else "$same defeats in a row"
        }
    }

    /** Head-to-head between two teams in the division. */
    fun headToHead(a: String, b: String, matches: List<Match>): List<Match> =
        matches.filter { it.involves(a) && it.involves(b) }

    /** Home ground: the venue used most often in [team]'s home games. */
    fun homeVenue(team: String, matches: List<Match>): String? =
        matches.filter { it.isHome(team) && !it.venue.isNullOrBlank() }
            .groupingBy { it.venue!! }.eachCount().maxByOrNull { it.value }?.key
}
