package cu.axel.smartdock.activities

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.content.pm.ShortcutInfo
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import cu.axel.smartdock.R
import cu.axel.smartdock.adapters.AppActionsAdapter
import cu.axel.smartdock.adapters.AppAdapter
import cu.axel.smartdock.adapters.AppAdapter.OnAppClickListener
import cu.axel.smartdock.adapters.AppShortcutAdapter
import cu.axel.smartdock.models.Action
import cu.axel.smartdock.models.App
import cu.axel.smartdock.services.ACTION_LAUNCH_APP
import cu.axel.smartdock.services.DESKTOP_APP_PINNED
import cu.axel.smartdock.services.DOCK_SERVICE_ACTION
import cu.axel.smartdock.services.DOCK_SERVICE_CONNECTED
import cu.axel.smartdock.utils.AppUtils
import cu.axel.smartdock.utils.ColorUtils
import cu.axel.smartdock.utils.DeepShortcutManager
import cu.axel.smartdock.utils.DeviceUtils
import cu.axel.smartdock.utils.IconPackUtils
import cu.axel.smartdock.utils.LauncherWidgets
import cu.axel.smartdock.utils.Utils
import cu.axel.smartdock.utils.VivoFreeformUtils
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.io.IOException

const val LAUNCHER_ACTION = "launcher_action"
const val LAUNCHER_RESUMED = "launcher_resumed"

