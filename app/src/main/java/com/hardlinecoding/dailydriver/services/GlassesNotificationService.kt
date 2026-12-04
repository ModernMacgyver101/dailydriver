package com.hardlinecoding.dailydriver.services

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.NotificationFilterRepository
import com.hardlinecoding.dailydriver.data.NotificationRepository
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp

class GlassesNotificationService : NotificationListenerService() {
    companion object {
        private const val TAG = "GlassesNotifService"
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationFilterRepository.init(applicationContext)
        Log.d(TAG, "NotificationListener connected; syncing active notifications...")
        val active = runCatching { activeNotifications }.getOrNull()
        NotificationRepository.syncActiveNotifications(active, applicationContext)
        GlassesManager.instance?.let { manager ->
            if (manager.miniAppEngine.activeApp?.appId == "system.dashboard") {
                manager.miniAppEngine.refreshDisplay(resetAutoHide = false)
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        NotificationFilterRepository.init(applicationContext)
        val parsed = NotificationRepository.addOrUpdate(sbn, applicationContext) ?: return

        if (!NotificationFilterRepository.isPackageAllowed(parsed.packageName)) {
            Log.d(TAG, "Filtered notification from muted app: ${parsed.appName} (${parsed.packageName})")
            return
        }

        val manager = GlassesManager.instance ?: return
        if (!manager.status.isGlassesConnected) return

        if (parsed.isMessage) {
            // Message notifications automatically appear on the Main Dashboard
            Log.d(TAG, "Auto-displaying message on Main Dashboard: ${parsed.displayTitle} (${parsed.appName})")
            manager.miniAppEngine.selectDashboardCard(
                index = DashboardApp.CARD_MAIN,
                pushToGlasses = true,
            )
            return
        }

        // General alerts: newest appears on top on Main Dashboard when active (rest live on Notifications screen)
        Log.d(TAG, "Alert received (${parsed.appName}): ${parsed.displayTitle}")
        if (manager.miniAppEngine.activeApp?.appId == "system.dashboard") {
            manager.miniAppEngine.refreshDisplay(resetAutoHide = true)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (NotificationRepository.removeByKey(sbn.key)) {
            val manager = GlassesManager.instance ?: return
            if (manager.miniAppEngine.activeApp?.appId == "system.dashboard" &&
                (manager.status.isDisplayAwake || manager.status.displayComfort.keepScreenOn)
            ) {
                manager.miniAppEngine.refreshDisplay(resetAutoHide = false)
            }
        }
    }
}
