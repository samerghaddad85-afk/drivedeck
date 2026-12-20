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

    private fun sessions(): List<MediaController> = try {
        manager.getActiveSessions(listener)
    } catch (e: SecurityException) {
        emptyList()
    }

    /** The playing session first; among equals, one that can name its song. */
    private fun controller(): MediaController? = sessions().sortedWith(
        compareByDescending<MediaController> { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            .thenByDescending { titleOf(it.metadata) != null },
    ).firstOrNull()

    /** Players differ in which metadata field they fill. */
    private fun titleOf(m: MediaMetadata?): String? {
        if (m == null) return null
        return listOf(
            m.getText(MediaMetadata.METADATA_KEY_TITLE),
            m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            m.description?.title,
        ).firstOrNull { !it.isNullOrBlank() }?.toString()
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
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val title = titleOf(m)
        if (title != null) {
            val artist = m?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
            return Track(title, artist, playing, c.packageName)
        }
        val (noteTitle, noteText) = MusicListener.mediaText(c.packageName)
            ?: ((if (playing) "تشغيل الآن" else "متوقف مؤقتاً") to "المشغل لا يرسل اسم الأغنية")
        return Track(noteTitle, noteText, playing, c.packageName)
    }

    /** One line per media session, for the diagnostics screen. */
    fun describeSessions(): List<String> = sessions().map { c ->
        val keys = c.metadata?.keySet()?.joinToString { it.substringAfterLast('.') } ?: "لا يوجد"
        "${c.packageName} | حالة ${c.playbackState?.state} | عنوان: ${titleOf(c.metadata) ?: "فارغ"} | " +
            "إشعار: ${MusicListener.mediaText(c.packageName)?.first ?: "فارغ"} | حقول: $keys"
    }

    fun playPause() {
        val c = controller() ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun next() { controller()?.transportControls?.skipToNext() }
    fun previous() { controller()?.transportControls?.skipToPrevious() }
}
