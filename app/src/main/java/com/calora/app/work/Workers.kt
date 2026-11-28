package com.calora.app.work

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
import androidx.work.workDataOf
import com.calora.app.CaloraApp
import com.calora.app.MainActivity
import com.calora.app.R
import com.calora.app.data.prefs.ReminderKey
import com.calora.app.data.prefs.UserSettings
import com.calora.app.domain.Fmt
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

const val REMINDER_CHANNEL = "reminders"

fun ensureNotificationChannel(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (nm.getNotificationChannel(REMINDER_CHANNEL) == null) {
        nm.createNotificationChannel(
            NotificationChannel(REMINDER_CHANNEL, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_reminders_desc) }
        )
    }
}

object Reminders {
    private fun tag(k: ReminderKey) = "reminder-${k.name}"

    /** (Re)schedules every reminder for the signed-in user; cancels disabled ones. */
    fun schedule(context: Context, s: UserSettings) {
        val wm = WorkManager.getInstance(context)
        val items = listOf(
            ReminderKey.BREAKFAST to s.breakfast, ReminderKey.LUNCH to s.lunch, ReminderKey.DINNER to s.dinner,
            ReminderKey.WEIGH_IN to s.weighIn, ReminderKey.SUMMARY to s.summary,
        )
        for ((key, r) in items) {
            if (!s.notificationsEnabled || !r.enabled) { wm.cancelUniqueWork(tag(key)); continue }
            val now = LocalDateTime.now()
            var next = LocalDate.now().atTime(LocalTime.of(r.minuteOfDay / 60, r.minuteOfDay % 60))
            if (!next.isAfter(now)) next = next.plusDays(1)
            val req = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("key" to key.name))
                .build()
            wm.enqueueUniquePeriodicWork(tag(key), ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }

    fun cancelAll(context: Context) = ReminderKey.entries.forEach { WorkManager.getInstance(context).cancelUniqueWork(tag(it)) }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CaloraApp
        val c = app.container
        val uid = c.settings.currentSession().userId ?: return Result.success()
        val s = c.settings.get(uid)
        if (!s.notificationsEnabled) return Result.success()
        val key = runCatching { ReminderKey.valueOf(inputData.getString("key") ?: "") }.getOrNull() ?: return Result.success()

        val today = LocalDate.now()
        val entries = c.diary.dayOnce(uid, today)
        val (title, text) = when (key) {
            ReminderKey.BREAKFAST -> "Завтрак" to "Запишите завтрак, пока помните, что было на тарелке"
            ReminderKey.LUNCH -> "Обед" to "Пара секунд — и обед в дневнике"
            ReminderKey.DINNER -> "Ужин" to "Добавьте ужин, чтобы день сложился целиком"
            ReminderKey.WEIGH_IN -> "Утреннее взвешивание" to "Лучшее время — сразу после пробуждения, до завтрака"
            ReminderKey.SUMMARY -> {
                val target = c.profiles.get(uid)?.kcalTarget ?: 0
                val eaten = entries.sumOf { it.kcal }.roundToInt()
                "Итоги дня" to if (entries.isEmpty()) "Сегодня записей нет. Добавить что-нибудь?"
                else "Съедено ${Fmt.kcal(eaten)} из ${Fmt.kcal(target)} ккал"
            }
        }
        // Don't nag about a meal that is already logged.
        val mealAlreadyLogged = when (key) {
            ReminderKey.BREAKFAST -> entries.any { it.meal == com.calora.app.data.db.Meal.BREAKFAST }
            ReminderKey.LUNCH -> entries.any { it.meal == com.calora.app.data.db.Meal.LUNCH }
            ReminderKey.DINNER -> entries.any { it.meal == com.calora.app.data.db.Meal.DINNER }
            else -> false
        }
        if (!mealAlreadyLogged) notify(title, text, key.ordinal + 100)
        return Result.success()
    }

    private fun notify(title: String, text: String, id: Int) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureNotificationChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, id, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, REMINDER_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setColor(0xFFD8795B.toInt())
            .setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as CaloraApp).container
        val uid = c.settings.currentSession().userId ?: return Result.success()
        return when (c.sync.sync(uid)) {
            is com.calora.app.data.repo.SyncState.Failed -> if (runAttemptCount < 3) Result.retry() else Result.failure()
            else -> Result.success()
        }
    }

    companion object {
        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedulePeriodic(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "sync-periodic", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).setConstraints(constraints).build(),
            )
        }

        fun syncSoon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "sync-now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints)
                    .setInitialDelay(5, TimeUnit.SECONDS).build(),
            )
        }
    }
}
