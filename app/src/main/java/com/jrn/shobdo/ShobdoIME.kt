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

    // voice text that is currently "being typed" (shown underlined until it is final)
    private var composing = false
    private var lead = ""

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
        v.reloadThemeIfChanged()
        v.setMicEnabled(!passwordField)
        v.setPage(startPage(info))
        updateAutoShift()

        if (pendingVoice && hasMic()) {
            pendingVoice = false
            openVoice()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        voice?.cancel()
        composing = false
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
            else -> if (Prefs.lastLang(this) == "bn") Page.BN1 else Page.EN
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

    private fun finishComposing(ic: InputConnection) {
        if (composing) {
            ic.finishComposingText()
            composing = false
        }
    }

    override fun onText(text: String) {
        val ic = currentInputConnection ?: return
        finishComposing(ic)
        ic.commitText(text, 1)
        updateAutoShift()
    }

    override fun onBackspace() {
        val ic = currentInputConnection ?: return
        finishComposing(ic)
        // let the app delete one character itself (handles selections, emoji, conjuncts)
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        updateAutoShift()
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
