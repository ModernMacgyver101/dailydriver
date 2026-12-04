package com.hardlinecoding.dailydriver.data

import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val isMessage: Boolean,
    val category: String? = null,
) {
    val displayTitle: String
        get() = sender.ifBlank { appName }

    fun shortPreview(maxChars: Int = 34): String {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.length <= maxChars) return cleaned
        return cleaned.take(maxChars - 3).trimEnd() + "..."
    }
}

object NotificationRepository {
    private const val MAX_NOTIFICATIONS = 25

    private val MESSAGE_PACKAGES = setOf(
        // SMS / RCS
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.textra",
        "xyz.klinker.messenger",
        "com.moez.QKSMS",
        "org.thoughtcrime.securesms", // Signal
        // Instant messengers
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "com.facebook.orca",
        "com.facebook.mlite",
        "com.discord",
        "com.Slack",
        "com.microsoft.teams",
        "com.google.android.apps.dynamite", // Google Chat
        "com.instagram.android",
        "com.snapchat.android",
        "com.viber.voip",
        "jp.naver.line.android",
        "com.tencent.mm", // WeChat
        "com.kakao.talk",
        "com.groupme.android",
        "com.beeper.android",
        "im.vector.app", // Element
        "io.element.android.x",
        "com.skype.raider",
        "com.google.android.talk",
    )

    private val prioritizedComparator =
        compareByDescending<ActiveNotification> { it.isMessage }
            .thenByDescending { it.timestamp }

    private val _notifications = MutableStateFlow<List<ActiveNotification>>(emptyList())
    val notifications: StateFlow<List<ActiveNotification>> = _notifications.asStateFlow()

    private val entriesByKey = LinkedHashMap<String, ActiveNotification>()

    @Synchronized
    fun addOrUpdate(sbn: StatusBarNotification, context: Context? = null): ActiveNotification? {
        val parsed = parseNotification(sbn, context) ?: return null
        upsert(parsed)
        return parsed
    }

    @Synchronized
    fun upsert(notification: ActiveNotification) {
        entriesByKey[notification.key] = notification
        publishSorted()
    }

    @Synchronized
    fun syncActiveNotifications(sbns: Array<StatusBarNotification>?, context: Context? = null) {
        entriesByKey.clear()
        sbns?.forEach { sbn ->
            parseNotification(sbn, context)?.let { parsed ->
                entriesByKey[parsed.key] = parsed
            }
        }
        publishSorted()
    }

    @Synchronized
    fun removeByKey(key: String): Boolean {
        val removed = entriesByKey.remove(key) != null
        if (removed) {
            publishSorted()
        }
        return removed
    }

    @Synchronized
    fun clearAll() {
        if (entriesByKey.isNotEmpty()) {
            entriesByKey.clear()
            _notifications.value = emptyList()
        }
    }

    @Synchronized
    fun reapplyFilter() {
        publishSorted()
    }

    @Synchronized
    fun activePackageNames(): Set<String> = entriesByKey.values.mapTo(HashSet()) { it.packageName }

    fun isKnownMessagingPackage(packageName: String): Boolean = packageName in MESSAGE_PACKAGES

    fun messageCount(): Int = _notifications.value.count { it.isMessage }

    private fun publishSorted() {
        val allSorted = entriesByKey.values.sortedWith(prioritizedComparator)
        if (entriesByKey.size > MAX_NOTIFICATIONS * 2) {
            val keepKeys = allSorted.take(MAX_NOTIFICATIONS * 2).map { it.key }.toHashSet()
            entriesByKey.keys.retainAll(keepKeys)
        }
        val filtered = allSorted
            .filter { NotificationFilterRepository.isPackageAllowed(it.packageName) }
            .take(MAX_NOTIFICATIONS)
        _notifications.value = filtered
    }

    private fun parseNotification(
        sbn: StatusBarNotification,
        context: Context?,
    ): ActiveNotification? {
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null

        // Ignore own app notifications, ongoing foreground services, and group summary shells
        if (context != null && sbn.packageName == context.packageName) return null
        if (sbn.isOngoing) return null
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        val isMessage = isMessageNotification(sbn.packageName, notification, extras)

        val (extractedSender, extractedText) = extractMessagingContent(extras)
        val rawTitle = extractedSender
            .ifBlank { extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty() }
            .ifBlank { extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty() }
            .trim()

        val rawText = extractedText
            .ifBlank { extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty() }
            .ifBlank { extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty() }
            .ifBlank { extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty() }
            .trim()

        if (rawTitle.isBlank() && rawText.isBlank()) return null

        val appName = resolveAppName(sbn.packageName, context)
        val sender = rawTitle.ifBlank { appName }
        val cleanedText = rawText.replace(Regex("\\s+"), " ").trim()

        return ActiveNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            sender = sender,
            text = cleanedText.ifBlank { rawTitle },
            timestamp = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            isMessage = isMessage,
            category = notification.category,
        )
    }

    private fun isMessageNotification(
        packageName: String,
        notification: Notification,
        extras: Bundle,
    ): Boolean {
        if (notification.category == Notification.CATEGORY_MESSAGE) return true
        if (extras.containsKey(Notification.EXTRA_MESSAGES)) return true
        if (notification.actions?.any { it.remoteInputs?.isNotEmpty() == true } == true) return true
        if (packageName in MESSAGE_PACKAGES) return true
        return false
    }

    private fun extractMessagingContent(extras: Bundle): Pair<String, String> {
        val messages: Array<out Parcelable>? =
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)

        val lastMessage = messages?.lastOrNull() as? Bundle ?: return "" to ""
        val text = lastMessage.getCharSequence("text")?.toString().orEmpty().trim()
        val senderPerson =
            lastMessage.getParcelable("sender_person", android.app.Person::class.java)?.name?.toString()
        val sender = (senderPerson ?: lastMessage.getCharSequence("sender")?.toString()).orEmpty().trim()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty().trim()
        val combinedSender = when {
            conversationTitle.isNotBlank() && sender.isNotBlank() && !conversationTitle.equals(sender, ignoreCase = true) ->
                "$sender ($conversationTitle)"
            sender.isNotBlank() -> sender
            else -> conversationTitle
        }
        return combinedSender to text
    }

    private fun resolveAppName(packageName: String, context: Context?): String {
        if (context != null) {
            try {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(packageName, 0)
                val label = pm.getApplicationLabel(appInfo).toString().trim()
                if (label.isNotBlank()) return label
            } catch (_: Exception) {
                // Fall back to package suffix
            }
        }
        return packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
}
