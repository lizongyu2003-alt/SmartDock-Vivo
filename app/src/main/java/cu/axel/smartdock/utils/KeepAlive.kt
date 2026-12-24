package cu.axel.smartdock.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/**
 * Keeps Smart Dock's accessibility service enabled without Shizuku.
 *
 * Recovery points:
 *  - every time the app process starts (App.onCreate)
 *  - BOOT_COMPLETED / MY_PACKAGE_REPLACED
 *  - a one-shot alarm re-armed after every tick (survives process death;
 *    cancelled by force-stop until the app is launched again)
 */
object KeepAlive {
    private const val REQUEST_CODE = 0x5D0C
    private const val CHECK_INTERVAL_MS = 60_000L

    fun tickAction(context: Context): String =
        "${context.packageName}.action.KEEP_ALIVE_TICK"

    fun start(context: Context) {
        val app = context.applicationContext
        DeviceUtils.restoreAccessibilityServiceIfNeeded(app)
        DeviceUtils.restoreNotificationListenerIfNeeded(app)
        scheduleNext(app)
    }

    fun scheduleNext(context: Context) {
        if (!DeviceUtils.isKeepAliveEnabled(context)) return
        val app = context.applicationContext
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(app, KeepAliveReceiver::class.java).setAction(tickAction(app))
        val pendingIntent = PendingIntent.getBroadcast(
            app,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = SystemClock.elapsedRealtime() + CHECK_INTERVAL_MS
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                pendingIntent
            )
        } catch (_: Exception) {
            alarmManager.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                pendingIntent
            )
        }
    }
}

class KeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        DeviceUtils.restoreAccessibilityServiceIfNeeded(app)
        DeviceUtils.restoreNotificationListenerIfNeeded(app)
        KeepAlive.scheduleNext(app)
    }
}
