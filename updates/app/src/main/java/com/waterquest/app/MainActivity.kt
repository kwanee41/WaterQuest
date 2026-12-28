package com.waterquest.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import org.json.JSONArray

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("quest", MODE_PRIVATE) }
    private val navy = Color.rgb(12, 22, 45)
    private val panel = Color.rgb(25, 40, 70)
    private val cyan = Color.rgb(83, 218, 235)
    private val white = Color.rgb(244, 249, 255)
    private val muted = Color.rgb(165, 184, 211)

    private lateinit var amountView: TextView
    private lateinit var goalView: TextView
    private lateinit var xpView: TextView
    private lateinit var levelView: TextView
    private lateinit var progress: ProgressBar
    private lateinit var progressLabel: TextView
    private lateinit var historyView: TextView
    private lateinit var reminderView: TextView
    private lateinit var achievementView: TextView
    private var drank = 0
    private var goal = 1500
    private var start = 9 * 60
    private var end = 21 * 60
    private var interval = 60L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadSettings()
        resetDayIfNeeded()
        buildUi()
        render()
        askNotificationPermission()
        if (prefs.getBoolean("reminders", false)) scheduleReminders()
    }

    override fun onResume() {
        super.onResume()
        resetDayIfNeeded()
        if (::amountView.isInitialized) render()
    }

    private fun loadSettings() {
        goal = prefs.getInt("goal", 1500).coerceIn(100, 10000)
        start = prefs.getInt("start", 9 * 60)
        end = prefs.getInt("end", 21 * 60)
        interval = prefs.getLong("interval", 60L).coerceIn(15L, 240L)
        drank = prefs.getInt("drank", 0)
    }

    private fun todayKey(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun resetDayIfNeeded() {
        val today = todayKey()
        if (prefs.getString("day_key", "") != today) {
            val oldKey = prefs.getString("day_key", "")
            if (!oldKey.isNullOrBlank()) prefs.edit().putInt("history_$oldKey", prefs.getInt("drank", 0)).apply()
            prefs.edit().putString("day_key", today).putInt("drank", 0)
                .putString("entries", "[]").apply()
            drank = 0
        } else {
            drank = prefs.getInt("drank", 0)
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(26))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(10, 20, 43), Color.rgb(18, 38, 73))
            )
        }

        fun label(value: String, size: Float, color: Int = white, bold: Boolean = false): TextView =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(3), 0, dp(3))
            }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        titleBlock.addView(label("💧 WATER QUEST", 24f, cyan, true))
        titleBlock.addView(label("Твой маленький водный квест", 13f, muted))
        header.addView(titleBlock)
        header.addView(label("⭐", 28f))
        root.addView(header)
        root.addView(space(14))

        val hero = card()
        hero.addView(label("СЕГОДНЯ", 12f, muted, true))
        amountView = label("", 30f, white, true)
        hero.addView(amountView)
        goalView = label("", 14f, muted)
        hero.addView(goalView)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(cyan)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(53, 70, 99))
        }
        hero.addView(progress, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(12); bottomMargin = dp(4) })
        progressLabel = label("", 12f, muted)
        hero.addView(progressLabel)
        root.addView(hero)
        root.addView(space(12))

        val addCard = card()
        addCard.addView(label("Добавить воду", 18f, white, true))
        addCard.addView(label("Выбери объём или введи свой", 12f, muted))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        buttons.addView(actionButton("+ 150 мл") { addWater(150) }, weightedParams())
        buttons.addView(actionButton("+ 250 мл") { addWater(250) }, weightedParams())
        buttons.addView(actionButton("+ своё") { customAmount() }, weightedParams())
        addCard.addView(buttons)
        val undo = actionButton("↶ Отменить последнюю запись", false) { undo() }
        addCard.addView(undo, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        root.addView(addCard)
        root.addView(space(12))

        val levelCard = card()
        levelCard.addView(label("🏆 Твой уровень", 18f, white, true))
        levelView = label("", 17f, cyan, true)
        levelCard.addView(levelView)
        xpView = label("", 13f, muted)
        levelCard.addView(xpView)
        achievementView = label("", 13f, white)
        levelCard.addView(achievementView)
        root.addView(levelCard)
        root.addView(space(12))

        val historyCard = card()
        historyCard.addView(label("📊 Последние 7 дней", 18f, white, true))
        historyView = label("", 13f, muted)
        historyCard.addView(historyView)
        root.addView(historyCard)
        root.addView(space(12))

        val reminderCard = card()
        reminderCard.addView(label("🔔 Напоминания", 18f, white, true))
        reminderView = label("", 13f, muted)
        reminderCard.addView(reminderView)
        reminderCard.addView(actionButton("Настроить напоминания") { reminderSettings() },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        reminderCard.addView(actionButton("Выключить напоминания", false) { disableReminders() },
            LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(6) })
        root.addView(reminderCard)
        root.addView(space(10))
        root.addView(label("Цель — личная настройка, а не обязательная норма. Меняй её под себя.", 11f, muted))
        root.addView(actionButton("⚙ Изменить личную цель") { changeGoal() },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(navy)
            addView(root)
        })
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = rounded(panel, 20)
        elevation = dp(3).toFloat()
    }

    private fun actionButton(text: String, primary: Boolean = true, action: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 14f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (primary) navy else white)
            background = rounded(if (primary) cyan else Color.rgb(48, 66, 98), 14)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            setPadding(dp(8), 0, dp(8), 0)
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun weightedParams() = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
        marginStart = dp(3); marginEnd = dp(3)
    }

    private fun addWater(ml: Int) {
        if (ml !in 1..3000) return
        drank += ml
        val entries = JSONArray(prefs.getString("entries", "[]") ?: "[]")
        entries.put(ml)
        val xp = prefs.getInt("xp", 0) + 10
        prefs.edit().putInt("drank", drank).putInt("xp", xp)
            .putString("entries", entries.toString()).apply()
        render()
        Toast.makeText(this, "+$ml мл · +10 XP", Toast.LENGTH_SHORT).show()
    }

    private fun customAmount() {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Например, 200"
        }
        AlertDialog.Builder(this).setTitle("Свой объём (мл)").setView(field)
            .setPositiveButton("Добавить") { _, _ ->
                val amount = field.text.toString().toIntOrNull()
                if (amount == null || amount !in 1..3000) {
                    Toast.makeText(this, "Введи число от 1 до 3000", Toast.LENGTH_SHORT).show()
                } else addWater(amount)
            }.setNegativeButton("Отмена", null).show()
    }

    private fun undo() {
        val entries = JSONArray(prefs.getString("entries", "[]") ?: "[]")
        if (entries.length() == 0) {
            Toast.makeText(this, "Сегодня записей пока нет", Toast.LENGTH_SHORT).show()
            return
        }
        val last = entries.getInt(entries.length() - 1)
        entries.remove(entries.length() - 1)
        drank = (drank - last).coerceAtLeast(0)
        val xp = (prefs.getInt("xp", 0) - 10).coerceAtLeast(0)
        prefs.edit().putInt("drank", drank).putInt("xp", xp)
            .putString("entries", entries.toString()).apply()
        render()
        Toast.makeText(this, "Запись отменена: $last мл", Toast.LENGTH_SHORT).show()
    }

    private fun changeGoal() {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(goal.toString())
            hint = "Цель в мл"
        }
        AlertDialog.Builder(this).setTitle("Твоя личная цель").setMessage("Это настройка приложения, а не медицинская рекомендация.")
            .setView(field).setPositiveButton("Сохранить") { _, _ ->
                val value = field.text.toString().toIntOrNull()
                if (value == null || value !in 100..10000) {
                    Toast.makeText(this, "Введи число от 100 до 10 000", Toast.LENGTH_SHORT).show()
                } else {
                    goal = value
                    prefs.edit().putInt("goal", goal).apply()
                    render()
                }
            }.setNegativeButton("Отмена", null).show()
    }

    private fun render() {
        amountView.text = "$drank мл"
        goalView.text = "из личной цели $goal мл"
        val percent = ((drank * 100) / goal).coerceIn(0, 100)
        progress.progress = percent
        progressLabel.text = "$percent% выполнено"
        val xp = prefs.getInt("xp", 0)
        val level = when {
            xp >= 500 -> "5 · Легенда океана 🌊"
            xp >= 300 -> "4 · Хранитель океана 🐳"
            xp >= 150 -> "3 · Повелитель волн 🐬"
            xp >= 50 -> "2 · Исследователь 🫧"
            else -> "1 · Капелька 💧"
        }
        levelView.text = level
        xpView.text = "$xp XP · до следующего уровня: ${when { xp < 50 -> 50 - xp; xp < 150 -> 150 - xp; xp < 300 -> 300 - xp; xp < 500 -> 500 - xp; else -> 0 }} XP"
        val badges = mutableListOf<String>()
        if (drank > 0) badges.add("🌱 Первый глоток")
        if (drank >= 500) badges.add("💦 500 мл")
        if (drank >= 1000) badges.add("✨ 1000 мл")
        if (drank >= goal) badges.add("🏅 Личная цель достигнута")
        achievementView.text = if (badges.isEmpty()) "Достижения: пока закрыты — начни с первой записи!" else "Достижения:\n" + badges.joinToString("   •   ")
        historyView.text = buildHistory()
        reminderView.text = if (prefs.getBoolean("reminders", false)) {
            "Включены · каждые $interval мин · ${formatTime(start)}–${formatTime(end)}"
        } else "Выключены. Можно включить и выбрать время."
    }

    private fun buildHistory(): String {
        val sdf = SimpleDateFormat("yyyyMMdd", Locale.US)
        val dayLabel = SimpleDateFormat("EEE", Locale("ru"))
        val cal = Calendar.getInstance()
        val lines = mutableListOf<String>()
        for (i in 6 downTo 0) {
            cal.time = Date()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            val key = sdf.format(cal.time)
            val value = if (key == todayKey()) drank else prefs.getInt("history_$key", 0)
            lines.add("${dayLabel.format(cal.time)}: $value мл")
        }
        return lines.joinToString("\n")
    }

    private fun reminderSettings() {
        val choices = arrayOf("15 минут", "30 минут", "45 минут", "1 час", "2 часа", "3 часа", "4 часа")
        val values = longArrayOf(15, 30, 45, 60, 120, 180, 240)
        var selected = values.indexOf(interval).takeIf { it >= 0 } ?: 3
        AlertDialog.Builder(this).setTitle("Как часто напоминать?")
            .setSingleChoiceItems(choices, selected) { _, which -> selected = which }
            .setPositiveButton("Далее") { _, _ ->
                interval = values[selected]
                chooseTime(true)
            }.setNegativeButton("Отмена", null).show()
    }

    private fun chooseTime(isStart: Boolean) {
        val value = if (isStart) start else end
        TimePickerDialog(this, { _, hour, minute ->
            val mins = hour * 60 + minute
            if (isStart) start = mins else end = mins
            if (isStart) chooseTime(false) else {
                prefs.edit().putBoolean("reminders", true).putInt("start", start)
                    .putInt("end", end).putLong("interval", interval).apply()
                if (hasNotificationPermission()) {
                    scheduleReminders()
                    Toast.makeText(this, "Напоминания включены", Toast.LENGTH_LONG).show()
                } else {
                    askNotificationPermission()
                    Toast.makeText(this, "Разреши уведомления и снова включи напоминания", Toast.LENGTH_LONG).show()
                }
                render()
            }
        }, value / 60, value % 60, true).apply {
            setTitle(if (isStart) "Начало периода" else "Конец периода")
            show()
        }
    }

    private fun scheduleReminders() {
        val safeInterval = interval.coerceIn(15L, 240L)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(safeInterval, TimeUnit.MINUTES)
            .setInitialDelay(safeInterval, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "water_quest_reminders", ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    private fun disableReminders() {
        prefs.edit().putBoolean("reminders", false).apply()
        WorkManager.getInstance(this).cancelUniqueWork("water_quest_reminders")
        render()
        Toast.makeText(this, "Напоминания выключены", Toast.LENGTH_SHORT).show()
    }

    private fun formatTime(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    private fun hasNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 22)
        }
    }
}
