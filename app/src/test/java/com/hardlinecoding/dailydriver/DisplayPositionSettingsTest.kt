package com.hardlinecoding.dailydriver

import com.hardlinecoding.dailydriver.data.DisplayComfortSettings
import com.hardlinecoding.dailydriver.data.DisplayDismissMode
import com.hardlinecoding.dailydriver.data.DisplayHardwareProfile
import com.hardlinecoding.dailydriver.data.GlassesModelPreference
import com.hardlinecoding.dailydriver.data.resolveDisplayHardwareProfile
import com.mentra.bluetoothsdk.DeviceModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayPositionSettingsTest {

    @Test
    fun clampsG2AndG1RangesIndependently() {
        var settings = DisplayComfortSettings()
        settings = settings.withHeight(DisplayHardwareProfile.EVEN_G2, 99)
        settings = settings.withDepth(DisplayHardwareProfile.EVEN_G2, -5)
        settings = settings.withHeight(DisplayHardwareProfile.EVEN_G1, -2)
        settings = settings.withDepth(DisplayHardwareProfile.EVEN_G1, 20)

        assertEquals(12, settings.heightFor(DisplayHardwareProfile.EVEN_G2))
        assertEquals(0, settings.depthFor(DisplayHardwareProfile.EVEN_G2))
        assertEquals(0, settings.heightFor(DisplayHardwareProfile.EVEN_G1))
        assertEquals(9, settings.depthFor(DisplayHardwareProfile.EVEN_G1))
    }

    @Test
    fun preservesOtherModelSettingsWhenResettingActiveModel() {
        val customized = DisplayComfortSettings(
            g2Height = 10,
            g2Depth = 2,
            g1Height = 7,
            g1Depth = 8,
            headUpAngle = 45,
        )

        val resetG2 = customized.resetFor(DisplayHardwareProfile.EVEN_G2)
        assertTrue(resetG2.isDefaultFor(DisplayHardwareProfile.EVEN_G2))
        assertFalse(resetG2.isDefaultFor(DisplayHardwareProfile.EVEN_G1))
        assertEquals(7, resetG2.heightFor(DisplayHardwareProfile.EVEN_G1))
        assertEquals(8, resetG2.depthFor(DisplayHardwareProfile.EVEN_G1))
    }

    @Test
    fun resolvesHardwareProfileFromConnectedModelAndFallbackPreference() {
        assertEquals(
            DisplayHardwareProfile.EVEN_G1,
            resolveDisplayHardwareProfile(DeviceModel.G1, GlassesModelPreference.G2, null),
        )
        assertEquals(
            DisplayHardwareProfile.EVEN_G2,
            resolveDisplayHardwareProfile(DeviceModel.G2, GlassesModelPreference.G1, null),
        )
        assertEquals(
            DisplayHardwareProfile.EVEN_G1,
            resolveDisplayHardwareProfile(null, GlassesModelPreference.G1, "Even Realities G2"),
        )
        assertEquals(
            DisplayHardwareProfile.EVEN_G1,
            resolveDisplayHardwareProfile(null, GlassesModelPreference.AUTO, "Even Realities G1"),
        )
        assertEquals(
            DisplayHardwareProfile.EVEN_G2,
            resolveDisplayHardwareProfile(null, GlassesModelPreference.AUTO, null),
        )
    }

    @Test
    fun formatsG2AndG1DistanceLabelsAndFractions() {
        assertEquals("Near (~1.5m)", DisplayHardwareProfile.EVEN_G2.formatDepthLabel(0))
        assertEquals("Medium (~3.0m)", DisplayHardwareProfile.EVEN_G2.formatDepthLabel(1))
        assertEquals("Far (~5.0m)", DisplayHardwareProfile.EVEN_G2.formatDepthLabel(2))
        assertEquals("3.5m (Mid · L5)", DisplayHardwareProfile.EVEN_G1.formatDepthLabel(5))
        assertEquals(0f, DisplayHardwareProfile.EVEN_G1.heightFraction(0), 0.001f)
        assertEquals(1f, DisplayHardwareProfile.EVEN_G1.heightFraction(8), 0.001f)
        assertEquals(0.5f, DisplayHardwareProfile.EVEN_G2.heightFraction(6), 0.001f)
    }

    @Test
    fun clampsScreenTimeoutAndFormatsKeepScreenOnState() {
        val base = DisplayComfortSettings()
        assertEquals(5, base.withScreenTimeoutSeconds(1).screenTimeoutSeconds)
        assertEquals(60, base.withScreenTimeoutSeconds(300).screenTimeoutSeconds)
        assertEquals("15s", base.withScreenTimeoutSeconds(15).formatScreenTimeoutLabel())
        assertEquals("1 min", base.withScreenTimeoutSeconds(60).formatScreenTimeoutLabel())
        assertEquals("Always On", base.withKeepScreenOn(true).formatScreenTimeoutLabel())
    }

    @Test
    fun dismissModeFlagsMatchHeadTiltAndTapAwayPreferences() {
        assertTrue(DisplayDismissMode.HEAD_TILT.allowsHeadTilt)
        assertFalse(DisplayDismissMode.HEAD_TILT.allowsTapAway)

        assertFalse(DisplayDismissMode.TAP_AWAY.allowsHeadTilt)
        assertTrue(DisplayDismissMode.TAP_AWAY.allowsTapAway)

        assertTrue(DisplayDismissMode.BOTH.allowsHeadTilt)
        assertTrue(DisplayDismissMode.BOTH.allowsTapAway)

        val updated = DisplayComfortSettings().withDismissMode(DisplayDismissMode.TAP_AWAY)
        assertEquals(DisplayDismissMode.TAP_AWAY, updated.dismissMode)
    }
}
