package com.hardlinecoding.dailydriver.engine.apps

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.hardlinecoding.dailydriver.data.ActiveNotification
import com.hardlinecoding.dailydriver.data.AiConversation
import com.hardlinecoding.dailydriver.data.AiHelperConfig
import com.hardlinecoding.dailydriver.data.AiHelperRepository
import com.hardlinecoding.dailydriver.data.AiHudFormatter
import com.hardlinecoding.dailydriver.data.AiMessageRole
import com.hardlinecoding.dailydriver.data.AiProvider
import com.hardlinecoding.dailydriver.data.AiSessionPhase
import com.hardlinecoding.dailydriver.data.AiSessionState
import com.hardlinecoding.dailydriver.data.CalendarEventItem
import com.hardlinecoding.dailydriver.data.CalendarRepository
import com.hardlinecoding.dailydriver.data.DashboardConfig
import com.hardlinecoding.dailydriver.data.DashboardConfigRepository
import com.hardlinecoding.dailydriver.data.DashboardWidget
import com.hardlinecoding.dailydriver.data.NoteItem
import com.hardlinecoding.dailydriver.data.NotesRepository
import com.hardlinecoding.dailydriver.data.NotificationRepository
import com.hardlinecoding.dailydriver.data.WeatherInfo
import com.hardlinecoding.dailydriver.data.WeatherRepository
import com.hardlinecoding.dailydriver.engine.MiniApp
import com.hardlinecoding.dailydriver.engine.MiniAppEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Structured two-corner + body HUD layout for the Main Dashboard:
 * - [topLeftLines]: Time & Date anchored in the top-left corner.
 * - [topRightLines]: Temperature & full Weather condition anchored in the top-right corner.
 * - [bodyLines]: Active alert/message (only when present, newest on top) + enabled widgets.
 */
data class MainHudLayout(
    val topLeftLines: List<String>,
    val topRightLines: List<String>,
    val bodyLines: List<String>,
) {
    val topLeftText: String
        get() = topLeftLines.joinToString("\n").ifBlank { " " }

    val bodyText: String
        get() = bodyLines.joinToString("\n").ifBlank { " " }

    /**
     * Right-pads each top-right line inside the G2 top-right container (`288px` ≈ 19 chars)
     * so temperature and weather sit flush in the top-right corner without wrapping.
     */
    fun topRightPaddedForG2(columnChars: Int = 19): String {
        if (topRightLines.isEmpty()) return " "
        return topRightLines.joinToString("\n") { raw ->
            val trimmed = raw.take(columnChars)
            val pad = (columnChars - trimmed.length).coerceAtLeast(0)
            " ".repeat(pad) + trimmed
        }
    }

    /**
     * Monospace two-column rendering for Even G1 and text-only previews.
     */
    fun toMonospaceText(widthChars: Int = 38): String {
        val headerRows = maxOf(topLeftLines.size, topRightLines.size)
        val lines = mutableListOf<String>()

        for (row in 0 until headerRows) {
            val left = topLeftLines.getOrNull(row).orEmpty()
            val right = topRightLines.getOrNull(row).orEmpty()
            lines += when {
                left.isNotEmpty() && right.isNotEmpty() -> {
                    val gap = (widthChars - left.length - right.length).coerceAtLeast(2)
                    left + " ".repeat(gap) + right
                }

                right.isNotEmpty() -> {
                    val pad = (widthChars - right.length).coerceAtLeast(0)
                    " ".repeat(pad) + right
                }

                else -> left
            }
        }

        if (bodyLines.isNotEmpty()) {
            lines.addAll(bodyLines)
        }

        return lines.joinToString("\n").ifBlank { "Daily Driver" }
    }
}

class DashboardApp(private val engine: MiniAppEngine) : MiniApp {
    override val appId = "system.dashboard"
    override val appName = "Dashboard"
    override val icon = "🏠"
    override val requiredPermissions = listOf(
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.READ_CALENDAR",
    )

    var currentCardIndex by mutableIntStateOf(CARD_MAIN)
        private set

