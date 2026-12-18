package il.volunteer.alert.core

/**
 * Converts [AppConfig] to and from JSON. The JSON format is documented in
 * spec/CONFIG.md and is the contract any other platform must follow, so a
 * config exported on one phone can be imported on another.
 *
 * Unknown fields are ignored and missing fields take their defaults, so old
 * exports keep working after updates.
 */
object ConfigCodec {

    fun encode(c: AppConfig): String = Json.write(toMap(c))

    fun decode(json: String): AppConfig = fromMap(Json.parse(json) as? Map<*, *> ?: throw Json.ParseException("ההגדרות צריכות להיות אובייקט JSON"))

    // ---------- to JSON ----------

    fun toMap(c: AppConfig): Map<String, Any?> = linkedMapOf(
        "version" to c.version,
        "profiles" to c.profiles.map { profileToMap(it) },
        "alarm" to linkedMapOf(
            "durationSeconds" to c.alarm.durationSeconds,
            "volumePercent" to c.alarm.volumePercent,
            "overrideSilent" to c.alarm.overrideSilent,
            "flashTorch" to c.alarm.flashTorch,
            "vibrate" to c.alarm.vibrate,
            "fullScreen" to c.alarm.fullScreen,
            "sound" to c.alarm.sound,
            "repeat" to c.alarm.repeat,
            "quickReplies" to c.alarm.quickReplies,
            "pausedUntilMillis" to c.alarm.pausedUntilMillis,
            "night" to linkedMapOf(
                "enabled" to c.alarm.night.enabled,
                "start" to NightHours.format(c.alarm.night.startMinute),
                "end" to NightHours.format(c.alarm.night.endMinute),
                "mode" to c.alarm.night.mode.name,
                "sound" to c.alarm.night.sound,
                "volumePercent" to c.alarm.night.volumePercent,
                "repeat" to c.alarm.night.repeat,
                "flashTorch" to c.alarm.night.flashTorch,
                "vibrate" to c.alarm.night.vibrate,
            ),
        ),
        "updates" to linkedMapOf(
            "manifestUrl" to c.updates.manifestUrl,
            "checkEveryHours" to c.updates.checkEveryHours,
        ),
        "extraCities" to c.extraCities,
    )

    private fun profileToMap(p: Profile): Map<String, Any?> = linkedMapOf(
        "id" to p.id,
        "name" to p.name,
        "enabled" to p.enabled,
        "apps" to p.apps,
        "groupNames" to p.groupNames,
        "groupMatch" to p.groupMatch.name,
        "includePrivateChats" to p.includePrivateChats,
        "ignoreOwnMessages" to p.ignoreOwnMessages,
        "maxMessageAgeMinutes" to p.maxMessageAgeMinutes,
        "duplicateWindowMinutes" to p.duplicateWindowMinutes,
        "ignoreIf" to p.ignoreIf.map { matcherToMap(it) },
        "area" to linkedMapOf(
            "regions" to p.area.regions,
            "cities" to p.area.cities,
            "outOfAreaLevel" to p.area.outOfAreaLevel.name,
        ),
        "rules" to p.rules.map { r ->
            linkedMapOf(
                "id" to r.id,
                "name" to r.name,
                "enabled" to r.enabled,
                "level" to r.level.name,
                "allOf" to r.allOf.map { matcherToMap(it) },
                "anyOf" to r.anyOf.map { matcherToMap(it) },
                "noneOf" to r.noneOf.map { matcherToMap(it) },
                "parseAsAlert" to r.parseAsAlert,
                "applyAreaFilter" to r.applyAreaFilter,
            )
        },
    )

    private fun matcherToMap(m: TextMatcher) = linkedMapOf("kind" to m.kind.name, "value" to m.value, "scope" to m.scope.name)

    // ---------- from JSON ----------

    fun fromMap(m: Map<*, *>): AppConfig {
        val d = AlarmSettings()
        val alarm = m.obj("alarm")
        val upd = m.obj("updates")
        val profiles = m.list("profiles").mapNotNull { (it as? Map<*, *>)?.let(::profileFromMap) }
        return AppConfig(
            version = AppConfig.CURRENT_VERSION,
            profiles = profiles.ifEmpty { Defaults.config().profiles },
            alarm = AlarmSettings(
                durationSeconds = alarm.int("durationSeconds", d.durationSeconds).coerceIn(5, 600),
                volumePercent = alarm.int("volumePercent", d.volumePercent).coerceIn(10, 100),
                overrideSilent = alarm.bool("overrideSilent", d.overrideSilent),
                flashTorch = alarm.bool("flashTorch", d.flashTorch),
                vibrate = alarm.bool("vibrate", d.vibrate),
                fullScreen = alarm.bool("fullScreen", d.fullScreen),
                sound = migrateSound(m.int("version", 1), alarm.str("sound", d.sound)),
                repeat = alarm.int("repeat", d.repeat).coerceIn(0, 5),
                quickReplies = if (alarm.containsKey("quickReplies")) alarm.strings("quickReplies").map { it.trim() }.filter { it.isNotEmpty() }.take(3) else d.quickReplies,
                pausedUntilMillis = alarm.long("pausedUntilMillis", 0),
                night = nightFromMap(alarm.obj("night")),
            ),
            updates = UpdateSettings(
                manifestUrl = upd.str("manifestUrl", ""),
                checkEveryHours = upd.int("checkEveryHours", 12).coerceIn(1, 168),
            ),
            extraCities = m.strings("extraCities"),
        )
    }

