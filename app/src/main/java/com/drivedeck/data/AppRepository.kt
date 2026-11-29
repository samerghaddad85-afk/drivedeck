package com.drivedeck.data

import android.content.Intent
import android.content.pm.PackageManager

data class AppEntry(val label: String, val packageName: String)

object AppRepository {
    /** Every launchable app except the launcher itself, sorted by name. */
    fun load(pm: PackageManager, selfPackage: String): List<AppEntry> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(query, 0)
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.packageName != selfPackage }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}
