package it.matcive.haframe

import java.util.Calendar

/**
 * Programma settimanale: per ogni giorno (1 = lunedì … 7 = domenica) un elenco di fasce orarie.
 * Una fascia con fine ≤ inizio attraversa la mezzanotte (es. 22:00–06:00 finisce il giorno dopo);
 * inizio = fine vale 24 ore. Un giorno senza fasce è "spento" tutto il giorno.
 *
 * Formato di salvataggio (leggibile e senza dipendenze): "1=07:00-09:00,17:00-23:30;6=08:00-00:00"
 */
class WeeklySchedule(days: Map<Int, List<Window>> = emptyMap()) {

    data class Window(val start: Int, val end: Int) : Comparable<Window> {
        /** Durata in minuti (attraversamento della mezzanotte incluso). */
        val length: Int get() = if (end > start) end - start else end + 1440 - start
        override fun compareTo(other: Window) = compareValuesBy(this, other, { it.start }, { it.end })
        fun format() = "${hhmm(start)}-${hhmm(end)}"
    }

    val days: Map<Int, List<Window>> = (1..7).associateWith { d -> days[d].orEmpty().sorted() }

    val isEmpty: Boolean get() = days.values.all { it.isEmpty() }

    fun windows(day: Int): List<Window> = days[day].orEmpty()

    fun with(day: Int, windows: List<Window>) = WeeklySchedule(days + (day to windows))

    /** È attivo nell'istante [cal]? Controlla le fasce di oggi e quelle di ieri che passano la mezzanotte. */
    fun isActive(cal: Calendar = Calendar.getInstance()): Boolean {
        val day = isoDay(cal)
        val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (windows(day).any { minute >= it.start && minute < it.start + it.length }) return true
        val yesterday = if (day == 1) 7 else day - 1
        return windows(yesterday).any { it.start + it.length > 1440 && minute < it.start + it.length - 1440 }
    }

    /**
     * Prossimo istante (ms) in cui il programma passa da spento ad acceso ([turningOn] = true)
     * o da acceso a spento. Null se non succede nei prossimi 8 giorni.
     */
    fun nextEdge(from: Long, turningOn: Boolean): Long? {
        val candidates = sortedSetOf<Long>()
        val base = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        for (offset in -1..8) {
            val dayStart = (base.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            for (w in windows(isoDay(dayStart))) {
                candidates += at(dayStart, w.start)
                candidates += at(dayStart, w.start + w.length)
            }
        }
        val c = Calendar.getInstance()
        for (t in candidates) {
            if (t <= from) continue
            c.timeInMillis = t - 60_000; val before = isActive(c)
            c.timeInMillis = t; val after = isActive(c)
            if (turningOn && !before && after) return t
            if (!turningOn && before && !after) return t
        }
        return null
    }

    fun serialize(): String = days.filterValues { it.isNotEmpty() }
        .entries.joinToString(";") { (d, ws) -> "$d=" + ws.joinToString(",") { it.format() } }

    /**
     * Riassunto compatto, raggruppando i giorni consecutivi uguali:
     * "Mon–Fri 07:00–09:00, 17:00–23:30 · Sat–Sun 08:00–00:00".
     * [order] è l'ordine dei giorni da mostrare (es. con la domenica per prima).
     */
    fun summary(dayName: (Int) -> String, order: List<Int> = (1..7).toList(), off: String): String {
        val groups = mutableListOf<Pair<MutableList<Int>, List<Window>>>()
        for (d in order) {
            val ws = windows(d)
            val last = groups.lastOrNull()
            if (last != null && last.second == ws && last.first.last() == order[order.indexOf(d) - 1]) last.first += d
            else groups += mutableListOf(d) to ws
        }
        return groups.joinToString(" · ") { (ds, ws) ->
            val names = if (ds.size > 2) "${dayName(ds.first())}–${dayName(ds.last())}" else ds.joinToString(", ") { dayName(it) }
            val times = if (ws.isEmpty()) off else ws.joinToString(", ") { "${hhmm(it.start)}–${hhmm(it.end)}" }
            "$names $times"
        }
    }

    override fun equals(other: Any?) = other is WeeklySchedule && other.days == days
    override fun hashCode() = days.hashCode()

    companion object {
        fun hhmm(m: Int) = "%02d:%02d".format((m / 60) % 24, m % 60)

        /** Calendar usa domenica = 1; qui lunedì = 1 … domenica = 7 (ISO). */
        fun isoDay(cal: Calendar) = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1

        private fun at(dayStart: Calendar, minutes: Int): Long =
            (dayStart.clone() as Calendar).apply { add(Calendar.MINUTE, minutes) }.timeInMillis

        fun parse(s: String?): WeeklySchedule {
            if (s.isNullOrBlank()) return WeeklySchedule()
            val map = mutableMapOf<Int, List<Window>>()
            for (part in s.split(';')) {
                val day = part.substringBefore('=').trim().toIntOrNull() ?: continue
                if (day !in 1..7) continue
                map[day] = part.substringAfter('=', "").split(',').mapNotNull { w ->
                    val a = Schedule.parseMinutes(w.substringBefore('-'))
                    val b = Schedule.parseMinutes(w.substringAfter('-', ""))
                    if (a != null && b != null) Window(a, b) else null
                }
            }
            return WeeklySchedule(map)
        }

        /** Stessa fascia tutti i giorni (usato per convertire le impostazioni delle versioni precedenti). */
        fun everyDay(start: String, end: String): WeeklySchedule {
            val a = Schedule.parseMinutes(start) ?: return WeeklySchedule()
            val b = Schedule.parseMinutes(end) ?: return WeeklySchedule()
            return WeeklySchedule((1..7).associateWith { listOf(Window(a, b)) })
        }
    }
}
