package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashUploadTest {
    @Test fun dailyLimit() {
        val max = CrashUpload.MAX_PER_DAY
        assertEquals(max, CrashUpload.remainingToday(null, "2026-12-04"))
        assertEquals(max, CrashUpload.remainingToday("2026-12-03:3", "2026-12-04"))   // giorno nuovo
        assertEquals(max - 1, CrashUpload.remainingToday("2026-12-04:1", "2026-12-04"))
        assertEquals(0, CrashUpload.remainingToday("2026-12-04:3", "2026-12-04"))
        assertEquals(0, CrashUpload.remainingToday("2026-12-04:9", "2026-12-04"))
        assertEquals(0, CrashUpload.remainingToday("2026-12-04:x", "2026-12-04"))      // contatore rovinato: prudenza
        assertEquals(max, CrashUpload.remainingToday("garbage", "2026-12-04"))
    }
}
