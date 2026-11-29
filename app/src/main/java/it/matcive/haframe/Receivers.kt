package it.matcive.haframe

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/** Necessario per poter spegnere lo schermo con lockNow(). */
class AdminReceiver : DeviceAdminReceiver()

/** Avvia servizio e cornice all'accensione del tablet. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        FrameService.start(context)
        // All'avvio e dopo un aggiornamento dell'app riapro la cornice.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            try {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                Log.w("BootReceiver", "Impossibile aprire la cornice", e)
            }
        }
    }
}

/** Riceve gli allarmi di accensione/spegnimento programmati. */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AlarmScheduler.ACTION_WAKE -> {
                FrameState.wakeNow()
                ScreenController.wake(context)
            }
            AlarmScheduler.ACTION_SLEEP -> {
                FrameState.forceSleep = false     // è l'orario a decidere, non un comando
                FrameState.manualWakeUntil = 0
                FrameState.post(FrameState.Command.REEVALUATE)
                ScreenController.turnOff(context)
            }
        }
        AlarmScheduler.scheduleAll(context)
    }
}

object AlarmScheduler {
    const val ACTION_WAKE = "it.matcive.haframe.WAKE"
    const val ACTION_SLEEP = "it.matcive.haframe.SLEEP"

    private fun pending(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, ScheduleReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun scheduleAll(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val wake = pending(ctx, ACTION_WAKE, 1)
        val sleep = pending(ctx, ACTION_SLEEP, 2)
        am.cancel(wake); am.cancel(sleep)

        val p = Prefs(ctx)
        val schedule = p.screenSchedule
        if (!p.screenScheduleEnabled || schedule.isEmpty) return
        val now = System.currentTimeMillis()
        schedule.nextEdge(now, turningOn = true)?.let { set(am, it, wake) }
        schedule.nextEdge(now, turningOn = false)?.let { set(am, it, sleep) }
    }

    private fun set(am: AlarmManager, at: Long, pi: PendingIntent) {
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactAllowed) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}
