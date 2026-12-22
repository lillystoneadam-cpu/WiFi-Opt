package com.lillystone.under30.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The dates picked on the Deals tab.
 * One way: [start] alone is a single day; with [end] it is a window to fly in.
 * Return: [start] is the day out and [end], if picked, the day back.
 * [flex] allows that many days either side of a picked day.
 */
data class DatePick(val start: LocalDate? = null, val end: LocalDate? = null, val flex: Int = 0) {
    val isSet: Boolean get() = start != null

    /** A one-way window already covers several days, so flexibility doesn't apply to it. */
    fun isWindow(isReturn: Boolean): Boolean = !isReturn && start != null && end != null && end != start

    /** Both days of a return are fixed, so they decide the length of stay instead of the nights filter. */
    fun fixesStay(isReturn: Boolean): Boolean = isReturn && start != null && end != null

    fun out(isReturn: Boolean): ClosedRange<LocalDate>? {
        val s = start ?: return null
        return if (isWindow(isReturn)) s..end!! else around(s)
    }

    fun back(isReturn: Boolean): ClosedRange<LocalDate>? = if (isReturn && start != null && end != null) around(end) else null

    /** Shortest and longest stay the picked days allow. */
    fun stay(): IntRange? {
        if (start == null || end == null) return null
        val n = ChronoUnit.DAYS.between(start, end).toInt()
        return (n - 2 * flex).coerceAtLeast(0)..(n + 2 * flex)
    }

    /** Fares without a set date can't be matched to a day, so they are left out once dates are picked. */
    fun ok(d: Deal): Boolean {
        val o = out(d.isReturn) ?: return true
        if (d.date == null || d.date !in o) return false
        val b = back(d.isReturn) ?: return true
        return d.returnDate != null && d.returnDate in b
    }

    private fun around(d: LocalDate) = d.minusDays(flex.toLong())..d.plusDays(flex.toLong())

    fun save(): String = if (start == null) "" else "$start|${end ?: ""}|$flex"

    companion object {
        val FLEX = listOf(0, 1, 3)

        /** Reads saved dates; ones that have already gone are forgotten. */
        fun load(s: String, today: LocalDate): DatePick {
            val p = s.split('|')
            val start = p.getOrNull(0)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return DatePick()
            val end = p.getOrNull(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (start.isBefore(today)) return DatePick()
            return DatePick(start, end, p.getOrNull(2)?.toIntOrNull()?.takeIf { it in FLEX } ?: 0)
        }
    }
}
