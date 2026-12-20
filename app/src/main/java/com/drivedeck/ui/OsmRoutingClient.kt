package com.drivedeck.ui

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class GeoPoint(val latitude: Double, val longitude: Double)

data class OsmPlace(val name: String, val point: GeoPoint)

data class NavigationStep(
    val instruction: String,
    val point: GeoPoint,
)

data class DrivingRoute(
    val geometry: String,
    val points: List<GeoPoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<NavigationStep>,
)

object OsmRoutingClient {
    private const val USER_AGENT =
        "DriveDeck/0.4.0 (https://github.com/samerghaddad85-afk/drivedeck)"
    private const val GEOCODING_URL = "https://nominatim.openstreetmap.org/search"
    private const val ROUTING_URL = "https://router.project-osrm.org/route/v1/driving"
    private var lastSearchAtMs = 0L

    @Synchronized
    @Throws(IOException::class, JSONException::class)
    fun searchPlaces(query: String): List<OsmPlace> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) throw IOException("اكتب اسم الوجهة أولاً")

        val waitMs = 1_000L - (System.currentTimeMillis() - lastSearchAtMs)
        if (waitMs > 0) throw IOException("انتظر لحظة قبل البحث مرة ثانية")
        lastSearchAtMs = System.currentTimeMillis()

        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        val response = JSONArray(getBody("$GEOCODING_URL?format=jsonv2&limit=5&accept-language=ar,en&q=$encoded"))
        val results = ArrayList<OsmPlace>()
        for (i in 0 until response.length()) {
            val item = response.getJSONObject(i)
            val latitude = item.optString("lat").toDoubleOrNull() ?: continue
            val longitude = item.optString("lon").toDoubleOrNull() ?: continue
            val name = item.optString("display_name").ifBlank { trimmed }
            results += OsmPlace(name, GeoPoint(latitude, longitude))
        }
        return results
    }

    @Throws(IOException::class, JSONException::class)
    fun route(from: GeoPoint, to: GeoPoint): DrivingRoute {
        val coordinates = String.format(
            Locale.US,
            "%.6f,%.6f;%.6f,%.6f",
            from.longitude,
            from.latitude,
            to.longitude,
            to.latitude,
        )
        val response = JSONObject(getBody(
            "$ROUTING_URL/$coordinates?overview=full&geometries=geojson&steps=true",
        ))
        if (response.optString("code") != "Ok") {
            throw IOException("ما لقيت طريقاً بين الموقع والوجهة")
        }
        val route = response.getJSONArray("routes").optJSONObject(0)
            ?: throw IOException("خدمة التوجيه ما رجّعت طريقاً")
        val geometry = route.getJSONObject("geometry")
        val coordinatesArray = geometry.getJSONArray("coordinates")
        val points = ArrayList<GeoPoint>(coordinatesArray.length())
        for (i in 0 until coordinatesArray.length()) {
            val pair = coordinatesArray.getJSONArray(i)
            points += GeoPoint(pair.getDouble(1), pair.getDouble(0))
        }
        if (points.size < 2) throw IOException("بيانات الطريق غير مكتملة")

        val steps = ArrayList<NavigationStep>()
        val legs = route.getJSONArray("legs")
        val leg = legs.optJSONObject(0)
        val stepArray = leg?.optJSONArray("steps")
        if (stepArray != null) {
            for (i in 0 until stepArray.length()) {
                val step = stepArray.getJSONObject(i)
                val maneuver = step.getJSONObject("maneuver")
                val location = maneuver.getJSONArray("location")
                val name = step.optString("name")
                steps += NavigationStep(
                    instructionFor(
                        maneuver.optString("type"),
                        maneuver.optString("modifier"),
                        name,
                    ),
                    GeoPoint(location.getDouble(1), location.getDouble(0)),
                )
            }
        }

        return DrivingRoute(
            geometry = geometry.toString(),
            points = points,
            distanceMeters = route.getDouble("distance"),
            durationSeconds = route.getDouble("duration"),
            steps = steps,
        )
    }

    internal fun instructionFor(type: String, modifier: String, roadName: String): String {
        val direction = when (modifier) {
            "left" -> "يساراً"
            "right" -> "يميناً"
            "slight left" -> "إلى اليسار قليلاً"
            "slight right" -> "إلى اليمين قليلاً"
            "sharp left" -> "إلى اليسار بشدة"
            "sharp right" -> "إلى اليمين بشدة"
            "uturn" -> "انعطافاً للخلف"
            "straight" -> "للأمام"
            else -> ""
        }
        val action = when (type) {
            "depart" -> "ابدأ السير"
            "arrive" -> "وصلت إلى وجهتك"
            "turn", "end of road", "fork", "on ramp", "off ramp" ->
                if (direction.isBlank()) "تابع حسب الطريق" else "انعطف $direction"
            "roundabout", "rotary" -> "ادخل الدوار"
            "merge" -> "اندمج مع الطريق"
            "continue", "new name" -> "تابع"
            "use lane" -> "التزم بالمسار المناسب"
            else -> "تابع"
        }
        return if (roadName.isBlank() || type == "arrive") action else "$action باتجاه $roadName"
    }

    private fun getBody(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 12_000
        connection.readTimeout = 18_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("خدمة الخرائط أعادت خطأ HTTP $code")
            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            return body
        } finally {
            connection.disconnect()
        }
    }
}
