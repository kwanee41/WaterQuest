package com.waterquest.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import java.util.Calendar

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("quest", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("reminders", false)) return Result.success()
        val now = Calendar.getInstance()
        val current = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val start = prefs.getInt("start", 9 * 60)
        val end = prefs.getInt("end", 21 * 60)
        val inWindow = if (start <= end) current in start..end else current >= start || current <= end
        if (!inWindow) return Result.success()
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "water_quest_reminders_v2"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Напоминания Water Quest", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Water Quest 💧")
            .setContentText("Время сделать небольшую паузу. Если хочется пить — выпей воды.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        manager.notify(1001, notification)
        return Result.success()
    }
}

/** Daily reminder for a user-configured medicine schedule. */
class PillReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("quest", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("pillReminderEnabled", false)) return Result.success()
        val name = prefs.getString("pillName", "Таблетки") ?: "Таблетки"
        val dose = prefs.getString("pillDose", "По расписанию") ?: "По расписанию"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "water_quest_pills_v1"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Напоминания о таблетках", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Water Quest · Напоминание")
            .setContentText("$name · $dose. Проверь своё расписание.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        manager.notify(2001, notification)
        PillReminderScheduler.scheduleNext(applicationContext)
        return Result.success()
    }
}

object PillReminderScheduler {
    fun scheduleNext(context: Context) {
        val prefs = context.getSharedPreferences("quest", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("pillReminderEnabled", false)) return
        val minutes = prefs.getInt("pillTime", 9 * 60)
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = (next.timeInMillis - System.currentTimeMillis()).coerceAtLeast(1000L)
        val request = androidx.work.OneTimeWorkRequestBuilder<PillReminderWorker>()
            .setInitialDelay(delay, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "pill_daily_reminder",
            androidx.work.ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
