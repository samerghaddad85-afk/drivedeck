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

    /**
     * The song for the media card. Many head units and players fill only some metadata keys,
     * so the title falls back through the display fields and finally to the player's app name.
     * A session with no metadata at all still shows the player, so the card never says "no music"
     * while something is playing.
     */
    fun current(): Track? {
        val c = controller() ?: return null
        val m = c.metadata
        val title = m?.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: appLabel(c.packageName)
        val artist = m?.text(
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
        ) ?: ""
        return Track(title, artist, c.playbackState?.state == PlaybackState.STATE_PLAYING, c.packageName)
    }

    private fun MediaMetadata.text(vararg keys: String): String? =
        keys.asSequence().mapNotNull { getString(it) }.firstOrNull { it.isNotBlank() }

    private fun appLabel(pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    fun playPause() {
        val c = controller() ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun next() { controller()?.transportControls?.skipToNext() }
    fun previous() { controller()?.transportControls?.skipToPrevious() }
}
