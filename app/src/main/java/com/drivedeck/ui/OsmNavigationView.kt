package com.drivedeck.ui

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource

class OsmNavigationView(
    context: Context,
    private val onSearch: () -> Unit,
    private val onLocate: () -> Unit,
) : FrameLayout(context) {

    private val mapView: MapView
    private val status = Ui.label(context, LOADING_MESSAGE, 14f)
    private val routeInfo = Ui.label(context, "", 13f, Ui.TEXT)
    private val guidance = Ui.label(context, "اضغط «وجهة» للبحث عن مكان", 17f)
    private var map: MapLibreMap? = null
    private var userLocation: GeoJsonSource? = null
    private var routeLine: GeoJsonSource? = null
    private var destination: GeoJsonSource? = null
    private var routeActive = false
    private var firstLocation = true
    private var pendingRoute: DrivingRoute? = null

    init {
        MapLibre.getInstance(context.applicationContext)
        mapView = MapView(context)
        addView(mapView, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.button(context, "وجهة") { onSearch() })
            addView(Ui.button(context, "موقعي") { onLocate() })
        }
        addView(
            controls,
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(Ui.dp(context, 12), Ui.dp(context, 12), Ui.dp(context, 12), 0)
            },
        )

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.card(context)
            setPadding(Ui.dp(context, 14), Ui.dp(context, 8), Ui.dp(context, 14), Ui.dp(context, 8))
            addView(routeInfo)
            addView(guidance)
            addView(
                Ui.label(context, "© OpenStreetMap contributors · © CARTO", 11f, Ui.MUTED),
            )
        }
        addView(
            footer,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM
                setMargins(Ui.dp(context, 12), 0, Ui.dp(context, 12), Ui.dp(context, 12))
            },
        )

        addView(
            status.apply {
                background = Ui.card(context)
                setPadding(Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 8))
            },
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        mapView.addOnDidFailLoadingMapListener {
            showStatus("تعذّر تحميل الخريطة. تحقق من اتصال الإنترنت.")
        }
    }

    fun onCreate(savedInstanceState: Bundle?) {
        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { readyMap ->
            map = readyMap
            readyMap.setStyle(Style.Builder().fromJson(OSM_STYLE)) { style ->
                val locationSource = GeoJsonSource(USER_SOURCE, EMPTY_FEATURE)
                val routeSource = GeoJsonSource(ROUTE_SOURCE, EMPTY_FEATURE)
                val destinationSource = GeoJsonSource(DESTINATION_SOURCE, EMPTY_FEATURE)
                userLocation = locationSource
                routeLine = routeSource
                destination = destinationSource
                style.addSource(locationSource)
                style.addSource(routeSource)
                style.addSource(destinationSource)
                style.addLayer(
                    LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                        lineColor("#147DFF"),
                        lineWidth(6f),
                    ),
                )
                style.addLayer(
                    CircleLayer(DESTINATION_LAYER, DESTINATION_SOURCE).withProperties(
                        circleColor("#F44336"),
                        circleRadius(8f),
                    ),
                )
                style.addLayer(
                    CircleLayer(USER_LAYER, USER_SOURCE).withProperties(
                        circleColor("#00AEEF"),
                        circleRadius(7f),
                    ),
                )
                readyMap.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(LatLng(34.8021, 38.9968), 5.2),
                )
                if (status.text == LOADING_MESSAGE) showStatus("")
                pendingRoute?.let { route ->
                    pendingRoute = null
                    showRoute(route)
                }
            }
        }
    }

    fun onSaveInstanceState(outState: Bundle) = mapView.onSaveInstanceState(outState)
    fun onStart() = mapView.onStart()
    fun onResume() = mapView.onResume()
    fun onPause() = mapView.onPause()
    fun onStop() = mapView.onStop()
    fun onDestroy() = mapView.onDestroy()
    fun onLowMemory() = mapView.onLowMemory()

    fun updateLocation(point: GeoPoint, bearing: Float?, follow: Boolean) {
        userLocation?.setGeoJson(pointFeature(point))
        val readyMap = map ?: return
        if (firstLocation || (follow && routeActive)) {
            val camera = org.maplibre.android.camera.CameraPosition.Builder()
                .target(LatLng(point.latitude, point.longitude))
                .zoom(if (routeActive) 16.0 else 14.0)
                .bearing(bearing?.toDouble() ?: readyMap.cameraPosition.bearing)
                .tilt(if (routeActive) 35.0 else 0.0)
                .build()
            readyMap.animateCamera(CameraUpdateFactory.newCameraPosition(camera), 600)
            firstLocation = false
        }
    }

    fun showRoute(route: DrivingRoute) {
        val source = routeLine
        val target = destination
        val readyMap = map
        if (source == null || target == null || readyMap == null) {
            pendingRoute = route
            showStatus("الخريطة لسه عم تجهز. جرّب بعد لحظات.")
            return
        }
        val geometry = JSONObject(route.geometry)
        source.setGeoJson(
            JSONObject()
                .put("type", "Feature")
                .put("geometry", geometry)
                .put("properties", JSONObject())
                .toString(),
        )
        val lastPoint = route.points.last()
        target.setGeoJson(pointFeature(lastPoint))
        val bounds = LatLngBounds.Builder()
        route.points.forEach { bounds.include(LatLng(it.latitude, it.longitude)) }
        readyMap.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds.build(), Ui.dp(context, 72)),
            800,
        )
        routeActive = true
        firstLocation = false
        routeInfo.text = "المسافة ${formatDistance(route.distanceMeters)} · الوقت ${formatDuration(route.durationSeconds)}"
        guidance.text = route.steps.firstOrNull()?.instruction ?: "اتبع الخط الأزرق إلى الوجهة"
        showStatus("")
    }

    fun showGuidance(instruction: String, distanceMeters: Float?) {
        guidance.text = if (distanceMeters == null) {
            instruction
        } else {
            "$instruction · بعد ${formatDistance(distanceMeters.toDouble())}"
        }
    }

    fun showRouteError(message: String) {
        routeActive = false
        pendingRoute = null
        routeLine?.setGeoJson(EMPTY_FEATURE)
        destination?.setGeoJson(EMPTY_FEATURE)
        routeInfo.text = ""
        guidance.text = "اضغط «وجهة» للبحث عن مكان"
        showStatus(message)
    }

    fun showStatus(message: String) {
        status.text = message
        status.visibility = if (message.isBlank()) GONE else VISIBLE
    }

    fun recenter(point: GeoPoint, bearing: Float?) {
        firstLocation = true
        updateLocation(point, bearing, follow = true)
    }

    private fun formatDistance(meters: Double): String =
        if (meters >= 1_000) String.format("%.1f كم", meters / 1_000) else "${meters.toInt()} م"

    private fun formatDuration(seconds: Double): String {
        val minutes = (seconds / 60).toInt().coerceAtLeast(1)
        val hours = minutes / 60
        return if (hours > 0) "$hours س ${minutes % 60} د" else "$minutes د"
    }

    private fun pointFeature(point: GeoPoint): String =
        """{"type":"Feature","geometry":{"type":"Point","coordinates":[${point.longitude},${point.latitude}]},"properties":{}}"""

    companion object {
        private const val USER_SOURCE = "drive-user-source"
        private const val ROUTE_SOURCE = "drive-route-source"
        private const val DESTINATION_SOURCE = "drive-destination-source"
        private const val USER_LAYER = "drive-user-layer"
        private const val ROUTE_LAYER = "drive-route-layer"
        private const val DESTINATION_LAYER = "drive-destination-layer"
        private const val EMPTY_FEATURE =
            """{"type":"FeatureCollection","features":[]}"""
        private const val LOADING_MESSAGE = "جارٍ تحميل خريطة OpenStreetMap…"
        internal const val OSM_STYLE =
            """{"version":8,"sources":{"osm":{"type":"raster","tiles":["https://basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png"],"tileSize":256,"attribution":"© OpenStreetMap contributors © CARTO"}},"layers":[{"id":"osm-raster","type":"raster","source":"osm","minzoom":0,"maxzoom":19}]}"""
    }
}
