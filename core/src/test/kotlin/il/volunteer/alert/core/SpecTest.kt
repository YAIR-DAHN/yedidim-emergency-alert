package il.volunteer.alert.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecTest {

    private fun specFile(name: String): File {
        val dir = System.getProperty("spec.dir")?.let(::File)
        return listOfNotNull(dir, File("../spec"), File("spec")).map { File(it, name) }.first { it.exists() }
    }

    @Test
    fun sharedTestVectors() {
        val root = Json.parse(specFile("test-cases.json").readText()) as Map<*, *>
        val defaultGroup = root["defaultGroup"] as String
        val engine = RuleEngine(Defaults.config())
        var now = 1_800_000_000_000L
        val failures = mutableListOf<String>()
        for (c in root["cases"] as List<*>) {
            c as Map<*, *>
            now += 60_000
            val age = ((c["ageMinutes"] as? Number)?.toLong() ?: 0L) * 60_000
            val msg = IncomingMessage(
                appPackage = c["app"] as? String ?: Apps.WHATSAPP,
                conversationTitle = c["group"] as? String ?: defaultGroup,
                isGroup = c["isGroup"] as? Boolean ?: true,
                sender = c["sender"] as? String ?: "חבר בקבוצה",
                isFromSelf = c["fromSelf"] as? Boolean ?: false,
                text = c["text"] as String,
                timestampMillis = now - age,
            )
            val d = engine.evaluate(msg, now)
            val exp = c["expect"] as Map<*, *>
            fun check(field: String, actual: String?) {
                if (exp.containsKey(field) && exp[field] != actual) failures += "${c["name"]}: $field expected '${exp[field]}' got '$actual' (${d.reason})"
            }
            check("level", d.level.name)
            check("region", d.alert?.region)
            check("city", d.alert?.city)
            check("street", d.alert?.street)
            check("eventType", d.alert?.eventType)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun configRoundTrip() {
        val c = Defaults.config().copy(extraCities = listOf("כוכב יאיר"))
        val again = ConfigCodec.decode(ConfigCodec.encode(c))
        assertEquals(c, again)
        val fromSpec = ConfigCodec.decode(specFile("default-config.json").readText())
        assertEquals(Defaults.config(), fromSpec)
    }

    @Test
    fun areaFilterDowngradesOutOfAreaCalls() {
        val p = Defaults.profile().copy(area = AreaFilter(cities = listOf("בני ברק"), outOfAreaLevel = AlertLevel.NORMAL))
        val engine = RuleEngine(Defaults.config().copy(profiles = listOf(p)))
        val now = 1_800_000_000_000L
        fun msg(t: String) = IncomingMessage(Apps.WHATSAPP, "ידידים - חירום דן", true, "x", false, t, now)
        assertEquals(AlertLevel.CRITICAL, engine.evaluate(msg("🚨מוקד חירום דן🚨\nבני ברק הרצל 1\nילד נעול"), now).level)
        assertEquals(AlertLevel.NORMAL, engine.evaluate(msg("🚨מוקד חירום דן🚨\nחולון הרצל 1\nילד נעול"), now).level)
    }

    @Test
    fun pausedAlarmBecomesNormal() {
        val now = 1_800_000_000_000L
        val cfg = Defaults.config().let { it.copy(alarm = it.alarm.copy(pausedUntilMillis = now + 1000)) }
        val d = RuleEngine(cfg).evaluate(
            IncomingMessage(Apps.WHATSAPP, "ידידים - חירום דן", true, "x", false, "🚨מוקד חירום דן🚨\nבני ברק הרצל 1\nילד", now), now
        )
        assertEquals(AlertLevel.NORMAL, d.level)
    }

    @Test
    fun updateManifest() {
        val u = UpdateInfo.parse("""{"versionCode":3,"versionName":"1.2","apkUrl":"https://example.org/a.apk","sha256":"${"a".repeat(64)}","notes":"x"}""")
        assertTrue(u.isNewerThan(2))
        assertEquals(u, UpdateInfo.parse(UpdateInfo.toJson(u)))
    }

    @Test
    fun shortSoundIsDefaultAndOldSirenDefaultMigrates() {
        assertEquals(Sounds.DOUBLE, Defaults.config().alarm.sound)
        assertEquals(1, Sounds.plays(Defaults.config().alarm))
        // A 1.0 config kept the old default (siren): it moves to the new short default.
        val v1 = """{"version":1,"profiles":[],"alarm":{"sound":"builtin:siren","durationSeconds":10,"volumePercent":50}}"""
        val a = ConfigCodec.decode(v1).alarm
        assertEquals(Sounds.DOUBLE, a.sound)
        assertEquals(10, a.durationSeconds)
        assertEquals(50, a.volumePercent)
        // A siren chosen on purpose in version 2 stays, and always repeats.
        val v2 = ConfigCodec.decode("""{"version":2,"profiles":[],"alarm":{"sound":"builtin:siren","repeat":1}}""").alarm
        assertEquals(Sounds.SIREN, v2.sound)
        assertEquals(0, Sounds.plays(v2))
        // Other 1.0 choices are kept.
        assertEquals(Sounds.BEEPS, ConfigCodec.decode("""{"version":1,"profiles":[],"alarm":{"sound":"builtin:beeps"}}""").alarm.sound)
        assertEquals(3, ConfigCodec.decode(ConfigCodec.encode(Defaults.config().let { it.copy(alarm = it.alarm.copy(repeat = 3)) })).alarm.repeat)
    }

    @Test
    fun quickRepliesDefaultAndRoundTrip() {
        // Older configs without the field get the default "בדרך".
        assertEquals(listOf("בדרך"), ConfigCodec.decode("""{"version":2,"profiles":[],"alarm":{}}""").alarm.quickReplies)
        // An empty list turns the buttons off and stays off.
        val off = Defaults.config().let { it.copy(alarm = it.alarm.copy(quickReplies = emptyList())) }
        assertEquals(emptyList<String>(), ConfigCodec.decode(ConfigCodec.encode(off)).alarm.quickReplies)
        // Blank entries are dropped and at most 3 are kept.
        val many = ConfigCodec.decode("""{"version":2,"profiles":[],"alarm":{"quickReplies":["בדרך"," ","מגיע בעוד 5 דק'","א","ב"]}}""").alarm.quickReplies
        assertEquals(listOf("בדרך", "מגיע בעוד 5 דק'", "א"), many)
    }

    @Test
    fun quietCheckSkipsFridayAndSaturday() {
        val h = 3_600_000L
        val off = 2 * h // Israel winter time
        // 2026-12-17 is a Thursday. Local 20:00 = 18:00 UTC.
        val thu20 = java.time.Instant.parse("2026-12-17T18:00:00Z").toEpochMilli()
        val sun10 = java.time.Instant.parse("2026-12-20T08:00:00Z").toEpochMilli()
        // Thursday 4h + Sunday 10h; Friday and Saturday are not counted.
        assertEquals(14 * h, QuietCheck.countedMillis(thu20, sun10, off))
        assertEquals(false, QuietCheck.tooQuiet(thu20, sun10, off))
        // Thursday 20:00 to Tuesday 23:00: 4 + 24 + 24 + 23 = 75h, too quiet.
        val tue23 = java.time.Instant.parse("2026-12-22T21:00:00Z").toEpochMilli()
        assertEquals(true, QuietCheck.tooQuiet(thu20, tue23, off))
        // One quiet weekday is fine; never a message is not a warning.
        assertEquals(false, QuietCheck.tooQuiet(sun10, sun10 + 30 * h, off))
        assertEquals(false, QuietCheck.tooQuiet(0, sun10, off))
    }

    @Test
    fun nightHoursSilentAndSoft() {
        val off = 2 * 3_600_000L
        val t = { iso: String -> java.time.Instant.parse(iso).toEpochMilli() }
        val night = NightSettings(enabled = true, startMinute = 23 * 60, endMinute = 6 * 60 + 30,
            mode = NightMode.SOFT, sound = Sounds.TRIPLE, volumePercent = 30, repeat = 1, flashTorch = false, vibrate = true)
        val base = Defaults.config().alarm.copy(sound = Sounds.SIREN, volumePercent = 100, flashTorch = true, night = night)
        val at0130 = t("2026-12-17T23:30:00Z") // 01:30 local
        val at1200 = t("2026-12-18T10:00:00Z") // 12:00 local
        val at2300 = t("2026-12-18T21:00:00Z") // 23:00 local, start is inclusive
        val at0630 = t("2026-12-19T04:30:00Z") // 06:30 local, end is exclusive
        assertEquals(true, NightHours.isActive(night, at0130, off))
        assertEquals(true, NightHours.isActive(night, at2300, off))
        assertEquals(false, NightHours.isActive(night, at1200, off))
        assertEquals(false, NightHours.isActive(night, at0630, off))
        // Soft night: night sound and volume, day settings otherwise.
        val soft = NightHours.effective(base, at0130, off)
        assertEquals(Sounds.TRIPLE, soft.sound); assertEquals(30, soft.volumePercent); assertEquals(false, soft.flashTorch)
        assertEquals(base, NightHours.effective(base, at1200, off))
        // Off = never active; a range inside one day works too.
        assertEquals(false, NightHours.isActive(night.copy(enabled = false), at0130, off))
        assertEquals(true, NightHours.contains(night.copy(startMinute = 13 * 60, endMinute = 16 * 60), 14 * 60))
        // Silent night: a call becomes a regular notification, only at night.
        val cfg = Defaults.config().let { it.copy(alarm = base.copy(night = night.copy(mode = NightMode.SILENT))) }
        val engine = RuleEngine(cfg, DuplicateTracker()) { off }
        fun msg(now: Long) = IncomingMessage(Apps.WHATSAPP, "ידידים - חירום דן", true, "x", false, "🚨מוקד חירום דן🚨\nבני ברק הרצל 1\nילד", now)
        assertEquals(AlertLevel.NORMAL, engine.evaluate(msg(at0130), at0130).level)
        assertEquals(AlertLevel.CRITICAL, engine.evaluate(msg(at1200), at1200).level)
        // Round trip through the settings file, with readable times.
        val json = ConfigCodec.encode(cfg)
        assertTrue(json.contains("\"start\": \"23:00\"") || json.contains("\"start\":\"23:00\""))
        assertEquals(cfg.alarm.night, ConfigCodec.decode(json).alarm.night)
        // Older configs get night hours off.
        assertEquals(false, ConfigCodec.decode("""{"version":2,"profiles":[],"alarm":{}}""").alarm.night.enabled)
    }
}
