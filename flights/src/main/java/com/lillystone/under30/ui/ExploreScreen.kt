package com.lillystone.under30.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.AIRPORTS

@Composable
fun ExploreScreen() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize().background(cs.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(20.dp)) {
                Text("Search live", color = Runway, style = MaterialTheme.typography.displayMedium)
                Text(
                    "The deals list updates daily. Flash sales can come and go faster, so jump straight into Skyscanner's Everywhere search or Google Flights' map from your airport.",
                    Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        items(AIRPORTS) { a ->
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(a.name, style = MaterialTheme.typography.headlineSmall)
                    Text(a.codes.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { openUrl(ctx, skyscannerEverywhere(a.code)) }, modifier = Modifier.weight(1f).height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Runway, contentColor = Ink),
                        ) { Text("Everywhere") }
                        OutlinedButton(onClick = { openUrl(ctx, googleExplore(a.name)) }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Flights map") }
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
                    "In Skyscanner, set one way and choose 'Whole month' to see the cheapest days.",
                    "Book two one-way tickets on different airlines if that's cheaper than a return.",
                ).forEach { Text("•  $it", Modifier.padding(vertical = 5.dp), style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}
