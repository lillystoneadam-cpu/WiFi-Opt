package com.westhockey.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import com.westhockey.app.data.Match
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Hand-offs to other apps: browser, maps, calendar, share sheet. */
object Actions {

    private fun start(ctx: Context, intent: Intent, failMessage: String) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, failMessage, Toast.LENGTH_SHORT).show()
        }
    }

    fun openUrl(ctx: Context, url: String) =
        start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No browser found")

    /** Opens the maps app on [place] (venue name, address or postcode). */
    fun directions(ctx: Context, place: String) =
        start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), "No maps app found")

    fun share(ctx: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        start(ctx, Intent.createChooser(send, "Share"), "Nothing to share with")
    }

    fun addToCalendar(ctx: Context, m: Match, division: String) {
        val day = m.epochDay?.let { LocalDate.ofEpochDay(it) } ?: return
        val time = m.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, "🏑 ${m.home} v ${m.away}")
            .putExtra(CalendarContract.Events.DESCRIPTION, division)
        m.venue?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        if (time != null) {
            val start = day.atTime(time).atZone(ZoneId.of("Europe/London")).toInstant().toEpochMilli()
            intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 2 * 60 * 60 * 1000L)
        } else {
            val start = day.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
            intent.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 24 * 60 * 60 * 1000L)
        }
        start(ctx, intent, "No calendar app found")
    }
}
