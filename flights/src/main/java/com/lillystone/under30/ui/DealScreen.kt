package com.lillystone.under30.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.Repo

@Composable
fun DealScreen(id: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val feed by Repo.get(ctx).feed.collectAsState()
    val d = feed?.deals?.firstOrNull { it.id == id }
    if (d == null) {
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("This deal has gone. Fares change fast!", Modifier.align(Alignment.Center))
        }
        return
    }
    DealDetail(d, back)
}

@Composable
private fun DealDetail(d: Deal, back: () -> Unit) {
    val ctx = LocalContext.current
    val wiki = rememberWiki(d)
    val cs = MaterialTheme.colorScheme

    LazyColumn(Modifier.fillMaxSize().background(cs.background), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(340.dp)) {
                DealPhoto(d, wiki, Modifier.fillMaxSize())
                Row(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundIcon({ Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }, back)
                    RoundIcon({ Icon(Icons.Filled.Share, "Share", tint = Color.White) }) { shareDeal(ctx, d) }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                    if (isNew(d)) NewStamp(Modifier.padding(bottom = 8.dp))
                    Text(d.city, color = Color.White, style = MaterialTheme.typography.displayMedium)
                    Text(d.country, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (d.isReturn) "Return from" else "One way from", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                        Text(d.fromName, style = MaterialTheme.typography.headlineSmall)
                    }
                    PricePill(d.price, big = true)
                }
                BoardingPass(d)
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { openUrl(ctx, skyscannerUrl(d)) }, modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                    ) { Text("Skyscanner") }
                    OutlinedButton(onClick = { openUrl(ctx, googleFlightsUrl(d)) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Google Flights") }
                }
                if (d.date != null) {
                    OutlinedButton(onClick = { addToCalendar(ctx, d) }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(48.dp)) {
                        Icon(Icons.Filled.EventAvailable, null, Modifier.padding(end = 8.dp).size(18.dp)); Text("Add to my calendar")
                    }
                }
                Text(
                    "Fare seen ${d.foundAt?.let { shortDate(it) } ?: "recently"}${if (d.source.isNotBlank()) " on ${d.source}" else ""}. Prices change fast and usually exclude bags.",
                    Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
                if (d.sourceUrl.isNotBlank()) TextButton(onClick = { openUrl(ctx, d.sourceUrl) }) { Text(if (d.source == "Ryanair") "See this fare on Ryanair" else "View where it was found") }

                if (d.fact.isNotBlank()) {
                    Card(
                        Modifier.fillMaxWidth().padding(top = 20.dp), shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = cs.primaryContainer, contentColor = cs.onPrimaryContainer),
                    ) {
                        Row(Modifier.padding(16.dp)) {
                            Icon(Icons.Filled.AutoAwesome, null, Modifier.padding(end = 12.dp, top = 2.dp))
                            Column {
                                Text("Cool fact", style = MaterialTheme.typography.titleMedium)
                                Text(d.fact, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }

                SectionTitle("About ${d.city}")
                if (wiki != null) {
                    Text(wiki.extract, style = MaterialTheme.typography.bodyLarge)
                    wiki.pageUrl?.let { url -> TextButton(onClick = { openUrl(ctx, url) }) { Text("Read more on Wikipedia") } }
                } else {
                    Text("Loading destination guide…", color = cs.onSurfaceVariant)
                }
                OutlinedButton(onClick = { openUrl(ctx, photosUrl(d)) }, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Filled.PhotoLibrary, null, Modifier.padding(end = 8.dp).size(18.dp)); Text("More photos")
                }

                if (listOf(d.lang, d.currency, d.weather, d.transfer).any { it.isNotBlank() }) SectionTitle("Good to know")
                if (listOf(d.lang, d.currency, d.weather, d.transfer).any { it.isNotBlank() }) Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        InfoRow("Language", d.lang)
                        InfoRow("Currency", d.currency)
                        InfoRow("Weather", d.weather)
                        InfoRow("Airport to town", d.transfer)
                    }
                }

                if (d.things.isNotEmpty()) {
                    SectionTitle("Don't miss")
                    d.things.forEach { t ->
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Filled.CheckCircle, null, Modifier.padding(end = 12.dp).size(22.dp), tint = Stamp)
                            Text(t, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: @Composable () -> Unit, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.background(Color.Black.copy(alpha = 0.4f), CircleShape)) { icon() }
}

/** The flight summary drawn like a boarding pass. */
@Composable
private fun BoardingPass(d: Deal) {
    val cs = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.from, style = PriceStyle.copy(fontSize = MaterialTheme.typography.headlineLarge.fontSize))
                Text(d.fromName, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Flight, null, Modifier.size(28.dp).padding(2.dp), tint = Stamp)
                Text(d.flight.removePrefix("About ").removeSuffix(" direct"), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(d.to, style = PriceStyle.copy(fontSize = MaterialTheme.typography.headlineLarge.fontSize))
                Text(d.city, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            PassField(if (d.isReturn) "Dates" else "Date", dateText(d), Modifier.weight(1f))
            PassField("Airline", d.airline, Modifier.weight(1f))
            PassField("Fare", money(d.price), Modifier.weight(0.6f))
        }
    }
}

@Composable
private fun PassField(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}
