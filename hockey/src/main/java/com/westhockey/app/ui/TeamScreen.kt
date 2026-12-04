package com.westhockey.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.westhockey.app.data.Division
import com.westhockey.app.data.Form
import com.westhockey.app.data.KitColours
import com.westhockey.app.data.Loaded
import com.westhockey.app.data.Match
import com.westhockey.app.data.Names
import com.westhockey.app.data.Settings
import com.westhockey.app.data.StatKind
import com.westhockey.app.data.TeamInfo
import com.westhockey.app.data.TeamRef

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamScreen(team: TeamRef) {
    val nav = LocalNav.current
    val prefs = LocalPrefs.current
    val s = settings()
    val ctx = LocalContext.current
    var refreshTick by remember { mutableStateOf(0) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(team.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { prefs.toggleFollow(team) }) {
                    if (s.isFollowed(team)) Icon(Icons.Filled.Notifications, "Stop result notifications", tint = MaterialTheme.colorScheme.primary)
                    else Icon(Icons.Filled.NotificationsNone, "Get result notifications")
                }
                IconButton(onClick = { refreshTick++ }) { Icon(Icons.Filled.Refresh, "Refresh") }
                team.url?.let { u -> IconButton(onClick = { Actions.openUrl(ctx, u) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open on website") } }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            TeamDashboard(team, s, refreshTick)
        }
    }
}

/** Everything about one team. Used by the team page and the Home tab. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.TeamDashboard(team: TeamRef, s: Settings, refreshTick: Int = 0) {
    val repo = LocalRepo.current
    val prefs = LocalPrefs.current
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val div = remember(team.divisionUrl) {
        Division(team.divisionName, team.divisionUrl, Names.genderOf(team.divisionName + team.divisionUrl), Names.tierOf(team.divisionName))
    }
    val fixtures = rememberLoad(team.divisionUrl + "#f$refreshTick") { repo.fixtures(div, it || refreshTick > 0) }
    val table = rememberLoad(team.divisionUrl + "#t$refreshTick") { repo.table(div, it || refreshTick > 0) }
    val stats = rememberLoad(team.divisionUrl + "#s$refreshTick") { repo.stats(div, it || refreshTick > 0) }
    val info = rememberLoad<TeamInfo?>(team.url + "#i$refreshTick") {
        if (team.url == null) Loaded<TeamInfo?>(null, System.currentTimeMillis(), true)
        else repo.teamInfo(team.name, team.url, it || refreshTick > 0).let { l -> Loaded<TeamInfo?>(l.data, l.fetchedAt, l.fromCache, l.error) }
    }
    var colourDialog by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Match?>(null) }

    val matches = fixtures.data.orEmpty()
    val results = remember(matches) { Form.resultsOf(team.name, matches) }
    val upcoming = remember(matches) { Form.upcomingOf(team.name, matches, Fmt.today()) }
    val standing = table.data?.firstOrNull { Names.same(it.team, team.name) }
    val teamInfo = info.data
    val parsedColours = Fmt.coloursFromText(teamInfo?.colours)
    val myColours = teamColours(team.name, s.coloursOf(team.name), parsedColours)
    val colourFn: (String) -> Pair<Color, Color> = { n -> if (Names.same(n, team.name)) myColours else teamColours(n, s.coloursOf(n)) }
    val isMine = s.isMyTeam(team.name, team.divisionUrl)

    // ---- header
    Box(
        Modifier.fillMaxWidth().padding(12.dp).clip(MaterialTheme.shapes.large)
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(myColours.first, myColours.second.copy(alpha = 0.85f))))
            .padding(2.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.93f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(team.name, myColours, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(team.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(div.shortName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { nav.openDivision(div) })
                }
            }
            if (standing != null) {
                val size = table.data!!.size
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    StatBox("of $size", Fmt.ordinal(standing.position))
                    StatBox("points", standing.points.toString())
                    StatBox("played", standing.played.toString())
                    StatBox("goal diff", Fmt.signed(standing.goalDifference))
                }
            }
            if (results.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Form", style = MaterialTheme.typography.labelLarge)
                    FormPills(results.take(5).mapNotNull { it.outcomeFor(team.name) })
                    Form.streak(team.name, matches)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isMine) {
                    OutlinedButton(onClick = { prefs.setMyTeam(null) }) { Icon(Icons.Filled.Check, null); Spacer(Modifier.width(4.dp)); Text("My team") }
                } else {
                    FilledTonalButton(onClick = { prefs.setMyTeam(team) }) { Icon(Icons.Filled.Home, null); Spacer(Modifier.width(4.dp)); Text("Set as my team") }
                }
                if (!isMine) {
                    OutlinedButton(onClick = { prefs.toggleFollow(team) }) {
                        Icon(if (s.isFollowed(team)) Icons.Filled.Notifications else Icons.Filled.NotificationsNone, null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (s.isFollowed(team)) "Following" else "Follow")
                    }
                }
            }
            if (isMine) Text("You get a notification when your team's result comes in.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (fixtures.state is LoadState.Loading) LoadBox(fixtures) {}
    if (fixtures.state is LoadState.Failed) LoadBox(fixtures, div.fixturesUrl) {}

    // ---- next match / last result
    upcoming.firstOrNull()?.let { m ->
        SectionTitle("Next match")
        InfoCard(Modifier.clickable { selected = m }) {
            val home = m.isHome(team.name)
            Text("${Fmt.relative(m.epochDay) ?: Fmt.day(m.epochDay)}${m.time?.let { " · $it" } ?: ""} · ${if (home) "Home" else "Away"}",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(m.opponentOf(team.name), colourFn(m.opponentOf(team.name)), 32.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("v ${m.opponentOf(team.name)}", style = MaterialTheme.typography.titleMedium)
                    Text(Fmt.longDay(m.epochDay), style = MaterialTheme.typography.bodySmall)
                    m.venue?.let { Text("📍 $it", style = MaterialTheme.typography.bodySmall) }
                    table.data?.firstOrNull { Names.same(it.team, m.opponentOf(team.name)) }?.let { o ->
                        val oppForm = Form.resultsOf(o.team, matches).take(5).mapNotNull { it.outcomeFor(o.team) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("They're ${Fmt.ordinal(o.position)}, ${o.points} pts", style = MaterialTheme.typography.bodySmall)
                            FormPills(oppForm, 16.dp)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                AssistChip(onClick = { Actions.addToCalendar(ctx, m, div.name) }, label = { Text("Calendar") }, leadingIcon = { Icon(Icons.Filled.Event, null) })
                (m.venue ?: if (!m.isHome(team.name)) null else teamInfo?.postcode)?.let { place ->
                    AssistChip(onClick = { Actions.directions(ctx, place) }, label = { Text("Directions") }, leadingIcon = { Icon(Icons.Filled.Place, null) })
                }
                AssistChip(onClick = { Actions.share(ctx, Fmt.shareText(m, div.name)) }, label = { Text("Share") }, leadingIcon = { Icon(Icons.Filled.Share, null) })
            }
        }
    }
    results.firstOrNull()?.let { m ->
        SectionTitle("Last result")
        InfoCard(Modifier.clickable { selected = m }) {
            val o = m.outcomeFor(team.name)!!
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormPill(o, 28.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(Fmt.matchLine(m), style = MaterialTheme.typography.titleMedium)
                    Text(Fmt.longDay(m.epochDay), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    // ---- season record
    if (results.isNotEmpty()) {
        SectionTitle("Season so far")
        InfoCard {
            val home = results.filter { it.isHome(team.name) }
            val away = results.filter { !it.isHome(team.name) }
            fun rec(ms: List<Match>) = "W${ms.count { it.outcomeFor(team.name) == 'W' }} D${ms.count { it.outcomeFor(team.name) == 'D' }} L${ms.count { it.outcomeFor(team.name) == 'L' }}"
            fun gf(m: Match) = if (m.isHome(team.name)) m.homeScore!! else m.awayScore!!
            fun ga(m: Match) = if (m.isHome(team.name)) m.awayScore!! else m.homeScore!!
            val scored = results.sumOf { gf(it) }
            val conceded = results.sumOf { ga(it) }
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                StatBox("scored", scored.toString())
                StatBox("conceded", conceded.toString())
                StatBox("clean sheets", results.count { ga(it) == 0 }.toString())
                StatBox("goals / game", "%.1f".format(scored.toDouble() / results.size))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Overall ${rec(results)}   ·   Home ${rec(home)}   ·   Away ${rec(away)}", style = MaterialTheme.typography.bodyMedium)
            results.maxByOrNull { gf(it) - ga(it) }?.takeIf { gf(it) > ga(it) }?.let {
                Text("Biggest win: ${Fmt.matchLine(it)}", style = MaterialTheme.typography.bodySmall)
            }
            results.maxByOrNull { ga(it) - gf(it) }?.takeIf { ga(it) > gf(it) }?.let {
                Text("Heaviest defeat: ${Fmt.matchLine(it)}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    // ---- ground and colours
    SectionTitle("Ground & colours")
    InfoCard {
        val venue = teamInfo?.venueName ?: Form.homeVenue(team.name, matches)
        val address = teamInfo?.address
        if (venue == null && address == null) {
            Text(
                if (info.state is LoadState.Loading) "Looking up the home ground…" else "No ground listed on the team's page yet.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        venue?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        address?.takeIf { it != venue }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        val place = listOfNotNull(venue, teamInfo?.postcode ?: address).joinToString(", ").ifEmpty { null }
        place?.let { p ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                AssistChip(onClick = { Actions.directions(ctx, p) }, label = { Text("Directions") }, leadingIcon = { Icon(Icons.Filled.Place, null) })
                teamInfo?.websiteUrl?.let { w ->
                    AssistChip(onClick = { Actions.openUrl(ctx, w) }, label = { Text("Club website") }, leadingIcon = { Icon(Icons.Filled.Language, null) })
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColourSwatch(myColours.first); Spacer(Modifier.width(6.dp)); ColourSwatch(myColours.second)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    teamInfo?.colours ?: if (s.coloursOf(team.name) != null) "Your chosen colours" else "Colours not listed on the website",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (s.coloursOf(team.name) == null && parsedColours.isEmpty()) Text(
                    "Badge colours are made up until you set them.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { colourDialog = true }) { Icon(Icons.Filled.Palette, null); Spacer(Modifier.width(4.dp)); Text("Set") }
        }
    }

    // ---- players
    val st = stats.data
    val scorers = st?.of(StatKind.GOALS)?.rows.orEmpty().filter { Names.statBelongsTo(team.name, it.team) }
    val apps = st?.of(StatKind.APPEARANCES)?.rows.orEmpty().filter { Names.statBelongsTo(team.name, it.team) }
    if (scorers.isNotEmpty()) {
        SectionTitle("Top scorers")
        InfoCard {
            scorers.take(8).forEachIndexed { i, p -> PlayerLine(i + 1, p.player, "${p.value}") }
            TextButton(onClick = { nav.openDivision(div) }) { Text("Division top scorers") }
        }
    }
    if (apps.isNotEmpty()) {
        SectionTitle("Appearances")
        InfoCard { apps.take(25).forEachIndexed { i, p -> PlayerLine(i + 1, p.player, "${p.value}") } }
    }
    if (st != null && scorers.isEmpty() && apps.isEmpty()) {
        SectionTitle("Players")
        InfoCard {
            Text("No player stats for this team on the division's stats page yet.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { Actions.openUrl(ctx, div.statsUrl) }) { Text("Open stats page") }
        }
    }

    // ---- fixtures and results
    val colours = colourFn
    if (upcoming.size > 1) {
        SectionTitle("Fixtures")
        upcoming.forEach { m ->
            MatchRow(m, { Names.same(it, team.name) }, colours, showDate = true) { selected = m }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
    if (results.size > 1) {
        SectionTitle("Results")
        results.forEach { m ->
            MatchRow(m, { Names.same(it, team.name) }, colours, showDate = true) { selected = m }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
    Spacer(Modifier.height(24.dp))

    selected?.let { m ->
        MatchSheet(m, div.name, matches, colours,
            onTeam = { n, u -> selected = null; if (!Names.same(n, team.name)) nav.openTeam(TeamRef(n, u, div.url, div.name)) },
            onDismiss = { selected = null })
    }
    if (colourDialog) {
        ColourDialog(team.name, myColours, onDismiss = { colourDialog = false }) { c ->
            prefs.setColours(team.name, c); colourDialog = false
        }
    }
}

@Composable
private fun PlayerLine(rank: Int, name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank.", Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name, Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ColourSwatch(c: Color, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(c)
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourDialog(team: String, current: Pair<Color, Color>, onDismiss: () -> Unit, onSave: (KitColours?) -> Unit) {
    var primary by remember { mutableStateOf(current.first) }
    var secondary by remember { mutableStateOf(current.second) }
    val palette = Fmt.kitColours.map { Color(it.second) }.distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$team colours") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(team, primary to secondary, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Shirt and second colour, used for badges across the app.", style = MaterialTheme.typography.bodySmall)
                }
                Text("Shirt", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    palette.forEach { c -> ColourSwatch(c, c == primary) { primary = c } }
                }
                Text("Second colour", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    palette.forEach { c -> ColourSwatch(c, c == secondary) { secondary = c } }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(KitColours(primary.toArgb(), secondary.toArgb())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { onSave(null) }) { Text("Reset") } },
    )
}
