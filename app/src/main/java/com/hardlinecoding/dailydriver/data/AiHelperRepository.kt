package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persistent store for AI Helper provider settings (Ollama host/port/model, placeholders)
 * and multi-turn conversation history organized by conversation.
 */
object AiHelperRepository {
    private const val PREFS_NAME = "dailydriver_ai_helper"
    private const val KEY_CONFIG_JSON = "config_json"
    private const val KEY_CONVERSATIONS_JSON = "conversations_json"
    private const val KEY_ACTIVE_CONVERSATION_ID = "active_conversation_id"
    private const val MAX_STORED_CONVERSATIONS = 40

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var initialized = false

    private val _config = MutableStateFlow(AiHelperConfig())
    val config: StateFlow<AiHelperConfig> = _config.asStateFlow()

    private val _conversations = MutableStateFlow<List<AiConversation>>(emptyList())
    val conversations: StateFlow<List<AiConversation>> = _conversations.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs
            initialized = true
            _config.value = deserializeConfig(sharedPrefs.getString(KEY_CONFIG_JSON, null))
            val loadedConversations = sortByMostRecent(
                deserializeConversations(sharedPrefs.getString(KEY_CONVERSATIONS_JSON, null)),
            )
            _conversations.value = loadedConversations
            val savedActive = sharedPrefs.getString(KEY_ACTIVE_CONVERSATION_ID, null)
            _activeConversationId.value = savedActive?.takeIf { id ->
                loadedConversations.any { it.id == id }
            } ?: loadedConversations.firstOrNull()?.id
        }
    }

    fun selectProvider(provider: AiProvider) {
        updateConfig { it.copy(selectedProvider = provider) }
    }

    fun updateOllamaConfig(transform: (OllamaConfig) -> OllamaConfig) {
        updateConfig { current -> current.copy(ollama = transform(current.ollama)) }
    }

    fun updateConfig(transform: (AiHelperConfig) -> AiHelperConfig) {
        synchronized(lock) {
            val next = transform(_config.value)
            _config.value = next
            persistConfigLocked(next)
        }
    }

    fun getActiveConversation(): AiConversation? {
        val activeId = _activeConversationId.value ?: return null
        return _conversations.value.firstOrNull { it.id == activeId }
    }

    fun createConversation(
        title: String = "New Conversation",
        provider: AiProvider = _config.value.selectedProvider,
        modelName: String = activeModelNameFor(provider, _config.value),
        nowMs: Long = System.currentTimeMillis(),
    ): AiConversation {
        val conversation = AiConversation(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { "New Conversation" },
            provider = provider,
            modelName = modelName,
            messages = emptyList(),
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        synchronized(lock) {
            val updated = sortByMostRecent(_conversations.value + conversation)
                .take(MAX_STORED_CONVERSATIONS)
            _conversations.value = updated
            _activeConversationId.value = conversation.id
            persistConversationsLocked(updated, conversation.id)
        }
        return conversation
    }

    fun ensureActiveConversation(nowMs: Long = System.currentTimeMillis()): AiConversation {
        return getActiveConversation() ?: createConversation(nowMs = nowMs)
    }

    fun selectConversation(conversationId: String) {
        synchronized(lock) {
            if (_conversations.value.none { it.id == conversationId }) return
            _activeConversationId.value = conversationId
            prefs?.edit { putString(KEY_ACTIVE_CONVERSATION_ID, conversationId) }
        }
    }

    fun appendMessage(
        conversationId: String,
        message: AiChatMessage,
        nowMs: Long = message.timestampMs,
    ): AiConversation? {
        synchronized(lock) {
            var updatedTarget: AiConversation? = null
            val nextList = _conversations.value.map { conv ->
                if (conv.id == conversationId) {
                    val isFirstUserPrompt = message.role == AiMessageRole.USER &&
                        conv.messages.none { it.role == AiMessageRole.USER }
                    val nextTitle = if (isFirstUserPrompt && conv.title == "New Conversation") {
                        deriveConversationTitle(message.content)
                    } else {
                        conv.title
                    }
                    conv.copy(
                        title = nextTitle,
                        messages = conv.messages + message,
                        updatedAtMs = nowMs,
                    ).also { updatedTarget = it }
                } else {
                    conv
                }
            }
            if (updatedTarget != null) {
                val sorted = sortByMostRecent(nextList)
                _conversations.value = sorted
                persistConversationsLocked(sorted, _activeConversationId.value)
            }
            return updatedTarget
        }
    }

    fun updateMessage(
        conversationId: String,
        messageId: String,
        content: String,
        isError: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        persist: Boolean = true,
    ) {
        synchronized(lock) {
            var changed = false
            val nextList = _conversations.value.map { conv ->
                if (conv.id == conversationId) {
                    val nextMessages = conv.messages.map { msg ->
                        if (msg.id == messageId) {
                            changed = true
                            msg.copy(content = content, isError = isError)
                        } else {
                            msg
                        }
                    }
                    if (changed) conv.copy(messages = nextMessages, updatedAtMs = nowMs) else conv
                } else {
                    conv
                }
            }
            if (changed) {
                val sorted = sortByMostRecent(nextList)
                _conversations.value = sorted
                if (persist) {
                    persistConversationsLocked(sorted, _activeConversationId.value)
                }
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        synchronized(lock) {
            val updated = _conversations.value.filterNot { it.id == conversationId }
            if (updated.size == _conversations.value.size) return
            _conversations.value = updated
            val nextActive = if (_activeConversationId.value == conversationId) {
                updated.firstOrNull()?.id
            } else {
                _activeConversationId.value
            }
            _activeConversationId.value = nextActive
            persistConversationsLocked(updated, nextActive)
        }
    }

    fun clearAllConversations() {
        synchronized(lock) {
            _conversations.value = emptyList()
            _activeConversationId.value = null
            persistConversationsLocked(emptyList(), null)
        }
    }

    internal fun deriveConversationTitle(prompt: String): String {
        val cleaned = prompt.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return "New Conversation"
        return if (cleaned.length <= 42) cleaned else cleaned.take(41).trimEnd() + "…"
    }

    private fun activeModelNameFor(provider: AiProvider, config: AiHelperConfig): String = when (provider) {
        AiProvider.OLLAMA -> config.ollama.selectedModel
        AiProvider.GEMINI -> "Gemini"
        AiProvider.LOCAL_LLM -> config.localModelPlaceholder
        AiProvider.CHATGPT -> "ChatGPT"
    }

    internal fun resetForTesting(
        config: AiHelperConfig = AiHelperConfig(),
        conversations: List<AiConversation> = emptyList(),
    ) {
        synchronized(lock) {
            prefs = null
            initialized = false
            _config.value = config
            val sorted = sortByMostRecent(conversations)
            _conversations.value = sorted
            _activeConversationId.value = sorted.firstOrNull()?.id
        }
    }

    private fun sortByMostRecent(items: List<AiConversation>): List<AiConversation> =
        items.sortedWith(
            compareByDescending<AiConversation> { it.updatedAtMs }
                .thenByDescending { it.createdAtMs },
        )

    private fun persistConfigLocked(config: AiHelperConfig) {
        prefs?.edit {
            putString(KEY_CONFIG_JSON, serializeConfig(config))
        }
    }

    private fun persistConversationsLocked(
        conversations: List<AiConversation>,
        activeId: String?,
    ) {
        prefs?.edit {
            putString(KEY_CONVERSATIONS_JSON, serializeConversations(conversations))
            if (activeId != null) {
                putString(KEY_ACTIVE_CONVERSATION_ID, activeId)
            } else {
                remove(KEY_ACTIVE_CONVERSATION_ID)
            }
        }
    }

    internal fun serializeConfig(config: AiHelperConfig): String {
        val modelsArray = JSONArray()
        config.ollama.availableModels.forEach { modelsArray.put(it) }
        val ollamaObj = JSONObject()
            .put("host", config.ollama.host)
            .put("port", config.ollama.port)
            .put("selectedModel", config.ollama.selectedModel)
            .put("availableModels", modelsArray)
            .put("systemPrompt", config.ollama.systemPrompt)
            .put("keepAliveEnabled", config.ollama.keepAliveEnabled)
            .put("keepAliveOption", config.ollama.keepAliveOption.id)
            .put("wakeWordEnabled", config.ollama.wakeWordEnabled)
            .put("wakeWord", config.ollama.wakeWord)

        return JSONObject()
            .put("selectedProvider", config.selectedProvider.id)
            .put("ollama", ollamaObj)
            .put("geminiAccountPlaceholder", config.geminiAccountPlaceholder)
            .put("localModelPlaceholder", config.localModelPlaceholder)
            .put("chatGptAccountPlaceholder", config.chatGptAccountPlaceholder)
            .toString()
    }

    internal fun deserializeConfig(raw: String?): AiHelperConfig {
        if (raw.isNullOrBlank()) return AiHelperConfig()
        return runCatching {
            val obj = JSONObject(raw)
            val ollamaObj = obj.optJSONObject("ollama")
            val models = mutableListOf<String>()
            val arr = ollamaObj?.optJSONArray("availableModels")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i).trim()
                    if (m.isNotEmpty()) models.add(m)
                }
            }
            AiHelperConfig(
                selectedProvider = AiProvider.fromId(obj.optString("selectedProvider")),
                ollama = OllamaConfig(
                    host = ollamaObj?.optString("host", "").orEmpty(),
                    port = ollamaObj?.optInt("port", OllamaConfig.DEFAULT_PORT)
                        ?: OllamaConfig.DEFAULT_PORT,
                    selectedModel = ollamaObj?.optString("selectedModel", "").orEmpty(),
                    availableModels = models,
                    systemPrompt = ollamaObj?.optString("systemPrompt")
                        ?.takeIf { it.isNotBlank() }
                        ?: OllamaConfig.DEFAULT_SYSTEM_PROMPT,
                    keepAliveEnabled = ollamaObj?.optBoolean("keepAliveEnabled", false) ?: false,
                    keepAliveOption = OllamaKeepAliveOption.fromId(
                        ollamaObj?.optString("keepAliveOption"),
                    ),
                    wakeWordEnabled = ollamaObj?.optBoolean("wakeWordEnabled", false) ?: false,
                    wakeWord = ollamaObj?.optString("wakeWord")
                        ?.takeIf { it.isNotBlank() }
                        ?: OllamaConfig.DEFAULT_WAKE_WORD,
                ),
                geminiAccountPlaceholder = obj.optString("geminiAccountPlaceholder", ""),
                localModelPlaceholder = obj.optString("localModelPlaceholder")
                    .ifBlank { "Gemma 3 1B (On-Device)" },
                chatGptAccountPlaceholder = obj.optString("chatGptAccountPlaceholder", ""),
            )
        }.getOrDefault(AiHelperConfig())
    }

    internal fun serializeConversations(conversations: List<AiConversation>): String {
        val array = JSONArray()
        conversations.forEach { conv ->
            val msgArray = JSONArray()
            conv.messages.forEach { msg ->
                msgArray.put(
                    JSONObject()
                        .put("id", msg.id)
                        .put("role", msg.role.wireRole)
                        .put("content", msg.content)
                        .put("timestampMs", msg.timestampMs)
                        .put("source", msg.source)
                        .put("isError", msg.isError),
                )
            }
            array.put(
                JSONObject()
                    .put("id", conv.id)
                    .put("title", conv.title)
                    .put("provider", conv.provider.id)
                    .put("modelName", conv.modelName)
                    .put("messages", msgArray)
                    .put("createdAtMs", conv.createdAtMs)
                    .put("updatedAtMs", conv.updatedAtMs),
            )
        }
        return array.toString()
    }

    internal fun deserializeConversations(raw: String?): List<AiConversation> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                    val msgArray = obj.optJSONArray("messages")
                    val messages = buildList {
                        if (msgArray != null) {
                            for (j in 0 until msgArray.length()) {
                                val mObj = msgArray.optJSONObject(j) ?: continue
                                add(
                                    AiChatMessage(
                                        id = mObj.optString("id").takeIf { it.isNotBlank() }
                                            ?: UUID.randomUUID().toString(),
                                        role = AiMessageRole.fromWire(mObj.optString("role")),
                                        content = mObj.optString("content", ""),
                                        timestampMs = mObj.optLong("timestampMs", 0L),
                                        source = mObj.optString("source", "Phone"),
                                        isError = mObj.optBoolean("isError", false),
                                    ),
                                )
                            }
                        }
                    }
                    val created = obj.optLong("createdAtMs", 0L)
                    val updated = obj.optLong("updatedAtMs", created)
                    add(
                        AiConversation(
                            id = id,
                            title = obj.optString("title", "New Conversation").ifBlank { "New Conversation" },
                            provider = AiProvider.fromId(obj.optString("provider")),
                            modelName = obj.optString("modelName", ""),
                            messages = messages,
                            createdAtMs = created,
                            updatedAtMs = updated,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
