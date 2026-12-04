package com.hardlinecoding.dailydriver.engine

interface MiniApp {
    val appId: String
    val appName: String
    val icon: String // Emoji or base64 tiny bitmap for the dashboard menu
    val requiredPermissions: List<String>

    // Lifecycle
    fun onStart()
    fun onStop()

    // Hardware Interrupts
    fun onGesture(gesture: String) // e.g., "SWIPE_FORWARD", "SWIPE_BACK", "TAP"

    // Render Pipeline
    fun getDisplayPayload(): String
}
