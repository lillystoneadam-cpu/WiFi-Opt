package com.lillystone.under30.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import java.time.ZoneId
import android.widget.Toast
import com.lillystone.under30.data.DatePick
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.Match
import com.lillystone.under30.data.Nights
import com.lillystone.under30.data.ScanFilter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun money(p: Double): String = if (p % 1.0 == 0.0) "£${p.toInt()}" else "£" + String.format(Locale.UK, "%.2f", p)

private val shortFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
private val longFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

fun shortDate(d: LocalDate): String = if (d.year == LocalDate.now().year) d.format(shortFmt) else d.format(longFmt)

fun dateText(d: Deal): String = when {
    d.date == null -> "Various dates"
    d.returnDate == null -> shortDate(d.date)
    else -> "${if (d.date.year == d.returnDate.year) d.date.format(shortFmt) else shortDate(d.date)} – ${shortDate(d.returnDate)}" + (d.nights?.let { " · ${nightsText(it)}" } ?: "")
}

fun nightsText(n: Int): String = "$n night${if (n == 1) "" else "s"}"

/** The picked dates in words, e.g. "Sat 27 Feb – Thu 4 Mar ±1 day". */
fun datesText(p: DatePick, isReturn: Boolean): String {
    val s = p.start ?: return "Any dates"
    val days = if (p.end == null || (p.end == s && !isReturn)) shortDate(s) else "${shortDate(s)} – ${shortDate(p.end)}"
    return days + if (p.flex > 0 && !p.isWindow(isReturn)) " ±${p.flex} day${if (p.flex == 1) "" else "s"}" else ""
}

fun tripText(isReturn: Boolean): String = if (isReturn) "return" else "one way"


fun isNew(d: Deal): Boolean = d.foundAt?.let { !it.isBefore(LocalDate.now().minusDays(3)) } ?: false

private fun yymmdd(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("yyMMdd"))

fun skyscannerUrl(d: Deal): String {
    val date = (d.date?.let { yymmdd(it) + "/" } ?: "") + (if (d.date != null) d.returnDate?.let { yymmdd(it) + "/" } ?: "" else "")
    return "https://www.skyscanner.net/transport/flights/${d.from.lowercase()}/${d.to.lowercase()}/$date?adultsv2=1&cabinclass=economy&rtn=${if (d.isReturn) 1 else 0}"
}

fun googleFlightsUrl(d: Deal): String {
    val q = (if (d.isReturn) "round trip" else "one way") + " flights from ${d.from} to ${d.to}" +
        (d.date?.let { " on $it" } ?: "") + (d.returnDate?.let { " returning $it" } ?: "")
    return "https://www.google.com/travel/flights?q=${Uri.encode(q)}&curr=GBP"
}

fun photosUrl(d: Deal): String = "https://www.google.com/search?tbm=isch&q=${Uri.encode("${d.city} ${d.country}")}"

fun skyscannerEverywhere(code: String, isReturn: Boolean = false): String {
    val c = if (code == "LON") "lond" else code.lowercase()
    return "https://www.skyscanner.net/transport/flights-from/$c/?adultsv2=1&rtn=${if (isReturn) 1 else 0}"
}

fun googleExplore(name: String, isReturn: Boolean = false): String =
    "https://www.google.com/travel/explore?q=${Uri.encode("${if (isReturn) "round trip" else "one way"} flights from $name")}&curr=GBP"

/** Skyscanner across every airline for the Deals tab's choices. Regions open as "everywhere", as Skyscanner has no regions. */
fun skyscannerFor(f: ScanFilter): String {
    val from = when (f.from) { "ALL", "UK" -> "uk"; "LON" -> "lond"; else -> f.from.lowercase() }
    val rtn = if (f.isReturn) 1 else 0
    val s = f.dates.start
    val on = if (s == null) "" else yymmdd(s) + "/" + (f.dates.end?.takeIf { f.isReturn }?.let { yymmdd(it) + "/" } ?: "")
    return if (f.to.startsWith("C:")) "https://www.skyscanner.net/transport/flights/$from/${f.to.substring(2).lowercase().let { if (it == "gb") "uk" else it }}/$on?adultsv2=1&rtn=$rtn"
    else "https://www.skyscanner.net/transport/flights-from/$from/$on?adultsv2=1&rtn=$rtn"
}

fun googleFor(f: ScanFilter): String {
    val from = when (f.from) { "ALL", "UK" -> "the UK"; else -> Match.fromLabel(f.from).removeSuffix(" (all)") }
    val to = if (f.to == "ALL") "anywhere" else Match.toLabel(f.to)
    val p = f.dates
    val on = when {
        p.start == null -> ""
        p.fixesStay(f.isReturn) -> " on ${p.start} returning ${p.end}"
        p.isWindow(f.isReturn) -> " between ${p.start} and ${p.end}"
        else -> " on ${p.start}"
    }
    val stay = on + (Nights.range(f.nights)?.takeIf { f.isReturn && !p.fixesStay(true) }?.let { " for ${it.first} to ${it.last} nights" } ?: "")
    val q = (if (f.isReturn) "round trip" else "one way") + " flights from $from to $to$stay under £${f.max}"
    return "https://www.google.com/travel/explore?q=${Uri.encode(q)}&curr=GBP"
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}

fun shareDeal(ctx: Context, d: Deal) {
    val text = "${money(d.price)} ${tripText(d.isReturn)}, ${d.fromName} to ${d.city}, ${d.country} · ${dateText(d)} · ${d.airline}\n${skyscannerUrl(d)}"
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        ctx.startActivity(Intent.createChooser(send, "Share deal").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

/** Opens the phone's calendar with an all-day "Flight to ..." event filled in. */
fun addToCalendar(ctx: Context, d: Deal) {
    val date = d.date ?: return
    val start = date.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
    val i = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, "${if (d.isReturn) "Trip" else "Flight"} to ${d.city} (${money(d.price)})")
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 86_400_000L * ((d.nights ?: 0) + 1))
        .putExtra(CalendarContract.Events.EVENT_LOCATION, "${d.fromName} (${d.from}) to ${d.city} (${d.to})")
        .putExtra(CalendarContract.Events.DESCRIPTION, "${d.airline}, ${tripText(d.isReturn)}, ${money(d.price)} when seen. Check the live price: ${skyscannerUrl(d)}")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(i)
    } catch (e: Exception) {
        Toast.makeText(ctx, "No calendar app found", Toast.LENGTH_SHORT).show()
    }
}
