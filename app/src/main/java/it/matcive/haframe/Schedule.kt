package it.matcive.haframe

import java.util.Calendar

/** Utility per fasce orarie "HH:mm", anche a cavallo della mezzanotte (es. 22:00–06:00). */
object Schedule {

    fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun isValid(hhmm: String) = parseMinutes(hhmm) != null

    private fun nowMinutes(cal: Calendar = Calendar.getInstance()) =
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

    /** true se l'ora attuale è nella fascia [start, end). */
    fun isWithin(start: String, end: String, cal: Calendar = Calendar.getInstance()): Boolean {
        val s = parseMinutes(start) ?: return true
        val e = parseMinutes(end) ?: return true
        val n = nowMinutes(cal)
        return when {
            s == e -> true
            s < e -> n in s until e
            else -> n >= s || n < e   // attraversa la mezzanotte
        }
    }

    /** Timestamp (ms) della prossima occorrenza di hh:mm nel futuro. */
    fun nextOccurrence(hhmm: String, from: Long = System.currentTimeMillis()): Long? {
        val minutes = parseMinutes(hhmm) ?: return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= from) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    /** Programma attivo e non vuoto: altrimenti si considera sempre acceso (mai bloccare il tablet). */
    fun screenShouldBeOn(p: Prefs): Boolean {
        val s = p.screenSchedule
        return !p.screenScheduleEnabled || s.isEmpty || s.isActive()
    }

    fun slideshowActive(p: Prefs): Boolean {
        val s = p.photoSchedule
        return !p.slideshowScheduleEnabled || s.isEmpty || s.isActive()
    }
}
