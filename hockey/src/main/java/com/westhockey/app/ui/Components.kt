package com.westhockey.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.westhockey.app.data.KitColours
import com.westhockey.app.data.Loaded
import com.westhockey.app.data.Match
import com.westhockey.app.data.Names
import kotlinx.coroutines.CancellationException

// ------------------------------------------------------------------ loading

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Ready<T>(val loaded: Loaded<T>) : LoadState<T>
    data class Failed(val message: String) : LoadState<Nothing>
}

class Loader<T>(val state: LoadState<T>, val refreshing: Boolean, val refresh: () -> Unit) {
    val data: T? get() = (state as? LoadState.Ready<T>)?.loaded?.data
}

/** Runs [block] when [key] changes; refresh() runs it again with force = true. */
@Composable
fun <T> rememberLoad(key: Any?, block: suspend (force: Boolean) -> Loaded<T>): Loader<T> {
    var state by remember(key) { mutableStateOf<LoadState<T>>(LoadState.Loading) }
    var tick by remember(key) { mutableIntStateOf(0) }
    var refreshing by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, tick) {
        refreshing = tick > 0
        state = try {
            LoadState.Ready(block(tick > 0))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (state is LoadState.Ready) state else LoadState.Failed(e.message ?: "Could not load")
        }
        refreshing = false
    }
    return Loader(state, refreshing) { tick++ }
}

/** Shows a spinner, an error with Retry, or [content] with the data. */
@Composable
fun <T> LoadBox(
    loader: Loader<T>,
    webUrl: String? = null,
    emptyText: String = "Nothing here yet.",
    isEmpty: (T) -> Boolean = { false },
    reportUrls: List<String> = listOfNotNull(webUrl),
    content: @Composable (T) -> Unit,
) {
    val ctx = LocalContext.current
    val repo = LocalRepo.current
    val report: (() -> Unit)? = if (reportUrls.isEmpty()) null else {
        { Actions.share(ctx, repo.diagnose(reportUrls)) }
    }
    when (val s = loader.state) {
        LoadState.Loading -> Column(
            Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator()
            Text(
                "Loading from the England Hockey website. Some pages fill in slowly, so the first load can take up to 40 seconds; after that it's saved.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is LoadState.Failed -> Message(
            title = "Couldn't load this",
            text = s.message,
            action = "Try again" to loader.refresh,
            secondary = webUrl?.let { u -> "Open website" to { Actions.openUrl(ctx, u) } },
            report = report,
        )
        is LoadState.Ready -> Column {
            if (loader.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            s.loaded.error?.let { StaleNote("Showing saved copy from ${Fmt.ago(s.loaded.fetchedAt)}. $it") }
            if (isEmpty(s.loaded.data)) {
                Message(
                    title = emptyText,
                    text = "The page may not be published yet, or its layout changed.",
                    action = "Refresh" to loader.refresh,
                    secondary = webUrl?.let { u -> "Open website" to { Actions.openUrl(ctx, u) } },
                    report = report,
                )
            } else content(s.loaded.data)
        }
    }
}

@Composable
fun StaleNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(8.dp),
    )
}

@Composable
fun Message(
    title: String,
    text: String? = null,
    action: Pair<String, () -> Unit>? = null,
    secondary: Pair<String, () -> Unit>? = null,
    report: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            action?.let { (label, go) -> Button(onClick = go) { Text(label) } }
            secondary?.let { (label, go) -> OutlinedButton(onClick = go) { Text(label) } }
        }
        report?.let {
            TextButton(onClick = it) { Text("Send report") }
            Text("Shares what the app received, so the problem can be fixed.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

// ------------------------------------------------------------------ team visuals

/** Kit colours for a team: chosen by the user, else read from its page, else made up from its name. */
fun teamColours(team: String, custom: KitColours?, parsed: List<Long> = emptyList()): Pair<Color, Color> {
    if (custom != null) return Color(custom.primary) to Color(custom.secondary)
    if (parsed.isNotEmpty()) return Color(parsed[0]) to Color(parsed.getOrElse(1) { parsed[0] })
    val hue = (Names.clubBase(team).hashCode().toUInt() % 360u).toFloat()
    return Color.hsl(hue, 0.55f, 0.38f) to Color.hsl((hue + 40f) % 360f, 0.5f, 0.7f)
}

@Composable
fun TeamBadge(team: String, colours: Pair<Color, Color>, size: Dp = 36.dp) {
    val (a, b) = colours
    val textColour = if (a.luminance() > 0.55f) Color.Black else Color.White
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(0.0f to a, 0.62f to a, 0.62f to b, 1f to b))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(Fmt.initials(team), color = textColour, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
    }
}

@Composable
fun FormPill(c: Char, size: Dp = 22.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(5.dp)).background(outcomeColour(c)),
        contentAlignment = Alignment.Center,
    ) {
        Text(c.toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.55f).sp)
    }
}

/** Results oldest → newest, newest on the right. */
@Composable
fun FormPills(results: List<Char>, size: Dp = 22.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        results.reversed().forEach { FormPill(it, size) }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
fun InfoCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) { Column(Modifier.padding(14.dp)) { content() } }
}

/** One match: home team, score or kick-off time, away team. */
@Composable
fun MatchRow(
    m: Match,
    highlight: (String) -> Boolean,
    colours: (String) -> Pair<Color, Color>,
    showDate: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (showDate || m.status != null) {
            Text(
                listOfNotNull(if (showDate) Fmt.day(m.epochDay) else null, m.status).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = if (m.status != null) LossColour else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeamName(m.home, highlight(m.home), Modifier.weight(1f), TextAlign.End, winner = m.played && m.homeScore!! > m.awayScore!!)
            Spacer(Modifier.width(6.dp))
            TeamBadge(m.home, colours(m.home), 24.dp)
            Box(
                Modifier.padding(horizontal = 6.dp).widthIn(min = 64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (m.played) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    Fmt.score(m),
                    fontWeight = FontWeight.Bold,
                    color = if (m.played) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TeamBadge(m.away, colours(m.away), 24.dp)
            Spacer(Modifier.width(6.dp))
            TeamName(m.away, highlight(m.away), Modifier.weight(1f), TextAlign.Start, winner = m.played && m.awayScore!! > m.homeScore!!)
        }
        m.venue?.takeIf { it.isNotBlank() }?.let {
            Text(
                "📍 $it", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TeamName(name: String, highlight: Boolean, modifier: Modifier, align: TextAlign, winner: Boolean) {
    Text(
        name,
        modifier = modifier,
        textAlign = align,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (winner || highlight) FontWeight.Bold else FontWeight.Normal,
        color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
fun DateHeader(epochDay: Long?) {
    val rel = Fmt.relative(epochDay)
    Text(
        Fmt.longDay(epochDay) + (rel?.let { " · $it" } ?: ""),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
