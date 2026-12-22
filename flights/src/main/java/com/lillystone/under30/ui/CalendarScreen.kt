package com.lillystone.under30.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.FeedParser
import com.lillystone.under30.data.Repo
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val monthShort = DateTimeFormatter.ofPattern("MMM", Locale.UK)
private val dayFmt = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

@Composable
fun CalendarScreen(open: (String) -> Unit) {
    val ctx = LocalContext.current
    val repo = Repo.get(ctx)
    val feed by repo.feed.collectAsState()
    val tier by repo.tier.collectAsState()
    val excluded by repo.excluded.collectAsState()
    val from by repo.from.collectAsState()
    val to by repo.to.collectAsState()
    val isReturn by repo.isReturn.collectAsState()
    val nights by repo.nights.collectAsState()
    val cs = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val live = repo.visible(feed, tier, excluded, from, to, isReturn, nights)
    val dated = live.filter { it.date != null }
    val flexible = live.filter { it.date == null }.sortedBy { it.price }
    val byDay: Map<LocalDate, List<Deal>> = dated.groupBy { it.date!! }
    val firstMonth = YearMonth.from(today)
    val months = (0..10).map { firstMonth.plusMonths(it.toLong()) }

    var month by remember { mutableStateOf(dated.minOfOrNull { it.date!! }?.let { YearMonth.from(it) } ?: firstMonth) }
    var selected by remember { mutableStateOf<LocalDate?>(null) }

    // When a filter changes, clear the picked day and move to a month that has deals if this one is now empty.
    val filterKey = "$isReturn|$nights|$tier|$from|$to|${excluded.sorted()}|${feed?.updated}|${feed?.deals?.size}"
    LaunchedEffect(filterKey) {
        selected = null
        if (dated.none { YearMonth.from(it.date!!) == month }) {
            dated.minOfOrNull { it.date!! }?.let { month = YearMonth.from(it) }
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(cs.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Runway).statusBarsPadding().padding(20.dp)) {
                Text("Calendar", color = Ink, style = MaterialTheme.typography.displayMedium)
                Text(
                    "${if (isReturn) "Return" else "One way"} under £$tier · ${dated.size} deal${if (dated.size == 1) "" else "s"} on set dates · ${flexible.size} with flexible dates",
                    color = Ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        item { FilterBar(includeTier = true) }
        // Month strip: jump to any month, with how many deals it has.
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(months) { m ->
                    val n = dated.count { YearMonth.from(it.date!!) == m }
                    FilterChip(
                        selected = m == month,
                        onClick = { month = m; selected = null },
                        label = { Text(m.format(monthShort) + if (n > 0) " · $n" else "") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White),
                    )
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1); selected = null }, enabled = month > firstMonth) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month")
                }
                Text(month.format(monthFmt), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { month = month.plusMonths(1); selected = null }, enabled = month < months.last()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
            }
            MonthGrid(month, byDay, today, selected) { d -> selected = if (selected == d) null else d }
        }

        val sel = selected
        val listed: List<Deal> = if (sel != null) byDay[sel].orEmpty().sortedBy { it.price }
        else dated.filter { YearMonth.from(it.date!!) == month }.sortedWith(compareBy<Deal> { it.date }.thenBy { it.price })
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(if (sel != null) sel.format(dayFmt) else "In ${month.format(monthFmt)}", Modifier.weight(1f))
                if (sel != null) TextButton(onClick = { selected = null }, modifier = Modifier.padding(top = 16.dp)) { Text("Whole month") }
            }
        }
        if (listed.isEmpty()) {
            item {
                Text(
                    "No deals on set dates this month yet. Try another month, or the flexible-date deals below.",
                    Modifier.padding(horizontal = 20.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            var lastDate: LocalDate? = null
            listed.forEach { d ->
                if (sel == null && d.date != lastDate) {
                    val label = d.date!!.format(dayFmt)
                    item(key = "h-${d.date}") {
                        Text(label, Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    }
                    lastDate = d.date
                }
                item(key = "d-${d.id}") { DealRow(d) { open(d.id) } }
            }
        }
        if (flexible.isNotEmpty()) {
            item {
                SectionTitle("Flexible dates", Modifier.padding(horizontal = 20.dp))
                Text(
                    "Fares seen on various days. Tap one, then check Skyscanner's whole-month view for the cheapest day.",
                    Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(flexible, key = { "f-" + it.id }) { d -> DealRow(d) { open(d.id) } }
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, byDay: Map<LocalDate, List<Deal>>, today: LocalDate, selected: LocalDate?, pick: (LocalDate) -> Unit) {
    val offset = month.atDay(1).dayOfWeek.value - 1
    val days = month.lengthOfMonth()
    val rows = (offset + days + 6) / 7
    Column(Modifier.padding(horizontal = 12.dp)) {
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0..6) {
                    val n = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(0.82f).padding(2.dp)) {
                        if (n in 1..days) DayCell(month.atDay(n), byDay[month.atDay(n)].orEmpty(), today, selected, pick)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, deals: List<Deal>, today: LocalDate, selected: LocalDate?, pick: (LocalDate) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val has = deals.isNotEmpty()
    val isSel = date == selected
    val past = date.isBefore(today)
    val shape = RoundedCornerShape(12.dp)
    val bg = when { isSel -> Ink; has -> Runway; else -> Color.Transparent }
    val fg = when { isSel -> Runway; has -> Ink; past -> cs.onSurfaceVariant.copy(alpha = 0.45f); else -> cs.onSurface }
    var m = Modifier.fillMaxSize().clip(shape).background(bg)
    if (date == today) m = m.border(2.dp, Stamp, shape)
    if (has) m = m.clickable { pick(date) }
    Column(m, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(date.dayOfMonth.toString(), color = fg, style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (has) FontWeight.Bold else FontWeight.Normal)
        if (has) {
            Text(money(deals.minOf { it.price }), color = fg, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
            if (deals.size > 1) Text("+${deals.size - 1}", color = fg.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
        }
    }
}
