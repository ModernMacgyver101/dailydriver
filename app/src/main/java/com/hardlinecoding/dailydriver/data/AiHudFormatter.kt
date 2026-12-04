package com.hardlinecoding.dailydriver.data

/**
 * Pure formatting utilities that adapt AI prompts, listening banners, and LLM answers
 * to the compact green monochrome waveguide HUD on Even Realities G1/G2 glasses.
 */
object AiHudFormatter {
    const val DEFAULT_MAX_CHARS_PER_LINE = 38
    const val DEFAULT_BODY_LINES_PER_PAGE = 5

    fun formatListening(audioSource: String, partialTranscript: String): String {
        val header = "AI HELPER · LISTENING ($audioSource)"
        val body = if (partialTranscript.isBlank()) {
            "Speak now...\nTap to send · Hold to cancel"
        } else {
            val wrapped = wrapText("\"${partialTranscript.trim()}\"", DEFAULT_MAX_CHARS_PER_LINE)
            wrapped.takeLast(4).joinToString("\n")
        }
        return "$header\n$body"
    }

    fun formatThinking(prompt: String, modelLabel: String): String {
        val header = "AI HELPER · THINKING"
        val sub = if (modelLabel.isNotBlank()) "[$modelLabel]" else ""
        val wrappedPrompt = wrapText("> ${prompt.trim()}", DEFAULT_MAX_CHARS_PER_LINE).take(3)
        return buildString {
            append(header)
            if (sub.isNotEmpty()) append(" ").append(sub)
            append("\n")
            append(wrappedPrompt.joinToString("\n"))
        }
    }

    fun formatError(message: String): String {
        val wrapped = wrapText(cleanForHud(message), DEFAULT_MAX_CHARS_PER_LINE).take(4)
        return "AI HELPER · ERROR\n${wrapped.joinToString("\n")}"
    }

    /**
     * Strips markdown punctuation and splits an LLM response into HUD-sized pages.
     * Single-page answers render with `"AI"` header; multi-page answers include `"AI (1/N)"`
     * so the user can swipe up/down with the ring or temple to read long responses.
     */
    fun paginateResponse(
        responseText: String,
        modelLabel: String = "",
        maxCharsPerLine: Int = DEFAULT_MAX_CHARS_PER_LINE,
        bodyLinesPerPage: Int = DEFAULT_BODY_LINES_PER_PAGE,
    ): List<String> {
        val cleaned = cleanForHud(responseText)
        if (cleaned.isBlank()) return listOf("AI\n(No response)")

        val wrappedLines = wrapText(cleaned, maxCharsPerLine.coerceAtLeast(16))
        val safeBodyLines = bodyLinesPerPage.coerceAtLeast(2)
        val chunks = wrappedLines.chunked(safeBodyLines)
        val total = chunks.size
        val tag = modelLabel.substringBefore(':').take(14).trim()

        return chunks.mapIndexed { index, pageLines ->
            val header = buildString {
                append("AI")
                if (tag.isNotEmpty()) append(" · ").append(tag)
                if (total > 1) append(" (${index + 1}/$total)")
            }
            val footer = if (total > 1 && index < total - 1) "\n[Swipe for more]" else ""
            "$header\n${pageLines.joinToString("\n")}$footer"
        }
    }

    /**
     * Formats the latest tail of a streaming response for intermediate HUD updates.
     */
    fun formatStreamingPreview(
        partialResponse: String,
        modelLabel: String = "",
        maxCharsPerLine: Int = DEFAULT_MAX_CHARS_PER_LINE,
        maxBodyLines: Int = DEFAULT_BODY_LINES_PER_PAGE,
    ): String {
        val cleaned = cleanForHud(partialResponse)
        val tag = modelLabel.substringBefore(':').take(14).trim()
        val header = if (tag.isNotEmpty()) "AI · $tag..." else "AI..."
        if (cleaned.isBlank()) return "$header\n..."
        val lines = wrapText(cleaned, maxCharsPerLine).takeLast(maxBodyLines)
        return "$header\n${lines.joinToString("\n")}"
    }

    internal fun cleanForHud(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("```[a-zA-Z0-9_-]*\\n?"), "")
            .replace("```", "")
            .replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
            .replace(Regex("__(.*?)__"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    internal fun wrapText(text: String, maxCharsPerLine: Int): List<String> {
        val result = mutableListOf<String>()
        text.split("\n").forEach { rawParagraph ->
            val paragraph = rawParagraph.trim()
            if (paragraph.isEmpty()) {
                if (result.isNotEmpty() && result.last().isNotEmpty()) {
                    result.add("")
                }
                return@forEach
            }
            val words = paragraph.split(Regex("\\s+"))
            val currentLine = StringBuilder()
            for (word in words) {
                if (word.length > maxCharsPerLine) {
                    if (currentLine.isNotEmpty()) {
                        result.add(currentLine.toString())
                        currentLine.clear()
                    }
                    var offset = 0
                    while (offset < word.length) {
                        val end = (offset + maxCharsPerLine).coerceAtMost(word.length)
                        result.add(word.substring(offset, end))
                        offset = end
                    }
                } else if (currentLine.isEmpty()) {
                    currentLine.append(word)
                } else if (currentLine.length + 1 + word.length <= maxCharsPerLine) {
                    currentLine.append(' ').append(word)
                } else {
                    result.add(currentLine.toString())
                    currentLine.clear()
                    currentLine.append(word)
                }
            }
            if (currentLine.isNotEmpty()) {
                result.add(currentLine.toString())
            }
        }
        return result.dropLastWhile { it.isEmpty() }
    }
}
