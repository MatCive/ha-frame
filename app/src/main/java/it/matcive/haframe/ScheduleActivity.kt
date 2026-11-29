package it.matcive.haframe

import android.app.TimePickerDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.os.ConfigurationCompat
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

/**
 * Editor del programma settimanale (foto o schermo): più fasce orarie per ogni giorno.
 * Le modifiche vengono salvate subito.
 */
class ScheduleActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var kind: String
    private lateinit var schedule: WeeklySchedule
    private lateinit var daysBox: LinearLayout
    private val locale: Locale by lazy { ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        kind = intent.getStringExtra(EXTRA_KIND) ?: "photo"
        schedule = if (kind == "screen") prefs.screenSchedule else prefs.photoSchedule
        title = getString(if (kind == "screen") R.string.schedule_screen_title else R.string.schedule_photo_title)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }
        val enableKey = if (kind == "screen") "screen_schedule" else "slideshow_schedule"
        root.addView(SwitchCompat(this).apply {
            text = getString(if (kind == "screen") R.string.schedule_enable_screen else R.string.schedule_enable_photo)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isChecked = prefs.sp.getBoolean(enableKey, false)
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, on ->
                prefs.sp.edit { putBoolean(enableKey, on) }
                daysBox.alpha = if (on) 1f else 0.45f
            }
        })
        root.addView(text(getString(if (kind == "screen") R.string.schedule_screen_help else R.string.schedule_photo_help), 14f).apply {
            setTextColor(ContextCompat.getColor(context, android.R.color.darker_gray))
            setPadding(0, 0, 0, dp(12))
        })
        daysBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            alpha = if (prefs.sp.getBoolean(enableKey, false)) 1f else 0.45f
        }
        root.addView(daysBox)
        setContentView(ScrollView(this).apply { id = View.generateViewId(); addView(root) })
        Insets.applySystemBars(findViewById(android.R.id.content), top = false)
        render()
    }

    // ------------------------------------------------------------ disegno

    /** Giorni nell'ordine della lingua (lunedì per l'italiano, domenica per l'inglese USA). */
    private fun dayOrder(): List<Int> {
        val first = (Calendar.getInstance(locale).firstDayOfWeek + 5) % 7 + 1
        return (0..6).map { (first - 1 + it) % 7 + 1 }
    }

    private fun dayName(iso: Int, short: Boolean = false): String {
        val sym = DateFormatSymbols.getInstance(locale)
        val names = if (short) sym.shortWeekdays else sym.weekdays
        return names[iso % 7 + 1].replaceFirstChar { it.uppercase(locale) }
    }

    private fun render() {
        daysBox.removeAllViews()
        for (day in dayOrder()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.schedule_day)
                setPadding(dp(14), dp(8), dp(8), dp(8))
            }
            val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            header.addView(text(dayName(day), 17f).apply { setTypeface(typeface, Typeface.BOLD) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            header.addView(flatButton(getString(R.string.schedule_add)) { addWindow(day) })
            header.addView(flatButton(getString(R.string.schedule_copy)) { copyDay(day) })
            card.addView(header)

            val ws = schedule.windows(day)
            if (ws.isEmpty()) {
                card.addView(text(getString(if (kind == "screen") R.string.schedule_day_off_screen else R.string.schedule_day_off_photo), 15f).apply {
                    setTextColor(ContextCompat.getColor(context, android.R.color.darker_gray))
                    setPadding(0, 0, 0, dp(6))
                })
            }
            ws.forEachIndexed { i, w ->
                val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                val label = buildString {
                    append(formatTime(w.start)).append("  –  ").append(formatTime(w.end))
                    if (w.start + w.length > 1440 && w.length < 1440) append("  ").append(getString(R.string.schedule_next_day))
                    if (w.length == 1440) append("  ").append(getString(R.string.schedule_all_day))
                }
                row.addView(text(label, 18f).apply {
                    setPadding(0, dp(8), 0, dp(8))
                    setOnClickListener { editWindow(day, i) }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(flatButton("✕") { setWindows(day, ws.filterIndexed { j, _ -> j != i }) }.apply {
                    contentDescription = getString(R.string.schedule_delete)
                })
                card.addView(row)
            }
            daysBox.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
    }

    // ------------------------------------------------------------ modifiche

    private fun setWindows(day: Int, ws: List<WeeklySchedule.Window>) {
        schedule = schedule.with(day, ws)
        prefs.saveSchedule(kind, schedule)
        render()
    }

    private fun addWindow(day: Int) {
        // Proposta: un'ora dopo l'ultima fascia del giorno (se resta spazio prima di sera), altrimenti 07:00–09:00.
        val last = schedule.windows(day).lastOrNull()
        val start = last?.let { it.end + 60 }?.takeIf { last.end > last.start && it <= 21 * 60 } ?: 7 * 60
        pickWindow(day, start, (start + 120) % 1440) { w -> setWindows(day, schedule.windows(day) + w) }
    }

    private fun editWindow(day: Int, index: Int) {
        val w = schedule.windows(day)[index]
        pickWindow(day, w.start, w.end) { nw ->
            setWindows(day, schedule.windows(day).mapIndexed { j, old -> if (j == index) nw else old })
        }
    }

    /** Due selettori in sequenza: inizio e poi fine. */
    private fun pickWindow(day: Int, start: Int, end: Int, done: (WeeklySchedule.Window) -> Unit) {
        val is24 = DateFormat.is24HourFormat(this)
        TimePickerDialog(this, { _, h1, m1 ->
            TimePickerDialog(this, { _, h2, m2 ->
                done(WeeklySchedule.Window(h1 * 60 + m1, h2 * 60 + m2))
            }, end / 60, end % 60, is24).apply {
                setTitle(getString(R.string.schedule_pick_end, dayName(day)))
                show()
            }
        }, start / 60, start % 60, is24).apply {
            setTitle(getString(R.string.schedule_pick_start, dayName(day)))
            show()
        }
    }

    private fun copyDay(from: Int) {
        val days = dayOrder().filter { it != from }
        val checked = BooleanArray(days.size)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.schedule_copy_title, dayName(from)))
            .setMultiChoiceItems(days.map { dayName(it) }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setNeutralButton(R.string.schedule_copy_weekdays) { _, _ -> copyTo(from, (1..5).filter { it != from }) }
            .setPositiveButton(android.R.string.ok) { _, _ -> copyTo(from, days.filterIndexed { i, _ -> checked[i] }) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun copyTo(from: Int, targets: List<Int>) {
        val ws = schedule.windows(from)
        targets.forEach { schedule = schedule.with(it, ws) }
        prefs.saveSchedule(kind, schedule)
        render()
    }

    // ------------------------------------------------------------ utilità

    private fun formatTime(minutes: Int): String {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, (minutes / 60) % 24); set(Calendar.MINUTE, minutes % 60)
        }
        return DateFormat.getTimeFormat(this).format(c.time)
    }

    private fun text(s: String, sp: Float) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }

    private fun flatButton(label: String, onClick: () -> Unit) =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_KIND = "kind"
    }
}
