package com.lillystone.under30.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.AIRPORTS
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.FeedParser
import com.lillystone.under30.data.Prefs
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.airportGroupOf
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(open: (String) -> Unit) {
    val ctx = LocalContext.current
    val repo = Repo.get(ctx)
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    val feed by repo.feed.collectAsState()
    val loading by repo.loading.collectAsState()
    val error by repo.error.collectAsState()

    var from by remember { mutableStateOf(prefs.filterFrom) }
    var sort by remember { mutableStateOf(prefs.sort) }
    val tier by repo.tier.collectAsState()
    val excluded by repo.excluded.collectAsState()
    var max by remember(tier) { mutableFloatStateOf(tier.toFloat()) }

    val live = feed?.deals.orEmpty().filter { FeedParser.isLive(it, tier, excluded) }
    val shown = live
        .filter { (from == "ALL" || airportGroupOf(it.from) == from) && it.price <= minOf(max, tier.toFloat()) }
        .let { list ->
            when (sort) {
                "date" -> list.sortedWith(compareBy<Deal> { it.date ?: LocalDate.MAX }.thenBy { it.price })
                "new" -> list.sortedByDescending { it.foundAt ?: LocalDate.MIN }
                else -> list.sortedWith(compareBy<Deal> { it.price }.thenBy { it.date ?: LocalDate.MAX })
            }
        }
    val featured = shown.minByOrNull { it.price }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Runway).statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Flights under", color = Ink, style = MaterialTheme.typography.headlineMedium)
                        TierPicker(tier) { repo.setTier(it) }
                    }
                    if (loading) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), color = Ink, strokeWidth = 3.dp)
                    } else {
                        IconButton(onClick = { scope.launch { repo.refresh() } }) { Icon(Icons.Filled.Refresh, "Refresh", tint = Ink) }
                    }
                }
                Text("One way · next 10 months · ${hiddenLabel()}", color = Ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 16.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Stat(live.size.toString(), "deals live")
                    Stat(live.minOfOrNull { it.price }?.let { money(it) } ?: "–", "cheapest")
                    Stat(feed?.updated?.let { shortDate(it).substringAfter(' ') } ?: "–", "updated")
                }
            }
        }
        error?.let { msg ->
            item {
                Text(msg, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 20.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val opts = listOf("ALL" to "All airports") + AIRPORTS.map { it.code to it.name }
                item { CountriesChip() }
                items(opts) { (code, label) ->
                    FilterChip(
                        selected = from == code,
                        onClick = { from = code; prefs.filterFrom = code },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White),
                    )
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Max ${money(max.toDouble())}", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = max.coerceAtMost(tier.toFloat()), onValueChange = { max = it.toInt().toFloat() },
                    valueRange = 10f..tier.toFloat(), steps = tier - 11,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = Stamp, activeTrackColor = Stamp),
                )
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("price" to "Cheapest", "date" to "Soonest", "new" to "Newest").forEach { (k, l) ->
                    FilterChip(selected = sort == k, onClick = { sort = k; prefs.sort = k }, label = { Text(l) })
                }
            }
        }
        if (featured != null) {
            item { FeaturedCard(featured) { open(featured.id) } }
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    if (live.isEmpty()) "No deals under £$tier yet. Try a higher price, or show more countries." else "Nothing matches. Try another airport or a higher price.",
                    Modifier.fillMaxWidth().padding(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            item {
                Text("${shown.size} deal${if (shown.size == 1) "" else "s"}", Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown.filter { it.id != featured?.id }, key = { it.id }) { d -> DealRow(d) { open(d.id) } }
        }
    }
}

@Composable
private fun FeaturedCard(d: Deal, onClick: () -> Unit) {
    val wiki = rememberWiki(d)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(260.dp)) {
            DealPhoto(d, wiki, Modifier.fillMaxSize())
            Text("Cheapest right now", Modifier.padding(16.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 4.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
            if (isNew(d)) NewStamp(Modifier.align(Alignment.TopEnd).padding(16.dp))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(d.city, color = Color.White, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${d.country} · ${dateText(d)}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                }
                PricePill(d.price, big = true)
            }
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${d.fromName} → ${d.city}", style = MaterialTheme.typography.titleMedium)
                Text("${d.from} – ${d.to} · ${d.airline} · ${d.flight.removePrefix("About ")}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
        }
    }
}

@Composable
fun DealRow(d: Deal, onClick: () -> Unit) {
    val wiki = rememberWiki(d)
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            DealPhoto(d, wiki, Modifier.size(92.dp).clip(RoundedCornerShape(14.dp)), scrim = false)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.city, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (isNew(d)) NewStamp(Modifier.padding(start = 8.dp))
                }
                Text(d.country, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${d.from} → ${d.to} · ${dateText(d)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(d.airline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PricePill(d.price)
        }
    }
}

/** Big £30 / £40 / £50 switch in the header; the chosen band is drawn large. */
@Composable
private fun TierPicker(tier: Int, pick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FeedParser.TIERS.forEach { t ->
            val on = t == tier
            Text(
                "£$t",
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { pick(t) }
                    .background(if (on) Ink else Color.Transparent).padding(horizontal = 10.dp, vertical = 2.dp),
                color = if (on) Runway else Ink.copy(alpha = 0.55f),
                style = if (on) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
            )
        }
    }
}
