package com.jrn.shobdo

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * The whole keyboard UI, built in code (no XML) so every part is easy to find:
 *   strip (flag + title + language + mic)  ->  suggestions / clipboard bar  ->  keys,
 *   or the voice panel instead of the bar and keys.
 * It never touches the text field itself; it only tells the [Listener] what happened.
 */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class KeyboardView(context: Context, private val listener: Listener) : LinearLayout(context) {

    interface Listener {
        fun onText(text: String)
        fun onBackspace()
        fun onEnter()
        fun onMicTapped()                 // mic key on the keyboard
        fun onVoiceToggle()               // big mic in the voice panel
        fun onVoiceClose()                // "back to keyboard"
        fun onVoiceLang(tag: String)      // user picked বাংলা / English for speech
        fun onLanguageChanged(bangla: Boolean)
        fun onSuggestion(text: String)    // a word on the suggestions bar was tapped
        fun onClipboard(actionId: Int)    // android.R.id.selectAll / cut / copy / paste
        fun onPageChanged(page: Page)     // keys changed (e.g. phonetic -> English)
    }

    var kbTheme: KbTheme = Themes.byId(Prefs.themeId(context))
        private set
    var page: Page = Page.EN
        private set
    var shift: Shift = Shift.OFF
        private set
    var voiceLang: String = Prefs.voiceLang(context)
        private set

    private var lastTextPage = Page.EN
    private var micEnabled = true
    private var voiceVisible = false
    private var voiceState = VoiceController.State.IDLE
    private var voiceError: String? = null
    private var lastShiftTap = 0L
    private val uiHandler = Handler(Looper.getMainLooper())

    private var keysArea: LinearLayout? = null    // suggestions bar + keys
    private var keysBox: LinearLayout? = null
    private var barBox: FrameLayout? = null
    private var micBtn: ImageView? = null
    private var suggestions: List<String> = emptyList()
    private var voiceBox: LinearLayout? = null
    private var langChip: TextView? = null
    private var statusTv: TextView? = null
    private var partialTv: TextView? = null
    private var ring: View? = null
    private var circleBg: GradientDrawable? = null
    private var micIcon: ImageView? = null
    private var chipBn: TextView? = null
    private var chipEn: TextView? = null

    private val repeatDelete = object : Runnable {
        override fun run() {
            listener.onBackspace()
            uiHandler.postDelayed(this, 45)
        }
    }

    init {
        build()
    }

    // ------------------------------------------------------------------ public API

    fun isEnglishLetters(): Boolean = page == Page.EN

    fun setPage(p: Page) {
        if (p.isTextPage()) lastTextPage = p
        val changed = p != page
        page = p
        if (changed) listener.onPageChanged(p)
        scheduleRender()
    }

    fun setShift(s: Shift) {
        if (shift == s) return
        shift = s
        scheduleRender()
    }

    fun setMicEnabled(enabled: Boolean) {
        if (micEnabled == enabled) return
        micEnabled = enabled
        micBtn?.alpha = if (enabled) 1f else 0.4f
    }

    /** Words for the bar. An empty list shows Select all / Cut / Copy / Paste instead. */
    fun setSuggestions(words: List<String>) {
        if (words == suggestions) return
        suggestions = words
        renderBar()
    }

    /** Called when the keyboard is shown again, in case the theme was changed in the app. */
    fun reloadThemeIfChanged() {
        val id = Prefs.themeId(context)
        if (id != kbTheme.id) {
            kbTheme = Themes.byId(id)
            build()
        }
    }

    fun rebuild() = build()

    // ---- voice panel API (called by the keyboard service) ----

    fun showVoice(show: Boolean) {
        voiceVisible = show
        if (show) {
            voiceError = null
            voiceLang = Prefs.voiceLang(context)
            partialTv?.text = ""
        }
        applyVoiceVisibility()
        refreshVoiceUi()
    }

    fun setVoiceState(s: VoiceController.State) {
        voiceState = s
        if (s == VoiceController.State.LISTENING) voiceError = null
        refreshVoiceUi()
    }

    fun setVoiceError(msg: String) {
        voiceError = msg
        refreshVoiceUi()
    }

    fun setVoicePartial(text: String) {
        partialTv?.text = text
    }

    /** level 0..1 from the microphone; makes the red ring pulse. */
    fun setVoiceLevel(level: Float) {
        val s = 1f + 0.45f * level.coerceIn(0f, 1f)
        ring?.animate()?.scaleX(s)?.scaleY(s)?.setDuration(90)?.start()
    }

    // ------------------------------------------------------------------ building

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun build() {
        removeAllViews()
        orientation = VERTICAL
        setBackgroundColor(kbTheme.bg)

        val landscape = isLandscape()
        val rowH = if (landscape) 34 else 40
        val stripH = if (landscape) 30 else 36
        val barH = if (landscape) 32 else 38

        addView(buildStrip(stripH), LinearLayout.LayoutParams(MATCH, dp(stripH)))

        val body = FrameLayout(context)

        // suggestions / clipboard bar on top, key rows below
        val area = LinearLayout(context)
        area.orientation = VERTICAL
        keysArea = area

        val bar = FrameLayout(context)
        bar.setPadding(dp(4), dp(2), dp(4), dp(2))
        barBox = bar
        area.addView(bar, LinearLayout.LayoutParams(MATCH, dp(barH)))

        val keys = LinearLayout(context)
        keys.orientation = VERTICAL
        keys.setPadding(dp(3), dp(2), dp(3), dp(4))
        keysBox = keys
        area.addView(keys, LinearLayout.LayoutParams(MATCH, 0, 1f))
        body.addView(area, FrameLayout.LayoutParams(MATCH, MATCH))

        val vb = buildVoicePanel(landscape)
        voiceBox = vb
        body.addView(vb, FrameLayout.LayoutParams(MATCH, MATCH))

        addView(body, LinearLayout.LayoutParams(MATCH, dp(barH + rowH * 5 + 6)))

        renderBar()
        renderKeys()
        applyVoiceVisibility()
        refreshVoiceUi()
    }

    private fun buildStrip(heightDp: Int): View {
        val t = kbTheme
        val row = LinearLayout(context)
        row.orientation = HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(10), 0, dp(6), 0)

        val flag = ImageView(context)
        flag.setImageResource(R.drawable.ic_flag)
        flag.setOnClickListener { toggleTheme() }
        row.addView(flag, LinearLayout.LayoutParams(dp(26), dp(16)))

        val title = TextView(context)
        title.text = "Bangla Lekho"
        title.setTextColor(t.stripText)
        title.textSize = 13f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setPadding(dp(8), 0, 0, 0)
        title.setOnClickListener { toggleTheme() }
        row.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))

        // language + Bangla layout; tap it (on a Bangla page) to switch Phonetic -> Bijoy -> alphabetical
        val chip = TextView(context)
        chip.textSize = 12f
        chip.setTextColor(t.stripText)
        chip.typeface = Typeface.DEFAULT_BOLD
        chip.setPadding(dp(10), dp(3), dp(10), dp(3))
        val chipBg = GradientDrawable()
        chipBg.setColor(Color.argb(45, 255, 255, 255))
        chipBg.cornerRadius = dp(12).toFloat()
        chip.background = chipBg
        chip.setOnClickListener { if (page.isBangla()) cycleBanglaLayout() }
        langChip = chip
        row.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP))
        updateLangChip()

        // the mic lives in the top-right corner
        val size = heightDp - 6
        val mic = ImageView(context)
        mic.setImageResource(R.drawable.ic_mic)
        mic.setColorFilter(t.accentText, PorterDuff.Mode.SRC_IN)
        mic.scaleType = ImageView.ScaleType.CENTER_INSIDE
        mic.setPadding(dp(6), dp(6), dp(6), dp(6))
        mic.background = oval(t.accent)
        mic.alpha = if (micEnabled) 1f else 0.4f
        mic.setOnClickListener { if (voiceVisible) listener.onVoiceClose() else listener.onMicTapped() }
        micBtn = mic
        row.addView(mic, LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(8), 0, 0, 0) })
        return row
    }

    private fun toggleTheme() {
        val next = if (kbTheme.id == Themes.DESH.id) Themes.NIGHT else Themes.DESH
        Prefs.setThemeId(context, next.id)
        kbTheme = next
        build()
    }

    private fun updateLangChip() {
        langChip?.text = when (page) {
            Page.EN -> "English"
            Page.PH -> "বাংলা · ফোনেটিক"
            Page.BJ -> "বাংলা · বিজয়"
            Page.BN1, Page.BN2 -> "বাংলা · বর্ণমালা"
            else -> "১২৩ / 123"
        }
    }

    private fun scheduleRender() {
        post {
            renderKeys()
            updateLangChip()
        }
    }

    private fun renderKeys() {
        val box = keysBox ?: return
        box.removeAllViews()
        for (row in Layouts.rows(page, lastTextPage, shift)) {
            val r = LinearLayout(context)
            r.orientation = HORIZONTAL
            for (k in row) r.addView(makeKey(k))
            box.addView(r, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
    }

    // ------------------------------------------------------------------ one key

    private fun outFor(k: Key): String =
        if (page.isLatinLetters() && k.type == KT.CHAR && shift != Shift.OFF) k.out.uppercase() else k.out

    private fun iconFor(k: Key): Int = when (k.type) {
        KT.SHIFT -> R.drawable.ic_shift
        KT.DEL -> R.drawable.ic_backspace
        KT.ENTER -> R.drawable.ic_enter
        else -> 0
    }

    /** (normal colour, pressed colour, text/icon colour) */
    private fun colorsFor(k: Key): Triple<Int, Int, Int> {
        val t = kbTheme
        return when (k.type) {
            KT.CHAR, KT.SPACE -> Triple(t.key, t.pressed, t.keyText)
            KT.SHIFT -> when (shift) {
                Shift.OFF -> Triple(t.special, t.pressed, t.specialText)
                Shift.ON -> Triple(t.key, t.pressed, t.accent)
                Shift.LOCK -> Triple(t.accent, darken(t.accent), t.accentText)
            }
            KT.ENTER -> Triple(t.accent, darken(t.accent), t.accentText)
            else -> Triple(t.special, t.pressed, t.specialText)
        }
    }

    private fun darken(c: Int): Int =
        Color.rgb((Color.red(c) * 0.78f).toInt(), (Color.green(c) * 0.78f).toInt(), (Color.blue(c) * 0.78f).toInt())

    private fun face(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(7).toFloat()
        return g
    }

    /** Rounded key with a thin darker "edge" at the bottom, normal + pressed look. */
    private fun keyBackground(normal: Int, pressed: Int): StateListDrawable {
        fun layered(color: Int): LayerDrawable {
            val shadow = face(Color.argb(70, 0, 0, 0))
            val l = LayerDrawable(arrayOf(shadow, face(color)))
            l.setLayerInset(1, 0, 0, 0, dp(1))
            return l
        }
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_pressed), layered(pressed))
        s.addState(intArrayOf(), layered(normal))
        return s
    }

    private fun makeKey(k: Key): View {
        if (k.type == KT.SPACER) {
            val v = View(context)
            v.layoutParams = LinearLayout.LayoutParams(0, MATCH, k.w)
            return v
        }

        val (bgNormal, bgPressed, fg) = colorsFor(k)
        val wrap = FrameLayout(context)
        wrap.layoutParams = LinearLayout.LayoutParams(0, MATCH, k.w)

        val icon = iconFor(k)
        val inner: View
        if (icon != 0) {
            val iv = ImageView(context)
            iv.setImageResource(icon)
            iv.setColorFilter(fg, PorterDuff.Mode.SRC_IN)
            iv.scaleType = ImageView.ScaleType.CENTER_INSIDE
            val p = dp(12)
            iv.setPadding(p, p, p, p)
            inner = iv
        } else {
            val tv = TextView(context)
            tv.text = if (page.isLatinLetters() && k.type == KT.CHAR && shift != Shift.OFF) k.label.uppercase() else k.label
            tv.gravity = Gravity.CENTER
            tv.includeFontPadding = false
            tv.setTextColor(fg)
            when {
                k.type == KT.SPACE -> {
                    tv.textSize = 12f
                    tv.alpha = 0.65f
                }
                k.small || k.type == KT.PAGE || k.type == KT.LANG || k.type == KT.BACKTEXT -> {
                    tv.textSize = 14f
                    tv.typeface = Typeface.DEFAULT_BOLD
                }
                else -> tv.textSize = 21f
            }
            inner = tv
        }
        inner.background = keyBackground(bgNormal, bgPressed)

        val lp = FrameLayout.LayoutParams(MATCH, MATCH)
        lp.setMargins(dp(2), dp(3), dp(2), dp(3))
        wrap.addView(inner, lp)

        // Keys react on finger-DOWN (fast typing). Backspace repeats while held.
        wrap.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    inner.isPressed = true
                    wrap.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    press(k)
                    if (k.type == KT.DEL) uiHandler.postDelayed(repeatDelete, 380)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    inner.isPressed = false
                    if (k.type == KT.DEL) uiHandler.removeCallbacks(repeatDelete)
                }
            }
            true
        }
        return wrap
    }

    private fun press(k: Key) {
        when (k.type) {
            KT.CHAR, KT.SPACE -> {
                val out = outFor(k)
                // one-shot shift turns itself off BEFORE we notify, so auto-capitalise can turn it on again
                if (page.hasShift() && shift == Shift.ON) {
                    shift = Shift.OFF
                    scheduleRender()
                }
                listener.onText(out)
            }
            KT.DEL -> listener.onBackspace()
            KT.ENTER -> listener.onEnter()
            KT.SHIFT -> toggleShift()
            KT.LANG -> toggleLanguage()
            KT.PAGE -> k.page?.let { setPage(it) }
            KT.BACKTEXT -> setPage(lastTextPage)
            KT.SPACER -> Unit
        }
    }

    private fun toggleShift() {
        if (!page.hasShift()) return
        val now = SystemClock.uptimeMillis()
        shift = when {
            shift == Shift.LOCK -> Shift.OFF
            // two quick taps = caps lock, whatever the state was (auto-shift may already have it ON)
            now - lastShiftTap < 600 -> Shift.LOCK
            shift == Shift.ON -> Shift.OFF
            else -> Shift.ON
        }
        lastShiftTap = now
        scheduleRender()
    }

    private fun toggleLanguage() {
        shift = Shift.OFF     // caps lock from English must not leak into phonetic typing
        val toBangla = when {
            page == Page.EN -> true
            page.isBangla() -> false
            else -> lastTextPage == Page.EN
        }
        setPage(if (toBangla) Prefs.banglaPage(context) else Page.EN)
        listener.onLanguageChanged(toBangla)
    }

    /** Phonetic -> Bijoy -> alphabetical keys -> Phonetic ... and remember the choice. */
    private fun cycleBanglaLayout() {
        val next = when (page) {
            Page.PH -> Page.BJ
            Page.BJ -> Page.BN1
            else -> Page.PH
        }
        Prefs.setBanglaLayout(context, when (next) { Page.BJ -> "bj"; Page.BN1 -> "bn"; else -> "ph" })
        shift = Shift.OFF
        setPage(next)
    }

    // ------------------------------------------------------------------ suggestions / clipboard bar

    private fun renderBar() {
        val bar = barBox ?: return
        val t = kbTheme
        bar.removeAllViews()

        if (suggestions.isEmpty()) {
            // nothing to suggest: show the clipboard tools (Ctrl+A / X / C / V on a phone)
            val row = LinearLayout(context)
            row.orientation = HORIZONTAL
            fun tool(label: String, id: Int) {
                val tv = TextView(context)
                tv.text = label
                tv.textSize = 13f
                tv.typeface = Typeface.DEFAULT_BOLD
                tv.gravity = Gravity.CENTER
                tv.setTextColor(t.specialText)
                tv.background = keyBackground(t.special, t.pressed)
                tv.setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onClipboard(id)
                }
                val lp = LinearLayout.LayoutParams(0, MATCH, 1f)
                lp.setMargins(dp(2), dp(1), dp(2), dp(1))
                row.addView(tv, lp)
            }
            tool("Select all", android.R.id.selectAll)
            tool("Cut", android.R.id.cut)
            tool("Copy", android.R.id.copy)
            tool("Paste", android.R.id.paste)
            bar.addView(row, FrameLayout.LayoutParams(MATCH, MATCH))
            return
        }

        val scroll = HorizontalScrollView(context)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(context)
        row.orientation = HORIZONTAL
        suggestions.forEachIndexed { i, word ->
            val tv = TextView(context)
            tv.text = word
            tv.textSize = 18f
            tv.gravity = Gravity.CENTER
            tv.minWidth = dp(64)
            tv.setPadding(dp(14), 0, dp(14), 0)
            tv.setTextColor(if (i == 0) t.keyText else t.specialText)
            tv.typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tv.background = keyBackground(if (i == 0) t.key else t.special, t.pressed)
            tv.setOnClickListener { listener.onSuggestion(word) }
            val lp = LinearLayout.LayoutParams(WRAP, MATCH)
            lp.setMargins(dp(2), dp(1), dp(2), dp(1))
            row.addView(tv, lp)
        }
        scroll.addView(row, FrameLayout.LayoutParams(WRAP, MATCH))
        bar.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ------------------------------------------------------------------ voice panel

    private fun oval(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        return g
    }

    private fun chip(label: String, tag: String): TextView {
        val tv = TextView(context)
        tv.text = label
        tv.textSize = 13f
        tv.typeface = Typeface.DEFAULT_BOLD
        tv.gravity = Gravity.CENTER
        tv.setPadding(dp(16), dp(5), dp(16), dp(5))
        tv.setOnClickListener {
            voiceLang = tag
            Prefs.setVoiceLang(context, tag)
            updateChips()
            listener.onVoiceLang(tag)
        }
        return tv
    }

    private fun pill(label: String?, iconRes: Int, onClick: () -> Unit): View {
        val t = kbTheme
        val bg = GradientDrawable()
        bg.setColor(t.special)
        bg.cornerRadius = dp(18).toFloat()
        val v: View
        if (iconRes != 0) {
            val iv = ImageView(context)
            iv.setImageResource(iconRes)
            iv.setColorFilter(t.specialText, PorterDuff.Mode.SRC_IN)
            iv.setPadding(dp(18), dp(8), dp(18), dp(8))
            v = iv
        } else {
            val tv = TextView(context)
            tv.text = label
            tv.setTextColor(t.specialText)
            tv.textSize = 13f
            tv.typeface = Typeface.DEFAULT_BOLD
            tv.gravity = Gravity.CENTER
            tv.setPadding(dp(16), 0, dp(16), 0)
            v = tv
        }
        v.background = bg
        v.setOnClickListener { onClick() }
        return v
    }

    private fun buildVoicePanel(compact: Boolean): LinearLayout {
        val t = kbTheme
        val box = LinearLayout(context)
        box.orientation = VERTICAL
        box.gravity = Gravity.CENTER
        box.setBackgroundColor(t.bg)
        box.setPadding(dp(10), dp(2), dp(10), dp(2))
        box.isClickable = true

        // language chips
        val chips = LinearLayout(context)
        chips.orientation = HORIZONTAL
        chips.gravity = Gravity.CENTER
        val bn = chip("বাংলা", "bn-BD")
        val en = chip("English", "en-US")
        chipBn = bn
        chipEn = en
        chips.addView(bn, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(4), 0, dp(4), 0) })
        chips.addView(en, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(4), 0, dp(4), 0) })
        box.addView(chips, LinearLayout.LayoutParams(WRAP, WRAP))

        // big mic with pulsing ring
        val circ = dp(if (compact) 44 else 60)
        val area = FrameLayout(context)
        val r = View(context)
        r.background = oval(Color.argb(90, Color.red(t.accent), Color.green(t.accent), Color.blue(t.accent)))
        ring = r
        area.addView(r, FrameLayout.LayoutParams(circ, circ, Gravity.CENTER))

        val circle = FrameLayout(context)
        val cbg = oval(t.accent)
        circleBg = cbg
        circle.background = cbg
        circle.setOnClickListener { listener.onVoiceToggle() }
        val mi = ImageView(context)
        mi.setImageResource(R.drawable.ic_mic)
        mi.setPadding(circ / 4, circ / 4, circ / 4, circ / 4)
        micIcon = mi
        circle.addView(mi, FrameLayout.LayoutParams(MATCH, MATCH))
        area.addView(circle, FrameLayout.LayoutParams(circ, circ, Gravity.CENTER))
        box.addView(area, LinearLayout.LayoutParams((circ * 1.6f).toInt(), (circ * 1.5f).toInt()))

        // status + live text
        val st = TextView(context)
        st.textSize = 13f
        st.typeface = Typeface.DEFAULT_BOLD
        st.gravity = Gravity.CENTER
        st.setTextColor(t.stripText)
        statusTv = st
        box.addView(st, LinearLayout.LayoutParams(MATCH, WRAP))

        val pt = TextView(context)
        pt.textSize = 15f
        pt.gravity = Gravity.CENTER
        pt.setTextColor(t.stripText)
        pt.alpha = 0.85f
        pt.maxLines = if (compact) 1 else 2
        pt.ellipsize = android.text.TextUtils.TruncateAt.START
        partialTv = pt
        box.addView(pt, LinearLayout.LayoutParams(MATCH, dp(if (compact) 22 else 42)))

        // actions
        val actions = LinearLayout(context)
        actions.orientation = HORIZONTAL
        actions.gravity = Gravity.CENTER
        val h = dp(if (compact) 32 else 36)
        val m = dp(6)
        actions.addView(pill("কিবোর্ড", 0) { listener.onVoiceClose() },
            LinearLayout.LayoutParams(WRAP, h).apply { setMargins(m, 0, m, 0) })
        actions.addView(pill(null, R.drawable.ic_backspace) { listener.onBackspace() },
            LinearLayout.LayoutParams(WRAP, h).apply { setMargins(m, 0, m, 0) })
        actions.addView(pill(null, R.drawable.ic_enter) { listener.onEnter() },
            LinearLayout.LayoutParams(WRAP, h).apply { setMargins(m, 0, m, 0) })
        box.addView(actions, LinearLayout.LayoutParams(WRAP, WRAP))

        return box
    }

    private fun updateChips() {
        val t = kbTheme
        fun style(tv: TextView?, selected: Boolean) {
            if (tv == null) return
            val bg = GradientDrawable()
            bg.cornerRadius = dp(16).toFloat()
            bg.setColor(if (selected) t.accent else t.special)
            tv.background = bg
            tv.setTextColor(if (selected) t.accentText else t.specialText)
        }
        style(chipBn, voiceLang == "bn-BD")
        style(chipEn, voiceLang == "en-US")
    }

    private fun applyVoiceVisibility() {
        keysArea?.visibility = if (voiceVisible) INVISIBLE else VISIBLE
        voiceBox?.visibility = if (voiceVisible) VISIBLE else GONE
    }

    private fun refreshVoiceUi() {
        val t = kbTheme
        updateChips()
        val err = voiceError
        statusTv?.text = err ?: when (voiceState) {
            VoiceController.State.IDLE -> Msg.TAP
            VoiceController.State.LISTENING -> Msg.LISTENING
            VoiceController.State.PROCESSING -> Msg.PROCESSING
        }
        statusTv?.setTextColor(if (err != null) Color.parseColor("#FFE08A") else t.stripText)
        val idle = voiceState == VoiceController.State.IDLE
        circleBg?.setColor(if (idle) t.special else t.accent)
        micIcon?.setColorFilter(if (idle) t.accent else t.accentText, PorterDuff.Mode.SRC_IN)
        ring?.visibility = if (voiceState == VoiceController.State.LISTENING) VISIBLE else INVISIBLE
    }

    override fun onDetachedFromWindow() {
        uiHandler.removeCallbacks(repeatDelete)
        super.onDetachedFromWindow()
    }
}