package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.mentra.bluetoothsdk.MicPcmEvent
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Captures speech from the Even Realities G1/G2 built-in glasses microphone (16kHz 16-bit PCM)
 * or the phone microphone and converts it into live partial and final text transcripts.
 *
 * Uses the built-in offline Vosk speech engine automatically whenever no Android system
 * RecognitionService is installed (such as on GrapheneOS / de-Googled devices), when the
 * offline model is already cached, or when streaming raw PCM from the glasses microphone,
 * with full system [SpeechRecognizer] interoperability on standard Android devices.
 */
class GlassesVoiceInputController(
    private val context: Context,
    private val glassesManager: GlassesManager,
) {
    interface Callback {
        fun onListeningStarted(audioSourceLabel: String)
        fun onPartialTranscript(text: String)
        fun onFinalTranscript(text: String, audioSourceLabel: String)
        fun onAudioLevel(level: Float)
        fun onError(message: String)
    }

    companion object {
        private const val TAG = "GlassesVoiceInput"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val PCM_QUEUE_CAPACITY = 160
        private const val SILENCE_THRESHOLD_RMS = 0.025f
        private const val SILENCE_AFTER_SPEECH_MS = 2_400L
        private const val NO_AUDIO_FALLBACK_TIMEOUT_MS = 3_000L
        private const val MAX_LISTEN_DURATION_MS = 22_000L
        private const val FINALIZE_GRACE_MS = 1_400L

        internal fun computeNormalizedRms(pcm16Le: ByteArray): Float {
            if (pcm16Le.size < 2) return 0f
            val sampleCount = pcm16Le.size / 2
            var sumSq = 0.0
            var i = 0
            while (i + 1 < pcm16Le.size) {
                val lo = pcm16Le[i].toInt() and 0xFF
                val hi = pcm16Le[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val norm = sample / 32768.0
                sumSq += norm * norm
                i += 2
            }
            val rms = sqrt(sumSq / sampleCount).toFloat()
            return (rms * 3.5f).coerceIn(0f, 1f)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val active = AtomicBoolean(false)

    private var callback: Callback? = null
    private var voskSession: VoskAudioSession? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var pipeReadFd: ParcelFileDescriptor? = null
    private var pipeWriteFd: ParcelFileDescriptor? = null
    private var pipeOutputStream: OutputStream? = null
    private var pcmQueue: ArrayBlockingQueue<ByteArray>? = null
    private var writerThread: Thread? = null

    private var usingGlassesMic: Boolean = false
    private var audioSourceLabel: String = "Glasses Mic"
    private var triedPhoneFallback: Boolean = false
    private var sessionStartedAtMs: Long = 0L
    private var receivedAnyGlassesPcm: Boolean = false
    private var heardSpeech: Boolean = false
    private var lastSpeechAtMs: Long = 0L
    private var latestPartial: String = ""
    private var stoppingForFinalResult: Boolean = false

    private val maxDurationRunnable = Runnable {
        if (active.get()) {
            Log.d(TAG, "Max listening duration reached; finalizing")
            stopAndFinalize()
        }
    }

    private val noAudioWatchdogRunnable = Runnable {
        if (active.get() && usingGlassesMic && !receivedAnyGlassesPcm) {
            Log.w(TAG, "No PCM frames received from glasses mic within ${NO_AUDIO_FALLBACK_TIMEOUT_MS}ms; falling back to phone mic")
            fallbackToPhoneMic()
        }
    }

    private val silenceCheckRunnable = object : Runnable {
        override fun run() {
            if (!active.get() || !usingGlassesMic) return
            val now = System.currentTimeMillis()
            if (heardSpeech && (now - lastSpeechAtMs) >= SILENCE_AFTER_SPEECH_MS) {
                stopAndFinalize()
                return
            }
            mainHandler.postDelayed(this, 250L)
        }
    }

    private val finalizeGraceRunnable = Runnable {
        if (active.get() && stoppingForFinalResult) {
            val captured = latestPartial.trim()
            val source = audioSourceLabel
            val cb = callback
            teardownOnMain()
            if (captured.isNotEmpty()) {
                cb?.onFinalTranscript(captured, source)
            } else {
                cb?.onError("Didn't catch anything. Try speaking again.")
            }
        }
    }

    val isListening: Boolean
        get() = active.get()

    fun start(
        preferGlassesMic: Boolean,
        callback: Callback,
    ) {
        mainHandler.post {
            teardownOnMain()

            val hasMicPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPermission) {
                callback.onError("Microphone permission required. Tap Grant Mic Permission to enable voice input.")
                return@post
            }

            this.callback = callback
            this.triedPhoneFallback = false
            this.latestPartial = ""
            this.stoppingForFinalResult = false
            this.active.set(true)

            val canUseGlasses = preferGlassesMic && glassesManager.status.isGlassesReady
            val hasSystemService = VoskSpeechEngine.hasSystemSpeechService(context)
            val useBuiltInVosk = !hasSystemService ||
                canUseGlasses ||
                VoskSpeechEngine.isModelAvailableOnDisk(context)

            if (useBuiltInVosk) {
                startBuiltInVoskSession(preferGlassesMic = canUseGlasses)
            } else {
                startPhoneMicSystemSession()
            }
        }
    }

    fun stopAndFinalize() {
        mainHandler.post {
            if (!active.get()) return@post
            val activeVosk = voskSession
            if (activeVosk != null) {
                activeVosk.stop(flushPending = true)
                return@post
            }

            if (stoppingForFinalResult) return@post
            stoppingForFinalResult = true
            mainHandler.removeCallbacks(silenceCheckRunnable)
            mainHandler.removeCallbacks(noAudioWatchdogRunnable)
            mainHandler.removeCallbacks(maxDurationRunnable)

            if (usingGlassesMic) {
                glassesManager.onMicPcmListener = null
                glassesManager.setGlassesMicEnabled(false)
                closeWritePipe()
            }
            runCatching { speechRecognizer?.stopListening() }
            mainHandler.postDelayed(finalizeGraceRunnable, FINALIZE_GRACE_MS)
        }
    }

    fun cancel() {
        mainHandler.post {
            teardownOnMain()
        }
    }

    private fun startBuiltInVoskSession(preferGlassesMic: Boolean) {
        releaseSystemRecognizerOnly()
        val session = VoskAudioSession(
            context = context,
            glassesManager = glassesManager,
            continuous = false,
            tag = TAG,
        )
        voskSession = session
        session.start(
            preferGlassesMic = preferGlassesMic,
            listener = object : VoskAudioSession.Listener {
                override fun onPreparing(statusMessage: String) {
                    if (!active.get()) return
                    callback?.onPartialTranscript(statusMessage)
                }

                override fun onStarted(audioSourceLabel: String) {
                    if (!active.get()) return
                    this@GlassesVoiceInputController.audioSourceLabel = audioSourceLabel
                    callback?.onListeningStarted(audioSourceLabel)
                }

                override fun onPartial(text: String, audioSourceLabel: String) {
                    if (!active.get()) return
                    latestPartial = text
                    callback?.onPartialTranscript(text)
                }

                override fun onFinal(text: String, audioSourceLabel: String) {
                    if (!active.get()) return
                    val cb = callback
                    teardownOnMain()
                    cb?.onFinalTranscript(text, audioSourceLabel)
                }

                override fun onAudioLevel(level: Float) {
                    if (active.get()) {
                        callback?.onAudioLevel(level)
                    }
                }

                override fun onError(message: String) {
                    if (!active.get()) return
                    val cb = callback
                    teardownOnMain()
                    cb?.onError(message)
                }
            },
        )
    }

    private fun fallbackToPhoneMic() {
        if (!active.get() || triedPhoneFallback) return
        triedPhoneFallback = true
        if (VoskSpeechEngine.hasSystemSpeechService(context)) {
            startPhoneMicSystemSession()
        } else {
            startBuiltInVoskSession(preferGlassesMic = false)
        }
    }

    private fun startPhoneMicSystemSession() {
        releaseSystemRecognizerOnly()
        usingGlassesMic = false
        audioSourceLabel = "Phone Mic"
        sessionStartedAtMs = System.currentTimeMillis()
        stoppingForFinalResult = false

        val recognizer = VoskSpeechEngine.createSystemRecognizer(context, preferOnDevice = false)
        if (recognizer == null) {
            Log.d(TAG, "System SpeechRecognizer unavailable; switching to built-in offline Vosk engine")
            startBuiltInVoskSession(preferGlassesMic = false)
            return
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(createRecognitionListener())

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_AFTER_SPEECH_MS)
        }

        try {
            recognizer.startListening(intent)
            callback?.onListeningStarted(audioSourceLabel)
            mainHandler.postDelayed(maxDurationRunnable, MAX_LISTEN_DURATION_MS)
        } catch (e: Exception) {
            Log.w(TAG, "System SpeechRecognizer failed to start (${e.message}); falling back to built-in offline Vosk")
            startBuiltInVoskSession(preferGlassesMic = false)
        }
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.d(TAG, "SpeechRecognizer ready ($audioSourceLabel)")
        }

        override fun onBeginningOfSpeech() {
            heardSpeech = true
            lastSpeechAtMs = System.currentTimeMillis()
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!usingGlassesMic && active.get()) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                callback?.onAudioLevel(normalized)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            Log.d(TAG, "SpeechRecognizer end of speech ($audioSourceLabel)")
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!active.get()) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                latestPartial = text
                heardSpeech = true
                lastSpeechAtMs = System.currentTimeMillis()
                callback?.onPartialTranscript(text)
            }
        }

        override fun onResults(results: Bundle?) {
            if (!active.get()) return
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val finalText = matches?.firstOrNull()?.trim().orEmpty().ifBlank { latestPartial.trim() }
            val source = audioSourceLabel
            val cb = callback
            teardownOnMain()
            if (finalText.isNotEmpty()) {
                cb?.onFinalTranscript(finalText, source)
            } else {
                cb?.onError("Didn't catch anything. Try speaking again.")
            }
        }

        override fun onError(error: Int) {
            if (!active.get()) return
            val elapsed = System.currentTimeMillis() - sessionStartedAtMs
            Log.w(TAG, "SpeechRecognizer error=$error ($audioSourceLabel, elapsed=${elapsed}ms)")

            if (latestPartial.isNotBlank() &&
                (stoppingForFinalResult || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
            ) {
                val captured = latestPartial.trim()
                val source = audioSourceLabel
                val cb = callback
                teardownOnMain()
                cb?.onFinalTranscript(captured, source)
                return
            }

            // If system SpeechRecognizer rejects/fails immediately, transparently switch to built-in Vosk
            if (elapsed < 2_500L && (
                    error == SpeechRecognizer.ERROR_CLIENT ||
                        error == SpeechRecognizer.ERROR_AUDIO ||
                        error == SpeechRecognizer.ERROR_SERVER ||
                        error == SpeechRecognizer.ERROR_NETWORK
                    )
            ) {
                Log.d(TAG, "System recognizer error=$error; switching to built-in offline Vosk engine")
                startBuiltInVoskSession(preferGlassesMic = false)
                return
            }

            val cb = callback
            teardownOnMain()
            cb?.onError(speechErrorToMessage(error))
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun closeWritePipe() {
        pcmQueue?.offer(ByteArray(0))
        runCatching { pipeOutputStream?.close() }
        pipeOutputStream = null
        runCatching { pipeWriteFd?.close() }
        pipeWriteFd = null
    }

    private fun releaseSystemRecognizerOnly() {
        mainHandler.removeCallbacks(noAudioWatchdogRunnable)
        mainHandler.removeCallbacks(silenceCheckRunnable)
        mainHandler.removeCallbacks(maxDurationRunnable)
        mainHandler.removeCallbacks(finalizeGraceRunnable)

        if (usingGlassesMic) {
            glassesManager.onMicPcmListener = null
            glassesManager.setGlassesMicEnabled(false)
        }
        closeWritePipe()
        writerThread?.interrupt()
        writerThread = null
        pcmQueue = null

        runCatching { pipeReadFd?.close() }
        pipeReadFd = null

        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun teardownOnMain() {
        active.set(false)
        stoppingForFinalResult = false
        voskSession?.stop(flushPending = false)
        voskSession = null
        releaseSystemRecognizerOnly()
        callback = null
        latestPartial = ""
    }

    private fun speechErrorToMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission denied. Grant audio permission to talk to AI Helper."
        SpeechRecognizer.ERROR_NO_MATCH ->
            "Didn't catch any speech. Triple-tap again and speak clearly."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No speech detected. Triple-tap again when ready."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition network error. Check connectivity and try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Speech recognizer is busy. Wait a moment and try again."
        SpeechRecognizer.ERROR_AUDIO ->
            "Audio capture error on microphone."
        else -> "Voice recognition failed (code $error)."
    }
}
