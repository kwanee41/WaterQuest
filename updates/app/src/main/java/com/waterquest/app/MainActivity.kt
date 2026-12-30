package com.waterquest.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.ScaleAnimation
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("quest", MODE_PRIVATE) }
    private lateinit var root: LinearLayout
    private lateinit var amountText: TextView
    private lateinit var goalText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var levelText: TextView
    private lateinit var historyChart: WeekChart
    private var drank = 0
    private var pills = 0
    private var goal = 1500
    private var start = 9 * 60
    private var end = 21 * 60
    private var interval = 60L
    private var pendingEnable = false
    private var oldLevel = 1
    private var bgColor = 0xFF101B35.toInt()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        goal = prefs.getInt("goal", 1500)
        start = prefs.getInt("start", 9 * 60)
        end = prefs.getInt("end", 21 * 60)
        interval = prefs.getLong("interval", 60L)
        bgColor = prefs.getInt("bgColor", 0xFF101B35.toInt())
        ensureToday()
        drank = prefs.getInt("drank", 0)
        pills = prefs.getInt("pills", 0)
        oldLevel = levelFor(prefs.getInt("xp", 0))
        buildUi()
        render()
        askNotificationPermission()
    }

    private fun todayKey(): String = dateFormat.format(Date())

    private fun ensureToday() {
        val today = todayKey()
        val saved = prefs.getString("date", today)
        if (saved != today) {
            if (saved != null) {
                prefs.edit().putInt("history_water_$saved", prefs.getInt("drank", 0))
                    .putInt("history_pills_$saved", prefs.getInt("pills", 0)).apply()
            }
            prefs.edit().putString("date", today).putInt("drank", 0).putInt("pills", 0)
                .putInt("lastWater", 0).apply()
        } else if (!prefs.contains("date")) prefs.edit().putString("date", today).apply()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 26)
            setBackgroundColor(bgColor)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(root) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val menu = Button(this).apply {
            text = "☰"; textSize = 23f; setTextColor(0xFFBDEEFF.toInt())
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setOnClickListener { showMenu(this) }
        }
        header.addView(menu, LinearLayout.LayoutParams(54, 54))
        val title = TextView(this).apply {
            text = "WATER QUEST"; textSize = 24f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF65D9EE.toInt())
        }
        header.addView(title)
        root.addView(header)
        addText("💧 Прокачай водный баланс!", 18f)
        addText("Капля с шарфом — твой спутник в путешествии.", 12f, 0xFFA9BBD6.toInt())
        amountText = addText("", 27f)
        goalText = addText("", 14f, 0xFFA9BBD6.toInt())
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        root.addView(progress, LinearLayout.LayoutParams(-1, 16).apply { topMargin = 8; bottomMargin = 12 })
        addButton("+ 150 мл") { addWater(150) }
        addButton("+ 250 мл") { addWater(250) }
        addButton("Другая сумма воды") { customWater() }
        status = addText("", 14f, 0xFFFFD36A.toInt())
        levelText = addText("", 19f)
        historyChart = WeekChart()
        addText("📊 Последние 7 дней", 18f)
        root.addView(historyChart, LinearLayout.LayoutParams(-1, 190).apply { topMargin = 6; bottomMargin = 12 })
        addText("Таблетки не смешиваются с водой и учитываются отдельно. Отмечай только приём по назначению.", 12f, 0xFFA9BBD6.toInt())
        addText("Чтобы открыть таблетки, нажми ☰ → Отметить таблетку.", 12f, 0xFFA9BBD6.toInt())
        setContentView(scroll)
    }

    private fun addText(value: String, size: Float, color: Int = 0xFFF2F7FF.toInt()): TextView {
        val t = TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, 7, 0, 7) }
        root.addView(t)
        return t
    }

    private fun addButton(label: String, action: () -> Unit) {
        val b = Button(this).apply { text = label; setOnClickListener { action() } }
        root.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6 })
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add("Настройки")
        popup.menu.add("Напоминания")
        popup.menu.add("Статистика за 7 дней")
        popup.menu.add("Отметить таблетку")
        popup.menu.add("Изменить дневную цель")
        popup.menu.add("Отменить последнюю запись воды")
        popup.menu.add(if (prefs.getBoolean("reminders", false)) "Выключить напоминания" else "Включить напоминания")
        popup.setOnMenuItemClickListener {
            when (it.title.toString()) {
                "Настройки" -> settingsDialog()
                "Напоминания" -> reminderSettings()
                "Статистика за 7 дней" -> showStats()
                "Отметить таблетку" -> addPillRecord()
                "Изменить дневную цель" -> editGoal()
                "Отменить последнюю запись воды" -> undoWater()
                "Включить напоминания" -> reminderSettings()
                "Выключить напоминания" -> disableReminders()
            }
            true
        }
        popup.show()
    }

    private fun addWater(ml: Int) {
        val previous = levelFor(prefs.getInt("xp", 0))
        drank += ml
        val xp = prefs.getInt("xp", 0) + 10
        prefs.edit().putInt("drank", drank).putInt("xp", xp).putInt("lastWater", ml).apply()
        render()
        status.text = "+$ml мл · +10 XP!"
        if (levelFor(xp) > previous) showLevelUp(levelFor(xp))
    }

    private fun customWater() {
        val input = EditText(this).apply { inputType = 2; hint = "Количество в мл" }
        android.app.AlertDialog.Builder(this).setTitle("Добавить воду").setView(input)
            .setPositiveButton("Добавить") { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value != null && value in 1..3000) addWater(value)
                else Toast.makeText(this, "Введи число от 1 до 3000", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Отмена", null).show()
    }


    private fun editGoal() {
        val input = EditText(this).apply { inputType = 2; setText(goal.toString()); hint = "Цель в мл" }
        android.app.AlertDialog.Builder(this).setTitle("Дневная цель воды (мл)").setView(input)
            .setPositiveButton("Сохранить") { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value != null && value in 100..10000) { goal = value; prefs.edit().putInt("goal", goal).apply(); render() }
                else Toast.makeText(this, "Введи число от 100 до 10 000", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun undoWater() {
        val last = prefs.getInt("lastWater", 0)
        if (last <= 0 || drank < last) { Toast.makeText(this, "Нет последней записи для отмены", Toast.LENGTH_SHORT).show(); return }
        drank -= last
        val xp = (prefs.getInt("xp", 0) - 10).coerceAtLeast(0)
        prefs.edit().putInt("drank", drank).putInt("xp", xp).putInt("lastWater", 0).apply()
        render()
        Toast.makeText(this, "Последняя запись воды отменена", Toast.LENGTH_SHORT).show()
    }

    private fun addPillRecord() {
        pills++
        prefs.edit().putInt("pills", pills).apply()
        render()
        Toast.makeText(this, "Запись о таблетке добавлена отдельно от воды", Toast.LENGTH_SHORT).show()
    }

    private fun render() {
        amountText.text = if (pills > 0) "Вода: $drank мл     Таблетки: $pills" else "Выпито сегодня: $drank мл"
        goalText.text = "Цель: $goal мл · XP: ${prefs.getInt("xp", 0)}"
        progress.progress = ((drank * 100) / goal).coerceIn(0, 100)
        val xp = prefs.getInt("xp", 0)
        val level = levelFor(xp)
        val name = when (level) { 4 -> "Хранитель океана 🌊"; 3 -> "Повелитель волн 🐬"; 2 -> "Исследователь 🫧"; else -> "Капелька 💧" }
        levelText.text = "Уровень $level · $name"
        historyChart.invalidate()
    }

    private fun levelFor(xp: Int): Int = when { xp >= 300 -> 4; xp >= 150 -> 3; xp >= 50 -> 2; else -> 1 }

    private fun showLevelUp(level: Int) {
        val anim = ScaleAnimation(0.65f, 1.12f, 0.65f, 1.12f, ScaleAnimation.RELATIVE_TO_SELF, .5f, ScaleAnimation.RELATIVE_TO_SELF, .5f)
        anim.duration = 650
        anim.repeatCount = 1
        anim.repeatMode = ScaleAnimation.REVERSE
        levelText.startAnimation(anim)
        android.app.AlertDialog.Builder(this).setTitle("🎉 Новый уровень!")
            .setMessage("Поздравляем! Теперь у тебя уровень $level. Продолжай своё водное приключение!")
            .setPositiveButton("Ура!", null).show()
    }

    private fun settingsDialog() {
        val options = arrayOf("Океанский синий (по умолчанию)", "Ночной фиолетовый", "Мятный", "Тёмный графит")
        val colors = intArrayOf(0xFF101B35.toInt(), 0xFF241B3D.toInt(), 0xFF123B3A.toInt(), 0xFF20252D.toInt())
        val selected = colors.indexOf(bgColor).coerceAtLeast(0)
        android.app.AlertDialog.Builder(this).setTitle("Настройки · Цвет фона")
            .setSingleChoiceItems(options, selected) { dialog, which ->
                bgColor = colors[which]
                prefs.edit().putInt("bgColor", bgColor).apply()
                root.setBackgroundColor(bgColor)
                dialog.dismiss()
            }.setNegativeButton("Закрыть", null).show()
    }

    private fun showStats() {
        val lines = buildString {
            append("Вода за последние 7 дней:\n\n")
            for (i in 6 downTo 0) {
                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -i) }
                val key = dateFormat.format(cal.time)
                val value = if (i == 0) drank else prefs.getInt("history_water_$key", 0)
                append("$key — $value мл\n")
            }
            if (pills > 0) append("\nЗаписи о таблетках сегодня: $pills")
        }
        android.app.AlertDialog.Builder(this).setTitle("📊 Статистика").setMessage(lines).setPositiveButton("Закрыть", null).show()
    }

    private inner class WeekChart : View(this@MainActivity) {
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF39BDEB.toInt() }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDCEEFF.toInt(); textSize = 25f; textAlign = Paint.Align.CENTER }
        private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9EB4D0.toInt(); textSize = 20f; textAlign = Paint.Align.CENTER }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val values = (6 downTo 0).map { i ->
                val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -i) }
                val key = dateFormat.format(c.time)
                if (i == 0) drank else prefs.getInt("history_water_$key", 0)
            }
            val maxValue = maxOf(goal, values.maxOrNull() ?: goal, 1)
            val bottom = height - 34f
            val top = 12f
            val gap = width / 7f
            values.forEachIndexed { index, value ->
                val barHeight = ((bottom - top - 30f) * value / maxValue).coerceAtLeast(if (value > 0) 5f else 2f)
                val left = index * gap + gap * .2f
                val right = left + gap * .6f
                canvas.drawRoundRect(RectF(left, bottom - barHeight, right, bottom), 10f, 10f, barPaint)
                canvas.drawText(if (value > 0) value.toString() else "—", (left + right) / 2, (bottom - barHeight - 6).coerceAtLeast(22f), textPaint)
                val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, index - 6) }
                val label = SimpleDateFormat("EE", Locale("ru")).format(day.time).take(2)
                canvas.drawText(label, (left + right) / 2, height - 7f, mutedPaint)
            }
        }
    }

    private fun reminderSettings() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingEnable = true
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 22)
            Toast.makeText(this, "Разреши уведомления во всплывающем окне Android", Toast.LENGTH_LONG).show()
            return
        }
        val choices = arrayOf("15 минут", "30 минут", "45 минут", "1 час", "2 часа")
        val values = longArrayOf(15, 30, 45, 60, 120)
        var selected = values.indexOf(interval).takeIf { it >= 0 } ?: 3
        android.app.AlertDialog.Builder(this).setTitle("Как часто напоминать?")
            .setSingleChoiceItems(choices, selected) { _, which -> selected = which }
            .setPositiveButton("Выбрать время") { _, _ -> interval = values[selected]; chooseTime(true) }
            .setNegativeButton("Отмена", null).show()
    }

    private fun chooseTime(isStart: Boolean) {
        val value = if (isStart) start else end
        TimePickerDialog(this, { _, hour, minute ->
            val mins = hour * 60 + minute
            if (isStart) { start = mins; chooseTime(false) }
            else { end = mins; enableReminders() }
        }, value / 60, value % 60, true).apply { setTitle(if (isStart) "Начало напоминаний" else "Конец напоминаний"); show() }
    }

    private fun enableReminders() {
        prefs.edit().putBoolean("reminders", true).putInt("start", start).putInt("end", end).putLong("interval", interval).apply()
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(interval.coerceAtLeast(15), TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("water_quest_reminders", ExistingPeriodicWorkPolicy.UPDATE, request)
        Toast.makeText(this, "Напоминания включены. Android может немного сдвигать время.", Toast.LENGTH_LONG).show()
    }

    private fun disableReminders() {
        prefs.edit().putBoolean("reminders", false).apply()
        WorkManager.getInstance(this).cancelUniqueWork("water_quest_reminders")
        Toast.makeText(this, "Напоминания выключены", Toast.LENGTH_SHORT).show()
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 22)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 22 && pendingEnable) {
            pendingEnable = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) reminderSettings()
            else android.app.AlertDialog.Builder(this).setTitle("Уведомления выключены")
                .setMessage("Разреши уведомления для Water Quest в настройках Android, иначе напоминания не смогут появляться.")
                .setPositiveButton("Открыть настройки") { _, _ ->
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")); startActivity(intent)
                }.setNegativeButton("Позже", null).show()
        }
    }
}
