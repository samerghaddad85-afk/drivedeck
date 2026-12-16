package com.drivedeck.ui

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.widget.Toast
import com.drivedeck.data.DeckPrefs

/**
 * Opens the chosen map app in a window pinned to the bottom-right corner.
 *
 * Android only honours the window bounds when the system allows resizable or freeform
 * windows. On a head unit that does not, the map opens full screen instead. Test it on
 * the car early.
 */
object MapWindow {
    /** Map apps we know, in the order we try them when the user has not picked one. */
    private val KNOWN = listOf(
        "com.mapswithme.maps.pro", "com.mapswithme.maps", // MAPS.ME
        "app.organicmaps", "net.osmand.plus", "net.osmand",
        "com.google.android.apps.maps", "com.waze", "ru.yandex.yandexmaps",
    )

    /** The map app to open: the user's choice, otherwise the first known one that is installed. */
    fun resolvePackage(context: Context, prefs: DeckPrefs): String {
        if (prefs.mapPackage.isNotBlank()) return prefs.mapPackage
        val pm = context.packageManager
        return KNOWN.firstOrNull { pm.getLaunchIntentForPackage(it) != null } ?: ""
    }

    fun launch(context: Context, prefs: DeckPrefs) {
        val pkg = resolvePackage(context, prefs)
        val intent = if (pkg.isBlank()) null else context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            Toast.makeText(context, "اختر تطبيق الخريطة من الإعدادات أولاً", Toast.LENGTH_LONG).show()
            return
        }
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels * prefs.mapPercent / 100
        val h = w * 3 / 4
        val margin = Ui.dp(context, 16)
        val bounds = Rect(dm.widthPixels - w - margin, dm.heightPixels - h - margin, dm.widthPixels - margin, dm.heightPixels - margin)

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // If the head unit is already in split screen, put the map beside the launcher.
        // Without split screen this flag does nothing.
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
        requestFreeform(options)
        runCatching { context.startActivity(intent, options.toBundle()) }
            .onFailure { Toast.makeText(context, "تعذر فتح الخريطة", Toast.LENGTH_SHORT).show() }
    }

    /**
     * Asks for a freeform window (windowing mode 5). The setter is hidden in the public SDK, so it is
     * called by reflection; if the system refuses it, the map simply opens the normal way.
     */
    private fun requestFreeform(options: ActivityOptions) {
        runCatching {
            ActivityOptions::class.java
                .getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                .invoke(options, 5)
        }
    }
}
