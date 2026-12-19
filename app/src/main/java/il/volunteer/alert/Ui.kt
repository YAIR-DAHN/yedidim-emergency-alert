package il.volunteer.alert

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Brand colors (taken from the Yedidim logo) and the app's neutral palette. */
object Palette {
    val NAVY = Color.parseColor("#0F425F")
    val NAVY_DARK = Color.parseColor("#0A3049")
    val NAVY_TINT = Color.parseColor("#E4EDF3")
    val ORANGE = Color.parseColor("#F9B350")
    val MAGENTA = Color.parseColor("#C25C9E")
    val GREEN = Color.parseColor("#B9D15F")
    val BLUE = Color.parseColor("#2798D5")

    val BG = Color.parseColor("#F3F5F7")
    val CARD = Color.WHITE
    val STROKE = Color.parseColor("#E2E7EB")
    val FIELD = Color.parseColor("#F1F4F6")
    val TEXT = Color.parseColor("#14232D")
    val TEXT2 = Color.parseColor("#5A6A76")
    val TEXT3 = Color.parseColor("#8C99A3")

    val OK = Color.parseColor("#1B7F4F")
    val WARN = Color.parseColor("#C77700")
    val DANGER = Color.parseColor("#C62828")
    val DANGER_TINT = Color.parseColor("#FDECEC")
    val WARN_TINT = Color.parseColor("#FFF4E0")
    val OK_TINT = Color.parseColor("#E6F4EC")
}

/**
 * Small view kit used by the screens. Everything is built in code (no XML
 * layouts) so the project stays small and builds without the Android plugin.
 */
class Ui(val ctx: Context) {

    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    fun dpf(v: Float) = v * ctx.resources.displayMetrics.density

    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun rounded(fill: Int, radiusDp: Int, stroke: Int = 0, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            setCornerRadius(dpf(radiusDp.toFloat()))
            if (stroke != 0) setStroke(dp(strokeDp), stroke)
        }