    private fun nightFromMap(m: Map<*, *>): NightSettings {
        val d = NightSettings()
        return NightSettings(
            enabled = m.bool("enabled", d.enabled),
            startMinute = parseTime(m.str("start", ""), d.startMinute),
            endMinute = parseTime(m.str("end", ""), d.endMinute),
            mode = enumOr(m.str("mode", ""), d.mode),
            sound = m.str("sound", d.sound),
            volumePercent = m.int("volumePercent", d.volumePercent).coerceIn(10, 100),
            repeat = m.int("repeat", d.repeat).coerceIn(0, 5),
            flashTorch = m.bool("flashTorch", d.flashTorch),
            vibrate = m.bool("vibrate", d.vibrate),
        )
    }

    /** "HH:mm" to minutes after midnight. */
    private fun parseTime(s: String, fallback: Int): Int {
        val parts = s.trim().split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return fallback
        val min = parts.getOrNull(1)?.toIntOrNull() ?: 0
        if (h !in 0..23 || min !in 0..59) return fallback
        return h * 60 + min
    }

    /** Version 1 had the siren as its default; version 2 starts with a short double beep. */
    private fun migrateSound(version: Int, sound: String): String =
        if (version < 2 && sound == Sounds.SIREN) Sounds.DEFAULT else sound

    private fun profileFromMap(m: Map<*, *>): Profile {
        val area = m.obj("area")
        val def = Profile(id = "x", name = "x")
        return Profile(
            id = m.str("id", "profile"),
            name = m.str("name", "פרופיל"),
            enabled = m.bool("enabled", true),
            apps = if (m.containsKey("apps")) m.strings("apps") else def.apps,
            groupNames = m.strings("groupNames"),
            groupMatch = enumOr(m.str("groupMatch", ""), GroupMatch.CONTAINS),
            includePrivateChats = m.bool("includePrivateChats", false),
            ignoreOwnMessages = m.bool("ignoreOwnMessages", true),
            maxMessageAgeMinutes = m.int("maxMessageAgeMinutes", def.maxMessageAgeMinutes).coerceIn(1, 1440),
            duplicateWindowMinutes = m.int("duplicateWindowMinutes", def.duplicateWindowMinutes).coerceIn(0, 1440),
            ignoreIf = m.list("ignoreIf").mapNotNull { (it as? Map<*, *>)?.let(::matcherFromMap) },
            area = AreaFilter(
                regions = area.strings("regions"),
                cities = area.strings("cities"),
                outOfAreaLevel = AlertLevel.parse(area.str("outOfAreaLevel", ""), AlertLevel.NORMAL),
            ),
            rules = m.list("rules").mapNotNull { r ->
                (r as? Map<*, *>)?.let {
                    Rule(
                        id = it.str("id", "rule"),
                        name = it.str("name", "כלל"),
                        enabled = it.bool("enabled", true),
                        level = AlertLevel.parse(it.str("level", ""), AlertLevel.NORMAL),
                        allOf = it.list("allOf").mapNotNull { x -> (x as? Map<*, *>)?.let(::matcherFromMap) },
                        anyOf = it.list("anyOf").mapNotNull { x -> (x as? Map<*, *>)?.let(::matcherFromMap) },
                        noneOf = it.list("noneOf").mapNotNull { x -> (x as? Map<*, *>)?.let(::matcherFromMap) },
                        parseAsAlert = it.bool("parseAsAlert", true),
                        applyAreaFilter = it.bool("applyAreaFilter", true),
                    )
                }
            },
        )
    }

    private fun matcherFromMap(m: Map<*, *>): TextMatcher? {
        val value = m.str("value", "")
        if (value.isEmpty()) return null
        return TextMatcher(
            kind = enumOr(m.str("kind", ""), MatchKind.CONTAINS),
            value = value,
            scope = enumOr(m.str("scope", ""), MatchScope.FIRST_LINE),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(s: String, fallback: E): E =
        enumValues<E>().firstOrNull { it.name.equals(s, ignoreCase = true) } ?: fallback

    private fun Map<*, *>.obj(k: String): Map<*, *> = this[k] as? Map<*, *> ?: emptyMap<String, Any>()
    private fun Map<*, *>.list(k: String): List<*> = this[k] as? List<*> ?: emptyList<Any>()
    private fun Map<*, *>.str(k: String, d: String): String = (this[k] as? String) ?: d
    private fun Map<*, *>.bool(k: String, d: Boolean): Boolean = (this[k] as? Boolean) ?: d
    private fun Map<*, *>.int(k: String, d: Int): Int = (this[k] as? Number)?.toInt() ?: d
    private fun Map<*, *>.long(k: String, d: Long): Long = (this[k] as? Number)?.toLong() ?: d
    private fun Map<*, *>.strings(k: String): List<String> =
        list(k).mapNotNull { (it as? String)?.trim()?.ifEmpty { null } }
}
