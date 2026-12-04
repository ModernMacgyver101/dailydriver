package com.hardlinecoding.dailydriver.data

import com.mentra.bluetoothsdk.DeviceModel
import java.util.Locale

/**
 * Hardware-accurate optical display positioning profiles for Even Realities glasses.
 *
 * - Even G2 (`G2SettingProto`): vertical height levels `0..12`, focal depth presets `0..2` (Near / Medium / Far).
 * - Even G1 (UART cmd `0x26`): vertical height levels `0..8`, focal depth levels `1..9`.
 */
enum class DisplayHardwareProfile(
    val displayName: String,
    val heightRange: IntRange,
    val defaultHeight: Int,
    val depthRange: IntRange,
    val defaultDepth: Int,
    val usesDiscreteDepthPresets: Boolean,
) {
    EVEN_G2(
        displayName = "Even G2",
        heightRange = 0..12,
        defaultHeight = 6,
        depthRange = 0..2,
        defaultDepth = 1,
        usesDiscreteDepthPresets = true,
    ),
    EVEN_G1(
        displayName = "Even G1",
        heightRange = 0..8,
        defaultHeight = 4,
        depthRange = 1..9,
        defaultDepth = 5,
        usesDiscreteDepthPresets = false,
    );

    fun clampHeight(value: Int): Int = value.coerceIn(heightRange)

    fun clampDepth(value: Int): Int = value.coerceIn(depthRange)

    /** Normalized height in [0f, 1f], where 0f is lowest and 1f is highest. */
    fun heightFraction(value: Int): Float {
        val span = (heightRange.last - heightRange.first).coerceAtLeast(1)
        return (clampHeight(value) - heightRange.first).toFloat() / span.toFloat()
    }

    /** Normalized distance/depth in [0f, 1f], where 0f is nearest and 1f is farthest. */
    fun depthFraction(value: Int): Float {
        val span = (depthRange.last - depthRange.first).coerceAtLeast(1)
        return (clampDepth(value) - depthRange.first).toFloat() / span.toFloat()
    }

    fun formatHeightLabel(value: Int): String {
        val clamped = clampHeight(value)
        return "$clamped / ${heightRange.last}"
    }

    fun formatDepthLabel(value: Int): String {
        val clamped = clampDepth(value)
        return when (this) {
            EVEN_G2 -> when (clamped) {
                0 -> "Near (~1.5m)"
                1 -> "Medium (~3.0m)"
                else -> "Far (~5.0m)"
            }
            EVEN_G1 -> {
                val meters = 1.0f + (clamped * 0.5f)
                val band = when {
                    clamped <= 3 -> "Near"
                    clamped <= 6 -> "Mid"
                    else -> "Far"
                }
                String.format(Locale.US, "%.1fm (%s · L%d)", meters, band, clamped)
            }
        }
    }

    fun formatDepthShortLabel(value: Int): String {
        val clamped = clampDepth(value)
        return when (this) {
            EVEN_G2 -> when (clamped) {
                0 -> "Near"
                1 -> "Medium"
                else -> "Far"
            }
            EVEN_G1 -> String.format(Locale.US, "%.1fm", 1.0f + (clamped * 0.5f))
        }
    }
}

/**
 * Controls how the user wakes and dismisses the glasses HUD.
 */
enum class DisplayDismissMode(
    val label: String,
    val description: String,
) {
    HEAD_TILT(
        label = "Head Tilt",
        description = "Tilt head up to show the HUD, look back down to dismiss.",
    ),
    TAP_AWAY(
        label = "Tap Away",
        description = "Tap the glasses temple or R1 ring to dismiss or wake the display.",
    ),
    BOTH(
        label = "Both",
        description = "Use either head tilt or a single tap to dismiss and wake the HUD.",
    );

    val allowsHeadTilt: Boolean
        get() = this == HEAD_TILT || this == BOTH

    val allowsTapAway: Boolean
        get() = this == TAP_AWAY || this == BOTH
}

