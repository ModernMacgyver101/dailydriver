package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.mentra.bluetoothsdk.MicPcmEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

enum class VoskModelStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    LOADING,
    READY,
    ERROR,
}

data class VoskModelState(
    val status: VoskModelStatus = VoskModelStatus.NOT_DOWNLOADED,
    val progressPercent: Int = 0,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * Self-contained, privacy-first offline Speech-to-Text engine powered by Vosk (`0.3.75`).
 *
 * Works on GrapheneOS, de-Googled Android, and all standard Android devices with zero
 * dependency on Google Play Services or a system [RecognitionService]. Accepts raw
 * 16kHz 16-bit mono PCM natively from both the Even Realities G1/G2 built-in glasses
 * microphone and the phone's [AudioRecord] microphone.
 */
object VoskSpeechEngine {
    private const val TAG = "VoskSpeechEngine"
    const val SAMPLE_RATE_HZ = 16_000
    private const val MODEL_DIR_NAME = "vosk-model-small-en-us-0.15"
    private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    private const val READY_MARKER = ".ready"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000

    private val preferredSystemServicePackages = listOf(
        "com.google.android.tts",
        "com.google.android.as",
        "com.google.android.googlequicksearchbox",
    )

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedModel: Model? = null

    private var inflightLoad: CompletableDeferred<Result<Model>>? = null

    private val _state = MutableStateFlow(VoskModelState())
    val state: StateFlow<VoskModelState> = _state.asStateFlow()

    fun modelDirectory(context: Context): File =
        File(File(context.applicationContext.filesDir, "vosk-models"), MODEL_DIR_NAME)

    fun isModelAvailableOnDisk(context: Context): Boolean {
        val dir = modelDirectory(context)
        return dir.isDirectory && File(dir, READY_MARKER).exists()
    }

    fun refreshStateFromDisk(context: Context) {
        if (cachedModel != null) {
            _state.value = VoskModelState(
                status = VoskModelStatus.READY,
                progressPercent = 100,
                statusMessage = "Offline speech engine ready",
            )
            return
        }
        val current = _state.value.status
        if (current == VoskModelStatus.DOWNLOADING || current == VoskModelStatus.LOADING) return
        if (isModelAvailableOnDisk(context)) {
            _state.value = VoskModelState(
                status = VoskModelStatus.READY,
                progressPercent = 100,
                statusMessage = "Offline speech model installed",
            )
        }
    }

    /**
     * Checks whether the device has any usable Android system [RecognitionService].
     * On GrapheneOS / AOSP devices without Google Speech Services or a third-party voice
     * recognition provider installed, this returns `false` and Daily Driver automatically
     * uses its built-in offline Vosk speech engine.
     */
    fun hasSystemSpeechService(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (SpeechRecognizer.isRecognitionAvailable(appCtx)) return true
        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(appCtx)) return true
        return findInstalledRecognitionComponent(appCtx) != null
    }

    /**
     * Creates a system Android [SpeechRecognizer] if one is installed on the device,
     * falling back to explicitly querying installed [RecognitionService] components when
     * the system default component isn't configured.
     */
    fun createSystemRecognizer(context: Context, preferOnDevice: Boolean): SpeechRecognizer? {
        val appCtx = context.applicationContext
        if (preferOnDevice && SpeechRecognizer.isOnDeviceRecognitionAvailable(appCtx)) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appCtx) }
                .getOrNull()
                ?.let { return it }
        }
        if (SpeechRecognizer.isRecognitionAvailable(appCtx)) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(appCtx) }
                .getOrNull()
                ?.let { return it }
        }
        val explicitComponent = findInstalledRecognitionComponent(appCtx)
        if (explicitComponent != null) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(appCtx, explicitComponent) }
                .getOrNull()
                ?.let { return it }
        }
        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(appCtx)) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appCtx) }
                .getOrNull()
                ?.let { return it }
        }
        return null
    }

    private fun findInstalledRecognitionComponent(context: Context): ComponentName? {
        val services = runCatching {
            context.packageManager.queryIntentServices(
                Intent(RecognitionService.SERVICE_INTERFACE),
                0,
            )
        }.getOrDefault(emptyList())
        if (services.isEmpty()) return null

        val sorted = services.sortedBy { resolveInfo ->
            val pkg = resolveInfo.serviceInfo?.packageName.orEmpty()
            val prefIdx = preferredSystemServicePackages.indexOf(pkg)
            if (prefIdx >= 0) prefIdx else preferredSystemServicePackages.size
        }
        val best = sorted.firstOrNull()?.serviceInfo ?: return null
        return ComponentName(best.packageName, best.name)
    }

    /**
     * Ensures the offline English Vosk speech model (~40 MB) is downloaded and loaded into memory.
     * Multiple concurrent callers share the same in-flight download/load operation.
     */
    suspend fun ensureModelLoaded(context: Context): Result<Model> {
        cachedModel?.let { return Result.success(it) }

        val appCtx = context.applicationContext
        val deferred: CompletableDeferred<Result<Model>>
        val shouldStartWork: Boolean
        synchronized(lock) {
            cachedModel?.let { return Result.success(it) }
            val existing = inflightLoad
            if (existing != null && !existing.isCompleted) {
                deferred = existing
                shouldStartWork = false
            } else {
                deferred = CompletableDeferred()
                inflightLoad = deferred
                shouldStartWork = true
            }
        }

        if (!shouldStartWork) {
            return deferred.await()
        }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val targetDir = modelDirectory(appCtx)
                if (!isModelAvailableOnDisk(appCtx)) {
                    downloadAndExtractModel(appCtx, targetDir)
                }
                _state.value = VoskModelState(
                    status = VoskModelStatus.LOADING,
                    progressPercent = 100,
                    statusMessage = "Loading offline speech engine...",
                )
                runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
                val model = Model(targetDir.absolutePath)
                cachedModel = model
                _state.value = VoskModelState(
                    status = VoskModelStatus.READY,
                    progressPercent = 100,
                    statusMessage = "Offline speech engine ready",
                )
                model
            }.onFailure { err ->
                Log.e(TAG, "Failed to prepare offline Vosk speech model: ${err.message}", err)
                _state.value = VoskModelState(
                    status = VoskModelStatus.ERROR,
                    progressPercent = 0,
                    errorMessage = err.message ?: "Failed to prepare offline speech model.",
                )
            }
        }

        synchronized(lock) {
            if (inflightLoad === deferred) {
                inflightLoad = null
            }
        }
        deferred.complete(result)
        return result
    }

    /**
     * Triggers background download & loading of the offline speech model so it's ready immediately.
     */
    fun preloadInBackground(context: Context) {
        scope.launch {
            ensureModelLoaded(context)
        }
    }

    private fun downloadAndExtractModel(context: Context, targetDir: File) {
        val parentDir = targetDir.parentFile ?: context.filesDir
        parentDir.mkdirs()

        val tempZip = File(parentDir, "$MODEL_DIR_NAME.zip.tmp")
        val tempExtractDir = File(parentDir, "$MODEL_DIR_NAME.extract.tmp")
        tempZip.delete()
        tempExtractDir.deleteRecursively()

        _state.value = VoskModelState(
            status = VoskModelStatus.DOWNLOADING,
            progressPercent = 0,
            statusMessage = "Downloading offline speech model (~40 MB)...",
        )

        var conn: HttpURLConnection? = null
        try {
            val url = URL(MODEL_URL)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download failed (HTTP $code). Check internet connection.")
            }
            val totalBytes = conn.contentLengthLong
            var downloadedBytes = 0L
            var lastReportedPct = -1

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tempZip).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            if (pct != lastReportedPct && (pct - lastReportedPct >= 2 || pct == 99)) {
                                lastReportedPct = pct
                                _state.value = VoskModelState(
                                    status = VoskModelStatus.DOWNLOADING,
                                    progressPercent = pct,
                                    statusMessage = "Downloading offline speech model ($pct%)...",
                                )
                            }
                        }
                    }
                    output.flush()
                }
            }
        } catch (e: Exception) {
            tempZip.delete()
            throw IllegalStateException(
                "Couldn't download offline speech model: ${e.message ?: "Check internet connection"}",
                e,
            )
        } finally {
            conn?.disconnect()
        }

        _state.value = VoskModelState(
            status = VoskModelStatus.DOWNLOADING,
            progressPercent = 99,
            statusMessage = "Unpacking offline speech model...",
        )

        try {
            tempExtractDir.mkdirs()
            val canonicalRoot = tempExtractDir.canonicalPath + File.separator
            ZipInputStream(BufferedInputStream(tempZip.inputStream())).use { zis ->
                val buffer = ByteArray(16 * 1024)
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(tempExtractDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                        throw SecurityException("Blocked invalid zip entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read < 0) break
                                fos.write(buffer, 0, read)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            // Locate the extracted model root (zip typically contains a top-level vosk-model-* folder)
            val nestedRoot = File(tempExtractDir, MODEL_DIR_NAME)
            val extractedRoot = when {
                nestedRoot.isDirectory -> nestedRoot
                else -> tempExtractDir.listFiles()?.firstOrNull { it.isDirectory } ?: tempExtractDir
            }

            if (targetDir.exists()) {
                targetDir.deleteRecursively()
            }
            if (!extractedRoot.renameTo(targetDir)) {
                extractedRoot.copyRecursively(targetDir, overwrite = true)
            }
            File(targetDir, READY_MARKER).writeText("ok")
        } finally {
            tempZip.delete()
            tempExtractDir.deleteRecursively()
        }
    }

    internal fun parseVoskResultText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(json).optString("text", "").trim()
        }.getOrDefault("")
    }

    internal fun parseVoskPartialText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(json).optString("partial", "").trim()
        }.getOrDefault("")
    }
}

