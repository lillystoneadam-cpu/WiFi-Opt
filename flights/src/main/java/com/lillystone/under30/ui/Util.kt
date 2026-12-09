package com.lillystone.under30.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import java.time.ZoneId
import android.widget.Toast
import com.lillystone.under30.data.Deal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun money(p: Double): String = if (p % 1.0 == 0.0) "£${p.toInt()}" else "£" + String.format(Locale.UK, "%.2f", p)

private val shortFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
private val longFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

fun shortDate(d: LocalDate): String = if (d.year == LocalDate.now().year) d.format(shortFmt) else d.format(longFmt)

fun dateText(d: Deal): String = d.date?.let { shortDate(it) } ?: "Various dates"

fun isNew(d: Deal): Boolean = d.foundAt?.let { !it.isBefore(LocalDate.now().minusDays(3)) } ?: false

private fun yymmdd(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("yyMMdd"))

fun skyscannerUrl(d: Deal): String {
    val date = d.date?.let { yymmdd(it) + "/" } ?: ""
    return "https://www.skyscanner.net/transport/flights/${d.from.lowercase()}/${d.to.lowercase()}/$date?adultsv2=1&cabinclass=economy&rtn=0"
}

fun googleFlightsUrl(d: Deal): String {
    val q = "one way flights from ${d.from} to ${d.to}" + (d.date?.let { " on $it" } ?: "")
    return "https://www.google.com/travel/flights?q=${Uri.encode(q)}&curr=GBP"
}

fun photosUrl(d: Deal): String = "https://www.google.com/search?tbm=isch&q=${Uri.encode("${d.city} ${d.country}")}"

fun skyscannerEverywhere(code: String): String {
    val c = if (code == "LON") "lond" else code.lowercase()
    return "https://www.skyscanner.net/transport/flights-from/$c/?adultsv2=1&rtn=0"
}

fun googleExplore(name: String): String = "https://www.google.com/travel/explore?q=${Uri.encode("one way flights from $name")}&curr=GBP"

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}

fun shareDeal(ctx: Context, d: Deal) {
    val text = "${money(d.price)} one way, ${d.fromName} to ${d.city}, ${d.country} · ${dateText(d)} · ${d.airline}\n${skyscannerUrl(d)}"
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
        .putExtra(CalendarContract.Events.TITLE, "Flight to ${d.city} (${money(d.price)})")
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 86_400_000L)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, "${d.fromName} (${d.from}) to ${d.city} (${d.to})")
        .putExtra(CalendarContract.Events.DESCRIPTION, "${d.airline}, one way, ${money(d.price)} when seen. Check the live price: ${skyscannerUrl(d)}")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(i)
    } catch (e: Exception) {
        Toast.makeText(ctx, "No calendar app found", Toast.LENGTH_SHORT).show()
    }
}
