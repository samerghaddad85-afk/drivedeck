package com.drivedeck.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.drivedeck.R
import com.drivedeck.climate.ClimateController
import com.drivedeck.climate.ClimateProvider
import com.drivedeck.climate.Zone
import com.drivedeck.data.DeckPrefs
import com.drivedeck.ui.Ui

/**
 * Floating AC panel drawn over any app. Drag it by the header, resize it with the
 * size buttons, close it with the cross.
 */
class OverlayService : Service() {

    companion object {
        @Volatile
        var running = false
        private const val CHANNEL = "overlay"
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: DeckPrefs
    private lateinit var climate: ClimateController
    private lateinit var params: WindowManager.LayoutParams
    private var panel: View? = null

    private val handler = Handler(Looper.getMainLooper())
    private val refreshers = mutableListOf<() -> Unit>()
    private val ticker = object : Runnable {
        override fun run() {
            refreshers.forEach { it() }
            handler.postDelayed(this, 2000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        prefs = DeckPrefs(this)
        climate = ClimateProvider.get(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, buildNotification())
        if (panel == null) addPanel()
        running = true
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
        running = false
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "DriveDeck", NotificationManager.IMPORTANCE_MIN)
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("DriveDeck")
            .setContentText("لوحة المكيف العائمة تعمل")
            .setSmallIcon(R.drawable.ic_launcher)
            .build()
    }

    private fun widthPx(): Int =
        resources.displayMetrics.widthPixels * prefs.panelPercent / 100

    private fun addPanel() {
        params = WindowManager.LayoutParams(
            widthPx(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = Ui.dp(this@OverlayService, 24)
            y = Ui.dp(this@OverlayService, 96)
        }
        val view = buildPanel()
        panel = view
        wm.addView(view, params)
        refreshers.forEach { it() }
        handler.postDelayed(ticker, 2000)
    }

    private fun resize(deltaPercent: Int) {
        prefs.panelPercent = prefs.panelPercent + deltaPercent
        params.width = widthPx()
        panel?.let { wm.updateViewLayout(it, params) }
    }

    private fun report(ok: Boolean) {
        if (!ok) Toast.makeText(this, "رفضت السيارة الأمر", Toast.LENGTH_SHORT).show()
        refreshers.forEach { it() }
    }

    private fun buildPanel(): View {
        val d = { v: Int -> Ui.dp(this, v) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.card(this@OverlayService, 0xFF141920.toInt())
            setPadding(d(12), d(8), d(12), d(12))
        }

        // Header: drag handle, size buttons, close.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = Ui.label(this, "⠿ المكيف" + if (climate.isDemo) " (تجريبي)" else "", 16f, Ui.ACCENT)
        header.addView(title, LinearLayout.LayoutParams(0, d(48), 1f))
        header.addView(Ui.button(this, "−") { resize(-5) })
        header.addView(Ui.button(this, "+") { resize(5) })
        header.addView(Ui.button(this, "✕") { stopSelf() })
        enableDrag(title)
        root.addView(header)

        // Power, auto, recirculation.
        val power = Ui.button(this, "تشغيل") { report(climate.setPower(!climate.getState().powerOn)) }
        val auto = Ui.button(this, "آلي") { report(climate.setAuto(!climate.getState().auto)) }
        val recirc = Ui.button(this, "تدوير") { report(climate.setRecirculation(!climate.getState().recirculation)) }
        val toggles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (b in listOf(power, auto, recirc)) {
            toggles.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(d(2), d(4), d(2), d(4)) })
        }
        root.addView(toggles)

        // Temperature rows.
        val driverText = tempRow(root, "السائق", Zone.DRIVER)
        val passengerText = tempRow(root, "الراكب", Zone.PASSENGER)

        // Fan row.
        val fanText = TextView(this).apply {
            textSize = 20f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
        }
        val fanRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fanRow.addView(Ui.label(this, "المروحة", 14f, Ui.MUTED), LinearLayout.LayoutParams(0, d(48), 1f))
        fanRow.addView(Ui.button(this, "−") {
            report(climate.setFanLevel(climate.getState().fanLevel - 1))
        })
        fanRow.addView(fanText, LinearLayout.LayoutParams(d(48), d(48)))
        fanRow.addView(Ui.button(this, "+") {
            report(climate.setFanLevel(climate.getState().fanLevel + 1))
        })
        root.addView(fanRow)

        refreshers += {
            val s = climate.getState()
            Ui.setOn(power, s.powerOn)
            Ui.setOn(auto, s.auto)
            Ui.setOn(recirc, s.recirculation)
            driverText.text = "${s.driverTempC}°"
            passengerText.text = "${s.passengerTempC}°"
            fanText.text = "${s.fanLevel}"
        }
        return root
    }

    /** Adds a "− value +" row to [parent] and returns the value view. */
    private fun tempRow(parent: LinearLayout, name: String, zone: Zone): TextView {
        val d = { v: Int -> Ui.dp(this, v) }
        val value = TextView(this).apply {
            textSize = 22f
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(Ui.label(this, name, 14f, Ui.MUTED), LinearLayout.LayoutParams(0, d(48), 1f))
        row.addView(Ui.button(this, "−") { step(zone, -1) })
        row.addView(value, LinearLayout.LayoutParams(d(64), d(48)))
        row.addView(Ui.button(this, "+") { step(zone, +1) })
        parent.addView(row)
        return value
    }

    private fun step(zone: Zone, delta: Int) {
        val s = climate.getState()
        val current = if (zone == Zone.DRIVER) s.driverTempC else s.passengerTempC
        val target = (current + delta)
            .coerceIn(ClimateController.MIN_TEMP_C, ClimateController.MAX_TEMP_C)
        report(climate.setTemperature(zone, target))
    }

    private fun enableDrag(handle: View) {
        handle.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchX = e.rawX
                        touchY = e.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dm = resources.displayMetrics
                        val view = panel
                        val maxX = (dm.widthPixels - (view?.width ?: 0)).coerceAtLeast(0)
                        val maxY = (dm.heightPixels - (view?.height ?: 0)).coerceAtLeast(0)
                        params.x = (startX + (e.rawX - touchX).toInt()).coerceIn(0, maxX)
                        params.y = (startY + (e.rawY - touchY).toInt()).coerceIn(0, maxY)
                        panel?.let { wm.updateViewLayout(it, params) }
                    }
                }
                return true
            }
        })
    }
}
