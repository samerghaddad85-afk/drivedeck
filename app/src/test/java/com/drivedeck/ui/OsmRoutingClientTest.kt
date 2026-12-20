package com.drivedeck.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OsmRoutingClientTest {
    @Test
    fun translatesTurnInstructionAndRoadName() {
        assertEquals(
            "انعطف يساراً باتجاه شارع الثورة",
            OsmRoutingClient.instructionFor("turn", "left", "شارع الثورة"),
        )
    }

    @Test
    fun arrivalInstructionDoesNotRepeatRoadName() {
        assertEquals(
            "وصلت إلى وجهتك",
            OsmRoutingClient.instructionFor("arrive", "", "شارع الثورة"),
        )
    }
}
