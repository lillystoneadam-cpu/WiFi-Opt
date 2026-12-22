package com.lillystone.under30.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lillystone.under30.data.DatePick
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun LocalDate.millis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** Date search on the Deals tab: pick a day (or two), then how strict to be about it. */
@Composable
fun DateRow(dates: DatePick, isReturn: Boolean, set: (DatePick) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LazyRow(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            Text("Dates", Modifier.padding(end = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            FilterChip(
                selected = dates.isSet, onClick = { open = true },
                label = { Text(if (dates.isSet) datesText(dates.copy(flex = 0), isReturn) else "Pick dates") },
                leadingIcon = { Icon(Icons.Filled.CalendarMonth, null) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Ink, selectedLabelColor = Color.White, selectedLeadingIconColor = Runway,
                ),
            )
        }
        if (dates.isSet) {
            item { FilterChip(selected = false, onClick = { set(DatePick()) }, label = { Text("Clear") }, leadingIcon = { Icon(Icons.Filled.Close, null) }) }
            if (!dates.isWindow(isReturn)) items(DatePick.FLEX) { n ->
                FilterChip(
                    selected = dates.flex == n, onClick = { set(dates.copy(flex = n)) },
                    label = { Text(when (n) { 0 -> "Exact"; 1 -> "±1 day"; else -> "±$n days" }) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Runway, selectedLabelColor = Ink),
                )
            }
        }
    }
    if (open) DatesDialog(dates, isReturn, onDismiss = { open = false }) { set(it); open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesDialog(dates: DatePick, isReturn: Boolean, onDismiss: () -> Unit, done: (DatePick) -> Unit) {
    val today = remember { LocalDate.now() }
    val last = remember { today.plusMonths(10) }
    val state = rememberDateRangePickerState(
        // Nothing is preselected, so the first tap is always the first day. It opens at the month picked before.
        initialDisplayedMonthMillis = (dates.start ?: today).millis(),
        yearRange = today.year..last.year,
        selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.day() in today..last
                override fun isSelectableYear(year: Int) = year in today.year..last.year
            }
        },
    )
    val a = state.selectedStartDateMillis?.day()
    val b = state.selectedEndDateMillis?.day()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { done(DatePick(a, b, dates.flex)) }, enabled = a != null) { Text("Show flights", color = if (a != null) MaterialTheme.colorScheme.onSurface else Color.Unspecified) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.onSurface) } },
    ) {
        DateRangePicker(
            state = state, modifier = Modifier.weight(1f), showModeToggle = false,
            title = {
                Text(
                    if (isReturn) "Tap the day out, then the day back" else "Tap a day, or two days to search between them",
                    Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp), style = MaterialTheme.typography.bodyMedium,
                )
            },
            headline = {
                Text(
                    if (a == null) "Pick dates" else datesText(DatePick(a, b), isReturn),
                    Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge,
                )
            },
        )
    }
}
