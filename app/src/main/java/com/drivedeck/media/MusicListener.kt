package com.drivedeck.media

import android.service.notification.NotificationListenerService

/**
 * Empty on purpose. Android only lets an app read the active media sessions
 * when it has an enabled notification listener, so this class is the key.
 */
class MusicListener : NotificationListenerService()