data class DisplayComfortSettings(
    val g2Height: Int = DisplayHardwareProfile.EVEN_G2.defaultHeight,
    val g2Depth: Int = DisplayHardwareProfile.EVEN_G2.defaultDepth,
    val g1Height: Int = DisplayHardwareProfile.EVEN_G1.defaultHeight,
    val g1Depth: Int = DisplayHardwareProfile.EVEN_G1.defaultDepth,
    val headUpAngle: Int = DEFAULT_HEAD_UP_ANGLE,
    val screenTimeoutSeconds: Int = DEFAULT_SCREEN_TIMEOUT_SECONDS,
    val dismissMode: DisplayDismissMode = DisplayDismissMode.BOTH,
    val keepScreenOn: Boolean = false,
) {
    companion object {
        val HEAD_UP_ANGLE_RANGE: IntRange = 5..60
        const val DEFAULT_HEAD_UP_ANGLE: Int = 25

        val SCREEN_TIMEOUT_RANGE: IntRange = 5..60
        const val DEFAULT_SCREEN_TIMEOUT_SECONDS: Int = 15
        val SCREEN_TIMEOUT_PRESETS: List<Int> = listOf(5, 10, 15, 30, 60)
    }

    fun heightFor(profile: DisplayHardwareProfile): Int = when (profile) {
        DisplayHardwareProfile.EVEN_G2 -> profile.clampHeight(g2Height)
        DisplayHardwareProfile.EVEN_G1 -> profile.clampHeight(g1Height)
    }

    fun depthFor(profile: DisplayHardwareProfile): Int = when (profile) {
        DisplayHardwareProfile.EVEN_G2 -> profile.clampDepth(g2Depth)
        DisplayHardwareProfile.EVEN_G1 -> profile.clampDepth(g1Depth)
    }

    fun withHeight(profile: DisplayHardwareProfile, value: Int): DisplayComfortSettings = when (profile) {
        DisplayHardwareProfile.EVEN_G2 -> copy(g2Height = profile.clampHeight(value))
        DisplayHardwareProfile.EVEN_G1 -> copy(g1Height = profile.clampHeight(value))
    }

    fun withDepth(profile: DisplayHardwareProfile, value: Int): DisplayComfortSettings = when (profile) {
        DisplayHardwareProfile.EVEN_G2 -> copy(g2Depth = profile.clampDepth(value))
        DisplayHardwareProfile.EVEN_G1 -> copy(g1Depth = profile.clampDepth(value))
    }

    fun withHeadUpAngle(angle: Int): DisplayComfortSettings =
        copy(headUpAngle = angle.coerceIn(HEAD_UP_ANGLE_RANGE))

    fun withScreenTimeoutSeconds(seconds: Int): DisplayComfortSettings =
        copy(screenTimeoutSeconds = seconds.coerceIn(SCREEN_TIMEOUT_RANGE))

    fun withDismissMode(mode: DisplayDismissMode): DisplayComfortSettings =
        copy(dismissMode = mode)

    fun withKeepScreenOn(enabled: Boolean): DisplayComfortSettings =
        copy(keepScreenOn = enabled)

    fun formatScreenTimeoutLabel(): String = when {
        keepScreenOn -> "Always On"
        screenTimeoutSeconds >= 60 -> "1 min"
        else -> "${screenTimeoutSeconds}s"
    }

    fun resetFor(profile: DisplayHardwareProfile): DisplayComfortSettings = when (profile) {
        DisplayHardwareProfile.EVEN_G2 -> copy(
            g2Height = profile.defaultHeight,
            g2Depth = profile.defaultDepth,
            headUpAngle = DEFAULT_HEAD_UP_ANGLE,
        )
        DisplayHardwareProfile.EVEN_G1 -> copy(
            g1Height = profile.defaultHeight,
            g1Depth = profile.defaultDepth,
            headUpAngle = DEFAULT_HEAD_UP_ANGLE,
        )
    }

    fun isDefaultFor(profile: DisplayHardwareProfile): Boolean {
        return (heightFor(profile) == profile.defaultHeight) &&
            (depthFor(profile) == profile.defaultDepth) &&
            (headUpAngle == DEFAULT_HEAD_UP_ANGLE)
    }
}

fun resolveDisplayHardwareProfile(
    connectedModel: DeviceModel?,
    selectedPreference: GlassesModelPreference,
    lastConnectedModel: String?,
): DisplayHardwareProfile {
    if (connectedModel == DeviceModel.G1) return DisplayHardwareProfile.EVEN_G1
    if (connectedModel == DeviceModel.G2) return DisplayHardwareProfile.EVEN_G2
    return when (selectedPreference) {
        GlassesModelPreference.G1 -> DisplayHardwareProfile.EVEN_G1
        GlassesModelPreference.G2 -> DisplayHardwareProfile.EVEN_G2
        GlassesModelPreference.AUTO -> {
            if (lastConnectedModel?.contains("G1", ignoreCase = true) == true) {
                DisplayHardwareProfile.EVEN_G1
            } else {
                DisplayHardwareProfile.EVEN_G2
            }
        }
    }
}
