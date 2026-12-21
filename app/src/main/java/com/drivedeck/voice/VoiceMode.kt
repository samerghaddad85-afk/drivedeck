package com.drivedeck.voice

/**
 * How the mic gets its words and its meaning.
 *
 * - AUTO: system recogniser first, offline Vosk when that fails, cloud intent when the
 *   parser does not understand (if the driver turned it on).
 * - OFFLINE: Vosk only. No network at all, so no cloud intent either.
 * - ONLINE: system recogniser only, plus cloud intent. The offline model is never used.
 *
 * Pure Kotlin, so the rules are unit-tested on the JVM.
 */
object VoiceMode {
    const val AUTO = "auto"
    const val OFFLINE = "offline"
    const val ONLINE = "online"

    private val ORDER = listOf(AUTO, OFFLINE, ONLINE)

    fun normalize(stored: String?): String =
        if (stored != null && stored in ORDER) stored else AUTO

    fun next(current: String): String {
        val i = ORDER.indexOf(normalize(current))
        return ORDER[(i + 1) % ORDER.size]
    }

    fun label(mode: String): String = when (normalize(mode)) {
        OFFLINE -> "دون إنترنت فقط"
        ONLINE -> "إنترنت فقط"
        else -> "تلقائي (إنترنت ثم دون إنترنت)"
    }

    /** The offline Arabic model may be used. */
    fun allowsVosk(mode: String): Boolean = normalize(mode) != ONLINE

    /** Text may be sent to the cloud for intent. Offline mode never sends anything. */
    fun allowsCloudIntent(mode: String): Boolean = normalize(mode) != OFFLINE
}