    fun ripple(content: Drawable?, radiusDp: Int, rippleColor: Int = 0x22000000): Drawable =
        RippleDrawable(ColorStateList.valueOf(rippleColor), content, rounded(Color.WHITE, radiusDp))

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, top: Int = 0, bottom: Int = 0, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top); bottomMargin = dp(bottom) }

    fun vbox(): LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    fun hbox(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        setGravity(Gravity.CENTER_VERTICAL)
    }

    fun text(s: CharSequence, size: Float = 15f, color: Int = Palette.TEXT, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) typeface = medium
            setLineSpacing(0f, 1.12f)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }

    /** White rounded card with a hairline border. */
    fun card(): LinearLayout = vbox().apply {
        background = rounded(Palette.CARD, 18, Palette.STROKE)
        setPadding(dp(18), dp(16), dp(18), dp(18))
        elevation = dpf(1f)
    }

    /** Card heading with a small brand-colored marker. */
    fun cardTitle(title: String, accent: Int, subtitle: String? = null, action: View? = null): LinearLayout {
        val row = hbox()
        row.addView(View(ctx).apply { background = rounded(accent, 3) }, lp(dp(6), dp(22)).apply { marginEnd = dp(10) })
        val col = vbox()
        col.addView(text(title, 17f, Palette.TEXT, bold = true))
        if (subtitle != null) col.addView(text(subtitle, 13f, Palette.TEXT2), lp(top = 2))
        row.addView(col, lp(0, weight = 1f))
        if (action != null) row.addView(action)
        return row
    }

    fun label(s: String) = text(s, 13.5f, Palette.TEXT2, bold = true)

    fun help(s: String) = text(s, 12.5f, Palette.TEXT3)

    fun field(value: String, hint: String = "", multiline: Boolean = false, number: Boolean = false, ltr: Boolean = false, onChange: (() -> Unit)? = null): EditText =
        EditText(ctx).apply {
            setText(value)
            this.hint = hint
            textSize = 16f
            setTextColor(Palette.TEXT)
            setHintTextColor(Palette.TEXT3)
            background = rounded(Palette.FIELD, 12, Palette.STROKE)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            inputType = when {
                number -> InputType.TYPE_CLASS_NUMBER
                multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                ltr -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                else -> InputType.TYPE_CLASS_TEXT
            }
            if (multiline) { minLines = 2; gravity = Gravity.TOP or Gravity.START }
            if (ltr) textDirection = View.TEXT_DIRECTION_LTR
            if (onChange != null) addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { onChange() }
            })
        }

    /** Label + field (+ help) stacked, added to [parent]. */
    fun labeledField(parent: LinearLayout, label: String, field: EditText, help: String? = null) {
        parent.addView(label(label), lp(top = 14))
        parent.addView(field, lp(top = 6))
        if (help != null) parent.addView(help(help), lp(top = 4))
    }

    fun switchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit): Pair<LinearLayout, Toggle> {
        val row = hbox().apply { setPadding(0, dp(12), 0, dp(12)) }
        val col = vbox()
        col.addView(text(title, 15.5f, Palette.TEXT))
        if (subtitle != null) col.addView(help(subtitle), lp(top = 2))
        row.addView(col, lp(0, weight = 1f))
        val sw = Toggle(ctx, checked, onChange)
        row.addView(sw, LinearLayout.LayoutParams(dp(48), dp(28)).apply { marginStart = dp(12) })
        row.background = ripple(null, 10)
        row.setOnClickListener { sw.toggle() }
        return row to sw
    }

    /** A row of equal options; one is selected. */
    inner class Segmented(options: List<String>, selected: Int, private val onSelect: (Int) -> Unit) {
        val view: LinearLayout = hbox().apply {
            background = rounded(Palette.FIELD, 12, Palette.STROKE)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        private val items = ArrayList<TextView>()
        var selected = selected
            private set

        init {
            options.forEachIndexed { i, s ->
                val t = text(s, 13.5f, Palette.TEXT2, bold = true).apply {
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    setOnClickListener { select(i, notify = true) }
                }
                items.add(t)
                // Longer labels ("עד השתקה") get more room instead of being cut.
                view.addView(t, lp(ViewGroup.LayoutParams.WRAP_CONTENT, weight = 1f))
            }
            select(selected, notify = false)
        }

        fun select(i: Int, notify: Boolean) {
            selected = i
            items.forEachIndexed { k, t ->
                val on = k == i
                t.background = if (on) rounded(Palette.NAVY, 10) else ripple(null, 10)
                t.setTextColor(if (on) Color.WHITE else Palette.TEXT2)
            }
            if (notify) onSelect(i)
        }

        fun setEnabled(on: Boolean) {
            view.alpha = if (on) 1f else 0.45f
            items.forEach { it.isEnabled = on }
        }
    }

    enum class Kind { PRIMARY, SECONDARY, GHOST, DANGER }

    fun button(label: String, kind: Kind = Kind.SECONDARY, onClick: () -> Unit): TextView =
        text(label, 15.5f, bold = true).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            minHeight = dp(50)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            val (fill, fg, stroke) = when (kind) {
                Kind.PRIMARY -> Triple(Palette.NAVY, Color.WHITE, 0)
                Kind.DANGER -> Triple(Palette.DANGER, Color.WHITE, 0)
                Kind.SECONDARY -> Triple(Color.WHITE, Palette.NAVY, Palette.NAVY)
                Kind.GHOST -> Triple(Palette.NAVY_TINT, Palette.NAVY, 0)
            }
            setTextColor(fg)
            background = ripple(rounded(fill, 14, stroke, if (stroke != 0) 1 else 0), 14,
                if (kind == Kind.PRIMARY || kind == Kind.DANGER) 0x33FFFFFF else 0x220F425F)
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun buttonRow(vararg buttons: View): LinearLayout = hbox().apply {
        buttons.forEachIndexed { i, b ->
            addView(b, lp(0, weight = 1f).apply { if (i > 0) marginStart = dp(10) })
        }
    }

    fun pill(s: String, fg: Int, bg: Int): TextView = text(s, 12f, fg, bold = true).apply {
        background = rounded(bg, 20)
        setPadding(dp(10), dp(3), dp(10), dp(4))
    }

    fun icon(res: Int, tint: Int, sizeDp: Int = 24): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun divider(): View = View(ctx).apply { background = ColorDrawable(Palette.STROKE) }

    fun slider(max: Int, value: Int, onChange: (Int, Boolean) -> Unit): SeekBar = SeekBar(ctx).apply {
        this.max = max
        progress = value
        progressTintList = ColorStateList.valueOf(Palette.NAVY)
        thumbTintList = ColorStateList.valueOf(Palette.NAVY)
        progressBackgroundTintList = ColorStateList.valueOf(Palette.STROKE)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) = onChange(v, false)
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { onChange(progress, true) }
        })
    }

    /** Thin four-color stripe in the logo's colors. */
    fun brandStripe(): LinearLayout = hbox().apply {
        for (c in listOf(Palette.ORANGE, Palette.MAGENTA, Palette.GREEN, Palette.BLUE)) {
            addView(View(ctx).apply { background = ColorDrawable(c) }, lp(0, dp(3), weight = 1f))
        }
    }
}

/**
 * On/off switch drawn in the brand colors. The platform Switch looked pale
 * and was hard to read as on or off in right-to-left layouts; this one shows
 * a solid navy track with a white knob when on, and a grey track when off.
 */
class Toggle(ctx: Context, checked: Boolean, private val onChange: (Boolean) -> Unit) : View(ctx) {

    var isChecked: Boolean = checked
        set(v) {
            if (field == v) return
            field = v
            animateTo(if (v) 1f else 0f)
            onChange(v)
        }

    private var pos = if (checked) 1f else 0f
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val density = ctx.resources.displayMetrics.density
    private var anim: android.animation.ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener { toggle() }
        updateDescription()
    }

    fun toggle() { isChecked = !isChecked }

    private fun updateDescription() { contentDescription = if (isChecked) "פועל" else "כבוי" }

    private fun animateTo(target: Float) {
        updateDescription()
        anim?.cancel()
        anim = android.animation.ValueAnimator.ofFloat(pos, target).apply {
            duration = 160
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(sh: Int) = (((a shr sh) and 0xFF) * (1 - t) + ((b shr sh) and 0xFF) * t).toInt() shl sh
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    override fun onDraw(c: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = h / 2f
        paint.color = blend(Color.parseColor("#C5CED6"), Palette.NAVY, pos)
        c.drawRoundRect(0f, 0f, w, h, r, r, paint)
        val pad = 3f * density
        val kr = r - pad
        // "On" moves the knob toward the end side, which is the left in Hebrew.
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val startX = if (rtl) w - r else r
        val endX = if (rtl) r else w - r
        val cx = startX + (endX - startX) * pos
        paint.color = Color.WHITE
        paint.setShadowLayer(1.5f * density, 0f, 0.5f * density, 0x33000000)
        c.drawCircle(cx, r, kr, paint)
        paint.clearShadowLayer()
    }
}

