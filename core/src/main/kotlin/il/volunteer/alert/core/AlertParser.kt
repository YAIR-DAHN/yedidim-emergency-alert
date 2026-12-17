package il.volunteer.alert.core

/**
 * Pulls region, address and event type out of a dispatch alert.
 *
 * Layout seen in the group:
 *   line 1: "מוקד חירום <region>"         e.g. "מוקד חירום דן"
 *   line 2: address, city first or last    e.g. "בני ברק פרל 19" / "אברבנל 16 בני ברק"
 *   line 3+: event type and notes          e.g. "ילד נעול ברכב ח.ח.א"
 *
 * The parser is forgiving: missing lines simply come back as null.
 */
object AlertParser {

    fun parse(text: String, triggers: List<String>, extraCities: List<String> = emptyList()): ParsedAlert? {
        val lines = Text.lines(text)
        if (lines.isEmpty()) return null
        val header = RuleEngine.stripSenderPrefix(lines[0], triggers)
        val trigger = triggers.firstOrNull { header.startsWith(it) }
        val region = trigger?.let { header.removePrefix(it).trim().trim('-', ':', ',').trim().ifEmpty { null } }

        val body = lines.drop(1)
        val addressLine = body.getOrNull(0)
        val city = addressLine?.let { KnownCities.find(it, extraCities) }
        val street = if (addressLine != null && city != null) removeCity(addressLine, city) else null
        val eventType = body.drop(1).joinToString(" · ").ifEmpty { null }

        return ParsedAlert(
            header = header,
            region = region,
            addressLine = addressLine,
            city = city,
            street = street?.ifEmpty { null },
            eventType = eventType,
            bodyLines = body,
        )
    }

    /** "בני ברק,רמב"ם 27" -> "רמב"ם 27"; "אברבנל 16 בני ברק" -> "אברבנל 16". */
    internal fun removeCity(line: String, city: String): String {
        val variants = listOf(city, city.replace('-', ' '), city.replace(' ', '-'))
        var out = line
        for (v in variants) {
            val i = out.indexOf(v)
            if (i >= 0) {
                out = out.removeRange(i, i + v.length)
                break
            }
        }
        return Text.collapseSpaces(out.trim().trim(',', '-', ' ').replace(Regex("\\s*,\\s*,\\s*"), ", "))
            .trim(',', ' ')
    }
}
