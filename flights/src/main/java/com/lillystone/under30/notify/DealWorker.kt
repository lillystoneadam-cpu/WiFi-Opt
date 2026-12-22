package com.lillystone.under30.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lillystone.under30.MainActivity
import com.lillystone.under30.R
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.FeedParser
import com.lillystone.under30.data.Prefs
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.Match
import com.lillystone.under30.ui.money
import com.lillystone.under30.ui.shortDate
import java.util.concurrent.TimeUnit

/** Checks the deals feed a few times a day and notifies about new fares that match the alert settings. */
class DealWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val feed = Repo.get(applicationContext).refresh() ?: return Result.retry()
        prefs.lastCheck = System.currentTimeMillis()
        val live = feed.deals.filter { FeedParser.isLive(it, excluded = prefs.excluded) }
        val seen = prefs.seenIds.toMutableSet()

        // The first check only records what is already there, so the board isn't announced all at once.
        if (!prefs.seeded) {
            prefs.seenIds = seen + live.map { it.id }
            prefs.seeded = true
            return Result.success()
        }
        val fresh = live.filter { it.id !in seen }
        prefs.seenIds = seen + fresh.map { it.id }
        if (!prefs.alertsOn) return Result.success()
        val wanted = fresh.filter { d ->
            d.price <= prefs.alertMax && prefs.airports.any { Match.from(d.from, it) } && Match.to(d, prefs.filterTo)
        }
            .sortedBy { it.price }
        if (wanted.isNotEmpty()) post(applicationContext, wanted)
        return Result.success()
    }

    companion object {
        const val CHANNEL = "deals"
        private const val PERIODIC = "deal-check"
        private const val NOW = "deal-check-now"

        fun createChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "New cheap flights", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "New fares under your price limit" },
            )
        }

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<DealWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun checkNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<DealWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
        }

        fun post(ctx: Context, deals: List<Deal>) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            createChannel(ctx)
            val first = deals.first()
            val open = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_DEAL, if (deals.size == 1) first.id else null),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            fun line(d: Deal) = "${money(d.price)}${if (d.isReturn) " return" else ""} ${d.fromName} → ${d.city}" + (d.date?.let { " · ${shortDate(it)}" } ?: "")
            val title = if (deals.size == 1) "${money(first.price)} to ${first.city}" else "${deals.size} new cheap flights"
            val style = NotificationCompat.InboxStyle()
            deals.take(5).forEach { style.addLine(line(it)) }
            if (deals.size > 5) style.setSummaryText("+${deals.size - 5} more")
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFFFFD400.toInt())
                .setContentTitle(title)
                .setContentText(line(first))
                .setStyle(style)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            runCatching { NotificationManagerCompat.from(ctx).notify(first.id.hashCode(), n) }
        }
    }
}
