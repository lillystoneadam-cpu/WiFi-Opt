package com.lillystone.under30.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.AIRPORTS
import com.lillystone.under30.data.FeedParser
import com.lillystone.under30.data.Places
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.World
import com.lillystone.under30.data.airportGroupOf

/** Short label for the country filter, e.g. "UK and France hidden". */
@Composable
fun hiddenLabel(): String {
    val repo = Repo.get(LocalContext.current)
    val excluded by repo.excluded.collectAsState()
    if (excluded.isEmpty()) return "All countries"
    val names = excluded.map { shortCountry(it) }.sorted()
    return if (names.size <= 2) names.joinToString(" and ") + " hidden" else "${names.size} countries hidden"
}

fun shortCountry(cc: String): String = when (cc) {
    "GB" -> "UK"
    "US" -> "USA"
    else -> World.countryName(cc) ?: cc
}

/** Chip that opens the country picker. */
@Composable
fun CountriesChip(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    AssistChip(
        onClick = { open = true },
        label = { Text(hiddenLabel()) },
        leadingIcon = { Icon(Icons.Filled.Public, null) },
        modifier = modifier,
    )
    if (open) CountrySheet { open = false }
}

/** Settings-style row that opens the country picker. */
@Composable
fun CountriesButton() {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Countries", style = MaterialTheme.typography.titleMedium)
            Text(hiddenLabel(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = { open = true }) { Text("Choose") }
    }
    if (open) CountrySheet { open = false }
}

/** Every country in the world, searchable, with an on/off switch each. Countries with deals come first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountrySheet(onDismiss: () -> Unit) {
    val repo = Repo.get(LocalContext.current)
    val feed by repo.feed.collectAsState()
    val excluded by repo.excluded.collectAsState()
    var query by remember { mutableStateOf("") }
    val deals = feed?.deals.orEmpty().filter { FeedParser.isLive(it) }
    val counts = deals.groupingBy { it.cc }.eachCount()
    val q = query.trim().lowercase()
    val all = World.countries.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.cc.equals(q, true) }
    val withDeals = all.filter { (counts[it.cc] ?: 0) > 0 }.sortedByDescending { counts[it.cc] ?: 0 }
    val rest = all.filter { (counts[it.cc] ?: 0) == 0 }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("Countries", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Switch off any country you don't want. Hidden countries are left out of deals, the calendar, the map and alerts. " +
                    "${World.countries.size - excluded.size} of ${World.countries.size} shown.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Search countries") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp),
            )
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = { repo.setExcluded(emptySet()) }) { Text("Show all") }
                TextButton(onClick = { repo.setExcluded(World.countries.map { it.cc }.toSet() - counts.keys) }) { Text("Only with deals") }
                TextButton(onClick = { repo.setExcluded(FeedParser.DEFAULT_EXCLUDED) }) { Text("Hide UK & France") }
            }
            LazyColumn(Modifier.heightIn(max = 520.dp)) {
                if (withDeals.isNotEmpty()) {
                    item { SheetHeader("With deals now") }
                    items(withDeals, key = { "d" + it.cc }) { c -> CountryRow(c.cc, c.name, counts[c.cc] ?: 0, c.cc !in excluded, excluded, repo) }
                }
                if (rest.isNotEmpty()) {
                    item { SheetHeader(if (q.isEmpty()) "All other countries" else "Other matches") }
                    items(rest, key = { "r" + it.cc }) { c -> CountryRow(c.cc, c.name, 0, c.cc !in excluded, excluded, repo) }
                }
                if (all.isEmpty()) item { Text("No country matches \"$query\"", Modifier.padding(vertical = 16.dp)) }
            }
        }
    }
}

@Composable
private fun SheetHeader(text: String) {
    Text(text, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CountryRow(cc: String, name: String, n: Int, on: Boolean, excluded: Set<String>, repo: Repo) {
    Row(
        Modifier.fillMaxWidth().clickable { repo.setExcluded(if (on) excluded + cc else excluded - cc) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (n == 0) "No deals right now" else "$n deal${if (n == 1) "" else "s"} up to £100",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = on,
            onCheckedChange = { c -> repo.setExcluded(if (c) excluded - cc else excluded + cc) },
            colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Runway),
        )
    }
}

/**
 * The shared filter row used on Deals, Calendar and Map: price band (optional), countries and departure airport.
 * Every choice is stored once in [Repo], so all three tabs change together and a fresh list is fetched.
 * Departure chips cover the home airports plus any other airport that has deals in the feed.
 */
@Composable
fun FilterBar(includeTier: Boolean) {
    val repo = Repo.get(LocalContext.current)
    val from by repo.from.collectAsState()
    val tier by repo.tier.collectAsState()
    val feed by repo.feed.collectAsState()
    val others = feed?.deals.orEmpty().map { airportGroupOf(it.from) }.distinct()
        .filter { g -> AIRPORTS.none { it.code == g } }.sorted()
    val opts = listOf("ALL" to "All airports") + AIRPORTS.map { it.code to it.name } + others.map { it to Places.cityOf(it) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (includeTier) {
            items(FeedParser.TIERS) { t ->
                FilterChip(
                    selected = tier == t,
                    onClick = { repo.setTier(t) },
                    label = { Text("Under £$t") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Runway, selectedLabelColor = Ink),
                )
            }
        }
        item { CountriesChip() }
        items(opts) { (code, label) ->
            FilterChip(
                selected = from == code,
                onClick = { repo.setFrom(code) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White),
            )
        }
    }
}
