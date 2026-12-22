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
import androidx.compose.material.icons.filled.FlightTakeoff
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
import com.lillystone.under30.data.FeedParser
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.World
import com.lillystone.under30.data.Match
import com.lillystone.under30.data.Nights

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
    val isReturn by repo.isReturn.collectAsState()
    val excluded by repo.excluded.collectAsState()
    var query by remember { mutableStateOf("") }
    val deals = repo.countable(feed, isReturn)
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
                if (n == 0) "No deals right now" else "$n deal${if (n == 1) "" else "s"}",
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

/** Quick departure choices shown as chips; anything else is picked from the full UK list. */
private val QUICK_FROM = listOf("UK", "LON", "BRS", "BHX", "MAN", "EDI", "GLA")

/**
 * The shared filter rows used on Deals, Calendar and Map:
 * One way or Return (with a length of stay), From (any UK airport, London, or any single airport), To (anywhere, a world region or a country),
 * then the price band (optional) and the country filter. Every choice is stored once in [Repo],
 * so all tabs change together and a fresh list is fetched straight away.
 */
@Composable
fun FilterBar(includeTier: Boolean, includeDates: Boolean = false) {
    val repo = Repo.get(LocalContext.current)
    val from by repo.from.collectAsState()
    val to by repo.to.collectAsState()
    val tier by repo.tier.collectAsState()
    val isReturn by repo.isReturn.collectAsState()
    val nights by repo.nights.collectAsState()
    val dates by repo.dates.collectAsState()
    var fromSheet by remember { mutableStateOf(false) }
    var toSheet by remember { mutableStateOf(false) }
    val black = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White)

    // One way or return, and how long to stay
    LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        item { RowLabel("Trip") }
        item { FilterChip(selected = !isReturn, onClick = { repo.setReturn(false) }, label = { Text("One way") }, colors = black) }
        item { FilterChip(selected = isReturn, onClick = { repo.setReturn(true) }, label = { Text("Return") }, colors = black) }
        // On the Deals tab, picking both days of a return already sets how long you stay.
        if (isReturn && !(includeDates && dates.fixesStay(true))) {
            items(Nights.OPTIONS) { n ->
                FilterChip(
                    selected = nights == n, onClick = { repo.setNights(n) }, label = { Text(Nights.label(n)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Runway, selectedLabelColor = Ink),
                )
            }
        }
    }
    if (includeDates) DateRow(dates, isReturn) { repo.setDates(it) }
    // From
    LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        item { RowLabel("From") }
        val chips = if (from in QUICK_FROM) QUICK_FROM else listOf(from) + QUICK_FROM
        items(chips) { f ->
            FilterChip(selected = from == f, onClick = { repo.setFrom(f) }, label = { Text(Match.fromLabel(f)) }, colors = black)
        }
        item { AssistChip(onClick = { fromSheet = true }, label = { Text("More airports") }, leadingIcon = { Icon(Icons.Filled.FlightTakeoff, null) }) }
    }
    // To
    LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        item { RowLabel("To") }
        val base = listOf("ALL") + World.REGIONS.map { "R:$it" }
        val chips = if (to in base) base else listOf(to) + base
        items(chips) { t ->
            FilterChip(selected = to == t, onClick = { repo.setTo(t) }, label = { Text(Match.toLabel(t)) }, colors = black)
        }
        item { AssistChip(onClick = { toSheet = true }, label = { Text("A country") }, leadingIcon = { Icon(Icons.Filled.Public, null) }) }
    }
    // Price band and hidden countries
    LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        item { CountriesChip() }
        if (includeTier) {
            items(FeedParser.tiers(isReturn)) { t ->
                FilterChip(
                    selected = tier == t, onClick = { repo.setTier(t) }, label = { Text("Under £$t") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Runway, selectedLabelColor = Ink),
                )
            }
        }
    }
    if (fromSheet) FromSheet(onDismiss = { fromSheet = false }) { repo.setFrom(it); fromSheet = false }
    if (toSheet) ToSheet(onDismiss = { toSheet = false }) { repo.setTo(it); toSheet = false }
}

