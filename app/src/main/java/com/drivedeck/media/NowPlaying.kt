package com.drivedeck.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState

data class Track(
    val title: String,
    val artist: String,
    val playing: Boolean,
    val packageName: String,
)

/** Reads the current song from the active media session (any player app). */
class NowPlaying(private val ctx: Context) {

    private val manager = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listener = ComponentName(ctx, MusicListener::class.java)

    /** False when the user has not yet enabled notification access for DriveDeck. */
    fun hasAccess(): Boolean = try {
        manager.getActiveSessions(listener); true
    } catch (e: SecurityException) {
        false
    }

    private fun controller(): MediaController? = try {
        val all = manager.getActiveSessions(listener)
        all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull()
    } catch (e: SecurityException) {
        null
    }

    fun current(): Track? {
        val c = controller() ?: return null
        val m = c.metadata ?: return null
        val title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
        val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        return Track(title, artist, c.playbackState?.state == PlaybackState.STATE_PLAYING, c.packageName)
    }

    fun playPause() {
        val c = controller() ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun next() { controller()?.transportControls?.skipToNext() }
    fun previous() { controller()?.transportControls?.skipToPrevious() }
}
