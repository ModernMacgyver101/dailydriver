package com.hardlinecoding.dailydriver.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class MeetingTranscriptSegment(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val offsetSeconds: Long = 0L,
    val source: String = "Phone Mic",
) {
    val formattedOffset: String
        get() = formatElapsedClock(offsetSeconds)
}

data class MeetingRecord(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val startedAtMs: Long = System.currentTimeMillis(),
    val endedAtMs: Long? = null,
    val durationSeconds: Long = 0L,
    val segments: List<MeetingTranscriptSegment> = emptyList(),
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    val actionItems: List<String> = emptyList(),
    val summaryModel: String = "",
    val summaryGeneratedAtMs: Long? = null,
) {
    val fullTranscript: String
        get() = segments.joinToString("\n") { seg ->
            "[${seg.formattedOffset}] ${seg.text.trim()}"
        }

    val plainTranscript: String
        get() = segments.joinToString(" ") { it.text.trim() }.trim()

    val wordCount: Int
        get() = plainTranscript
            .takeIf { it.isNotBlank() }
            ?.split(Regex("\\s+"))
            ?.size
            ?: 0

    val hasSummary: Boolean
        get() = summary.isNotBlank() || keyPoints.isNotEmpty() || actionItems.isNotEmpty()

    val formattedDuration: String
        get() = formatElapsedClock(durationSeconds)
}

data class MeetingSessionState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val activeMeetingId: String? = null,
    val audioSource: String = "Phone Mic",
    val livePartialText: String = "",
    val audioLevel: Float = 0f,
    val elapsedSeconds: Long = 0L,
    val isSummarizing: Boolean = false,
    val summarizingMeetingId: String? = null,
    val streamingSummary: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

data class ParsedMeetingSummary(
    val summary: String,
    val keyPoints: List<String>,
    val actionItems: List<String>,
)

fun formatElapsedClock(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

fun defaultMeetingTitle(nowMs: Long = System.currentTimeMillis()): String {
    val stamp = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(nowMs))
    return "Meeting · $stamp"
}

/**
 * Pure prompt builder and response parser for Ollama meeting summarization.
 */
object MeetingSummaryParser {
    const val SYSTEM_PROMPT =
        "You are Daily Driver's meeting assistant. Produce clear, factual, concise meeting notes from transcripts without inventing details."

    fun buildSummaryPrompt(title: String, transcript: String): String {
        return buildString {
            appendLine("Summarize the following meeting transcript.")
            appendLine("Meeting Title: ${title.trim().ifBlank { "Untitled Meeting" }}")
            appendLine()
            appendLine("Format your response using these exact three section headings:")
            appendLine("SUMMARY:")
            appendLine("<2-4 concise sentences summarizing the meeting>")
            appendLine()
            appendLine("KEY POINTS:")
            appendLine("- <bullet point>")
            appendLine()
            appendLine("ACTION ITEMS:")
            appendLine("- <action item with owner if mentioned, or 'None mentioned'>")
            appendLine()
            appendLine("TRANSCRIPT:")
            append(transcript.trim())
        }
    }

    fun parse(rawResponse: String): ParsedMeetingSummary {
        val cleaned = rawResponse
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (cleaned.isEmpty()) {
            return ParsedMeetingSummary("", emptyList(), emptyList())
        }

        val summaryLines = mutableListOf<String>()
        val keyPoints = mutableListOf<String>()
        val actionItems = mutableListOf<String>()

        var section = "SUMMARY"
        cleaned.lines().forEach { rawLine ->
            val trimmed = rawLine.trim()
            val normalizedHeading = trimmed
                .trimStart('#', '*', ' ')
                .trimEnd('*', ':', ' ')
                .uppercase(Locale.US)

            when {
                normalizedHeading == "SUMMARY" || normalizedHeading == "MEETING SUMMARY" -> {
                    section = "SUMMARY"
                    return@forEach
                }
                normalizedHeading == "KEY POINTS" || normalizedHeading == "HIGHLIGHTS" || normalizedHeading == "KEY TAKEAWAYS" -> {
                    section = "KEY_POINTS"
                    return@forEach
                }
                normalizedHeading == "ACTION ITEMS" || normalizedHeading == "NEXT STEPS" || normalizedHeading == "TASKS" -> {
                    section = "ACTION_ITEMS"
                    return@forEach
                }
                trimmed.startsWith("SUMMARY:", ignoreCase = true) -> {
                    section = "SUMMARY"
                    val remainder = trimmed.substringAfter(":").trim()
                    if (remainder.isNotEmpty()) summaryLines.add(stripMarkdown(remainder))
                    return@forEach
                }
            }

            if (trimmed.isEmpty()) return@forEach

            when (section) {
                "SUMMARY" -> summaryLines.add(stripMarkdown(trimmed))
                "KEY_POINTS" -> {
                    val item = stripBullet(trimmed)
                    if (item.isNotEmpty()) keyPoints.add(item)
                }
                "ACTION_ITEMS" -> {
                    val item = stripBullet(trimmed)
                    if (item.isNotEmpty() && !item.equals("none", ignoreCase = true) && !item.equals("none mentioned", ignoreCase = true)) {
                        actionItems.add(item)
                    }
                }
            }
        }

        val finalSummary = summaryLines.joinToString(" ").trim()
            .ifBlank { stripMarkdown(cleaned.take(360)) }

        return ParsedMeetingSummary(
            summary = finalSummary,
            keyPoints = keyPoints,
            actionItems = actionItems,
        )
    }

    private fun stripBullet(line: String): String {
        val noBullet = line.replace(Regex("^([-*•]|\\d+[.)])\\s*"), "")
        return stripMarkdown(noBullet).trim()
    }

    private fun stripMarkdown(text: String): String =
        text.replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
            .replace(Regex("__(.*?)__"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .trim()
}
