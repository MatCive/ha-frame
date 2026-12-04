package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLogTest {

    @Test fun levels() {
        assertEquals(AppLog.Level.NONE, AppLog.parseLevel("none"))
        assertEquals(AppLog.Level.ERRORS, AppLog.parseLevel("errors"))
        assertEquals(AppLog.Level.ALL, AppLog.parseLevel("all"))
        assertEquals(AppLog.Level.ERRORS, AppLog.parseLevel("unknown"))   // predefinito
    }

    @Test fun keepsTodayAndPreviousDays() {
        assertEquals(setOf("2026-12-04", "2026-12-03", "2026-12-02"), AppLog.keptDays("2026-12-04", 3))
        assertEquals(setOf("2026-12-04"), AppLog.keptDays("2026-12-04", 1))
        assertEquals(setOf("2026-12-04"), AppLog.keptDays("2026-12-04", 0))
    }

    @Test fun retentionCrossesMonthAndYear() {
        assertEquals(setOf("2027-01-01", "2026-12-31"), AppLog.keptDays("2027-01-01", 2))
        assertEquals(setOf("2028-03-01", "2028-02-29"), AppLog.keptDays("2028-03-01", 2))
        assertEquals(30, AppLog.keptDays("2026-03-30", 30).size)  // anche col cambio dell'ora legale
    }
}
