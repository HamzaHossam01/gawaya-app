package com.example.gawaya.voice

/**
 * Pure offline splitter turning dictated Arabic/English voice transcripts into clean,
 * separate actionable tasks.
 *
 * Splits on:
 * - Newlines (\n, \r)
 * - Arabic/English commas & semicolons (، , ؛ ;)
 * - Sequential connectors: بعدين، وبعدين، ثم، كمان، وكمان، و بعد كده
 * - Standalone or punctuation-adjacent conjunction "و" (e.g. "أشتري لبن و أراجع الملف"),
 *   while deliberately preserving words that begin with "و" (e.g. وقت، واجب، ورق، وجبة، وصفات).
 */
object ArabicTaskSplitter {

    private val BULLET_PREFIX_REGEX = Regex("""^\s*(?:[-•*–—]+|\d+[.)\-،\s]+)\s*""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    // Split on newlines, commas, semicolons, "بعدين"/"وبعدين", "بعد كده"/"وبعد كده", "كمان"/"وكمان", "ثم"
    private val PRIMARY_SPLIT_REGEX = Regex(
        """(?:\r?\n+|[،,؛;]+|\s+(?:وبعدين|بعدين|وبعد\s+كده|بعد\s+كده|وكمان|كمان|ثم|and\s+then|then)\s+|^\s*(?:وبعدين|بعدين|وكمان|كمان|ثم)\s+|\s+و\s+)""",
        setOf(RegexOption.IGNORE_CASE)
    )

    // Handle attached "و" ONLY after common Arabic task verbs/phrases when a space precedes "و" + action verb
    // (e.g. "أشتري لبن وأكلم أحمد" -> splits before "وأكلم" without harming nouns like "وصفة" or "ورق").
    private val ATTACHED_WA_VERB_REGEX = Regex(
        """\s+و(?=(?:أكلم|اكلم|أتصل|اتصل|أبعت|ابعت|أشتري|اشتري|أجيب|اجيب|أروح|اروح|أراجع|اراجع|أخلص|اخلص|أكتب|اكتب|أدفع|ادفع|أحجز|احجز|أشوف|اشوف|أعمل|اعمل|أقرأ|اقرأ|أذاكر|اذاكر|أسلم|اسلم|أصلح|اصلاح|أصلّح|أرتب|ارتب|أنضف|انضف|أغسل|اغسل|أطبخ|اطبخ|أحط|احط|أرسل|ارسل|أزور|ازور|أتأكد|اتأكد|أفكر|افكر|أبدأ|ابدأ|أحضر|احضر|أستلم|استلم|أرجع|ارجع|أغير|اغير|أحذف|احذف|أفتح|افتح|أقفل|اقفل|أتابع|اتابع|هكلم|هشتري|هروح|هجيب|هعمل|هخلص|هبعت|راجع|كلم|اتصل|ابعت|اشتري|جيب|روح|اعمل|خلص|اكتب|ادفع|احجز|شوف|اقرأ|ذاكر|سلم|رتب|ارسل|زور|تأكد|احضر|استلم|رجع|غير|افتح|اقفل|تابع|لازم|محتاج|نسيت|فكرني|أفكّرني)(?=\s|$|[،,؛;:.!?؟]))"""
    )

    private val LEADING_CONJUNCTION_REGEX = Regex("""^(?:و|ثم|كمان|بعدين|بعد\s+كده)\s+""")

    fun splitIntoTasks(rawText: String): List<String> {
        val cleanedInput = rawText.trim()
        if (cleanedInput.isEmpty()) return emptyList()

        val firstPass = cleanedInput
            .split(PRIMARY_SPLIT_REGEX)
            .flatMap { chunk ->
                val trimmed = chunk.trim()
                if (trimmed.isEmpty()) {
                    emptyList()
                } else {
                    trimmed.split(ATTACHED_WA_VERB_REGEX)
                }
            }

        val result = ArrayList<String>(firstPass.size)
        for (raw in firstPass) {
            var task = raw.trim()
            task = task.replace(BULLET_PREFIX_REGEX, "").trim()
            task = task.replace(LEADING_CONJUNCTION_REGEX, "").trim()
            task = task.replace(MULTI_SPACE_REGEX, " ")
            // Trim trailing solitary punctuation
            task = task.trimEnd('.', '،', ',', '؛', ';', ':', '!', '؟', '?').trim()
            if (task.length >= 2) {
                result.add(task)
            } else if (task.isNotEmpty() && firstPass.size == 1) {
                result.add(task)
            }
        }
        return result
    }
}
