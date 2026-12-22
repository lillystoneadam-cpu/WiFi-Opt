package com.lillystone.under30.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.AIRPORTS
import com.lillystone.under30.data.Nights
import com.lillystone.under30.data.PlaceHit
import com.lillystone.under30.data.Prefs
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.World
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthLong = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val monthChip = DateTimeFormatter.ofPattern("MMM yy", Locale.UK)

/** "" = everywhere, "cc:ES" = a whole country, otherwise an airport code. */
private fun toLabel(to: String): String = when {
    to.isBlank() -> "Everywhere"
    to.startsWith("cc:") -> (World.countryName(to.removePrefix("cc:")) ?: to.removePrefix("cc:")) + " (any airport)"
    else -> airportLabel(to)
}

private fun airportLabel(code: String): String = World.airport(code)?.let { a ->
    "${a.city} (${a.code}), ${World.countryName(a.cc) ?: a.cc}"
} ?: code

private fun toPlain(to: String): String = when {
    to.isBlank() -> "anywhere"
    to.startsWith("cc:") -> World.countryName(to.removePrefix("cc:")) ?: to.removePrefix("cc:")
    else -> World.airport(to)?.let { "${it.city} (${it.code})" } ?: to
}

private fun monthOf(m: String): YearMonth? = runCatching { YearMonth.parse(m) }.getOrNull()

private fun skyscanner(from: String, to: String, month: String, isReturn: Boolean): String {
    val rtn = if (isReturn) 1 else 0
    val ym = monthOf(month)?.let { "&oym=" + it.format(DateTimeFormatter.ofPattern("yyMM")) + "&selectedoday=01" } ?: ""
    val f = from.lowercase()
    return when {
        to.isBlank() -> "https://www.skyscanner.net/transport/flights-from/$f/?adultsv2=1&rtn=$rtn$ym"
        to.startsWith("cc:") -> "https://www.skyscanner.net/transport/flights/$f/${to.removePrefix("cc:").lowercase()}/?adultsv2=1&rtn=$rtn$ym"
        else -> "https://www.skyscanner.net/transport/flights/$f/${to.lowercase()}/?adultsv2=1&rtn=$rtn$ym"
    }
}

private fun google(from: String, to: String, month: String, isReturn: Boolean, nights: String): String {
    val kind = if (isReturn) "round trip" else "one way"
    val stay = Nights.range(nights)?.takeIf { isReturn }?.let { " for ${it.first} to ${it.last} nights" } ?: ""
    val fromTxt = World.airport(from)?.let { "${it.city} (${it.code})" } ?: from
    val when_ = monthOf(month)?.let { " in " + it.format(monthLong) } ?: ""
    return if (to.isBlank()) {
        "https://www.google.com/travel/explore?q=${Uri.encode("$kind flights from $fromTxt$when_$stay")}&curr=GBP"
    } else {
        "https://www.google.com/travel/flights?q=${Uri.encode("$kind flights from $fromTxt to ${toPlain(to)}$when_$stay")}&curr=GBP"
    }
}

private fun kayak(from: String, to: String, month: String, isReturn: Boolean, nights: String): String {
    // Kayak needs real dates: the 1st of the month (or today), and back after the shortest chosen stay.
    val out = monthOf(month)?.atDay(1)?.let { maxOf(it, LocalDate.now()) } ?: if (isReturn) LocalDate.now().plusMonths(1) else null
    val day = out?.let { d -> "$d" + if (isReturn) "/${d.plusDays((Nights.range(nights)?.first ?: 7).toLong())}" else "" }
    return if (to.isBlank() || to.startsWith("cc:")) "https://www.kayak.co.uk/explore/${from.uppercase()}-anywhere"
    else "https://www.kayak.co.uk/flights/${from.uppercase()}-${to.uppercase()}" + (day?.let { "/$it" } ?: "") + "?sort=price_a"
}

