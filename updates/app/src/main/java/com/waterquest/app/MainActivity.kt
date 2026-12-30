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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        window.decorView.systemUiVisibility = 0

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(22))
            setBackgroundColor(bgColor)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(12))
            addView(root)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val menu = Button(this).apply {
            text = "☰"
            textSize = 24f
            setTextColor(0xFFBDEEFF.toInt())
            background = roundedBg(0xFF1A2B4A.toInt(), dp(15))
            setPadding(0, 0, 0, 0)
            setOnClickListener { showMenu(this) }
        }
        header.addView(menu, LinearLayout.LayoutParams(dp(52), dp(48)))
        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titleBox.addView(TextView(this).apply {
            text = "WATER QUEST"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF65D9EE.toInt())
        })
        titleBox.addView(TextView(this).apply {
            text = "ТВОЁ ВОДНОЕ ПРИКЛЮЧЕНИЕ"
            textSize = 9f
            letterSpacing = .12f
            setTextColor(0xFF9EB4D0.toInt())
        })
        header.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "◉"
            textSize = 22f
            setTextColor(0xFF8ADFFF.toInt())
            gravity = Gravity.CENTER
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Звуковые эффекты скоро появятся", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(dp(42), dp(48)))
        root.addView(header)
        root.addView(space(12))

        val hero = card()
        hero.orientation = LinearLayout.HORIZONTAL
        hero.gravity = Gravity.CENTER_VERTICAL
        hero.addView(DropMascot(), LinearLayout.LayoutParams(dp(100), dp(116)))
        val heroText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        heroText.addView(TextView(this).apply {
            text = "Привет, путешественник!"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF2F7FF.toInt())
        })
        heroText.addView(TextView(this).apply {
            text = "Каждый глоток приближает тебя к цели. Продолжим?"
            textSize = 12f
            setTextColor(0xFFA9BBD6.toInt())
        })
        hero.addView(heroText, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(hero)
        root.addView(space(12))

        val waterCard = card()
        waterCard.addView(TextView(this).apply {
            text = "ТВОЙ ВОДНЫЙ ПРОГРЕСС"
            textSize = 12f
            letterSpacing = .08f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF8ADFFF.toInt())
        })
        amountText = TextView(this).apply {
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF2F7FF.toInt())
            setPadding(0, dp(8), 0, 0)
        }
        waterCard.addView(amountText)
        goalText = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFA9BBD6.toInt())
        }
        waterCard.addView(goalText)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF36C8F4.toInt())
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF263A5B.toInt())
        }
        waterCard.addView(progress, LinearLayout.LayoutParams(-1, dp(12)).apply {
            topMargin = dp(12); bottomMargin = dp(5)
        })
        waterCard.addView(TextView(this).apply {
            text = "Добавляй воду и получай опыт (XP)"
            textSize = 11f
            setTextColor(0xFF9EB4D0.toInt())
        })
        root.addView(waterCard)
        root.addView(space(10))

        addButton("＋  Добавить 150 мл") { addWater(150) }
        addButton("＋  Добавить 250 мл") { addWater(250) }
        addButton("Другая сумма воды") { customWater() }

        root.addView(space(8))
        val pillCard = card()
        pillCard.orientation = LinearLayout.HORIZONTAL
        pillCard.gravity = Gravity.CENTER_VERTICAL
        val pillInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pillInfo.addView(TextView(this).apply {
            text = "💊  Таблетки"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF2F7FF.toInt())
        })
        pillInfo.addView(TextView(this).apply {
            text = "Отдельный учёт, не смешивается с водой"
            textSize = 11f
            setTextColor(0xFFA9BBD6.toInt())
        })
        pillCard.addView(pillInfo, LinearLayout.LayoutParams(0, -2, 1f))
        val pillBtn = actionButton("Добавить") { addPillRecord() }
        pillCard.addView(pillBtn, LinearLayout.LayoutParams(dp(104), dp(44)))
        root.addView(pillCard)
        root.addView(space(10))

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFFFD36A.toInt())
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        root.addView(status)
        levelText = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF8ADFFF.toInt())
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        root.addView(levelText)

        val questCard = card()
        questCard.addView(TextView(this).apply {
            text = "⚡ ЕЖЕДНЕВНОЕ ЗАДАНИЕ"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF8ADFFF.toInt())
        })
        questCard.addView(TextView(this).apply {
            text = "Выпей 2 л воды"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF2F7FF.toInt())
            setPadding(0, dp(6), 0, dp(2))
        })
        questCard.addView(TextView(this).apply {
            text = "Награда: +50 XP · Прогресс: ${drank.coerceAtMost(2000)} / 2000 мл"
            textSize = 11f
            setTextColor(0xFFA9BBD6.toInt())
        })
        root.addView(questCard)
        root.addView(space(12))

        root.addView(TextView(this).apply {
            text = "СТАТИСТИКА ЗА НЕДЕЛЮ"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF8ADFFF.toInt())
        })
        historyChart = WeekChart()
        root.addView(historyChart, LinearLayout.LayoutParams(-1, dp(175)).apply { topMargin = dp(6) })
        root.addView(space(12))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBg(0xFF192A48.toInt(), dp(18))
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        val navItems = listOf(
            "⌂\nГлавная" to { Toast.makeText(this, "Ты на главной", Toast.LENGTH_SHORT).show() },
            "▥\nСтатистика" to { showStats() },
            "⚡\nЗадания" to { android.app.AlertDialog.Builder(this).setTitle("Задания").setMessage("Выпей 2 л воды за день и получи +50 XP. Текущий прогресс: ${drank.coerceAtMost(2000)} / 2000 мл.").setPositiveButton("Понятно", null).show() },
            "☺\nПрофиль" to { android.app.AlertDialog.Builder(this).setTitle("Профиль").setMessage("Уровень: ${levelFor(prefs.getInt("xp", 0))}\nОпыт: ${prefs.getInt("xp", 0)} XP\nВода сегодня: $drank мл\nЗаписи о таблетках: $pills").setPositiveButton("Закрыть", null).show() }
        )
        navItems.forEach { (label, action) ->
            val item = TextView(this).apply {
                text = label
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(0xFFBDEEFF.toInt())
                setPadding(dp(3), dp(5), dp(3), dp(5))
                setOnClickListener { action() }
            }
            nav.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)
        setContentView(scroll)
    }

    private fun space(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun roundedBg(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(13), dp(15), dp(13))
        background = roundedBg(0xFF1A2B49.toInt(), dp(18))
    }

    private fun actionButton(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(0xFF06172D.toInt())
        background = roundedBg(0xFF43C8F2.toInt(), dp(14))
        setOnClickListener { action() }
    }

    private inner class DropMascot : View(this@MainActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            p.color = 0xFF48C9F2.toInt()
            val path = android.graphics.Path().apply {
                moveTo(cx, cy - height * .39f)
                cubicTo(cx - width * .10f, cy - height * .13f, cx - width * .35f, cy + height * .06f, cx - width * .27f, cy + height * .28f)
                cubicTo(cx - width * .18f, cy + height * .52f, cx + width * .18f, cy + height * .52f, cx + width * .27f, cy + height * .28f)
                cubicTo(cx + width * .35f, cy + height * .06f, cx + width * .10f, cy - height * .13f, cx, cy - height * .39f)
                close()
            }
            canvas.drawPath(path, p)
            p.color = 0xFF087BAF.toInt()
            canvas.drawOval(cx - width * .23f, cy + height * .12f, cx + width * .23f, cy + height * .29f, p)
            p.color = 0xFF09233D.toInt()
            canvas.drawCircle(cx - width * .09f, cy + height * .02f, dp(3).toFloat(), p)
            canvas.drawCircle(cx + width * .09f, cy + height * .02f, dp(3).toFloat(), p)
            p.color = 0xFFFFD36A.toInt()
            canvas.drawRoundRect(cx - width * .28f, cy + height * .20f, cx + width * .28f, cy + height * .28f, dp(5).toFloat(), dp(5).toFloat(), p)
            p.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(cx - width * .11f, cy - height * .17f, dp(4).toFloat(), p)
        }
    }
    private fun addText(value: String, size: Float, color: Int = 0xFFF2F7FF.toInt()): TextView {
        val t = TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(0, 7, 0, 7) }
        root.addView(t)
        return t
    }

    private fun addButton(label: String, action: () -> Unit) {
        val b = actionButton(label, action)
        b.setPadding(dp(12), dp(13), dp(12), dp(13))
        root.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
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
