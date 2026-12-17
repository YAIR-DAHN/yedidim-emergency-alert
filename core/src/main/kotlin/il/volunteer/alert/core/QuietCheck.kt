package il.volunteer.alert.core

/**
 * Tells whether the group has been quiet for suspiciously long, which usually
 * means it was muted in WhatsApp (a fully muted group hides calls too).
 *
 * A day can pass without a call, so the limit is two days, and Friday and
 * Saturday are not counted because the dispatch center is closed on Shabbat.
 * Pure arithmetic on epoch millis so it runs on any platform.
 */
object QuietCheck {

    const val LIMIT_HOURS = 48L
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    /**
     * Milliseconds between [lastMillis] and [nowMillis] that fall on Sunday to
     * Thursday, in local time given by [utcOffsetMillis].
     */
    fun countedMillis(lastMillis: Long, nowMillis: Long, utcOffsetMillis: Long): Long {
        if (lastMillis <= 0 || nowMillis <= lastMillis) return 0
        var total = 0L
        var t = lastMillis + utcOffsetMillis
        val end = nowMillis + utcOffsetMillis
        while (t < end) {
            val day = Math.floorDiv(t, DAY)
            val next = minOf((day + 1) * DAY, end)
            // 1970-01-01 was a Thursday. Sunday = 0 ... Friday = 5, Saturday = 6.
            val dow = Math.floorMod(day + 4, 7L)
            if (dow != 5L && dow != 6L) total += next - t
            t = next
        }
        return total
    }

    /** True when there was a message before, and the quiet time (without Shabbat) is over the limit. */
    fun tooQuiet(lastMillis: Long, nowMillis: Long, utcOffsetMillis: Long): Boolean =
        lastMillis > 0 && countedMillis(lastMillis, nowMillis, utcOffsetMillis) > LIMIT_HOURS * HOUR
}
