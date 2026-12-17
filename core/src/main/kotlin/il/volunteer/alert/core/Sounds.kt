package il.volunteer.alert.core

/**
 * The built-in alarm sounds. Each platform ships an audio file for every id
 * (Android: res/raw/<file>.wav). Short sounds play once or a few times, like
 * a pager; continuous sounds repeat until silenced or the alarm time ends.
 */
data class SoundOption(
    val id: String,
    val hebrew: String,
    /** File name without extension, or null for a system sound. */
    val file: String?,
    val continuous: Boolean,
)

object Sounds {
    const val DOUBLE = "builtin:double"
    const val TRIPLE = "builtin:triple"
    const val PAGER = "builtin:pager"
    const val CHIME = "builtin:chime"
    const val SIREN = "builtin:siren"
    const val BEEPS = "builtin:beeps"
    const val SYSTEM_ALARM = "system:alarm"

    const val DEFAULT = DOUBLE

    val all = listOf(
        SoundOption(DOUBLE, "צפצוף כפול", "double_beep", continuous = false),
        SoundOption(TRIPLE, "שלושה צפצופים", "triple_beep", continuous = false),
        SoundOption(PAGER, "סדרת צפצופים קצרים", "pager", continuous = false),
        SoundOption(CHIME, "צליל עולה", "chime", continuous = false),
        SoundOption(SIREN, "סירנה רציפה", "siren", continuous = true),
        SoundOption(BEEPS, "צפצופים רציפים", "beeps", continuous = true),
        SoundOption(SYSTEM_ALARM, "השעון המעורר", null, continuous = true),
    )

    fun find(id: String): SoundOption? = all.firstOrNull { it.id == id }

    /** Custom files (content URIs) are treated as short when repeat > 0. */
    fun isContinuous(id: String): Boolean = find(id)?.continuous ?: false

    /** How many times to play: 0 = until silenced / time is up. */
    fun plays(s: AlarmSettings): Int = if (isContinuous(s.sound)) 0 else s.repeat
}
