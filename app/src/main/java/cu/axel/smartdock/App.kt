package cu.axel.smartdock

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import com.google.android.material.color.DynamicColors
import cu.axel.smartdock.activities.DebugActivity
import cu.axel.smartdock.utils.KeepAlive
import androidx.preference.PreferenceManager
import kotlin.system.exitProcess
import android.os.Process

class App : Application() {
    private lateinit var uncaughtExceptionHandler: Thread.UncaughtExceptionHandler
    override fun onCreate() {
        DynamicColors.applyToActivitiesIfAvailable(this)
        uncaughtExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()!!
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            val report = StringBuilder("Exception: $exception\n")
            for (element in exception.stackTrace) report.append(element.toString()).append("\n")
            val cause = exception.cause
            if (cause != null) {
                report.append("Cause: ").append(cause).append("\n")
                for (element in cause.stackTrace) report.append(element.toString()).append("\n")
            }
            val message = exception.message
            if (message != null) report.append("Message: ").append(message)
            val intent = Intent(applicationContext, DebugActivity::class.java)
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
            intent.putExtra("report", report.toString())
            //startActivity(intent);
            val pendingIntent = PendingIntent.getActivity(applicationContext, 11111, intent, PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE)
            val am = getSystemService(ALARM_SERVICE) as AlarmManager
            am[AlarmManager.ELAPSED_REALTIME_WAKEUP, 1000] = pendingIntent
            Process.killProcess(Process.myPid())
            exitProcess(2)
            uncaughtExceptionHandler.uncaughtException(thread, exception)
        }
        super.onCreate()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        if (!prefs.getBoolean("vivo_clean_dock_v1", false)) {
            prefs.edit()
                .putString("max_running_apps", "0")
                .putString("max_running_apps_landscape", "0")
                .putBoolean("vivo_clean_dock_v1", true)
                .apply()
        }
        if (!prefs.getBoolean("vivo_running_tasks_v2", false)) {
            // The clean-dock migration intentionally started with zero running-app
            // slots; restore them so multitasking apps are visible on the dock.
            prefs.edit()
                .putString("max_running_apps", "50")
                .putString("max_running_apps_landscape", "50")
                .putBoolean("vivo_running_tasks_v2", true)
                .apply()
        }
        KeepAlive.start(this)
    }
}
