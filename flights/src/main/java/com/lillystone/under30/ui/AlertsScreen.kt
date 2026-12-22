package com.lillystone.under30.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.lillystone.under30.data.AIRPORTS
import com.lillystone.under30.data.Prefs
import com.lillystone.under30.notify.DealWorker

@Composable
fun AlertsScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val cs = MaterialTheme.colorScheme
    var on by remember { mutableStateOf(prefs.alertsOn) }
    var max by remember { mutableFloatStateOf(prefs.alertMax.toFloat()) }
    var airports by remember { mutableStateOf(prefs.airports) }
    val last = prefs.lastCheck

    LazyColumn(Modifier.fillMaxSize().background(cs.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Runway).statusBarsPadding().padding(20.dp)) {
                Text("Alerts", color = Ink, style = MaterialTheme.typography.displayMedium)
                Text("Get a notification when a new fare matches.", color = Ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge)
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("New deal alerts", style = MaterialTheme.typography.titleMedium)
                            Text("Checks a few times a day", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                        Switch(
                            checked = on, onCheckedChange = { on = it; prefs.alertsOn = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Runway),
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = cs.outlineVariant)
                    Text("Alert me at ${money(max.toDouble())} or less", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = max, onValueChange = { max = it.toInt().toFloat() },
                        onValueChangeFinished = { prefs.alertMax = max.toInt() },
                        valueRange = 10f..100f, steps = 89, enabled = on,
                        colors = SliderDefaults.colors(thumbColor = Stamp, activeTrackColor = Stamp),
                    )
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = cs.outlineVariant)
                    CountriesButton()
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = cs.outlineVariant)
                    Text("Flying from", style = MaterialTheme.typography.titleMedium)
                    Text("Alerts also follow the To choice on the Deals tab (now: ${com.lillystone.under30.data.Match.toLabel(prefs.filterTo)}).",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    listOf("UK", "LON", "BRS", "BHX", "MAN", "EDI", "GLA", "LPL", "NCL", "LBA", "EMA", "BFS", "CWL").forEach { code ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(com.lillystone.under30.data.Match.fromLabel(code), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = code in airports, enabled = on,
                                onCheckedChange = { c ->
                                    val next = if (c) airports + code else airports - code
                                    airports = next; prefs.airports = next
                                },
                                colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Runway),
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Button(
                    onClick = {
                        DealWorker.checkNow(ctx)
                        Toast.makeText(ctx, "Checking for new deals…", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Runway),
                ) { Text("Check now") }
                Text(
                    if (last > 0) "Last checked ${DateUtils.getRelativeTimeSpanString(last)}" else "Not checked in the background yet",
                    Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
                SectionTitle("How it works")
                Text(
                    "Every morning a scan looks at Skyscanner, Google Flights, Kayak, momondo and airline sale pages for one-way fares of £100 or less from every UK airport to anywhere in the world. The app picks up the new list and alerts you about fares under your limit that you haven't seen, leaving out any countries you've hidden. For live prices or return trips, use Scan now on the Deals tab. Destination photos and guides come from Wikipedia.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}
