package com.hardlinecoding.dailydriver

import com.hardlinecoding.dailydriver.data.G2RawEventRescue
import com.hardlinecoding.dailydriver.data.GestureSource
import com.hardlinecoding.dailydriver.data.HealthMetricsCalculator
import com.hardlinecoding.dailydriver.data.HealthRepository
import com.hardlinecoding.dailydriver.data.R1BiometricsPacketParser
import com.hardlinecoding.dailydriver.data.RingBiometricsSchedulePolicy
import com.hardlinecoding.dailydriver.data.RingBiometricsState
import com.hardlinecoding.dailydriver.data.RingGestureRecognizer
import com.hardlinecoding.dailydriver.data.RingGestureType
import com.hardlinecoding.dailydriver.data.ScheduledBiometricAction
import com.hardlinecoding.dailydriver.data.VitalType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RingGestureAndHealthTest {

    @Test
    fun recognizesDirectR1SwipesTapsAndHold() {
        val recognizer = RingGestureRecognizer()

        val swipeUp = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "swipe_up",
            isSwipe = true,
            timestampMs = 1_000L,
        )
        assertNotNull(swipeUp)
        assertEquals(RingGestureType.SWIPE_UP, swipeUp!!.type)
        assertEquals("SWIPE_FORWARD", swipeUp.type.engineAction)
        assertEquals(GestureSource.R1_RING_DIRECT, swipeUp.source)
        assertTrue(swipeUp.source.isFromRing)

        val swipeDown = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "swipe_down",
            isSwipe = true,
            timestampMs = 1_500L,
        )
        assertNotNull(swipeDown)
        assertEquals(RingGestureType.SWIPE_DOWN, swipeDown!!.type)
        assertEquals("SWIPE_BACK", swipeDown.type.engineAction)

        val singleTap = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "single_tap",
            isSwipe = false,
            timestampMs = 2_000L,
        )
        assertEquals(RingGestureType.SINGLE_TAP, singleTap!!.type)
        assertEquals("TAP", singleTap.type.engineAction)

        val doubleTap = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "double_tap",
            isSwipe = false,
            timestampMs = 2_600L,
        )
        assertEquals(RingGestureType.DOUBLE_TAP, doubleTap!!.type)
        assertEquals("DOUBLE_TAP", doubleTap.type.engineAction)

        val hold = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "hold",
            isSwipe = false,
            timestampMs = 3_500L,
        )
        assertEquals(RingGestureType.HOLD, hold!!.type)
        assertEquals("LONG_PRESS", hold.type.engineAction)
    }

    @Test
    fun recognizesG2RelayedR1RingEventsAndDeduplicatesDualPaths() {
        val recognizer = RingGestureRecognizer(dedupWindowMs = 240L)

        // Direct BLE R1 swipe_up arrives first
        val first = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "swipe_up",
            eventSource = null,
            isSwipe = true,
            timestampMs = 10_000L,
        )
        assertNotNull(first)
        assertEquals(GestureSource.R1_RING_DIRECT, first!!.source)

        // SDK fires duplicate onSwipe callback at same timestamp -> ignored
        val sdkDup = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "swipe_up",
            eventSource = null,
            isSwipe = true,
            timestampMs = 10_005L,
        )
        assertNull(sdkDup)

        // G2 relays the same R1 ring swipe 120ms later with eventSource == 2 -> deduplicated
        val relayedDup = recognizer.process(
            deviceModel = "Even Realities G2",
            rawGestureName = "swipe_up",
            eventSource = RingGestureRecognizer.G2_EVENT_SOURCE_RING,
            isSwipe = true,
            timestampMs = 10_120L,
        )
        assertNull(relayedDup)

        // Next genuine swipe relayed from R1 via G2 after dedup window -> accepted
        val relayedReal = recognizer.process(
            deviceModel = "Even Realities G2",
            rawGestureName = "swipe_down",
            eventSource = RingGestureRecognizer.G2_EVENT_SOURCE_RING,
            isSwipe = true,
            timestampMs = 10_500L,
        )
        assertNotNull(relayedReal)
        assertEquals(GestureSource.R1_RING_VIA_GLASSES, relayedReal!!.source)
        assertTrue(relayedReal.source.isFromRing)
        assertEquals(RingGestureType.SWIPE_DOWN, relayedReal.type)

        // G2 temple touch (source = 1) is NOT marked as from ring
        val templeTap = recognizer.process(
            deviceModel = "Even Realities G2",
            rawGestureName = "single_tap",
            eventSource = 1,
            isSwipe = false,
            timestampMs = 11_000L,
        )
        assertNotNull(templeTap)
        assertEquals(GestureSource.GLASSES_TEMPLE, templeTap!!.source)
        assertFalse(templeTap.source.isFromRing)
    }

    @Test
    fun supportsInvertedSwipeDirectionTripleTapAndRawR1Packets() {
        val recognizer = RingGestureRecognizer(dedupWindowMs = 100L)

        // Inverted swipe flips UP <-> DOWN
        val invertedUp = recognizer.process(
            deviceModel = "Even Realities R1",
            rawGestureName = "swipe_up",
            isSwipe = true,
            timestampMs = 1_000L,
            invertSwipe = true,
        )
        assertEquals(RingGestureType.SWIPE_DOWN, invertedUp!!.type)

        // Three rapid single taps synthesize TRIPLE_TAP
        val t1 = recognizer.process("Even Realities R1", "single_tap", timestampMs = 2_000L)
        val t2 = recognizer.process("Even Realities R1", "single_tap", timestampMs = 2_250L)
        val t3 = recognizer.process("Even Realities R1", "single_tap", timestampMs = 2_500L)
        assertEquals(RingGestureType.SINGLE_TAP, t1!!.type)
        assertEquals(RingGestureType.SINGLE_TAP, t2!!.type)
        assertEquals(RingGestureType.TRIPLE_TAP, t3!!.type)

        // Raw R1 BLE packets [0xFF, type, param]
        assertEquals(
            RingGestureType.HOLD,
            RingGestureRecognizer.parseRawR1Packet(byteArrayOf(0xFF.toByte(), 0x03, 0x00)),
        )
        assertEquals(
            RingGestureType.SINGLE_TAP,
            RingGestureRecognizer.parseRawR1Packet(byteArrayOf(0xFF.toByte(), 0x04, 0x01)),
        )
        assertEquals(
            RingGestureType.DOUBLE_TAP,
            RingGestureRecognizer.parseRawR1Packet(byteArrayOf(0xFF.toByte(), 0x04, 0x02)),
        )
        assertEquals(
            RingGestureType.SWIPE_UP,
            RingGestureRecognizer.parseRawR1Packet(byteArrayOf(0xFF.toByte(), 0x05, 0x10)),
        )
        assertEquals(
            RingGestureType.SWIPE_DOWN,
            RingGestureRecognizer.parseRawR1Packet(byteArrayOf(0xFF.toByte(), 0x05, 0x90.toByte())),
        )
        // System lifecycle events are ignored
        assertNull(
            recognizer.process("Even Realities G2", "system_exit", timestampMs = 4_000L),
        )
    }

    @Test
    fun rescuesG2EvenHubRingGesturesAndIgnoresImuOrSystemExit() {
        // Root: cmd=2 (08 02), field 13 len=6 (6A 06) -> SysEvent field 3 len=4 (1A 04):
        // eventType=1 (SCROLL_TOP: 08 01), eventSource=2 (R1 ring: 10 02)
        val scrollTopRing = G2RawEventRescue.parseEvenHubGestureFromLog(
            "[I/Bridge] G2: res: 08026A061A0408011002",
        )
        assertNotNull(scrollTopRing)
        assertEquals("swipe_up", scrollTopRing!!.gestureName)
        assertEquals(2, scrollTopRing.eventSource)
        assertTrue(scrollTopRing.isSwipe)

        // SCROLL_BOTTOM (eventType=2), eventSource=2 (R1 ring)
        val scrollBottomRing = G2RawEventRescue.parseEvenHubGestureHex("08026A061A0408021002")
        assertNotNull(scrollBottomRing)
        assertEquals("swipe_down", scrollBottomRing!!.gestureName)
        assertEquals(2, scrollBottomRing.eventSource)
        assertTrue(scrollBottomRing.isSwipe)

        // CLICK (eventType omitted in proto3 defaults to 0), eventSource=2 (R1 ring)
        val clickRing = G2RawEventRescue.parseEvenHubGestureHex("08026A041A021002")
        assertNotNull(clickRing)
        assertEquals("single_tap", clickRing!!.gestureName)
        assertEquals(2, clickRing.eventSource)
        assertFalse(clickRing.isSwipe)

        // DOUBLE_CLICK (eventType=3), eventSource=2 (R1 ring)
        val doubleClickRing = G2RawEventRescue.parseEvenHubGestureHex("08026A061A0408031002")
        assertNotNull(doubleClickRing)
        assertEquals("double_tap", doubleClickRing!!.gestureName)
        assertEquals(2, doubleClickRing.eventSource)

        // Real IMU report captured from live G2 hardware must be ignored
        assertNull(
            G2RawEventRescue.parseEvenHubGestureFromLog(
                "[I/Bridge] G2: res: 08026A151A1308081A0F0D41871FBF158AFACF3D1DD0C6403F",
            ),
        )
        // Real SYSTEM_EXIT captured from live G2 hardware must be ignored
        assertNull(
            G2RawEventRescue.parseEvenHubGestureFromLog(
                "[I/Bridge] G2: res: 08026A081A06080720012800",
            ),
        )

        // Direct R1 notification log parsing
        val r1Log = G2RawEventRescue.parseR1NotificationLog("[I/Bridge] R1: 0011 -> FF 05 10")
        assertNotNull(r1Log)
        assertEquals("0011", r1Log!!.first)
        assertEquals(RingGestureType.SWIPE_UP, RingGestureRecognizer.parseRawR1Packet(r1Log.second))
    }

    @Test
    fun parsesBcl603AndStandardBleHeartRateAndSpO2Packets() {
        // Low-power BCL603 command builders
        val hrCmd = R1BiometricsPacketParser.buildHeartRateCommand(seq = 0x05, acqSeconds = 30)
        assertEquals(0x31.toByte(), hrCmd[2])
        assertEquals(30.toByte(), hrCmd[4])
        assertEquals(0x00.toByte(), hrCmd[5]) // waveform disabled to save battery

        val spo2Cmd = R1BiometricsPacketParser.buildSpO2Command(seq = 0x06)
        assertEquals(0x32.toByte(), spo2Cmd[2])

        // BCL603 0x31 Heart Rate response (74 bpm)
        val hrReading = R1BiometricsPacketParser.parse(
            "0011",
            byteArrayOf(0x00, 0x05, 0x31, 0x01, 74),
        )
        assertNotNull(hrReading)
        assertEquals(74, hrReading!!.heartRateBpm)
        assertEquals(true, hrReading.isWearingRing)

        // BCL603 0x31 off-finger status (sub = 0x04)
        val offFinger = R1BiometricsPacketParser.parse(
            "0011",
            byteArrayOf(0x00, 0x05, 0x31, 0x04, 0x00),
        )
        assertNotNull(offFinger)
        assertEquals(false, offFinger!!.isWearingRing)
        assertFalse(offFinger.hasVitals)

        // BCL603 0x32 SpO2 (98%) + Heart Rate (68 bpm) response
        val spo2Reading = R1BiometricsPacketParser.parse(
            "0011",
            byteArrayOf(0x00, 0x06, 0x32, 0x01, 98, 68),
        )
        assertNotNull(spo2Reading)
        assertEquals(98, spo2Reading!!.spO2Percent)
        assertEquals(68, spo2Reading.heartRateBpm)

        // Standard BLE Heart Rate Measurement (0x2A37): flags=0x06 (8-bit HR, contact detected), bpm=71
        val stdHr = R1BiometricsPacketParser.parse("2A37", byteArrayOf(0x06, 71))
        assertNotNull(stdHr)
        assertEquals(71, stdHr!!.heartRateBpm)
        assertEquals(true, stdHr.isWearingRing)

        // Standard BLE Pulse Oximeter (0x2A5E): SpO2=99 (SFLOAT 0x0063), PR=65 (SFLOAT 0x0041)
        val stdPlx = R1BiometricsPacketParser.parse("2A5E", byteArrayOf(0x00, 99, 0x00, 65, 0x00))
        assertNotNull(stdPlx)
        assertEquals(99, stdPlx!!.spO2Percent)
        assertEquals(65, stdPlx.heartRateBpm)
    }

    @Test
    fun biometricsSchedulerMeasuresHrEvery5MinAndSpO2Every30MinOnlyWhileWorn() {
        val t0 = 1_000_000L

        // Not wearing ring -> completely paused to save battery
        val notWearing = RingBiometricsState(
            autoMeasureEnabled = true,
            isRingConnected = true,
            isWearingRing = false,
        )
        assertEquals(ScheduledBiometricAction.NONE, RingBiometricsSchedulePolicy.nextDueAction(notWearing, t0))
        assertNull(RingBiometricsSchedulePolicy.nextHeartRateDueAtMs(notWearing, t0))
        assertNull(RingBiometricsSchedulePolicy.nextSpO2DueAtMs(notWearing, t0))

        // Wearing ring with recent measurements -> neither due yet
        val freshWorn = RingBiometricsState(
            autoMeasureEnabled = true,
            isRingConnected = true,
            isWearingRing = true,
            wearingStartedAtMs = t0,
            lastHeartRateAttemptMs = t0,
            lastSpO2AttemptMs = t0,
            lastMeasurementFinishedMs = t0,
        )
        // At +4m 59s -> still not due
        assertEquals(
            ScheduledBiometricAction.NONE,
            RingBiometricsSchedulePolicy.nextDueAction(freshWorn, t0 + 299_000L),
        )
        // At exactly +5m -> Heart Rate is due!
        assertEquals(
            ScheduledBiometricAction.MEASURE_HEART_RATE,
            RingBiometricsSchedulePolicy.nextDueAction(freshWorn, t0 + 5 * 60_000L),
        )
        // At +29m 59s (with HR recently done at +25m) -> still not due for SpO2
        val after25mHr = freshWorn.copy(
            lastHeartRateAttemptMs = t0 + 25 * 60_000L,
            lastMeasurementFinishedMs = t0 + 25 * 60_000L,
        )
        assertEquals(
            ScheduledBiometricAction.NONE,
            RingBiometricsSchedulePolicy.nextDueAction(after25mHr, t0 + 29 * 60_000L),
        )
        // At +30m -> BOTH HR (5m) and SpO2 (30m) are due; SpO2 runs first because it captures both!
        assertEquals(
            ScheduledBiometricAction.MEASURE_SPO2,
            RingBiometricsSchedulePolicy.nextDueAction(after25mHr, t0 + 30 * 60_000L),
        )
    }

    @Test
    fun healthRepositoryTracksStepsRebootsVitalsHydrationAndHudSummary() {
        val now = System.currentTimeMillis()
        HealthRepository.resetForTesting()
        HealthRepository.setStepGoal(10_000)

        // First sensor reading establishes daily baseline
        HealthRepository.onStepCounterReading(rawCounter = 5_000, nowMs = now)
        assertEquals(0, HealthRepository.snapshot.value.stepsToday)

        // Walking adds delta
        HealthRepository.onStepCounterReading(rawCounter = 7_500, nowMs = now + 1_000L)
        assertEquals(2_500, HealthRepository.snapshot.value.stepsToday)

        // Mid-day device reboot resets raw counter below baseline without losing recorded steps
        HealthRepository.onStepCounterReading(rawCounter = 400, nowMs = now + 2_000L)
        assertEquals(2_900, HealthRepository.snapshot.value.stepsToday)

        // Hydration, wear time, and vitals
        HealthRepository.adjustWaterGlasses(+4)
        HealthRepository.recordWearMinute(glassesConnected = true, ringConnected = true)
        HealthRepository.logVital(VitalType.HEART_RATE, 72f, nowMs = now + 3_000L)
        HealthRepository.logVital(VitalType.SPO2, 99f, nowMs = now + 4_000L)
        HealthRepository.logVital(VitalType.SLEEP, 7.5f, nowMs = now + 5_000L)

        val snap = HealthRepository.snapshot.value
        assertEquals(4, snap.waterGlassesToday)
        assertEquals(1, snap.glassesWearMinutesToday)
        assertEquals(1, snap.ringWearMinutesToday)
        assertEquals(72f, snap.latestHeartRate!!.value, 0.01f)
        assertEquals(99f, snap.latestSpO2!!.value, 0.01f)
        assertEquals(7.5f, snap.latestSleep!!.value, 0.01f)
        assertEquals(29, snap.stepPercent)

        val hud = HealthMetricsCalculator.buildGlassesHealthSummary(snap)
        assertTrue(hud.contains("HEALTH SUMMARY"))
        assertTrue(hud.contains("2,900 / 10,000"))
        assertTrue(hud.contains("HR 72 bpm"))
        assertTrue(hud.contains("SpO2 99%"))
        assertTrue(hud.contains("Water: 4/8"))
    }
}