    override fun onStart() {
        currentCardIndex = CARD_MAIN
        engine.context?.let { ctx ->
            WeatherRepository.updateWeather(ctx) {
                engine.refreshDisplay(resetAutoHide = false)
            }
            CalendarRepository.refresh(ctx) {
                engine.refreshDisplay(resetAutoHide = false)
            }
        }
    }

    override fun onStop() {}

    fun selectCard(index: Int) {
        currentCardIndex = ((index % TOTAL_CARDS) + TOTAL_CARDS) % TOTAL_CARDS
    }

    fun cardTitle(index: Int = currentCardIndex): String = when (index) {
        CARD_MAIN -> "Main"
        CARD_NOTES -> "Notes"
        CARD_NOTIFICATIONS -> "Notifications"
        CARD_AI_HELPER -> "AI Helper"
        CARD_TRANSLATOR -> "Translator"
        CARD_TELEPROMPTER -> "Teleprompter"
        CARD_MEETINGS -> "Meetings"
        CARD_METRICS -> "Metrics"
        else -> "Main"
    }

    override fun onGesture(gesture: String) {
        val currentCard = currentCardIndex
        if (currentCard == CARD_TELEPROMPTER) {
            when (gesture) {
                "TAP" -> engine.glassesManager.teleprompterIsPlaying = !(engine.glassesManager.teleprompterIsPlaying)
                "SWIPE_FORWARD" -> {
                    engine.glassesManager.teleprompterWpm += 20
                    return
                }
                "SWIPE_BACK" -> {
                    if (engine.glassesManager.teleprompterWpm > 40) engine.glassesManager.teleprompterWpm -= 20
                    return
                }
            }
            if (gesture == "TAP") return
        }

        when (gesture) {
            "SWIPE_FORWARD" -> {
                currentCardIndex = (currentCardIndex + 1) % TOTAL_CARDS
            }

            "SWIPE_BACK" -> {
                currentCardIndex = (currentCardIndex - 1 + TOTAL_CARDS) % TOTAL_CARDS
            }

            "TAP", "DOUBLE_TAP" -> {
                engine.glassesManager.refreshMetrics()
            }
        }
    }

    /**
     * Returns the structured two-corner HUD layout when Card 0 (Main Dashboard) is active,
     * or `null` when viewing full-screen cards (Notes, Notifications, AI Helper, Metrics).
     */
    fun getMainHudLayout(): MainHudLayout? {
        if (currentCardIndex != CARD_MAIN) return null
        return buildCurrentMainLayout()
    }

    override fun getDisplayPayload(): String {
        return when (currentCardIndex) {
            CARD_MAIN -> buildCurrentMainLayout().toMonospaceText()
            CARD_NOTES -> getNotesCard()
            CARD_NOTIFICATIONS -> getNotificationsCard()
            CARD_AI_HELPER -> getAiHelperCard()
            CARD_TRANSLATOR -> getTranslatorCard()
            CARD_TELEPROMPTER -> getTeleprompterCard()
            CARD_MEETINGS -> "MEETINGS\nYour meetings will appear here"
            CARD_METRICS -> getMetricsCard()
            else -> buildCurrentMainLayout().toMonospaceText()
        }
    }

    private fun buildCurrentMainLayout(): MainHudLayout {
        return DashboardPayloadBuilder.buildMainHudLayout(
            config = DashboardConfigRepository.currentConfig,
            nowMs = System.currentTimeMillis(),
            weatherInfo = WeatherRepository.currentWeatherInfo,
            calendarEvents = CalendarRepository.events.value,
            hasCalendarPermission = CalendarRepository.hasPermission.value,
            recentNotes = NotesRepository.recentNotes(5),
            notifications = NotificationRepository.notifications.value,
        )
    }

    /**
     * Card 1 — Notes Page:
     * Shows the last 5 recently added or modified notes.
     */
    private fun getNotesCard(): String =
        DashboardPayloadBuilder.buildNotesCard(NotesRepository.recentNotes(5))