@Composable
fun SearchScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val repo = Repo.get(ctx)
    val tier by repo.tier.collectAsState()
    val isReturn by repo.isReturn.collectAsState()
    val nights by repo.nights.collectAsState()
    val cs = MaterialTheme.colorScheme
    var from by remember { mutableStateOf(prefs.searchFrom) }
    var to by remember { mutableStateOf(prefs.searchTo) }
    var month by remember { mutableStateOf(prefs.searchMonth) }
    var recent by remember { mutableStateOf(prefs.recent) }
    var picking by remember { mutableStateOf<String?>(null) } // "from" or "to"
    val months = (0..10).map { YearMonth.now().plusMonths(it.toLong()) }

    fun go(url: String) {
        val key = "$from|$to|$month"
        recent = (listOf(key) + recent.filter { it != key }).take(8)
        prefs.recent = recent
        openUrl(ctx, url)
    }

    LazyColumn(Modifier.fillMaxSize().background(cs.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(20.dp)) {
                Text("Search anywhere", color = Runway, style = MaterialTheme.typography.displayMedium)
                Text(
                    "Any airport in the world to anywhere: another airport, a whole country, or everywhere. Opens the live cheapest fares.",
                    Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Box {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        PickRow(Icons.Filled.FlightTakeoff, "From", airportLabel(from)) { picking = "from" }
                        HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp), color = cs.outlineVariant)
                        PickRow(if (to.isBlank()) Icons.Filled.Public else Icons.Filled.FlightLand, "To", toLabel(to)) { picking = "to" }
                    }
                    // Swap only makes sense airport to airport.
                    if (to.isNotBlank() && !to.startsWith("cc:")) {
                        IconButton(
                            onClick = { val f = from; from = to; to = f; prefs.searchFrom = from; prefs.searchTo = to },
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).background(Runway, CircleShape),
                        ) { Icon(Icons.Filled.SwapVert, "Swap", tint = Ink) }
                    }
                }
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(false to "One way", true to "Return")) { (r, l) ->
                    FilterChip(selected = isReturn == r, onClick = { repo.setReturn(r) }, label = { Text(l) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White))
                }
                if (isReturn) items(Nights.OPTIONS) { n ->
                    FilterChip(selected = nights == n, onClick = { repo.setNights(n) }, label = { Text(Nights.label(n)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Runway, selectedLabelColor = Ink))
                }
            }
        }
        item {
            Text("When", Modifier.padding(start = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = month.isBlank(), onClick = { month = ""; prefs.searchMonth = "" }, label = { Text("Any time") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White))
                }
                items(months) { m ->
                    val k = m.toString()
                    FilterChip(selected = month == k, onClick = { month = k; prefs.searchMonth = k }, label = { Text(m.format(monthChip)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White))
                }
            }
        }
        item {
            Column(Modifier.padding(16.dp)) {
                Button(
                    onClick = { go(skyscanner(from, to, month, isReturn)) }, modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Runway, contentColor = Ink),
                ) { Icon(Icons.Filled.Search, null, Modifier.padding(end = 8.dp)); Text("Search Skyscanner") }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { go(google(from, to, month, isReturn, nights)) }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Google Flights") }
                    OutlinedButton(onClick = { go(kayak(from, to, month, isReturn, nights)) }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Kayak") }
                }
                Text(
                    "${if (isReturn) "Return" else "One way"}, cheapest first. Sort by price there and look for fares under £$tier.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle("Recent searches", Modifier.padding(horizontal = 20.dp)) }
            items(recent) { r ->
                val p = r.split('|')
                if (p.size == 3) {
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            from = p[0]; to = p[1]; month = p[2]
                            prefs.searchFrom = from; prefs.searchTo = to; prefs.searchMonth = month
                        }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.History, null, Modifier.padding(end = 14.dp), tint = cs.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text("${World.airport(p[0])?.city ?: p[0]} → ${toPlain(p[1]).replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(monthOf(p[2])?.format(monthLong) ?: "Any time", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            SectionTitle("Quick: everywhere from home", Modifier.padding(horizontal = 20.dp))
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AIRPORTS.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.name, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { openUrl(ctx, skyscannerEverywhere(a.code, isReturn)) }) { Text("Skyscanner") }
                        OutlinedButton(onClick = { openUrl(ctx, googleExplore(a.name, isReturn)) }, Modifier.padding(start = 8.dp)) { Text("Map") }
                    }
                }
            }
        }
        item {
            SectionTitle("Tips for cheap fares", Modifier.padding(horizontal = 20.dp))
            Column(Modifier.padding(horizontal = 20.dp)) {
                listOf(
                    "Midweek flights (Tuesday to Thursday) are usually the cheapest.",
                    "Cheap fares are hand luggage only. Check the bag size before you book.",
                    "Ryanair's big sales tend to land around Boxing Day and in January.",
                    "Searching to a whole country or \"Everywhere\" shows the cheapest places first.",
                    "Book two one-way tickets on different airlines if that's cheaper than a return.",
                ).forEach { Text("•  $it", Modifier.padding(vertical = 5.dp), style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }

    picking?.let { which ->
        PlacePicker(
            forTo = which == "to",
            onDismiss = { picking = null },
            onPick = { v ->
                if (which == "from") { from = v; prefs.searchFrom = v } else { to = v; prefs.searchTo = v }
                picking = null
            },
        )
    }
}

@Composable
private fun PickRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = Stamp)
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 56.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Type to find any airport (and, for "to", any country or everywhere). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacePicker(forTo: Boolean, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val hits = remember(q) { World.search(q, includeCountries = forTo) }
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(if (forTo) "Where to?" else "Flying from", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                placeholder = { Text(if (forTo) "City, airport, code or country" else "City, airport or code") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp),
            )
            LazyColumn(Modifier.heightIn(max = 520.dp).padding(top = 8.dp)) {
                if (forTo && q.isBlank()) {
                    item { HitRow(Icons.Filled.Public, "Everywhere", "Cheapest places first") { onPick("") } }
                }
                if (q.isBlank()) {
                    item { Text("Your airports", Modifier.padding(top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant) }
                    items(listOf("BRS", "BHX", "LHR", "LGW", "STN", "LTN", "SEN", "LCY")) { c ->
                        val a = World.airport(c)
                        HitRow(Icons.Filled.FlightTakeoff, a?.city ?: c, c + " · United Kingdom") { onPick(c) }
                    }
                    item {
                        Text(
                            "Or type any of ${World.airports.size} airports in ${World.airports.map { it.cc }.distinct().size} countries.",
                            Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
                items(hits) { h ->
                    when (h) {
                        is PlaceHit.Country -> HitRow(Icons.Filled.Public, h.c.name, "Whole country, any airport") { onPick("cc:" + h.c.cc) }
                        is PlaceHit.Airport -> HitRow(
                            Icons.Filled.FlightLand, "${h.a.city} (${h.a.code})", World.countryName(h.a.cc) ?: h.a.cc,
                        ) { onPick(h.a.code) }
                    }
                }
                if (q.isNotBlank() && hits.isEmpty()) {
                    item {
                        Column(Modifier.padding(vertical = 16.dp)) {
                            Text("Nothing found for \"$q\".")
                            if (q.trim().length == 3) {
                                OutlinedButton(onClick = { onPick(q.trim().uppercase()) }, Modifier.padding(top = 8.dp)) { Text("Use airport code ${q.trim().uppercase()}") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HitRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.padding(end = 14.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
