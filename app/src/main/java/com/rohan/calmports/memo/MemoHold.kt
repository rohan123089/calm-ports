package com.rohan.calmports.memo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Writes down what you say for as long as you hold. The phone's recogniser stops at every pause, so it is
 * started again until you let go, and words already heard are kept even if it then fails.
 */
class MemoHold(private val context: Context) {
    var words by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var active by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var holding = false
    private var kept = ""
    private var quiet = 0
    private var faults = 0
    private var onDone: (String, String) -> Unit = { _, _ -> }
    private val restart = Runnable { begin() }
    private val giveUp = Runnable { finish("") }

    /** [done] gets the words, or nothing and the reason. */
    fun start(done: (words: String, problem: String) -> Unit) {
        cancel()
        onDone = done
        kept = ""
        words = ""
        quiet = 0
        faults = 0
        holding = true
        active = true
        begin()
    }

    fun release() {
        if (!active || !holding) return
        holding = false
        main.removeCallbacks(restart)
        val r = recognizer ?: return finish("")
        if (runCatching { r.stopListening() }.isFailure) return finish("")
        main.postDelayed(giveUp, 2_500)
    }

    fun cancel() {
        main.removeCallbacks(restart)
        main.removeCallbacks(giveUp)
        drop()
        holding = false
        active = false
        level = 0f
    }

    private fun drop() {
        val r = recognizer
        recognizer = null
        runCatching { r?.destroy() }
    }

    private fun finish(problem: String) {
        if (!active) return
        val text = words.trim()
        cancel()
        onDone(text, if (text.isEmpty()) problem.ifEmpty { "Didn't catch that." } else "")
    }

    private fun begin() {
        drop()
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
            ?: return finish("Couldn't start listening.")
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            private fun mine() = recognizer === r
            private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onRmsChanged(rmsdB: Float) { if (mine()) level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onPartialResults(partialResults: Bundle?) {
                val heard = first(partialResults)
                if (mine() && heard.isNotEmpty()) words = join(kept, heard)
            }
            override fun onResults(results: Bundle?) {
                if (!mine()) return
                val heard = first(results)
                if (heard.isNotEmpty()) { words = join(kept, heard); quiet = 0; faults = 0 } else quiet++
                again()
            }
            override fun onError(error: Int) {
                if (!mine()) return
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (++quiet > 30) return finish("")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> return finish("Allow the microphone for calm ports.")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> if (++faults > 2) return finish("No connection for listening. Tap Memo to type.")
                    else -> if (++faults > 3) return finish("Listening stopped working ($error). Tap Memo to type.")
                }
                again()
            }
        })
        val listen = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        if (runCatching { r.startListening(listen) }.isFailure) finish("Couldn't start listening.")
    }

    /** Keeps what was heard, then listens on or stops, depending on the finger. */
    private fun again() {
        kept = words
        if (!holding) return finish("")
        drop()
        main.postDelayed(restart, 120)
    }

    companion object {
        /** A pause only starts a new piece if what follows sounds like one. People also pause mid-sentence. */
        fun join(kept: String, heard: String) =
            if (kept.isEmpty()) heard else kept + (if (MemoParser.startsNew(heard)) "\n" else " ") + heard
    }
}
