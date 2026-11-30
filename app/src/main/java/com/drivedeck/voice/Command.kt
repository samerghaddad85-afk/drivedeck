package com.drivedeck.voice

/** What the driver asked for, independent of how it was recognised. */
sealed class Command {
    data class AcPower(val on: Boolean) : Command()
    data class AcSet(val tempC: Int) : Command()
    data class AcStep(val delta: Int) : Command()
    object OpenMap : Command()
    object TogglePanel : Command()
    object MediaNext : Command()
    object MediaPrevious : Command()
    object MediaPlayPause : Command()
    data class OpenApp(val name: String) : Command()
    object Unknown : Command()
}
