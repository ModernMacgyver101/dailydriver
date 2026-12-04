package com.hardlinecoding.dailydriver.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class OllamaConnectionResult(
    val ok: Boolean,
    val models: List<String> = emptyList(),
    val latencyMs: Long = 0L,
    val errorMessage: String? = null,
)

data class OllamaWarmUpResult(
    val ok: Boolean,
    val latencyMs: Long = 0L,
    val errorMessage: String? = null,
)

data class OllamaStreamChunk(
    val deltaText: String = "",
    val done: Boolean = false,
    val error: String? = null,
)

/**
 * Pure Kotlin HTTP client for Ollama's REST API (`/api/tags`, `/api/generate` warm-up,
 * and streaming `/api/chat`).
 * Uses [HttpURLConnection] with zero extra dependencies and supports LAN IP hosts.
 */
object OllamaClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val TAGS_READ_TIMEOUT_MS = 10_000
    // Cold-loading large LLMs on CPU/GPU servers can take 3-5 minutes.
    private const val CHAT_READ_TIMEOUT_MS = 360_000
    private const val WARMUP_READ_TIMEOUT_MS = 360_000
    private const val MAX_HISTORY_MESSAGES = 20

    /**
     * Normalizes user-entered Ollama host / IP strings into a clean HTTP(S) base URL.
     *
     * Examples:
     * - `"192.168.1.50"` + port `11434` -> `"http://192.168.1.50:11434"`
     * - `"192.168.1.50:11435"` -> `"http://192.168.1.50:11435"`
     * - `"http://192.168.1.50/"` + port `11434` -> `"http://192.168.1.50:11434"`
     * - `"https://ollama.example.com/"` -> `"https://ollama.example.com"`
     */
    fun normalizeBaseUrl(rawHost: String, port: Int = OllamaConfig.DEFAULT_PORT): String? {
        val trimmed = rawHost.trim().trimEnd('/')
        if (trimmed.isBlank()) return null

        val hasScheme = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        val withScheme = if (hasScheme) trimmed else "http://$trimmed"

        val parsed = runCatching { URL(withScheme) }.getOrNull() ?: return null
        val host = parsed.host?.takeIf { it.isNotBlank() } ?: return null
        val protocol = parsed.protocol.lowercase()
        val effectivePort = when {
            parsed.port != -1 -> parsed.port
            protocol == "https" -> -1
            port in 1..65535 -> port
            else -> OllamaConfig.DEFAULT_PORT
        }
        val path = parsed.path?.trimEnd('/').orEmpty()
        val hostFormatted = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val portSuffix = if (effectivePort != -1) ":$effectivePort" else ""
        return "$protocol://$hostFormatted$portSuffix$path"
    }

    /**
     * Tests connectivity to an Ollama server and retrieves its installed model list via `GET /api/tags`.
     */
    suspend fun fetchModels(baseUrl: String): OllamaConnectionResult = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val startedAt = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$cleanBase/api/tags")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = TAGS_READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            if (code !in 200..299) {
                val errBody = readErrorStream(conn)
                return@withContext OllamaConnectionResult(
                    ok = false,
                    latencyMs = latency,
                    errorMessage = "Server returned HTTP $code${errBody?.let { ": $it" }.orEmpty()}",
                )
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val models = parseTagsResponse(body)
            OllamaConnectionResult(
                ok = true,
                models = models,
                latencyMs = latency,
            )
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            OllamaConnectionResult(
                ok = false,
                latencyMs = latency,
                errorMessage = friendlyNetworkError(cleanBase, e),
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Preloads / pins the specified model in Ollama server memory using `POST /api/generate`
     * with an empty prompt and explicit `keep_alive` value so the LLM does not fall asleep
     * and incur a 3-5 minute cold start.
     */
    suspend fun warmUpModel(
        baseUrl: String,
        model: String,
        keepAlive: String = OllamaKeepAliveOption.ALWAYS.apiValue,
    ): OllamaWarmUpResult = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val startedAt = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$cleanBase/api/generate")
            val requestBody = buildKeepAliveRequestBody(
                model = model,
                keepAlive = keepAlive,
            )

            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = WARMUP_READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }

            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(requestBody)
                writer.flush()
            }

            val code = conn.responseCode
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            if (code !in 200..299) {
                val errDetail = parseErrorPayload(readErrorStream(conn))
                return@withContext OllamaWarmUpResult(
                    ok = false,
                    latencyMs = latency,
                    errorMessage = "Ollama HTTP $code${errDetail?.let { ": $it" }.orEmpty()}",
                )
            }
            // Drain response body cleanly
            runCatching {
                conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            }
            OllamaWarmUpResult(
                ok = true,
                latencyMs = latency,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            OllamaWarmUpResult(
                ok = false,
                latencyMs = latency,
                errorMessage = friendlyNetworkError(cleanBase, e),
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Streams a multi-turn chat completion from `POST /api/chat`.
     * Invokes [onToken] with the full accumulated assistant text whenever a new chunk arrives.
     */
    suspend fun streamChat(
        baseUrl: String,
        model: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        keepAlive: String? = null,
        onToken: (fullTextSoFar: String) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$cleanBase/api/chat")
            val requestBody = buildChatRequestBody(
                model = model,
                systemPrompt = systemPrompt,
                history = history,
                stream = true,
                keepAlive = keepAlive,
            )

            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = CHAT_READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/x-ndjson, application/json")
            }

            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(requestBody)
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errDetail = parseErrorPayload(readErrorStream(conn))
                return@withContext Result.failure(
                    IllegalStateException(
                        "Ollama HTTP $code${errDetail?.let { ": $it" }.orEmpty()}",
                    ),
                )
            }

            val accumulated = StringBuilder()
            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    currentCoroutineContext().ensureActive()
                    val rawLine = line?.trim().orEmpty()
                    if (rawLine.isEmpty()) continue
                    val chunk = parseChatStreamLine(rawLine) ?: continue
                    if (chunk.error != null) {
                        return@withContext Result.failure(IllegalStateException(chunk.error))
                    }
                    if (chunk.deltaText.isNotEmpty()) {
                        accumulated.append(chunk.deltaText)
                        onToken(accumulated.toString())
                    }
                    if (chunk.done) break
                }
            }

            val finalText = accumulated.toString().trim()
            if (finalText.isEmpty()) {
                Result.failure(IllegalStateException("Ollama returned an empty response."))
            } else {
                Result.success(finalText)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(friendlyNetworkError(cleanBase, e), e))
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseTagsResponse(jsonText: String): List<String> {
        if (jsonText.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(jsonText)
            val modelsArray = root.optJSONArray("models") ?: return emptyList()
            buildList {
                for (i in 0 until modelsArray.length()) {
                    val obj = modelsArray.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim().ifBlank {
                        obj.optString("model").trim()
                    }
                    if (name.isNotBlank() && name !in this) {
                        add(name)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    internal fun buildKeepAliveRequestBody(
        model: String,
        keepAlive: String,
    ): String {
        val payload = JSONObject()
            .put("model", model.trim())
            .put("prompt", "")
            .put("stream", false)
        applyKeepAlive(payload, keepAlive)
        return payload.toString()
    }

    internal fun buildChatRequestBody(
        model: String,
        systemPrompt: String,
        history: List<AiChatMessage>,
        stream: Boolean = true,
        keepAlive: String? = null,
    ): String {
        val messagesArray = JSONArray()
        val trimmedSystem = systemPrompt.trim()
        if (trimmedSystem.isNotEmpty()) {
            messagesArray.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", trimmedSystem),
            )
        }
        history
            .filter { !it.isError && it.content.isNotBlank() }
            .takeLast(MAX_HISTORY_MESSAGES)
            .forEach { msg ->
                messagesArray.put(
                    JSONObject()
                        .put("role", msg.role.wireRole)
                        .put("content", msg.content),
                )
            }

        val payload = JSONObject()
            .put("model", model.trim())
            .put("stream", stream)
            .put("messages", messagesArray)
        applyKeepAlive(payload, keepAlive)
        return payload.toString()
    }

    private fun applyKeepAlive(payload: JSONObject, keepAlive: String?) {
        val trimmed = keepAlive?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        val asInt = trimmed.toIntOrNull()
        if (asInt != null) {
            payload.put("keep_alive", asInt)
        } else {
            payload.put("keep_alive", trimmed)
        }
    }

    internal fun parseChatStreamLine(line: String): OllamaStreamChunk? {
        if (line.isBlank()) return null
        return runCatching {
            val obj = JSONObject(line)
            val err = obj.optString("error").takeIf { it.isNotBlank() }
            if (err != null) {
                return OllamaStreamChunk(error = err, done = true)
            }
            val messageObj = obj.optJSONObject("message")
            val content = messageObj?.optString("content")
                ?: obj.optString("response", "")
            val done = obj.optBoolean("done", false)
            OllamaStreamChunk(
                deltaText = content,
                done = done,
            )
        }.getOrNull()
    }

    private fun parseErrorPayload(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            JSONObject(raw).optString("error").takeIf { it.isNotBlank() }
        }.getOrNull() ?: raw.trim().take(160)
    }

    private fun readErrorStream(conn: HttpURLConnection): String? {
        return runCatching {
            conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
    }

    private fun friendlyNetworkError(baseUrl: String, e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("CLEARTEXT", ignoreCase = true) ->
                "Cleartext HTTP blocked for $baseUrl."
            msg.contains("ECONNREFUSED", ignoreCase = true) || msg.contains("Connection refused", ignoreCase = true) ->
                "Connection refused at $baseUrl. Ensure Ollama is running with OLLAMA_HOST=0.0.0.0."
            msg.contains("timed out", ignoreCase = true) || e is java.net.SocketTimeoutException ->
                "Timed out connecting to $baseUrl. Check your Wi-Fi and IP address."
            e is java.net.UnknownHostException ->
                "Cannot resolve host in $baseUrl. Check the IP address."
            else -> "Unable to reach $baseUrl: ${msg.ifBlank { e.javaClass.simpleName }}"
        }
    }
}
