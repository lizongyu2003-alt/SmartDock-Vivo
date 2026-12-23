package cu.axel.smartdock.utils

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.util.DisplayMetrics
import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Launches activities through OriginOS' native floating-window path
 * (windowing mode 106 + ActivityOptions.setVivoFreeformStartInfo).
 *
 * This is the same startup contract used by vivo's own multi-window entry points:
 * the system creates a real mode=vivofreeform task and supplies its native
 * title bar (drag / maximize / minimize / close).
 */
object VivoFreeformUtils {
    private const val TAG = "SmartDockVivo"
    const val MODE_VIVO_FREEFORM = "vivo_freeform"
    const val WINDOWING_MODE_VIVO_FREEFORM = 106

    fun isVivo(): Boolean {
        val manufacturer = android.os.Build.MANUFACTURER.lowercase()
        val brand = android.os.Build.BRAND.lowercase()
        return manufacturer.contains("vivo") || manufacturer.contains("iqoo") ||
                brand.contains("vivo") || brand.contains("iqoo")
    }

    fun isNativeMode(mode: String?): Boolean {
        return mode == MODE_VIVO_FREEFORM && isVivo()
    }

    fun addLaunchExtras(intent: Intent) {
        intent.putExtra("android.intent.extra.WINDOWING_MODE", WINDOWING_MODE_VIVO_FREEFORM)
        intent.putExtra("android.intent.extra.LAUNCH_WINDOWING_MODE", WINDOWING_MODE_VIVO_FREEFORM)
        intent.putExtra("vivo_small_window", true)
        intent.putExtra("is_vivo_freeform", true)
    }

    /**
     * Mirrors Smart-Edge's SplitScreenHelper.applyVivoFreeformStartInfo().
     * @param displayRect requested visible bounds, or null for vivo's default.
     */
    fun makeActivityOptions(
        context: Context,
        displayRect: Rect? = null
    ): ActivityOptions {
        val options = ActivityOptions.makeBasic()
        val dm: DisplayMetrics = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        applyVivoFreeformStartInfo(options, w, h, displayRect)
        HiddenApiBypass.invoke(
            ActivityOptions::class.java,
            options,
            "setLaunchWindowingMode",
            WINDOWING_MODE_VIVO_FREEFORM
        )
        return options
    }

    private fun applyVivoFreeformStartInfo(
        options: ActivityOptions,
        w: Int,
        h: Int,
        requested: Rect?
    ) {
        val display = requested?.takeIf { !it.isEmpty && it.width() < w } ?: run {
            val dw = (w * 0.75f).toInt()
            val dh = (h * 0.75f).toInt()
            val left = (w - dw) / 2
            val top = (h - dh) / 2
            Rect(left, top, left + dw, top + dh)
        }
        val scale = (display.width().toFloat() / w).coerceIn(0.3f, 1f)
        val logical = Rect(
            0,
            0,
            (display.width() / scale + 0.5f).toInt(),
            (display.height() / scale + 0.5f).toInt()
        )

        val info = android.os.Bundle().apply {
            putParcelable("vivofreeform_display_bounds", Rect(display))
            putString("entrance_way", "thirdCalling")
            putInt("screen_orientation", 0)
            putFloat("pending_scale", scale)
            putInt("pending_type", 0)
            putInt("pending_task_id", -1)
            putInt("special_freeform_mode", 0)
            putInt("pending_window_level", 0)
            putInt("pending_adjust_range", -1)
            putBoolean("pending_mini_state", false)
            putBoolean("pendingLandscapeFreeForm", false)
        }
        options.launchBounds = logical
        options.launchDisplayId = 0
        HiddenApiBypass.invoke(
            ActivityOptions::class.java,
            options,
            "setVivoFreeformStartInfo",
            info
        )
        Log.d(TAG, "vivo freeform bounds display=$display logical=$logical scale=$scale")
    }
}
