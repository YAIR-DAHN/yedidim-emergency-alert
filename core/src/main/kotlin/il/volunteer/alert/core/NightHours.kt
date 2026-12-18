package il.volunteer.alert.core

/** What happens to a call during night hours. */
enum class NightMode {
    /** No sound: the call is shown as a regular notification, like a pause. */
    SILENT,
    /** Still an alarm, with its own sound, volume, flash and vibration. */
    SOFT,
}

/**
 * Hours of the day with different alarm behavior, e.g. a soft beep at night,
 * or no sound at all for a volunteer who does not go out at night.
 * Times are minutes after local midnight; the range may cross midnight.
 */
data class NightSettings(
    val enabled: Boolean = false,
    val startMinute: Int = 23 * 60,
    val endMinute: Int = 6 * 60 + 30,
    val mode: NightMode = NightMode.SOFT,
    val sound: String = Sounds.DOUBLE,
    val volumePercent: Int = 40,
    val repeat: Int = 1,
    val flashTorch: Boolean = false,
    val vibrate: Boolean = true,
)

/** Pure time arithmetic, so it runs on any platform. */
object NightHours {
    private const val MINUTE = 60_000L
    private const val DAY_MIN = 24 * 60

    fun minuteOfDay(nowMillis: Long, utcOffsetMillis: Long): Int =
        Math.floorMod(Math.floorDiv(nowMillis + utcOffsetMillis, MINUTE), DAY_MIN.toLong()).toInt()

    /** True when [minute] (0..1439) is inside the night range. Start == end means never. */
    fun contains(n: NightSettings, minute: Int): Boolean {
        val s = n.startMinute; val e = n.endMinute
        return when {
            s == e -> false
            s < e -> minute in s until e
            else -> minute >= s || minute < e
        }
    }

    fun isActive(n: NightSettings, nowMillis: Long, utcOffsetMillis: Long): Boolean =
        n.enabled && contains(n, minuteOfDay(nowMillis, utcOffsetMillis))

    /** True when a call right now should not ring at all. */
    fun silences(alarm: AlarmSettings, nowMillis: Long, utcOffsetMillis: Long): Boolean =
        alarm.night.mode == NightMode.SILENT && isActive(alarm.night, nowMillis, utcOffsetMillis)

    /** The alarm settings to use right now: the night ones during soft night hours. */
    fun effective(alarm: AlarmSettings, nowMillis: Long, utcOffsetMillis: Long): AlarmSettings {
        val n = alarm.night
        if (n.mode != NightMode.SOFT || !isActive(n, nowMillis, utcOffsetMillis)) return alarm
        return alarm.copy(
            sound = n.sound, volumePercent = n.volumePercent, repeat = n.repeat,
            flashTorch = n.flashTorch, vibrate = n.vibrate,
        )
    }

    /** "23:00" */
    fun format(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
}