/**
 * Active offline Vosk audio transcription session supporting both single-utterance prompts
 * (`continuous = false`) and continuous multi-utterance streams (`continuous = true`, used
 * for Custom Wake Word, Note dictation, and Meeting recording).
 */
class VoskAudioSession(
    private val context: Context,
    private val glassesManager: GlassesManager,
    private val continuous: Boolean,
    private val tag: String = "VoskAudioSession",
) {
    interface Listener {
        fun onPreparing(statusMessage: String) {}
        fun onStarted(audioSourceLabel: String)
        fun onPartial(text: String, audioSourceLabel: String)
        fun onFinal(text: String, audioSourceLabel: String)
        fun onAudioLevel(level: Float) {}
        fun onError(message: String)
        fun onStopped() {}
    }

    companion object {
        private const val SAMPLE_RATE_HZ = VoskSpeechEngine.SAMPLE_RATE_HZ
        private const val PCM_QUEUE_CAPACITY = 200
        private const val SILENCE_THRESHOLD_RMS = 0.025f
        private const val SINGLE_UTTERANCE_SILENCE_MS = 2_000L
        private const val MAX_SINGLE_UTTERANCE_MS = 24_000L
        private const val NO_GLASSES_PCM_FALLBACK_MS = 3_200L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val running = AtomicBoolean(false)
    private val finalizing = AtomicBoolean(false)

    private var listener: Listener? = null
    private var audioThread: Thread? = null
    private var pcmQueue: ArrayBlockingQueue<ByteArray>? = null
    private var usingGlassesMic: Boolean = false
    private var audioSourceLabel: String = "Phone Mic"

    @Volatile
    private var receivedAnyGlassesPcm: Boolean = false

    @Volatile
    private var stopRequested: Boolean = false

    @Volatile
    private var flushOnStop: Boolean = true

    val isRunning: Boolean
        get() = running.get()

    fun start(
        preferGlassesMic: Boolean,
        listener: Listener,
    ) {
        stop(flushPending = false)

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            listener.onError("Microphone permission is required for speech recognition.")
            return
        }

        this.listener = listener
        this.running.set(true)
        this.finalizing.set(false)
        this.stopRequested = false
        this.flushOnStop = true

        scope.launch {
            val progressJob = launch {
                VoskSpeechEngine.state.collect { state ->
                    if (!running.get()) return@collect
                    if (state.status == VoskModelStatus.DOWNLOADING || state.status == VoskModelStatus.LOADING) {
                        state.statusMessage?.let { msg ->
                            listener.onPreparing(msg)
                        }
                    }
                }
            }

            val modelResult = VoskSpeechEngine.ensureModelLoaded(context)
            progressJob.cancel()

            if (!running.get()) return@launch

            modelResult.onFailure { err ->
                running.set(false)
                val cb = this@VoskAudioSession.listener
                this@VoskAudioSession.listener = null
                cb?.onError(err.message ?: "Offline speech model could not be loaded.")
                return@launch
            }

            val model = modelResult.getOrNull() ?: return@launch
            val startWithGlasses = preferGlassesMic && glassesManager.status.isGlassesReady
            launchAudioThread(model, startWithGlasses)
        }
    }

    fun stop(flushPending: Boolean = true) {
        if (!running.getAndSet(false)) return
        flushOnStop = flushPending
        stopRequested = true
        if (usingGlassesMic) {
            glassesManager.onMicPcmListener = null
            glassesManager.setGlassesMicEnabled(false)
        }
        pcmQueue?.offer(ByteArray(0))
        audioThread?.interrupt()
        audioThread = null
    }

    private fun launchAudioThread(model: Model, startWithGlasses: Boolean) {
        audioThread = Thread({
            var recognizer: Recognizer? = null
            try {
                recognizer = Recognizer(model, SAMPLE_RATE_HZ.toFloat())
                if (startWithGlasses) {
                    val fellBackToPhone = runGlassesPcmLoop(recognizer)
                    if (fellBackToPhone && running.get() && !stopRequested) {
                        recognizer.reset()
                        runPhoneAudioRecordLoop(recognizer)
                    }
                } else {
                    runPhoneAudioRecordLoop(recognizer)
                }
            } catch (e: Exception) {
                if (running.get() && !stopRequested) {
                    Log.e(tag, "Vosk audio loop failed: ${e.message}", e)
                    val msg = e.message ?: "Microphone capture error"
                    mainHandler.post {
                        running.set(false)
                        listener?.onError(msg)
                    }
                }
            } finally {
                if (usingGlassesMic) {
                    glassesManager.onMicPcmListener = null
                    mainHandler.post { glassesManager.setGlassesMicEnabled(false) }
                }
                runCatching { recognizer?.close() }
                mainHandler.post {
                    running.set(false)
                    listener?.onStopped()
                }
            }
        }, "${tag}Worker").apply {
            isDaemon = true
            start()
        }
    }

    /**
     * Streams 16kHz 16-bit mono PCM directly from the Even Realities glasses microphone.
     * Returns `true` if no PCM frames arrived within [NO_GLASSES_PCM_FALLBACK_MS] and the
     * caller should transparently fall back to the phone microphone.
     */
    private fun runGlassesPcmLoop(recognizer: Recognizer): Boolean {
        usingGlassesMic = true
        audioSourceLabel = "Glasses Mic"
        receivedAnyGlassesPcm = false

        val queue = ArrayBlockingQueue<ByteArray>(PCM_QUEUE_CAPACITY)
        pcmQueue = queue

        glassesManager.onMicPcmListener = { event: MicPcmEvent ->
            if (running.get() && !stopRequested && event.pcm.isNotEmpty()) {
                receivedAnyGlassesPcm = true
                if (!queue.offer(event.pcm)) {
                    queue.poll()
                    queue.offer(event.pcm)
                }
            }
        }
        mainHandler.post {
            glassesManager.setGlassesMicEnabled(true)
            if (running.get()) listener?.onStarted(audioSourceLabel)
        }

        val startedAt = System.currentTimeMillis()
        val tracker = UtteranceTracker()

        while (running.get() && !stopRequested) {
            val chunk = try {
                queue.poll(200L, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            }

            val now = System.currentTimeMillis()
            if (chunk == null) {
                if (!receivedAnyGlassesPcm && (now - startedAt) >= NO_GLASSES_PCM_FALLBACK_MS) {
                    Log.w(tag, "No glasses PCM received within ${NO_GLASSES_PCM_FALLBACK_MS}ms; switching to Phone Mic")
                    glassesManager.onMicPcmListener = null
                    mainHandler.post { glassesManager.setGlassesMicEnabled(false) }
                    usingGlassesMic = false
                    return true
                }
                if (!continuous && tracker.shouldFinishSingleUtterance(now, startedAt)) {
                    emitSingleFinal(recognizer, tracker)
                    return false
                }
                continue
            }

            if (chunk.isEmpty()) break
            if (processPcmChunk(recognizer, chunk, chunk.size, tracker, now, startedAt)) {
                return false
            }
        }

        if (flushOnStop) {
            emitFlushFinal(recognizer, tracker)
        }
        return false
    }

    @SuppressLint("MissingPermission")
    private fun runPhoneAudioRecordLoop(recognizer: Recognizer) {
        usingGlassesMic = false
        audioSourceLabel = "Phone Mic"

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(3200)
        val bufferSize = maxOf(minBuf * 2, 6400)

        val record = createAudioRecord(bufferSize)
            ?: throw IllegalStateException("Unable to open phone microphone for recording.")

        val readBuffer = ByteArray(3200) // ~100ms of 16kHz 16-bit mono PCM
        val startedAt = System.currentTimeMillis()
        val tracker = UtteranceTracker()

        try {
            record.startRecording()
            mainHandler.post {
                if (running.get()) listener?.onStarted(audioSourceLabel)
            }

            while (running.get() && !stopRequested) {
                val bytesRead = record.read(readBuffer, 0, readBuffer.size)
                if (bytesRead <= 0) {
                    if (bytesRead == AudioRecord.ERROR_INVALID_OPERATION || bytesRead == AudioRecord.ERROR_BAD_VALUE) {
                        break
                    }
                    continue
                }
                val now = System.currentTimeMillis()
                if (processPcmChunk(recognizer, readBuffer, bytesRead, tracker, now, startedAt)) {
                    return
                }
            }

            if (flushOnStop) {
                emitFlushFinal(recognizer, tracker)
            }
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSize: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }

    /**
     * Feeds a PCM buffer into Vosk. Returns `true` if a single-utterance session finished.
     */
    private fun processPcmChunk(
        recognizer: Recognizer,
        pcm: ByteArray,
        length: Int,
        tracker: UtteranceTracker,
        nowMs: Long,
        startedAtMs: Long,
    ): Boolean {
        val level = GlassesVoiceInputController.computeNormalizedRms(
            if (length == pcm.size) pcm else pcm.copyOf(length),
        )
        if (level >= SILENCE_THRESHOLD_RMS) {
            tracker.heardAudio = true
            tracker.lastActivityMs = nowMs
        }
        mainHandler.post {
            if (running.get()) listener?.onAudioLevel(level)
        }

        val isFinalBoundary = recognizer.acceptWaveForm(pcm, length)
        if (isFinalBoundary) {
            val finalText = VoskSpeechEngine.parseVoskResultText(recognizer.result)
            if (finalText.isNotEmpty()) {
                tracker.lastPartial = ""
                tracker.lastActivityMs = nowMs
                if (continuous) {
                    val src = audioSourceLabel
                    mainHandler.post {
                        if (running.get()) listener?.onFinal(finalText, src)
                    }
                } else {
                    if (tracker.accumulatedSingle.isNotEmpty()) {
                        tracker.accumulatedSingle.append(' ')
                    }
                    tracker.accumulatedSingle.append(finalText)
                    val combined = tracker.accumulatedSingle.toString().trim()
                    val src = audioSourceLabel
                    mainHandler.post {
                        if (running.get()) listener?.onPartial(combined, src)
                    }
                }
            }
        } else {
            val partial = VoskSpeechEngine.parseVoskPartialText(recognizer.partialResult)
            if (partial.isNotEmpty() && partial != tracker.lastPartial) {
                tracker.lastPartial = partial
                tracker.heardAudio = true
                tracker.lastActivityMs = nowMs
                val displayPartial = if (!continuous && tracker.accumulatedSingle.isNotEmpty()) {
                    "${tracker.accumulatedSingle} $partial"
                } else {
                    partial
                }
                val src = audioSourceLabel
                mainHandler.post {
                    if (running.get()) listener?.onPartial(displayPartial, src)
                }
            }
        }

        if (!continuous && tracker.shouldFinishSingleUtterance(nowMs, startedAtMs)) {
            emitSingleFinal(recognizer, tracker)
            return true
        }
        return false
    }

    private fun emitSingleFinal(recognizer: Recognizer, tracker: UtteranceTracker) {
        if (!finalizing.compareAndSet(false, true)) return
        val tail = VoskSpeechEngine.parseVoskResultText(recognizer.finalResult)
        val combined = buildString {
            append(tracker.accumulatedSingle.toString().trim())
            if (tail.isNotEmpty()) {
                if (isNotEmpty()) append(' ')
                append(tail)
            } else if (isEmpty() && tracker.lastPartial.isNotBlank()) {
                append(tracker.lastPartial.trim())
            }
        }.trim()

        val src = audioSourceLabel
        running.set(false)
        mainHandler.post {
            if (combined.isNotEmpty()) {
                listener?.onFinal(combined, src)
            } else {
                listener?.onError("Didn't catch anything. Try speaking again.")
            }
        }
    }

    private fun emitFlushFinal(recognizer: Recognizer, tracker: UtteranceTracker) {
        if (!continuous) {
            emitSingleFinal(recognizer, tracker)
            return
        }
        val tail = VoskSpeechEngine.parseVoskResultText(recognizer.finalResult)
            .ifBlank { tracker.lastPartial.trim() }
        if (tail.isNotEmpty()) {
            val src = audioSourceLabel
            mainHandler.post {
                listener?.onFinal(tail, src)
            }
        }
    }

    private class UtteranceTracker {
        var heardAudio: Boolean = false
        var lastActivityMs: Long = 0L
        var lastPartial: String = ""
        val accumulatedSingle = StringBuilder()

        fun hasRecognizedText(): Boolean =
            accumulatedSingle.isNotEmpty() || lastPartial.isNotBlank()

        fun shouldFinishSingleUtterance(nowMs: Long, startedAtMs: Long): Boolean {
            if ((nowMs - startedAtMs) >= MAX_SINGLE_UTTERANCE_MS) return true
            if (hasRecognizedText() && lastActivityMs > 0L && (nowMs - lastActivityMs) >= SINGLE_UTTERANCE_SILENCE_MS) {
                return true
            }
            return false
        }
    }
}
