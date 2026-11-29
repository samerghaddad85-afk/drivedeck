package com.drivedeck.climate

enum class Zone { DRIVER, PASSENGER }

data class ClimateState(
    val powerOn: Boolean,
    val driverTempC: Int,
    val passengerTempC: Int,
    val fanLevel: Int,
    /** Null when the car does not report an outside temperature. */
    val outsideTempC: Int?,
    val recirculation: Boolean,
    val auto: Boolean,
)

/**
 * The only door between the UI and the car's climate system.
 *
 * Every setter returns true when the car accepted the command. The UI shows a message
 * on false, so a controller never has to throw.
 */
interface ClimateController {
    /** True for the built-in simulator, false for a real vehicle controller. */
    val isDemo: Boolean

    /** False when the controller could not reach a climate service on this device. */
    val isAvailable: Boolean

    fun getState(): ClimateState
    fun setPower(on: Boolean): Boolean
    fun setTemperature(zone: Zone, celsius: Int): Boolean
    fun setFanLevel(level: Int): Boolean
    fun setRecirculation(on: Boolean): Boolean
    fun setAuto(on: Boolean): Boolean

    companion object {
        const val MIN_TEMP_C = 17
        const val MAX_TEMP_C = 33
        const val MAX_FAN = 7
    }
}
