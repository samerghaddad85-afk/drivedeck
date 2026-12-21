package com.drivedeck.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceModeTest {

    @Test fun unknownOrMissingValueFallsBackToAuto() {
        assertEquals(VoiceMode.AUTO, VoiceMode.normalize(null))
        assertEquals(VoiceMode.AUTO, VoiceMode.normalize(""))
        assertEquals(VoiceMode.AUTO, VoiceMode.normalize("garbage"))
    }

    @Test fun knownValuesAreKept() {
        assertEquals(VoiceMode.OFFLINE, VoiceMode.normalize("offline"))
        assertEquals(VoiceMode.ONLINE, VoiceMode.normalize("online"))
    }

    @Test fun nextCyclesThroughAllModes() {
        assertEquals(VoiceMode.OFFLINE, VoiceMode.next(VoiceMode.AUTO))
        assertEquals(VoiceMode.ONLINE, VoiceMode.next(VoiceMode.OFFLINE))
        assertEquals(VoiceMode.AUTO, VoiceMode.next(VoiceMode.ONLINE))
    }

    @Test fun nextFromGarbageStartsFromAuto() =
        assertEquals(VoiceMode.OFFLINE, VoiceMode.next("garbage"))

    // Offline means no network at all: no Google speech, no cloud intent.
    @Test fun offlineUsesVoskOnly() {
        assertTrue(VoiceMode.allowsVosk(VoiceMode.OFFLINE))
        assertFalse(VoiceMode.allowsCloudIntent(VoiceMode.OFFLINE))
    }

    // Online means the system recogniser and cloud intent, but never the offline model.
    @Test fun onlineNeverUsesVosk() {
        assertFalse(VoiceMode.allowsVosk(VoiceMode.ONLINE))
        assertTrue(VoiceMode.allowsCloudIntent(VoiceMode.ONLINE))
    }

    @Test fun autoAllowsEverything() {
        assertTrue(VoiceMode.allowsVosk(VoiceMode.AUTO))
        assertTrue(VoiceMode.allowsCloudIntent(VoiceMode.AUTO))
    }

    @Test fun labelsAreDistinct() {
        val labels = listOf(VoiceMode.AUTO, VoiceMode.OFFLINE, VoiceMode.ONLINE).map { VoiceMode.label(it) }
        assertEquals(3, labels.toSet().size)
    }
}
