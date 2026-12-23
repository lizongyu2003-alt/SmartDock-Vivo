package cu.axel.smartdock.utils

import android.content.Context
import android.content.SharedPreferences

object LauncherWidgets {
    const val HOST_ID = 0x5D0C01
    private const val PREF_KEY = "desktop_widget_ids"

    fun loadIds(context: Context): List<Int> {
        val prefs = context.getSharedPreferences("launcher_widgets", Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_KEY, "") ?: ""
        return raw.split(',').mapNotNull { it.trim().toIntOrNull() }
    }

    fun saveIds(context: Context, ids: List<Int>) {
        val prefs = context.getSharedPreferences("launcher_widgets", Context.MODE_PRIVATE)
        prefs.edit().putString(PREF_KEY, ids.joinToString(",")).apply()
    }
}
