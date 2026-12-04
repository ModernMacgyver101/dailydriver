package com.hardlinecoding.dailydriver

import com.hardlinecoding.dailydriver.data.HeadTiltCalibration
import com.hardlinecoding.dailydriver.data.HeadTiltTracker
import com.hardlinecoding.dailydriver.data.HeadTiltTransition
import com.hardlinecoding.dailydriver.data.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class HeadTiltCalibratorTest {

    private fun tiltedGravity(pitchDegrees: Double, rollDegrees: Double = 0.0): Vec3 {
        val p = pitchDegrees * PI / 180.0
        val r = rollDegrees * PI / 180.0
        // Simulate arbitrary rotated temple IMU frame (e.g. +12° static mounting slope)
        val mountedPitch = p + (12.0 * PI / 180.0)
        val x = sin(r).toFloat()
        val y = (sin(mountedPitch) * cos(r)).toFloat()
        val z = (cos(mountedPitch) * cos(r)).toFloat()
        return Vec3(x, y, z)
    }

    @Test
    fun calibratesLevelAndUpwardPitchRegardlessOfMountingSlope() {
        val levelSamples = listOf(
            tiltedGravity(0.0),
            tiltedGravity(0.2),
            tiltedGravity(-0.2),
        )
        val step1 = HeadTiltCalibration.fromLevelSamples(levelSamples)
        assertNotNull(step1)
        assertTrue(step1!!.isLevelCalibrated)
        assertFalse(step1.isFullyCalibrated)

        val upSamples = listOf(
            tiltedGravity(25.0),
            tiltedGravity(26.0),
            tiltedGravity(24.0),
        )
        val full = step1.withUpTiltSamples(upSamples)
        assertNotNull(full)
        assertTrue(full!!.isFullyCalibrated)

        // Level => ~0°
        assertEquals(0f, full.computePitchDegrees(tiltedGravity(0.0))!!, 0.5f)
        // Tilting UP 25° => +25°
        assertEquals(25f, full.computePitchDegrees(tiltedGravity(25.0))!!, 0.5f)
        // Looking DOWN 20° => -20° (does NOT falsely look positive!)
        assertEquals(-20f, full.computePitchDegrees(tiltedGravity(-20.0))!!, 0.5f)
        // Pure sideways head roll (30° roll at 0° pitch) => ~0° pitch!
        assertEquals(0f, full.computePitchDegrees(tiltedGravity(0.0, rollDegrees = 30.0))!!, 1.0f)
    }

    @Test
    fun rejectsInsufficientUpTiltDuringStepTwo() {
        val step1 = HeadTiltCalibration.fromLevelSamples(listOf(tiltedGravity(0.0)))!!
        val rejected = step1.withUpTiltSamples(listOf(tiltedGravity(2.0)))
        assertNull(rejected)
    }

    @Test
    fun wakesAndDismissesImmediatelyOnFirstSampleAt1HzG2StreamRate() {
        val step1 = HeadTiltCalibration.fromLevelSamples(listOf(tiltedGravity(0.0)))!!
        val cal = step1.withUpTiltSamples(listOf(tiltedGravity(25.0)))!!
        val tracker = HeadTiltTracker()

        // t=0s, t=1s: level (establishes ~1 Hz G2 stream cadence)
        val r0 = tracker.update(tiltedGravity(0.0), cal, targetAngleDegrees = 25, nowMs = 0L)!!
        assertFalse(r0.isTiltedUp)
        val r1 = tracker.update(tiltedGravity(1.0), cal, targetAngleDegrees = 25, nowMs = 1_000L)!!
        assertFalse(r1.isTiltedUp)

        // t=2s: FIRST sample at 26° wakes IMMEDIATELY (no 5-10s EMA ramp!)
        val r2 = tracker.update(tiltedGravity(26.0), cal, targetAngleDegrees = 25, nowMs = 2_000L)!!
        assertTrue(r2.isTiltedUp)
        assertEquals(HeadTiltTransition.WOKE_UP, r2.transition)
        assertEquals(26f, r2.pitchDegrees, 0.6f)

        // t=3s: stays awake inside 4° hysteresis deadband (25 - 4 = 21°)
        val r3 = tracker.update(tiltedGravity(22.5), cal, targetAngleDegrees = 25, nowMs = 3_000L)!!
        assertTrue(r3.isTiltedUp)
        assertEquals(HeadTiltTransition.NONE, r3.transition)

        // t=4s: FIRST sample back down to 10° dismisses IMMEDIATELY
        val r4 = tracker.update(tiltedGravity(10.0), cal, targetAngleDegrees = 25, nowMs = 4_000L)!!
        assertFalse(r4.isTiltedUp)
        assertEquals(HeadTiltTransition.TILTED_DOWN, r4.transition)
    }

    @Test
    fun ignoresHighGShockFramesWithoutFalseWake() {
        val step1 = HeadTiltCalibration.fromLevelSamples(listOf(tiltedGravity(0.0)))!!
        val cal = step1.withUpTiltSamples(listOf(tiltedGravity(25.0)))!!
        val tracker = HeadTiltTracker()

        tracker.update(tiltedGravity(0.0), cal, targetAngleDegrees = 25, nowMs = 0L)
        // Simulate a 1.8g jolt/shock while picking up glasses
        val shock = tiltedGravity(40.0) * 1.8f
        val rShock = tracker.update(shock, cal, targetAngleDegrees = 25, nowMs = 1_000L)!!
        assertFalse(rShock.isTiltedUp)
        assertEquals(HeadTiltTransition.NONE, rShock.transition)
    }

    @Test
    fun highRateStreamAppliesFastSmoothingAndShortDwell() {
        val step1 = HeadTiltCalibration.fromLevelSamples(listOf(tiltedGravity(0.0)))!!
        val cal = step1.withUpTiltSamples(listOf(tiltedGravity(25.0)))!!
        val tracker = HeadTiltTracker(
            fastStreamTauMs = 10f, // very fast convergence for deterministic test
            hysteresisDegrees = 4f,
            wakeDwellMs = 120L,
            dismissDwellMs = 180L,
        )

        // 10 Hz cadence (100ms apart)
        tracker.update(tiltedGravity(0.0), cal, targetAngleDegrees = 25, nowMs = 0L)
        tracker.update(tiltedGravity(0.0), cal, targetAngleDegrees = 25, nowMs = 100L)

        // First 26° sample starts 120ms dwell
        val r1 = tracker.update(tiltedGravity(26.0), cal, targetAngleDegrees = 25, nowMs = 200L)!!
        assertEquals(HeadTiltTransition.NONE, r1.transition)
        // 100ms later (< 120ms): still dwelling
        val r2 = tracker.update(tiltedGravity(26.0), cal, targetAngleDegrees = 25, nowMs = 300L)!!
        assertEquals(HeadTiltTransition.NONE, r2.transition)
        // 200ms later (>= 120ms): wakes!
        val r3 = tracker.update(tiltedGravity(26.0), cal, targetAngleDegrees = 25, nowMs = 400L)!!
        assertTrue(r3.isTiltedUp)
        assertEquals(HeadTiltTransition.WOKE_UP, r3.transition)
    }
}
