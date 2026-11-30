package com.drivedeck.voice

/** Turns a spoken Arabic sentence into a [Command]. Pure Kotlin, so it is unit-testable. */
object CommandParser {

    fun normalize(input: String): String {
        val sb = StringBuilder()
        for (ch in input.trim()) {
            when {
                ch in 'ً'..'ْ' || ch == 'ـ' -> {}          // diacritics, tatweel
                ch in "أإآ" -> sb.append('ا')
                ch == 'ة' -> sb.append('ه')
                ch == 'ى' -> sb.append('ي')
                ch in '٠'..'٩' -> sb.append('0' + (ch - '٠')) // Arabic-Indic digits
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").lowercase()
    }

    private val units = mapOf(
        "واحد" to 1, "احد" to 1, "اثنين" to 2, "اثنان" to 2, "اتنين" to 2, "ثلاثه" to 3, "تلاته" to 3,
        "اربعه" to 4, "خمسه" to 5, "سته" to 6, "سبعه" to 7, "ثمانيه" to 8,
        "تمانيه" to 8, "تسعه" to 9, "عشره" to 10, "عشر" to 10, "عشرين" to 20, "ثلاثين" to 30, "تلاتين" to 30,
    )

    /** Finds a temperature either as digits or as Arabic number words. */
    fun temperature(text: String): Int? {
        Regex("\\d{2}").find(text)?.let { return it.value.toInt() }
        var sum = 0
        var found = false
        for (raw in text.split(" ")) {
            val w = if (raw.startsWith("و") && raw.length > 2) raw.substring(1) else raw
            val v = units[w] ?: continue
            sum += v
            found = true
        }
        return if (found) sum else null
    }

    private fun any(t: String, vararg words: String) = words.any { t.contains(it) }

    fun parse(raw: String): Command {
        val t = normalize(raw)
        if (t.isEmpty()) return Command.Unknown

        if (any(t, "مكيف", "تكييف", "التكييف", "اسي", "ac")) {
            val temp = temperature(t)
            return when {
                any(t, "اطفي", "اطفئ", "سكر", "اغلق", "وقف", "ايقاف", "اوقف") -> Command.AcPower(false)
                any(t, "ارفع", "زيد", "زود", "اعلي", "اكثر", "اسخن", "ارفعي") ->
                    if (temp != null && temp in 1..5) Command.AcStep(temp) else Command.AcStep(1)
                any(t, "خفض", "نزل", "قلل", "انقص", "ابرد", "اقل") ->
                    if (temp != null && temp in 1..5) Command.AcStep(-temp) else Command.AcStep(-1)
                temp != null && temp in 16..33 -> Command.AcSet(temp)
                any(t, "شغل", "افتح", "فتح", "ابدا", "اشغل", "تشغيل") -> Command.AcPower(true)
                else -> Command.Unknown
            }
        }
        if (any(t, "التالي", "التاليه", "بعدها", "next")) return Command.MediaNext
        if (any(t, "السابق", "السابقه", "ارجع", "previous")) return Command.MediaPrevious
        if (any(t, "موسيق", "اغنيه", "الاغنيه", "اغاني") &&
            any(t, "وقف", "اوقف", "ايقاف", "شغل", "اشغل", "كمل", "pause", "play", "اطفي")
        ) return Command.MediaPlayPause
        if (any(t, "خريط", "ملاحه", "الملاحه", "اتجاهات")) return Command.OpenMap
        if (any(t, "لوحه", "اللوحه")) return Command.TogglePanel

        val m = Regex("^(?:من فضلك )?(?:افتح|فتح|شغل|اشغل|روح الي|خذني الي|اذهب الي)\\s+(?:تطبيق\\s+)?(.+)$").find(t)
        if (m != null) return Command.OpenApp(m.groupValues[1].removePrefix("ال").trim())
        return Command.Unknown
    }
}
