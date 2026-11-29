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
    fun launch(context: Context, prefs: DeckPrefs) {
        val pkg = prefs.mapPackage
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
        val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
        runCatching { context.startActivity(intent, options.toBundle()) }
            .onFailure { Toast.makeText(context, "تعذر فتح الخريطة", Toast.LENGTH_SHORT).show() }
    }
}
