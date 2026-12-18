package il.volunteer.alert

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import il.volunteer.alert.Ui.Kind

/**
 * Friendly first-run walkthrough: what the app does, why the WhatsApp group
 * must not be muted, each permission in one line with a button, and a test.
 * Shown once after install (and after updating from a version without it);
 * can be opened again from Settings.
 */
class WelcomeActivity : Activity() {

    private val ui by lazy { Ui(this) }
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var dots: LinearLayout
    private lateinit var nextBtn: android.widget.TextView
    private lateinit var backBtn: android.widget.TextView
    private var step = 0
    private val steps = 4

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        step = savedInstanceState?.getInt("step") ?: 0

        val root = ui.vbox().apply { setBackgroundColor(Color.WHITE) }
        root.addView(ui.brandStripe())
        dots = ui.hbox().apply { setGravity(Gravity.CENTER) ; setPadding(0, ui.dp(16), 0, ui.dp(4)) }
        root.addView(dots)
        scroll = ScrollView(this).apply { isFillViewport = true }
        body = ui.vbox().apply { setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(24)) }
        scroll.addView(body)
        root.addView(scroll, ui.lp(h = 0, weight = 1f))

        root.addView(ui.divider(), ui.lp(h = 1))
        val bar = ui.hbox().apply { setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(12)) }
        backBtn = ui.button("הקודם", Kind.GHOST) { go(step - 1) }
        nextBtn = ui.button("הבא", Kind.PRIMARY) { if (step == steps - 1) finishWelcome() else go(step + 1) }
        bar.addView(backBtn, ui.lp(0, weight = 1f))
        bar.addView(nextBtn, ui.lp(0, weight = 1.6f).apply { marginStart = ui.dp(10) })
        root.addView(bar)
        setContentView(root)
        render()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("step", step)
    }

    override fun onResume() {
        super.onResume()
        if (step == 2) render() // back from a settings screen: refresh the ticks
    }

    override fun onBackPressed() {
        if (step > 0) go(step - 1) else finishWelcome()
    }

    private fun go(i: Int) {
        step = i.coerceIn(0, steps - 1)
        render()
        scroll.scrollTo(0, 0)
    }

    private fun finishWelcome() {
        Store.get(this).welcomeDone = true
        finish()
    }

    private fun render() {
        body.removeAllViews()
        dots.removeAllViews()
        for (i in 0 until steps) {
            dots.addView(View(this).apply { background = ui.rounded(if (i == step) Palette.NAVY else Palette.STROKE, 4) },
                LinearLayout.LayoutParams(ui.dp(if (i == step) 22 else 8), ui.dp(8)).apply { marginStart = ui.dp(3); marginEnd = ui.dp(3) })
        }
        backBtn.visibility = if (step == 0) View.INVISIBLE else View.VISIBLE
        nextBtn.text = when (step) { 0 -> "בואו נתחיל"; steps - 1 -> "סיום"; else -> "הבא" }
        when (step) {
            0 -> intro()
            1 -> dontMute()
            2 -> permissions()
            else -> ready()
        }
    }

    // ---------- pages ----------

    private fun hero(iconRes: Int?, emoji: String?, title: String, sub: String) {
        val circle = FrameLayout(this).apply { background = ui.rounded(Palette.NAVY_TINT, 44) }
        if (iconRes != null) circle.addView(ImageView(this).apply { setImageResource(iconRes) },
            FrameLayout.LayoutParams(ui.dp(52), ui.dp(52), Gravity.CENTER))
        else circle.addView(ui.text(emoji ?: "", 38f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER },
            FrameLayout.LayoutParams(-1, -1))
        body.addView(circle, LinearLayout.LayoutParams(ui.dp(88), ui.dp(88)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ui.dp(12) })
        body.addView(ui.text(title, 24f, Palette.NAVY, bold = true).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER }, ui.lp(top = 16))
        body.addView(ui.text(sub, 16f, Palette.TEXT2).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER }, ui.lp(top = 8))
    }

    private fun point(emoji: String, title: String, text: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(ui.text(emoji, 22f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER },
            LinearLayout.LayoutParams(ui.dp(36), -2))
        val col = ui.vbox()
        col.addView(ui.text(title, 16f, Palette.TEXT, bold = true))
        col.addView(ui.text(text, 14.5f, Palette.TEXT2), ui.lp(top = 2))
        row.addView(col, ui.lp(0, weight = 1f).apply { marginStart = ui.dp(10) })
        body.addView(row, ui.lp(top = 18))
    }

    private fun intro() {
        hero(R.drawable.logo_mark, null, "התראת חירום", "מצלצלת רק כשמגיעה קריאת מוקד בקבוצת החירום, ושאר השיח עובר בשקט.")
        point("🚨", "קריאת מוקד", "צליל, פנס ורטט, ומסך עם הכתובת וכפתורי ניווט.")
        point("💬", "\"בדרך\", תודה ותיוגים", "בלי שום צליל. הם נשמרים ביומן בלבד.")
        point("🔕", "גם במצב שקט", "האפליקציה מצלצלת גם כשהטלפון על שקט או נא לא להפריע, ואחרי הקריאה מחזירה אותו בדיוק למצב שהיה.")
        point("🔒", "הכל נשאר בטלפון", "האפליקציה רק קוראת את ההתראות של וואטסאפ. שום הודעה לא נשלחת לשום מקום, חוץ מ\"בדרך\" כשאתם לוחצים עליו.")
        body.addView(ui.text(Feedback.SHORT_DISCLAIMER, 12.5f, Palette.TEXT3).apply {
            gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER
        }, ui.lp(top = 24))
    }

    private fun dontMute() {
        hero(null, "⚠️", "לא להשתיק את הקבוצה", "האפליקציה שומעת רק הודעות שוואטסאפ מציג כהתראה. קבוצה מושתקת לא מציגה התראות, ואז גם קריאות לא יגיעו.")
        val box = ui.vbox().apply {
            background = ui.rounded(Palette.FIELD, 16, Palette.STROKE)
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16))
        }
        box.addView(ui.text("כדי שהקבוצה לא תצפצף על כל הודעה:", 15.5f, Palette.TEXT, bold = true))
        val steps = listOf(
            "פותחים את הקבוצה בוואטסאפ ולוחצים על שם הקבוצה למעלה",
            "\"התראות מותאמות אישית\" ומסמנים \"השתמש בהתראות מותאמות אישית\"",
            "צליל התראה: ללא. רטט: כבוי",
        )
        steps.forEachIndexed { i, t ->
            val row = ui.hbox()
            row.addView(ui.text("${i + 1}", 13f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER
                background = ui.rounded(Palette.NAVY, 12)
            }, LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)))
            row.addView(ui.text(t, 14.5f, Palette.TEXT), ui.lp(0, weight = 1f).apply { marginStart = ui.dp(10) })
            box.addView(row, ui.lp(top = 10))
        }
        box.addView(ui.text("כך ההודעות ממשיכות להגיע בשקט, והאפליקציה מצלצלת רק על קריאות.", 14f, Palette.OK, bold = true), ui.lp(top = 12))
        body.addView(box, ui.lp(top = 20))
        val no = ui.vbox().apply {
            background = ui.rounded(Palette.DANGER_TINT, 16)
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14))
        }
        no.addView(ui.text("לא לבחור \"השתק\" בקבוצה", 15f, Palette.DANGER, bold = true))
        no.addView(ui.text("וגם לא לכבות לוואטסאפ את ההתראות בהגדרות הטלפון.", 14f, Palette.TEXT), ui.lp(top = 2))
        body.addView(no, ui.lp(top = 12))
    }

    private fun permissions() {
        hero(null, "🔐", "הרשאות", "כמה אישורים חד פעמיים. לוחצים \"אשר\", מאשרים, וחוזרים לכאן.")
        for (item in Permissions.items) {
            val granted = item.granted(this)
            val card = ui.hbox().apply {
                background = ui.rounded(if (granted) Palette.OK_TINT else Color.WHITE, 16, if (granted) 0 else Palette.STROKE)
                setPadding(ui.dp(14), ui.dp(12), ui.dp(12), ui.dp(12))
            }
            val col = ui.vbox()
            val title = ui.hbox()
            title.addView(ui.text(item.title, 15.5f, Palette.TEXT, bold = true))
            if (!item.required) title.addView(ui.pill("מומלץ", Palette.TEXT2, Palette.FIELD), ui.lp(w = -2).apply { marginStart = ui.dp(8) })
            col.addView(title)
            col.addView(ui.text(item.why, 13.5f, Palette.TEXT2), ui.lp(top = 3))
            card.addView(col, ui.lp(0, weight = 1f))
            if (granted) {
                card.addView(ui.icon(R.drawable.ic_check, Palette.OK, 28), LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)).apply { marginStart = ui.dp(10) })
            } else {
                card.addView(ui.button("אשר", if (item.required) Kind.PRIMARY else Kind.GHOST) { item.open(this) }.apply { minHeight = ui.dp(40) },
                    ui.lp(w = -2).apply { marginStart = ui.dp(10) })
            }
            body.addView(card, ui.lp(top = 12))
        }
        if (!WhatsAppListener.isEnabled(this) && Build.VERSION.SDK_INT >= 33) {
            val tip = ui.vbox().apply {
                background = ui.rounded(Palette.WARN_TINT, 14)
                setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(12))
            }
            tip.addView(ui.text("\"גישה להתראות\" אפורה ולא נלחצת?", 14.5f, Palette.WARN, bold = true))
            tip.addView(ui.text("זו הגנה של אנדרואיד לאפליקציות שלא הותקנו מהחנות. בפרטי האפליקציה לוחצים על ⋮ למעלה ← \"אפשר הגדרות מוגבלות\", ואז חוזרים לכאן ומאשרים.", 13.5f, Palette.TEXT), ui.lp(top = 2))
            tip.addView(ui.button("פתח את פרטי האפליקציה", Kind.GHOST) { Permissions.openAppDetails(this) }.apply { minHeight = ui.dp(40) }, ui.lp(top = 8))
            body.addView(tip, ui.lp(top = 14))
        }
    }

    private fun ready() {
        val ok = Permissions.allRequiredGranted(this)
        if (ok) hero(R.drawable.ic_check, null, "הכל מוכן", "האפליקציה מאזינה לקבוצה. כדאי לנסות פעם אחת איך זה נשמע.")
        else hero(null, "⏳", "כמעט מוכן", "חסרות עוד הרשאות, ובלעדיהן האפליקציה עלולה לפספס קריאה. אפשר להשלים אותן גם מהמסך הראשי.")
        (body.getChildAt(0) as? FrameLayout)?.let { c -> if (ok) { c.background = ui.rounded(Palette.OK, 44); (c.getChildAt(0) as? ImageView)?.imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE) } }
        body.addView(ui.button("🔔  התראת ניסיון", Kind.PRIMARY) { AlarmController.test(this) }, ui.lp(top = 24))
        if (!ok) body.addView(ui.button("חזרה להרשאות", Kind.SECONDARY) { go(2) }, ui.lp(top = 10))
        point("🏠", "לשונית ראשי", "מראה אם אתם מוגנים, מתי הגיעה ההודעה האחרונה מהקבוצה, והקריאה האחרונה עם ניווט.")
        point("🎵", "הגדרות", "בוחרים צליל קצר או רציף, עוצמה, שעות לילה שקטות, ו\"בדרך\" בלחיצה.")
        point("📋", "יומן ובדיקה", "אם קריאה לא צלצלה, היומן אומר למה.")
    }
}
