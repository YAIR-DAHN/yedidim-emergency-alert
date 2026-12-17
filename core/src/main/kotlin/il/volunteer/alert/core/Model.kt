package il.volunteer.alert.core

/** How strongly the phone should react. Higher rank wins. */
enum class AlertLevel(val rank: Int, val hebrew: String) {
    /** Stay quiet: chatter, replies, thanks, other chats. */
    IGNORE(0, "התעלמות"),
    /** A normal notification that respects silent mode. */
    NORMAL(1, "התראה רגילה"),
    /** Full alarm: sound even in silent / do-not-disturb, flash, full screen. */
    CRITICAL(2, "אזעקה");

    companion object {
        fun parse(s: String?, fallback: AlertLevel): AlertLevel =
            values().firstOrNull { it.name.equals(s?.trim(), ignoreCase = true) } ?: fallback
    }
}

/**
 * One chat message, as read from a notification (Android) or any other
 * source (a server, a future iOS integration). Platform code fills this in;
 * everything after that is shared logic.
 */
data class IncomingMessage(
    /** Source app id, e.g. "com.whatsapp" or "com.whatsapp.w4b". */
    val appPackage: String,
    /** Group name for group chats, contact name for private chats. */
    val conversationTitle: String?,
    val isGroup: Boolean,
    /** Display name of the sender, if known. */
    val sender: String?,
    /** True when the phone's owner wrote the message. */
    val isFromSelf: Boolean,
    val text: String,
    val timestampMillis: Long,
)

/** Fields pulled out of a dispatch-center alert. */
data class ParsedAlert(
    /** First line, normalized, e.g. "מוקד חירום דן". */
    val header: String,
    /** Text after the trigger phrase in the header, e.g. "דן" or "מרכז". */
    val region: String?,
    /** Second line as written, e.g. "בני ברק פרל 19". */
    val addressLine: String?,
    /** A known city found in the address line, e.g. "בני ברק". */
    val city: String?,
    /** The address line without the city. */
    val street: String?,
    /** Third line onwards: what happened, e.g. "ילד נעול ברכב". */
    val eventType: String?,
    /** All lines after the header, for display. */
    val bodyLines: List<String>,
) {
    /** Best text to hand to a navigation app. */
    val navigationQuery: String?
        get() = when {
            street != null && city != null -> "$street, $city"
            addressLine != null -> addressLine
            else -> null
        }

    /** A key that stays the same when the same call is forwarded again. */
    val dedupKey: String
        get() = Text.looseKey(listOfNotNull(addressLine, eventType).joinToString(" | ").ifEmpty { header })
}

/** The outcome of running the rules on one message. */
data class Decision(
    val level: AlertLevel,
    val message: IncomingMessage,
    /** Short Hebrew explanation, shown in the app's log. */
    val reason: String,
    val profileId: String? = null,
    val profileName: String? = null,
    val ruleId: String? = null,
    val ruleName: String? = null,
    val alert: ParsedAlert? = null,
    /** True if the message came from a monitored chat (used for logging). */
    val fromMonitoredChat: Boolean = false,
)
