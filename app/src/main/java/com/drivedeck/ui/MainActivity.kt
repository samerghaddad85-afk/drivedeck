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
import com.drivedeck.media.NowPlaying
import com.drivedeck.service.OverlayService
import com.drivedeck.voice.Command
import com.drivedeck.voice.CloudIntentFallback
import com.drivedeck.voice.CommandParser
import com.drivedeck.voice.OfflineVoice
import com.drivedeck.voice.VoiceController

class MainActivity : Activity() {

    private lateinit var prefs: DeckPrefs
    private lateinit var climate: ClimateController
    private lateinit var topBar: LinearLayout
    private lateinit var grid: GridView
    private lateinit var dock: LinearLayout
    private lateinit var mediaCard: LinearLayout
    private lateinit var nowPlaying: NowPlaying
    private lateinit var voice: VoiceController
    private lateinit var offline: OfflineVoice
    private lateinit var micButton: Button

    private var apps: List<AppEntry> = emptyList()
    private val iconCache = HashMap<String, Drawable>()

    companion object {
        /** Resets when the head unit restarts the app process, so the map opens again after a reboot. */
        private var mapAutoStarted = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private val refreshers = mutableListOf<() -> Unit>()
    private val ticker = object : Runnable {
        override fun run() {
            refreshers.forEach { it() }
            refreshMedia()
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = DeckPrefs(this)
        climate = ClimateProvider.get(this)
        nowPlaying = NowPlaying(this)
        offline = OfflineVoice(this)
        voice = VoiceController(
            this,
            onListening = { on -> runOnUiThread { Ui.setOn(micButton, on); micButton.text = if (on) "أسمعك…" else "🎤 أمر صوتي" } },
            onResult = { list -> runOnUiThread { runCommand(list) } },
            onUnavailable = { msg -> runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() } },
            onFallback = { runOnUiThread { fallbackVoice() } },
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.backdrop()
        }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
            background = Ui.card(context)
        }
        mediaCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 10), Ui.dp(context, 20), Ui.dp(context, 10))
            background = Ui.card(context)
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
            background = Ui.card(context)
        }

        micButton = Ui.button(this, "🎤 أمر صوتي") { startVoice() }
        micButton.setOnLongClickListener { askTypedCommand(); true }

        val gap = Ui.dp(this, 12)
        // The voice button sits at the top-left, 2 cm below the top edge of the screen.
        root.setPadding(gap, Ui.cmToPx(this, 2f), gap, gap)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(micButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, 0, gap, 0) })
        header.addView(topBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(mediaCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(dock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
        setContentView(root)

        grid.setOnItemClickListener { _, _, position, _ -> launch(apps[position].packageName) }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            val entry = apps[position]
            val pinned = prefs.toggleDock(entry.packageName)
            Toast.makeText(this, if (pinned) "تم تثبيت ${entry.label}" else "أُزيل ${entry.label} من الشريط", Toast.LENGTH_SHORT).show()
            buildDock()
            true
        }

        requestRuntimePermissions()

        // Once per process: returning to the launcher from the map must not reopen it.
        if (savedInstanceState == null && !mapAutoStarted && prefs.autoStartMap &&
            MapWindow.resolvePackage(this, prefs).isNotBlank()
        ) {
            mapAutoStarted = true
            // Give the launcher a moment to draw before the map takes focus.
            handler.postDelayed({ MapWindow.launch(this, prefs) }, 1500)
        }
    }

    override fun onResume() {
        super.onResume()
        // Settings may have changed while we were away.
        grid.numColumns = prefs.columns
        buildBar()
        buildMedia()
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
            .apply { setMargins(Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 8), 0) }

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

    /** True when we cannot control the climate but know which stock screen does. */
    private fun useStockAc() = climate.isDemo && prefs.acScreen.isNotBlank()

    private fun openStockAc() {
        val target = android.content.ComponentName.unflattenFromString(prefs.acScreen) ?: return
        runCatching { startActivity(Intent().setComponent(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(this, "تعذر فتح شاشة المكيف", Toast.LENGTH_SHORT).show() }
    }

    private fun addAcControls() {
        if (useStockAc()) {
            addBarButton("المكيف") { openStockAc() }
            return
        }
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
        val m = Ui.dp(this, 6)
        val spaced = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(m, 0, m, 0) } }
        group.addView(power, spaced())
        group.addView(Ui.button(this, "−") { stepDriver(-1) }, spaced())
        group.addView(temp)
        group.addView(Ui.button(this, "+") { stepDriver(+1) }, spaced())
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

    // ---- Media card -------------------------------------------------------------------

    private fun buildMedia() {
        mediaCard.removeAllViews()
        val title = Ui.label(this, "", 20f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val artist = Ui.label(this, "", 14f, Ui.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(artist)
            setOnClickListener {
                val pkg = nowPlaying.current()?.packageName
                if (pkg != null) launch(pkg)
                else if (!nowPlaying.hasAccess()) openListenerSettings()
            }
        }
        val prev = Ui.button(this, "⏮") { nowPlaying.previous(); refreshMedia() }
        val play = Ui.button(this, "⏯") { nowPlaying.playPause(); refreshMedia() }
        val next = Ui.button(this, "⏭") { nowPlaying.next(); refreshMedia() }
        mediaCard.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        for (b in listOf(prev, play, next)) {
            mediaCard.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 6), 0) })
        }
        mediaRefresh = {
            val t = nowPlaying.current()
            val heardRecently = lastHeard.isNotEmpty() && System.currentTimeMillis() - lastHeardAt < 12000
            when {
                t != null -> { title.text = t.title; artist.text = t.artist; Ui.setOn(play, t.playing) }
                nowPlaying.hasAccess() -> { title.text = "لا توجد موسيقى قيد التشغيل"; artist.text = "" }
                else -> { title.text = "اضغط هنا لتفعيل عرض الأغنية الحالية"; artist.text = "يلزم السماح بالوصول إلى الإشعارات" }
            }
            if (heardRecently) artist.text = "سمعت: $lastHeard"
        }
        refreshMedia()
    }

    private var mediaRefresh: () -> Unit = {}
    private fun refreshMedia() = mediaRefresh()

    private fun openListenerSettings() {
        Toast.makeText(
            this,
            "عبر ADB: adb shell cmd notification allow_listener $packageName/com.drivedeck.media.MusicListener",
            Toast.LENGTH_LONG,
        ).show()
        try {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        } catch (e: ActivityNotFoundException) {
            // Hidden on some head units. The adb command above still works.
        }
    }

    // ---- Voice ------------------------------------------------------------------------

    private fun startVoice() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 7)
            Toast.makeText(this, "اسمح بالمايكروفون ثم اضغط مرة ثانية. عبر ADB: adb shell pm grant $packageName android.permission.RECORD_AUDIO", Toast.LENGTH_LONG).show()
            return
        }
        if (prefs.voiceMode == com.drivedeck.voice.VoiceMode.OFFLINE) {
            startOffline()
        } else {
            voice.start()
        }
    }

    /** Vosk only. Nothing leaves the device in this mode. */
    private fun startOffline() {
        if (!offline.isReady()) {
            Toast.makeText(this, "حمّل النموذج العربي من الإعدادات أولاً", Toast.LENGTH_LONG).show()
            return
        }
        offline.listen(
            onListening = { on -> Ui.setOn(micButton, on); micButton.text = if (on) "أسمعك…" else "🎤 أمر صوتي" },
            onResult = { runCommand(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() },
        )
    }

    /** Long press on the mic: type the command instead of speaking it. */
    private fun askTypedCommand() {
        val input = android.widget.EditText(this).apply { hint = "مثال: شغل المكيف"; setSingleLine() }
        android.app.AlertDialog.Builder(this)
            .setTitle("اكتب الأمر")
            .setView(input)
            .setPositiveButton("نفّذ") { _, _ -> runCommand(listOf(input.text.toString())) }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    /** Online recognition is missing or failed: use the offline model if installed, else the system dialog. */
    private fun fallbackVoice() {
        // Online-only mode never uses the offline model, even when it is installed.
        if (com.drivedeck.voice.VoiceMode.allowsVosk(prefs.voiceMode) && offline.isReady()) {
            startOffline()
        } else {
            openSystemVoiceDialog()
        }
    }

    private fun openSystemVoiceDialog() {
        try {
            startActivityForResult(voice.systemDialogIntent(), 8)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "لا يوجد محرك للتعرف على الكلام. نزّل النموذج العربي من الإعدادات ثم قسم الصوت", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 8 && resultCode == RESULT_OK) {
            val list = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS).orEmpty()
            if (list.isNotEmpty()) runCommand(list)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Test hook for debug builds only: adb shell am start -n ... --es voice_text "ارفع المكيف"
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        val text = intent?.getStringExtra("voice_text")
        if (debuggable && text != null) runCommand(listOf(text))
    }

    override fun onDestroy() {
        voice.stop()
        offline.stop()
        super.onDestroy()
    }

    private fun findApp(name: String): AppEntry? {
        val tokens = CommandParser.appTokens(name).map { it.lowercase() }
        return apps.firstOrNull { a ->
            val label = CommandParser.normalize(a.label)
            val pkg = a.packageName.lowercase()
            tokens.any { t -> label.contains(t) || pkg.contains(t) } || name.contains(label)
        }
    }

    private var lastHeard = ""
    private var lastHeardAt = 0L

    private fun runCommand(candidates: List<String>) {
        val (cmd, text) = CommandParser.parseBest(candidates) { findApp(it) != null }
        lastHeard = text
        lastHeardAt = System.currentTimeMillis()
        val key = prefs.cloudApiKey
        val cloudAllowed = com.drivedeck.voice.VoiceMode.allowsCloudIntent(prefs.voiceMode)
        if (cmd == Command.Unknown && cloudAllowed && prefs.cloudFallback && key.isNotBlank() && isOnline()) {
            // Only text goes out, and only with the driver's own key. Without internet the command stays local.
            // The network call stays off the UI thread.
            Toast.makeText(this, "أسأل Gemini…", Toast.LENGTH_SHORT).show()
            Thread {
                val cloud = CloudIntentFallback(key).recognize(text)
                runOnUiThread { perform(cloud ?: Command.Unknown, text) }
            }.start()
            return
        }
        perform(cmd, text)
    }

    /** Asks for the runtime permissions the app needs. System-level permissions are not requested or bypassed here. */
    private fun requestRuntimePermissions() {
        val wanted = mutableListOf(
            android.Manifest.permission.RECORD_AUDIO,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (android.os.Build.VERSION.SDK_INT >= 33) wanted += android.Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter {
            checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 42)
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun perform(cmd: Command, text: String) {
        if (useStockAc() && (cmd is Command.AcPower || cmd is Command.AcSet || cmd is Command.AcStep)) {
            openStockAc()
            Toast.makeText(this, "فتحت شاشة المكيف. التحكم بالصوت غير متاح بعد", Toast.LENGTH_LONG).show()
            refreshMedia()
            return
        }
        val msg: String = when (cmd) {
            is Command.AcPower -> { report(climate.setPower(cmd.on)); if (cmd.on) "تشغيل المكيف" else "إطفاء المكيف" }
            is Command.AcSet -> {
                report(climate.setTemperature(Zone.DRIVER, cmd.tempC.coerceIn(ClimateController.MIN_TEMP_C, ClimateController.MAX_TEMP_C)))
                "المكيف على ${cmd.tempC}°"
            }
            is Command.AcStep -> { stepDriver(cmd.delta); "المكيف ${climate.getState().driverTempC}°" }
            Command.OpenMap -> { MapWindow.launch(this, prefs); "فتح الخريطة" }
            Command.TogglePanel -> { toggleOverlay(); "اللوحة العائمة" }
            Command.MediaNext -> { nowPlaying.next(); "الأغنية التالية" }
            Command.MediaPrevious -> { nowPlaying.previous(); "الأغنية السابقة" }
            Command.MediaPlayPause -> { nowPlaying.playPause(); "تشغيل أو إيقاف الموسيقى" }
            is Command.OpenApp -> {
                val target = findApp(cmd.name)
                if (target != null) { launch(target.packageName); "فتح ${target.label}" } else "لم أجد تطبيق ${cmd.name}"
            }
            Command.Unknown -> "سمعت: \"$text\" ولم أفهم الأمر"
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        refreshers.forEach { it() }
        refreshMedia()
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
                setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 10))
                background = Ui.card(context)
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
