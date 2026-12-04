package it.matcive.haframe

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/**
 * Caricamento del rapporto di diagnostica sul server di assistenza (Cloudflare Worker in server/log-worker).
 *
 * Si invia solo su richiesta esplicita (impostazioni sul tablet o pagina web) e solo il rapporto già
 * filtrato da [Privacy]: niente indirizzi, nomi, e-mail, token o nomi di foto. Il server risponde con un
 * codice breve da comunicare a chi deve leggere il log; i file vengono cancellati dopo 30 giorni.
 */
object LogUpload {

    /** Dimensione massima accettata dal server (compresso). */
    private const val MAX_BYTES = 2 * 1024 * 1024

    class UploadException(val reason: String) : Exception(reason)

    fun available(ctx: Context): Boolean = Prefs(ctx).logUploadUrl.startsWith("https://")

    /** Comprime il testo; se è troppo grande tiene la parte finale (la più utile). */
    fun gzip(text: String, maxBytes: Int = MAX_BYTES): ByteArray {
        var t = text
        while (true) {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(t.toByteArray(Charsets.UTF_8)) }
            if (out.size() <= maxBytes || t.length < 1000) return out.toByteArray()
            t = "…\n" + t.takeLast(t.length / 2)
        }
    }

    /** Codice restituito dal server, validato (lettere maiuscole, cifre e trattino). */
    fun parseCode(body: String): String {
        val code = JSONObject(body).optString("code")
        if (!Regex("^[A-Z0-9-]{4,20}$").matches(code)) throw UploadException("bad_response")
        return code
    }

    /**
     * Prepara e invia il rapporto. Da chiamare fuori dal thread principale. Restituisce il codice.
     * [reason]: "manual" (richiesto dall'utente) oppure "crash" (invio automatico dopo un arresto anomalo).
     */
    fun upload(ctx: Context, reason: String = "manual"): String {
        val base = Prefs(ctx).logUploadUrl
        if (!base.startsWith("https://")) throw UploadException("not_configured")
        val body = gzip(Diagnostics.report(ctx))
        val conn = Tls.open(ctx, "$base/upload", 30_000)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/gzip")
            conn.setRequestProperty("X-HAFrame-Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            conn.setRequestProperty("X-HAFrame-Reason", reason)
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
            val status = conn.responseCode
            if (status == 429) throw UploadException("too_many")
            if (status != 200) throw UploadException("HTTP $status")
            val code = parseCode(conn.inputStream.bufferedReader().readText())
            AppLog.i("Log caricato sul server di assistenza ($reason, ${body.size / 1024} KB), codice $code")
            return code
        } finally {
            conn.disconnect()
        }
    }
}
