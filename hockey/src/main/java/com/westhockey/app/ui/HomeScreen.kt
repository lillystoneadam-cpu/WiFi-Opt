package com.westhockey.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.westhockey.app.data.Division
import com.westhockey.app.data.Form
import com.westhockey.app.data.Names
import com.westhockey.app.data.TeamRef

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val s = settings()
    val nav = LocalNav.current
    var tick by remember { mutableIntStateOf(0) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(s.myTeam?.name ?: "West Hockey") },
            actions = { if (s.myTeam != null) IconButton(onClick = { tick++ }) { Icon(Icons.Filled.Refresh, "Refresh") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            val my = s.myTeam
            if (my == null) {
                InfoCard(Modifier.padding(top = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SportsHockey, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Welcome", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Pick your team to see its position, form, next match, results, scorers, appearances and home ground " +
                            "here, and to get a notification when a result comes in.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Text("Leagues → your division → tap your team → Set as my team.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = nav.openLeagues, modifier = Modifier.padding(top = 8.dp)) { Text("Choose my team") }
                }
            } else {
                TeamDashboard(my, s, tick)
            }
            val others = s.followed.filter { my == null || it.key != my.key }
            if (others.isNotEmpty()) {
                SectionTitle("Teams you follow")
                others.forEach { FollowedTeamCard(it, tick) }
                Spacer(Modifier.padding(12.dp))
            }
        }
    }
}

/** Short card for a followed team: last result and next match. */
@Composable
private fun FollowedTeamCard(team: TeamRef, tick: Int) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val s = settings()
    val div = remember(team.divisionUrl) {
        Division(team.divisionName, team.divisionUrl, Names.genderOf(team.divisionName), Names.tierOf(team.divisionName))
    }
    val fixtures = rememberLoad(team.divisionUrl + "#f$tick") { repo.fixtures(div, it || tick > 0) }
    val ms = fixtures.data.orEmpty()
    val last = Form.resultsOf(team.name, ms).firstOrNull()
    val next = Form.upcomingOf(team.name, ms, Fmt.today()).firstOrNull()
    InfoCard(Modifier.clickable { nav.openTeam(team) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeamBadge(team.name, teamColours(team.name, s.coloursOf(team.name)), 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(team.name, style = MaterialTheme.typography.titleMedium)
                Text(div.shortName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when {
                    fixtures.state is LoadState.Loading -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
                    fixtures.state is LoadState.Failed -> Text("Couldn't load fixtures", style = MaterialTheme.typography.bodySmall)
                }
                last?.let { Text("Last: ${Fmt.matchLine(it)}", style = MaterialTheme.typography.bodySmall) }
                next?.let {
                    Text("Next: v ${it.opponentOf(team.name)} · ${Fmt.relative(it.epochDay) ?: Fmt.day(it.epochDay)}${it.time?.let { t -> " $t" } ?: ""}",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            FormPills(Form.resultsOf(team.name, ms).take(5).mapNotNull { it.outcomeFor(team.name) }, 16.dp)
        }
    }
}
