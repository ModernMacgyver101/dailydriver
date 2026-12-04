package com.hardlinecoding.dailydriver

import com.hardlinecoding.dailydriver.data.ActiveNotification
import com.hardlinecoding.dailydriver.data.CalendarEventItem
import com.hardlinecoding.dailydriver.data.DashboardConfig
import com.hardlinecoding.dailydriver.data.DashboardWidget
import com.hardlinecoding.dailydriver.data.NoteItem
import com.hardlinecoding.dailydriver.data.NotesRepository
import com.hardlinecoding.dailydriver.data.WeatherInfo
import com.hardlinecoding.dailydriver.data.WeatherRepository
import com.hardlinecoding.dailydriver.engine.apps.DashboardPayloadBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardAndNotesTest {

    @Test
    fun weatherConditionsAreNeverAbbreviated() {
        assertEquals("Clear", WeatherRepository.weatherCodeToLabel(0))
        assertEquals("Mostly Clear", WeatherRepository.weatherCodeToLabel(1))
        assertEquals("Partly Cloudy", WeatherRepository.weatherCodeToLabel(2))
        assertEquals("Cloudy", WeatherRepository.weatherCodeToLabel(3))
        assertEquals("Foggy", WeatherRepository.weatherCodeToLabel(45))
        assertEquals("Light Drizzle", WeatherRepository.weatherCodeToLabel(51))
        assertEquals("Light Rain", WeatherRepository.weatherCodeToLabel(61))
        assertEquals("Rain Showers", WeatherRepository.weatherCodeToLabel(80))
        assertEquals("Thunderstorm", WeatherRepository.weatherCodeToLabel(95))

        val allCodes = listOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)
        allCodes.forEach { code ->
            val label = WeatherRepository.weatherCodeToLabel(code)
            assertFalse("Code $code should not use abbreviated PtCld", label.contains("PtCld"))
            assertTrue("Code $code should have a full label", label.length >= 4)
        }
    }

    @Test
    fun dashboardConfigSupportsTogglingReorderingAndSerialization() {
        val defaultConfig = DashboardConfig.default()
        assertEquals(DashboardWidget.entries.size, defaultConfig.activeWidgets.size)

        val customized = defaultConfig
            .setWidgetEnabled(DashboardWidget.DATE, false)
            .moveWidget(DashboardWidget.NOTES, -2)

        assertFalse(customized.isEnabled(DashboardWidget.DATE))
        assertFalse(customized.activeWidgets.contains(DashboardWidget.DATE))
        assertEquals(3, customized.normalizedOrder.indexOf(DashboardWidget.NOTES))

        val restored = DashboardConfig.deserialize(
            orderRaw = customized.serializeOrder(),
            enabledRaw = customized.serializeEnabled(),
        )
        assertEquals(customized.normalizedOrder, restored.normalizedOrder)
        assertEquals(customized.enabledWidgets, restored.enabledWidgets)

        val emptyEnabled = DashboardConfig.deserialize(
            orderRaw = defaultConfig.serializeOrder(),
            enabledRaw = "",
        )
        assertTrue(emptyEnabled.activeWidgets.isEmpty())
    }

    @Test
    fun notesRepositoryReturnsLastFiveRecentlyAddedOrModifiedNotes() {
        NotesRepository.resetForTesting()
        val added = (1..7).map { idx ->
            NotesRepository.addNote(
                title = "Note $idx",
                body = "Body $idx",
                nowMs = idx * 1_000L,
            )
        }

        val recentBeforeEdit = NotesRepository.recentNotes(5)
        assertEquals(listOf("Note 7", "Note 6", "Note 5", "Note 4", "Note 3"), recentBeforeEdit.map { it.title })

        NotesRepository.updateNote(
            id = added[1].id,
            title = "Note 2 Edited",
            body = "Updated content",
            nowMs = 20_000L,
        )
        val recentAfterEdit = NotesRepository.recentNotes(5)
        assertEquals(5, recentAfterEdit.size)
        assertEquals(
            listOf("Note 2 Edited", "Note 7", "Note 6", "Note 5", "Note 4"),
            recentAfterEdit.map { it.title },
        )

        NotesRepository.deleteNote(added[6].id)
        val recentAfterDelete = NotesRepository.recentNotes(5)
        assertEquals(
            listOf("Note 2 Edited", "Note 6", "Note 5", "Note 4", "Note 3"),
            recentAfterDelete.map { it.title },
        )
    }

    @Test
    fun hudPlacesTimeAndDateTopLeftWeatherAndTempTopRightAndHidesAlertsWhenEmpty() {
        val nowMs = 1_764_800_000_000L
        val layout = DashboardPayloadBuilder.buildMainHudLayout(
            config = DashboardConfig.default(),
            nowMs = nowMs,
            weatherInfo = WeatherInfo(temperatureF = 72, condition = "Partly Cloudy"),
            calendarEvents = emptyList(),
            hasCalendarPermission = true,
            recentNotes = emptyList(),
            notifications = emptyList(),
        )

        // Top-left corner: Time (line 0) and Date (line 1)
        assertEquals(2, layout.topLeftLines.size)
        assertTrue(layout.topLeftLines[0].contains(":"))

        // Top-right corner: Temperature (line 0) and full unabbreviated Weather (line 1)
        assertEquals(listOf("72F", "Partly Cloudy"), layout.topRightLines)

        // Alerts must NOT display when none exist
        assertTrue("Body should have no empty alert placeholder", layout.bodyLines.isEmpty())
    }

    @Test
    fun hudShowsOnlyNewestAlertOnTopAndRoutesRestToNotificationsScreen() {
        val nowMs = 1_764_800_000_000L
        val olderAlert = ActiveNotification(
            key = "a1",
            packageName = "com.example.shop",
            appName = "Shop",
            sender = "Order",
            text = "Package shipped",
            timestamp = nowMs - 60_000L,
            isMessage = false,
        )
        val newerAlert = ActiveNotification(
            key = "a2",
            packageName = "com.example.news",
            appName = "News",
            sender = "Breaking",
            text = "Rain advisory tonight",
            timestamp = nowMs,
            isMessage = false,
        )

        val layout = DashboardPayloadBuilder.buildMainHudLayout(
            config = DashboardConfig.default(),
            nowMs = nowMs,
            weatherInfo = WeatherInfo(temperatureF = 68, condition = "Cloudy"),
            calendarEvents = emptyList(),
            hasCalendarPermission = true,
            recentNotes = emptyList(),
            notifications = listOf(olderAlert, newerAlert),
        )

        val bodyText = layout.bodyLines.joinToString("\n")
        assertTrue("Newest alert should be on top", bodyText.contains("Rain advisory tonight"))
        assertFalse("Older alert should not clutter main dashboard", bodyText.contains("Package shipped"))
        assertTrue("Should indicate remaining alert is on Notifications screen", bodyText.contains("+1 more on Notifications"))

        val notifCard = DashboardPayloadBuilder.buildNotificationsCard(listOf(olderAlert, newerAlert))
        assertTrue("Notifications screen must show both alerts", notifCard.contains("Rain advisory tonight") && notifCard.contains("Package shipped"))
    }

    @Test
    fun messageNotificationAutomaticallyAppearsOnMainDashboardEvenIfGeneralAlertsDisabled() {
        val nowMs = 1_764_800_000_000L
        val configWithoutGeneralAlerts = DashboardConfig.default()
            .setWidgetEnabled(DashboardWidget.NOTIFICATIONS, false)

        val generalAlert = ActiveNotification(
            key = "g1",
            packageName = "com.example.promo",
            appName = "Store",
            sender = "Sale",
            text = "20% off today",
            timestamp = nowMs + 5_000L,
            isMessage = false,
        )
        val messageAlert = ActiveNotification(
            key = "m1",
            packageName = "com.google.android.apps.messaging",
            appName = "Messages",
            sender = "Alex",
            text = "Meet at 5?",
            timestamp = nowMs,
            isMessage = true,
        )

        val event = CalendarEventItem(
            id = 1L,
            title = "Design Review",
            startTimeMs = nowMs + 1_800_000L,
            endTimeMs = nowMs + 3_600_000L,
            isAllDay = false,
        )
        val note = NoteItem(
            id = "n1",
            title = "Groceries",
            body = "Coffee beans",
            createdAtMs = nowMs - 1_000L,
            updatedAtMs = nowMs,
        )

        val layout = DashboardPayloadBuilder.buildMainHudLayout(
            config = configWithoutGeneralAlerts,
            nowMs = nowMs,
            weatherInfo = WeatherInfo(temperatureF = 72, condition = "Partly Cloudy"),
            calendarEvents = listOf(event),
            hasCalendarPermission = true,
            recentNotes = listOf(note),
            notifications = listOf(generalAlert, messageAlert),
        )

        val bodyText = layout.bodyLines.joinToString("\n")
        assertTrue("Message must automatically appear on top of main dashboard", layout.bodyLines.first().contains("[MSG] Alex"))
        assertTrue(bodyText.contains("Meet at 5?"))
        assertTrue(bodyText.contains("+1 more on Notifications"))
        assertTrue(bodyText.contains("Design Review"))
        assertTrue(bodyText.contains("Groceries"))
    }

    @Test
    fun notesDashboardPageShowsUpToFiveRecentNotes() {
        val notes = (1..7).map { idx ->
            NoteItem(
                id = "id-$idx",
                title = "Task $idx",
                body = "Detail $idx",
                createdAtMs = idx * 100L,
                updatedAtMs = idx * 100L,
            )
        }

        val card = DashboardPayloadBuilder.buildNotesCard(notes)
        val lines = card.lines()
        assertEquals("NOTES (5 RECENT)", lines.first())
        assertEquals(6, lines.size)
        assertTrue(lines[1].startsWith("1. Task 1"))
        assertTrue(lines[5].startsWith("5. Task 5"))
        assertFalse(card.contains("Task 6"))
    }
}