@Composable
private fun RowLabel(text: String) {
    Text(text, Modifier.padding(end = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Every UK airport, plus "any airport" and any other departure airport that appears in the deals. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FromSheet(onDismiss: () -> Unit, pick: (String) -> Unit) {
    val repo = Repo.get(LocalContext.current)
    val feed by repo.feed.collectAsState()
    val isReturn by repo.isReturn.collectAsState()
    var q by remember { mutableStateOf("") }
    val counts = repo.countable(feed, isReturn).groupingBy { it.from }.eachCount()
    val uk = World.ukAirports().sortedBy { it.city }
    val abroad = counts.keys.filter { !Match.isUk(it) }.mapNotNull { World.airport(it) }
    val needle = q.trim().lowercase()
    fun ok(code: String, city: String) = needle.isEmpty() || city.lowercase().contains(needle) || code.lowercase() == needle
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("Flying from", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Search UK airports") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            LazyColumn(Modifier.heightIn(max = 520.dp).padding(top = 6.dp)) {
                if (needle.isEmpty()) {
                    item { PickLine("Any UK airport", "Every airport in the UK, Channel Islands and Isle of Man") { pick("UK") } }
                    item { PickLine("London (all airports)", "Heathrow, Gatwick, Stansted, Luton, Southend, City") { pick("LON") } }
                    item { PickLine("Any airport", "Every departure airport in the deals") { pick("ALL") } }
                }
                item { SheetHeader("UK airports") }
                items(uk.filter { ok(it.code, it.city) }, key = { "u" + it.code }) { a ->
                    val n = counts[a.code] ?: 0
                    PickLine("${a.city} (${a.code})", if (n == 0) "No deals right now" else "$n deal${if (n == 1) "" else "s"}") { pick(a.code) }
                }
                val other = abroad.filter { ok(it.code, it.city) }
                if (other.isNotEmpty()) {
                    item { SheetHeader("Other airports with deals") }
                    items(other, key = { "o" + it.code }) { a ->
                        PickLine("${a.city} (${a.code})", World.countryName(a.cc) ?: a.cc) { pick(a.code) }
                    }
                }
            }
        }
    }
}

/** Every country in the world as a destination, searchable, with how many deals go there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToSheet(onDismiss: () -> Unit, pick: (String) -> Unit) {
    val repo = Repo.get(LocalContext.current)
    val feed by repo.feed.collectAsState()
    val isReturn by repo.isReturn.collectAsState()
    var q by remember { mutableStateOf("") }
    val counts = repo.countable(feed, isReturn).groupingBy { it.cc }.eachCount()
    val needle = q.trim().lowercase()
    val list = World.countries.filter { needle.isEmpty() || it.name.lowercase().contains(needle) || it.cc.equals(needle, true) }
        .sortedWith(compareByDescending<com.lillystone.under30.data.CountryInfo> { counts[it.cc] ?: 0 }.thenBy { it.name })
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("Going to", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Search any country") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            LazyColumn(Modifier.heightIn(max = 520.dp).padding(top = 6.dp)) {
                if (needle.isEmpty()) {
                    item { PickLine("Anywhere", "Every destination in the world") { pick("ALL") } }
                    item { SheetHeader("Regions") }
                    items(World.REGIONS) { r ->
                        val n = counts.filterKeys { World.region(it) == r }.values.sum()
                        PickLine(r, if (n == 0) "No deals right now" else "$n deal${if (n == 1) "" else "s"}") { pick("R:$r") }
                    }
                    item { SheetHeader("Countries") }
                }
                items(list, key = { it.cc }) { c ->
                    val n = counts[c.cc] ?: 0
                    PickLine(c.name, (if (n == 0) "No deals right now" else "$n deal${if (n == 1) "" else "s"}") + " · ${c.region}") { pick("C:" + c.cc) }
                }
            }
        }
    }
}

@Composable
private fun PickLine(title: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
