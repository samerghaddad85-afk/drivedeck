package com.drivedeck.climate

/**
 * In-memory simulator. It lets you build, run and test the whole UI on a phone or emulator
 * without a car. State resets when the process dies.
 */
class DemoClimateController : ClimateController {
    override val isDemo = true
    override val isAvailable = true

    private var power = false
    private var driver = 22
    private var passenger = 22
    private var fan = 2
    private var recirc = false
    private var auto = true

    override fun getState() = ClimateState(
        powerOn = power,
        driverTempC = driver,
        passengerTempC = passenger,
        fanLevel = fan,
        outsideTempC = 27,
        recirculation = recirc,
        auto = auto,
    )

    override fun setPower(on: Boolean): Boolean {
        power = on
        return true
    }

    override fun setTemperature(zone: Zone, celsius: Int): Boolean {
        val t = celsius.coerceIn(ClimateController.MIN_TEMP_C, ClimateController.MAX_TEMP_C)
        if (zone == Zone.DRIVER) driver = t else passenger = t
        return true
    }

    override fun setFanLevel(level: Int): Boolean {
        fan = level.coerceIn(0, ClimateController.MAX_FAN)
        return true
    }

    override fun setRecirculation(on: Boolean): Boolean {
        recirc = on
        return true
    }

    override fun setAuto(on: Boolean): Boolean {
        auto = on
        return true
    }
}
