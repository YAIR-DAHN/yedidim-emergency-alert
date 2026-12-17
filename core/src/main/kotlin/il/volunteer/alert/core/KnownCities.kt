package il.volunteer.alert.core

/**
 * City names the parser recognizes inside an address line.
 * Volunteers can add more through AppConfig.extraCities.
 */
object KnownCities {
    val list: List<String> = listOf(
        "בני ברק", "רמת גן", "גבעתיים", "תל אביב", "תל-אביב", "תל אביב יפו", "יפו",
        "פתח תקווה", "פתח תקוה", "פ\"ת", "חולון", "בת ים", "ראשון לציון", "ראשל\"צ",
        "הרצליה", "רמת השרון", "קרית אונו", "קריית אונו", "אור יהודה", "יהוד", "יהוד מונוסון",
        "גבעת שמואל", "אלעד", "ראש העין", "כפר סבא", "רעננה", "הוד השרון", "נתניה",
        "כפר חב\"ד", "גני תקווה", "סביון", "אזור", "חולון", "רחובות", "נס ציונה", "לוד", "רמלה",
        "מודיעין", "מודיעין עילית", "ביתר עילית", "בית שמש", "ירושלים", "אשדוד", "אשקלון",
        "באר שבע", "חיפה", "קרית אתא", "קריית אתא", "חדרה", "עפולה", "טבריה", "צפת", "בני עי\"ש",
        "קרית גת", "קריית גת", "קרית מלאכי", "קריית מלאכי", "יבנה", "גדרה", "שוהם", "אריאל",
        "אור עקיבא", "קיסריה", "זכרון יעקב", "נהריה", "עכו", "כרמיאל", "נצרת עילית", "נוף הגליל",
        "רכסים", "עמנואל", "טלזסטון", "קרית יערים", "קריית יערים", "בית שאן", "דימונה", "אופקים",
        "נתיבות", "שדרות", "קרית שמונה", "קריית שמונה", "גבעת זאב", "מעלה אדומים",
    ).distinct()

    /** Finds the longest known city in [line]. Returns the city as listed, or null. */
    fun find(line: String, extra: List<String> = emptyList()): String? {
        val key = Text.looseKey(line)
        return (list + extra)
            .map { it to Text.looseKey(it) }
            .filter { (_, k) -> k.isNotEmpty() && containsWord(key, k) }
            .maxByOrNull { it.second.length }
            ?.first
    }

    /** Word-boundary aware "contains" on loose keys. */
    internal fun containsWord(haystack: String, needle: String): Boolean {
        var from = 0
        while (true) {
            val i = haystack.indexOf(needle, from)
            if (i < 0) return false
            val beforeOk = i == 0 || haystack[i - 1] == ' '
            val end = i + needle.length
            val afterOk = end == haystack.length || haystack[end] == ' '
            if (beforeOk && afterOk) return true
            from = i + 1
        }
    }
}
