package com.drivedeck.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import com.drivedeck.climate.ClimateController
import com.drivedeck.climate.ClimateProvider
import com.drivedeck.climate.Zone
import com.drivedeck.data.AppEntry
import com.drivedeck.data.AppRepository
import com.drivedeck.data.BarItem
import com.drivedeck.data.DeckPrefs
import com.drivedeck.service.OverlayService

class MainActivity : Activity() {

    private lateinit var prefs: DeckPrefs
    private lateinit var climate: ClimateController
    private lateinit var topBar: LinearLayout
    private lateinit var grid: GridView
    private lateinit var dock: LinearLayout

    private var apps: List<AppEntry> = emptyList()
    private val iconCache = HashMap<String, Drawable>()

    private val handler = Handler(Looper.getMainLooper())
    private val refreshers = mutableListOf<() -> Unit>()
    private val ticker = object : Runnable {
        override fun run() {
            refreshers.forEach { it() }
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = DeckPrefs(this)
        climate = ClimateProvider.get(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
            setBackgroundColor(Ui.SURFACE)
        }
        grid = GridView(this).apply {
            horizontalSpacing = Ui.dp(context, 8)
            verticalSpacing = Ui.dp(context, 8)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 12), Ui.dp(context, 16), Ui.dp(context, 12))
            clipToPadding = false
            selector = Ui.rounded(0x334FC3F7, Ui.dp(context, 12).toFloat())
        }
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
            setBackgroundColor(Ui.SURFACE)
        }

        root.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(dock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        grid.setOnItemClickListener { _, _, position, _ -> launch(apps[position].packageName) }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            val entry = apps[position]
            val pinned = prefs.toggleDock(entry.packageName)
            Toast.makeText(this, if (pinned) "تم تثبيت ${entry.label}" else "أُزيل ${entry.label} من الشريط", Toast.LENGTH_SHORT).show()
            buildDock()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        // Settings may have changed while we were away.
        grid.numColumns = prefs.columns
        buildBar()
        reloadApps()
        buildDock()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    // The launcher must stay on screen when Home is pressed.
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {}

    private fun reloadApps() {
        val pm = packageManager
        val self = packageName
        Thread {
            val loaded = AppRepository.load(pm, self)
            runOnUiThread {
                apps = loaded
                grid.adapter = AppAdapter()
            }
        }.start()
    }

    private fun launch(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(this, "تعذر فتح التطبيق", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(intent)
    }

    // ---- Top bar ----------------------------------------------------------------------

    private fun buildBar() {
        topBar.removeAllViews()
        refreshers.clear()
        for (id in prefs.activeBar()) {
            when (id) {
                BarItem.CLOCK -> addClock()
                BarItem.OUTSIDE -> addOutside()
                BarItem.AC -> addAcControls()
                BarItem.AC_PANEL -> addBarButton("لوحة عائمة") { toggleOverlay() }
                BarItem.MAP -> addBarButton("الخريطة") { MapWindow.launch(this, prefs) }
                BarItem.SETTINGS -> addBarButton("⚙") {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            }
        }
    }

    private fun barParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 6), 0) }

    private fun addClock() {
        val clock = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 30f
            setTextColor(Ui.TEXT)
        }
        topBar.addView(clock, barParams())
    }

    private fun addOutside() {
        val text = Ui.label(this, "", 18f, Ui.MUTED)
        topBar.addView(text, barParams())
        refreshers += {
            val t = climate.getState().outsideTempC
            text.text = if (t == null) "" else "خارج ${t}°"
        }
    }

    private fun addBarButton(label: String, onClick: () -> Unit) {
        topBar.addView(Ui.button(this, label, onClick), barParams())
    }

    private fun addAcControls() {
        val group = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val power: Button = Ui.button(this, if (climate.isDemo) "مكيف (تجريبي)" else "مكيف") {
            report(climate.setPower(!climate.getState().powerOn))
        }
        val temp = TextView(this).apply {
            textSize = 22f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            minWidth = Ui.dp(context, 64)
        }
        group.addView(power)
        group.addView(Ui.button(this, "−") { stepDriver(-1) })
        group.addView(temp)
        group.addView(Ui.button(this, "+") { stepDriver(+1) })
        topBar.addView(group, barParams())
        refreshers += {
            val s = climate.getState()
            Ui.setOn(power, s.powerOn)
            temp.text = "${s.driverTempC}°"
        }
    }

    private fun stepDriver(delta: Int) {
        val target = (climate.getState().driverTempC + delta)
            .coerceIn(ClimateController.MIN_TEMP_C, ClimateController.MAX_TEMP_C)
        report(climate.setTemperature(Zone.DRIVER, target))
    }

    private fun report(ok: Boolean) {
        if (!ok) Toast.makeText(this, "رفضت السيارة الأمر", Toast.LENGTH_SHORT).show()
        refreshers.forEach { it() }
    }

    private fun toggleOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "فعّل إذن العرض فوق التطبيقات. عبر ADB: adb shell appops set $packageName SYSTEM_ALERT_WINDOW allow",
                Toast.LENGTH_LONG,
            ).show()
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            } catch (e: ActivityNotFoundException) {
                // Some head units hide this screen. The adb command above still works.
            }
            return
        }
        val service = Intent(this, OverlayService::class.java)
        if (OverlayService.running) stopService(service) else startForegroundService(service)
    }

    // ---- Dock -------------------------------------------------------------------------

    private fun buildDock() {
        dock.removeAllViews()
        val size = Ui.dp(this, 56)
        val pm = packageManager
        for (pkg in prefs.dock) {
            if (pm.getLaunchIntentForPackage(pkg) == null) continue
            val icon = ImageView(this).apply {
                setImageDrawable(iconFor(pkg))
                setOnClickListener { launch(pkg) }
                setOnLongClickListener {
                    prefs.toggleDock(pkg)
                    buildDock()
                    true
                }
            }
            dock.addView(icon, LinearLayout.LayoutParams(size, size).apply {
                setMargins(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10), 0)
            })
        }
        dock.visibility = if (dock.childCount == 0) View.GONE else View.VISIBLE
    }

    private fun iconFor(pkg: String): Drawable? =
        iconCache[pkg] ?: runCatching { packageManager.getApplicationIcon(pkg) }
            .getOrNull()?.also { iconCache[pkg] = it }

    // ---- App grid ---------------------------------------------------------------------

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val entry = apps[position]
            val cell = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 8))
                val iconSize = Ui.dp(context, 64)
                addView(ImageView(context), LinearLayout.LayoutParams(iconSize, iconSize))
                addView(Ui.label(context, "", 13f).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
            }
            (cell.getChildAt(0) as ImageView).setImageDrawable(iconFor(entry.packageName))
            (cell.getChildAt(1) as TextView).text = entry.label
            return cell
        }
    }
}