    /**
     * Card 2 — Notifications Screen:
     * Displays all active alerts and messages (messages pinned first, newest on top).
     */
    private fun getNotificationsCard(): String =
        DashboardPayloadBuilder.buildNotificationsCard(NotificationRepository.notifications.value)

    /**
     * Card 3 — Dedicated AI Helper Page (immediately after Notifications):
     * Displays live voice listening, LLM thinking/streaming progress, or the latest AI response.
     */
    private fun getAiHelperCard(): String =
        DashboardPayloadBuilder.buildAiHelperCard(
            session = engine.glassesManager.aiHelperController.session.value,
            config = AiHelperRepository.config.value,
            activeConversation = AiHelperRepository.getActiveConversation(),
        )

    /**
     * Card 4 — Live Device Metrics Card (Glasses, Ring, Case, Signal, Weather).
     */
    private fun getMetricsCard(): String {
        val s = engine.glassesManager.status
        val glassesBatt = s.glassesBattery?.let { "$it%${if (s.isGlassesCharging) " (CHG)" else ""}" } ?: "--%"
        val ringLine = if (s.isRingConnected) {
            "Ring R1: Connected  Batt: ${s.ringBattery?.let { "$it%" } ?: "--%"}"
        } else {
            "Ring R1: Disconnected"
        }
        val caseLine = s.caseBattery?.let {
            "Case: $it%${if (s.isCaseCharging) " (CHG)" else ""}"
        }
        val signalLine = s.glassesSignalDbm?.let { "Signal: $it dBm" }
        val weatherLine = "Weather: ${WeatherRepository.weatherString}"

        return buildList {
            add("METRICS - ${s.displayModelLabel}")
            add("Glasses Batt: $glassesBatt")
            add(ringLine)
            if (caseLine != null) add(caseLine)
            if (signalLine != null) add(signalLine) else add(weatherLine)
        }.joinToString("\n")
    }

    private fun getTranslatorCard(): String {
        return engine.glassesManager.translatorPayload ?: "LIVE TRANSLATOR\nReady\n\nPress Start or Long-press."
    }

    fun getTeleprompterCard(): String {
        return engine.glassesManager.teleprompterPayload ?: "TELEPROMPTER\nOpen Teleprompter in phone app\nto load script and begin."
    }

    companion object {
        const val CARD_MAIN = 0
        const val CARD_NOTES = 1
        const val CARD_NOTIFICATIONS = 2
        const val CARD_AI_HELPER = 3
        const val CARD_TRANSLATOR = 4
        const val CARD_TELEPROMPTER = 5
        const val CARD_MEETINGS = 6
        const val CARD_METRICS = 7
        const val TOTAL_CARDS = 8
    }
}

/**
 * Pure formatting logic for the glasses HUD Dashboard pages so both the live glasses
 * renderer and unit tests exercise the exact same layout rules.
 */
object DashboardPayloadBuilder {
    private const val MAX_BODY_LINES = 4

    fun buildMainHudLayout(
        config: DashboardConfig,
        nowMs: Long,
        weatherInfo: WeatherInfo,
        calendarEvents: List<CalendarEventItem>,
        hasCalendarPermission: Boolean,
        recentNotes: List<NoteItem>,
        notifications: List<ActiveNotification>,
    ): MainHudLayout {
        val now = Date(nowMs)

        // 1. Top-Left Corner: Time and Date
        val topLeft = buildList {
            if (config.isEnabled(DashboardWidget.TIME)) {
                add(SimpleDateFormat("h:mm a", Locale.getDefault()).format(now))
            }
            if (config.isEnabled(DashboardWidget.DATE)) {
                add(SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now))
            }
        }

        // 2. Top-Right Corner: Temperature and Full Unabbreviated Weather Condition
        val topRight = buildList {
            if (config.isEnabled(DashboardWidget.WEATHER)) {
                val temp = weatherInfo.temperatureF?.let { "${it}F" } ?: "--F"
                add(temp)
                if (weatherInfo.condition.isNotBlank()) {
                    add(weatherInfo.condition)
                }
            }
        }

