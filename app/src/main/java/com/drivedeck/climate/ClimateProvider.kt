package com.drivedeck.climate

import android.content.Context

/** One shared controller for the launcher and the floating panel. */
object ClimateProvider {
    @Volatile
    private var instance: ClimateController? = null

    fun get(context: Context): ClimateController {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: run {
                val vehicle = VehicleClimateController(context.applicationContext)
                val chosen: ClimateController =
                    if (vehicle.isAvailable) vehicle else DemoClimateController()
                instance = chosen
                chosen
            }
        }
    }
}
