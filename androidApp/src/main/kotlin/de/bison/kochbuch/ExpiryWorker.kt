package de.bison.kochbuch

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import de.bison.kochbuch.food.*
import java.util.concurrent.TimeUnit

/**
 * Meldet ablaufende Vorräte. Läuft alle zwei Stunden, tut aber nur einmal am Tag ab 8 Uhr etwas –
 * so kommt die Meldung vormittags, auch wenn Android einzelne Läufe verschiebt.
 */
class ExpiryWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        runCatching { check(applicationContext, force = false) }
        return Result.success()
    }

    companion object {
        const val EXTRA_PANTRY = "vorrat"
        private const val WORK = "ablauf"
        private const val CHANNEL = "ablauf"
        private const val NOTIFICATION_ID = 1

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<ExpiryWorker>(2, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }

        fun check(context: Context, force: Boolean): Int = runReminderCheck(context.filesDir, force) { due ->
            // Gesperrt → nichts als gemeldet abhaken
            NotificationManagerCompat.from(context).areNotificationsEnabled().also { if (it) show(context, due) }
        }

        @SuppressLint("MissingPermission") // check() prüft areNotificationsEnabled
        private fun show(context: Context, due: List<ExpiryReminder>) {
            val nm = NotificationManagerCompat.from(context)
            nm.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Ablaufende Vorräte").setDescription("Erinnert, bevor etwas im Vorrat abläuft").build()
            )
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).putExtra(EXTRA_PANTRY, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val lines = reminderLines(due)
            val style = NotificationCompat.InboxStyle()
            lines.take(6).forEach(style::addLine)
            if (lines.size > 6) style.setSummaryText("und ${lines.size - 6} weitere")
            nm.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_ablauf)
                    .setColor(0xFFB4532A.toInt())
                    .setContentTitle(reminderTitle(due))
                    .setContentText(if (lines.size == 1) "Im Vorrat ansehen" else lines.joinToString(", "))
                    .apply { if (lines.size > 1) setStyle(style) }
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
