package it.matcive.haframe

import android.content.Context
import android.content.Intent
import android.os.StatFs
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * Piccolo server web sul tablet (porta predefinita 8080):
 *  - pagina per caricare/eliminare foto da qualsiasi browser della rete
 *  - API REST per Home Assistant (stato batteria, schermo on/off, foto successiva)
 */
class WebServer(
    private val ctx: Context,
    port: Int,
    private val charge: ChargeController
) : NanoHTTPD(port) {

    private val repo = PhotoRepository(ctx)

    override fun serve(session: IHTTPSession): Response = try {
        route(session)
    } catch (e: Exception) {
        json(Response.Status.INTERNAL_ERROR, JSONObject().put("error", e.message ?: e.javaClass.simpleName))
    }

    private fun route(s: IHTTPSession): Response {
        val uri = s.uri.trimEnd('/').ifEmpty { "/" }
        val method = s.method

        if (uri == "/" || uri == "/index.html") return asset("index.html", "text/html; charset=utf-8")
        if (!uri.startsWith("/api/")) return notFound()

        // Informazioni pubbliche per la pagina web (nessun dato sensibile).
        if (uri == "/api/info") {
            val p = Prefs(ctx)
            return json(Response.Status.OK, JSONObject()
                .put("photo_pin_required", p.uploadPin.isNotEmpty())
                .put("admin_pin_required", p.webPin.isNotEmpty()))
        }

        val photoEndpoint = uri == "/api/photos" || uri == "/api/upload" || uri == "/api/auth" ||
            uri.startsWith("/api/photos/") || uri.startsWith("/api/thumb/") || uri.startsWith("/api/delete/")
        val access = checkAccess(s, needAdmin = !photoEndpoint)
        if (access != null) return access

        return when {
            uri == "/api/auth" -> {
                val p = Prefs(ctx)
                json(Response.Status.OK, JSONObject()
                    .put("photos", true)
                    .put("admin", p.webPin.isEmpty() || pinMatches(givenPin(s), p.webPin)))
            }
            uri == "/api/status" -> json(Response.Status.OK, status())
            uri == "/api/photos" && method == Method.GET -> json(Response.Status.OK, photos())
            uri == "/api/upload" && method == Method.POST -> upload(s)
            uri.startsWith("/api/photos/") && method == Method.DELETE -> delete(name(uri, "/api/photos/"))
            uri.startsWith("/api/delete/") && method == Method.POST -> delete(name(uri, "/api/delete/"))
            uri.startsWith("/api/photos/") -> original(name(uri, "/api/photos/"))
            uri.startsWith("/api/thumb/") -> thumb(name(uri, "/api/thumb/"))
            uri == "/api/screen/on" && method == Method.POST -> {
                FrameState.wakeNow(manualMinutes = if (Schedule.screenShouldBeOn(Prefs(ctx))) 0 else 30)
                ScreenController.wake(ctx)
                ok()
            }
            uri == "/api/screen/off" && method == Method.POST -> {
                FrameState.sleepNow()
                ScreenController.turnOff(ctx)
                ok()
            }
            uri == "/api/slideshow/next" && method == Method.POST -> { FrameState.post(FrameState.Command.NEXT); ok() }
            uri == "/api/slideshow/prev" && method == Method.POST -> { FrameState.post(FrameState.Command.PREV); ok() }
            uri == "/api/brightness" && method == Method.POST -> brightness(s)
            uri == "/api/settings/open" && method == Method.POST -> {
                // Apre le impostazioni sul tablet (richiede il PIN amministrazione, non quello del menu).
                FrameState.wakeNow(manualMinutes = if (Schedule.screenShouldBeOn(Prefs(ctx))) 0 else 5)
                ScreenController.wake(ctx)
                ctx.startActivity(Intent(ctx, SettingsActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                ok()
            }
            uri == "/api/schedule" && method == Method.GET -> json(Response.Status.OK, scheduleJson())
            uri == "/api/schedule" && method == Method.POST -> setSchedule(s)
            uri == "/api/logs" -> newFixedLengthResponse(
                Response.Status.OK, "text/plain; charset=utf-8", Diagnostics.report(ctx)
            ).apply { addHeader("Content-Disposition", "attachment; filename=haframe-log.txt") }
            uri == "/api/update" && Updater.enabled -> json(Response.Status.OK, updateStatus())
            uri == "/api/update/check" && method == Method.POST && Updater.enabled -> { Updater.checkNow(ctx); ok() }
            uri == "/api/update/install" && method == Method.POST && Updater.enabled -> {
                if (Updater.release == null) error(Response.Status.CONFLICT, "no_update")
                else { Updater.downloadAndInstall(ctx); ok() }
            }
            uri == "/api/charge/on" && method == Method.POST -> { charge.apply(Prefs(ctx), true); ok() }
            uri == "/api/charge/off" && method == Method.POST -> { charge.apply(Prefs(ctx), false); ok() }
            else -> notFound()
        }
    }

    /** Programmi settimanali nel formato "1=07:00-09:00,17:00-23:30;6=08:00-00:00" (1 = lunedì). */
    private fun scheduleJson(): JSONObject {
        val p = Prefs(ctx)
        return JSONObject()
            .put("photos_enabled", p.slideshowScheduleEnabled).put("photos", p.photoSchedule.serialize())
            .put("screen_enabled", p.screenScheduleEnabled).put("screen", p.screenSchedule.serialize())
    }

    /** POST /api/schedule?screen=...&screen_enabled=true&photos=...&photos_enabled=false (tutti facoltativi). */
    private fun setSchedule(s: IHTTPSession): Response {
        val p = Prefs(ctx)
        fun param(name: String) = s.parameters[name]?.firstOrNull()
        val edit = p.sp.edit()
        param("photos")?.let { edit.putString("photo_windows", WeeklySchedule.parse(it).serialize()) }
        param("screen")?.let { edit.putString("screen_windows", WeeklySchedule.parse(it).serialize()) }
        param("photos_enabled")?.let { edit.putBoolean("slideshow_schedule", it.toBoolean()) }
        param("screen_enabled")?.let { edit.putBoolean("screen_schedule", it.toBoolean()) }
        edit.apply()
        return json(Response.Status.OK, scheduleJson())
    }

    private fun updateStatus(): JSONObject = JSONObject()
        .put("installed_version", BuildConfig.VERSION_NAME)
        .put("installed_code", BuildConfig.VERSION_CODE)
        .put("state", Updater.state.name.lowercase())
        .put("available_version", Updater.release?.versionName ?: JSONObject.NULL)
        .put("progress", Updater.progress)
        .put("error", Updater.lastError)
        .put("install_method", Updater.installMethod(ctx))
        .put("last_check", Updater.lastCheck)

    /** POST /api/brightness?value=0..100 impone la luminosità; value=auto torna alla regolazione automatica. */
    private fun brightness(s: IHTTPSession): Response {
        val v = s.parameters["value"]?.firstOrNull()?.trim()
            ?: return error(Response.Status.BAD_REQUEST, "missing_value")
        if (v == "auto") BrightnessController.setOverride(null)
        else BrightnessController.setOverride((v.toFloatOrNull() ?: return error(Response.Status.BAD_REQUEST, "invalid_value")) / 100f)
        return ok()
    }

    // ------------------------------------------------------------ autorizzazione

    private class Attempts(var failures: Int = 0, var lockedUntil: Long = 0)
    private val attempts = HashMap<String, Attempts>()

    private fun givenPin(s: IHTTPSession): String? = s.headers["x-pin"] ?: s.parameters["pin"]?.firstOrNull()

    private fun pinMatches(given: String?, expected: String): Boolean =
        given != null && MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())

    /**
     * Foto: serve il PIN foto (o quello di amministrazione). Controlli/stato: serve il PIN di amministrazione.
     * Dopo [MAX_FAILURES] PIN sbagliati lo stesso indirizzo IP viene bloccato per [LOCK_MS].
     * @return null se l'accesso è consentito, altrimenti la risposta di errore.
     */
    private fun checkAccess(s: IHTTPSession, needAdmin: Boolean): Response? {
        val p = Prefs(ctx)
        val adminPin = p.webPin
        val photoPin = p.uploadPin
        val given = givenPin(s)
        val ok = if (needAdmin) {
            adminPin.isEmpty() || pinMatches(given, adminPin)
        } else {
            photoPin.isEmpty() || pinMatches(given, photoPin) || (adminPin.isNotEmpty() && pinMatches(given, adminPin))
        }
        val ip = s.headers["remote-addr"] ?: "?"
        val now = System.currentTimeMillis()
        synchronized(attempts) {
            val a = attempts.getOrPut(ip) { Attempts() }
            if (a.lockedUntil > now) {
                return error(Response.Status.TOO_MANY_REQUESTS, "too_many_attempts")
                    .apply { addHeader("Retry-After", ((a.lockedUntil - now) / 1000 + 1).toString()) }
            }
            if (ok) {
                if (given != null) attempts.remove(ip)
                return null
            }
            if (given != null) {
                a.failures++
                if (a.failures >= MAX_FAILURES) { a.failures = 0; a.lockedUntil = now + LOCK_MS }
                return error(Response.Status.UNAUTHORIZED, "wrong_pin")
            }
        }
        return error(Response.Status.UNAUTHORIZED, "pin_required")
    }

    private fun name(uri: String, prefix: String) = URLDecoder.decode(uri.removePrefix(prefix), "UTF-8")

    private fun status(): JSONObject {
        val p = Prefs(ctx)
        val st = charge.status
        val stat = StatFs(repo.dir.absolutePath)
        return JSONObject()
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("update_available", Updater.release?.versionName ?: JSONObject.NULL)
            .put("battery_level", st.level)
            .put("plugged", st.plugged)
            .put("charging", st.charging)
            .put("battery_temperature", st.temperatureC.toDouble())
            .put("charge_mode", p.chargeMode)
            .put("charge_min", p.chargeMin)
            .put("charge_max", p.chargeMax)
            .put("charge_desired", st.desiredCharging ?: JSONObject.NULL)
            .put("charge_last_action", st.lastAction)
            .put("charge_last_error", st.lastError)
            .put("screen_on", ScreenController.isScreenOn(ctx))
            .put("brightness_mode", p.brightnessMode)
            .put("brightness", BrightnessController.target()?.let { Math.round(it * 100) } ?: JSONObject.NULL)
            .put("brightness_override", BrightnessController.override != null)
            .put("ambient_lux", BrightnessController.lastLux?.toDouble() ?: JSONObject.NULL)
            .put("ambient_source", BrightnessController.lastSource)
            .put("device_admin", ScreenController.isAdminActive(ctx))
            .put("mode", FrameState.mode.name.lowercase())
            .put("current_photo", FrameState.currentPhoto ?: JSONObject.NULL)
            .put("photo_count", repo.count())
            .put("immich_count", Immich.list(ctx).size)
            .put("photos_bytes", repo.totalBytes())
            .put("free_bytes", stat.availableBytes)
    }

    private fun photos(): JSONObject {
        val arr = JSONArray()
        repo.list().forEach {
            arr.put(JSONObject().put("name", it.name).put("size", it.length()).put("modified", it.lastModified()))
        }
        return JSONObject().put("photos", arr)
    }

    private fun upload(s: IHTTPSession): Response {
        val files = HashMap<String, String>()
        s.parseBody(files)
        val tmpPath = files["photo"] ?: return error(Response.Status.BAD_REQUEST, "missing_photo")
        val originalName = s.parameters["photo"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "photo.jpg"
        val saved = try {
            FileInputStream(File(tmpPath)).use { repo.save(originalName, it) }
        } catch (e: IllegalArgumentException) {
            return error(Response.Status.BAD_REQUEST, "invalid_image")
        }
        FrameState.post(FrameState.Command.PHOTOS_CHANGED)
        return json(Response.Status.OK, JSONObject().put("ok", true).put("name", saved.name))
    }

    private fun delete(name: String): Response {
        if (!repo.delete(name)) return notFound()
        FrameState.post(FrameState.Command.PHOTOS_CHANGED)
        return ok()
    }

    private fun original(name: String): Response {
        val f = repo.resolve(name) ?: return notFound()
        val mime = when (f.extension.lowercase()) {
            "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; "bmp" -> "image/bmp"
            else -> "image/jpeg"
        }
        return newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(f), f.length())
    }

    private fun thumb(name: String): Response {
        val f = repo.resolve(name) ?: return notFound()
        val bytes = repo.thumbnailJpeg(f) ?: return notFound()
        return newFixedLengthResponse(Response.Status.OK, "image/jpeg", bytes.inputStream(), bytes.size.toLong())
            .apply { addHeader("Cache-Control", "max-age=86400") }
    }

    private fun asset(name: String, mime: String): Response {
        val bytes = ctx.assets.open(name).use { it.readBytes() }
        return newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong())
    }

    private fun ok() = json(Response.Status.OK, JSONObject().put("ok", true))
    private fun notFound() = error(Response.Status.NOT_FOUND, "not_found")

    /** Errori con codice stabile: la pagina web li traduce nella lingua del browser. */
    private fun error(status: Response.Status, code: String) = json(status, JSONObject().put("error", code))

    private fun json(status: Response.Status, body: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString())

    companion object {
        private const val MAX_FAILURES = 5
        private const val LOCK_MS = 5 * 60_000L
    }
}
