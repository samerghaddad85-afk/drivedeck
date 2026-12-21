package com.drivedeck.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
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
import com.drivedeck.voice.CommandParser
import com.drivedeck.voice.OfflineVoice
import com.drivedeck.voice.VoiceController
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var prefs: DeckPrefs
    private lateinit var climate: ClimateController
    private lateinit var topBar: LinearLayout
    private lateinit var grid: GridView
    private lateinit var homeContent: FrameLayout
    private lateinit var mapContent: OsmNavigationView
    private lateinit var dock: LinearLayout
    private lateinit var contentToggle: Button
    private lateinit var mediaCard: LinearLayout
    private lateinit var nowPlaying: NowPlaying
    private lateinit var voice: VoiceController
    private lateinit var offline: OfflineVoice
    private lateinit var micButton: Button

    private var apps: List<AppEntry> = emptyList()
    private val iconCache = HashMap<String, Drawable>()
    private val routingExecutor = Executors.newSingleThreadExecutor()
    private val locationManager by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private var showingMap = true
    private var currentLocation: Location? = null
    private var locationListener: LocationListener? = null
    private var activeRoute: DrivingRoute? = null
    private var guidanceIndex = 0
    private var pendingDestinationSearch = false

    companion object {
        private const val LOCATION_REQUEST = 24
        private const val AUDIO_PERMISSION_REQUEST = 7
        private const val SHOWING_MAP_KEY = "showingMap"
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
        showingMap = savedInstanceState?.getBoolean(SHOWING_MAP_KEY, true) ?: true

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
        homeContent = FrameLayout(this)
        mapContent = OsmNavigationView(
            this,
            onSearch = { beginDestinationSearch() },
            onLocate = { locateVehicle() },
        )
        mapContent.onCreate(savedInstanceState)
        homeContent.addView(grid, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        homeContent.addView(mapContent, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
            background = Ui.card(context)
        }

        val gap = Ui.dp(this, 12)
        root.setPadding(gap, gap, gap, gap)
        root.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(mediaCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
        root.addView(homeContent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(
            dock,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = gap
                bottomMargin = Ui.dp(this@MainActivity, 38)
            },
        )
        setContentView(root)
        applyContentMode()

        grid.setOnItemClickListener { _, _, position, _ -> launch(apps[position].packageName) }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            val entry = apps[position]
            val pinned = prefs.toggleDock(entry.packageName)
            Toast.makeText(this, if (pinned) "تم تثبيت ${entry.label}" else "أُزيل ${entry.label} من الشريط", Toast.LENGTH_SHORT).show()
            buildDock()
            true
        }

        if (savedInstanceState == null && prefs.autoStartMap &&
            MapWindow.resolvePackage(this, prefs).isNotBlank()
        ) {
            handler.postDelayed({ MapWindow.launch(this, prefs) }, 1500)
        }
    }

    override fun onStart() {
        super.onStart()
        mapContent.onStart()
    }

    override fun onResume() {
        super.onResume()
        mapContent.onResume()
        // Settings may have changed while we were away.
        grid.numColumns = prefs.columns
        buildBar()
        buildMedia()
        reloadApps()
        buildDock()
        if (showingMap && hasLocationPermission()) startLocationUpdates()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        stopLocationUpdates()
        mapContent.onPause()
        super.onPause()
    }

    override fun onStop() {
        mapContent.onStop()
        super.onStop()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapContent.onLowMemory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(SHOWING_MAP_KEY, showingMap)
        mapContent.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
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
                buildDock()
            }
        }.start()
    }

    private fun applyContentMode() {
        mapContent.visibility = if (showingMap) View.VISIBLE else View.GONE
        grid.visibility = if (showingMap) View.GONE else View.VISIBLE
        if (::contentToggle.isInitialized) {
            contentToggle.text = if (showingMap) "التطبيقات" else "الخريطة"
        }
    }

    private fun showMapContent() {
        showingMap = true
        applyContentMode()
        if (hasLocationPermission()) startLocationUpdates()
    }

    private fun toggleContentMode() {
        showingMap = !showingMap
        applyContentMode()
        if (showingMap && hasLocationPermission()) startLocationUpdates()
        else stopLocationUpdates()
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
                BarItem.MAP -> addBarButton("خرائط") { MapWindow.launch(this, prefs) }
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

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun hasFineLocationPermission(): Boolean =
        checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun beginDestinationSearch() {
        showMapContent()
        if (!hasLocationPermission()) {
            pendingDestinationSearch = true
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
                LOCATION_REQUEST,
            )
            return
        }
        if (!hasFreshLocation()) {
            pendingDestinationSearch = true
            mapContent.showStatus("عم ننتظر إشارة موقع السيارة…")
            startLocationUpdates()
            return
        }
        showDestinationSearchDialog()
    }

    private fun locateVehicle() {
        showMapContent()
        if (!hasLocationPermission()) {
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
                LOCATION_REQUEST,
            )
            return
        }
        val location = currentLocation?.takeIf(::isFreshLocation)
        if (location != null) {
            mapContent.recenter(location.toGeoPoint(), location.bearingIfAvailable())
        } else {
            mapContent.showStatus("عم ننتظر إشارة موقع السيارة…")
            startLocationUpdates()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                startVoice()
            } else {
                Toast.makeText(this, "إذن المايكروفون غير مفعّل.", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (requestCode != LOCATION_REQUEST) return
        if (hasLocationPermission()) {
            startLocationUpdates()
            if (pendingDestinationSearch && hasFreshLocation()) {
                pendingDestinationSearch = false
                showDestinationSearchDialog()
            }
        } else {
            pendingDestinationSearch = false
            mapContent.showStatus("اسمح بإذن الموقع لتحديد موقع السيارة وبدء التوجيه.")
        }
    }

    private fun startLocationUpdates() {
        if (!hasLocationPermission() || locationListener != null) return
        val fineLocation = hasFineLocationPermission()
        val providers = locationManager.getProviders(true).filter { provider ->
            provider == LocationManager.NETWORK_PROVIDER ||
                provider == LocationManager.PASSIVE_PROVIDER ||
                (fineLocation && provider == LocationManager.GPS_PROVIDER)
        }
        if (providers.isEmpty()) {
            mapContent.showStatus("ما في مزوّد موقع مفعّل. شغّل GPS في إعدادات السيارة.")
            return
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                currentLocation = location
                val bearing = location.bearingIfAvailable()
                mapContent.updateLocation(
                    location.toGeoPoint(),
                    bearing,
                    follow = activeRoute != null,
                )
                updateRouteGuidance(location)
                if (pendingDestinationSearch) {
                    pendingDestinationSearch = false
                    showDestinationSearchDialog()
                }
            }
        }
        locationListener = listener

        try {
            for (provider in providers) {
                locationManager.getLastKnownLocation(provider)?.let { latest ->
                    val previous = currentLocation
                    if (previous == null || latest.time > previous.time) currentLocation = latest
                }
                locationManager.requestLocationUpdates(provider, 1_000L, 5f, listener)
            }
        } catch (_: SecurityException) {
            locationListener = null
            mapContent.showStatus("النظام ما سمح بقراءة موقع السيارة.")
            return
        }
        currentLocation?.takeIf { isFreshLocation(it) }?.let { latest ->
            mapContent.updateLocation(latest.toGeoPoint(), latest.bearingIfAvailable(), follow = false)
        }
    }

    private fun stopLocationUpdates() {
        val listener = locationListener ?: return
        try {
            locationManager.removeUpdates(listener)
        } catch (_: SecurityException) {
            mapContent.showStatus("تعذّر إيقاف متابعة الموقع.")
        } finally {
            locationListener = null
        }
    }

    private fun showDestinationSearchDialog() {
        val input = EditText(this).apply {
            hint = "مثال: دمشق، سوريا"
            setSingleLine(true)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("ابحث عن وجهة")
            .setView(input)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("بحث", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val query = input.text.toString().trim()
                if (query.isBlank()) {
                    input.error = "اكتب اسم الوجهة"
                } else {
                    dialog.dismiss()
                    searchPlaces(query)
                }
            }
        }
        dialog.show()
    }

    private fun searchPlaces(query: String) {
        mapContent.showStatus("عم نبحث عن الوجهة…")
        routingExecutor.execute {
            try {
                val places = OsmRoutingClient.searchPlaces(query)
                runOnUiThread {
                    if (places.isEmpty()) {
                        showNavigationError("ما لقينا هالوجهة. جرّب اسم أوضح.")
                    } else {
                        val labels = places.map { it.name }.toTypedArray()
                        AlertDialog.Builder(this)
                            .setTitle("اختر الوجهة")
                            .setItems(labels) { _, index -> requestRoute(places[index]) }
                            .setNegativeButton("إلغاء", null)
                            .show()
                        mapContent.showStatus("")
                    }
                }
            } catch (e: IOException) {
                runOnUiThread { showNavigationError(e.message ?: "خدمة البحث غير متاحة حالياً.") }
            } catch (e: JSONException) {
                runOnUiThread { showNavigationError("تعذّر قراءة نتائج البحث.") }
            }
        }
    }

    private fun requestRoute(place: OsmPlace) {
        val origin = currentLocation?.takeIf { isFreshLocation(it) }
        if (origin == null) {
            pendingDestinationSearch = true
            mapContent.showStatus("عم ننتظر موقعاً حديثاً من GPS السيارة…")
            startLocationUpdates()
            return
        }
        mapContent.showStatus("عم نحسب الطريق…")
        val start = origin.toGeoPoint()
        routingExecutor.execute {
            try {
                val route = OsmRoutingClient.route(start, place.point)
                runOnUiThread {
                    activeRoute = route
                    guidanceIndex = 0
                    mapContent.showRoute(route)
                    updateRouteGuidance(currentLocation)
                }
            } catch (e: IOException) {
                runOnUiThread { showNavigationError(e.message ?: "خدمة التوجيه غير متاحة حالياً.") }
            } catch (e: JSONException) {
                runOnUiThread { showNavigationError("تعذّر قراءة بيانات الطريق.") }
            }
        }
    }

    private fun showNavigationError(message: String) {
        activeRoute = null
        mapContent.showRouteError(message)
    }

    private fun hasFreshLocation(): Boolean = currentLocation?.let(::isFreshLocation) == true

    private fun isFreshLocation(location: Location): Boolean =
        System.currentTimeMillis() - location.time in 0..120_000L

    private fun updateRouteGuidance(location: Location?) {
        val route = activeRoute ?: return
        val steps = route.steps
        if (location == null || steps.isEmpty()) return

        while (guidanceIndex < steps.lastIndex) {
            val next = steps[guidanceIndex + 1].point.toLocation()
            if (location.distanceTo(next) > 45f) break
            guidanceIndex++
        }
        val step = steps[guidanceIndex]
        val remaining = if (guidanceIndex < steps.lastIndex) {
            location.distanceTo(steps[guidanceIndex + 1].point.toLocation())
        } else {
            null
        }
        mapContent.showGuidance(step.instruction, remaining)
    }

    private fun Location.toGeoPoint() = GeoPoint(latitude, longitude)

    private fun GeoPoint.toLocation() = Location("route").apply {
        latitude = this@toLocation.latitude
        longitude = this@toLocation.longitude
    }

    private fun Location.bearingIfAvailable(): Float? = if (hasBearing()) bearing else null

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
        micButton = Ui.button(this, "🎤 أمر صوتي") { startVoice() }
        micButton.setOnLongClickListener { askTypedCommand(); true }
        mediaCard.addView(micButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, 0, Ui.dp(this@MainActivity, 16), 0) })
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
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), AUDIO_PERMISSION_REQUEST)
            return
        }
        if (offline.isReady()) {
            listenOfflineVoice()
            return
        }
        voice.start()
    }

    private fun listenOfflineVoice() {
        micButton.isEnabled = false
        micButton.text = "جارٍ تجهيز الصوت…"
        offline.listen(
            onListening = { on ->
                micButton.isEnabled = true
                Ui.setOn(micButton, on)
                micButton.text = if (on) "أسمعك…" else "🎤 أمر صوتي"
            },
            onResult = { runCommand(it) },
            onError = {
                micButton.isEnabled = true
                micButton.text = "🎤 أمر صوتي"
                Toast.makeText(this, it, Toast.LENGTH_LONG).show()
            },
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
        if (offline.isReady()) {
            listenOfflineVoice()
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
        stopLocationUpdates()
        routingExecutor.shutdownNow()
        mapContent.onDestroy()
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
        if (useStockAc() && (cmd is Command.AcPower || cmd is Command.AcSet || cmd is Command.AcStep)) {
            openStockAc()
            Toast.makeText(this, "فتحت شاشة المكيف. التحكم بالصوت غير متاح بعد", Toast.LENGTH_LONG).show()
            refreshMedia()
            return
        }
        val msg: String = when (cmd) {
            is Command.AcPower -> {
                report(climate.setPower(cmd.on))
                climateCommandFeedback(if (cmd.on) "تشغيل المكيف" else "إطفاء المكيف")
            }
            is Command.AcSet -> {
                report(climate.setTemperature(Zone.DRIVER, cmd.tempC.coerceIn(ClimateController.MIN_TEMP_C, ClimateController.MAX_TEMP_C)))
                climateCommandFeedback("المكيف على ${cmd.tempC}°")
            }
            is Command.AcStep -> {
                stepDriver(cmd.delta)
                climateCommandFeedback("المكيف ${climate.getState().driverTempC}°")
            }
            Command.OpenMap -> { showMapContent(); "فتح الخريطة" }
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

    private fun climateCommandFeedback(successMessage: String): String =
        if (climate.isDemo) "تجريبي فقط؛ المكيّف الحقيقي لم يتغير" else successMessage

    // ---- Dock -------------------------------------------------------------------------

    private fun buildDock() {
        dock.removeAllViews()
        val size = Ui.dp(this, 56)
        val pm = packageManager
        contentToggle = Ui.button(this, if (showingMap) "التطبيقات" else "الخريطة") {
            toggleContentMode()
        }
        dock.addView(
            contentToggle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(0, 0, Ui.dp(this@MainActivity, 8), 0) },
        )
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
        dock.visibility = View.VISIBLE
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
