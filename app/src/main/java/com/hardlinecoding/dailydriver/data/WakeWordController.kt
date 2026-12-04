package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.util.Log

data class WakeWordMatch(
    val wakeWord: String,
    val trailingPrompt: String,
)

/**
 * Pure text matching utility for custom user-designated Ollama wake words.
 * Normalizes case, apostrophes, punctuation, and extra whitespace so spoken transcripts
 * like `"Hey, driver! What time is it?"` cleanly match wake word `"hey driver"`.
 */
object WakeWordMatcher {
    private val nonWordRegex = Regex("[^\\p{L}\\p{Nd}\\s]+")
    private val whitespaceRegex = Regex("\\s+")

    fun normalize(raw: String): String =
        raw.lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace(nonWordRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()

    /**
     * Checks if [transcript] contains [wakeWord] on word boundaries.
     * Returns a [WakeWordMatch] containing any words spoken *after* the wake word,
     * or `null` if the wake word was not detected.
     */
    fun match(transcript: String, wakeWord: String): WakeWordMatch? {
        val normWake = normalize(wakeWord)
        if (normWake.length < 2) return null

        val normTranscript = normalize(transcript)
        if (normTranscript.isEmpty()) return null

        val wakeWords = normWake.split(' ')
        val transcriptWords = normTranscript.split(' ')
        if (transcriptWords.size < wakeWords.size) return null

        for (startIdx in 0..(transcriptWords.size - wakeWords.size)) {
            var allMatched = true
            for (offset in wakeWords.indices) {
                if (transcriptWords[startIdx + offset] != wakeWords[offset]) {
                    allMatched = false
                    break
                }
            }
            if (allMatched) {
                val afterStart = startIdx + wakeWords.size
                val trailing = if (afterStart < transcriptWords.size) {
                    transcriptWords.subList(afterStart, transcriptWords.size).joinToString(" ").trim()
                } else {
                    ""
                }
                return WakeWordMatch(
                    wakeWord = wakeWord.trim(),
                    trailingPrompt = trailing,
                )
            }
        }
        return null
    }
}

/**
 * Continuously listens (using the glasses built-in mic when connected, or phone mic fallback)
 * for the user's custom Ollama wake word and invokes [onWakeWordDetected] when triggered.
 */
class WakeWordController(
    context: Context,
    glassesManager: GlassesManager,
) {
    companion object {
        private const val TAG = "WakeWordController"
        private const val TRIGGER_DEBOUNCE_MS = 2_500L
    }

    private val transcriber = ContinuousSpeechTranscriber(
        context = context.applicationContext,
        glassesManager = glassesManager,
        tag = TAG,
    )

    private var activeWakeWord: String = OllamaConfig.DEFAULT_WAKE_WORD
    private var lastTriggerAtMs: Long = 0L

    val isRunning: Boolean
        get() = transcriber.isRunning

    fun start(
        wakeWord: String,
        onStateChanged: (isListening: Boolean, audioSource: String?, statusMessage: String?) -> Unit,
        onWakeWordDetected: (match: WakeWordMatch, audioSource: String) -> Unit,
    ) {
        val cleaned = wakeWord.trim()
        if (cleaned.length < 2) {
            stop()
            onStateChanged(false, null, "Enter a wake word (at least 2 characters).")
            return
        }
        activeWakeWord = cleaned

        transcriber.start(
            preferGlassesMic = true,
            preferOnDevice = true,
            callback = object : ContinuousSpeechTranscriber.Callback {
                override fun onStarted(audioSourceLabel: String) {
                    onStateChanged(
                        true,
                        audioSourceLabel,
                        "Listening for \"$activeWakeWord\" ($audioSourceLabel)",
                    )
                }

                override fun onPartialTranscript(text: String, audioSourceLabel: String) {
                    checkTranscript(
                        text = text,
                        audioSourceLabel = audioSourceLabel,
                        isFinal = false,
                        onStateChanged = onStateChanged,
                        onWakeWordDetected = onWakeWordDetected,
                    )
                }

                override fun onFinalSegment(text: String, audioSourceLabel: String) {
                    checkTranscript(
                        text = text,
                        audioSourceLabel = audioSourceLabel,
                        isFinal = true,
                        onStateChanged = onStateChanged,
                        onWakeWordDetected = onWakeWordDetected,
                    )
                }

                override fun onError(message: String, fatal: Boolean) {
                    if (fatal) {
                        onStateChanged(false, null, message)
                    }
                }

                override fun onStopped() {
                    onStateChanged(false, null, null)
                }
            },
        )
    }

    fun stop() {
        transcriber.stop(flushPendingPartial = false)
    }

    private fun checkTranscript(
        text: String,
        audioSourceLabel: String,
        isFinal: Boolean,
        onStateChanged: (isListening: Boolean, audioSource: String?, statusMessage: String?) -> Unit,
        onWakeWordDetected: (match: WakeWordMatch, audioSource: String) -> Unit,
    ) {
        val hit = WakeWordMatcher.match(text, activeWakeWord) ?: return
        val now = System.currentTimeMillis()
        if (now - lastTriggerAtMs < TRIGGER_DEBOUNCE_MS) return

        // If the user spoke the wake word on a partial result without trailing words yet,
        // activate immediately so the glasses switch to the AI Helper page and actively listen.
        // If this is a final result with trailing words, pass the trailing prompt straight through!
        val effectiveMatch = if (isFinal) hit else hit.copy(trailingPrompt = "")
        lastTriggerAtMs = now
        Log.d(TAG, "Wake word '${hit.wakeWord}' matched via $audioSourceLabel (trailing='${effectiveMatch.trailingPrompt}')")

        // Release mic cleanly before launching the AI Helper voice session
        transcriber.stop(flushPendingPartial = false)
        onStateChanged(false, null, "Wake word \"$activeWakeWord\" detected!")
        onWakeWordDetected(effectiveMatch, audioSourceLabel)
    }
}