open class LauncherActivity : AppCompatActivity(), OnAppClickListener,
    OnSharedPreferenceChangeListener {
    private var iconPackUtils: IconPackUtils? = null
    private lateinit var serviceBtn: MaterialButton
    private lateinit var appsContainer: FrameLayout
    private lateinit var notesEt: EditText
    private lateinit var widgetContainer: FrameLayout
    private var appWidgetHost: AppWidgetHost? = null
    private lateinit var sharedPreferences: SharedPreferences
    private var editMode = false
    private var doneButton: View? = null
    private val widgetItems = ArrayList<WidgetItem>()
    private val iconItems = ArrayList<IconItem>()
    private val geometryPrefs by lazy { getSharedPreferences("launcher_geometry", MODE_PRIVATE) }

    private data class WidgetItem(
        val id: Int,
        val wrapper: FrameLayout,
        val hostView: AppWidgetHostView,
        val lp: FrameLayout.LayoutParams,
        val shield: View,
        val remove: TextView,
        val resize: TextView,
        val minWidth: Int,
        val minHeight: Int
    )

    private data class IconItem(
        val app: App,
        val wrapper: FrameLayout,
        val child: View,
        val lp: FrameLayout.LayoutParams,
        val shield: View,
        val remove: TextView,
        val resize: TextView,
        val baseWidth: Int,
        val baseHeight: Int,
        var scale: Float
    )

    private var x = 0f
    private var y = 0f
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_launcher)
        val backgroundLayout = findViewById<LinearLayout>(R.id.ll_background)
        serviceBtn = findViewById(R.id.service_btn)
        appsContainer = findViewById(R.id.desktop_apps_container)
        notesEt = findViewById(R.id.notes_et)
        widgetContainer = findViewById(R.id.desktop_widgets_container)
        appWidgetHost = AppWidgetHost(this, LauncherWidgets.HOST_ID).also { it.startListening() }
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)
        val done = EditDoneButton(this, getString(R.string.done)).apply {
            visibility = View.GONE
            setOnClickListener { exitEditMode() }
        }
        doneButton = done
        addContentView(
            done,
            FrameLayout.LayoutParams(
                Utils.dpToPx(this, 112),
                Utils.dpToPx(this, 48),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = Utils.dpToPx(this@LauncherActivity, 24) }
        )
        serviceBtn
            .setOnClickListener { startActivity(Intent(this, MainActivity::class.java)) }
        backgroundLayout.setOnLongClickListener {
            val view = LayoutInflater.from(this).inflate(R.layout.task_list, null)
            val layoutParams = Utils.makeWindowParams(-2, -2, this)
            ColorUtils.applyMainColor(this, sharedPreferences, view)
            layoutParams.gravity = Gravity.TOP or Gravity.START
            layoutParams.flags = (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
            layoutParams.x = x.toInt()
            layoutParams.y = y.toInt()
            val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            view.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    windowManager.removeView(view)
                }
                false
            }
            val actionsLv = view.findViewById<ListView>(R.id.tasks_lv)
            val actions = ArrayList<Action>()
            actions.add(Action(R.drawable.ic_add_to_desktop, getString(R.string.add_widget)))
            actions.add(Action(R.drawable.ic_wallpaper, getString(R.string.change_wallpaper)))
            actions.add(Action(R.drawable.ic_fullscreen, getString(R.string.display_settings)))
            actionsLv.adapter = AppActionsAdapter(this, actions)
            actionsLv.setOnItemClickListener { adapterView, _, position, _ ->
                val action = adapterView.getItemAtPosition(position) as Action
                if (action.text == getString(R.string.add_widget)) showWidgetPicker()
                else if (action.text == getString(R.string.change_wallpaper)) startActivityForResult(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SET_WALLPAPER),
                        getString(R.string.change_wallpaper)
                    ), 18
                ) else if (action.text == getString(R.string.display_settings)) startActivity(
                    Intent(
                        Settings.ACTION_DISPLAY_SETTINGS
                    )
                )
                windowManager.removeView(view)
            }
            windowManager.addView(view, layoutParams)
            true
        }
        backgroundLayout.setOnTouchListener { _, event ->
            x = event.x
            y = event.y
            false
        }
        ContextCompat.registerReceiver(
            this, object : BroadcastReceiver() {
                override fun onReceive(p1: Context, intent: Intent) {
                    when (intent.getStringExtra("action")) {
                        DOCK_SERVICE_CONNECTED -> serviceBtn.visibility = View.GONE
                        DESKTOP_APP_PINNED -> loadDesktopApps()
                    }
                }
            }, IntentFilter(DOCK_SERVICE_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        if (sharedPreferences.getString("icon_pack", "")!!.isNotEmpty()) {
            iconPackUtils = IconPackUtils(this)
        }

        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(
            true
        ) {
            override fun handleOnBackPressed() {

            }
        })
    }

    fun loadDesktopApps() {
        appsContainer.post { renderDesktopApps() }
    }

    private fun showWidgetPicker() {
        val host = appWidgetHost ?: return
        val id = host.allocateAppWidgetId()
        val intent = Intent(this, WidgetPickerActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_PICK_WIDGET)
    }

    private fun loadWidgets() {
        widgetContainer.post { renderWidgets() }
    }

    private fun saveWidgetGeometry(item: WidgetItem) {
        geometryPrefs.edit().putString(
            "w_${item.id}",
            "${item.lp.leftMargin},${item.lp.topMargin},${item.lp.width},${item.lp.height}"
        ).apply()
    }

    private fun saveIconGeometry(item: IconItem) {
        geometryPrefs.edit().putString(
            "a_${item.app.packageName}",
            "${item.lp.leftMargin},${item.lp.topMargin},${item.scale}"
        ).apply()
    }

    private fun renderWidgets() {
        val container = widgetContainer
        val host = appWidgetHost ?: return
        val cw = container.width
        val ch = container.height
        if (cw <= 0 || ch <= 0) {
            container.post { renderWidgets() }
            return
        }
        container.removeAllViews()
        widgetItems.clear()
        val manager = AppWidgetManager.getInstance(this)
        val ids = LauncherWidgets.loadIds(this)
        val retained = ArrayList<Int>()
        val density = resources.displayMetrics.density
        val minWLimit = (140 * density).toInt().coerceAtMost(cw)
        val minHLimit = (100 * density).toInt().coerceAtMost(ch)
        var defaultY = Utils.dpToPx(this, 12)
        for (id in ids) {
            val info = manager.getAppWidgetInfo(id) ?: continue
            val hostView = try {
                host.createView(this, id, info).also { it.setAppWidget(id, info) }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to create widget $id: ${e.message}")
                continue
            }
            retained.add(id)
            var width = ((if (info.minWidth > 0) info.minWidth else 250) * density).toInt()
                .coerceIn(minWLimit, cw)
            var height = ((if (info.minHeight > 0) info.minHeight else 160) * density).toInt()
                .coerceIn(minHLimit, ch)
            var px = cw - width - Utils.dpToPx(this, 12)
            var py = defaultY
            geometryPrefs.getString("w_$id", null)?.split(',')?.let { parts ->
                parts.getOrNull(0)?.toIntOrNull()?.let { px = it }
                parts.getOrNull(1)?.toIntOrNull()?.let { py = it }
                parts.getOrNull(2)?.toIntOrNull()?.let { width = it.coerceIn(minWLimit, cw) }
                parts.getOrNull(3)?.toIntOrNull()?.let { height = it.coerceIn(minHLimit, ch) }
            }
            px = px.coerceIn(0, (cw - width).coerceAtLeast(0))
            py = py.coerceIn(0, (ch - height).coerceAtLeast(0))
            defaultY = py + height + Utils.dpToPx(this, 12)

            val wrapper = FrameLayout(this)
            wrapper.addView(
                hostView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            val shield = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                visibility = View.VISIBLE
            }
            wrapper.addView(
                shield,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            val remove = TextView(this).apply {
                text = "✕"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.widget_remove_bg)
                contentDescription = getString(R.string.remove_widget)
                visibility = if (editMode) View.VISIBLE else View.GONE
            }
            wrapper.addView(
                remove,
                FrameLayout.LayoutParams(
                    Utils.dpToPx(this, 28),
                    Utils.dpToPx(this, 28),
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = Utils.dpToPx(this@LauncherActivity, 4)
                    marginEnd = Utils.dpToPx(this@LauncherActivity, 4)
                }
            )
            val resize = TextView(this).apply {
                text = "◢"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.widget_remove_bg)
                contentDescription = getString(R.string.resize_widget)
                visibility = if (editMode) View.VISIBLE else View.GONE
            }
            wrapper.addView(
                resize,
                FrameLayout.LayoutParams(
                    Utils.dpToPx(this, 32),
                    Utils.dpToPx(this, 32),
                    Gravity.BOTTOM or Gravity.END
                ).apply {
                    bottomMargin = Utils.dpToPx(this@LauncherActivity, 4)
                    marginEnd = Utils.dpToPx(this@LauncherActivity, 4)
                }
            )
            val lp = FrameLayout.LayoutParams(width, height).apply {
                leftMargin = px
                topMargin = py
            }
            wrapper.layoutParams = lp
            if (editMode) wrapper.setBackgroundResource(R.drawable.widget_edit_border)
            val item = WidgetItem(id, wrapper, hostView, lp, shield, remove, resize, minWLimit, minHLimit)
            remove.setOnClickListener { removeWidget(id) }
            hostView.setOnLongClickListener { enterEditMode(); true }
            wrapper.setOnLongClickListener { enterEditMode(); true }

            val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
            val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
            var downX = 0f
            var downY = 0f
            var localDownX = 0f
            var localDownY = 0f
            var downTime = 0L
            var startLeft = 0
            var startTop = 0
            var moved = false
            var longPressTriggered = false
            val longPressRunnable = Runnable {
                if (!editMode && !moved) {
                    longPressTriggered = true
                    // Tell the widget the gesture was cancelled before entering edit mode.
                    val cancel = MotionEvent.obtain(
                        downTime,
                        android.os.SystemClock.uptimeMillis(),
                        MotionEvent.ACTION_CANCEL,
                        localDownX,
                        localDownY,
                        0
                    )
                    hostView.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    enterEditMode()
                }
            }
            shield.setOnTouchListener { view, event ->
                val action = event.actionMasked
                if (longPressTriggered) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        longPressTriggered = false
                    }
                    return@setOnTouchListener true
                }
                if (!editMode) {
                    // Pass taps/swipes through to the real widget, but watch for a long press.
                    when (action) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.rawX
                            downY = event.rawY
                            localDownX = event.x
                            localDownY = event.y
                            downTime = event.downTime
                            moved = false
                            val copy = MotionEvent.obtain(event)
                            hostView.dispatchTouchEvent(copy)
                            copy.recycle()
                            view.postDelayed(longPressRunnable, longPressTimeout)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!moved && (Math.abs(event.rawX - downX) > touchSlop ||
                                        Math.abs(event.rawY - downY) > touchSlop)
                            ) {
                                moved = true
                                view.removeCallbacks(longPressRunnable)
                            }
                            val copy = MotionEvent.obtain(event)
                            hostView.dispatchTouchEvent(copy)
                            copy.recycle()
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            view.removeCallbacks(longPressRunnable)
                            val copy = MotionEvent.obtain(event)
                            hostView.dispatchTouchEvent(copy)
                            copy.recycle()
                            true
                        }
                        else -> true
                    }
                } else {
                    when (action) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.rawX
                            downY = event.rawY
                            startLeft = item.lp.leftMargin
                            startTop = item.lp.topMargin
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val nx = (startLeft + (event.rawX - downX).toInt())
                                .coerceIn(0, (cw - item.lp.width).coerceAtLeast(0))
                            val ny = (startTop + (event.rawY - downY).toInt())
                                .coerceIn(0, (ch - item.lp.height).coerceAtLeast(0))
                            item.lp.leftMargin = nx
                            item.lp.topMargin = ny
                            item.wrapper.layoutParams = item.lp
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            saveWidgetGeometry(item)
                            true
                        }
                        else -> true
                    }
                }
            }
            var rDownX = 0f
            var rDownY = 0f
            var startW = 0
            var startH = 0
            resize.setOnTouchListener { _, event ->
                if (!editMode) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        rDownX = event.rawX
                        rDownY = event.rawY
                        startW = item.lp.width
                        startH = item.lp.height
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val maxW = (cw - item.lp.leftMargin).coerceAtLeast(item.minWidth)
                        val maxH = (ch - item.lp.topMargin).coerceAtLeast(item.minHeight)
                        item.lp.width = (startW + (event.rawX - rDownX).toInt())
                            .coerceIn(item.minWidth, maxW)
                        item.lp.height = (startH + (event.rawY - rDownY).toInt())
                            .coerceIn(item.minHeight, maxH)
                        item.wrapper.layoutParams = item.lp
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        saveWidgetGeometry(item)
                        true
                    }
                    else -> true
                }
            }
            container.addView(wrapper, lp)
            widgetItems.add(item)
        }
        if (retained.size != ids.size) LauncherWidgets.saveIds(this, retained)
    }

    private fun renderDesktopApps() {
        val container = appsContainer
        val cw = container.width
        val ch = container.height
        if (cw <= 0 || ch <= 0) {
            container.post { renderDesktopApps() }
            return
        }
        container.removeAllViews()
        iconItems.clear()
        val apps = AppUtils.getPinnedApps(this, AppUtils.DESKTOP_LIST)
        val baseW = Utils.dpToPx(this, 104)
        val baseH = Utils.dpToPx(this, 128)
        val gap = Utils.dpToPx(this, 10)
        val margin = Utils.dpToPx(this, 16)
        val cols = ((cw - margin) / (baseW + gap)).coerceAtLeast(2)
        apps.forEachIndexed { index, app ->
            var scale = 1f
            var width = baseW
            var height = baseH
            var px = margin + (index % cols) * (baseW + gap)
            var py = margin + (index / cols) * (baseH + gap)
            geometryPrefs.getString("a_${app.packageName}", null)?.split(',')?.let { parts ->
                parts.getOrNull(2)?.toFloatOrNull()?.let { scale = it.coerceIn(0.6f, 1.8f) }
                width = (baseW * scale).toInt()
                height = (baseH * scale).toInt()
                parts.getOrNull(0)?.toIntOrNull()?.let { px = it }
                parts.getOrNull(1)?.toIntOrNull()?.let { py = it }
            }
            px = px.coerceIn(0, (cw - width).coerceAtLeast(0))
            py = py.coerceIn(0, (ch - height).coerceAtLeast(0))

            val wrapper = FrameLayout(this)
            val entry = LayoutInflater.from(this).inflate(R.layout.app_entry_large, wrapper, false)
            entry.setPadding(
                Utils.dpToPx(this, 8),
                Utils.dpToPx(this, 8),
                Utils.dpToPx(this, 8),
                Utils.dpToPx(this, 20)
            )
            val iconIv = entry.findViewById<ImageView>(R.id.app_icon_iv)
            val nameTv = entry.findViewById<TextView>(R.id.app_name_tv)
            nameTv.text = app.name
            nameTv.isSingleLine = false
            nameTv.maxLines = 2
            nameTv.setTextSize(14f)
            nameTv.ellipsize = TextUtils.TruncateAt.END
            nameTv.includeFontPadding = false
            nameTv.layoutParams = LinearLayout.LayoutParams(
                baseW - Utils.dpToPx(this, 16),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (iconPackUtils != null)
                iconIv.setImageDrawable(iconPackUtils!!.getAppThemedIcon(app.packageName))
            else
                iconIv.setImageDrawable(app.icon)
            wrapper.addView(entry, FrameLayout.LayoutParams(baseW, baseH))
            fun applyScale() {
                entry.scaleX = scale
                entry.scaleY = scale
                entry.translationX = (width - baseW) / 2f
                entry.translationY = (height - baseH) / 2f
            }
            applyScale()
            entry.setOnClickListener { if (!editMode) launchApp(null, app.packageName) }
            entry.setOnLongClickListener { enterEditMode(); true }

            val shield = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                visibility = if (editMode) View.VISIBLE else View.GONE
            }
            wrapper.addView(
                shield,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            val remove = TextView(this).apply {
                text = "✕"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.widget_remove_bg)
                contentDescription = getString(R.string.remove_widget)
                visibility = if (editMode) View.VISIBLE else View.GONE
            }
            wrapper.addView(
                remove,
                FrameLayout.LayoutParams(
                    Utils.dpToPx(this, 24),
                    Utils.dpToPx(this, 24),
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = Utils.dpToPx(this@LauncherActivity, 2)
                    marginEnd = Utils.dpToPx(this@LauncherActivity, 2)
                }
            )
            val resize = TextView(this).apply {
                text = "◢"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.widget_remove_bg)
                contentDescription = getString(R.string.resize_widget)
                visibility = if (editMode) View.VISIBLE else View.GONE
            }
            wrapper.addView(
                resize,
                FrameLayout.LayoutParams(
                    Utils.dpToPx(this, 24),
                    Utils.dpToPx(this, 24),
                    Gravity.BOTTOM or Gravity.END
                ).apply {
                    bottomMargin = Utils.dpToPx(this@LauncherActivity, 2)
                    marginEnd = Utils.dpToPx(this@LauncherActivity, 2)
                }
            )
            val lp = FrameLayout.LayoutParams(width, height).apply {
                leftMargin = px
                topMargin = py
            }
            wrapper.layoutParams = lp
            if (editMode) wrapper.setBackgroundResource(R.drawable.widget_edit_border)
            val item = IconItem(app, wrapper, entry, lp, shield, remove, resize, baseW, baseH, scale)
            remove.setOnClickListener { removeDesktopApp(app) }

            var downX = 0f
            var downY = 0f
            var startLeft = 0
            var startTop = 0
            shield.setOnTouchListener { _, event ->
                if (!editMode) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startLeft = item.lp.leftMargin
                        startTop = item.lp.topMargin
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val nx = (startLeft + (event.rawX - downX).toInt())
                            .coerceIn(0, (cw - item.lp.width).coerceAtLeast(0))
                        val ny = (startTop + (event.rawY - downY).toInt())
                            .coerceIn(0, (ch - item.lp.height).coerceAtLeast(0))
                        item.lp.leftMargin = nx
                        item.lp.topMargin = ny
                        item.wrapper.layoutParams = item.lp
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        saveIconGeometry(item)
                        true
                    }
                    else -> true
                }
            }
            var rDownX = 0f
            var startW = 0
            resize.setOnTouchListener { _, event ->
                if (!editMode) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        rDownX = event.rawX
                        startW = item.lp.width
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val maxW = (cw - item.lp.leftMargin).coerceAtLeast((item.baseWidth * 0.6f).toInt())
                        val maxH = (ch - item.lp.topMargin).coerceAtLeast((item.baseHeight * 0.6f).toInt())
                        val newW = (startW + (event.rawX - rDownX).toInt())
                            .coerceIn((item.baseWidth * 0.6f).toInt(), (item.baseWidth * 1.8f).toInt().coerceAtMost(maxW))
                        val maxScaleW = (maxW.toFloat() / item.baseWidth)
                        val maxScaleH = (maxH.toFloat() / item.baseHeight)
                        val maxScale = maxScaleW.coerceAtMost(maxScaleH).coerceAtMost(1.8f).coerceAtLeast(0.6f)
                        item.scale = (newW.toFloat() / item.baseWidth).coerceIn(0.6f, maxScale)
                        width = (item.baseWidth * item.scale).toInt()
                        height = (item.baseHeight * item.scale).toInt()
                        item.lp.width = width
                        item.lp.height = height
                        entry.scaleX = item.scale
                        entry.scaleY = item.scale
                        entry.translationX = (width - item.baseWidth) / 2f
                        entry.translationY = (height - item.baseHeight) / 2f
                        item.wrapper.layoutParams = item.lp
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        saveIconGeometry(item)
                        true
                    }
                    else -> true
                }
            }
            container.addView(wrapper, lp)
            iconItems.add(item)
        }
    }

    private fun enterEditMode() {
        if (editMode) return
        editMode = true
        applyEditState()
        Toast.makeText(this, getString(R.string.edit_mode_hint), Toast.LENGTH_SHORT).show()
    }

    private fun exitEditMode() {
        if (!editMode) return
        editMode = false
        doneButton?.visibility = View.GONE
        renderDesktopApps()
        renderWidgets()
    }

    private fun applyEditState() {
        doneButton?.visibility = if (editMode) View.VISIBLE else View.GONE
        for (item in widgetItems) {
            item.shield.visibility = View.VISIBLE
            item.remove.visibility = if (editMode) View.VISIBLE else View.GONE
            item.resize.visibility = if (editMode) View.VISIBLE else View.GONE
            if (editMode) item.wrapper.setBackgroundResource(R.drawable.widget_edit_border)
            else item.wrapper.background = null
        }
        for (item in iconItems) {
            item.shield.visibility = if (editMode) View.VISIBLE else View.GONE
            item.remove.visibility = if (editMode) View.VISIBLE else View.GONE
            item.resize.visibility = if (editMode) View.VISIBLE else View.GONE
            if (editMode) item.wrapper.setBackgroundResource(R.drawable.widget_edit_border)
            else item.wrapper.background = null
        }
    }

    private fun removeWidget(id: Int) {
        runCatching { appWidgetHost?.deleteAppWidgetId(id) }
        LauncherWidgets.saveIds(this, LauncherWidgets.loadIds(this).filterNot { it == id })
        geometryPrefs.edit().remove("w_$id").apply()
        renderWidgets()
    }

    private fun removeDesktopApp(app: App) {
        AppUtils.unpinApp(this, app.packageName, AppUtils.DESKTOP_LIST)
        geometryPrefs.edit().remove("a_${app.packageName}").apply()
        renderDesktopApps()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_WIDGET) {
            val id = data?.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
            if (resultCode == Activity.RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                val ids = LauncherWidgets.loadIds(this).toMutableList()
                if (!ids.contains(id)) ids.add(id)
                LauncherWidgets.saveIds(this, ids)
                loadWidgets()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        sendBroadcast(
            Intent(LAUNCHER_ACTION)
                .setPackage(packageName)
                .putExtra("action", LAUNCHER_RESUMED)
        )
        serviceBtn.visibility =
            if (DeviceUtils.isAccessibilityServiceEnabled(this)) View.GONE else View.VISIBLE
        loadDesktopApps()
        loadWidgets()
        if (sharedPreferences.getBoolean("show_notes", false)) {
            notesEt.visibility = View.VISIBLE
            loadNotes()
        } else
            notesEt.visibility = View.GONE
    }

    override fun onPause() {
        super.onPause()
        if (sharedPreferences.getBoolean("show_notes", false))
            saveNotes()
    }

    override fun onDestroy() {
        runCatching { appWidgetHost?.stopListening() }
        appWidgetHost = null
        super.onDestroy()
    }

    private fun loadNotes() {
        val notes = File(getExternalFilesDir(null), "notes.txt")
        try {
            val bufferedReader = BufferedReader(FileReader(notes))
            var line: String?
            val noteContent = StringBuilder()
            while (bufferedReader.readLine().also { line = it } != null) {
                noteContent.append(line).append("\n")
            }
            bufferedReader.close()
            notesEt.setText(noteContent.toString())
        } catch (_: IOException) {
        }
    }

    private fun saveNotes() {
        val noteContent = notesEt.text.toString()
        if (noteContent.isNotEmpty()) {
            val notes = File(getExternalFilesDir(null), "notes.txt")
            try {
                val fileWriter = FileWriter(notes)
                fileWriter.write(noteContent)
                fileWriter.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun launchApp(mode: String?, app: String) {
        sendBroadcast(
            Intent(LAUNCHER_ACTION)
                .setPackage(packageName)
                .putExtra("action", ACTION_LAUNCH_APP)
                .putExtra("mode", mode)
                .putExtra("app", app)
        )
    }

    private fun getAppActions(app: String): ArrayList<Action> {
        val actions = ArrayList<Action>()
        if (DeepShortcutManager.hasHostPermission(this)) {
            if (DeepShortcutManager.getShortcuts(app, this)!!
                    .isNotEmpty()
            ) actions.add(Action(R.drawable.ic_shortcuts, getString(R.string.shortcuts)))
        }
        actions.add(Action(R.drawable.ic_manage, getString(R.string.manage)))
        actions.add(Action(R.drawable.ic_launch_mode, getString(R.string.open_as)))
        actions.add(Action(R.drawable.ic_remove_from_desktop, getString(R.string.remove)))
        return actions
    }

    @SuppressLint("NewApi")
    private fun showAppContextMenu(app: App, anchor: View) {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(this).inflate(R.layout.task_list, null)
        val layoutParams = Utils.makeWindowParams(-2, -2, this)
        ColorUtils.applyMainColor(this, sharedPreferences, view)
        layoutParams.gravity = Gravity.TOP or Gravity.START
        layoutParams.flags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        layoutParams.x = location[0]
        layoutParams.y = location[1] + Utils.dpToPx(this, anchor.measuredHeight / 2)
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                windowManager.removeView(view)
            }
            false
        }
        val actionsLv = view.findViewById<ListView>(R.id.tasks_lv)
        actionsLv.adapter = AppActionsAdapter(this, getAppActions(app.packageName))
        actionsLv.setOnItemClickListener { adapterView, _, position, _ ->
            if (adapterView.getItemAtPosition(position) is Action) {
                val action = adapterView.getItemAtPosition(position) as Action
                when (action.text) {
                    getString(R.string.manage) -> {
                        val actions = ArrayList<Action>()
                        actions.add(Action(R.drawable.ic_arrow_back, ""))
                        actions.add(Action(R.drawable.ic_info, getString(R.string.app_info)))
                        if (!AppUtils.isSystemApp(this, app.packageName)
                            || sharedPreferences.getBoolean("allow_sysapp_uninstall", false)
                        ) actions.add(
                            Action(
                                R.drawable.ic_uninstall,
                                getString(R.string.uninstall)
                            )
                        )
                        if (sharedPreferences.getBoolean("allow_app_freeze", false)) actions.add(
                            Action(R.drawable.ic_freeze, getString(R.string.freeze))
                        )
                        actionsLv.adapter = AppActionsAdapter(this, actions)
                    }

                    getString(R.string.shortcuts) -> {
                        actionsLv.adapter = AppShortcutAdapter(
                            this,
                            DeepShortcutManager.getShortcuts(app.packageName, this)!!
                        )
                    }

                    "" -> {
                        actionsLv.adapter = AppActionsAdapter(this, getAppActions(app.packageName))
                    }

                    getString(R.string.open_as) -> {
                        val actions = ArrayList<Action>()
                        actions.add(Action(R.drawable.ic_arrow_back, ""))
                        if (VivoFreeformUtils.isVivo()) {
                            actions.add(
                                Action(
                                    R.drawable.ic_launch_mode,
                                    getString(R.string.vivo_freeform)
                                )
                            )
                            actions.add(
                                Action(
                                    R.drawable.ic_fullscreen,
                                    getString(R.string.fullscreen)
                                )
                            )
                        } else {
                            actions.add(Action(R.drawable.ic_standard, getString(R.string.standard)))
                            actions.add(Action(R.drawable.ic_maximized, getString(R.string.maximized)))
                            actions.add(Action(R.drawable.ic_portrait, getString(R.string.portrait)))
                            actions.add(
                                Action(
                                    R.drawable.ic_fullscreen,
                                    getString(R.string.fullscreen)
                                )
                            )
                        }
                        actionsLv.adapter = AppActionsAdapter(this, actions)
                    }

                    getString(R.string.app_info) -> {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData("package:$app".toUri())
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        windowManager.removeView(view)
                    }

                    getString(R.string.uninstall) -> {
                        @Suppress("DEPRECATION")
                        if (AppUtils.isSystemApp(
                                this,
                                app.packageName
                            )
                        ) DeviceUtils.runAsRoot("pm uninstall --user 0 $app") else startActivity(
                            Intent(Intent.ACTION_UNINSTALL_PACKAGE, "package:$app".toUri())
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        windowManager.removeView(view)
                    }

                    getString(R.string.freeze) -> {
                        val status = DeviceUtils.runAsRoot("pm disable $app")
                        if (status != "error")
                            Toast.makeText(this, R.string.app_frozen, Toast.LENGTH_SHORT).show()
                        else
                            Toast.makeText(this, R.string.something_wrong, Toast.LENGTH_SHORT)
                                .show()
                        windowManager.removeView(view)
                        loadDesktopApps()
                    }

                    getString(R.string.remove) -> {
                        AppUtils.unpinApp(this, app.packageName, AppUtils.DESKTOP_LIST)
                        windowManager.removeView(view)
                        loadDesktopApps()
                    }

                    getString(R.string.vivo_freeform) -> {
                        windowManager.removeView(view)
                        launchApp(VivoFreeformUtils.MODE_VIVO_FREEFORM, app.packageName)
                    }

                    getString(R.string.standard) -> {
                        windowManager.removeView(view)
                        launchApp("standard", app.packageName)
                    }

                    getString(R.string.maximized) -> {
                        windowManager.removeView(view)
                        launchApp("maximized", app.packageName)
                    }

                    getString(R.string.portrait) -> {
                        windowManager.removeView(view)
                        launchApp("portrait", app.packageName)
                    }

                    getString(R.string.fullscreen) -> {
                        windowManager.removeView(view)
                        launchApp("fullscreen", app.packageName)
                    }
                }
            } else if (adapterView.getItemAtPosition(position) is ShortcutInfo) {
                val shortcut = adapterView.getItemAtPosition(position) as ShortcutInfo
                windowManager.removeView(view)
                DeepShortcutManager.startShortcut(shortcut, this)
            }
        }
        windowManager.addView(view, layoutParams)
    }

    override fun onAppClicked(app: App, item: View) {
        launchApp(null, app.packageName)
    }

    override fun onAppLongClicked(app: App, item: View) {
        showAppContextMenu(app, item)
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        preference: String?
    ) {
        if (preference == null)
            return
        if (preference == "icon_pack") {
            val iconPack = sharedPreferences.getString("icon_pack", "")!!
            iconPackUtils = if (iconPack.isNotEmpty()) {
                IconPackUtils(this)
            } else
                null
        }
    }

    companion object {
        private const val TAG = "SmartDockLauncher"
        private const val REQUEST_PICK_WIDGET = 0x57D1
    }
}

private class EditDoneButton(context: Context, private val label: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    init {
        setBackgroundResource(R.drawable.edit_done_button_bg)
        isClickable = true
        isFocusable = true
        contentDescription = label
        elevation = Utils.dpToPx(context, 4).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val metrics = paint.fontMetrics
        val baseline = height / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(label, width / 2f, baseline, paint)
    }
}
