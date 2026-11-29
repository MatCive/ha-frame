package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class WeeklyScheduleTest {

    // 30 novembre 2026 è un lunedì: day = 1 → lunedì … 7 → domenica
    private fun at(day: Int, h: Int, m: Int = 0) = Calendar.getInstance().apply {
        set(2026, Calendar.NOVEMBER, 29 + day, h, m, 0); set(Calendar.MILLISECOND, 0)
    }

    private fun fmt(t: Long?) = t?.let { SimpleDateFormat("EEE HH:mm", Locale.ENGLISH).format(Date(it)) }

    private val weekdays = (1..5).joinToString(";") { "$it=07:00-09:00,17:00-23:30" }
    private val s = WeeklySchedule.parse("$weekdays;6=22:00-02:00;7=")

    @Test fun multipleWindowsPerDay() {
        assertTrue(s.isActive(at(1, 8)))
        assertFalse(s.isActive(at(1, 12)))
        assertTrue(s.isActive(at(1, 23, 29)))
        assertFalse(s.isActive(at(1, 23, 30)))
    }

    @Test fun overnightWindowContinuesNextDay() {
        assertTrue(s.isActive(at(6, 23)))
        assertTrue(s.isActive(at(7, 1, 30)))
        assertFalse(s.isActive(at(7, 2)))
        assertFalse(s.isActive(at(7, 12)))
    }

    @Test fun nextEdges() {
        assertEquals("Mon 17:00", fmt(s.nextEdge(at(1, 10).timeInMillis, true)))
        assertEquals("Mon 23:30", fmt(s.nextEdge(at(1, 10).timeInMillis, false)))
        assertEquals("Sat 22:00", fmt(s.nextEdge(at(5, 23, 45).timeInMillis, true)))
        assertEquals("Sun 02:00", fmt(s.nextEdge(at(6, 23).timeInMillis, false)))
        assertEquals("Mon 07:00", fmt(s.nextEdge(at(7, 3).timeInMillis, true)))
    }

    @Test fun adjacentWindowsDoNotTurnOff() {
        val adj = WeeklySchedule.parse("1=07:00-12:00,12:00-14:00")
        assertEquals("Mon 14:00", fmt(adj.nextEdge(at(1, 8).timeInMillis, false)))
    }

    @Test fun fullDayAndRoundTrip() {
        val full = WeeklySchedule.parse("3=00:00-00:00")
        assertTrue(full.isActive(at(3, 0)) && full.isActive(at(3, 23, 59)))
        assertFalse(full.isActive(at(4, 0)))
        assertEquals(s, WeeklySchedule.parse(s.serialize()))
    }

    @Test fun summaryGroupsEqualDays() {
        val names = listOf("", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        assertEquals(
            "Mon–Fri 07:00–09:00, 17:00–23:30 · Sat 22:00–02:00 · Sun off",
            s.summary({ names[it] }, off = "off")
        )
    }
}
