package com.hardlinecoding.dailydriver.data

import android.content.Context
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TranslatorController(
    private val context: Context,
    private val glassesManager: GlassesManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val voiceInput = ContinuousSpeechTranscriber(context.applicationContext, glassesManager, "Translator")
    private var llmJob: Job? = null
    
    private var lastTranslationTime = 0L

    fun startTranslation(preferGlassesMic: Boolean = true) {
        llmJob?.cancel()
        
        glassesManager.translatorState = "LISTENING"
        glassesManager.translatorDetectedLanguage = ""
        glassesManager.translatorResult = ""
        glassesManager.translatorPayload = "LIVE TRANSLATOR\nListening...\n\nSpeak now."
        
        navigateToTranslatorPage()

        voiceInput.start(
            preferGlassesMic = preferGlassesMic,
            preferOnDevice = false,
            callback = object : ContinuousSpeechTranscriber.Callback {
                override fun onStarted(audioSourceLabel: String) {
                    glassesManager.translatorPayload = "LIVE TRANSLATOR\nListening ($audioSourceLabel)...\n\nSpeak now."
                    refreshDisplay()
                }

                override fun onPartialTranscript(text: String, audioSourceLabel: String) {
                    // Only update the screen with partial text if we aren't actively streaming a translation, 
                    // or if it's been a while since the last translation
                    if (glassesManager.translatorState != "THINKING" || System.currentTimeMillis() - lastTranslationTime > 3000) {
                        glassesManager.translatorPayload = "LIVE TRANSLATOR\nListening...\n\n$text"
                        refreshDisplay()
                    }
                }

                override fun onFinalSegment(text: String, audioSourceLabel: String) {
                    if (glassesManager.translatorState != "IDLE") {
                        sendToLlm(text)
                    }
                }

                override fun onError(message: String, fatal: Boolean) {
                    if (fatal) {
                        glassesManager.translatorState = "ERROR"
                        glassesManager.translatorPayload = "LIVE TRANSLATOR\nError\n\n$message"
                        refreshDisplay()
                    }
                }
                
                override fun onStopped() {
                    if (glassesManager.translatorState == "LISTENING") {
                        glassesManager.translatorState = "IDLE"
                        glassesManager.translatorPayload = "LIVE TRANSLATOR\nPaused\n\nPress Start."
                        refreshDisplay()
                    }
                }
            }
        )
    }

    fun stopListening() {
        voiceInput.stop()
        glassesManager.translatorState = "IDLE"
        glassesManager.translatorPayload = "LIVE TRANSLATOR\nReady\n\nPress Start or Long-press."
        refreshDisplay()
    }

    fun cancel() {
        voiceInput.stop()
        llmJob?.cancel()
        glassesManager.translatorState = "IDLE"
        glassesManager.translatorPayload = "LIVE TRANSLATOR\nReady\n\nPress Start or Long-press."
        refreshDisplay()
    }

    private fun sendToLlm(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            glassesManager.translatorState = "ERROR"
            glassesManager.translatorPayload = "LIVE TRANSLATOR\nError\n\nNo speech detected."
            refreshDisplay()
            return
        }

        glassesManager.translatorState = "THINKING"
        glassesManager.translatorPayload = "LIVE TRANSLATOR\nTranslating...\n\n$trimmed"
        refreshDisplay()

        val config = AiHelperRepository.config.value
        val baseUrl = config.ollama.baseUrl
        val modelName = config.ollama.selectedModel

        if (baseUrl.isNullOrBlank() || modelName.isBlank()) {
            glassesManager.translatorState = "ERROR"
            glassesManager.translatorPayload = "LIVE TRANSLATOR\nError\n\nOllama IP or model not set."
            refreshDisplay()
            return
        }

        val systemPrompt = "You are a professional translator. Detect the language of the following text, and translate it to English. ONLY output the detected language name on the first line like 'Detected: Spanish', and the English translation on the second line like 'Translation: Hello world'. Do not add any extra conversational text."

        llmJob = scope.launch {
            val history = listOf(
                AiChatMessage(role = AiMessageRole.USER, content = trimmed, source = "Translator")
            )

            val result = OllamaClient.streamChat(
                baseUrl = baseUrl,
                model = modelName,
                systemPrompt = systemPrompt,
                history = history,
                keepAlive = config.ollama.effectiveKeepAliveApiValue,
                onToken = { accumulated ->
                    // Optional: we can stream the response directly
                    val (detected, translation) = parseTranslationResponse(accumulated)
                    val header = if (detected.isNotBlank()) "LANG: $detected" else "Translating..."
                    glassesManager.translatorPayload = "$header\n\n$translation"
                    refreshDisplay()
                }
            )

            result.onSuccess { finalReply ->
                val (detected, translation) = parseTranslationResponse(finalReply)
                glassesManager.translatorState = "LISTENING"
                glassesManager.translatorDetectedLanguage = detected
                glassesManager.translatorResult = translation

                lastTranslationTime = System.currentTimeMillis()
                
                val header = if (detected.isNotBlank()) "LANG: $detected" else "TRANSLATED"
                glassesManager.translatorPayload = "$header\n\n$translation"
                refreshDisplay()
            }.onFailure { _ ->
                glassesManager.translatorState = "LISTENING"
                glassesManager.translatorPayload = "LIVE TRANSLATOR\nError\n\nFailed to translate."
                refreshDisplay()
            }
        }
    }

    private fun parseTranslationResponse(response: String): Pair<String, String> {
        val lines = response.lines()
        var detected = ""
        var translation = ""

        var isTranslationPart = false

        for (line in lines) {
            val lower = line.lowercase()
            if (lower.startsWith("detected:") || lower.startsWith("language:")) {
                detected = line.substringAfter(":").trim()
            } else if (lower.startsWith("translation:")) {
                translation = line.substringAfter(":").trim()
                isTranslationPart = true
            } else if (isTranslationPart) {
                if (translation.isNotEmpty()) translation += " "
                translation += line.trim()
            } else if (detected.isEmpty() && translation.isEmpty()) {
                // if they didn't follow format exactly, just dump everything into translation
                translation += line + " "
            }
        }

        if (translation.isEmpty()) {
            translation = response.replace("Detected: $detected", "", ignoreCase = true).trim()
        }

        if (detected.length > 15) detected = detected.take(15)

        return Pair(detected, translation)
    }

    private fun navigateToTranslatorPage() {
        glassesManager.miniAppEngine.selectDashboardCard(DashboardApp.CARD_TRANSLATOR, pushToGlasses = false)
    }

    private fun refreshDisplay() {
        if (glassesManager.miniAppEngine.dashboardCardIndex == DashboardApp.CARD_TRANSLATOR) {
            glassesManager.miniAppEngine.refreshDisplay(resetAutoHide = false)
        }
    }
}
