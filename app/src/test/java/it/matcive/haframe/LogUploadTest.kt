package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.GZIPInputStream

class LogUploadTest {

    private fun gunzip(b: ByteArray) = GZIPInputStream(b.inputStream()).bufferedReader().readText()

    @Test fun gzipRoundTrip() {
        val text = "HA Frame 0.11.0\nàèìòù\n".repeat(100)
        assertEquals(text, gunzip(LogUpload.gzip(text)))
    }

    @Test fun tooBigKeepsTheEnd() {
        // Testo casuale (poco comprimibile): deve stare nel limite tenendo la parte finale.
        val rnd = java.util.Random(1)
        val text = (1..20_000).joinToString("\n") { "riga $it " + rnd.nextLong().toString(36) } + "\nULTIMA"
        val out = LogUpload.gzip(text, maxBytes = 20_000)
        assertTrue(out.size <= 20_000)
        val back = gunzip(out)
        assertTrue(back.startsWith("…") && back.endsWith("ULTIMA"))
    }

    @Test fun parseCode() {
        assertEquals("K7F2-9QXM", LogUpload.parseCode("""{"code":"K7F2-9QXM"}"""))
        for (body in listOf("""{"code":"<script>"}""", """{"error":"x"}""", """{"code":""}""")) {
            val e = runCatching { LogUpload.parseCode(body) }.exceptionOrNull()
            assertTrue(body, e is LogUpload.UploadException)
        }
    }
}
