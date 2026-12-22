package com.jrn.shobdo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast

/**
 * The keyboard "service". Android starts this whenever a text field needs a keyboard.
 * [KeyboardView] draws the keys; this class puts the text into the app you are typing in.
 *
 * Phonetic typing: the English letters you type are kept in [phBuf] and shown as Bangla
 * "composing" text (underlined). Space / punctuation / a suggestion tap makes it final.
 */
class ShobdoIME : InputMethodService(), KeyboardView.Listener, VoiceController.Callback {

    companion object {
        /** Set when we had to ask for the mic permission; voice starts as soon as it is granted. */
        @Volatile
        var pendingVoice = false
    }

    private var kv: KeyboardView? = null
    private var voice: VoiceController? = null
    private var voiceState = VoiceController.State.IDLE
    private var passwordField = false

    // text that is currently "being typed" (shown underlined until it is final):
    // either live voice text or a phonetic word
    private var composing = false
    private var lead = ""

    // phonetic typing
    private val phBuf = StringBuilder()          // the English letters typed so far for this word
    private var phResult: PhoneticResult? = null
    private var prefixLen = 0                    // length of the Bangla word before the cursor (non-phonetic suggestions)
    private val bank: WordBank? by lazy { loadWords() }

    private fun loadWords(): WordBank? = try {
        WordBank(assets.open("bn_words.txt").bufferedReader(Charsets.UTF_8).readLines())
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreateInputView(): View {
        val v = KeyboardView(this, this)
        kv = v
        return v
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val v = kv ?: return
        passwordField = isPassword(info)
        phBuf.setLength(0)
        phResult = null
        composing = false
        v.reloadThemeIfChanged()
        v.setMicEnabled(!passwordField)
        v.setPage(startPage(info))
        updateAutoShift()
        refreshSuggestions()

        if (pendingVoice && hasMic()) {
            pendingVoice = false
            openVoice()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        voice?.cancel()
        composing = false
        phBuf.setLength(0)
        phResult = null
        kv?.showVoice(false)
        super.onFinishInputView(finishingInput)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        kv?.rebuild()
    }

    override fun onDestroy() {
        voice?.destroy()
        voice = null
        super.onDestroy()
    }

    private fun startPage(info: EditorInfo): Page {
        return when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME -> Page.SYM1
            else -> if (Prefs.lastLang(this) == "bn") Prefs.banglaPage(this) else Page.EN
        }
    }

    private fun isPassword(info: EditorInfo): Boolean {
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return when (cls) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    // ------------------------------------------------------------------ typing

    /** Makes the underlined text final, exactly as it is shown. */
    private fun finishComposing(ic: InputConnection) {
        if (composing) {
            ic.finishComposingText()
            composing = false
        }
        phBuf.setLength(0)
        phResult = null
    }

    override fun onText(text: String) {
        val ic = currentInputConnection ?: return
        val v = kv

        // phonetic page: letters go into the buffer instead of the text field
        if (v != null && v.page == Page.PH && text.length == 1 && (text[0] in 'a'..'z' || text[0] in 'A'..'Z')) {
            dropStalePhonetic(ic)
            phBuf.append(text)
            updatePhonetic(ic)
            return
        }

        finishComposing(ic)
        if (v != null && v.page == Page.BJ && bijoyCompose(ic, text)) {
            // handled
        } else {
            ic.commitText(text, 1)
        }
        updateAutoShift()
        refreshSuggestions()
    }

    override fun onBackspace() {
        val ic = currentInputConnection ?: return
        dropStalePhonetic(ic)
        if (phBuf.isNotEmpty()) {            // phonetic: remove the last English letter
            phBuf.deleteCharAt(phBuf.length - 1)
            updatePhonetic(ic)
            return
        }
        finishComposing(ic)
        // let the app delete one character itself (handles selections, emoji, conjuncts)
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        updateAutoShift()
        refreshSuggestions()
    }

    // ------------------------------------------------------------------ phonetic + suggestions

    /**
     * If the user tapped somewhere else, the underlined word is no longer before the cursor and
     * our English letters are stale: forget them. (Checked on the spot instead of from
     * onUpdateSelection, whose messages can arrive late and would split fast typing.)
     */
    private fun dropStalePhonetic(ic: InputConnection) {
        if (phBuf.isEmpty()) return
        val best = phResult?.best
        val ok = best != null && ic.getTextBeforeCursor(best.length, 0)?.toString() == best
        if (!ok) {
            phBuf.setLength(0)
            phResult = null
            composing = false
        }
    }

    /** Shows the Bangla for the letters typed so far as underlined text, and fills the bar. */
    private fun updatePhonetic(ic: InputConnection) {
        if (phBuf.isEmpty()) {
            ic.commitText("", 1)             // removes the underlined text
            composing = false
            phResult = null
        } else {
            val r = Suggest.forPhonetic(phBuf.toString(), bank)
            phResult = r
            ic.setComposingText(r.best, 1)
            composing = true
        }
        refreshSuggestions()
    }

    /** Fills the bar: phonetic candidates, or words that continue what is before the cursor. */
    private fun refreshSuggestions() {
        val v = kv ?: return
        prefixLen = 0
        currentInputConnection?.let { dropStalePhonetic(it) }
        val r = phResult
        if (phBuf.isNotEmpty() && r != null) {
            v.setSuggestions(r.all)
            return
        }
        val ic = currentInputConnection
        if (ic == null || passwordField || voiceState != VoiceController.State.IDLE ||
            !v.page.isBangla() || v.page == Page.PH
        ) {
            v.setSuggestions(emptyList())
            return
        }
        if (!ic.getSelectedText(0).isNullOrEmpty()) {     // something is selected: show Cut / Copy
            v.setSuggestions(emptyList())
            return
        }
        val token = Suggest.trailingBanglaToken(ic.getTextBeforeCursor(24, 0))
        val words = bank?.byPrefix(token, Suggest.MAX).orEmpty()
        prefixLen = if (words.isEmpty()) 0 else token.length
        v.setSuggestions(words)
    }

    override fun onSuggestion(text: String) {
        val ic = currentInputConnection ?: return
        dropStalePhonetic(ic)
        if (phBuf.isNotEmpty()) {
            ic.commitText("$text ", 1)        // replaces the underlined word
            phBuf.setLength(0)
            phResult = null
            composing = false
        } else if (prefixLen > 0) {
            ic.deleteSurroundingText(prefixLen, 0)
            ic.commitText("$text ", 1)
        } else {
            ic.commitText("$text ", 1)
        }
        updateAutoShift()
        refreshSuggestions()
    }

    override fun onClipboard(actionId: Int) {
        val ic = currentInputConnection ?: return
        finishComposing(ic)
        ic.performContextMenuAction(actionId)    // select all / cut / copy / paste
        refreshSuggestions()
    }

    override fun onPageChanged(page: Page) {
        // leaving the phonetic page: make the word being typed final
        if (page != Page.PH && phBuf.isNotEmpty()) currentInputConnection?.let { finishComposing(it) }
        refreshSuggestions()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        refreshSuggestions()      // the cursor or selection moved: bar shows words or Cut / Copy
    }

    private val independentVowel = mapOf(
        "\u09BE" to "আ", "\u09BF" to "ই", "\u09C0" to "ঈ", "\u09C1" to "উ", "\u09C2" to "ঊ",
        "\u09C3" to "ঋ", "\u09C7" to "এ", "\u09C8" to "ঐ", "\u09CC" to "ঔ",
    )

    /**
     * Bijoy typing rules (as on the Bijoy keyboard):
     *   ে then া  ->  ো          অ then a vowel sign  ->  that independent vowel (অ + া = আ)
     * Returns true if it handled the key.
     */
    private fun bijoyCompose(ic: InputConnection, text: String): Boolean {
        val prev = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        if (prev == "\u09C7" && text == "\u09BE") {
            ic.deleteSurroundingText(1, 0)
            ic.commitText("\u09CB", 1)
            return true
        }
        val ind = independentVowel[text]
        if (prev == "অ" && ind != null) {
            ic.deleteSurroundingText(1, 0)
            ic.commitText(ind, 1)
            return true
        }
        return false
    }

    override fun onEnter() {
        val ic = currentInputConnection ?: return
        finishComposing(ic)
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        val action = opts and EditorInfo.IME_MASK_ACTION
        if ((opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ||
            action == EditorInfo.IME_ACTION_NONE ||
            action == EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        } else {
            ic.performEditorAction(action)
        }
        updateAutoShift()
        refreshSuggestions()
    }

    override fun onLanguageChanged(bangla: Boolean) {
        Prefs.setLastLang(this, if (bangla) "bn" else "en")
        updateAutoShift()
    }

    /** Capital letter at the start of a sentence, when the app asks for it. */
    private fun updateAutoShift() {
        val v = kv ?: return
        if (!v.isEnglishLetters() || v.shift == Shift.LOCK) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        if (info.inputType == InputType.TYPE_NULL) return
        val caps = ic.getCursorCapsMode(info.inputType)
        v.setShift(if (caps != 0) Shift.ON else Shift.OFF)
    }

    // ------------------------------------------------------------------ voice typing

    private fun hasMic(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onMicTapped() {
        if (passwordField) {
            Toast.makeText(this, Msg.PASSWORD, Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasMic()) {
            pendingVoice = true
            val i = Intent(this, PermissionActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            return
        }
        openVoice()
    }

    private fun openVoice() {
        currentInputConnection?.let { finishComposing(it) }
        kv?.showVoice(true)
        startVoice()
    }

    private fun startVoice() {
        val v = voice ?: VoiceController(this, this).also { voice = it }
        v.setLanguage(kv?.voiceLang ?: "bn-BD")
        v.start()
    }

    override fun onVoiceToggle() {
        if (voiceState == VoiceController.State.IDLE) startVoice() else voice?.stop()
    }

    override fun onVoiceClose() {
        voice?.cancel()
        currentInputConnection?.let { finishComposing(it) }
        kv?.showVoice(false)
        refreshSuggestions()
    }

    override fun onVoiceLang(tag: String) {
        voice?.setLanguage(tag)
    }

    // ---- VoiceController.Callback ----

    override fun onState(s: VoiceController.State) {
        voiceState = s
        kv?.setVoiceState(s)
    }

    override fun onRms(level: Float) {
        kv?.setVoiceLevel(level)
    }

    override fun onError(message: String) {
        currentInputConnection?.let { finishComposing(it) }
        kv?.setVoiceError(message)
    }

    private fun leadingSpace(ic: InputConnection): String {
        val before = ic.getTextBeforeCursor(1, 0)
        return if (!before.isNullOrEmpty() && !before[0].isWhitespace()) " " else ""
    }

    override fun onPartial(text: String) {
        val ic = currentInputConnection ?: return
        if (!composing) {
            lead = leadingSpace(ic)
            composing = true
        }
        ic.setComposingText(lead + text, 1)
        kv?.setVoicePartial(text)
    }

    override fun onFinal(text: String) {
        val ic = currentInputConnection ?: return
        kv?.setVoicePartial("")
        if (text.isEmpty()) {
            finishComposing(ic)
            return
        }
        val prefix = if (composing) lead else leadingSpace(ic)
        ic.commitText("$prefix$text ", 1)   // also replaces the underlined partial text
        composing = false
        updateAutoShift()
    }
}
