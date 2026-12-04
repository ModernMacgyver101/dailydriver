package com.hardlinecoding.dailydriver.data

import java.util.UUID

/**
 * Supported LLM backends shown in the AI Helper page.
 * Ollama is fully implemented; Gemini, Local On-Device LLM, and ChatGPT are structured
 * placeholders ready for future integration.
 */
enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val subtitle: String,
    val isImplemented: Boolean,
) {
    OLLAMA(
        id = "ollama",
        displayName = "Ollama Server",
        shortName = "Ollama",
        subtitle = "Link to a self-hosted Ollama server using an IP address",
        isImplemented = true,
    ),
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini",
        shortName = "Gemini",
        subtitle = "Link your Google account to Gemini",
        isImplemented = false,
    ),
    LOCAL_LLM(
        id = "local_llm",
        displayName = "On-Device LLM",
        shortName = "Local LLM",
        subtitle = "Run an LLM locally on your phone",
        isImplemented = false,
    ),
    CHATGPT(
        id = "chatgpt",
        displayName = "ChatGPT",
        shortName = "ChatGPT",
        subtitle = "Link your OpenAI account to ChatGPT",
        isImplemented = false,
    );

    companion object {
        fun fromId(id: String?): AiProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: OLLAMA
    }
}

enum class OllamaKeepAliveOption(
    val id: String,
    val label: String,
    val apiValue: String,
    val pingIntervalMs: Long,
) {
    MINUTES_15("15m", "15 min", "15m", 5 * 60_000L),
    MINUTES_30("30m", "30 min", "30m", 10 * 60_000L),
    MINUTES_60("60m", "1 hour", "60m", 20 * 60_000L),
    ALWAYS("always", "Always (Never Sleep)", "-1", 15 * 60_000L);

    companion object {
        fun fromId(id: String?): OllamaKeepAliveOption =
            entries.firstOrNull {
                it.id.equals(id, ignoreCase = true) || it.apiValue.equals(id, ignoreCase = true)
            } ?: ALWAYS
    }
}

data class OllamaConfig(
    val host: String = "",
    val port: Int = DEFAULT_PORT,
    val selectedModel: String = "",
    val availableModels: List<String> = emptyList(),
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val keepAliveEnabled: Boolean = false,
    val keepAliveOption: OllamaKeepAliveOption = OllamaKeepAliveOption.ALWAYS,
    val wakeWordEnabled: Boolean = false,
    val wakeWord: String = DEFAULT_WAKE_WORD,
) {
    val baseUrl: String?
        get() = OllamaClient.normalizeBaseUrl(host, port)

    val isConfigured: Boolean
        get() = !baseUrl.isNullOrBlank() && selectedModel.isNotBlank()

    val effectiveKeepAliveApiValue: String?
        get() = if (keepAliveEnabled) keepAliveOption.apiValue else null

    val effectiveWakeWord: String
        get() = wakeWord.trim().ifBlank { DEFAULT_WAKE_WORD }

    companion object {
        const val DEFAULT_PORT = 11434
        const val DEFAULT_WAKE_WORD = "hey driver"
        const val DEFAULT_SYSTEM_PROMPT =
            "You are Daily Driver AI on smart glasses. Give concise, direct answers (2-4 short sentences) that are easy to read on a heads-up display. Avoid markdown formatting."
    }
}

data class AiHelperConfig(
    val selectedProvider: AiProvider = AiProvider.OLLAMA,
    val ollama: OllamaConfig = OllamaConfig(),
    val geminiAccountPlaceholder: String = "",
    val localModelPlaceholder: String = "Gemma 3 1B (On-Device)",
    val chatGptAccountPlaceholder: String = "",
) {
    val activeProviderSummary: String
        get() = when (selectedProvider) {
            AiProvider.OLLAMA -> {
                val model = ollama.selectedModel.ifBlank { "No model selected" }
                val host = ollama.baseUrl?.removePrefix("http://")?.removePrefix("https://")
                    ?: "Not configured"
                "Ollama · $model ($host)"
            }
            AiProvider.GEMINI -> "Google Gemini · Coming soon"
            AiProvider.LOCAL_LLM -> "On-Device LLM · Coming soon"
            AiProvider.CHATGPT -> "ChatGPT · Coming soon"
        }
}

enum class AiMessageRole(val wireRole: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(value: String?): AiMessageRole =
            if (value.equals("assistant", ignoreCase = true)) ASSISTANT else USER
    }
}

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: AiMessageRole,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val source: String = "Phone",
    val isError: Boolean = false,
)

data class AiConversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Conversation",
    val provider: AiProvider = AiProvider.OLLAMA,
    val modelName: String = "",
    val messages: List<AiChatMessage> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs,
) {
    val lastMessagePreview: String
        get() = messages.lastOrNull()?.content
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.let { if (it.length <= 72) it else it.take(71).trimEnd() + "…" }
            ?: "No messages yet"
}

enum class AiSessionPhase(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    RESPONDING("Responding"),
    SHOWING_RESPONSE("Showing on Glasses"),
    ERROR("Error"),
}

data class AiSessionState(
    val phase: AiSessionPhase = AiSessionPhase.IDLE,
    val activeAudioSource: String = "Glasses Mic",
    val liveTranscript: String = "",
    val streamingResponse: String = "",
    val audioLevel: Float = 0f,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val hudPages: List<String> = emptyList(),
    val hudPageIndex: Int = 0,
    val isTestingConnection: Boolean = false,
    val connectionTestMessage: String? = null,
    val connectionTestSucceeded: Boolean? = null,
    val isWarmingUpModel: Boolean = false,
    val keepAliveStatusMessage: String? = null,
    val keepAliveSucceeded: Boolean? = null,
    val lastKeepAlivePingMs: Long? = null,
    val isWakeWordListening: Boolean = false,
    val wakeWordAudioSource: String? = null,
    val wakeWordStatusMessage: String? = null,
) {
    val isBusy: Boolean
        get() = phase == AiSessionPhase.LISTENING ||
            phase == AiSessionPhase.THINKING ||
            phase == AiSessionPhase.RESPONDING
}
