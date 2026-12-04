package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Continuous speech-to-text transcriber used for Custom Wake Word listening, Note voice
 * dictation, and Meeting recording.
 *
 * Uses Daily Driver's built-in offline Vosk engine automatically whenever no Android system
 * RecognitionService is installed (e.g., GrapheneOS / de-Googled Android), when capturing
 * raw 16kHz PCM from the Even Realities glasses microphone, or when the offline model is
 * already cached — giving uninterrupted, zero-beep continuous transcription.
 */
class ContinuousSpeechTranscriber(
    private val context: Context,
    private val glassesManager: GlassesManager,
    private val tag: String = "ContinuousSpeech",
) {
    interface Callback {
        fun onStarted(audioSourceLabel: String)
        fun onPartialTranscript(text: String, audioSourceLabel: String)
        fun onFinalSegment(text: String, audioSourceLabel: String)
        fun onAudioLevel(level: Float) {}
        fun onError(message: String, fatal: Boolean)
        fun onStopped() {}
    }

    companion object {
        private const val SEGMENT_SILENCE_MS = 2_200L
        private const val NORMAL_RESTART_DELAY_MS = 250L
        private const val ERROR_RESTART_DELAY_MS = 1_200L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    private var callback: Callback? = null
    private var preferOnDeviceFirst: Boolean = false
    private var audioSourceLabel: String = "Phone Mic"
    private var latestPartial: String = ""

    private var voskSession: VoskAudioSession? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private val restartRunnable = Runnable {
        if (running.get()) {
            startPhoneMicSystemCycle()
        }
    }

    val isRunning: Boolean
        get() = running.get()

    fun start(
        preferGlassesMic: Boolean = true,
        preferOnDevice: Boolean = false,
        callback: Callback,
    ) {
        mainHandler.post {
            teardownOnMain()

            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                callback.onError(
                    "Microphone permission is required for speech transcription.",
                    fatal = true,
                )
                return@post
            }

            this.callback = callback
            this.preferOnDeviceFirst = preferOnDevice
            this.latestPartial = ""
            this.running.set(true)

            val canUseGlasses = preferGlassesMic && glassesManager.status.isGlassesReady
            val hasSystemService = VoskSpeechEngine.hasSystemSpeechService(context)
            // Always prefer built-in offline Vosk for continuous sessions when system STT is
            // absent (GrapheneOS), when using Glasses Mic PCM, or when the offline model is installed.
            val useBuiltInVosk = !hasSystemService ||
                canUseGlasses ||
                preferOnDevice ||
                VoskSpeechEngine.isModelAvailableOnDisk(context)

            if (useBuiltInVosk) {
                startBuiltInVoskSession(preferGlassesMic = canUseGlasses)
            } else {
                startPhoneMicSystemCycle()
            }
        }
    }

    /**
     * Stops continuous listening cleanly. If [flushPendingPartial] is true and a non-blank
     * partial transcript is in progress, it is emitted as a final segment before stopping.
     */
    fun stop(flushPendingPartial: Boolean = true) {
        mainHandler.post {
            if (!running.get()) return@post
            val activeVosk = voskSession
            if (activeVosk != null) {
                running.set(false)
                voskSession = null
                activeVosk.stop(flushPending = flushPendingPartial)
                val cb = callback
                callback = null
                cb?.onStopped()
                return@post
            }

            val pending = if (flushPendingPartial) latestPartial.trim() else ""
            val src = audioSourceLabel
            val cb = callback
            teardownOnMain()
            if (pending.isNotEmpty()) {
                cb?.onFinalSegment(pending, src)
            }
            cb?.onStopped()
        }
    }

    private fun startBuiltInVoskSession(preferGlassesMic: Boolean) {
        releaseSystemRecognizerOnly()
        val session = VoskAudioSession(
            context = context,
            glassesManager = glassesManager,
            continuous = true,
            tag = tag,
        )
        voskSession = session
        session.start(
            preferGlassesMic = preferGlassesMic,
            listener = object : VoskAudioSession.Listener {
                override fun onPreparing(statusMessage: String) {
                    if (!running.get()) return
                    callback?.onPartialTranscript(statusMessage, "Offline Engine")
                }

                override fun onStarted(audioSourceLabel: String) {
                    if (!running.get()) return
                    this@ContinuousSpeechTranscriber.audioSourceLabel = audioSourceLabel
                    callback?.onStarted(audioSourceLabel)
                }

                override fun onPartial(text: String, audioSourceLabel: String) {
                    if (!running.get()) return
                    latestPartial = text
                    callback?.onPartialTranscript(text, audioSourceLabel)
                }

                override fun onFinal(text: String, audioSourceLabel: String) {
                    if (!running.get()) return
                    latestPartial = ""
                    callback?.onFinalSegment(text, audioSourceLabel)
                }

                override fun onAudioLevel(level: Float) {
                    if (running.get()) {
                        callback?.onAudioLevel(level)
                    }
                }

                override fun onError(message: String) {
                    if (!running.get()) return
                    val cb = callback
                    teardownOnMain()
                    cb?.onError(message, fatal = true)
                }
            },
        )
    }

    private fun startPhoneMicSystemCycle() {
        if (!running.get()) return
        releaseSystemRecognizerOnly()
        audioSourceLabel = "Phone Mic"
        latestPartial = ""

        val recognizer = VoskSpeechEngine.createSystemRecognizer(
            context = context,
            preferOnDevice = preferOnDeviceFirst,
        )
        if (recognizer == null) {
            Log.d(tag, "No system SpeechRecognizer found; switching to built-in offline Vosk engine")
            startBuiltInVoskSession(preferGlassesMic = false)
            return
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(createRecognitionListener())

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SEGMENT_SILENCE_MS)
        }

        try {
            recognizer.startListening(intent)
            callback?.onStarted(audioSourceLabel)
        } catch (e: Exception) {
            Log.w(tag, "Failed starting system phone mic cycle (${e.message}); falling back to offline Vosk")
            startBuiltInVoskSession(preferGlassesMic = false)
        }
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (running.get()) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                callback?.onAudioLevel(normalized)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onPartialResults(partialResults: Bundle?) {
            if (!running.get()) return
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                latestPartial = text
                callback?.onPartialTranscript(text, audioSourceLabel)
            }
        }

        override fun onResults(results: Bundle?) {
            if (!running.get()) return
            val finalText = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
                .ifBlank { latestPartial.trim() }

            latestPartial = ""
            if (finalText.isNotEmpty()) {
                callback?.onFinalSegment(finalText, audioSourceLabel)
            }
            if (running.get()) {
                scheduleRestart(NORMAL_RESTART_DELAY_MS)
            }
        }

        override fun onError(error: Int) {
            if (!running.get()) return

            val partial = latestPartial.trim()
            latestPartial = ""
            if (partial.isNotEmpty()) {
                callback?.onFinalSegment(partial, audioSourceLabel)
            }

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                val cb = callback
                teardownOnMain()
                cb?.onError("Microphone permission denied.", fatal = true)
                return
            }

            val delayMs = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> NORMAL_RESTART_DELAY_MS

                else -> ERROR_RESTART_DELAY_MS
            }
            scheduleRestart(delayMs)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!running.get()) return
        releaseSystemRecognizerOnly()
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun releaseSystemRecognizerOnly() {
        mainHandler.removeCallbacks(restartRunnable)
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun teardownOnMain() {
        running.set(false)
        voskSession?.stop(flushPending = false)
        voskSession = null
        releaseSystemRecognizerOnly()
        latestPartial = ""
        callback = null
    }
}
