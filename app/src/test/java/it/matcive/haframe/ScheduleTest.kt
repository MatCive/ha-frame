package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ScheduleTest {

    private fun at(h: Int, m: Int) = Calendar.getInstance().apply {
        set(2026, Calendar.NOVEMBER, 29, h, m, 0); set(Calendar.MILLISECOND, 0)
    }

    @Test fun parse() {
        assertEquals(7 * 60 + 30, Schedule.parseMinutes("07:30"))
        assertEquals(0, Schedule.parseMinutes("0:00"))
        assertNull(Schedule.parseMinutes("24:00"))
        assertNull(Schedule.parseMinutes("7.30"))
        assertNull(Schedule.parseMinutes(""))
    }

    @Test fun sameDayWindow() {
        assertTrue(Schedule.isWithin("07:00", "23:00", at(7, 0)))
        assertTrue(Schedule.isWithin("07:00", "23:00", at(22, 59)))
        assertFalse(Schedule.isWithin("07:00", "23:00", at(23, 0)))
        assertFalse(Schedule.isWithin("07:00", "23:00", at(3, 0)))
    }

    @Test fun overnightWindow() {
        assertTrue(Schedule.isWithin("22:00", "06:00", at(23, 30)))
        assertTrue(Schedule.isWithin("22:00", "06:00", at(5, 59)))
        assertFalse(Schedule.isWithin("22:00", "06:00", at(6, 0)))
        assertFalse(Schedule.isWithin("22:00", "06:00", at(12, 0)))
    }

    @Test fun nextOccurrence() {
        val from = at(23, 40).timeInMillis
        val next = Calendar.getInstance().apply { timeInMillis = Schedule.nextOccurrence("07:00", from)!! }
        assertEquals(30, next.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, next.get(Calendar.HOUR_OF_DAY))
        val sameDay = Calendar.getInstance().apply { timeInMillis = Schedule.nextOccurrence("23:50", from)!! }
        assertEquals(29, sameDay.get(Calendar.DAY_OF_MONTH))
    }
}
