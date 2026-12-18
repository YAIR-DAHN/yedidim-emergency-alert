package il.volunteer.alert.core

/** How a [TextMatcher] compares its value. */
enum class MatchKind { STARTS_WITH, CONTAINS, REGEX }

/** Which part of the message a [TextMatcher] looks at. */
enum class MatchScope {
    /** First non-empty line, normalized. A leading "Name: " prefix is tolerated. */
    FIRST_LINE,
    /** Any single normalized line. */
    ANY_LINE,
    /** The whole message, normalized and joined with newlines. */
    WHOLE_TEXT,
    /** The original text, untouched (use this for emoji such as 🚨). */
    RAW,
}

data class TextMatcher(
    val kind: MatchKind,
    val value: String,
    val scope: MatchScope = MatchScope.FIRST_LINE,
)

/**
 * A rule: when the message matches, the phone reacts at [level].
 * Rules in a profile are tried in order; the first that matches wins.
 */
data class Rule(
    val id: String,
    val name: String,
    val level: AlertLevel,
    /** Every matcher here must match. */
    val allOf: List<TextMatcher> = emptyList(),
    /** At least one must match (ignored when empty). */
    val anyOf: List<TextMatcher> = emptyList(),
    /** None may match. */
    val noneOf: List<TextMatcher> = emptyList(),
    /** Parse address / event type from the message (for dispatch alerts). */
    val parseAsAlert: Boolean = true,
    /** Apply the profile's area filter (regions / cities). */
    val applyAreaFilter: Boolean = true,
    val enabled: Boolean = true,
)

enum class GroupMatch { CONTAINS, EXACT }

/**
 * Optional area filter. When regions or cities are listed and an alert is
 * outside them, its level drops to [outOfAreaLevel].
 */
data class AreaFilter(
    val regions: List<String> = emptyList(),
    val cities: List<String> = emptyList(),
    val outOfAreaLevel: AlertLevel = AlertLevel.NORMAL,
) {
    val isActive: Boolean get() = regions.isNotEmpty() || cities.isNotEmpty()
}

/**
 * A profile describes one alert source: which app, which group, which rules.
 * A volunteer in more than one emergency group can keep one profile per group.
 */
data class Profile(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    /** App ids to listen to. */
    val apps: List<String> = listOf(Apps.WHATSAPP, Apps.WHATSAPP_BUSINESS),
    /** Group names to watch. Empty = any group. */
    val groupNames: List<String> = emptyList(),
    val groupMatch: GroupMatch = GroupMatch.CONTAINS,
    /** Also check private chats. Off by default: a private "מוקד חירום" should not ring. */
    val includePrivateChats: Boolean = false,
    val ignoreOwnMessages: Boolean = true,
    /** Messages older than this are not alerted (e.g. after the phone was offline). */
    val maxMessageAgeMinutes: Int = 15,
    /** The same call forwarded again within this window rings only once. */
    val duplicateWindowMinutes: Int = 10,
    /** Messages matching any of these are ignored before the rules run (e.g. reactions). */
    val ignoreIf: List<TextMatcher> = emptyList(),
    val area: AreaFilter = AreaFilter(),
    val rules: List<Rule> = emptyList(),
)

/** What the device does on a CRITICAL alert. Read by the platform layer. */
data class AlarmSettings(
    val durationSeconds: Int = 30,
    /** Alarm volume while ringing, 10-100. The previous volume is restored afterwards. */
    val volumePercent: Int = 100,
    /** Ring even when the phone is on silent or do-not-disturb, then restore. */
    val overrideSilent: Boolean = true,
    val flashTorch: Boolean = true,
    val vibrate: Boolean = true,
    /** Show the alert on the lock screen as a full-screen page. */
    val fullScreen: Boolean = true,
    /** A [Sounds] id ("builtin:double", "builtin:siren", "system:alarm", ...) or a content URI. */
    val sound: String = Sounds.DEFAULT,
    /**
     * How many times a short sound plays (1-5). 0 = repeat until silenced or
     * [durationSeconds] runs out. Continuous sounds always repeat.
     */
    val repeat: Int = 1,
    /**
     * Short replies offered as buttons on the alert screen (e.g. "בדרך"). A tap
     * sends the text to the group through WhatsApp's own reply action.
     * Empty = no buttons.
     */
    val quickReplies: List<String> = listOf("בדרך"),
    /** While now < pausedUntil, CRITICAL alerts are shown as NORMAL notifications. */
    val pausedUntilMillis: Long = 0,
    /** Night hours: no sound, or a different sound and volume. Off by default. */
    val night: NightSettings = NightSettings(),
)

/** Where the app looks for new versions (APK distribution without a store). */
data class UpdateSettings(
    /** HTTPS address of update.json. Empty = no update checks. */
    val manifestUrl: String = "",
    val checkEveryHours: Int = 12,
)

data class AppConfig(
    val version: Int = CURRENT_VERSION,
    val profiles: List<Profile>,
    val alarm: AlarmSettings = AlarmSettings(),
    val updates: UpdateSettings = UpdateSettings(),
    /** Extra city names the parser should recognize, on top of [KnownCities]. */
    val extraCities: List<String> = emptyList(),
) {
    companion object {
        /** 2: short sounds and [AlarmSettings.repeat] (version 1.1 of the app). */
        const val CURRENT_VERSION = 2
    }
}

object Apps {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
}
