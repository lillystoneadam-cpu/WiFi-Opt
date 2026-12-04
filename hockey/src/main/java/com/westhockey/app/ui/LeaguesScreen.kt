package com.westhockey.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.westhockey.app.data.Division
import com.westhockey.app.data.Gender
import com.westhockey.app.data.Repository
import com.westhockey.app.data.TeamIndex
import com.westhockey.app.data.TeamRef
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaguesScreen() {
    val repo = LocalRepo.current
    val prefs = LocalPrefs.current
    val nav = LocalNav.current
    val s = settings()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var gender by rememberSaveable { mutableStateOf<String?>(null) }
    var addDialog by remember { mutableStateOf(false) }
    val divisions = rememberLoad(s.customDivisions) { repo.divisions(it, s.customDivisions) }
    val index by TeamIndex.state.collectAsStateWithLifecycle()

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("West Hockey League") },
            actions = {
                IconButton(onClick = divisions.refresh) { Icon(Icons.Filled.Refresh, "Refresh") }
                IconButton(onClick = { Actions.openUrl(ctx, Repository.WEST_LEAGUE_PAGE) }) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open West Hockey League website")
                }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                placeholder = { Text("Search divisions or teams") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = gender == null, onClick = { gender = null }, label = { Text("All") })
                Gender.entries.forEach { g ->
                    FilterChip(selected = gender == g.name, onClick = { gender = g.name }, label = { Text(g.label) })
                }
            }
            LoadBox(divisions, Repository.WEST_LEAGUE_PAGE, "No divisions found", { it.isEmpty() }, Repository.LEAGUE_PAGES) { all ->
                val shown = all.filter { d ->
                    (gender == null || d.gender.name == gender) &&
                        (query.isBlank() || d.name.contains(query, true))
                }
                val teamHits = remember(query, index.entries) { TeamIndex.search(query) }
                LazyColumn(Modifier.fillMaxSize()) {
                    if (query.length >= 2) {
                        item { SectionTitle("Teams") }
                        if (!index.done) item {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                if (index.running) {
                                    Text("Reading every division's table… ${index.loaded} of ${index.total}", style = MaterialTheme.typography.bodySmall)
                                    LinearProgressIndicator(progress = { if (index.total == 0) 0f else index.loaded / index.total.toFloat() },
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                                } else {
                                    Text("To find a team, the app reads every division's table once (about a minute, then saved).",
                                        style = MaterialTheme.typography.bodySmall)
                                    FilledTonalButton(onClick = { scope.launch { TeamIndex.build(repo, all) } }) { Text("Search all teams") }
                                }
                            }
                        }
                        items(teamHits.take(30)) { e ->
                            ListItem(
                                headlineContent = { Text(e.team) },
                                supportingContent = { Text("${e.division.gender.label} · ${e.division.shortName} · ${Fmt.ordinal(e.position)}") },
                                leadingContent = { TeamBadge(e.team, teamColours(e.team, s.coloursOf(e.team)), 34.dp) },
                                modifier = Modifier.clickable { nav.openTeam(TeamRef(e.team, e.url, e.division.url, e.division.name)) },
                            )
                        }
                        if (index.done && teamHits.isEmpty()) item {
                            Text("No team matches \"$query\".", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        item { SectionTitle("Divisions") }
                    }
                    val favs = shown.filter { it.url in s.favouriteDivisions }
                    if (favs.isNotEmpty() && query.isBlank()) {
                        item { SectionTitle("★ Favourites") }
                        items(favs, key = { "fav" + it.url }) { d -> DivisionRow(d, true, nav.openDivision) { prefs.toggleFavouriteDivision(d.url) } }
                    }
                    shown.groupBy { it.gender }.forEach { (g, ds) ->
                        ds.groupBy { tierLabel(it.tier) }.forEach { (tier, list) ->
                            item(key = "h$g$tier") { SectionTitle("${g.label} · $tier") }
                            items(list, key = { it.url }) { d ->
                                DivisionRow(d, d.url in s.favouriteDivisions, nav.openDivision) { prefs.toggleFavouriteDivision(d.url) }
                            }
                        }
                    }
                    item {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Can't see a division? Open it on the England Hockey website, copy the link and add it here.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { addDialog = true }) { Icon(Icons.Filled.Add, null); Text(" Add a division by link") }
                        }
                    }
                }
            }
        }
    }
    if (addDialog) AddDivisionDialog(onDismiss = { addDialog = false }) { link ->
        prefs.update { it.copy(customDivisions = (it.customDivisions + link).distinct()) }
        addDialog = false
    }
}

private fun tierLabel(tier: Int) = when (tier) {
    0 -> "Premier"
    99 -> "Other divisions"
    else -> "Division $tier"
}

@Composable
private fun DivisionRow(d: Division, favourite: Boolean, open: (Division) -> Unit, toggleFav: () -> Unit) {
    ListItem(
        headlineContent = { Text(d.shortName) },
        supportingContent = { Text(d.name, style = MaterialTheme.typography.bodySmall) },
        trailingContent = {
            IconButton(onClick = toggleFav) {
                if (favourite) Icon(Icons.Filled.Star, "Remove from favourites", tint = DrawColour)
                else Icon(Icons.Filled.StarBorder, "Add to favourites")
            }
        },
        modifier = Modifier.clickable { open(d) },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
}

@Composable
fun AddDivisionDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var link by remember { mutableStateOf("") }
    val ok = link.contains("/competitions/")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a division") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paste the link of the division's table, fixtures or stats page, e.g. https://www.englandhockey.co.uk/competitions/…/table",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = link, onValueChange = { link = it.trim() }, singleLine = true, placeholder = { Text("Link") })
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onAdd(Repository.divisionFromLink(link).url) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
