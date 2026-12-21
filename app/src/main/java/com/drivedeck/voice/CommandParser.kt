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

    /** Arabic names people say for apps whose label on the screen is English. */
    private val aliases = mapOf(
        "اعدادات" to listOf("settings"), "ضبط" to listOf("settings"),
        "ساعه" to listOf("clock"), "كاميرا" to listOf("camera"), "هاتف" to listOf("phone", "dialer"),
        "اتصال" to listOf("phone", "dialer"), "رسائل" to listOf("messag", "sms"),
        "جهات الاتصال" to listOf("contacts"), "تقويم" to listOf("calendar"), "معرض" to listOf("gallery", "photos"),
        "صور" to listOf("gallery", "photos"), "ملفات" to listOf("files", "filemanager"), "بريد" to listOf("email", "gmail"),
        "بحث" to listOf("search"), "واتساب" to listOf("whatsapp"), "وتساب" to listOf("whatsapp"),
        "يوتيوب" to listOf("youtube"), "فيسبوك" to listOf("facebook"), "تلغرام" to listOf("telegram"),
        "تيليجرام" to listOf("telegram"), "سبوتيفاي" to listOf("spotify"), "انغامي" to listOf("anghami"),
        "كروم" to listOf("chrome"), "متصفح" to listOf("browser", "chrome"), "خرائط جوجل" to listOf("maps"),
        "جوجل ماب" to listOf("maps"), "ويز" to listOf("waze"), "ماب مي" to listOf("mapswithme", "maps.me"), "مابس مي" to listOf("mapswithme", "maps.me"), "حاسبه" to listOf("calculator"),
    )

    /** English words to look for in an app label or package for a spoken Arabic name. */
    fun appTokens(name: String): List<String> {
        val n = name.removePrefix("ال")
        val hit = aliases.entries.filter { n.contains(it.key) || it.key.contains(n) && n.length > 2 }
        return hit.flatMap { it.value } + n
    }

    private fun any(t: String, vararg words: String) = words.any { t.contains(it) }

    /**
     * Tries each candidate the recogniser returned and keeps the first one we understand.
     * [appExists] lets the caller reject "open app X" when X is not installed, so a mis-heard
     * first guess does not hide a correct second one.
     */
    fun parseBest(candidates: List<String>, appExists: (String) -> Boolean = { true }): Pair<Command, String> {
        for (c in candidates) {
            val cmd = parse(c)
            if (cmd == Command.Unknown) continue
            if (cmd is Command.OpenApp && !appExists(cmd.name)) continue
            return cmd to c
        }
        return Command.Unknown to (candidates.firstOrNull() ?: "")
    }

    fun parse(raw: String): Command {
        val t = normalize(raw)
        if (t.isEmpty()) return Command.Unknown

        // "ac" and "اسي" must be whole words. As substrings they hit "backup", "pacman", "اسيوط".
        val acWord = t.split(' ').any { it == "ac" || it == "اسي" }
        if (any(t, "مكيف", "تكييف", "التكييف") || acWord) {
            val temp = temperature(t)
            return when {
                any(t, "اطفي", "اطفئ", "طفي", "طفيلي", "سكر", "اغلق", "وقف", "ايقاف", "اوقف", "فصل") -> Command.AcPower(false)
                any(t, "ارفع", "زيد", "زود", "اعلي", "اكثر", "اسخن", "ارفعي", "دفي", "دفئ") ->
                    if (temp != null && temp in 1..5) Command.AcStep(temp) else Command.AcStep(1)
                any(t, "خفض", "نزل", "قلل", "انقص", "نقص", "ابرد", "برد", "اقل", "خفف") ->
                    if (temp != null && temp in 1..5) Command.AcStep(-temp) else Command.AcStep(-1)
                temp != null && temp in 16..33 -> Command.AcSet(temp)
                any(t, "شغل", "افتح", "فتح", "ابدا", "اشغل", "تشغيل", "وصل", "فعل") -> Command.AcPower(true)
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

        val m = Regex("^(?:من فضلك |لو سمحت )?(?:افتح|فتح|افتحلي|شغل|شغللي|اشغل|وصلني ع|روح الي|روح ع|خذني الي|اذهب الي)\\s+(?:تطبيق\\s+)?(.+)$").find(t)
        if (m != null) return Command.OpenApp(m.groupValues[1].removePrefix("ال").trim())
        return Command.Unknown
    }
}
