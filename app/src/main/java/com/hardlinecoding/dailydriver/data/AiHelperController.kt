package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.util.Log
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp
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
import java.util.Locale

/**
 * Orchestrates the AI Helper workflow across both the phone UI and the dedicated
 * AI Helper dashboard page on Even Realities glasses:
 * 1. Triple-tap on the glasses temple/Even R1 ring OR speaking the user's custom Ollama wake word
 *    forces the glasses display onto [DashboardApp.CARD_AI_HELPER] and opens the built-in mic.
 * 2. Live speech is converted to text and mirrored onto the AI Helper dashboard page.
 * 3. The prompt is appended to the active conversation and streamed to the configured LLM host
 *    (Ollama fully implemented with Keep-Alive support; Gemini, Local LLM, and ChatGPT placeholders).
 * 4. The response is saved to conversation history and displayed (paginated) on the AI Helper
 *    dashboard page.
 */
class AiHelperController(
    context: Context,
    private val glassesManager: GlassesManager,
) {
    companion object {
        private const val TAG = "AiHelperController"
        private const val HUD_STREAM_UPDATE_INTERVAL_MS = 850L
        private const val HUD_PARTIAL_TRANSCRIPT_INTERVAL_MS = 450L
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val voiceInput = GlassesVoiceInputController(appContext, glassesManager)
    private val wakeWordController = WakeWordController(appContext, glassesManager)
    private val externalMicOwners = linkedSetOf<String>()

    private val _session = MutableStateFlow(AiSessionState())
    val session: StateFlow<AiSessionState> = _session.asStateFlow()

    private var llmJob: Job? = null
    private var testJob: Job? = null
    private var keepAliveJob: Job? = null
    private var lastHudPartialPushMs: Long = 0L
    private var lastHudStreamPushMs: Long = 0L
    private var lastKeepAliveKey: String? = null

    init {
        AiHelperRepository.init(appContext)
        scope.launch {
            AiHelperRepository.config.collect { config ->
                syncKeepAliveLoop(config)
                syncWakeWordListener(config)
            }
        }
    }

    val isHudActive: Boolean
        get() = _session.value.phase != AiSessionPhase.IDLE

    /**
     * Temporarily pauses background wake-word listening while another feature
     * (such as Note dictation or Meeting recording) owns the microphone.
     */
    fun suspendWakeWordForExternalMic(ownerId: String) {
        externalMicOwners.add(ownerId)
        if (wakeWordController.isRunning) {
            wakeWordController.stop()
            _session.value = _session.value.copy(
                isWakeWordListening = false,
                wakeWordAudioSource = null,
                wakeWordStatusMessage = "Wake word paused while mic is in use",
            )
        }
    }

    /**
     * Releases an external microphone reservation and resumes wake-word listening if enabled.
     */
    fun releaseExternalMic(ownerId: String) {
        externalMicOwners.remove(ownerId)
        syncWakeWordListener(AiHelperRepository.config.value)
    }

    /**
     * Refreshes the wake-word listener (e.g., immediately after RECORD_AUDIO permission is granted).
     */
    fun refreshWakeWordListener() {
        syncWakeWordListener(AiHelperRepository.config.value)
    }

    /**
     * Immediately sends a keep-alive warm-up ping (`POST /api/generate` with empty prompt and
     * `keep_alive`) to preload the configured Ollama model into memory and prevent 3-5 min cold starts.
     */
    fun warmUpOllamaModelNow() {
        val config = AiHelperRepository.config.value
        val baseUrl = config.ollama.baseUrl
        val modelName = config.ollama.selectedModel.trim()
        if (baseUrl.isNullOrBlank() || modelName.isBlank()) {
            _session.value = _session.value.copy(
                isWarmingUpModel = false,
                keepAliveSucceeded = false,
                keepAliveStatusMessage = "Enter an Ollama IP and select a model first.",
            )
            return
        }
        val keepAliveValue = config.ollama.keepAliveOption.apiValue
        scope.launch {
            performKeepAlivePing(
                baseUrl = baseUrl,
                modelName = modelName,
                keepAliveOption = config.ollama.keepAliveOption,
                keepAliveValue = keepAliveValue,
                userInitiated = true,
            )
        }
    }

    /**
     * Entry point called when the user speaks their configured custom Ollama wake word.
     * Mirrors triple-tap behavior: forces navigation to [DashboardApp.CARD_AI_HELPER] and listens.
     */
    fun activateFromWakeWord(match: WakeWordMatch, audioSource: String) {
        val current = _session.value
        if (current.isBusy || externalMicOwners.isNotEmpty()) return

        val wasOnAiHelperWithResponse =
            glassesManager.miniAppEngine.dashboardCardIndex == DashboardApp.CARD_AI_HELPER &&
                current.phase == AiSessionPhase.SHOWING_RESPONSE

        navigateToAiHelperDashboardPage()

        if (match.trailingPrompt.length >= 3) {
            if (!wasOnAiHelperWithResponse) {
                val active = AiHelperRepository.getActiveConversation()
                if (active == null || active.messages.isNotEmpty()) {
                    AiHelperRepository.createConversation()
                }
            }
            sendTextPrompt(
                prompt = match.trailingPrompt,
                source = "Wake Word ($audioSource)",
                pushToGlasses = true,
            )
        } else {
            startVoicePrompt(
                preferGlassesMic = true,
                forceNewConversation = !wasOnAiHelperWithResponse,
            )
        }
    }

    /**
     * Entry point called when the user long-presses the glasses temple or Even R1 ring
     * while the display is already on.
     * Forces the glasses HUD to navigate to [DashboardApp.CARD_AI_HELPER] and actively listens.
     */
    fun activateFromLongPress(source: GestureSource, systemPromptOverride: String? = null): String {
        val current = _session.value
        if (current.phase == AiSessionPhase.LISTENING) {
            cancelSession(restoreDashboard = false)
            return "Cancelled AI Listening"
        }
        if (current.phase == AiSessionPhase.THINKING || current.phase == AiSessionPhase.RESPONDING) {
            cancelSession(restoreDashboard = false)
            return "Stopped AI Response"
        }

        val wasOnAiHelperWithResponse =
            glassesManager.miniAppEngine.dashboardCardIndex == DashboardApp.CARD_AI_HELPER &&
                current.phase == AiSessionPhase.SHOWING_RESPONSE

        // Always force the display to the dedicated AI Helper dashboard page (after Notifications)
        navigateToAiHelperDashboardPage()

        // Continue the same conversation if triple-tapping for a follow-up on the AI Helper page;
        // otherwise start a fresh conversation when launching from another dashboard page.
        val startNewConversation = !wasOnAiHelperWithResponse
        startVoicePrompt(
            preferGlassesMic = true,
            forceNewConversation = startNewConversation,
            systemPromptOverride = systemPromptOverride,
        )
        return if (startNewConversation) {
            "AI Helper Page · Listening (${source.label})"
        } else {
            "AI Follow-Up · Listening (${source.label})"
        }
    }

    /**
     * Intercepts hardware gestures while the AI Helper is actively listening/responding,
     * or while paging through a multi-page response on [DashboardApp.CARD_AI_HELPER].
     * Returns a non-null action summary if handled, or `null` to let [MiniAppEngine] handle normally
     * (e.g., swiping past the first/last AI page moves naturally to Notifications/Metrics).
     */
    fun handleHudGesture(gesture: String): String? {
        val current = _session.value
        return when (current.phase) {
            AiSessionPhase.LISTENING -> when (gesture) {
                "TAP" -> {
                    stopVoiceAndSend()
                    "Finishing AI Voice Input"
                }
                "LONG_PRESS" -> {
                    cancelSession(restoreDashboard = true)
                    "Cancelled AI Helper"
                }
                else -> "Listening for AI prompt"
            }

            AiSessionPhase.THINKING, AiSessionPhase.RESPONDING -> when (gesture) {
                "LONG_PRESS" -> {
                    cancelSession(restoreDashboard = true)
                    "Cancelled AI Request"
                }
                else -> "AI Helper is responding"
            }

            AiSessionPhase.SHOWING_RESPONSE -> when (gesture) {
                "SWIPE_FORWARD" -> {
                    if (current.hudPageIndex < current.hudPages.lastIndex) {
                        val nextIdx = current.hudPageIndex + 1
                        showHudPage(nextIdx)
                        "AI Page ${nextIdx + 1}/${current.hudPages.size}"
                    } else {
                        // Past the end of the response: let DashboardApp advance to Metrics
                        null
                    }
                }
                "SWIPE_BACK" -> {
                    if (current.hudPageIndex > 0) {
                        val prevIdx = current.hudPageIndex - 1
                        showHudPage(prevIdx)
                        "AI Page ${prevIdx + 1}/${current.hudPages.size}"
                    } else {
                        // At page 1: let DashboardApp swipe back to Notifications
                        null
                    }
                }
                else -> null
            }

            AiSessionPhase.ERROR, AiSessionPhase.IDLE -> null
        }
    }

    /**
     * Starts listening with the glasses built-in microphone (or phone mic fallback) and sends the
     * recognized speech directly to the active LLM host.
     */
    fun startVoicePrompt(
        preferGlassesMic: Boolean = true,
        forceNewConversation: Boolean = false,
        systemPromptOverride: String? = null,
    ) {
        llmJob?.cancel()
        llmJob = null

        // Pause wake-word listener cleanly so it doesn't compete for the microphone
        if (wakeWordController.isRunning) {
            wakeWordController.stop()
            _session.value = _session.value.copy(
                isWakeWordListening = false,
                wakeWordAudioSource = null,
            )
        }

        // Force the glasses HUD onto the dedicated AI Helper dashboard page immediately
        navigateToAiHelperDashboardPage()

        val config = AiHelperRepository.config.value
        val validationError = validateProviderReady(config)
        if (validationError != null) {
            showError(validationError, pushToGlasses = true)
            return
        }

        if (forceNewConversation) {
            val active = AiHelperRepository.getActiveConversation()
            if (active == null || active.messages.isNotEmpty()) {
                AiHelperRepository.createConversation()
            }
        }

        val expectedSource = if (preferGlassesMic && glassesManager.status.isGlassesReady) {
            "Glasses Mic"
        } else {
            "Phone Mic"
        }

        _session.value = _session.value.copy(
            phase = AiSessionPhase.LISTENING,
            activeAudioSource = expectedSource,
            liveTranscript = "",
            streamingResponse = "",
            audioLevel = 0f,
            statusMessage = "Listening on $expectedSource...",
            errorMessage = null,
            hudPages = emptyList(),
            hudPageIndex = 0,
        )

        lastHudPartialPushMs = 0L
        pushAiHelperPage(force = true, resetAutoHide = false)

        voiceInput.start(
            preferGlassesMic = preferGlassesMic,
            callback = object : GlassesVoiceInputController.Callback {
                override fun onListeningStarted(audioSourceLabel: String) {
                    _session.value = _session.value.copy(
                        phase = AiSessionPhase.LISTENING,
                        activeAudioSource = audioSourceLabel,
                        statusMessage = "Listening on $audioSourceLabel...",
                        errorMessage = null,
                    )
                    pushAiHelperPage(force = true, resetAutoHide = false)
                }

                override fun onPartialTranscript(text: String) {
                    _session.value = _session.value.copy(
                        liveTranscript = text,
                    )
                    val now = System.currentTimeMillis()
                    if (now - lastHudPartialPushMs >= HUD_PARTIAL_TRANSCRIPT_INTERVAL_MS) {
                        lastHudPartialPushMs = now
                        pushAiHelperPage(force = false, resetAutoHide = false)
                    }
                }

                override fun onFinalTranscript(text: String, audioSourceLabel: String) {
                    _session.value = _session.value.copy(
                        liveTranscript = text,
                        audioLevel = 0f,
                    )
                    sendTextPrompt(
                        prompt = text,
                        source = audioSourceLabel,
                        pushToGlasses = true,
                        systemPromptOverride = systemPromptOverride,
                    )
                }

                override fun onAudioLevel(level: Float) {
                    if (_session.value.phase == AiSessionPhase.LISTENING) {
                        _session.value = _session.value.copy(audioLevel = level)
                    }
                }

                override fun onError(message: String) {
                    showError(message, pushToGlasses = true)
                }
            },
        )
    }

    fun stopVoiceAndSend() {
        if (_session.value.phase == AiSessionPhase.LISTENING) {
            voiceInput.stopAndFinalize()
        }
    }

    fun cancelSession(restoreDashboard: Boolean = true) {
        voiceInput.cancel()
        llmJob?.cancel()
        llmJob = null
        _session.value = _session.value.copy(
            phase = AiSessionPhase.IDLE,
            liveTranscript = "",
            streamingResponse = "",
            audioLevel = 0f,
            statusMessage = null,
            errorMessage = null,
            hudPages = emptyList(),
            hudPageIndex = 0,
        )
        if (restoreDashboard) {
            glassesManager.miniAppEngine.selectDashboardCard(
                DashboardApp.CARD_MAIN,
                pushToGlasses = glassesManager.status.isGlassesReady,
            )
        } else {
            pushAiHelperPage(force = true, resetAutoHide = true)
        }
        syncWakeWordListener(AiHelperRepository.config.value)
    }

    fun dismissHudResponse(restoreDashboard: Boolean = true) {
        _session.value = _session.value.copy(
            phase = AiSessionPhase.IDLE,
            statusMessage = null,
            errorMessage = null,
            hudPages = emptyList(),
            hudPageIndex = 0,
        )
        if (restoreDashboard) {
            glassesManager.miniAppEngine.selectDashboardCard(
                DashboardApp.CARD_MAIN,
                pushToGlasses = glassesManager.status.isGlassesReady,
            )
        }
        syncWakeWordListener(AiHelperRepository.config.value)
    }

    /**
     * Sends a text prompt (either typed in AI Helper or transcribed from the glasses mic) to
     * the currently selected LLM provider, records the turn in conversation history, and
     * pushes the response to the glasses HUD.
     */
    fun sendTextPrompt(
        prompt: String,
        source: String = "Phone",
        pushToGlasses: Boolean = true,
        systemPromptOverride: String? = null,
    ) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return

        voiceInput.cancel()
        llmJob?.cancel()

        val config = AiHelperRepository.config.value
        val validationError = validateProviderReady(config)
        if (validationError != null) {
            showError(validationError, pushToGlasses = pushToGlasses)
            return
        }

        val conversation = AiHelperRepository.ensureActiveConversation()
        val userMessage = AiChatMessage(
            role = AiMessageRole.USER,
            content = trimmed,
            source = source,
        )
        val updatedConv = AiHelperRepository.appendMessage(conversation.id, userMessage) ?: conversation
        val modelName = config.ollama.selectedModel

        val placeholderAssistantMsg = AiChatMessage(
            role = AiMessageRole.ASSISTANT,
            content = "",
            source = "Ollama ($modelName)",
        )
        AiHelperRepository.appendMessage(updatedConv.id, placeholderAssistantMsg)

        _session.value = _session.value.copy(
            phase = AiSessionPhase.THINKING,
            liveTranscript = trimmed,
            streamingResponse = "",
            audioLevel = 0f,
            statusMessage = "Waiting for $modelName...",
            errorMessage = null,
            hudPages = emptyList(),
            hudPageIndex = 0,
        )

        if (pushToGlasses) {
            pushAiHelperPage(force = true, resetAutoHide = false)
        }

        val baseUrl = config.ollama.baseUrl!!
        val historyForApi = updatedConv.messages
        val sysPrompt = systemPromptOverride ?: config.ollama.systemPrompt

        lastHudStreamPushMs = 0L
        llmJob = scope.launch {
            try {
                val result = OllamaClient.streamChat(
                    baseUrl = baseUrl,
                    model = modelName,
                    systemPrompt = sysPrompt,
                    history = historyForApi,
                    keepAlive = config.ollama.effectiveKeepAliveApiValue,
                    onToken = { accumulated ->
                        scope.launch {
                            AiHelperRepository.updateMessage(
                                conversationId = updatedConv.id,
                                messageId = placeholderAssistantMsg.id,
                                content = accumulated,
                                persist = false,
                            )
                            _session.value = _session.value.copy(
                                phase = AiSessionPhase.RESPONDING,
                                streamingResponse = accumulated,
                                statusMessage = "Receiving from $modelName...",
                            )
                            if (pushToGlasses) {
                                val now = System.currentTimeMillis()
                                if (now - lastHudStreamPushMs >= HUD_STREAM_UPDATE_INTERVAL_MS) {
                                    lastHudStreamPushMs = now
                                    pushAiHelperPage(force = false, resetAutoHide = false)
                                }
                            }
                        }
                    },
                )

                result.onSuccess { finalReply ->
                    AiHelperRepository.updateMessage(
                        conversationId = updatedConv.id,
                        messageId = placeholderAssistantMsg.id,
                        content = finalReply,
                        isError = false,
                        persist = true,
                    )
                    val hudPages = AiHudFormatter.paginateResponse(
                        responseText = finalReply,
                        modelLabel = modelName,
                    )
                    _session.value = _session.value.copy(
                        phase = if (hudPages.isNotEmpty()) {
                            AiSessionPhase.SHOWING_RESPONSE
                        } else {
                            AiSessionPhase.IDLE
                        },
                        streamingResponse = finalReply,
                        statusMessage = if (hudPages.size > 1) {
                            "On AI Helper page (Page 1/${hudPages.size} · Swipe for more)"
                        } else {
                            "Displayed on AI Helper page"
                        },
                        errorMessage = null,
                        hudPages = hudPages,
                        hudPageIndex = 0,
                    )
                    if (pushToGlasses && hudPages.isNotEmpty()) {
                        pushAiHelperPage(force = true, resetAutoHide = true)
                    }
                    syncWakeWordListener(AiHelperRepository.config.value)
                }.onFailure { error ->
                    val errText = error.message ?: "Failed to get response from Ollama."
                    Log.w(TAG, "Ollama chat failed: $errText")
                    AiHelperRepository.updateMessage(
                        conversationId = updatedConv.id,
                        messageId = placeholderAssistantMsg.id,
                        content = errText,
                        isError = true,
                        persist = true,
                    )
                    showError(errText, pushToGlasses = pushToGlasses)
                }
            } catch (_: CancellationException) {
                Log.d(TAG, "AI request cancelled")
                syncWakeWordListener(AiHelperRepository.config.value)
            }
        }
    }

    /**
     * Tests connectivity to the configured Ollama IP address and fetches installed models.
     */
    fun testOllamaConnection(hostOverride: String? = null, portOverride: Int? = null) {
        testJob?.cancel()
        val current = AiHelperRepository.config.value.ollama
        val host = hostOverride ?: current.host
        val port = portOverride ?: current.port
        val baseUrl = OllamaClient.normalizeBaseUrl(host, port)

        if (baseUrl == null) {
            _session.value = _session.value.copy(
                isTestingConnection = false,
                connectionTestSucceeded = false,
                connectionTestMessage = "Enter a valid Ollama server IP address (e.g., 192.168.1.50).",
            )
            return
        }

        // Persist the host/port being tested immediately
        AiHelperRepository.updateOllamaConfig {
            it.copy(host = host.trim(), port = port)
        }

        _session.value = _session.value.copy(
            isTestingConnection = true,
            connectionTestSucceeded = null,
            connectionTestMessage = "Connecting to $baseUrl...",
        )

        testJob = scope.launch {
            val result = OllamaClient.fetchModels(baseUrl)
            if (result.ok) {
                AiHelperRepository.updateOllamaConfig { existing ->
                    val nextModel = when {
                        existing.selectedModel in result.models -> existing.selectedModel
                        result.models.isNotEmpty() -> result.models.first()
                        else -> existing.selectedModel
                    }
                    existing.copy(
                        availableModels = result.models,
                        selectedModel = nextModel,
                    )
                }
                val summary = if (result.models.isEmpty()) {
                    "Connected to $baseUrl (${result.latencyMs}ms), but no models are pulled yet. Run `ollama pull llama3.2` on your server."
                } else {
                    "Connected to $baseUrl (${result.latencyMs}ms) · Found ${result.models.size} ${if (result.models.size == 1) "model" else "models"}"
                }
                _session.value = _session.value.copy(
                    isTestingConnection = false,
                    connectionTestSucceeded = true,
                    connectionTestMessage = summary,
                )
            } else {
                _session.value = _session.value.copy(
                    isTestingConnection = false,
                    connectionTestSucceeded = false,
                    connectionTestMessage = result.errorMessage ?: "Unable to connect to $baseUrl",
                )
            }
        }
    }

    /**
     * Pushes any saved assistant reply from conversation history back to the AI Helper dashboard page.
     */
    fun pushReplyToGlasses(content: String, modelLabel: String = "") {
        val pages = AiHudFormatter.paginateResponse(content, modelLabel)
        if (pages.isEmpty()) return
        _session.value = _session.value.copy(
            phase = AiSessionPhase.SHOWING_RESPONSE,
            hudPages = pages,
            hudPageIndex = 0,
            statusMessage = if (pages.size > 1) "Sent to AI Helper page (Page 1/${pages.size})" else "Sent to AI Helper page",
        )
        pushAiHelperPage(force = true, resetAutoHide = true)
    }

    private fun navigateToAiHelperDashboardPage() {
        glassesManager.miniAppEngine.selectDashboardCard(
            index = DashboardApp.CARD_AI_HELPER,
            pushToGlasses = false,
        )
    }

    private fun pushAiHelperPage(force: Boolean = true, resetAutoHide: Boolean = true) {
        navigateToAiHelperDashboardPage()
        glassesManager.miniAppEngine.refreshDisplay(
            resetAutoHide = resetAutoHide,
            force = force,
        )
    }

    private fun showHudPage(index: Int) {
        val pages = _session.value.hudPages
        if (index !in pages.indices) return
        _session.value = _session.value.copy(
            hudPageIndex = index,
            statusMessage = "Showing Page ${index + 1}/${pages.size} on AI Helper page",
        )
        pushAiHelperPage(force = true, resetAutoHide = true)
    }

    private fun validateProviderReady(config: AiHelperConfig): String? {
        return when (config.selectedProvider) {
            AiProvider.OLLAMA -> when {
                config.ollama.baseUrl.isNullOrBlank() ->
                    "Ollama IP address not set. Open AI Helper > Providers to enter your Ollama server IP."
                config.ollama.selectedModel.isBlank() ->
                    "No Ollama model selected. Open AI Helper > Providers and load or enter a model name."
                else -> null
            }

            AiProvider.GEMINI ->
                "Google Gemini linking is a placeholder for now. Switch to Ollama Server in AI Helper > Providers."

            AiProvider.LOCAL_LLM ->
                "On-Device LLM is a placeholder for now. Switch to Ollama Server in AI Helper > Providers."

            AiProvider.CHATGPT ->
                "ChatGPT account linking is a placeholder for now. Switch to Ollama Server in AI Helper > Providers."
        }
    }

    private fun showError(message: String, pushToGlasses: Boolean) {
        _session.value = _session.value.copy(
            phase = AiSessionPhase.ERROR,
            audioLevel = 0f,
            statusMessage = null,
            errorMessage = message,
        )
        if (pushToGlasses) {
            pushAiHelperPage(force = true, resetAutoHide = true)
        }
        syncWakeWordListener(AiHelperRepository.config.value)
    }

    private fun syncKeepAliveLoop(config: AiHelperConfig) {
        val shouldRun = config.selectedProvider == AiProvider.OLLAMA &&
            config.ollama.keepAliveEnabled &&
            config.ollama.isConfigured

        if (!shouldRun) {
            keepAliveJob?.cancel()
            keepAliveJob = null
            lastKeepAliveKey = null
            if (_session.value.isWarmingUpModel || _session.value.keepAliveStatusMessage != null) {
                _session.value = _session.value.copy(
                    isWarmingUpModel = false,
                    keepAliveStatusMessage = null,
                    keepAliveSucceeded = null,
                )
            }
            return
        }

        val baseUrl = config.ollama.baseUrl ?: return
        val modelName = config.ollama.selectedModel.trim()
        val option = config.ollama.keepAliveOption
        val key = "$baseUrl|$modelName|${option.id}"
        if (keepAliveJob?.isActive == true && lastKeepAliveKey == key) return

        keepAliveJob?.cancel()
        lastKeepAliveKey = key
        keepAliveJob = scope.launch {
            while (isActive) {
                performKeepAlivePing(
                    baseUrl = baseUrl,
                    modelName = modelName,
                    keepAliveOption = option,
                    keepAliveValue = option.apiValue,
                    userInitiated = false,
                )
                delay(option.pingIntervalMs)
            }
        }
    }

    private suspend fun performKeepAlivePing(
        baseUrl: String,
        modelName: String,
        keepAliveOption: OllamaKeepAliveOption,
        keepAliveValue: String,
        userInitiated: Boolean,
    ) {
        _session.value = _session.value.copy(
            isWarmingUpModel = true,
            keepAliveStatusMessage = if (userInitiated) {
                "Warming up $modelName (cold load may take 3–5 min)..."
            } else {
                "Keeping $modelName awake (${keepAliveOption.label})..."
            },
        )
        val result = OllamaClient.warmUpModel(
            baseUrl = baseUrl,
            model = modelName,
            keepAlive = keepAliveValue,
        )
        if (result.ok) {
            val latencyLabel = if (result.latencyMs >= 1_000L) {
                String.format(Locale.US, "%.1fs", result.latencyMs / 1000.0)
            } else {
                "${result.latencyMs}ms"
            }
            _session.value = _session.value.copy(
                isWarmingUpModel = false,
                keepAliveSucceeded = true,
                lastKeepAlivePingMs = System.currentTimeMillis(),
                keepAliveStatusMessage = "$modelName warm & awake ($latencyLabel · ${keepAliveOption.label})",
            )
        } else {
            _session.value = _session.value.copy(
                isWarmingUpModel = false,
                keepAliveSucceeded = false,
                keepAliveStatusMessage = result.errorMessage ?: "Keep-alive ping failed",
            )
        }
    }

    private fun syncWakeWordListener(config: AiHelperConfig) {
        val shouldListen = config.selectedProvider == AiProvider.OLLAMA &&
            config.ollama.wakeWordEnabled &&
            !_session.value.isBusy &&
            externalMicOwners.isEmpty()

        if (!shouldListen) {
            if (wakeWordController.isRunning) {
                wakeWordController.stop()
            }
            if (_session.value.isWakeWordListening) {
                _session.value = _session.value.copy(
                    isWakeWordListening = false,
                    wakeWordAudioSource = null,
                    wakeWordStatusMessage = if (!config.ollama.wakeWordEnabled) null else _session.value.wakeWordStatusMessage,
                )
            } else if (!config.ollama.wakeWordEnabled && _session.value.wakeWordStatusMessage != null) {
                _session.value = _session.value.copy(wakeWordStatusMessage = null)
            }
            return
        }

        val wakePhrase = config.ollama.effectiveWakeWord
        wakeWordController.start(
            wakeWord = wakePhrase,
            onStateChanged = { isListening, source, statusMsg ->
                _session.value = _session.value.copy(
                    isWakeWordListening = isListening,
                    wakeWordAudioSource = source,
                    wakeWordStatusMessage = statusMsg,
                )
            },
            onWakeWordDetected = { match, source ->
                activateFromWakeWord(match, source)
            },
        )
    }
}
