package com.hardlinecoding.dailydriver.engine

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hardlinecoding.dailydriver.data.GestureSource
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp

class MiniAppEngine(
    val glassesManager: GlassesManager,
    val context: Context? = null,
) {
    private val installedApps = linkedMapOf<String, MiniApp>()

    var activeApp by mutableStateOf<MiniApp?>(null)
        private set

    var installedAppsList by mutableStateOf<List<MiniApp>>(emptyList())
        private set

    var displayRevision by mutableIntStateOf(0)
        private set

    // The default system launcher
    private val dashboardApp = DashboardApp(this)

    val dashboardCardIndex: Int
        get() = dashboardApp.currentCardIndex

    val dashboardCardTitle: String
        get() = dashboardApp.cardTitle()

    val dashboardCardCount: Int
        get() = DashboardApp.TOTAL_CARDS

    init {
        registerApp(dashboardApp)
        activeApp = dashboardApp
        dashboardApp.onStart()
    }

    fun selectDashboardCard(index: Int, pushToGlasses: Boolean = true) {
        if (activeApp?.appId != dashboardApp.appId) {
            activeApp?.onStop()
            activeApp = dashboardApp
        }
        dashboardApp.selectCard(index)
        if (pushToGlasses) {
            refreshDisplay()
        } else {
            displayRevision++
        }
    }

    fun registerApp(app: MiniApp) {
        installedApps[app.appId] = app
        installedAppsList = installedApps.values.toList()
    }

    fun unregisterApp(appId: String) {
        if (appId != dashboardApp.appId) {
            installedApps.remove(appId)
            installedAppsList = installedApps.values.toList()
            if (activeApp?.appId == appId) {
                closeCurrentApp()
            }
        }
    }

    fun getInstalledApps(): List<MiniApp> = installedApps.values.toList()

    fun launchApp(appId: String) {
        activeApp?.onStop()
        activeApp = installedApps[appId] ?: dashboardApp
        activeApp?.onStart()
        refreshDisplay()
    }

    fun closeCurrentApp() {
        launchApp(dashboardApp.appId)
    }

    fun handleHardwareGesture(
        gesture: String,
        source: GestureSource = GestureSource.GLASSES_TEMPLE,
    ): String {
        Log.d(
            "MiniAppEngine",
            "Hardware Gesture received: $gesture (source=${source.label}). Active app: ${activeApp?.appName}",
        )
        val status = glassesManager.status
        val dismissMode = status.displayComfort.dismissMode

        // 1. Global Intercepts (Takes priority over active app, even if HUD is asleep)
        if (gesture == "LONG_PRESS" && status.isDisplayAwake) {
            if (activeApp?.appId == dashboardApp.appId && dashboardCardIndex == DashboardApp.CARD_TRANSLATOR) {
                val state = glassesManager.translatorState
                if (state == "LISTENING") {
                    glassesManager.translatorController.stopListening()
                    return "Stopped Translator"
                } else if (state == "THINKING") {
                    glassesManager.translatorController.cancel()
                    return "Cancelled Translator"
                } else {
                    glassesManager.translatorController.startTranslation()
                    return "Started Translator"
                }
            }
            return glassesManager.aiHelperController.activateFromLongPress(source)
        }

        // 1b. Active AI Helper session intercepts:
        // - Always intercept while actively listening, thinking, or streaming a response.
        // - When showing a response or error, only intercept while viewing the AI Helper dashboard card
        //   (and return null at page boundaries so swiping naturally advances to Metrics/Notifications).
        val aiController = glassesManager.aiHelperController
        val isOnAiHelperCard = activeApp?.appId == dashboardApp.appId &&
            dashboardApp.currentCardIndex == DashboardApp.CARD_AI_HELPER
        if (aiController.session.value.isBusy || (aiController.isHudActive && isOnAiHelperCard)) {
            aiController.handleHudGesture(gesture)?.let { handled ->
                return handled
            }
        }

        // 2. Wake / Tap-Away interaction handling when glasses are connected & ready
        if (status.isGlassesReady) {
            if (!status.isDisplayAwake) {
                // Display is currently hidden:
                // - R1 Ring swipes, taps, and holds always wake the HUD intentionally.
                // - Glasses temple swipes/holds always wake; temple taps follow Tap Away setting.
                val canWakeWithGesture = when {
                    source.isFromRing -> true
                    gesture == "TAP" || gesture == "DOUBLE_TAP" -> dismissMode.allowsTapAway
                    gesture == "SWIPE_FORWARD" || gesture == "SWIPE_BACK" || gesture == "LONG_PRESS" -> true
                    else -> false
                }
                if (canWakeWithGesture) {
                    glassesManager.wakeDisplay()
                    return "Woke HUD (${dashboardCardTitle})"
                }
                return "Ignored (HUD asleep)"
            } else if (gesture == "TAP" && dismissMode.allowsTapAway && activeApp?.appId == dashboardApp.appId) {
                // Single tap dismisses the active Dashboard HUD when Tap Away is enabled
                glassesManager.hideDisplay(reason = if (source.isFromRing) "r1_tap_away" else "tap_away")
                return "Dismissed HUD"
            }
        }

        if (gesture == "TRIPLE_TAP") {
            closeCurrentApp() // Return to Dashboard Main
            return "Returned to Dashboard"
        }

        // 3. Route to Active App
        val prevCard = dashboardApp.currentCardIndex
        activeApp?.onGesture(gesture)
        refreshDisplay()

        return when {
            activeApp?.appId == dashboardApp.appId && dashboardApp.currentCardIndex != prevCard ->
                "Switched HUD → ${dashboardApp.cardTitle()}"
            gesture == "DOUBLE_TAP" || gesture == "TAP" ->
                "Refreshed ${activeApp?.appName ?: "HUD"}"
            else -> "Handled by ${activeApp?.appName ?: "HUD"}"
        }
    }

    fun currentMainHudLayout(): com.hardlinecoding.dailydriver.engine.apps.MainHudLayout? {
        return if (activeApp?.appId == dashboardApp.appId) {
            dashboardApp.getMainHudLayout()
        } else {
            null
        }
    }

    fun currentDisplayPayload(): String {
        return activeApp?.getDisplayPayload() ?: "Daily Driver"
    }

    fun refreshDisplay(resetAutoHide: Boolean = true, force: Boolean = false) {
        val layout = currentMainHudLayout()
        displayRevision++
        if (layout != null) {
            glassesManager.pushHudLayout(layout, force = force, resetAutoHide = resetAutoHide)
        } else {
            val payload = currentDisplayPayload()
            glassesManager.pushToDisplay(payload, force = force, resetAutoHide = resetAutoHide)
        }
    }
}
