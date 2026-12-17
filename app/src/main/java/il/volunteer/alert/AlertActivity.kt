package il.volunteer.alert

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import il.volunteer.alert.core.Decision
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen alert page, shown over the lock screen. Any button (or a
 * volume key) silences the alarm; the details stay on screen.
 */
class AlertActivity : Activity() {

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Compat.showOverLockScreen(this)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(24))
        }
        setContentView(ScrollView(this).apply { addView(root) })
        handleAction(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAction(intent)
    }

    override fun onResume() {
        super.onResume()
        AlarmController.onStateChanged = { render() }
        render()
    }

    override fun onPause() {
        super.onPause()
        pulse?.cancel()
        if (AlarmController.onStateChanged != null) AlarmController.onStateChanged = null
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) && AlarmController.ringing) {
            AlarmController.stop(this)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun handleAction(i: Intent?) {
        val d = AlarmController.current
        when (i?.action) {
            ACTION_NAVIGATE -> { AlarmController.stop(this); d?.let { navigate(it, waze = true) } }
            ACTION_OPEN_CHAT -> { AlarmController.stop(this); openChat(d) }
        }
    }

    private var pulse: ObjectAnimator? = null

    private fun render() {
        val d = AlarmController.current
        root.removeAllViews()
        pulse?.cancel(); pulse = null
        if (d == null) {
            root.addView(text("אין קריאה פעילה", 22f, bold = true), lp(top = 40))
            root.addView(button("סגור", Style.GLASS) { finish() }, lp(top = 20))
            return
        }
        if (sentFor !== d) { sentReplies.clear(); sentFor = d }
        val a = d.alert
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(d.message.timestampMillis))

        // Top line: brand + time
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setGravity(Gravity.CENTER_VERTICAL) }
        top.addView(ImageView(this).apply {
            setImageResource(R.drawable.logo_mark)
            background = ui.rounded(Color.WHITE, 16)
            setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5))
        }, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)))
        top.addView(text("ידידים · קריאת חירום", 14f, bold = true, alpha = 0.9f), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
        top.addView(text(time, 16f, bold = true, alpha = 0.9f))
        root.addView(top)

        // Pulsing beacon while ringing
        val beacon = TextView(this).apply {
            text = "🚨"
            textSize = 40f
            gravity = Gravity.CENTER
            background = ui.rounded(0x33FFFFFF, 48)
        }
        root.addView(beacon, LinearLayout.LayoutParams(ui.dp(96), ui.dp(96)).apply { topMargin = ui.dp(22); gravity = Gravity.CENTER_HORIZONTAL })
        if (AlarmController.ringing) {
            pulse = ObjectAnimator.ofPropertyValuesHolder(
                beacon,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.12f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.12f),
            ).apply {
                duration = 550
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        }

        root.addView(text(a?.header ?: "קריאת חירום", 30f, bold = true, center = true), lp(top = 16))
        if (a != null) {
            a.eventType?.let { root.addView(text(it, 22f, center = true, alpha = 0.95f), lp(top = 6)) }
            a.addressLine?.let { addr ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setGravity(Gravity.CENTER_VERTICAL)
                    background = ui.rounded(Color.WHITE, 18)
                    setPadding(ui.dp(16), ui.dp(14), ui.dp(12), ui.dp(14))
                }
                card.addView(ui.icon(R.drawable.ic_pin, Palette.DANGER, 26))
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col.addView(ui.text(addr, 21f, Palette.NAVY, bold = true))
                a.city?.let { col.addView(ui.text(it, 13.5f, Palette.TEXT2)) }
                card.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
                if (a.navigationQuery != null) {
                    card.addView(ui.text("העתק", 14f, Palette.NAVY, bold = true).apply {
                        setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
                        background = ui.ripple(ui.rounded(Palette.NAVY_TINT, 12), 12)
                        setOnClickListener { CallActions.copyAddress(this@AlertActivity, a.navigationQuery!!) }
                    })
                }
                root.addView(card, lp(top = 18))
            }
        } else {
            root.addView(text(d.message.text, 20f, center = true), lp(top = 12))
        }

        if (AlarmController.ringing) {
            root.addView(button("השתק", Style.SOLID) { AlarmController.stop(this) }.apply { minHeight = ui.dp(64); textSize = 22f }, lp(top = 24))
        }
        if (a?.navigationQuery != null) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("Waze", Style.GLASS) { AlarmController.stop(this); navigate(d, waze = true) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("Google Maps", Style.GLASS) { AlarmController.stop(this); navigate(d, waze = false) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
            root.addView(row, lp(top = 12))
        }
        val replies = Store.get(this).config().alarm.quickReplies
        if (replies.isNotEmpty() && QuickReply.availableFor(d.message.conversationTitle)) {
            root.addView(text("תשובה מהירה לקבוצה", 13f, bold = true, alpha = 0.8f), lp(top = 16))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            replies.forEachIndexed { i, r ->
                val sent = r in sentReplies
                val b = button(if (sent) "נשלח ✓  $r" else "שלח \"$r\"", Style.GLASS) { sendReply(r) }
                if (sent) { b.isEnabled = false; b.alpha = 0.7f }
                row.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = ui.dp(8) })
            }
            root.addView(row, lp(top = 6))
        }
        root.addView(button("פתח את הקבוצה בוואטסאפ", Style.GLASS) { AlarmController.stop(this); openChat(d) }, lp(top = 10))
        root.addView(button("סגור", Style.TEXT) { AlarmController.stop(this); Notifier.cancelCritical(this); finish() }, lp(top = 6))
        val footer = listOfNotNull(d.message.conversationTitle, d.message.sender).joinToString(" · ")
        root.addView(text(footer, 12.5f, alpha = 0.7f, center = true), lp(top = 10))
    }

    private fun navigate(d: Decision, waze: Boolean) {
        val q = d.alert?.navigationQuery ?: return
        CallActions.navigate(this, q, waze)
    }

    /** Replies already sent for the call on screen, so a second tap can't send twice. */
    private val sentReplies = HashSet<String>()
    private var sentFor: Decision? = null

    private fun sendReply(text: String) {
        val d = AlarmController.current ?: return
        if (sentFor !== d) { sentReplies.clear(); sentFor = d }
        if (text in sentReplies) return
        AlarmController.stop(this)
        if (QuickReply.send(this, text)) {
            sentReplies.add(text)
            Toast.makeText(this, "נשלח לקבוצה: $text", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "לא הצלחתי לשלוח. פותח את הקבוצה בוואטסאפ.", Toast.LENGTH_LONG).show()
            openChat(d)
        }
        render()
    }

    private fun openChat(d: Decision?) {
        val pi = ChatLinks.lastChatIntent
        if (pi != null) {
            val ok = runCatching { pi.send(this, 0, null, null, null, null, Compat.allowBackgroundStartOptions()) }.isSuccess
            if (ok) return
        }
        val pkg = d?.message?.appPackage ?: "com.whatsapp"
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: packageManager.getLaunchIntentForPackage("com.whatsapp")
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else Toast.makeText(this, "וואטסאפ לא נמצא", Toast.LENGTH_LONG).show()
    }

    // ---- small view helpers ----

    private val ui by lazy { Ui(this) }

    private enum class Style { SOLID, GLASS, TEXT }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = ui.dp(top) }

    private fun text(s: String, size: Float, bold: Boolean = false, alpha: Float = 1f, center: Boolean = false) =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(Color.WHITE)
            this.alpha = alpha
            gravity = if (center) Gravity.CENTER else Gravity.START
            textDirection = View.TEXT_DIRECTION_RTL
            if (bold) typeface = ui.medium
        }

    private fun button(label: String, style: Style, onClick: () -> Unit) =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            typeface = ui.medium
            textSize = 17f
            minHeight = ui.dp(52)
            setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            when (style) {
                Style.SOLID -> { setTextColor(Color.parseColor("#8E1616")); background = ui.ripple(ui.rounded(Color.WHITE, 16), 16) }
                Style.GLASS -> { setTextColor(Color.WHITE); background = ui.ripple(ui.rounded(0x26FFFFFF, 16, 0x66FFFFFF), 16, 0x33FFFFFF) }
                Style.TEXT -> { setTextColor(Color.WHITE); alpha = 0.85f; background = ui.ripple(null, 16, 0x33FFFFFF) }
            }
            isClickable = true
            setOnClickListener { onClick() }
        }

    companion object {
        const val ACTION_SHOW = "il.volunteer.alert.SHOW"
        const val ACTION_FULLSCREEN = "il.volunteer.alert.FULLSCREEN"
        const val ACTION_NAVIGATE = "il.volunteer.alert.NAVIGATE"
        const val ACTION_OPEN_CHAT = "il.volunteer.alert.OPEN_CHAT"

        fun pending(ctx: Context, action: String, req: Int): PendingIntent =
            PendingIntent.getActivity(
                ctx, req,
                Intent(ctx, AlertActivity::class.java).setAction(action)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or Compat.FLAG_IMMUTABLE,
            )
    }
}