        // 3. Body: Alerts (ONLY when present!) + enabled widgets
        val body = mutableListOf<String>()

        // Alert selection rules:
        // - Alerts ONLY display when one appears (never show an empty placeholder).
        // - Message notifications ALWAYS automatically appear on the main dashboard.
        // - If multiple alerts appear, the newest one (messages prioritized first) is on top
        //   and the rest appear on the Notifications screen.
        val messagesSorted = notifications
            .filter { it.isMessage }
            .sortedByDescending { it.timestamp }
        val generalSorted = notifications
            .filterNot { it.isMessage }
            .sortedByDescending { it.timestamp }

        val topAlert: ActiveNotification? = when {
            messagesSorted.isNotEmpty() -> messagesSorted.first()
            config.isEnabled(DashboardWidget.NOTIFICATIONS) && generalSorted.isNotEmpty() -> generalSorted.first()
            else -> null
        }

        if (topAlert != null) {
            body += formatFeaturedAlertLines(topAlert)
            val remainingCount = (notifications.size - 1).coerceAtLeast(0)
            if (remainingCount > 0 && body.size < MAX_BODY_LINES) {
                body += "+$remainingCount more on Notifications"
            }
        }

        // Remaining enabled body widgets in user's customized order (Calendar, Notes)
        for (widget in config.activeWidgets) {
            if (body.size >= MAX_BODY_LINES) break
            when (widget) {
                DashboardWidget.CALENDAR -> {
                    if (hasCalendarPermission && calendarEvents.isNotEmpty()) {
                        body += "CAL: ${calendarEvents.first().hudLine(nowMs, maxChars = 34)}"
                    }
                }

                DashboardWidget.NOTES -> {
                    if (recentNotes.isNotEmpty()) {
                        body += "NOTE: ${recentNotes.first().hudLine(maxChars = 33)}"
                    }
                }

                else -> Unit
            }
        }

        if (topLeft.isEmpty() && topRight.isEmpty() && body.isEmpty()) {
            return MainHudLayout(
                topLeftLines = listOf("DAILY DRIVER"),
                topRightLines = emptyList(),
                bodyLines = listOf("Customize widgets in phone app"),
            )
        }

