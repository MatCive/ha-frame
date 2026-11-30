package it.matcive.haframe

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Integrazione con Immich (https://immich.app): scarica le anteprime delle foto scelte
 * (album, "Ricordi" del giorno, preferite) nella cartella immich/ e le tiene sincronizzate.
 * Le foto restano in locale: la cornice funziona anche se il server non è raggiungibile.
 */
object Immich {

    private const val TAG = "Immich"
    private val ID = Regex("^[0-9a-fA-F-]{8,64}$")
    private val worker = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    data class Album(val id: String, val name: String, val count: Int)

    class ApiException(val code: Int, msg: String) : IOException(msg)

    // ------------------------------------------------------------------ stato (per le impostazioni)

    enum class State { IDLE, SYNCING, OK, ERROR }

    @Volatile var state = State.IDLE; private set
    @Volatile var lastError = ""; private set
    @Volatile var lastSync = 0L; private set
    @Volatile var progress = ""; private set
    @Volatile private var running = false
    @Volatile private var pending = false

    // ------------------------------------------------------------------ file locali

    fun dir(ctx: Context): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "immich").apply { mkdirs() }

    /** Foto di Immich già scaricate (vuoto se l'integrazione è disattivata). */
    fun list(ctx: Context): List<File> {
        if (!Prefs(ctx).immichEnabled) return emptyList()
        return dir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".jpg") }?.toList() ?: emptyList()
    }

    // ------------------------------------------------------------------ indirizzo

    /**
     * "192.168.1.10" → "http://192.168.1.10:2283"; toglie "/" e "/api" finali.
     * Con http(s):// esplicito la porta non viene aggiunta (es. dietro un proxy).
     */
    fun normalizeUrl(input: String): String? {
        var s = input.trim().trimEnd('/')
        if (s.endsWith("/api", ignoreCase = true)) s = s.dropLast(4).trimEnd('/')
        if (s.isEmpty() || s.contains(' ')) return null
        if (Regex("^https?:(?!//)", RegexOption.IGNORE_CASE).containsMatchIn(s)) return null
        if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) {
            val hostPart = s.substringBefore('/')
            if (hostPart.isEmpty()) return null
            if (!hostPart.contains(':')) s = "$hostPart:2283" + s.substring(hostPart.length)
            s = "http://$s"
        }
        return try {
            if (URL(s).host.isNullOrEmpty()) null else s
        } catch (e: Exception) { null }
    }

    // ------------------------------------------------------------------ API

    private class Api(val ctx: Context, val base: String, val key: String) {

        fun get(path: String): String = request("GET", path, null)
        fun post(path: String, body: JSONObject): String = request("POST", path, body.toString())

        private fun request(method: String, path: String, body: String?): String {
            val conn = Tls.open(ctx, "$base/api$path", 20_000)
            try {
                conn.requestMethod = method
                conn.setRequestProperty("x-api-key", key)
                conn.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                    val msg = runCatching { JSONObject(err ?: "").optString("message") }.getOrNull()
                    throw ApiException(code, "HTTP $code" + (msg?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""))
                }
                return conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }

        /** Scarica l'anteprima (circa 1440 px, già ruotata) in un file temporaneo e poi la rinomina. */
        fun download(id: String, target: File): Boolean {
            val conn: HttpURLConnection = Tls.open(ctx, "$base/api/assets/$id/thumbnail?size=preview", 30_000)
            try {
                conn.setRequestProperty("x-api-key", key)
                if (conn.responseCode !in 200..299) return false
                val tmp = File(target.parentFile, ".dl_$id")
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tmp.absolutePath, o)
                if (o.outWidth <= 0) { tmp.delete(); return false }
                return tmp.renameTo(target)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun api(ctx: Context): Api {
        val p = Prefs(ctx)
        val base = normalizeUrl(p.immichUrl) ?: throw IOException("url")
        if (p.immichKey.isBlank()) throw IOException("key")
        return Api(ctx.applicationContext, base, p.immichKey)
    }

    /** Verifica indirizzo e chiave: restituisce il nome dell'utente Immich. */
    fun testConnection(ctx: Context): String {
        val me = JSONObject(api(ctx).get("/users/me"))
        return me.optString("name").ifBlank { me.optString("email") }
    }

    /** Album propri e condivisi con l'utente. */
    fun albums(ctx: Context): List<Album> {
        val a = api(ctx)
        val out = LinkedHashMap<String, Album>()
        // Senza filtri restituisce sia gli album propri sia quelli condivisi con l'utente.
        run {
            val arr = JSONArray(a.get("/albums"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                if (id.isNotEmpty()) out[id] = Album(id, o.optString("albumName"), o.optInt("assetCount"))
            }
        }
        return out.values.sortedBy { it.name.lowercase() }
    }

    private fun imageIds(arr: JSONArray?, into: MutableCollection<String>) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = o.optString("type", "IMAGE")
            if (type != "IMAGE" || o.optBoolean("isTrashed")) continue
            val id = o.optString("id")
            if (ID.matches(id)) into.add(id)
        }
    }

    /** Ricerca paginata (POST /search/metadata) di sole immagini. */
    private fun search(a: Api, filter: JSONObject, limit: Int): List<String> {
        val ids = LinkedHashSet<String>()
        var page: Int? = 1
        var cursor: String? = null
        var requests = 0
        while (ids.size < limit && requests++ < 50) {
            val body = JSONObject(filter.toString()).put("type", "IMAGE").put("size", 1000)
            if (cursor != null) body.put("cursor", cursor) else body.put("page", page)
            val assets = JSONObject(a.post("/search/metadata", body)).optJSONObject("assets") ?: break
            imageIds(assets.optJSONArray("items"), ids)
            // Server meno recenti: "nextPage" (numero o stringa); più recenti: "nextCursor".
            val next = assets.opt("nextPage")
            page = when (next) {
                is Number -> next.toInt()
                is String -> next.toIntOrNull()
                else -> null
            }
            cursor = if (page == null) assets.optString("nextCursor").takeIf { assets.has("nextCursor") && !assets.isNull("nextCursor") && it.isNotEmpty() } else null
            if (page == null && cursor == null) break
        }
        return ids.toList()
    }

    private fun albumAssets(a: Api, albumId: String, limit: Int): List<String> = try {
        search(a, JSONObject().put("albumIds", JSONArray().put(albumId)), limit)
    } catch (e: ApiException) {
        // Server meno recenti: il filtro per album nella ricerca non esiste, uso l'elenco dell'album.
        if (e.code != 400) throw e
        mutableListOf<String>().also { imageIds(JSONObject(a.get("/albums/$albumId")).optJSONArray("assets"), it) }
    }

    /** "Ricordi": le foto scattate in questo giorno negli anni passati. */
    private fun memories(a: Api): List<String> {
        val ids = LinkedHashSet<String>()
        val now = Date()
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val today = SimpleDateFormat("MM-dd", Locale.ROOT).format(now)
        try {
            val arr = JSONArray(a.get("/memories?for=" + URLEncoder.encode(iso.format(now), "UTF-8")))
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                if (m.optString("type", "on_this_day") != "on_this_day") continue
                if (m.optBoolean("isTrashed")) continue
                if (isCurrent(m.optString("showAt"), m.optString("hideAt"), m.optString("memoryAt"), now, today))
                    imageIds(m.optJSONArray("assets"), ids)
            }
        } catch (e: ApiException) {
            if (e.code != 404) throw e
            // Server meno recenti (prima dell'API /memories).
            val c = Calendar.getInstance()
            val arr = JSONArray(a.get("/assets/memory-lane?day=${c.get(Calendar.DAY_OF_MONTH)}&month=${c.get(Calendar.MONTH) + 1}"))
            for (i in 0 until arr.length()) imageIds(arr.getJSONObject(i).optJSONArray("assets"), ids)
        }
        return ids.toList()
    }

    /** Un ricordo vale per oggi se lo dice il periodo di visualizzazione oppure se la data coincide. */
    internal fun isCurrent(showAt: String?, hideAt: String?, memoryAt: String?, now: Date, todayMmDd: String): Boolean {
        val show = parseIso(showAt)
        val hide = parseIso(hideAt)
        if (show != null && hide != null) return !now.before(show) && now.before(hide)
        val at = memoryAt.orEmpty()
        return at.length >= 10 && at.substring(5, 10) == todayMmDd
    }

    internal fun parseIso(s: String?): Date? {
        if (s.isNullOrBlank() || s.length < 19) return null
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(s.substring(0, 19))
        } catch (e: Exception) { null }
    }

    /**
     * Sceglie quali foto tenere: tutti i ricordi di oggi, poi (fino al limite) quelle già scaricate
     * e infine altre a caso, così a ogni sincronizzazione non si riscarica tutto.
     */
    internal fun choose(memories: List<String>, others: List<String>, cached: Set<String>, max: Int): LinkedHashSet<String> {
        val out = LinkedHashSet<String>(memories)
        val rest = others.filter { it !in out }.distinct()
        val (kept, fresh) = rest.partition { it in cached }
        for (id in kept + fresh.shuffled()) {
            if (out.size >= max.coerceAtLeast(memories.size)) break
            out.add(id)
        }
        return out
    }

    // ------------------------------------------------------------------ sincronizzazione

    /** Avvia una sincronizzazione in background (se ne è già in corso una, ne segue un'altra). */
    fun syncAsync(ctx: Context) {
        val app = ctx.applicationContext
        synchronized(this) {
            if (running) { pending = true; return }
            running = true
        }
        worker.execute {
            try {
                do {
                    pending = false
                    sync(app)
                } while (pending)
            } finally {
                running = false
            }
        }
    }

    private fun sync(ctx: Context) {
        val p = Prefs(ctx)
        val dir = dir(ctx)
        if (!p.immichEnabled) {
            val had = dir.listFiles()?.isNotEmpty() == true
            dir.listFiles()?.forEach { it.delete() }
            state = State.IDLE; lastError = ""; progress = ""
            if (had) FrameState.post(FrameState.Command.PHOTOS_CHANGED)
            return
        }
        state = State.SYNCING; progress = ""
        try {
            val a = api(ctx)
            val max = p.immichMax
            val mem = if (p.immichMemories) memories(a) else emptyList()
            val others = mutableListOf<String>()
            for (album in p.immichAlbums) others += albumAssets(a, album, 5000)
            if (p.immichFavorites) others += search(a, JSONObject().put("isFavorite", true), 5000)

            val cached = dir.listFiles { f -> f.name.endsWith(".jpg") }?.map { it.name.removeSuffix(".jpg") }?.toSet() ?: emptySet()
            val wanted = choose(mem, others, cached, max)

            var changed = false
            dir.listFiles()?.forEach { f ->
                val id = f.name.removeSuffix(".jpg")
                if (f.name.startsWith(".") || !f.name.endsWith(".jpg") || id !in wanted) { f.delete(); changed = true }
            }
            val missing = wanted.filter { it !in cached }
            var done = 0
            var failed = 0
            for (id in missing) {
                if (!Prefs(ctx).immichEnabled) break
                progress = "${done + 1}/${missing.size}"
                val ok = runCatching { a.download(id, File(dir, "$id.jpg")) }.getOrDefault(false)
                if (ok) { done++; changed = true } else failed++
                // le prime foto compaiono subito, senza aspettare tutto lo scaricamento
                if (ok && (done == 1 || done % 20 == 0)) FrameState.post(FrameState.Command.PHOTOS_CHANGED)
            }
            if (changed) FrameState.post(FrameState.Command.PHOTOS_CHANGED)
            lastSync = System.currentTimeMillis()
            lastError = if (failed > 0) "download:$failed" else ""
            state = State.OK
            p.sp.edit().putLong("immich_last_sync", lastSync).apply()
            Log.i(TAG, "Sincronizzate ${wanted.size} foto (ricordi ${mem.size}, nuove $done, errori $failed)")
        } catch (e: Exception) {
            Log.w(TAG, "Sincronizzazione non riuscita", e)
            lastError = when {
                e is ApiException && (e.code == 401 || e.code == 403) -> "auth"
                e.message == "url" || e.message == "key" -> e.message!!
                else -> e.message ?: e.javaClass.simpleName
            }
            state = State.ERROR
        } finally {
            progress = ""
        }
    }

    /** Esegue [block] in background e consegna il risultato sul thread principale. */
    fun <T> background(block: () -> T, done: (Result<T>) -> Unit) {
        Thread {
            val r = runCatching(block)
            main.post { done(r) }
        }.start()
    }
}
