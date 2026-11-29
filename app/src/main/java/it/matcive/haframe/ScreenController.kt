package it.matcive.haframe

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log

/**
 * Accensione/spegnimento dello schermo senza root.
 *  - Spegnimento: DevicePolicyManager.lockNow() (richiede di attivare l'app come "amministratore dispositivo").
 *  - Accensione: wake lock con ACQUIRE_CAUSES_WAKEUP + activity con showWhenLocked/turnScreenOn.
 * Per un risultato pulito impostare il blocco schermo del tablet su "Nessuno".
 */
object ScreenController {

    private const val TAG = "ScreenController"

    fun adminComponent(ctx: Context) = ComponentName(ctx, AdminReceiver::class.java)

    fun isAdminActive(ctx: Context): Boolean {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(adminComponent(ctx))
    }

    fun isScreenOn(ctx: Context): Boolean =
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive

    /** Spegne lo schermo. Ritorna false se l'app non è amministratore dispositivo. */
    fun turnOff(ctx: Context): Boolean {
        if (!isAdminActive(ctx)) return false
        return try {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            dpm.lockNow()
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "lockNow fallito", e); false
        }
    }

    /** Accende lo schermo e porta in primo piano la cornice. */
    @Suppress("DEPRECATION")
    fun wake(ctx: Context) {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "HAFrame:wake"
        )
        wl.acquire(10_000)
        val i = Intent(ctx, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        )
        try { ctx.startActivity(i) } catch (e: Exception) { Log.w(TAG, "startActivity fallito", e) }
    }
}
