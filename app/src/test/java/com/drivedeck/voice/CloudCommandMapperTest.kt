package com.drivedeck.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudCommandMapperTest {

    private fun reply(json: String) = CloudCommandMapper.parseReply(json)

    @Test fun mediaNext() = assertEquals(Command.MediaNext, reply("""{"action":"media_next"}"""))
    @Test fun mediaPrevious() = assertEquals(Command.MediaPrevious, reply("""{"action":"media_previous"}"""))
    @Test fun playPause() = assertEquals(Command.MediaPlayPause, reply("""{"action":"media_playpause"}"""))
    @Test fun openMap() = assertEquals(Command.OpenMap, reply("""{"action":"open_map"}"""))
    @Test fun togglePanel() = assertEquals(Command.TogglePanel, reply("""{"action":"toggle_panel"}"""))

    @Test fun openApp() =
        assertEquals(Command.OpenApp("واتساب"), reply("""{"action":"open_app","app":"واتساب"}"""))

    @Test fun openAppWithoutNameIsRejected() =
        assertNull(reply("""{"action":"open_app"}"""))

    @Test fun openAppWithBlankNameIsRejected() =
        assertNull(reply("""{"action":"open_app","app":"   "}"""))

    @Test fun openAppWithOverlongNameIsRejected() =
        assertNull(reply("""{"action":"open_app","app":"${"ا".repeat(60)}"}"""))

    @Test fun unknownActionIsRejected() =
        assertNull(reply("""{"action":"delete_all_files"}"""))

    @Test fun climateIsNeverPickedByCloud() {
        // The cloud must not drive the car's climate, even if the model asks for it.
        assertNull(reply("""{"action":"ac_power","on":true}"""))
        assertNull(reply("""{"action":"ac_set","temp":22}"""))
        assertNull(reply("""{"action":"ac_step","delta":1}"""))
    }

    @Test fun nullActionMeansNoMatch() = assertNull(reply("""{"action":null}"""))

    @Test fun malformedJsonIsRejected() = assertNull(reply("not json"))

    @Test fun envelopeIsUnwrapped() {
        val raw = """{"candidates":[{"content":{"parts":[{"text":"{\"action\":\"media_next\"}"}]}}]}"""
        assertEquals("{\"action\":\"media_next\"}", CloudCommandMapper.parseEnvelope(raw))
    }

    @Test fun envelopeWithoutCandidatesIsNull() =
        assertNull(CloudCommandMapper.parseEnvelope("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))

    @Test fun requestCarriesTextAsDataOnly() {
        val body = CloudCommandMapper.buildRequest("شغل الموسيقى")
        assertTrue(body.contains("شغل الموسيقى"))
        // Whitelist is listed, so the model knows the only valid answers.
        assertTrue(body.contains("media_next"))
        assertFalse(body.contains("ac_power"))
    }

    @Test fun requestTextIsCapped() {
        val long = "ا".repeat(5000)
        val body = CloudCommandMapper.buildRequest(long)
        assertTrue(body.length < 2000)
    }
}
