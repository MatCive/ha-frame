package it.matcive.haframe

/**
 * Filtro privacy per tutto ciò che finisce nel log o nel rapporto di diagnostica (GDPR):
 * il log deve servire a capire i problemi dell'app, non deve contenere dati personali.
 *
 * Vengono oscurati:
 *  - i valori configurati che possono identificare una persona o una casa: indirizzi di Home Assistant
 *    e Immich, entità (es. switch.presa_camera_mario), nomi degli album, token, chiavi API e PIN;
 *  - indirizzi e-mail, numeri di telefono, URL (resta solo schema e porta), indirizzi IP pubblici
 *    (quelli della rete locale restano solo con le prime due cifre), token e chiavi lunghe;
 *  - nomi dei file delle foto (possono contenere nomi di persone).
 */
object Privacy {

    private val EMAIL = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val URL = Regex("""\b([A-Za-z][A-Za-z0-9+.\-]*)://(?:[^\s/@'"<>]*@)?(\[[0-9A-Fa-f:.]+]|[^\s/:?#'"<>]+)(:\d+)?[^\s'"<>)\]]*""")
    private val IPV4 = Regex("""(?<![\d.])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?![\d.])""")
    /** IPv6 completo (8 gruppi) o abbreviato con "::"; gli orari (06:35:45) non corrispondono. */
    private val IPV6 = Regex("""(?<![0-9A-Za-z:])(?:(?:[0-9A-Fa-f]{1,4}:){7}[0-9A-Fa-f]{1,4}|""" +
        """(?:[0-9A-Fa-f]{1,4}(?::[0-9A-Fa-f]{1,4})*)?::(?:[0-9A-Fa-f]{1,4}(?::[0-9A-Fa-f]{1,4})*)?)(?![0-9A-Za-z:])""")
    private val PHONE = Regex("""\+\d[\d \-]{7,}\d""")
    private val BEARER = Regex("""(?i)\b(bearer|authorization|x-pin|x-api-key|api[_-]?key|token|password|pin)(["']?\s*[:=]\s*["']?)[^\s"',;&]+""")
    /** Token, chiavi e JWT: sequenze lunghe senza punti (i nomi delle classi Java ne hanno). */
    private val LONG_TOKEN = Regex("""[A-Za-z0-9_\-]{32,}""")
    private val PHOTO_FILE = Regex("""(?i)(/(?:photos|immich)/)[^\s:'"<>]+""")

    /** Oscura i dati personali in [text]; [secrets] sono i valori configurati da nascondere comunque. */
    fun redact(text: String, secrets: Collection<String> = emptyList()): String = redactor(secrets)(text)

    /** Filtro con i valori noti già compilati (usato da [AppLog] per ogni riga). */
    fun redactor(secrets: Collection<String>): (String) -> String {
        // Dal più lungo, così un valore che ne contiene un altro sparisce intero; solo parole intere.
        val known = secrets.map { it.trim() }.filter { it.length >= 3 }.distinct().sortedByDescending { it.length }
            .map { Regex("(?<![A-Za-z0-9])" + Regex.escape(it) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE) }
        return { text -> if (text.isEmpty()) text else generic(known.fold(text) { s, r -> r.replace(s, "<redacted>") }) }
    }

    private fun generic(input: String): String {
        var s = input
        s = URL.replace(s) { m ->
            val host = m.groupValues[2]
            val shown = if (IPV4.matches(host)) maskIp(IPV4.find(host)!!) else "<host>"
            "${m.groupValues[1]}://$shown${m.groupValues[3]}"
        }
        s = EMAIL.replace(s, "<email>")   // dopo gli URL: "utente:password@host" sparisce con l'URL
        s = BEARER.replace(s) { m -> "${m.groupValues[1]}${m.groupValues[2]}<redacted>" }
        s = PHOTO_FILE.replace(s) { m -> "${m.groupValues[1]}<file>" }
        s = IPV4.replace(s) { maskIp(it) }
        s = IPV6.replace(s, "<ip>")
        s = PHONE.replace(s, "<phone>")
        s = LONG_TOKEN.replace(s, "<redacted>")
        return s
    }

    /** IP privato (rete di casa): restano le prime due cifre, utili per capire la rete. Pubblico: oscurato. */
    private fun maskIp(m: MatchResult): String {
        val o = m.groupValues.drop(1).map { it.toIntOrNull() ?: 999 }
        if (o.any { it > 255 }) return m.value          // non è un IP (es. un numero di versione)
        val private = o[0] == 10 || o[0] == 127 || (o[0] == 192 && o[1] == 168) ||
            (o[0] == 172 && o[1] in 16..31) || (o[0] == 169 && o[1] == 254)
        return if (private) "${o[0]}.${o[1]}.x.x" else "<ip>"
    }

    /** Valori configurati che non devono mai comparire nel log. */
    fun secretsFrom(p: Prefs): List<String> = buildList {
        for (url in listOf(p.haUrl, p.immichUrl, p.updateUrl)) host(url)?.let { add(it) }
        addAll(listOf(p.haToken, p.immichKey, p.webPin, p.sp.getString("upload_pin", "").orEmpty(), p.settingsPin))
        addAll(listOf(p.chargeSwitchEntity, p.brightnessHaEntity).filter { it != "sun.sun" })
        // Anche la sola parte dopo il punto (es. "presa_camera_mario" senza "switch.")
        addAll(listOf(p.chargeSwitchEntity, p.brightnessHaEntity).filter { it != "sun.sun" }.map { it.substringAfter('.') })
        addAll(p.immichAlbumNames.split(", "))
    }.map { it.trim() }.filter { it.length >= 3 }

    /** Host di un indirizzo, se non è un IP (gli IP sono già gestiti da [redact]). */
    fun host(url: String): String? {
        val h = url.trim().substringAfter("://").substringBefore('/').substringBefore('?')
            .substringAfterLast('@').substringBeforeLast(':').trim('[', ']')
        return h.takeIf { it.isNotEmpty() && !IPV4.matches(it) && !it.contains(':') }
    }
}
