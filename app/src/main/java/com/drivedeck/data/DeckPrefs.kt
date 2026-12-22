package com.drivedeck.data

import android.content.Context

/** Ids of the items that can sit in the top bar. */
object BarItem {
    const val CLOCK = "clock"
    const val OUTSIDE = "outside"
    const val AC = "ac"
    const val AC_PANEL = "acpanel"
    const val MAP = "map"
    const val SETTINGS = "settings"

    val ALL = listOf(CLOCK, OUTSIDE, AC, AC_PANEL, MAP, SETTINGS)

    fun label(id: String): String = when (id) {
        CLOCK -> "الساعة"
        OUTSIDE -> "حرارة الخارج"
        AC -> "أزرار المكيف"
        AC_PANEL -> "زر اللوحة العائمة"
        MAP -> "زر نافذة الخريطة"
        SETTINGS -> "زر الإعدادات"
        else -> id
    }
}

/** All user choices live here, so the launcher, settings screen and overlay share one source. */
class DeckPrefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("drivedeck", Context.MODE_PRIVATE)

    private fun list(key: String): List<String>? =
        sp.getString(key, null)?.split(",")?.filter { it.isNotBlank() }

    private fun put(key: String, value: List<String>) {
        sp.edit().putString(key, value.joinToString(",")).apply()
    }

    var columns: Int
        get() = sp.getInt("columns", 5).coerceIn(3, 8)
        set(v) = sp.edit().putInt("columns", v.coerceIn(3, 8)).apply()

    /** Order of every bar item, including disabled ones. New items from app updates are appended. */
    var barOrder: List<String>
        get() {
            val saved = list("barOrder") ?: emptyList()
            return saved.filter { it in BarItem.ALL }.distinct() +
                BarItem.ALL.filter { it !in saved }
        }
        set(v) = put("barOrder", v)

    /** Settings can never be disabled, otherwise the user could lock themselves out. */
    var barEnabled: Set<String>
        get() = (list("barEnabled") ?: BarItem.ALL).toSet() + BarItem.SETTINGS
        set(v) = put("barEnabled", v.toList())

    fun activeBar(): List<String> = barOrder.filter { it in barEnabled }

    var dock: List<String>
        get() = list("dock") ?: emptyList()
        set(v) = put("dock", v)

    /** Pins or unpins a package. Returns true when it is pinned afterwards. */
    fun toggleDock(packageName: String): Boolean {
        val current = dock
        return if (packageName in current) {
            dock = current - packageName
            false
        } else {
            dock = current + packageName
            true
        }
    }

    /** Width of the floating AC panel, as a percentage of screen width. */
    var panelPercent: Int
        get() = sp.getInt("panelPercent", 30).coerceIn(20, 60)
        set(v) = sp.edit().putInt("panelPercent", v.coerceIn(20, 60)).apply()

    /** Width of the map window, as a percentage of screen width. */
    var mapPercent: Int
        get() = sp.getInt("mapPercent", 45).coerceIn(25, 80)
        set(v) = sp.edit().putInt("mapPercent", v.coerceIn(25, 80)).apply()

    var mapPackage: String
        get() = sp.getString("mapPackage", "") ?: ""
        set(v) = sp.edit().putString("mapPackage", v).apply()

    /** Flattened component of the car's own climate screen, or blank when none was chosen. */
    var acScreen: String
        get() = sp.getString("acScreen", "") ?: ""
        set(v) = sp.edit().putString("acScreen", v).apply()

    var autoStartOverlay: Boolean
        get() = sp.getBoolean("autoStartOverlay", false)
        set(v) = sp.edit().putBoolean("autoStartOverlay", v).apply()

    /** Open the chosen map window when the launcher starts. Off by default. */
    var autoStartMap: Boolean
        get() = sp.getBoolean("autoStartMap", false)
        set(v) = sp.edit().putBoolean("autoStartMap", v).apply()

    /**
     * Send unrecognised command TEXT (never audio) to Google's Gemini API when online.
     * On by default. Needs the driver's own key below. Offline commands stay local.
     */
    var cloudFallback: Boolean
        get() = sp.getBoolean("cloudFallback", true)
        set(v) = sp.edit().putBoolean("cloudFallback", v).apply()

    /** Voice mode: auto, offline or online. See VoiceMode. */
    var voiceMode: String
        get() = com.drivedeck.voice.VoiceMode.normalize(sp.getString("voiceMode", null))
        set(v) = sp.edit().putString("voiceMode", com.drivedeck.voice.VoiceMode.normalize(v)).apply()

    /** The driver's own API key. Stored on this device only, never in the APK. */
    var cloudApiKey: String
        get() = sp.getString("cloudApiKey", "") ?: ""
        set(v) = sp.edit().putString("cloudApiKey", v.trim()).apply()
}
