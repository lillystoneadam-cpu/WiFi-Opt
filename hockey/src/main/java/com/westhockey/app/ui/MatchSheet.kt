package com.westhockey.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.westhockey.app.data.Form
import com.westhockey.app.data.Match

/** Details of one match with calendar, directions, share and the head-to-head record. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchSheet(
    m: Match,
    division: String,
    allMatches: List<Match>,
    colours: (String) -> Pair<Color, Color>,
    onTeam: (name: String, url: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(division, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    TeamBadge(m.home, colours(m.home), 52.dp)
                    TextButton(onClick = { onTeam(m.home, m.homeUrl) }) { Text(m.home, textAlign = TextAlign.Center) }
                }
                Text(
                    if (m.played) "${m.homeScore} – ${m.awayScore}" else (m.time ?: "v"),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                )
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    TeamBadge(m.away, colours(m.away), 52.dp)
                    TextButton(onClick = { onTeam(m.away, m.awayUrl) }) { Text(m.away, textAlign = TextAlign.Center) }
                }
            }
            Text(
                Fmt.longDay(m.epochDay) + (m.time?.let { " · $it" } ?: "") + (Fmt.relative(m.epochDay)?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            m.status?.let { Text(it, color = LossColour, fontWeight = FontWeight.SemiBold) }
            m.venue?.let { Text("📍 $it", style = MaterialTheme.typography.bodyMedium) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!m.played && m.epochDay != null) {
                    AssistChip(onClick = { Actions.addToCalendar(ctx, m, division) }, label = { Text("Calendar") },
                        leadingIcon = { Icon(Icons.Filled.Event, null) })
                }
                m.venue?.let { v ->
                    AssistChip(onClick = { Actions.directions(ctx, v) }, label = { Text("Directions") },
                        leadingIcon = { Icon(Icons.Filled.Place, null) })
                }
                AssistChip(onClick = { Actions.share(ctx, Fmt.shareText(m, division)) }, label = { Text("Share") },
                    leadingIcon = { Icon(Icons.Filled.Share, null) })
            }

            val h2h = Form.headToHead(m.home, m.away, allMatches).filter { it.played }
            if (h2h.isNotEmpty()) {
                HorizontalDivider()
                Text("Head to head this season", style = MaterialTheme.typography.titleSmall)
                val homeWins = h2h.count { it.outcomeFor(m.home) == 'W' }
                val awayWins = h2h.count { it.outcomeFor(m.away) == 'W' }
                Text("${m.home} $homeWins · Draws ${h2h.size - homeWins - awayWins} · ${m.away} $awayWins",
                    style = MaterialTheme.typography.bodyMedium)
                h2h.forEach { Text("${Fmt.day(it.epochDay)}: ${Fmt.matchLine(it)}", style = MaterialTheme.typography.bodySmall) }
            }
            Text(" ")
        }
    }
}
