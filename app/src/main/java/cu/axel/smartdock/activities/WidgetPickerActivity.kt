package cu.axel.smartdock.activities

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import cu.axel.smartdock.R
import cu.axel.smartdock.utils.LauncherWidgets

class WidgetPickerActivity : AppCompatActivity() {
    private var host: AppWidgetHost? = null
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var selectedInfo: AppWidgetProviderInfo? = null
    private var completed = false

    private data class Entry(
        val info: AppWidgetProviderInfo,
        val label: String,
        val appName: String,
        val icon: Drawable?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_widget_picker)
        title = getString(R.string.widget_picker_title)
        appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        host = AppWidgetHost(this, LauncherWidgets.HOST_ID)
        val list = findViewById<ListView>(R.id.widget_list)
        val empty = findViewById<TextView>(R.id.widget_empty)
        list.adapter = PickerAdapter(ArrayList())

        Thread {
            val pm = packageManager
            val mgr = AppWidgetManager.getInstance(this)
            val entries = ArrayList<Entry>()
            val providers = mgr.getInstalledProviders()
            val iconSize = (resources.displayMetrics.density * 48f).toInt()
            for (info in providers) {
                try {
                    val pkg = info.provider.packageName
                    if (pkg == packageName) continue
                    val label = runCatching { info.loadLabel(pm)?.toString() }.getOrNull()
                        ?: runCatching { info.label }.getOrNull() ?: continue
                    val appLabel = runCatching {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    }.getOrNull() ?: pkg
                    val icon = runCatching { info.loadIcon(this, iconSize) }.getOrNull()
                        ?: runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
                    entries.add(Entry(info, label, appLabel, icon))
                } catch (e: Exception) {
                    Log.w(TAG, "skip widget provider ${info.provider}: ${e.message}")
                }
            }
            entries.sortWith(compareBy<Entry> { it.appName.lowercase() }.thenBy { it.label.lowercase() })
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val adapter = PickerAdapter(entries)
                list.adapter = adapter
                empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
                list.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
                list.setOnItemClickListener { _, _, position, _ ->
                    bindAndConfigure(entries[position].info)
                }
            }
        }.start()
    }

    private inner class PickerAdapter(private val entries: List<Entry>) : BaseAdapter() {
        override fun getCount(): Int = entries.size
        override fun getItem(position: Int): Any = entries[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView
                ?: LayoutInflater.from(this@WidgetPickerActivity)
                    .inflate(R.layout.item_widget_picker, parent, false)
            val entry = entries[position]
            view.findViewById<ImageView>(R.id.widget_icon).setImageDrawable(entry.icon)
            view.findViewById<TextView>(R.id.widget_label).text = entry.label
            view.findViewById<TextView>(R.id.widget_app).text = entry.appName
            return view
        }
    }

    @Suppress("DEPRECATION")
    private fun bindAndConfigure(info: AppWidgetProviderInfo) {
        selectedInfo = info
        val mgr = AppWidgetManager.getInstance(this)
        val allowed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mgr.bindAppWidgetIdIfAllowed(appWidgetId, info.profile, info.provider, null)
            } else {
                mgr.bindAppWidgetIdIfAllowed(appWidgetId, info.provider)
            }
        }.onFailure { Log.w(TAG, "bindAppWidgetIdIfAllowed failed: ${it.message}") }.getOrDefault(false)

        if (allowed) {
            configure(info)
        } else {
            val bindIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
                }
            }
            runCatching { startActivityForResult(bindIntent, REQUEST_BIND) }
                .onFailure { cancel() }
        }
    }

    private fun configure(info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    ).toBundle()
            } else null
            runCatching {
                host?.startAppWidgetConfigureActivityForResult(
                    this, appWidgetId, 0, REQUEST_CONFIGURE, options
                ) ?: throw IllegalStateException("host is null")
            }.onFailure {
                Log.w(TAG, "configure activity failed: ${it.message}")
                finishWithResult()
            }
        } else {
            finishWithResult()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (completed) return
        when (requestCode) {
            REQUEST_BIND -> {
                if (resultCode == Activity.RESULT_OK &&
                    AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId) != null
                ) {
                    selectedInfo?.let { configure(it) }
                } else {
                    cancel()
                }
            }
            REQUEST_CONFIGURE -> {
                if (resultCode == Activity.RESULT_OK) finishWithResult() else cancel()
            }
        }
    }

    private fun finishWithResult() {
        completed = true
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }

    private fun cancel() {
        if (!completed) {
            completed = true
            runCatching { host?.deleteAppWidgetId(appWidgetId) }
            setResult(Activity.RESULT_CANCELED)
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        cancel()
        super.onBackPressed()
    }

    override fun onDestroy() {
        if (!completed) cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SmartDockWidgetPicker"
        private const val REQUEST_BIND = 1001
        private const val REQUEST_CONFIGURE = 1002
    }
}
