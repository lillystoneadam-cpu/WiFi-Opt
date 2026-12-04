package com.westhockey.app.notify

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
import com.westhockey.app.MainActivity
import com.westhockey.app.R
import com.westhockey.app.data.Division
import com.westhockey.app.data.Match
import com.westhockey.app.data.Names
import com.westhockey.app.data.Prefs
import com.westhockey.app.data.Repository
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Runs every few hours: downloads the fixtures of each followed team's division and posts a
 * notification for every new result, plus a match-day reminder on the morning of a game.
 */
class ResultsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val settings = prefs.current
        if (!settings.notificationsOn || settings.notifyTeams.isEmpty()) return Result.success()
        val repo = Repository.get(applicationContext)
        val notified = prefs.notifiedIds().toMutableSet()
        val seeded = prefs.seededDivisions().toMutableSet()
        val today = LocalDate.now().toEpochDay()
        var failures = 0

        for ((divUrl, teams) in settings.notifyTeams.groupBy { it.divisionUrl }) {
            val div = Division(teams.first().divisionName, divUrl, Names.genderOf(divUrl), 99)
            val matches = runCatching { repo.fixtures(div, force = true).data }.getOrNull()
            if (matches == null) { failures++; continue }
            val firstTime = divUrl !in seeded
            for (team in teams) {
                for (m in matches.filter { it.involves(team.name) }) {
                    val resultId = "R|" + m.id
                    if (m.played && resultId !in notified) {
                        notified += resultId
                        // The first check of a division only records old results, so they are not all announced.
                        if (!firstTime) postResult(m, team.name, div.shortName)
                    }
                    val remindId = "T|" + m.id
                    if (settings.matchdayReminders && !m.played && m.epochDay == today && remindId !in notified &&
                        LocalTime.now().hour >= 7
                    ) {
                        notified += remindId
                        postMatchday(m, team.name)
                    }
                }
            }
            seeded += divUrl
        }
        prefs.setNotifiedIds(notified)
        prefs.setSeededDivisions(seeded)
        prefs.lastCheck = System.currentTimeMillis()
        return if (failures > 0 && failures == settings.notifyTeams.map { it.divisionUrl }.distinct().size) Result.retry() else Result.success()
    }

    private fun postResult(m: Match, team: String, division: String) {
        val outcome = when (m.outcomeFor(team)) { 'W' -> "Win"; 'D' -> "Draw"; else -> "Defeat" }
        val title = "${m.home} ${m.homeScore} – ${m.awayScore} ${m.away}"
        val text = "$outcome for $team · $division"
        post(m.id.hashCode(), RESULTS_CHANNEL, title, text)
    }

    private fun postMatchday(m: Match, team: String) {
        val where = m.venue?.let { " at $it" } ?: ""
        val time = m.time?.let { " · starts $it" } ?: ""
        post(("T" + m.id).hashCode(), MATCHDAY_CHANNEL, "Match day: ${m.home} v ${m.away}", "$team play today$time$where")
    }

    private fun post(id: Int, channel: String, title: String, text: String) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        createChannels(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }

    companion object {
        const val RESULTS_CHANNEL = "results"
        const val MATCHDAY_CHANNEL = "matchday"
        private const val PERIODIC = "results-check"
        private const val NOW = "results-check-now"

        fun createChannels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(RESULTS_CHANNEL, "Results", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Final scores for your team and teams you follow" })
            nm.createNotificationChannel(NotificationChannel(MATCHDAY_CHANNEL, "Match day", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Reminder on the morning of a game" })
        }

        /** Starts, changes or stops the regular check to match the settings. */
        fun schedule(ctx: Context) {
            val s = Prefs(ctx).current
            val wm = WorkManager.getInstance(ctx)
            if (!s.notificationsOn || s.notifyTeams.isEmpty()) {
                wm.cancelUniqueWork(PERIODIC); return
            }
            val req = PeriodicWorkRequestBuilder<ResultsWorker>(s.checkEveryHours.toLong(), TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun checkNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<ResultsWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
