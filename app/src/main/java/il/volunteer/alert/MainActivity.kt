package il.volunteer.alert

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import il.volunteer.alert.Ui.Kind
import il.volunteer.alert.core.AlertLevel
import il.volunteer.alert.core.AlertParser
import il.volunteer.alert.core.AppConfig
import il.volunteer.alert.core.Apps
import il.volunteer.alert.core.ConfigCodec
import il.volunteer.alert.core.Defaults
import il.volunteer.alert.core.DuplicateTracker
import il.volunteer.alert.core.IncomingMessage
import il.volunteer.alert.core.MatchKind
import il.volunteer.alert.core.MatchScope
import il.volunteer.alert.core.NightHours
import il.volunteer.alert.core.NightMode
import il.volunteer.alert.core.NightSettings
import il.volunteer.alert.core.QuietCheck
import il.volunteer.alert.core.RuleEngine
import il.volunteer.alert.core.SoundOption
import il.volunteer.alert.core.Sounds
import il.volunteer.alert.core.TextMatcher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Main screen with three tabs:
 *  - ראשי: protection status, test / pause, missing permissions, last call
 *  - הגדרות: group and keywords, sound and alarm, area, updates, sharing
 *  - יומן: message tester and the log of recent group messages
 * Settings save themselves a moment after each change.
 */
class MainActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { Store.get(this) }
    private val ui by lazy { Ui(this) }

    private lateinit var tabs: List<ScrollView>
    private lateinit var navItems: List<LinearLayout>
    private lateinit var savedBadge: TextView
    private var currentTab = 0

    // home
    private lateinit var homeBox: LinearLayout
    // settings
    private lateinit var settingsBox: LinearLayout
    private lateinit var groupsEdit: EditText
    private lateinit var triggersEdit: EditText
    private lateinit var recallSeg: Ui.Segmented
    private lateinit var waSwitch: Toggle
    private lateinit var wabSwitch: Toggle
    private lateinit var regionsEdit: EditText
    private lateinit var citiesEdit: EditText
    private lateinit var outOfAreaSeg: Ui.Segmented
    private lateinit var repeatSeg: Ui.Segmented
    private lateinit var repeatNote: TextView
    private lateinit var volumeSeek: SeekBar
    private lateinit var durationEdit: EditText
    private lateinit var overrideSwitch: Toggle
    private lateinit var flashSwitch: Toggle
    private lateinit var vibrateSwitch: Toggle
    private lateinit var fullScreenSwitch: Toggle
    private lateinit var updateUrlEdit: EditText
    private lateinit var extraCitiesEdit: EditText
    private lateinit var quickRepliesEdit: EditText
    private lateinit var soundRows: LinearLayout
    private lateinit var updateBox: LinearLayout
    private var updatesCard: View? = null
    private var selectedSound = Sounds.DEFAULT
    private var night = NightSettings()
    private lateinit var nightBox: LinearLayout
    private var building = false
    // log
    private lateinit var logList: LinearLayout

    /** Repeat choices shown for short sounds: 1, 2, 3 times, or until silenced (0). */
    private val repeatValues = listOf(1, 2, 3, 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        Notifier.ensureChannels(this)
        setContentView(buildShell())
        buildAll()
        UpdateJobService.schedule(this)
        handleIntent(intent)
        if (!store.welcomeDone) startActivity(Intent(this, WelcomeActivity::class.java))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_OPEN_UPDATES, false) == true) {
            showTab(1)
            main.postDelayed({ updatesCard?.let { tabs[1].smoothScrollTo(0, it.top) } }, 300)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHome()
        refreshLog()
        refreshUpdate()
        if (WhatsAppListener.isEnabled(this) && !WhatsAppListener.connected) WhatsAppListener.requestRebind(this)
    }

    override fun onPause() {
        super.onPause()
        if (savePending) { main.removeCallbacks(saveRunnable); save() }
    }

    // ======================= shell: header, tabs, bottom bar =======================

    private fun buildShell(): View {
        val root = ui.vbox().apply { setBackgroundColor(Palette.BG) }

        // Header: logo mark, app name, brand stripe.
        val header = ui.hbox().apply {
            setBackgroundColor(Color.WHITE)
            setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(12))
        }
        header.addView(ImageView(this).apply { setImageResource(R.drawable.logo_mark) }, LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)))
        val titles = ui.vbox()
        titles.addView(ui.text(getString(R.string.app_name), 20f, Palette.NAVY, bold = true))
        titles.addView(ui.text("קריאות מוקד מקבוצת החירום", 12.5f, Palette.TEXT2))
        header.addView(titles, ui.lp(0, weight = 1f).apply { marginStart = ui.dp(12) })
        savedBadge = ui.pill("נשמר ✓", Palette.OK, Palette.OK_TINT).apply { alpha = 0f }
        header.addView(savedBadge)
        root.addView(header)
        root.addView(ui.brandStripe())

        val content = FrameLayout(this)
        tabs = List(3) {
            ScrollView(this).apply {
                isFillViewport = true
                clipToPadding = false
                visibility = if (it == 0) View.VISIBLE else View.GONE
            }
        }
        tabs.forEach { content.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        root.addView(content, ui.lp(h = 0, weight = 1f))

        // Bottom navigation.
        root.addView(ui.divider(), ui.lp(h = 1))
        val nav = ui.hbox().apply {
            setBackgroundColor(Color.WHITE)
            setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(8))
        }
        val defs = listOf(R.drawable.ic_nav_home to "ראשי", R.drawable.ic_nav_settings to "הגדרות", R.drawable.ic_nav_log to "יומן ובדיקה")
        navItems = defs.mapIndexed { i, (icon, label) ->
            ui.vbox().apply {
                setGravity(Gravity.CENTER_HORIZONTAL)
                setPadding(0, ui.dp(4), 0, ui.dp(2))
                val pill = FrameLayout(this@MainActivity).apply {
                    addView(ui.icon(icon, Palette.TEXT2), FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER))
                }
                addView(pill, LinearLayout.LayoutParams(ui.dp(60), ui.dp(30)))
                addView(ui.text(label, 12.5f, Palette.TEXT2, bold = true).apply {
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    maxLines = 1
                }, ui.lp(top = 3))
                background = ui.ripple(null, 14)
                setOnClickListener { showTab(i) }
                nav.addView(this, ui.lp(0, weight = 1f))
            }
        }
        root.addView(nav)
        return root
    }

    private fun showTab(i: Int) {
        currentTab = i
        tabs.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        navItems.forEachIndexed { k, item ->
            val on = k == i
            val pill = item.getChildAt(0) as FrameLayout
            pill.background = if (on) ui.rounded(Palette.NAVY_TINT, 15) else null
            (pill.getChildAt(0) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(if (on) Palette.NAVY else Palette.TEXT3)
            (item.getChildAt(1) as TextView).setTextColor(if (on) Palette.NAVY else Palette.TEXT3)
        }
        if (i == 0) refreshHome()
        if (i == 2) refreshLog()
    }

    private fun page(): LinearLayout = ui.vbox().apply { setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(24)) }

    private fun buildAll() {
        building = true
        tabs.forEach { it.removeAllViews() }
        homeBox = page(); tabs[0].addView(homeBox)
        settingsBox = page(); tabs[1].addView(settingsBox); buildSettings()
        val logPage = page(); tabs[2].addView(logPage); buildLog(logPage)
        showTab(currentTab)
        building = false
    }

    // ======================= home =======================

    private fun refreshHome() {
        if (!::homeBox.isInitialized) return
        homeBox.removeAllViews()
        val c = store.config()
        val ok = Permissions.allRequiredGranted(this)
        val listening = WhatsAppListener.isEnabled(this)
        val pausedUntil = c.alarm.pausedUntilMillis
        val nowMs = System.currentTimeMillis()
        val paused = pausedUntil > nowMs
        val nightNow = NightHours.isActive(c.alarm.night, nowMs, store.localOffset(nowMs))
        val nightEnd = NightHours.format(c.alarm.night.endMinute)
        val groups = c.profiles.first().groupNames.joinToString(", ").ifEmpty { "כל הקבוצות" }

        // Status hero
        val (color, mark, title, sub) = when {
            !ok || !listening -> Quad(Palette.DANGER, R.drawable.ic_warn, "לא מוגן עדיין", "חסרות הרשאות. השלם את הרשימה למטה.")
            paused -> Quad(Palette.WARN, R.drawable.ic_pause, "מושהה עד ${fmt(pausedUntil, "HH:mm")}", "קריאות יגיעו כהתראה רגילה, בלי צליל.")
            nightNow && c.alarm.night.mode == NightMode.SILENT ->
                Quad(Palette.WARN, R.drawable.ic_pause, "שעות לילה עד $nightEnd", "קריאות יגיעו כהתראה רגילה, בלי צליל.")
            else -> Quad(Palette.OK, R.drawable.ic_check, "מוגן ומאזין", groups)
        }
        val hero = ui.hbox().apply {
            background = ui.rounded(color, 22)
            setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18))
            elevation = ui.dpf(2f)
        }
        val markView = FrameLayout(this).apply { background = ui.rounded(Color.WHITE, 26) }
        markView.addView(ui.icon(mark, color, 30), FrameLayout.LayoutParams(ui.dp(30), ui.dp(30), Gravity.CENTER))
        hero.addView(markView, LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)))
        val heroText = ui.vbox()
        heroText.addView(ui.text(title, 21f, Color.WHITE, bold = true))
        heroText.addView(ui.text(sub, 14f, Color.WHITE).apply { alpha = 0.92f }, ui.lp(top = 2))
        val eff = NightHours.effective(c.alarm, nowMs, store.localOffset(nowMs))
        val soundName = Sounds.find(eff.sound)?.hebrew ?: "צליל מותאם"
        val soundLine = when {
            nightNow && c.alarm.night.mode == NightMode.SILENT -> "הצליל חוזר ב-$nightEnd"
            nightNow -> "שעות לילה עד $nightEnd · $soundName · עוצמה ${eff.volumePercent}%"
            else -> "צליל: $soundName · עוצמה ${eff.volumePercent}%"
        }
        heroText.addView(ui.text(soundLine, 12.5f, Color.WHITE).apply { alpha = 0.8f }, ui.lp(top = 6))
        hero.addView(heroText, ui.lp(0, weight = 1f).apply { marginStart = ui.dp(14) })
        homeBox.addView(hero, ui.lp(top = 10))

        // Quick actions
        val pauseBtn = if (paused) ui.button("חידוש הצליל", Kind.SECONDARY) { setPause(0) }
        else ui.button("השהיה…", Kind.SECONDARY) { pauseDialog() }
        homeBox.addView(ui.buttonRow(ui.button("🔔  התראת ניסיון", Kind.PRIMARY) { AlarmController.test(this) }, pauseBtn), ui.lp(top = 12))
        if (ok && listening) homeBox.addView(activityLine(), ui.lp(top = 12))

        // Pending update
        Updater.pending(this)?.let { u ->
            val card = ui.card()
            card.addView(ui.cardTitle("גרסה ${u.versionName} זמינה", Palette.BLUE, u.notes.ifBlank { null }))
            card.addView(ui.button("עדכן עכשיו", Kind.PRIMARY) { showTab(1); handleIntent(Intent().putExtra(EXTRA_OPEN_UPDATES, true)) }, ui.lp(top = 12))
            homeBox.addView(card, ui.lp(top = 12))
        }

        // Permissions
        val missing = Permissions.items.filter { !it.granted(this) }
        val perms = ui.card()
        if (missing.isNotEmpty()) {
            perms.addView(ui.cardTitle("הרשאות חסרות", Palette.ORANGE, "בלי אלה האפליקציה עלולה לפספס קריאה"))
            for (item in missing) {
                val row = ui.hbox()
                val col = ui.vbox()
                col.addView(ui.text(item.title, 15.5f, Palette.TEXT, bold = true))
                col.addView(ui.help(item.why), ui.lp(top = 2))
                row.addView(col, ui.lp(0, weight = 1f))
                row.addView(ui.button("הפעל", if (item.required) Kind.PRIMARY else Kind.GHOST) { item.open(this) }.apply { minHeight = ui.dp(40) },
                    ui.lp(w = -2).apply { marginStart = ui.dp(10) })
                perms.addView(ui.divider(), ui.lp(h = 1, top = 12))
                perms.addView(row, ui.lp(top = 12))
            }
            if (!listening && android.os.Build.VERSION.SDK_INT >= 33) {
                val tip = ui.vbox().apply {
                    background = ui.rounded(Palette.WARN_TINT, 12)
                    setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12))
                }
                tip.addView(ui.text("\"גישה להתראות\" אפורה?", 14f, Palette.WARN, bold = true))
                tip.addView(ui.text("בפרטי האפליקציה: ⋮ למעלה ← 'אפשר הגדרות מוגבלות', ואז לחזור לכאן.", 13.5f, Palette.TEXT), ui.lp(top = 2))
                tip.addView(ui.button("פתח את פרטי האפליקציה", Kind.GHOST) { Permissions.openAppDetails(this) }.apply { minHeight = ui.dp(40) }, ui.lp(top = 8))
                perms.addView(tip, ui.lp(top = 14))
            }
            homeBox.addView(perms, ui.lp(top = 12))
        }

        // Last call
        val last = store.logEntries().firstOrNull { it.level == AlertLevel.CRITICAL }
        val lastCard = ui.card()
        lastCard.addView(ui.cardTitle("קריאה אחרונה", Palette.MAGENTA, last?.let { ago(it.at) + " · " + fmt(it.at, "dd/MM HH:mm") }))
        if (last == null) {
            lastCard.addView(ui.help("עוד לא התקבלה קריאה. אפשר לבדוק עם \"התראת ניסיון\"."), ui.lp(top = 10))
        } else {
            val a = AlertParser.parse(last.preview, triggers(), c.extraCities)
            lastCard.addView(ui.text(a?.header ?: last.preview.lineSequence().first(), 17f, Palette.DANGER, bold = true), ui.lp(top = 12))
            a?.eventType?.let { lastCard.addView(ui.text(it, 15.5f, Palette.TEXT), ui.lp(top = 4)) }
            a?.addressLine?.let {
                val row = ui.hbox()
                row.addView(ui.icon(R.drawable.ic_pin, Palette.TEXT2, 18))
                row.addView(ui.text(it, 15f, Palette.TEXT2), ui.lp(w = -2).apply { marginStart = ui.dp(6) })
                lastCard.addView(row, ui.lp(top = 6))
            }
            a?.navigationQuery?.let { q ->
                lastCard.addView(ui.buttonRow(
                    ui.button("Waze", Kind.SECONDARY) { CallActions.navigate(this, q, waze = true) }.apply { minHeight = ui.dp(44) },
                    ui.button("Maps", Kind.SECONDARY) { CallActions.navigate(this, q, waze = false) }.apply { minHeight = ui.dp(44) },
                    ui.button("העתק", Kind.SECONDARY) { CallActions.copyAddress(this, q) }.apply { minHeight = ui.dp(44) },
                ), ui.lp(top = 14))
            }
        }
        lastCard.addView(ui.button("ליומן המלא", Kind.GHOST) { showTab(2) }.apply { minHeight = ui.dp(42) }, ui.lp(top = 10))
        homeBox.addView(lastCard, ui.lp(top = 12))
    }

    /**
     * "Last message from the group: 5 min ago". If the group has been quiet
     * for a day, it may be muted in WhatsApp, which would also hide calls.
     */
    private fun activityLine(): View {
        val last = maxOf(store.lastGroupMessageAt, store.logEntries().firstOrNull()?.at ?: 0L)
        val now = System.currentTimeMillis()
        val quiet = QuietCheck.tooQuiet(last, now, java.util.TimeZone.getDefault().getOffset(now).toLong())
        val box = ui.vbox().apply {
            background = ui.rounded(if (quiet) Palette.WARN_TINT else Color.WHITE, 16, if (quiet) 0 else Palette.STROKE)
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        }
        val row = ui.hbox()
        val dot = when { quiet -> Palette.WARN; last == 0L -> Palette.TEXT3; else -> Palette.OK }
        row.addView(View(this).apply { background = ui.rounded(dot, 5) }, LinearLayout.LayoutParams(ui.dp(10), ui.dp(10)))
        val line = if (last == 0L) "עוד לא הגיעו הודעות מהקבוצה" else "הודעה אחרונה מהקבוצה ${ago(last)}"
        row.addView(ui.text(line, 14.5f, Palette.TEXT, bold = true), ui.lp(0, weight = 1f).apply { marginStart = ui.dp(10) })
        box.addView(row)
        if (quiet) box.addView(ui.text(
            "עברו יותר מיומיים בלי הודעות (בלי לספור שישי ושבת). כדאי לבדוק בוואטסאפ שהקבוצה לא מושתקת, כי השתקה מסתירה גם קריאות.",
            13f, Palette.TEXT2), ui.lp(top = 6))
        return box
    }

    private data class Quad(val a: Int, val b: Int, val c: String, val d: String)

    private fun pauseDialog() {
        val labels = arrayOf("לשעה", "ל-3 שעות", "עד 7:00 בבוקר")
        AlertDialog.Builder(this)
            .setTitle("להשהות את הצליל?")
            .setItems(labels) { _, i ->
                when (i) { 0 -> pauseFor(60); 1 -> pauseFor(180); else -> pauseUntilMorning() }
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

    // ======================= settings =======================

    private fun buildSettings() {
        val c = store.config()
        val p = c.profiles.first()
        val box = settingsBox
        val changed: () -> Unit = { scheduleSave() }

        // --- Sound and alarm ---
        val s = ui.card()
        s.addView(ui.cardTitle("צליל ואזעקה", Palette.MAGENTA, "מה קורה כשמגיעה קריאה"))
        s.addView(ui.label("צליל"), ui.lp(top = 14))
        selectedSound = c.alarm.sound
        soundRows = ui.vbox()
        s.addView(soundRows, ui.lp(top = 6))
        s.addView(ui.label("כמה פעמים להשמיע"), ui.lp(top = 16))
        val repIdx = repeatValues.indexOf(c.alarm.repeat).let { if (it < 0) 0 else it }
        repeatSeg = ui.Segmented(listOf("פעם", "פעמיים", "3 פעמים", "עד השתקה"), repIdx) { scheduleSave() }
        s.addView(repeatSeg.view, ui.lp(top = 8))
        repeatNote = ui.help("")
        s.addView(repeatNote, ui.lp(top = 4))
        renderSoundRows()

        val volLabel = ui.label("עוצמה: ${c.alarm.volumePercent}%")
        s.addView(volLabel, ui.lp(top = 16))
        volumeSeek = ui.slider(90, c.alarm.volumePercent - 10) { v, done ->
            volLabel.text = "עוצמה: ${v + 10}%"
            if (done) scheduleSave()
        }
        s.addView(volumeSeek, ui.lp(top = 4))
        durationEdit = ui.field(c.alarm.durationSeconds.toString(), "30", number = true, onChange = changed)
        ui.labeledField(s, "משך מקסימלי בשניות", durationEdit, "כמה זמן צליל רציף, פנס ורטט נמשכים אם לא משתיקים.")
        s.addView(ui.divider(), ui.lp(h = 1, top = 14))
        overrideSwitch = addSwitch(s, "לצלצל גם במצב שקט / נא לא להפריע", "המצב הקודם חוזר אחרי הקריאה", c.alarm.overrideSilent)
        flashSwitch = addSwitch(s, "הבהוב פנס", null, c.alarm.flashTorch)
        vibrateSwitch = addSwitch(s, "רטט", null, c.alarm.vibrate)
        fullScreenSwitch = addSwitch(s, "מסך מלא כשהטלפון נעול", "מסך אדום עם הכתובת וכפתורי ניווט", c.alarm.fullScreen, last = true)
        box.addView(s, ui.lp(top = 10))

        // --- Night hours ---
        night = c.alarm.night
        val n = ui.card()
        n.addView(ui.cardTitle("שעות לילה", Palette.NAVY, "בלי צליל, או צליל שקט יותר, בשעות שבוחרים"))
        ui.switchRow("להפעיל שעות לילה", null, night.enabled) { on ->
            night = night.copy(enabled = on); renderNight(); scheduleSave()
        }.let { (row, _) -> n.addView(row, ui.lp(top = 6)) }
        nightBox = ui.vbox()
        n.addView(nightBox)
        renderNight()
        box.addView(n, ui.lp(top = 12))

        // --- Quick reply ---
        val q = ui.card()
        q.addView(ui.cardTitle("תשובה מהירה", Palette.BLUE, "כפתור במסך הקריאה ששולח לקבוצה בלי לפתוח את וואטסאפ"))
        quickRepliesEdit = ui.field(c.alarm.quickReplies.joinToString("\n"), "בדרך", multiline = true, onChange = changed)
        ui.labeledField(q, "טקסט הכפתור", quickRepliesEdit, "שורה לכל תשובה, עד 3. ריק = בלי כפתור. ההודעה נשלחת מהוואטסאפ שלך רק כשלוחצים.")
        box.addView(q, ui.lp(top = 12))

        // --- Which messages ---
        val a = ui.card()
        a.addView(ui.cardTitle("אזור וקריאות חוזרות", Palette.GREEN, "לא חובה. ריק = כל הקריאות"))
        regionsEdit = ui.field(p.area.regions.joinToString(", "), "למשל: דן, מרכז", onChange = changed)
        ui.labeledField(a, "אזורים", regionsEdit, "מופרדים בפסיק, כמו בכותרת \"מוקד חירום דן\".")
        citiesEdit = ui.field(p.area.cities.joinToString(", "), "למשל: בני ברק, רמת גן", onChange = changed)
        ui.labeledField(a, "ערים", citiesEdit, "מופרדות בפסיק.")
        a.addView(ui.label("קריאה מחוץ לאזור שלך"), ui.lp(top = 16))
        outOfAreaSeg = ui.Segmented(listOf("להתעלם", "התראה רגילה"), if (p.area.outOfAreaLevel == AlertLevel.IGNORE) 0 else 1) { scheduleSave() }
        a.addView(outOfAreaSeg.view, ui.lp(top = 8))
        a.addView(ui.label("קריאה חוזרת של מוקדן"), ui.lp(top = 16))
        a.addView(ui.help("🚨 בלי כותרת, למשל \"מי יוצא?\""), ui.lp(top = 2))
        val recall = p.rules.firstOrNull { it.id == "recall" }
        recallSeg = ui.Segmented(
            listOf("להתעלם", "התראה", "אזעקה"),
            when { recall == null || !recall.enabled -> 0; recall.level == AlertLevel.CRITICAL -> 2; else -> 1 },
        ) { scheduleSave() }
        a.addView(recallSeg.view, ui.lp(top = 8))
        box.addView(a, ui.lp(top = 12))

        // --- Updates ---
        val u = ui.card()
        u.addView(ui.cardTitle("גרסה ועדכונים", Palette.BLUE, null))
        updateBox = ui.vbox()
        u.addView(updateBox, ui.lp(top = 6))
        box.addView(u, ui.lp(top = 12))
        updatesCard = u

        // --- Sharing and help ---
        val m = ui.card()
        m.addView(ui.cardTitle("שיתוף ועזרה", Palette.ORANGE, "העברת ההגדרות למתנדב אחר"))
        m.addView(ui.buttonRow(
            ui.button("ייצוא הגדרות", Kind.SECONDARY) { exportConfig() },
            ui.button("ייבוא", Kind.SECONDARY) { importConfig() },
        ), ui.lp(top = 14))
        m.addView(ui.button("איך האפליקציה עובדת", Kind.GHOST) { startActivity(Intent(this, WelcomeActivity::class.java)) }, ui.lp(top = 10))
        box.addView(m, ui.lp(top = 12))

        // --- About and feedback ---
        val ab = ui.card()
        ab.addView(ui.cardTitle("אודות ומשוב", Palette.GREEN, "הערות, הארות ורעיונות לשיפור יתקבלו בשמחה"))
        ab.addView(ui.buttonRow(
            ui.button("משוב בוואטסאפ", Kind.SECONDARY) { Feedback.whatsapp(this) },
            ui.button("משוב במייל", Kind.SECONDARY) { Feedback.email(this) },
        ), ui.lp(top = 14))
        val credit = ui.hbox()
        credit.addView(ImageView(this).apply { setImageResource(R.drawable.logo_mark) }, LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)))
        val creditText = ui.vbox()
        creditText.addView(ui.text("התראת חירום · גרסה ${Updater.installedVersionName(this)}", 14.5f, Palette.TEXT, bold = true))
        creditText.addView(ui.text("פיתוח: ${Feedback.DEVELOPER}", 13f, Palette.TEXT2), ui.lp(top = 1))
        credit.addView(creditText, ui.lp(0, weight = 1f).apply { marginStart = ui.dp(10) })
        ab.addView(credit, ui.lp(top = 16))
        ab.addView(ui.text(Feedback.DISCLAIMER, 12.5f, Palette.TEXT3), ui.lp(top = 10))
        box.addView(ab, ui.lp(top = 12))

        // --- Advanced (closed by default) ---
        val adv = ui.card()
        val advBody = ui.vbox().apply { visibility = View.GONE }
        val toggleLabel = ui.text("הצג", 14f, Palette.NAVY, bold = true).apply {
            setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6))
            background = ui.ripple(null, 12)
        }
        val openClose = {
            val open = advBody.visibility != View.VISIBLE
            advBody.visibility = if (open) View.VISIBLE else View.GONE
            toggleLabel.text = if (open) "הסתר" else "הצג"
        }
        toggleLabel.setOnClickListener { openClose() }
        val advHeader = ui.cardTitle("הגדרות מתקדמות", Palette.NAVY, "שם הקבוצה, כותרת הקריאה ועוד", toggleLabel)
        advHeader.setOnClickListener { openClose() }
        adv.addView(advHeader)
        adv.addView(advBody)

        val warn = ui.vbox().apply {
            background = ui.rounded(Palette.WARN_TINT, 12)
            setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12))
        }
        warn.addView(ui.text("שינוי כאן יכול לגרום לפספוס קריאות", 14f, Palette.WARN, bold = true))
        warn.addView(ui.text("ההגדרות האלה כבר מותאמות לקבוצת החירום של ידידים. משנים רק אם שם הקבוצה או נוסח הקריאה אצלך שונים.", 13.5f, Palette.TEXT), ui.lp(top = 2))
        advBody.addView(warn, ui.lp(top = 14))

        groupsEdit = ui.field(p.groupNames.joinToString("\n"), "ידידים - חירום", multiline = true, onChange = changed)
        ui.labeledField(advBody, "שם הקבוצה", groupsEdit, "מספיק חלק מהשם. שורה לכל קבוצה.")
        val dispatch = p.rules.firstOrNull { it.id == "dispatch" }
        triggersEdit = ui.field(
            (dispatch?.anyOf.orEmpty() + dispatch?.allOf.orEmpty()).filter { it.kind == MatchKind.STARTS_WITH }
                .joinToString("\n") { it.value }.ifEmpty { Defaults.TRIGGER },
            Defaults.TRIGGER, multiline = true, onChange = changed,
        )
        ui.labeledField(advBody, "כותרת קריאת מוקד", triggersEdit, "ההודעה צריכה להתחיל בזה (🚨 בהתחלה לא משנה). שורה לכל נוסח.")
        advBody.addView(ui.label("אפליקציות"), ui.lp(top = 16))
        ui.switchRow("וואטסאפ", null, Apps.WHATSAPP in p.apps) { appsChanged(it) }.let { (row, sw) -> waSwitch = sw; advBody.addView(row) }
        advBody.addView(ui.divider(), ui.lp(h = 1))
        ui.switchRow("וואטסאפ ביזנס", null, Apps.WHATSAPP_BUSINESS in p.apps) { appsChanged(it) }.let { (row, sw) -> wabSwitch = sw; advBody.addView(row) }
        extraCitiesEdit = ui.field(c.extraCities.joinToString(", "), "למשל: גבעת שמואל", onChange = changed)
        ui.labeledField(advBody, "ערים נוספות לזיהוי בכתובת", extraCitiesEdit,
            "האפליקציה מזהה את העיר בשורת הכתובת כדי לנווט נכון ולסנן לפי אזור. אם עיר שלך לא מזוהה (מופיעה בלי \"עיר\" בבדיקת הודעה), מוסיפים אותה כאן.")
        updateUrlEdit = ui.field(c.updates.manifestUrl, "https://…/update.json", ltr = true, onChange = changed)
        ui.labeledField(advBody, "כתובת קובץ העדכונים", updateUrlEdit, "ריק = הכתובת שמובנית בגרסה.")
        advBody.addView(ui.buttonRow(
            ui.button("עריכת קובץ ההגדרות", Kind.GHOST) { editJson() },
            ui.button("ברירת מחדל", Kind.GHOST) { resetDefaults() },
        ), ui.lp(top = 16))
        box.addView(adv, ui.lp(top = 12))
    }

    /** Night hours card body: shown only when night hours are on. */
    private fun renderNight() {
        nightBox.removeAllViews()
        if (!night.enabled) return
        nightBox.addView(ui.divider(), ui.lp(h = 1))

        fun timeButton(label: String, minute: Int, set: (Int) -> Unit): View {
            val col = ui.vbox()
            col.addView(ui.label(label))
            col.addView(ui.button(NightHours.format(minute), Kind.SECONDARY) {
                android.app.TimePickerDialog(this, { _, h, m -> set(h * 60 + m); renderNight(); scheduleSave() },
                    minute / 60, minute % 60, true).show()
            }.apply { textSize = 20f }, ui.lp(top = 6))
            return col
        }
        nightBox.addView(ui.buttonRow(
            timeButton("מהשעה", night.startMinute) { night = night.copy(startMinute = it) },
            timeButton("עד השעה", night.endMinute) { night = night.copy(endMinute = it) },
        ), ui.lp(top = 14))
        if (night.startMinute == night.endMinute) nightBox.addView(ui.help("שעת ההתחלה והסיום זהות, אז שעות הלילה לא פועלות."), ui.lp(top = 6))

        nightBox.addView(ui.label("מה קורה בשעות האלה"), ui.lp(top = 16))
        val modeSeg = ui.Segmented(listOf("צליל שקט", "בלי צליל"), if (night.mode == NightMode.SILENT) 1 else 0) { i ->
            night = night.copy(mode = if (i == 1) NightMode.SILENT else NightMode.SOFT); renderNight(); scheduleSave()
        }
        nightBox.addView(modeSeg.view, ui.lp(top = 8))

        if (night.mode == NightMode.SILENT) {
            val note = ui.vbox().apply {
                background = ui.rounded(Palette.WARN_TINT, 12)
                setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12))
            }
            note.addView(ui.text("קריאה בשעות האלה תגיע כהתראה רגילה, בלי צליל ובלי מסך אדום. היא נשמרת ביומן ובלשונית ראשי.", 13.5f, Palette.TEXT))
            nightBox.addView(note, ui.lp(top = 10))
            return
        }

        nightBox.addView(ui.label("צליל"), ui.lp(top = 16))
        nightBox.addView(soundPickerRow(night.sound, { AlarmController.preview(this, night.sound, night.volumePercent) }) {
            pickSound("צליל לשעות הלילה", night.sound, { AlarmController.preview(this, it, night.volumePercent) }) { id ->
                night = night.copy(sound = id); renderNight(); scheduleSave()
            }
        }, ui.lp(top = 6))
        if (!Sounds.isContinuous(night.sound)) {
            nightBox.addView(ui.label("כמה פעמים להשמיע"), ui.lp(top = 14))
            val reps = listOf(1, 2, 3)
            val seg = ui.Segmented(listOf("פעם", "פעמיים", "3 פעמים"), reps.indexOf(night.repeat).let { if (it < 0) 0 else it }) { i ->
                night = night.copy(repeat = reps[i]); scheduleSave()
            }
            nightBox.addView(seg.view, ui.lp(top = 8))
        }
        val volLabel = ui.label("עוצמה בלילה: ${night.volumePercent}%")
        nightBox.addView(volLabel, ui.lp(top = 14))
        nightBox.addView(ui.slider(90, night.volumePercent - 10) { v, done ->
            volLabel.text = "עוצמה בלילה: ${v + 10}%"
            if (done) { night = night.copy(volumePercent = v + 10); scheduleSave() }
        }, ui.lp(top = 4))
        nightBox.addView(ui.divider(), ui.lp(h = 1, top = 10))
        ui.switchRow("הבהוב פנס בלילה", null, night.flashTorch) { night = night.copy(flashTorch = it); scheduleSave() }
            .let { (row, _) -> nightBox.addView(row) }
        nightBox.addView(ui.divider(), ui.lp(h = 1))
        ui.switchRow("רטט בלילה", null, night.vibrate) { night = night.copy(vibrate = it); scheduleSave() }
            .let { (row, _) -> nightBox.addView(row) }
        nightBox.addView(ui.help("שאר ההגדרות, כמו צלצול במצב שקט ומסך מלא, נשארות כמו ביום."), ui.lp(top = 2))
    }

    private fun addSwitch(parent: LinearLayout, title: String, sub: String?, value: Boolean, last: Boolean = false): Toggle {
        val (row, sw) = ui.switchRow(title, sub, value) { scheduleSave() }
        parent.addView(row)
        if (!last) parent.addView(ui.divider(), ui.lp(h = 1))
        return sw
    }

    private fun appsChanged(@Suppress("UNUSED_PARAMETER") on: Boolean) {
        if (building) return
        if (!waSwitch.isChecked && !wabSwitch.isChecked) {
            toast("צריך לבחור לפחות אפליקציה אחת")
            waSwitch.isChecked = true
            return
        }
        scheduleSave()
    }

    /** The chosen sound as one compact row: tap to pick from a list, ▶ to hear it. */
    private fun renderSoundRows() {
        soundRows.removeAllViews()
        soundRows.addView(soundPickerRow(selectedSound, { preview(selectedSound) }) {
            pickSound("צליל לקריאה", selectedSound, { preview(it) }) { id ->
                selectedSound = id; renderSoundRows(); scheduleSave()
            }
        })
        val continuous = Sounds.isContinuous(selectedSound)
        if (::repeatSeg.isInitialized) {
            repeatSeg.setEnabled(!continuous)
            repeatNote.text = if (continuous) "צליל רציף מתנגן עד שמשתיקים או עד שהזמן נגמר." else "צליל קצר, כמו זימונית. אחריו הטלפון חוזר למצב הקודם."
        }
    }

    private fun soundName(id: String) = Sounds.find(id)?.hebrew ?: "צליל מותאם (מקובץ ההגדרות)"

    private fun soundPill(id: String) =
        if (Sounds.isContinuous(id)) ui.pill("רציף", Palette.MAGENTA, Color.parseColor("#F7E9F2"))
        else ui.pill("קצר", Palette.OK, Palette.OK_TINT)

    /** A dropdown-like field with the sound's name and kind, and a play button beside it. */
    private fun soundPickerRow(id: String, onPlay: () -> Unit, onOpen: () -> Unit): LinearLayout {
        val row = ui.hbox()
        val field = ui.hbox().apply {
            background = ui.ripple(ui.rounded(Palette.FIELD, 12, Palette.STROKE), 12)
            setPadding(ui.dp(14), ui.dp(12), ui.dp(12), ui.dp(12))
            setOnClickListener { onOpen() }
            contentDescription = "בחירת צליל: ${soundName(id)}"
        }
        field.addView(ui.text(soundName(id), 16f, Palette.TEXT, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
            ui.lp(0, weight = 1f))
        field.addView(soundPill(id), ui.lp(w = -2).apply { marginStart = ui.dp(8) })
        field.addView(ui.text("▾", 18f, Palette.NAVY, bold = true), ui.lp(w = -2).apply { marginStart = ui.dp(8) })
        row.addView(field, ui.lp(0, weight = 1f))
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
            background = ui.ripple(ui.rounded(Palette.NAVY, 12), 12, 0x33FFFFFF)
            contentDescription = "השמע"
            setOnClickListener { onPlay() }
        }, LinearLayout.LayoutParams(ui.dp(50), ui.dp(50)).apply { marginStart = ui.dp(10) })
        return row
    }

    /** List of sounds in a dialog; choosing one plays it, "בחר" keeps it. */
    private fun pickSound(title: String, current: String, play: (String) -> Unit, onPick: (String) -> Unit) {
        val options = Sounds.all.toMutableList()
        if (Sounds.find(current) == null) options.add(SoundOption(current, soundName(current), null, continuous = false))
        val labels = options.map { it.hebrew + if (it.continuous) "  · רציף" else "  · קצר" }.toTypedArray()
        var chosen = options.indexOfFirst { it.id == current }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels, chosen) { _, i -> chosen = i; play(options[i].id) }
            .setPositiveButton("בחר") { _, _ -> if (chosen >= 0) onPick(options[chosen].id) }
            .setNegativeButton("ביטול", null)
            .show()
    }

    private fun preview(sound: String) {
        val vol = if (::volumeSeek.isInitialized) volumeSeek.progress + 10 else store.config().alarm.volumePercent
        AlarmController.preview(this, sound, vol)
    }

    // ---- saving ----

    private var savePending = false
    private val saveRunnable = Runnable { save() }

    private fun scheduleSave() {
        if (building) return
        savePending = true
        main.removeCallbacks(saveRunnable)
        main.postDelayed(saveRunnable, 700)
    }

    private fun save() {
        savePending = false
        val c = store.config()
        val p = c.profiles.first()
        val triggers = lines(triggersEdit).ifEmpty { listOf(Defaults.TRIGGER) }
        val apps = listOfNotNull(Apps.WHATSAPP.takeIf { waSwitch.isChecked }, Apps.WHATSAPP_BUSINESS.takeIf { wabSwitch.isChecked })
            .ifEmpty { listOf(Apps.WHATSAPP) }

        var rules = p.rules
        val dIdx = rules.indexOfFirst { it.id == "dispatch" }
        val triggerMatchers = triggers.map { TextMatcher(MatchKind.STARTS_WITH, it, MatchScope.FIRST_LINE) }
        rules = if (dIdx >= 0) rules.toMutableList().also {
            it[dIdx] = it[dIdx].copy(anyOf = triggerMatchers, allOf = it[dIdx].allOf.filter { m -> m.kind != MatchKind.STARTS_WITH })
        } else listOf(Defaults.dispatchRule(triggers)) + rules

        val recallChoice = recallSeg.selected
        val rIdx = rules.indexOfFirst { it.id == "recall" }
        val recallLevel = if (recallChoice == 2) AlertLevel.CRITICAL else AlertLevel.NORMAL
        rules = if (rIdx >= 0) rules.toMutableList().also {
            it[rIdx] = it[rIdx].copy(enabled = recallChoice != 0, level = recallLevel)
        } else if (recallChoice != 0) rules + Defaults.recallRule(recallLevel) else rules

        val newProfile = p.copy(
            groupNames = lines(groupsEdit),
            apps = apps,
            rules = rules,
            area = p.area.copy(
                regions = csv(regionsEdit),
                cities = csv(citiesEdit),
                outOfAreaLevel = if (outOfAreaSeg.selected == 0) AlertLevel.IGNORE else AlertLevel.NORMAL,
            ),
        )
        val updated = c.copy(
            profiles = listOf(newProfile) + c.profiles.drop(1),
            alarm = c.alarm.copy(
                durationSeconds = durationEdit.text.toString().toIntOrNull()?.coerceIn(5, 600) ?: c.alarm.durationSeconds,
                volumePercent = volumeSeek.progress + 10,
                sound = selectedSound,
                repeat = repeatValues[repeatSeg.selected],
                overrideSilent = overrideSwitch.isChecked,
                flashTorch = flashSwitch.isChecked,
                vibrate = vibrateSwitch.isChecked,
                fullScreen = fullScreenSwitch.isChecked,
                quickReplies = lines(quickRepliesEdit).take(3),
                night = night,
            ),
            updates = c.updates.copy(manifestUrl = updateUrlEdit.text.toString().trim()),
            extraCities = csv(extraCitiesEdit),
        )
        if (updated == c) return
        store.saveConfig(updated)
        UpdateJobService.schedule(this)
        flashSaved()
    }

    private fun flashSaved() {
        savedBadge.animate().cancel()
        savedBadge.alpha = 1f
        savedBadge.animate().alpha(0f).setStartDelay(1400).setDuration(400).start()
    }

    private fun pauseFor(minutes: Int) = setPause(System.currentTimeMillis() + minutes * 60_000L)

    private fun pauseUntilMorning() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 7); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
        }
        setPause(cal.timeInMillis)
    }

    private fun setPause(until: Long) {
        val c = store.config()
        store.saveConfig(c.copy(alarm = c.alarm.copy(pausedUntilMillis = until)))
        refreshHome()
    }

    // ======================= log and tester =======================

    private fun buildLog(page: LinearLayout) {
        val t = ui.card()
        t.addView(ui.cardTitle("בדיקת הודעה", Palette.BLUE, "הדבק הודעה וראה מה האפליקציה הייתה עושה"))
        val p = store.config().profiles.first()
        val testGroup = ui.field(p.groupNames.firstOrNull()?.let { "$it דן" } ?: "", "שם הקבוצה")
        ui.labeledField(t, "קבוצה", testGroup)
        val testText = ui.field("", "טקסט ההודעה", multiline = true)
        ui.labeledField(t, "הודעה", testText)
        val result = ui.vbox().apply { visibility = View.GONE }
        t.addView(ui.button("בדוק", Kind.PRIMARY) { showTestResult(result, testGroup.text.toString(), testText.text.toString()) }, ui.lp(top = 14))
        t.addView(result, ui.lp(top = 12))
        page.addView(t, ui.lp(top = 10))

        val l = ui.card()
        val clear = ui.text("נקה", 14f, Palette.NAVY, bold = true).apply {
            setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6))
            background = ui.ripple(null, 12)
            setOnClickListener { store.clearLog(); refreshLog() }
        }
        l.addView(ui.cardTitle("יומן", Palette.ORANGE, "הודעות מהקבוצה ומה הוחלט. נשמר רק בטלפון.", clear))
        logList = ui.vbox()
        l.addView(logList, ui.lp(top = 6))
        page.addView(l, ui.lp(top = 12))
    }

    private fun showTestResult(box: LinearLayout, group: String, text: String) {
        box.removeAllViews()
        box.visibility = View.VISIBLE
        if (text.isBlank()) {
            box.addView(ui.help("הדבק טקסט של הודעה."))
            return
        }
        val engine = RuleEngine(store.config(), DuplicateTracker(), store::localOffset)
        val now = System.currentTimeMillis()
        val d = engine.evaluate(IncomingMessage(Apps.WHATSAPP, group, true, "בדיקה", false, text, now), now)
        val (fg, bg) = levelColors(d.level)
        box.background = ui.rounded(bg, 12)
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        box.addView(ui.text(levelLabel(d.level), 16f, fg, bold = true))
        box.addView(ui.text(d.reason, 14f, Palette.TEXT), ui.lp(top = 2))
        d.alert?.let { a ->
            val lines = listOfNotNull(
                a.region?.let { "אזור: $it" }, a.addressLine?.let { "כתובת: $it" }, a.city?.let { "עיר: $it" },
                a.eventType?.let { "אירוע: $it" }, a.navigationQuery?.let { "ניווט אל: $it" },
            )
            if (lines.isNotEmpty()) box.addView(ui.text(lines.joinToString("\n"), 14f, Palette.TEXT2), ui.lp(top = 8))
        }
    }

    private fun levelLabel(l: AlertLevel) = when (l) {
        AlertLevel.CRITICAL -> "🚨 אזעקה"
        AlertLevel.NORMAL -> "🔔 התראה רגילה"
        else -> "בלי התראה"
    }

    private fun levelColors(l: AlertLevel): Pair<Int, Int> = when (l) {
        AlertLevel.CRITICAL -> Palette.DANGER to Palette.DANGER_TINT
        AlertLevel.NORMAL -> Palette.WARN to Palette.WARN_TINT
        else -> Palette.TEXT2 to Palette.FIELD
    }

    private fun refreshLog() {
        if (!::logList.isInitialized) return
        logList.removeAllViews()
        val entries = store.logEntries()
        if (entries.isEmpty()) {
            logList.addView(ui.help("עדיין אין הודעות ביומן. הודעות מהקבוצה יופיעו כאן."), ui.lp(top = 8))
            return
        }
        entries.take(30).forEachIndexed { i, e ->
            if (i > 0) logList.addView(ui.divider(), ui.lp(h = 1))
            val (fg, bg) = levelColors(e.level)
            val row = ui.vbox().apply { setPadding(0, ui.dp(10), 0, ui.dp(10)) }
            val top = ui.hbox()
            top.addView(ui.pill(levelLabel(e.level), fg, bg))
            top.addView(ui.text(e.reason, 13f, Palette.TEXT2), ui.lp(0, weight = 1f).apply { marginStart = ui.dp(8) })
            top.addView(ui.text(fmt(e.at, "dd/MM HH:mm"), 12.5f, Palette.TEXT3))
            row.addView(top)
            row.addView(ui.text(e.preview.replace('\n', ' '), 14.5f, if (e.level == AlertLevel.CRITICAL) Palette.TEXT else Palette.TEXT2).apply {
                maxLines = 3
                if (e.level == AlertLevel.CRITICAL) typeface = ui.medium
            }, ui.lp(top = 6))
            row.addView(ui.text(e.chat, 12f, Palette.TEXT3), ui.lp(top = 2))
            logList.addView(row)
        }
    }

    // ======================= updates =======================

    private fun refreshUpdate() {
        if (!::updateBox.isInitialized) return
        updateBox.removeAllViews()
        updateBox.addView(ui.text("גרסה מותקנת: ${Updater.installedVersionName(this)}", 15f, Palette.TEXT))
        val url = Updater.manifestUrl(this)
        if (!url.startsWith("https://")) {
            updateBox.addView(ui.help("לא הוגדרה כתובת עדכונים, אז האפליקציה לא בודקת גרסאות חדשות."), ui.lp(top = 4))
            return
        }
        val last = store.lastUpdateCheck
        if (last > 0) updateBox.addView(ui.help("נבדק לאחרונה: ${fmt(last, "dd/MM HH:mm")}"), ui.lp(top = 2))
        val pending = Updater.pending(this)
        val status = ui.text(if (pending != null) "גרסה ${pending.versionName} זמינה\n${pending.notes}".trim() else "", 14f, Palette.OK, bold = true)
        if (pending != null) updateBox.addView(status, ui.lp(top = 8))
        val buttons = mutableListOf<View>()
        if (pending != null) buttons.add(ui.button("עדכן ל-${pending.versionName}", Kind.PRIMARY) { installUpdate(status) })
        buttons.add(ui.button("בדוק עכשיו", Kind.SECONDARY) {
            status.text = "בודק…"
            Thread {
                val r = runCatching { Updater.check(this) }
                main.post {
                    r.onSuccess { if (it == null) toast("יש לך את הגרסה האחרונה") }
                        .onFailure { toast("הבדיקה נכשלה: ${it.message}") }
                    refreshUpdate()
                    refreshHome()
                }
            }.start()
        })
        updateBox.addView(ui.buttonRow(*buttons.toTypedArray()), ui.lp(top = 12))
        if (pending == null) updateBox.addView(status)
    }

    private fun installUpdate(status: TextView) {
        val info = Updater.pending(this) ?: return
        if (!Compat.canRequestPackageInstalls(packageManager)) {
            AlertDialog.Builder(this)
                .setTitle("אישור התקנת עדכונים")
                .setMessage("כדי לעדכן מתוך האפליקציה, צריך לאשר לה פעם אחת 'התקנת אפליקציות לא מוכרות'. אחרי האישור, חזור לכאן ולחץ שוב על עדכון.")
                .setPositiveButton("פתח הגדרה") { _, _ -> Permissions.openInstallUnknownApps(this) }
                .setNegativeButton("ביטול", null)
                .show()
            return
        }
        Thread {
            val r = runCatching { Updater.downloadAndInstall(this, info) { msg -> main.post { status.text = msg } } }
            main.post { r.onFailure { status.text = "העדכון נכשל: ${it.message}" } }
        }.start()
    }

    // ======================= config sharing =======================

    private fun exportConfig() {
        main.removeCallbacks(saveRunnable); save()
        val c = store.config()
        val shareable = c.copy(alarm = c.alarm.copy(pausedUntilMillis = 0))
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ConfigCodec.encode(shareable)),
            "שליחת ההגדרות",
        ))
    }

    private fun importConfig() = jsonDialog("ייבוא הגדרות", "", "הדבק כאן את ההגדרות שקיבלת")

    private fun editJson() {
        main.removeCallbacks(saveRunnable); save()
        jsonDialog("עריכה מתקדמת", ConfigCodec.encode(store.config()), null)
    }

    private fun jsonDialog(title: String, initial: String, hintText: String?) {
        val e = EditText(this).apply {
            setText(initial)
            hint = hintText
            textSize = 12f
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            minLines = 8
            setHorizontallyScrolling(false)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(e)
            .setPositiveButton("שמור") { _, _ ->
                runCatching { ConfigCodec.decode(e.text.toString()) }
                    .onSuccess { applyConfig(it); toast("ההגדרות נשמרו") }
                    .onFailure { toast("שגיאה בהגדרות: ${it.message}") }
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

    private fun resetDefaults() {
        AlertDialog.Builder(this)
            .setMessage("להחזיר את כל ההגדרות לברירת המחדל?")
            .setPositiveButton("כן") { _, _ -> applyConfig(Defaults.config()) }
            .setNegativeButton("לא", null)
            .show()
    }

    private fun applyConfig(c: AppConfig) {
        main.removeCallbacks(saveRunnable)
        store.saveConfig(c)
        buildAll()
        onResume()
    }

    // ======================= helpers =======================

    private fun triggers(): List<String> {
        val d = store.config().profiles.first().rules.firstOrNull { it.id == "dispatch" }
        return (d?.anyOf.orEmpty() + d?.allOf.orEmpty()).filter { it.kind == MatchKind.STARTS_WITH }.map { it.value }
            .ifEmpty { listOf(Defaults.TRIGGER) }
    }

    private fun ago(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60_000
        return when {
            m < 1 -> "עכשיו"
            m < 60 -> if (m == 1L) "לפני דקה" else "לפני $m דק'"
            m < 120 -> "לפני שעה"
            m < 180 -> "לפני שעתיים"
            m < 24 * 60 -> "לפני ${m / 60} שעות"
            m < 48 * 60 -> "אתמול"
            else -> "לפני ${m / (24 * 60)} ימים"
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun fmt(t: Long, p: String) = SimpleDateFormat(p, Locale.getDefault()).format(Date(t))
    private fun lines(e: EditText) = e.text.toString().split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    private fun csv(e: EditText) = e.text.toString().split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val EXTRA_OPEN_UPDATES = "open_updates"

        fun pending(ctx: Context, openUpdates: Boolean = false): PendingIntent =
            PendingIntent.getActivity(
                ctx, if (openUpdates) 11 else 10,
                Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN_UPDATES, openUpdates)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or Compat.FLAG_IMMUTABLE,
            )
    }
}
