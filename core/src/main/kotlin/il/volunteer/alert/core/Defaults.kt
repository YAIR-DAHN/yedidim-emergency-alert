package il.volunteer.alert.core

/**
 * The out-of-the-box setup, built from how alerts look in the volunteer
 * emergency group:
 *
 *   🚨מוקד חירום דן🚨
 *   בני ברק פרל 19
 *   סיוע תינוקת נעולה בחדר
 *
 * and follow-ups from dispatchers such as
 *
 *   🚨🚨
 *   מי יוצא?
 *   תינוקת נעולה בתוך החדר
 *
 * Everything else in the group (בדרך, מקום דקה, thanks, joins) is chatter.
 */
object Defaults {

    const val TRIGGER = "מוקד חירום"
    const val SIREN = "🚨"

    /** Reaction / system notifications that may quote an alert. */
    val reactionGuards = listOf(
        TextMatcher(MatchKind.CONTAINS, "הגיב", MatchScope.FIRST_LINE),
        TextMatcher(MatchKind.CONTAINS, "הגיבה", MatchScope.FIRST_LINE),
        TextMatcher(MatchKind.CONTAINS, "reacted", MatchScope.FIRST_LINE),
        TextMatcher(MatchKind.CONTAINS, "Reacted", MatchScope.FIRST_LINE),
    )

    fun dispatchRule(triggers: List<String> = listOf(TRIGGER)) = Rule(
        id = "dispatch",
        name = "קריאת מוקד",
        level = AlertLevel.CRITICAL,
        anyOf = triggers.map { TextMatcher(MatchKind.STARTS_WITH, it, MatchScope.FIRST_LINE) },
        parseAsAlert = true,
        applyAreaFilter = true,
    )

    fun recallRule(level: AlertLevel = AlertLevel.NORMAL) = Rule(
        id = "recall",
        name = "קריאה חוזרת (🚨 בלי כותרת מוקד)",
        level = level,
        allOf = listOf(TextMatcher(MatchKind.CONTAINS, SIREN, MatchScope.RAW)),
        parseAsAlert = false,
        applyAreaFilter = false,
        enabled = true,
    )

    fun profile() = Profile(
        id = "main",
        name = "קבוצת חירום",
        groupNames = listOf("ידידים - חירום"),
        groupMatch = GroupMatch.CONTAINS,
        ignoreIf = reactionGuards,
        rules = listOf(dispatchRule(), recallRule()),
    )

    fun config() = AppConfig(profiles = listOf(profile()))
}
