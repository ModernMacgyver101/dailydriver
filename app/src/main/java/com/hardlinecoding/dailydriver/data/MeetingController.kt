package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coordinates live meeting speech-to-text recording (via glasses mic or phone mic),
 * persistent transcript storage, and Ollama-powered meeting summarization.
 */
class MeetingController(
    context: Context,
    private val glassesManager: GlassesManager,
) {
    companion object {
        private const val TAG = "MeetingController"
        private const val MIC_LOCK_OWNER = "meeting_recorder"
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val transcriber = ContinuousSpeechTranscriber(
        context = appContext,
        glassesManager = glassesManager,
        tag = TAG,
    )

    private val _session = MutableStateFlow(MeetingSessionState())
    val session: StateFlow<MeetingSessionState> = _session.asStateFlow()

    private var timerJob: Job? = null
    private var summarizeJob: Job? = null
    private var preferGlassesMicForActiveSession: Boolean = true

    init {
        MeetingRepository.init(appContext)
    }

    fun startRecording(
        title: String = "",
        preferGlassesMic: Boolean = true,
    ) {
        if (_session.value.isRecording) return

        // Reserve microphone from wake-word listener and cancel any active AI prompt
        glassesManager.aiHelperController.suspendWakeWordForExternalMic(MIC_LOCK_OWNER)
        if (glassesManager.aiHelperController.session.value.phase == AiSessionPhase.LISTENING) {
            glassesManager.aiHelperController.cancelSession(restoreDashboard = false)
        }

        preferGlassesMicForActiveSession = preferGlassesMic
        val meeting = MeetingRepository.createMeeting(
            title = title.trim().ifBlank { defaultMeetingTitle() },
        )

        val expectedSource = if (preferGlassesMic && glassesManager.status.isGlassesReady) {
            "Glasses Mic"
        } else {
            "Phone Mic"
        }

        _session.value = _session.value.copy(
            isRecording = true,
            isPaused = false,
            activeMeetingId = meeting.id,
            audioSource = expectedSource,
            livePartialText = "",
            audioLevel = 0f,
            elapsedSeconds = 0L,
            statusMessage = "Recording meeting on $expectedSource...",
            errorMessage = null,
        )

        startElapsedTimer()
        startTranscriberForActiveMeeting()
    }

    fun pauseRecording() {
        val current = _session.value
        if (!current.isRecording || current.isPaused) return
        timerJob?.cancel()
        timerJob = null
        transcriber.stop(flushPendingPartial = true)
        _session.value = _session.value.copy(
            isPaused = true,
            livePartialText = "",
            audioLevel = 0f,
            statusMessage = "Meeting recording paused",
        )
    }

    fun resumeRecording() {
        val current = _session.value
        if (!current.isRecording || !current.isPaused || current.activeMeetingId == null) return
        _session.value = current.copy(
            isPaused = false,
            statusMessage = "Resuming recording...",
            errorMessage = null,
        )
        startElapsedTimer()
        startTranscriberForActiveMeeting()
    }

    fun stopRecording(autoSummarize: Boolean = false): String? {
        val current = _session.value
        val meetingId = current.activeMeetingId ?: return null

        timerJob?.cancel()
        timerJob = null
        transcriber.stop(flushPendingPartial = true)

        val finished = MeetingRepository.finishMeeting(
            meetingId = meetingId,
            durationSeconds = current.elapsedSeconds,
        )

        _session.value = _session.value.copy(
            isRecording = false,
            isPaused = false,
            activeMeetingId = null,
            livePartialText = "",
            audioLevel = 0f,
            statusMessage = if ((finished?.segments?.size ?: 0) > 0) {
                "Meeting saved (${finished?.wordCount ?: 0} words)"
            } else {
                "Meeting ended (no speech captured)"
            },
        )

        glassesManager.aiHelperController.releaseExternalMic(MIC_LOCK_OWNER)

        if (autoSummarize && (finished?.segments?.isNotEmpty() == true)) {
            summarizeMeeting(meetingId)
        }
        return meetingId
    }

    /**
     * Sends the recorded meeting transcript to the configured Ollama host to generate
     * a structured summary, key points, and action items.
     */
    fun summarizeMeeting(meetingId: String) {
        val meeting = MeetingRepository.getMeeting(meetingId) ?: return
        if (meeting.plainTranscript.isBlank()) {
            _session.value = _session.value.copy(
                errorMessage = "This meeting has no transcript text to summarize yet.",
            )
            return
        }

        val config = AiHelperRepository.config.value
        if (config.selectedProvider != AiProvider.OLLAMA || !config.ollama.isConfigured) {
            _session.value = _session.value.copy(
                errorMessage = "Configure your Ollama Server IP and model in AI Helper > Providers to summarize meetings.",
            )
            return
        }

        val baseUrl = config.ollama.baseUrl ?: return
        val modelName = config.ollama.selectedModel

        summarizeJob?.cancel()
        _session.value = _session.value.copy(
            isSummarizing = true,
            summarizingMeetingId = meetingId,
            streamingSummary = "",
            statusMessage = "Summarizing \"${meeting.title}\" with $modelName...",
            errorMessage = null,
        )

        val prompt = MeetingSummaryParser.buildSummaryPrompt(
            title = meeting.title,
            transcript = meeting.fullTranscript,
        )
        val userTurn = AiChatMessage(
            role = AiMessageRole.USER,
            content = prompt,
            source = "Meeting",
        )

        summarizeJob = scope.launch {
            try {
                val result = OllamaClient.streamChat(
                    baseUrl = baseUrl,
                    model = modelName,
                    systemPrompt = MeetingSummaryParser.SYSTEM_PROMPT,
                    history = listOf(userTurn),
                    keepAlive = config.ollama.effectiveKeepAliveApiValue,
                    onToken = { accumulated ->
                        scope.launch {
                            _session.value = _session.value.copy(
                                streamingSummary = accumulated,
                            )
                        }
                    },
                )

                result.onSuccess { rawSummary ->
                    val parsed = MeetingSummaryParser.parse(rawSummary)
                    MeetingRepository.updateSummary(
                        meetingId = meetingId,
                        parsed = parsed,
                        modelName = modelName,
                    )
                    _session.value = _session.value.copy(
                        isSummarizing = false,
                        summarizingMeetingId = null,
                        streamingSummary = "",
                        statusMessage = "Meeting summary ready ($modelName)",
                        errorMessage = null,
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "Failed to summarize meeting."
                    Log.w(TAG, "Meeting summarization failed: $msg")
                    _session.value = _session.value.copy(
                        isSummarizing = false,
                        summarizingMeetingId = null,
                        streamingSummary = "",
                        errorMessage = msg,
                    )
                }
            } catch (_: CancellationException) {
                Log.d(TAG, "Meeting summarization cancelled")
            }
        }
    }

    /**
     * Saves a meeting's summary (and/or transcript) as a Note so it also appears on
     * the Dashboard Notes page and glasses HUD.
     */
    fun saveMeetingToNotes(meetingId: String): NoteItem? {
        val meeting = MeetingRepository.getMeeting(meetingId) ?: return null
        val body = buildString {
            if (meeting.summary.isNotBlank()) {
                appendLine(meeting.summary)
            }
            if (meeting.keyPoints.isNotEmpty()) {
                appendLine()
                appendLine("Key Points:")
                meeting.keyPoints.forEach { appendLine("- $it") }
            }
            if (meeting.actionItems.isNotEmpty()) {
                appendLine()
                appendLine("Action Items:")
                meeting.actionItems.forEach { appendLine("- $it") }
            }
            if (!meeting.hasSummary && meeting.plainTranscript.isNotBlank()) {
                append(meeting.plainTranscript)
            }
        }.trim()

        val saved = NotesRepository.addNote(
            title = meeting.title,
            body = body,
        )
        glassesManager.notifyDashboardDataChanged()
        _session.value = _session.value.copy(
            statusMessage = "Saved \"${meeting.title}\" to Notes",
            errorMessage = null,
        )
        return saved
    }

    /**
     * Pushes a meeting's summary (or transcript excerpt) to the glasses AI Helper HUD page.
     */
    fun pushSummaryToGlasses(meetingId: String) {
        val meeting = MeetingRepository.getMeeting(meetingId) ?: return
        val content = if (meeting.hasSummary) {
            buildString {
                appendLine(meeting.summary)
                if (meeting.actionItems.isNotEmpty()) {
                    appendLine("Actions:")
                    meeting.actionItems.forEach { appendLine("- $it") }
                }
            }.trim()
        } else {
            meeting.plainTranscript
        }
        if (content.isBlank()) return
        glassesManager.aiHelperController.pushReplyToGlasses(
            content = content,
            modelLabel = meeting.title.take(14),
        )
        _session.value = _session.value.copy(
            statusMessage = "Sent \"${meeting.title}\" to glasses HUD",
        )
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _session.value.isRecording && !_session.value.isPaused) {
                delay(1_000L)
                if (_session.value.isRecording && !_session.value.isPaused) {
                    _session.value = _session.value.copy(
                        elapsedSeconds = _session.value.elapsedSeconds + 1L,
                    )
                }
            }
        }
    }

    private fun startTranscriberForActiveMeeting() {
        val meetingId = _session.value.activeMeetingId ?: return
        transcriber.start(
            preferGlassesMic = preferGlassesMicForActiveSession,
            preferOnDevice = false,
            callback = object : ContinuousSpeechTranscriber.Callback {
                override fun onStarted(audioSourceLabel: String) {
                    _session.value = _session.value.copy(
                        audioSource = audioSourceLabel,
                        statusMessage = "Recording meeting on $audioSourceLabel...",
                        errorMessage = null,
                    )
                }

                override fun onPartialTranscript(text: String, audioSourceLabel: String) {
                    _session.value = _session.value.copy(
                        audioSource = audioSourceLabel,
                        livePartialText = text,
                    )
                }

                override fun onFinalSegment(text: String, audioSourceLabel: String) {
                    val trimmed = text.trim()
                    if (trimmed.isEmpty()) return
                    val elapsed = _session.value.elapsedSeconds
                    MeetingRepository.appendSegment(
                        meetingId = meetingId,
                        segment = MeetingTranscriptSegment(
                            text = trimmed,
                            offsetSeconds = elapsed,
                            source = audioSourceLabel,
                        ),
                        durationSeconds = elapsed,
                    )
                    _session.value = _session.value.copy(
                        livePartialText = "",
                    )
                }

                override fun onAudioLevel(level: Float) {
                    if (_session.value.isRecording && !_session.value.isPaused) {
                        _session.value = _session.value.copy(audioLevel = level)
                    }
                }

                override fun onError(message: String, fatal: Boolean) {
                    if (fatal) {
                        stopRecording(autoSummarize = false)
                        _session.value = _session.value.copy(errorMessage = message)
                    } else {
                        _session.value = _session.value.copy(statusMessage = message)
                    }
                }
            },
        )
    }
}
