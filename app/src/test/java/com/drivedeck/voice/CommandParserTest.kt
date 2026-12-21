package com.drivedeck.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandParserTest {
    private fun p(s: String) = CommandParser.parse(s)

    @Test fun acOn() = assertEquals(Command.AcPower(true), p("شغل المكيف"))
    @Test fun acOff() = assertEquals(Command.AcPower(false), p("اطفي المكيف"))
    @Test fun acUp() = assertEquals(Command.AcStep(1), p("ارفع المكيف"))
    @Test fun acDown() = assertEquals(Command.AcStep(-1), p("خفض التكييف"))
    @Test fun acDigits() = assertEquals(Command.AcSet(22), p("خلي المكيف على 22"))
    @Test fun acArabicDigits() = assertEquals(Command.AcSet(24), p("المكيف ٢٤"))
    @Test fun acWords() = assertEquals(Command.AcSet(25), p("ضبط المكيف على خمسة وعشرين"))
    @Test fun acTeens() = assertEquals(Command.AcSet(18), p("المكيف ثمانية عشر"))
    @Test fun map() = assertEquals(Command.OpenMap, p("افتح الخريطة"))
    @Test fun next() = assertEquals(Command.MediaNext, p("الأغنية التالية"))
    @Test fun app() = assertEquals(Command.OpenApp("اعدادات"), p("افتح الإعدادات"))
    @Test fun unknown() = assertEquals(Command.Unknown, p("كيف حالك"))
    @Test fun diacritics() = assertEquals(Command.AcPower(true), p("شَغِّل المُكَيِّف"))
    @Test fun aliasSettings() = assertEquals(true, CommandParser.appTokens("اعدادات").contains("settings"))
    @Test fun aliasWhatsapp() = assertEquals(true, CommandParser.appTokens("واتساب").contains("whatsapp"))
    @Test fun dialectOff() = assertEquals(Command.AcPower(false), p("طفي المكيف"))
    @Test fun dialectCooler() = assertEquals(Command.AcStep(-1), p("برد المكيف شوي"))
    @Test fun nBest() = assertEquals(Command.AcPower(true), CommandParser.parseBest(listOf("شغل المقيف", "شغل المكيف")) { false }.first)

    // "ac" inside another word must not switch the A/C on. Found in review: "backup" matched "ac".
    @Test fun openAppWithAcInsideWordIsNotAc() = assertEquals(Command.OpenApp("backup"), p("افتح backup"))
    @Test fun openAppWithAcLetterInsideLatinIsNotAc() = assertEquals(Command.OpenApp("pacman"), p("افتح pacman"))
    @Test fun openArabicNameWithAsyllableIsNotAc() = assertEquals(Command.OpenApp("اسيوط"), p("افتح اسيوط"))
    @Test fun standaloneAcStillWorks() = assertEquals(Command.AcPower(true), p("افتح ac"))
}
