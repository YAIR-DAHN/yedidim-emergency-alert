package il.volunteer.alert.core

/**
 * Text helpers shared by the parser and the rules.
 *
 * WhatsApp messages carry emoji, bidi control marks, WhatsApp formatting
 * characters (*bold*, _italic_, ~strike~) and several kinds of Hebrew
 * quote marks. Matching works on a normalized form so that
 * "🚨מוקד חירום דן🚨" and "*מוקד  חירום* דן" compare the same.
 */
object Text {

    /** True for code points we treat as emoji / pictographs. */
    fun isEmoji(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF ||      // emoji, symbols & pictographs, transport, flags...
            cp in 0x2600..0x27BF ||    // misc symbols, dingbats
            cp in 0x2B00..0x2BFF ||    // arrows, stars
            cp in 0x2190..0x21FF ||    // arrows
            cp in 0x2300..0x23FF ||    // misc technical (⌚ ⏰)
            cp in 0xE0000..0xE007F ||  // tags
            cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || cp == 0x20E3 ||
            cp in 0x1F3FB..0x1F3FF     // skin tones

    private fun isInvisibleMark(cp: Int): Boolean =
        cp == 0x200E || cp == 0x200F || cp == 0x061C ||
            cp in 0x202A..0x202E || cp in 0x2066..0x2069 || cp == 0xFEFF || cp == 0x200B

    /** Removes emoji, invisible marks and WhatsApp formatting from one line, and tidies spacing. */
    fun normalizeLine(line: String): String {
        val sb = StringBuilder(line.length)
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            i += Character.charCount(cp)
            when {
                isInvisibleMark(cp) -> {}
                isEmoji(cp) -> sb.append(' ')
                cp == '*'.code || cp == '_'.code || cp == '~'.code -> sb.append(' ')
                cp == 0x05F4 || cp == 0x201C || cp == 0x201D || cp == 0x201E -> sb.append('"') // ״ “ ” „
                cp == 0x05F3 || cp == 0x2018 || cp == 0x2019 -> sb.append('\'')              // ׳ ‘ ’
                cp == 0x05BE || cp == 0x2013 || cp == 0x2014 || cp == 0x2010 || cp == 0x2212 -> sb.append('-') // ־ – —
                cp == 0x00A0 || cp == '\t'.code -> sb.append(' ')
                else -> sb.appendCodePoint(cp)
            }
        }
        return collapseSpaces(sb.toString())
    }

    fun collapseSpaces(s: String): String = s.trim().replace(Regex("\\s+"), " ")

    /** Splits a message into normalized, non-empty lines. */
    fun lines(text: String): List<String> =
        text.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { normalizeLine(it) }
            .filter { it.isNotEmpty() }

    /**
     * A loose key for comparing names such as group titles:
     * normalized, lower-cased, hyphens and punctuation turned into spaces.
     */
    fun looseKey(s: String): String =
        collapseSpaces(
            normalizeLine(s).lowercase()
                .replace(Regex("[\\-.,:;!?\"'()\\[\\]{}|/\\\\]"), " ")
        )

    /** Removes WhatsApp's " (3 messages)" / " (3 הודעות)" suffix from a chat title. */
    fun stripMessageCountSuffix(title: String): String =
        title.replace(Regex("\\s*\\(\\s*\\d+\\s*[^)]*\\)\\s*$"), "").trim()

    fun containsEmoji(text: String, emoji: String): Boolean = text.contains(emoji)
}