        return MainHudLayout(
            topLeftLines = topLeft,
            topRightLines = topRight,
            bodyLines = body.take(MAX_BODY_LINES),
        )
    }

    fun buildMainDashboard(
        config: DashboardConfig,
        nowMs: Long,
        weatherInfo: WeatherInfo,
        calendarEvents: List<CalendarEventItem>,
        hasCalendarPermission: Boolean,
        recentNotes: List<NoteItem>,
        notifications: List<ActiveNotification>,
    ): String = buildMainHudLayout(
        config = config,
        nowMs = nowMs,
        weatherInfo = weatherInfo,
        calendarEvents = calendarEvents,
        hasCalendarPermission = hasCalendarPermission,
        recentNotes = recentNotes,
        notifications = notifications,
    ).toMonospaceText()

    fun buildNotesCard(recentNotes: List<NoteItem>): String {
        val topFive = recentNotes.take(5)
        if (topFive.isEmpty()) {
            return "NOTES (RECENT)\nNo notes yet\nAdd notes in the Daily Driver app"
        }
        val lines = mutableListOf("NOTES (${topFive.size} RECENT)")
        topFive.forEachIndexed { idx, note ->
            lines += "${idx + 1}. ${note.hudLine(maxChars = 35)}"
        }
        return lines.joinToString("\n")
    }

    fun buildNotificationsCard(notifications: List<ActiveNotification>): String {
        if (notifications.isEmpty()) {
            return "NOTIFICATIONS\nNo active alerts"
        }

        val ordered = notifications.sortedWith(
            compareByDescending<ActiveNotification> { it.isMessage }
                .thenByDescending { it.timestamp },
        )
        val msgCount = ordered.count { it.isMessage }
        val header = if (msgCount > 0) {
            "NOTIFICATIONS  $msgCount MSG | ${ordered.size} TOTAL"
        } else {
            "NOTIFICATIONS (${ordered.size})"
        }

        val items = ordered.take(4).map { notif ->
            val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(notif.timestamp))
            val tag = if (notif.isMessage) "[MSG]" else "[${notif.appName.take(6)}]"
            val sender = notif.displayTitle.take(12)
            val preview = notif.shortPreview(22)
            "$tag $sender ($time): $preview"
        }

        return (listOf(header) + items).joinToString("\n")
    }

    fun buildAiHelperCard(
        session: AiSessionState,
        config: AiHelperConfig,
        activeConversation: AiConversation? = null,
    ): String {
        val modelLabel = when (config.selectedProvider) {
            AiProvider.OLLAMA -> config.ollama.selectedModel
            else -> config.selectedProvider.shortName
        }

        return when (session.phase) {
            AiSessionPhase.LISTENING ->
                AiHudFormatter.formatListening(session.activeAudioSource, session.liveTranscript)

            AiSessionPhase.THINKING ->
                AiHudFormatter.formatThinking(session.liveTranscript, modelLabel)

            AiSessionPhase.RESPONDING ->
                AiHudFormatter.formatStreamingPreview(session.streamingResponse, modelLabel)

            AiSessionPhase.SHOWING_RESPONSE -> {
                if (session.hudPages.isNotEmpty()) {
                    val idx = session.hudPageIndex.coerceIn(0, session.hudPages.lastIndex)
                    session.hudPages[idx]
                } else if (session.streamingResponse.isNotBlank()) {
                    AiHudFormatter.paginateResponse(session.streamingResponse, modelLabel).first()
                } else {
                    buildAiHelperReadyCard(config)
                }
            }

            AiSessionPhase.ERROR ->
                AiHudFormatter.formatError(session.errorMessage ?: "Unable to reach AI host.")

            AiSessionPhase.IDLE -> {
                if (session.hudPages.isNotEmpty()) {
                    val idx = session.hudPageIndex.coerceIn(0, session.hudPages.lastIndex)
                    session.hudPages[idx]
                } else {
                    val lastReply = activeConversation?.messages
                        ?.lastOrNull { it.role == AiMessageRole.ASSISTANT && !it.isError && it.content.isNotBlank() }
                    if (lastReply != null) {
                        val replyModel = activeConversation.modelName.ifBlank { modelLabel }
                        AiHudFormatter.paginateResponse(lastReply.content, replyModel).first()
                    } else {
                        buildAiHelperReadyCard(config)
                    }
                }
            }
        }
    }

    private fun buildAiHelperReadyCard(config: AiHelperConfig): String {
        val providerLine = when (config.selectedProvider) {
            AiProvider.OLLAMA -> if (config.ollama.isConfigured) {
                "Ollama · ${config.ollama.selectedModel}"
            } else {
                "Set Ollama IP in AI Helper > Providers"
            }
            else -> "${config.selectedProvider.displayName} (Coming soon)"
        }
        val triggerLine = if (config.selectedProvider == AiProvider.OLLAMA && config.ollama.wakeWordEnabled) {
            "Say \"${config.ollama.effectiveWakeWord}\" or triple-tap"
        } else {
            "Triple-tap glasses or ring to speak"
        }
        return buildString {
            appendLine("AI HELPER")
            appendLine(triggerLine)
            append(providerLine)
        }
    }

    private fun formatFeaturedAlertLines(notif: ActiveNotification): List<String> {
        val tag = if (notif.isMessage) "[MSG]" else "[${notif.appName.take(8)}]"
        val sender = notif.displayTitle.take(14)
        val preview = notif.shortPreview(56)
        val singleLine = "$tag $sender: $preview"
        if (singleLine.length <= 38) {
            return listOf(singleLine)
        }
        // Split cleanly into header line + body preview line for crisp readability
        return listOf(
            "$tag $sender",
            notif.shortPreview(38),
        )
    }
}
