package com.jrn.shobdo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Speech-to-text using the phone's built-in recognizer (the Google speech service).
 * It keeps listening again and again ("continuous dictation") until you tap stop.
 * Must be used from the main thread.
 */
class VoiceController(private val ctx: Context, private val cb: Callback) {

    interface Callback {
        fun onState(s: State)
        fun onPartial(text: String)
        fun onFinal(text: String)      // may be "" when nothing was recognised
        fun onRms(level: Float)        // 0..1
        fun onError(message: String)
    }

    enum class State { IDLE, LISTENING, PROCESSING }

    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var active = false     // user wants us to keep listening
    private var silent = 0         // consecutive "heard nothing" rounds
    private var retries = 0        // consecutive internal errors
    private var lang = "bn-BD"

    fun setLanguage(tag: String) {
        if (tag == lang) return
        lang = tag
        if (active) {
            main.removeCallbacksAndMessages(null)
            try { rec?.cancel() } catch (e: Exception) { }
            main.postDelayed({ if (active) listen() }, 250)
        }
    }

    fun start() {
        if (active) return
        active = true
        silent = 0
        retries = 0
        listen()
    }

    /** Stop listening but still deliver what was already said. */
    fun stop() {
        if (!active) return
        active = false
        main.removeCallbacksAndMessages(null)
        cb.onState(State.PROCESSING)
        try { rec?.stopListening() } catch (e: Exception) { }
        // safety net: if the engine never answers, go back to idle
        main.postDelayed({ if (!active) cb.onState(State.IDLE) }, 3500)
    }

    /** Stop immediately and throw away whatever is pending. */
    fun cancel() {
        active = false
        main.removeCallbacksAndMessages(null)
        try { rec?.cancel() } catch (e: Exception) { }
        cb.onState(State.IDLE)
    }

    fun destroy() {
        active = false
        main.removeCallbacksAndMessages(null)
        try { rec?.destroy() } catch (e: Exception) { }
        rec = null
    }

    // ------------------------------------------------------------------

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            fail(Msg.NO_ENGINE)
            return
        }
        val r = rec ?: SpeechRecognizer.createSpeechRecognizer(ctx).also {
            it.setRecognitionListener(listener)
            rec = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        try {
            r.startListening(intent)
            cb.onState(State.LISTENING)
        } catch (e: Exception) {
            fail(Msg.GENERIC)
        }
    }

    private fun fail(message: String) {
        active = false
        main.removeCallbacksAndMessages(null)
        cb.onState(State.IDLE)
        cb.onError(message)   // after onState so the message stays visible
    }

    private fun recreate() {
        try { rec?.destroy() } catch (e: Exception) { }
        rec = null
    }

    private fun first(b: Bundle?): String? =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private fun restartLater(delayMs: Long) {
        main.postDelayed({ if (active) listen() }, delayMs)
    }

    private fun handleError(code: Int) {
        when (code) {
            // 7 = no match, 6 = speech timeout
            7, 6 -> {
                if (!active) {
                    cb.onState(State.IDLE)
                } else if (++silent < 3) {
                    restartLater(200)
                } else {
                    active = false
                    cb.onState(State.IDLE)
                    cb.onError(Msg.NOTHING)
                }
            }
            // 5 = client side, 8 = recognizer busy, 11 = server disconnected
            5, 8, 11 -> {
                if (!active) {
                    cb.onState(State.IDLE)
                } else if (++retries <= 3) {
                    recreate()
                    restartLater(400)
                } else {
                    fail(Msg.BUSY)
                }
            }
            1, 2, 4 -> fail(Msg.NETWORK)       // network timeout / network / server
            9 -> fail(Msg.PERMISSION)          // insufficient permissions
            3 -> fail(Msg.AUDIO)
            10 -> fail(Msg.BUSY)               // too many requests
            12, 13 -> fail(Msg.LANG)           // language not supported / unavailable
            else -> fail(Msg.GENERIC + " ($code)")
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            cb.onState(State.LISTENING)
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            cb.onRms(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            cb.onState(State.PROCESSING)
        }

        override fun onError(error: Int) {
            handleError(error)
        }

        override fun onResults(results: Bundle?) {
            retries = 0
            val text = first(results)?.trim().orEmpty()
            if (text.isNotEmpty()) silent = 0
            cb.onFinal(text)
            if (active) restartLater(150) else cb.onState(State.IDLE)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = first(partialResults)?.trim().orEmpty()
            if (text.isNotEmpty()) {
                silent = 0
                retries = 0
                cb.onPartial(text)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
