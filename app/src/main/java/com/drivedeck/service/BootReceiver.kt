package com.drivedeck.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.drivedeck.data.DeckPrefs

/** Brings the floating panel back after a restart, if the user turned that on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!DeckPrefs(context).autoStartOverlay) return
        if (!Settings.canDrawOverlays(context)) return
        context.startForegroundService(Intent(context, OverlayService::class.java))
    }
}
