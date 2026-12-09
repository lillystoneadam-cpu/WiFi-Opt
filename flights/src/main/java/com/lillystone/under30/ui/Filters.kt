package com.lillystone.under30.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.lillystone.under30.data.Repo

/** Short label for the country filter, e.g. "UK and France hidden". */
@Composable
fun hiddenLabel(): String {
    val repo = Repo.get(LocalContext.current)
    val excluded by repo.excluded.collectAsState()
    val feed by repo.feed.collectAsState()
    if (excluded.isEmpty()) return "All countries"
    val names = excluded.map { cc -> countryName(cc, feed?.deals.orEmpty().firstOrNull { it.cc == cc }?.country) }.sorted()
    return if (names.size <= 2) names.joinToString(" and ") + " hidden" else "${names.size} countries hidden"
}

fun countryName(cc: String, fromFeed: String?): String = when {
    !fromFeed.isNullOrBlank() -> if (cc == "GB") "UK" else fromFeed
    cc == "GB" -> "UK"
    cc == "FR" -> "France"
    else -> cc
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountrySheet(onDismiss: () -> Unit) {
    val repo = Repo.get(LocalContext.current)
    val feed by repo.feed.collectAsState()
    val excluded by repo.excluded.collectAsState()
    val deals = feed?.deals.orEmpty().filter { FeedParser.isLive(it) }
    // Every country in the feed, plus the UK and France so they can always be switched back on.
    val countries = (deals.filter { it.cc.isNotBlank() }.map { it.cc to countryName(it.cc, it.country) } +
        listOf("GB" to "UK", "FR" to "France") + excluded.map { it to countryName(it, null) })
        .distinctBy { it.first }
        .sortedBy { it.second }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Countries", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Switch off any country you don't want. Hidden countries are left out of deals, the calendar, the map and alerts.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { repo.setExcluded(emptySet()) }) { Text("Show all") }
                TextButton(onClick = { repo.setExcluded(FeedParser.DEFAULT_EXCLUDED) }) { Text("Hide UK and France") }
            }
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(countries, key = { it.first }) { (cc, name) ->
                    val n = deals.count { it.cc == cc }
                    val on = cc !in excluded
                    Row(
                        Modifier.fillMaxWidth().clickable { repo.setExcluded(if (on) excluded + cc else excluded - cc) }.padding(vertical = 8.dp),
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
            }
        }
    }
}

/**
 * The shared filter row used on Deals, Calendar and Map: price band (optional), countries and airport.
 * Every choice is stored once in [Repo], so all three tabs change together and a fresh list is fetched.
 */
@Composable
fun FilterBar(includeTier: Boolean) {
    val repo = Repo.get(LocalContext.current)
    val from by repo.from.collectAsState()
    val tier by repo.tier.collectAsState()
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
        val opts = listOf("ALL" to "All airports") + AIRPORTS.map { it.code to it.name }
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
