package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class ImmichTest {

    @Test fun normalizeAddsSchemeAndPort() {
        assertEquals("http://192.168.1.20:2283", Immich.normalizeUrl("192.168.1.20"))
        assertEquals("http://nas.local:8080", Immich.normalizeUrl("nas.local:8080/"))
        assertEquals("http://192.168.1.20:2283", Immich.normalizeUrl(" 192.168.1.20/api "))
    }

    @Test fun normalizeKeepsExplicitUrl() {
        assertEquals("https://photos.example.com", Immich.normalizeUrl("https://photos.example.com/api/"))
        assertEquals("http://10.0.0.2:2283", Immich.normalizeUrl("http://10.0.0.2:2283"))
    }

    @Test fun normalizeRejectsInvalid() {
        assertNull(Immich.normalizeUrl(""))
        assertNull(Immich.normalizeUrl("http:/broken"))
        assertNull(Immich.normalizeUrl("my server"))
    }

    @Test fun chooseKeepsMemoriesAndCachedFirst() {
        val out = Immich.choose(
            memories = listOf("m1", "m2"),
            others = listOf("a", "b", "c", "d", "m1"),
            cached = setOf("c", "d"),
            max = 4
        )
        assertEquals(listOf("m1", "m2", "c", "d"), out.toList())
    }

    @Test fun chooseNeverDropsMemories() {
        val out = Immich.choose(listOf("m1", "m2", "m3"), listOf("a"), emptySet(), max = 2)
        assertEquals(listOf("m1", "m2", "m3"), out.toList())
    }

    @Test fun memoryIsCurrent() {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val now = f.parse("2026-11-30 10:00")!!
        assertTrue(Immich.isCurrent("2026-11-30T00:00:00.000Z", "2026-12-01T00:00:00.000Z", null, now, "11-30"))
        assertFalse(Immich.isCurrent("2026-11-29T00:00:00.000Z", "2026-11-30T00:00:00.000Z", null, now, "11-30"))
        // senza periodo di visualizzazione vale la data del ricordo
        assertTrue(Immich.isCurrent(null, null, "2026-11-30T00:00:00.000Z", now, "11-30"))
        assertFalse(Immich.isCurrent("", "", "2026-11-29T00:00:00.000Z", now, "11-30"))
    }
}
