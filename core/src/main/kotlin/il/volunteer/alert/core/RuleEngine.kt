package il.volunteer.alert.core

/**
 * Remembers recent alerts so that the same call, forwarded again by another
 * member, rings only once. The platform layer can persist [snapshot].
 */
class DuplicateTracker(initial: Map<String, Long> = emptyMap()) {
    private val seen = LinkedHashMap<String, Long>(initial)

    fun lastSeen(key: String): Long? = seen[key]

    fun record(key: String, at: Long) {
        seen.remove(key)
        seen[key] = at
        while (seen.size > 200) seen.remove(seen.keys.first())
    }

    fun prune(now: Long, olderThanMillis: Long) {
        val it = seen.entries.iterator()
        while (it.hasNext()) if (now - it.next().value > olderThanMillis) it.remove()
    }

    fun snapshot(): Map<String, Long> = LinkedHashMap(seen)
}

/**
 * Decides how to react to one message. Pure logic: no clock, storage or
 * platform calls of its own, so the same code can run on Android, a server,
 * or (through Kotlin Multiplatform) iOS.
 */
class RuleEngine(
    private val config: AppConfig,
    private val duplicates: DuplicateTracker = DuplicateTracker(),
    /** Local time offset from UTC at a given moment (for night hours). */
    private val utcOffset: (Long) -> Long = { 0L },
) {

    fun evaluate(msg: IncomingMessage, now: Long): Decision {
        var best: Decision? = null
        var bestDedupKey: String? = null
        var monitored = false

        for (profile in config.profiles) {
            if (!profile.enabled) continue
            val (d, key) = evaluateProfile(profile, msg, now) ?: continue
            monitored = true
            if (best == null || d.level.rank > best.level.rank) {
                best = d
                bestDedupKey = key
            }
        }

        if (best == null) {
            return Decision(
                level = AlertLevel.IGNORE,
                message = msg,
                reason = if (msg.isGroup) "לא מקבוצה במעקב" else "שיחה פרטית (לא במעקב)",
                fromMonitoredChat = monitored,
            )
        }

        if (best.level != AlertLevel.IGNORE && bestDedupKey != null) {
            val profile = config.profiles.first { it.id == best.profileId }
            val window = profile.duplicateWindowMinutes * 60_000L
            val last = duplicates.lastSeen(bestDedupKey)
            if (last != null && now - last < window) {
                return best.copy(
                    level = AlertLevel.IGNORE,
                    reason = "כפילות של קריאה שכבר התקבלה (${(now - last) / 60_000} דק' קודם)",
                )
            }
            duplicates.record(bestDedupKey, now)
            duplicates.prune(now, 24 * 3_600_000L)
        }

        if (best.level == AlertLevel.CRITICAL && now < config.alarm.pausedUntilMillis) {
            return best.copy(level = AlertLevel.NORMAL, reason = best.reason + " · האזעקה מושהית")
        }
        if (best.level == AlertLevel.CRITICAL && NightHours.silences(config.alarm, now, utcOffset(now))) {
            return best.copy(level = AlertLevel.NORMAL, reason = best.reason + " · שעות לילה מושתקות")
        }
        return best
    }

    /** Returns null when the message is not from a chat this profile watches. */
    private fun evaluateProfile(p: Profile, msg: IncomingMessage, now: Long): Pair<Decision, String?>? {
        if (p.apps.isNotEmpty() && msg.appPackage !in p.apps) return null
        if (msg.isGroup) {
            if (!groupMatches(p, msg.conversationTitle)) return null
        } else if (!p.includePrivateChats) {
            return null
        }

        fun result(level: AlertLevel, reason: String, rule: Rule? = null, alert: ParsedAlert? = null) =
            Decision(
                level = level, message = msg, reason = reason,
                profileId = p.id, profileName = p.name,
                ruleId = rule?.id, ruleName = rule?.name,
                alert = alert, fromMonitoredChat = true,
            )

        if (p.ignoreOwnMessages && msg.isFromSelf) return result(AlertLevel.IGNORE, "הודעה שלך") to null
        val ageMin = (now - msg.timestampMillis) / 60_000
        if (msg.timestampMillis > 0 && ageMin > p.maxMessageAgeMinutes) {
            return result(AlertLevel.IGNORE, "הודעה ישנה ($ageMin דק')") to null
        }

        val view = MessageView(msg.text, triggersOf(p))
        if (p.ignoreIf.any { view.matches(it) }) return result(AlertLevel.IGNORE, "תגובה/הודעת מערכת") to null

        val rule = p.rules.firstOrNull { it.enabled && ruleMatches(it, view) }
            ?: return result(AlertLevel.IGNORE, "שיח בקבוצה (לא קריאה)") to null

        var level = rule.level
        var reason = "התאים לכלל \"${rule.name}\""
        val alert = if (rule.parseAsAlert) AlertParser.parse(msg.text, triggersOf(p), config.extraCities) else null

        if (rule.applyAreaFilter && p.area.isActive && alert != null && !inArea(p.area, alert)) {
            if (p.area.outOfAreaLevel.rank < level.rank) {
                level = p.area.outOfAreaLevel
                reason += " · מחוץ לאזור שלך"
            }
        }
        val key = (alert?.dedupKey ?: Text.looseKey(msg.text)).let { "${p.id}|$it" }
        return result(level, reason, rule, alert) to key
    }

    private fun inArea(area: AreaFilter, alert: ParsedAlert): Boolean {
        val regionOk = area.regions.isEmpty() ||
            (alert.region != null && area.regions.any { Text.looseKey(it) == Text.looseKey(alert.region) })
        val cityOk = area.cities.isEmpty() ||
            area.cities.any { c ->
                val k = Text.looseKey(c)
                (alert.city != null && Text.looseKey(alert.city) == k) ||
                    (alert.addressLine != null && KnownCities.containsWord(Text.looseKey(alert.addressLine), k))
            }
        return regionOk && cityOk
    }

    private fun groupMatches(p: Profile, title: String?): Boolean {
        if (p.groupNames.isEmpty()) return true
        if (title == null) return false
        val t = Text.looseKey(Text.stripMessageCountSuffix(title))
        return p.groupNames.any { g ->
            val k = Text.looseKey(g)
            k.isNotEmpty() && when (p.groupMatch) {
                GroupMatch.EXACT -> t == k
                GroupMatch.CONTAINS -> t.contains(k)
            }
        }
    }

    private fun ruleMatches(r: Rule, v: MessageView): Boolean =
        r.allOf.all { v.matches(it) } &&
            (r.anyOf.isEmpty() || r.anyOf.any { v.matches(it) }) &&
            r.noneOf.none { v.matches(it) }

    private fun triggersOf(p: Profile): List<String> =
        p.rules.flatMap { r -> (r.allOf + r.anyOf).filter { it.kind == MatchKind.STARTS_WITH && it.scope == MatchScope.FIRST_LINE } }
            .map { Text.normalizeLine(it.value) }
            .ifEmpty { listOf(Defaults.TRIGGER) }

    /** Lazily computed views of a message for matching. */
    private class MessageView(val raw: String, triggers: List<String>) {
        val lines: List<String> by lazy { Text.lines(raw) }
        val firstLine: String by lazy { lines.firstOrNull()?.let { stripSenderPrefix(it, triggers) } ?: "" }
        val whole: String by lazy { lines.joinToString("\n") }

        fun matches(m: TextMatcher): Boolean {
            val value = if (m.scope == MatchScope.RAW) m.value else Text.normalizeLine(m.value)
            if (value.isEmpty()) return false
            val targets = when (m.scope) {
                MatchScope.FIRST_LINE -> listOf(firstLine)
                MatchScope.ANY_LINE -> lines
                MatchScope.WHOLE_TEXT -> listOf(whole)
                MatchScope.RAW -> listOf(raw)
            }
            return targets.any { t ->
                when (m.kind) {
                    MatchKind.STARTS_WITH -> t.startsWith(value)
                    MatchKind.CONTAINS -> t.contains(value)
                    MatchKind.REGEX -> runCatching { Regex(value).containsMatchIn(t) }.getOrDefault(false)
                }
            }
        }
    }

    companion object {
        /**
         * Some notification layouts put "Sender: message" on one line.
         * If the line has a short "name: " prefix and the rest starts with a
         * trigger, drop the prefix. A line that merely quotes a trigger later
         * on (a reaction, a reply) is left alone, so it still won't match.
         */
        fun stripSenderPrefix(line: String, triggers: List<String>): String {
            if (triggers.any { line.startsWith(it) }) return line
            val i = line.indexOf(':')
            if (i in 1..40) {
                val rest = line.substring(i + 1).trim()
                if (triggers.any { rest.startsWith(it) } && triggers.none { line.substring(0, i).contains(it) }) return rest
            }
            return line
        }
    }
}
