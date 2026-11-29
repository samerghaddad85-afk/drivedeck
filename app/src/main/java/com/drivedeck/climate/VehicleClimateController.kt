package com.drivedeck.climate

import android.content.Context

/**
 * Your hook into the real car. It ships empty on purpose.
 *
 * To wire it up:
 *  1. Get a handle to the climate service your head unit exposes to ordinary apps.
 *  2. Set [isAvailable] to true only when that handle works, so the app falls back to demo
 *     mode everywhere else.
 *  3. Map each method below to the matching call and return true when the car accepts it.
 *
 * The manifest already declares the climate permissions. If the system refuses a call even
 * with those declared, that is the vendor's restriction. This project does not work around
 * permission checks, so handle the refusal by returning false and the UI will tell the driver.
 */
class VehicleClimateController(@Suppress("unused") private val context: Context) : ClimateController {
    override val isDemo = false

    // TODO: return true once a real climate service is connected.
    override val isAvailable = false

    // TODO: read the real state.
    override fun getState() = ClimateState(
        powerOn = false,
        driverTempC = 22,
        passengerTempC = 22,
        fanLevel = 0,
        outsideTempC = null,
        recirculation = false,
        auto = true,
    )

    // TODO: each setter below should call the car and return whether it accepted the command.
    override fun setPower(on: Boolean) = false
    override fun setTemperature(zone: Zone, celsius: Int) = false
    override fun setFanLevel(level: Int) = false
    override fun setRecirculation(on: Boolean) = false
    override fun setAuto(on: Boolean) = false
}
