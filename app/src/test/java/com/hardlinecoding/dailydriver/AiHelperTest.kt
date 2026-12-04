package com.hardlinecoding.dailydriver

import com.hardlinecoding.dailydriver.data.AiChatMessage
import com.hardlinecoding.dailydriver.data.AiConversation
import com.hardlinecoding.dailydriver.data.AiHelperConfig
import com.hardlinecoding.dailydriver.data.AiHelperRepository
import com.hardlinecoding.dailydriver.data.AiHudFormatter
import com.hardlinecoding.dailydriver.data.AiMessageRole
import com.hardlinecoding.dailydriver.data.AiProvider
import com.hardlinecoding.dailydriver.data.AiSessionPhase
import com.hardlinecoding.dailydriver.data.AiSessionState
import com.hardlinecoding.dailydriver.data.GestureSource
import com.hardlinecoding.dailydriver.data.GlassesVoiceInputController
import com.hardlinecoding.dailydriver.data.MeetingRepository
import com.hardlinecoding.dailydriver.data.MeetingSummaryParser
import com.hardlinecoding.dailydriver.data.MeetingTranscriptSegment
import com.hardlinecoding.dailydriver.data.OllamaClient
import com.hardlinecoding.dailydriver.data.OllamaConfig
import com.hardlinecoding.dailydriver.data.OllamaKeepAliveOption
import com.hardlinecoding.dailydriver.data.RingGestureRecognizer
import com.hardlinecoding.dailydriver.data.RingGestureType
import com.hardlinecoding.dailydriver.data.WakeWordMatcher
import com.hardlinecoding.dailydriver.data.formatElapsedClock
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp
import com.hardlinecoding.dailydriver.engine.apps.DashboardPayloadBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiHelperTest {

    @Test
    fun normalizesOllamaServerIpAndUrls() {
        assertNull(OllamaClient.normalizeBaseUrl(""))
        assertNull(OllamaClient.normalizeBaseUrl("   "))

        assertEquals(
            "http://192.168.1.50:11434",
            OllamaClient.normalizeBaseUrl("192.168.1.50"),
        )
        assertEquals(
            "http://192.168.1.50:11435",
            OllamaClient.normalizeBaseUrl("192.168.1.50", port = 11435),
        )
        assertEquals(
            "http://192.168.1.50:8080",
            OllamaClient.normalizeBaseUrl("192.168.1.50:8080", port = 11434),
        )
        assertEquals(
            "http://10.0.0.12:11434",
            OllamaClient.normalizeBaseUrl("http://10.0.0.12/"),
        )
        assertEquals(
            "https://ollama.example.com",
            OllamaClient.normalizeBaseUrl("https://ollama.example.com/"),
        )
    }

    @Test
    fun organizesChatHistoryByConversationAndAutoTitlesFromFirstPrompt() {
        AiHelperRepository.resetForTesting(
            config = AiHelperConfig(
                selectedProvider = AiProvider.OLLAMA,
                ollama = OllamaConfig(host = "192.168.1.50", selectedModel = "llama3.2"),
            ),
        )

        val conv1 = AiHelperRepository.createConversation(nowMs = 1_000L)
        assertEquals("New Conversation", conv1.title)
        assertEquals(conv1.id, AiHelperRepository.activeConversationId.value)

        AiHelperRepository.appendMessage(
            conv1.id,
            AiChatMessage(
                id = "u1",
                role = AiMessageRole.USER,
                content = "What is the distance to the moon?",
                timestampMs = 2_000L,
                source = "Glasses Mic",
            ),
        )
        AiHelperRepository.appendMessage(
            conv1.id,
            AiChatMessage(
                id = "a1",
                role = AiMessageRole.ASSISTANT,
                content = "About 238,855 miles on average.",
                timestampMs = 3_000L,
                source = "Ollama (llama3.2)",
            ),
        )

        val conv2 = AiHelperRepository.createConversation(nowMs = 4_000L)
        AiHelperRepository.appendMessage(
            conv2.id,
            AiChatMessage(
                id = "u2",
                role = AiMessageRole.USER,
                content = "Quick 5-minute breakfast ideas",
                timestampMs = 5_000L,
                source = "Phone",
            ),
        )

        // Most recently updated conversation appears first
        val all = AiHelperRepository.conversations.value
        assertEquals(2, all.size)
        assertEquals(conv2.id, all[0].id)
        assertEquals("Quick 5-minute breakfast ideas", all[0].title)
        assertEquals(conv1.id, all[1].id)
        assertEquals("What is the distance to the moon?", all[1].title)
        assertEquals(2, all[1].messages.size)

        // Updating a streaming assistant message updates content in place
        AiHelperRepository.updateMessage(
            conversationId = conv1.id,
            messageId = "a1",
            content = "Roughly 238,855 miles (384,400 km) on average.",
            nowMs = 10_000L,
        )
        assertEquals(conv1.id, AiHelperRepository.conversations.value.first().id)
        assertTrue(
            AiHelperRepository.conversations.value.first().messages.last().content.contains("384,400 km"),
        )

        // Deleting active conversation shifts active pointer cleanly
        AiHelperRepository.selectConversation(conv1.id)
        AiHelperRepository.deleteConversation(conv1.id)
        assertEquals(1, AiHelperRepository.conversations.value.size)
        assertEquals(conv2.id, AiHelperRepository.activeConversationId.value)
    }

    @Test
    fun formatsAndPaginatesLlmResponsesForGlassesHud() {
        val listening = AiHudFormatter.formatListening("Glasses Mic", "how tall is mount everest")
        assertTrue(listening.contains("LISTENING (Glasses Mic)"))
        assertTrue(listening.contains("how tall is mount everest"))

        val shortPages = AiHudFormatter.paginateResponse(
            responseText = "**Mount Everest** is `8,849` meters tall.",
            modelLabel = "llama3.2:latest",
        )
        assertEquals(1, shortPages.size)
        assertTrue(shortPages[0].startsWith("AI · llama3.2\n"))
        assertFalse(shortPages[0].contains("**"))
        assertFalse(shortPages[0].contains("`"))

        val longResponse = List(14) { i ->
            "Sentence number ${i + 1} explains an important detail clearly for smart glasses."
        }.joinToString(" ")
        val multiPages = AiHudFormatter.paginateResponse(
            responseText = longResponse,
            modelLabel = "gemma3:4b",
            maxCharsPerLine = 34,
            bodyLinesPerPage = 4,
        )
        assertTrue(multiPages.size > 1)
        assertTrue(multiPages.first().contains("(1/${multiPages.size})"))
        assertTrue(multiPages.first().contains("[Swipe for more]"))
        assertTrue(multiPages.last().contains("(${multiPages.size}/${multiPages.size})"))
        assertFalse(multiPages.last().contains("[Swipe for more]"))
    }

    @Test
    fun recognizesRapidGlassesTempleTripleTapWhileDeduplicatingSameTapDuplicates() {
        val recognizer = RingGestureRecognizer()

        // Rapid 3 single taps on glasses temple (180ms apart) -> synthesizes TRIPLE_TAP
        val t1 = recognizer.process("Even Realities G2", "single_tap", eventSource = 1, timestampMs = 1_000L)
        // Duplicate SDK/log-rescue callback 25ms later for same tap -> ignored
        val dup1 = recognizer.process("Even Realities G2", "single_tap", eventSource = 1, timestampMs = 1_025L)
        val t2 = recognizer.process("Even Realities G2", "single_tap", eventSource = 1, timestampMs = 1_180L)
        val t3 = recognizer.process("Even Realities G2", "single_tap", eventSource = 1, timestampMs = 1_360L)

        assertNotNull(t1)
        assertEquals(RingGestureType.SINGLE_TAP, t1!!.type)
        assertEquals(GestureSource.GLASSES_TEMPLE, t1.source)
        assertNull(dup1)
        assertEquals(RingGestureType.SINGLE_TAP, t2!!.type)
        assertEquals(RingGestureType.TRIPLE_TAP, t3!!.type)
        assertEquals("TRIPLE_TAP", t3.type.engineAction)

        // Double-tap followed by single-tap within window -> TRIPLE_TAP
        val dt = recognizer.process("Even Realities G2", "double_tap", eventSource = 1, timestampMs = 5_000L)
        val follow = recognizer.process("Even Realities G2", "single_tap", eventSource = 1, timestampMs = 5_320L)
        assertEquals(RingGestureType.DOUBLE_TAP, dt!!.type)
        assertEquals(RingGestureType.TRIPLE_TAP, follow!!.type)
    }

    @Test
    fun computesNormalizedRmsFromGlassesPcm16Audio() {
        val silence = ByteArray(320)
        assertEquals(0f, GlassesVoiceInputController.computeNormalizedRms(silence), 0.0001f)

        // Construct loud 16-bit little-endian PCM signal (~16384 = half full-scale)
        val loud = ByteArray(320)
        var i = 0
        while (i + 1 < loud.size) {
            val sample = 16384
            loud[i] = (sample and 0xFF).toByte()
            loud[i + 1] = ((sample shr 8) and 0xFF).toByte()
            i += 2
        }
        val level = GlassesVoiceInputController.computeNormalizedRms(loud)
        assertTrue("Expected positive audio level for non-silent PCM, got $level", level > 0.5f)
        assertTrue("Expected clamped <= 1.0, got $level", level <= 1.0f)
    }

    @Test
    fun placesDedicatedAiHelperDashboardPageImmediatelyAfterNotifications() {
        assertEquals(DashboardApp.CARD_NOTIFICATIONS + 1, DashboardApp.CARD_AI_HELPER)
        assertEquals(DashboardApp.CARD_AI_HELPER + 1, DashboardApp.CARD_METRICS)
        assertEquals(5, DashboardApp.TOTAL_CARDS)

        val configuredOllama = AiHelperConfig(
            selectedProvider = AiProvider.OLLAMA,
            ollama = OllamaConfig(host = "192.168.1.50", selectedModel = "llama3.2"),
        )

        // 1. Idle with no history shows ready prompt
        val readyCard = DashboardPayloadBuilder.buildAiHelperCard(
            session = AiSessionState(phase = AiSessionPhase.IDLE),
            config = configuredOllama,
            activeConversation = null,
        )
        assertTrue(readyCard.startsWith("AI HELPER"))
        assertTrue(readyCard.contains("Triple-tap glasses or ring"))
        assertTrue(readyCard.contains("Ollama · llama3.2"))

        // 2. Actively listening shows live mic source and transcript
        val listeningCard = DashboardPayloadBuilder.buildAiHelperCard(
            session = AiSessionState(
                phase = AiSessionPhase.LISTENING,
                activeAudioSource = "Glasses Mic",
                liveTranscript = "what is the capital of Japan",
            ),
            config = configuredOllama,
        )
        assertTrue(listeningCard.contains("LISTENING (Glasses Mic)"))
        assertTrue(listeningCard.contains("capital of Japan"))

        // 3. Thinking & streaming show progress
        val thinkingCard = DashboardPayloadBuilder.buildAiHelperCard(
            session = AiSessionState(
                phase = AiSessionPhase.THINKING,
                liveTranscript = "what is the capital of Japan",
            ),
            config = configuredOllama,
        )
        assertTrue(thinkingCard.contains("THINKING"))
        assertTrue(thinkingCard.contains("llama3.2"))

        // 4. Response displays directly on the AI Helper dashboard page (with pagination)
        val pages = listOf("AI · llama3.2 (1/2)\nTokyo is the capital.", "AI · llama3.2 (2/2)\nIt is in Honshu.")
        val responseCard = DashboardPayloadBuilder.buildAiHelperCard(
            session = AiSessionState(
                phase = AiSessionPhase.SHOWING_RESPONSE,
                hudPages = pages,
                hudPageIndex = 1,
            ),
            config = configuredOllama,
        )
        assertEquals(pages[1], responseCard)

        // 5. Idle falls back to latest saved assistant reply in active conversation
        val savedConv = AiConversation(
            title = "Capital",
            modelName = "llama3.2",
            messages = listOf(
                AiChatMessage(role = AiMessageRole.USER, content = "Capital of Japan?"),
                AiChatMessage(role = AiMessageRole.ASSISTANT, content = "Tokyo is the capital of Japan."),
            ),
        )
        val persistedCard = DashboardPayloadBuilder.buildAiHelperCard(
            session = AiSessionState(phase = AiSessionPhase.IDLE),
            config = configuredOllama,
            activeConversation = savedConv,
        )
        assertTrue(persistedCard.contains("Tokyo is the capital of Japan."))
    }

    @Test
    fun recognizesRapidTripleTapOnEvenR1RingWhileDeduplicatingCrossPathRelays() {
        val recognizer = RingGestureRecognizer()

        // Rapid 3 single taps on Even R1 Ring (~180ms apart) -> synthesizes TRIPLE_TAP
        val r1 = recognizer.process("Even Realities R1", "single_tap", timestampMs = 1_000L)
        // Cross-path G2 relay of the SAME 1st tap 150ms later -> deduplicated!
        val crossDup = recognizer.process(
            "Even Realities G2",
            "single_tap",
            eventSource = RingGestureRecognizer.G2_EVENT_SOURCE_RING,
            timestampMs = 1_150L,
        )
        val r2 = recognizer.process("Even Realities R1", "single_tap", timestampMs = 1_190L)
        val r3 = recognizer.process("Even Realities R1", "single_tap", timestampMs = 1_370L)

        assertEquals(RingGestureType.SINGLE_TAP, r1!!.type)
        assertEquals(GestureSource.R1_RING_DIRECT, r1.source)
        assertNull("Cross-path R1 relay duplicate should be suppressed", crossDup)
        assertEquals(RingGestureType.SINGLE_TAP, r2!!.type)
        assertEquals(RingGestureType.TRIPLE_TAP, r3!!.type)
        assertEquals("TRIPLE_TAP", r3.type.engineAction)
    }

    @Test
    fun matchesCustomOllamaWakeWordAndExtractsTrailingPrompt() {
        // Basic match with punctuation and mixed case
        val exact = WakeWordMatcher.match("Hey, Driver!", "hey driver")
        assertNotNull(exact)
        assertEquals("", exact!!.trailingPrompt)

        // Trailing question extracted cleanly
        val withPrompt = WakeWordMatcher.match("Hey driver, what's the capital of France?", "hey driver")
        assertNotNull(withPrompt)
        assertEquals("whats the capital of france", withPrompt!!.trailingPrompt)

        // User-designated custom single-word or multi-word wake phrase
        val custom = WakeWordMatcher.match("Okay Jarvis turn on focus mode", "jarvis")
        assertNotNull(custom)
        assertEquals("turn on focus mode", custom!!.trailingPrompt)

        // Word-boundary safety: partial substring inside another word does NOT trigger
        assertNull(WakeWordMatcher.match("We were driving to the store", "driver"))
        assertNull(WakeWordMatcher.match("Hello world", "hey driver"))
        assertNull(WakeWordMatcher.match("hey driver", "a"))
    }

    @Test
    fun configuresOllamaKeepAliveOptionsAndWakeWordCardHint() {
        val defaultOllama = OllamaConfig(host = "192.168.1.50", selectedModel = "llama3.2")
        assertNull(defaultOllama.effectiveKeepAliveApiValue)
        assertEquals("hey driver", defaultOllama.effectiveWakeWord)

        val keptAlive = defaultOllama.copy(
            keepAliveEnabled = true,
            keepAliveOption = OllamaKeepAliveOption.ALWAYS,
            wakeWordEnabled = true,
            wakeWord = "hey jarvis",
        )
        assertEquals("-1", keptAlive.effectiveKeepAliveApiValue)
        assertEquals("hey jarvis", keptAlive.effectiveWakeWord)
        assertEquals(OllamaKeepAliveOption.MINUTES_30, OllamaKeepAliveOption.fromId("30m"))
        assertEquals(OllamaKeepAliveOption.ALWAYS, OllamaKeepAliveOption.fromId("-1"))

        val readyCard = DashboardPayloadBuilder.buildAiHelperCard(
            session = AiSessionState(phase = AiSessionPhase.IDLE),
            config = AiHelperConfig(selectedProvider = AiProvider.OLLAMA, ollama = keptAlive),
        )
        assertTrue(readyCard.contains("Say \"hey jarvis\" or triple-tap"))
    }

    @Test
    fun recordsMeetingTranscriptSegmentsAndParsesOllamaMeetingSummary() {
        MeetingRepository.resetForTesting()

        val meeting = MeetingRepository.createMeeting(title = "Product Sync", nowMs = 1_000L)
        MeetingRepository.appendSegment(
            meetingId = meeting.id,
            segment = MeetingTranscriptSegment(
                text = "We finalized the glasses HUD layout for v2.",
                timestampMs = 2_000L,
                offsetSeconds = 5L,
                source = "Glasses Mic",
            ),
            durationSeconds = 5L,
        )
        MeetingRepository.appendSegment(
            meetingId = meeting.id,
            segment = MeetingTranscriptSegment(
                text = "Alex will deploy the Ollama server update by Friday.",
                timestampMs = 3_000L,
                offsetSeconds = 65L,
                source = "Glasses Mic",
            ),
            durationSeconds = 65L,
        )
        val finished = MeetingRepository.finishMeeting(meeting.id, durationSeconds = 125L, endedAtMs = 4_000L)
        assertNotNull(finished)
        assertEquals("02:05", finished!!.formattedDuration)
        assertEquals("01:05", formatElapsedClock(65L))
        assertEquals("1:01:05", formatElapsedClock(3_665L))
        assertTrue(finished.fullTranscript.contains("[00:05] We finalized"))
        assertTrue(finished.fullTranscript.contains("[01:05] Alex will deploy"))
        assertTrue(finished.wordCount >= 15)

        val prompt = MeetingSummaryParser.buildSummaryPrompt(finished.title, finished.fullTranscript)
        assertTrue(prompt.contains("Product Sync"))
        assertTrue(prompt.contains("SUMMARY:"))
        assertTrue(prompt.contains("KEY POINTS:"))
        assertTrue(prompt.contains("ACTION ITEMS:"))

        val rawLlmResponse = """
            SUMMARY:
            The team finalized the glasses HUD layout for v2 and aligned on the Ollama deployment timeline.

            KEY POINTS:
            - Glasses HUD layout for v2 is complete.
            - Ollama server update is scheduled for this week.

            ACTION ITEMS:
            - Alex: Deploy the Ollama server update by Friday.
        """.trimIndent()

        val parsed = MeetingSummaryParser.parse(rawLlmResponse)
        assertTrue(parsed.summary.contains("finalized the glasses HUD layout"))
        assertEquals(2, parsed.keyPoints.size)
        assertEquals(1, parsed.actionItems.size)
        assertEquals("Alex: Deploy the Ollama server update by Friday.", parsed.actionItems.first())

        val summarized = MeetingRepository.updateSummary(meeting.id, parsed, modelName = "llama3.2")
        assertNotNull(summarized)
        assertTrue(summarized!!.hasSummary)
        assertEquals("llama3.2", summarized.summaryModel)
    }
}
