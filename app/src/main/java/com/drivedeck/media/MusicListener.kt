package com.drivedeck.media

import android.app.Notification
import android.service.notification.NotificationListenerService

/**
 * An enabled notification listener is the key to the active media sessions. It is also the
 * backup source of the song name for players that leave the session metadata empty.
 */
class MusicListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    /** Title and text of the player's media notification, or null. Other notifications are not read. */
    private fun mediaTextOf(packageName: String): Pair<String, String>? = runCatching {
        activeNotifications
            .filter { it.packageName == packageName }
            .map { it.notification.extras }
            .firstOrNull { it.containsKey(Notification.EXTRA_MEDIA_SESSION) }
            ?.let { e ->
                val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                if (title.isNullOrBlank()) null
                else title to (e.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: "")
            }
    }.getOrNull()

    companion object {
        @Volatile
        private var instance: MusicListener? = null

        fun mediaText(packageName: String): Pair<String, String>? = instance?.mediaTextOf(packageName)
    }
}
