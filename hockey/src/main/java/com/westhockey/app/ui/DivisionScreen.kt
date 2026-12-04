package com.westhockey.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.westhockey.app.data.Division
import com.westhockey.app.data.DivisionStats
import com.westhockey.app.data.Form
import com.westhockey.app.data.Match
import com.westhockey.app.data.Names
import com.westhockey.app.data.Parsers
import com.westhockey.app.data.Settings
import com.westhockey.app.data.Standing
import com.westhockey.app.data.StatKind
import com.westhockey.app.data.StatTable
import com.westhockey.app.data.TeamRef

private val tabs = listOf("Table", "Form", "Fixtures", "Results", "Top scorers", "Appearances", "More stats")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DivisionScreen(div: Division) {
    val repo = LocalRepo.current
    val prefs = LocalPrefs.current
    val nav = LocalNav.current
    val s = settings()
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }

    val table = rememberLoad(div.url + "#t") { repo.table(div, it) }
    val fixtures = rememberLoad(div.url + "#f") { repo.fixtures(div, it) }
    val stats = rememberLoad(div.url + "#s") { repo.stats(div, it) }

    fun openTeam(name: String, url: String?) = nav.openTeam(TeamRef(name, url, div.url, div.name))

    Scaffold(topBar = {
        TopAppBar(
            title = {
                Column {
                    Text(div.shortName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(div.gender.label, style = MaterialTheme.typography.labelSmall)
                }
            },
            navigationIcon = { IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { prefs.toggleFavouriteDivision(div.url) }) {
                    if (div.url in s.favouriteDivisions) Icon(Icons.Filled.Star, "Remove from favourites", tint = DrawColour)
                    else Icon(Icons.Filled.StarBorder, "Add to favourites")
                }
                IconButton(onClick = { table.refresh(); fixtures.refresh(); stats.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh") }
                IconButton(onClick = {
                    Actions.openUrl(ctx, when (tab) { 0, 1 -> div.tableUrl; 2, 3 -> div.fixturesUrl; else -> div.statsUrl })
                }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open on website") }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
            }
            when (tab) {
                0 -> TableTab(table, fixtures, s, div) { st -> openTeam(st.team, st.teamUrl) }
                1 -> LoadBox(fixtures, div.fixturesUrl, "No results yet", { it.none { m -> m.played } }) { ms ->
                    FormTab(ms, table.data.orEmpty().map { it.team }, s, ::openTeam)
                }
                2 -> LoadBox(fixtures, div.fixturesUrl, "No fixtures to come", { ms -> ms.none { !it.played } }) { ms ->
                    MatchList(ms, upcoming = true, s, div, ::openTeam)
                }
                3 -> LoadBox(fixtures, div.fixturesUrl, "No results yet", { ms -> ms.none { it.played } }) { ms ->
                    MatchList(ms, upcoming = false, s, div, ::openTeam)
                }
                4 -> StatsTab(stats, div, s, StatKind.GOALS, "goals")
                5 -> StatsTab(stats, div, s, StatKind.APPEARANCES, "apps")
                else -> LoadBox(stats, div.statsUrl, "No other statistics", { st ->
                    st.tables.none { it.kind != StatKind.GOALS && it.kind != StatKind.APPEARANCES }
                }) { st ->
                    LazyColumn {
                        st.tables.filter { it.kind != StatKind.GOALS && it.kind != StatKind.APPEARANCES }.forEach { t ->
                            item { SectionTitle(t.title) }
                            items(t.rows.take(50)) { r -> PlayerRow(rankOf(t, r.value), r.player, r.team, r.value.toString(), s) }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ table

@Composable
private fun TableTab(
    table: Loader<List<Standing>>,
    fixtures: Loader<List<Match>>,
    s: Settings,
    div: Division,
    onTeam: (Standing) -> Unit,
) {
    var showGoals by rememberSaveable { mutableStateOf(false) }
    // When the table page can't be read, work the table out from the results instead.
    val fallback = fixtures.data?.takeIf { it.any { m -> m.played } }?.let { Parsers.tableFromResults(it) }
    val tableState = table.state
    if ((tableState is LoadState.Failed || (tableState is LoadState.Ready && tableState.loaded.data.isEmpty())) && fallback != null) {
        Column {
            StaleNote("The league table page couldn't be read, so this table is worked out from the results.")
            StandingsList(fallback, showGoals, { showGoals = it }, s, div, onTeam)
        }
        return
    }
    LoadBox(table, div.tableUrl, "No table yet", { it.isEmpty() }) { rows ->
        StandingsList(rows, showGoals, { showGoals = it }, s, div, onTeam)
    }
}

@Composable
private fun StandingsList(
    rows: List<Standing>,
    showGoals: Boolean,
    setShowGoals: (Boolean) -> Unit,
    s: Settings,
    div: Division,
    onTeam: (Standing) -> Unit,
) {
    val colours = s.colourFn()
    LazyColumn {
        item {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = showGoals, onClick = { setShowGoals(!showGoals) }, label = { Text("Show goals for / against") })
            }
            TableHeader(showGoals)
        }
        items(rows) { r ->
            val mine = s.isMyTeam(r.team, div.url)
            val followed = s.isFollowedName(r.team)
            Row(
                Modifier.fillMaxWidth()
                    .background(
                        when {
                            mine -> MaterialTheme.colorScheme.primaryContainer
                            followed -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                            else -> Color.Transparent
                        },
                    )
                    .clickable { onTeam(r) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Num(r.position.toString(), 26, bold = true)
                TeamBadge(r.team, colours(r.team), 26.dp)
                Spacer(Modifier.width(8.dp))
                Text(r.team, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal)
                Num(r.played.toString()); Num(r.won.toString()); Num(r.drawn.toString()); Num(r.lost.toString())
                if (showGoals) { Num(r.goalsFor.toString()); Num(r.goalsAgainst.toString()) }
                Num(Fmt.signed(r.goalDifference), 34)
                Num(r.points.toString(), 34, bold = true)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        item {
            Text(
                "Tap a team for its results, scorers, ground and colours.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun TableHeader(showGoals: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Num("#", 26, bold = true)
        Text("Team", Modifier.weight(1f).padding(start = 34.dp), style = MaterialTheme.typography.labelMedium)
        Num("P"); Num("W"); Num("D"); Num("L")
        if (showGoals) { Num("F"); Num("A") }
        Num("GD", 34); Num("Pts", 34, bold = true)
    }
}

@Composable
private fun Num(text: String, width: Int = 26, bold: Boolean = false) {
    Text(
        text, Modifier.width(width.dp), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    )
}

// ------------------------------------------------------------------ form

@Composable
private fun FormTab(matches: List<Match>, teams: List<String>, s: Settings, onTeam: (String, String?) -> Unit) {
    val prefs = LocalPrefs.current
    val games = s.formGames
    val rows = remember(matches, teams, games) { Form.table(teams, matches, games) }
    val urls = remember(matches) {
        matches.flatMap { listOf(Names.key(it.home) to it.homeUrl, Names.key(it.away) to it.awayUrl) }.toMap()
    }
    val colours = s.colourFn()
    LazyColumn {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Last", style = MaterialTheme.typography.labelLarge)
                listOf(3, 5, 6, 8, 10).forEach { n ->
                    FilterChip(selected = games == n, onClick = { prefs.update { it.copy(formGames = n) } }, label = { Text("$n games") })
                }
            }
            Text(
                "Ranked on points from the last $games games only (3 for a win, 1 for a draw). Latest result on the right.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        items(rows.size) { i ->
            val r = rows[i]
            Row(
                Modifier.fillMaxWidth()
                    .background(if (s.isFollowedName(r.team)) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                    .clickable { onTeam(r.team, urls[Names.key(r.team)]) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Num("${i + 1}", 26, bold = true)
                TeamBadge(r.team, colours(r.team), 26.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.team, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("GD ${Fmt.signed(r.goalDifference)} · ${r.goalsFor} scored", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FormPills(r.results, 20.dp)
                Num(r.points.toString(), 36, bold = true)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
}

// ------------------------------------------------------------------ fixtures & results

@Composable
fun MatchList(
    all: List<Match>,
    upcoming: Boolean,
    s: Settings,
    div: Division,
    onTeam: (String, String?) -> Unit,
) {
    var onlyMine by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Match?>(null) }
    val colours = s.colourFn()
    val list = remember(all, upcoming, onlyMine, s.notifyTeams) {
        all.filter { it.played != upcoming }
            .filter { !onlyMine || s.isFollowedName(it.home) || s.isFollowedName(it.away) }
            .let { l -> if (upcoming) l else l.sortedByDescending { it.epochDay ?: Long.MIN_VALUE } }
    }
    LazyColumn {
        if (s.notifyTeams.isNotEmpty()) item {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                FilterChip(selected = onlyMine, onClick = { onlyMine = !onlyMine }, label = { Text("My teams only") })
            }
        }
        if (list.isEmpty()) item { Message("No matches for your teams here") }
        list.groupBy { it.epochDay }.forEach { (day, ms) ->
            item(key = "d$day") { DateHeader(day) }
            items(ms, key = { it.id }) { m ->
                MatchRow(m, { s.isFollowedName(it) }, colours) { selected = m }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
    selected?.let { m ->
        MatchSheet(m, div.name, all, colours, onTeam = { n, u -> selected = null; onTeam(n, u) }, onDismiss = { selected = null })
    }
}

// ------------------------------------------------------------------ player stats

@Composable
private fun StatsTab(stats: Loader<DivisionStats>, div: Division, s: Settings, kind: StatKind, unit: String) {
    LoadBox(stats, div.statsUrl, "No ${if (kind == StatKind.GOALS) "scorers" else "appearances"} listed yet", { it.of(kind) == null }) { st ->
        val t = st.of(kind)!!
        var query by rememberSaveable { mutableStateOf("") }
        val rows = t.rows.filter {
            query.isBlank() || it.player.contains(query, true) || (it.team?.contains(query, true) == true)
        }
        LazyColumn {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    placeholder = { Text("Filter by player or team") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Text(t.title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
            }
            items(rows) { r -> PlayerRow(rankOf(t, r.value), r.player, r.team, "${r.value} $unit", s) }
            item {
                Text("From the division's stats page on the England Hockey website.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

/** Joint ranks: everyone on the same total shares a position. */
fun rankOf(t: StatTable, value: Int) = t.rows.indexOfFirst { it.value == value } + 1

@Composable
fun PlayerRow(rank: Int, player: String, team: String?, value: String, s: Settings) {
    val mine = team != null && s.notifyTeams.any { Names.statBelongsTo(it.name, team) }
    Row(
        Modifier.fillMaxWidth()
            .background(if (mine) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (rank in 1..3) listOf("🥇", "🥈", "🥉")[rank - 1] else "$rank",
            Modifier.width(34.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
        )
        Column(Modifier.weight(1f)) {
            Text(player, fontWeight = FontWeight.Medium)
            team?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(value, fontWeight = FontWeight.Bold)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
}
