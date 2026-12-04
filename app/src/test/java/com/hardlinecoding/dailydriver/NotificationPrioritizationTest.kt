package com.hardlinecoding.dailydriver

import com.hardlinecoding.dailydriver.data.ActiveNotification
import com.hardlinecoding.dailydriver.data.NotificationFilterRepository
import com.hardlinecoding.dailydriver.data.NotificationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NotificationPrioritizationTest {

    @Before
    fun setUp() {
        NotificationFilterRepository.resetForTesting()
        NotificationRepository.clearAll()
    }

    @Test
    fun messageNotificationsArePrioritizedAboveNewerGeneralNotifications() {
        NotificationRepository.upsert(
            ActiveNotification(
                key = "news-1",
                packageName = "com.example.news",
                appName = "News",
                sender = "Breaking",
                text = "Latest headline",
                timestamp = 5_000L,
                isMessage = false,
            ),
        )
        NotificationRepository.upsert(
            ActiveNotification(
                key = "msg-old",
                packageName = "com.google.android.apps.messaging",
                appName = "Messages",
                sender = "Alex",
                text = "On my way!",
                timestamp = 2_000L,
                isMessage = true,
            ),
        )
        NotificationRepository.upsert(
            ActiveNotification(
                key = "msg-new",
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                sender = "Sam",
                text = "See you at 7",
                timestamp = 4_000L,
                isMessage = true,
            ),
        )
        NotificationRepository.upsert(
            ActiveNotification(
                key = "cal-1",
                packageName = "com.google.android.calendar",
                appName = "Calendar",
                sender = "Standup",
                text = "Starts in 10 min",
                timestamp = 6_000L,
                isMessage = false,
            ),
        )

        val ordered = NotificationRepository.notifications.value
        assertEquals(4, ordered.size)
        assertEquals(2, NotificationRepository.messageCount())
        // Messages first (newest message first), then general notifications (newest first)
        assertEquals(listOf("msg-new", "msg-old", "cal-1", "news-1"), ordered.map { it.key })
    }

    @Test
    fun updatingExistingKeyDeduplicatesAndRemoveClearsEntry() {
        NotificationRepository.upsert(
            ActiveNotification(
                key = "chat-1",
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                sender = "Alex",
                text = "First message",
                timestamp = 1_000L,
                isMessage = true,
            ),
        )
        NotificationRepository.upsert(
            ActiveNotification(
                key = "chat-1",
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                sender = "Alex",
                text = "Updated message",
                timestamp = 2_000L,
                isMessage = true,
            ),
        )

        val current = NotificationRepository.notifications.value
        assertEquals(1, current.size)
        assertEquals("Updated message", current.first().text)

        assertTrue(NotificationRepository.removeByKey("chat-1"))
        assertFalse(NotificationRepository.removeByKey("chat-1"))
        assertTrue(NotificationRepository.notifications.value.isEmpty())
    }

    @Test
    fun appNotificationFilterMutesRestoresAndSupportsAllowlistPresets() {
        NotificationRepository.upsert(
            ActiveNotification(
                key = "msg-1",
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                sender = "Sam",
                text = "Hey there",
                timestamp = 1_000L,
                isMessage = true,
            ),
        )
        NotificationRepository.upsert(
            ActiveNotification(
                key = "promo-1",
                packageName = "com.example.shop",
                appName = "Shop",
                sender = "Promo",
                text = "Flash sale",
                timestamp = 2_000L,
                isMessage = false,
            ),
        )

        // Default allows all
        assertEquals(2, NotificationRepository.notifications.value.size)

        // Muting a single app hides its notifications immediately
        NotificationFilterRepository.setPackageAllowed("com.example.shop", false)
        NotificationRepository.reapplyFilter()
        assertEquals(listOf("msg-1"), NotificationRepository.notifications.value.map { it.key })
        assertFalse(NotificationFilterRepository.isPackageAllowed("com.example.shop"))
        assertTrue(NotificationFilterRepository.isPackageAllowed("com.whatsapp"))

        // Re-enabling restores active notifications from that app
        NotificationFilterRepository.setPackageAllowed("com.example.shop", true)
        NotificationRepository.reapplyFilter()
        assertEquals(2, NotificationRepository.notifications.value.size)

        // Mute All hides everything, then selectively enabling one app shows only that app
        NotificationFilterRepository.allowNone()
        NotificationRepository.reapplyFilter()
        assertTrue(NotificationRepository.notifications.value.isEmpty())

        NotificationFilterRepository.setPackageAllowed("com.whatsapp", true)
        NotificationRepository.reapplyFilter()
        assertEquals(listOf("msg-1"), NotificationRepository.notifications.value.map { it.key })

        // Allow Only preset restricts strictly to selected packages
        NotificationFilterRepository.allowOnly(setOf("com.example.shop"))
        NotificationRepository.reapplyFilter()
        assertEquals(listOf("promo-1"), NotificationRepository.notifications.value.map { it.key })
    }
}
