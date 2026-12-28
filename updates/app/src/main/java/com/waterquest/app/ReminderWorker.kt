package com.waterquest.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.util.Calendar

class ReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = context.getSharedPreferences("quest", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("reminders", false)) return Result.success()

        val now = Calendar.getInstance()
        val current = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val start = prefs.getInt("start", 9 * 60)
        val end = prefs.getInt("end", 21 * 60)
        val inWindow = if (start <= end) current in start..end
            else current >= start || current <= end
        if (!inWindow) return Result.success()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "water_quest_reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "Напоминания Water Quest",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Напоминания, которые ты сам включил в Water Quest" }
            )
        }

        val messages = arrayOf(
            "Небольшая пауза? Если хочется пить — попей воды 💧",
            "Твой водный квест ждёт! Не забывай прислушиваться к жажде 🫧",
            "Пора проверить, не хочется ли тебе воды 🌊"
        )
        val index = Calendar.getInstance().get(Calendar.MINUTE) % messages.size
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Water Quest 💧")
            .setContentText(messages[index])
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        manager.notify(1001, notification)
        return Result.success()
    }
}
