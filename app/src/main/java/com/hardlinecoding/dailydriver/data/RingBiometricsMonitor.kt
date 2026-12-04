package com.hardlinecoding.dailydriver.data

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.mentra.bluetoothsdk.DeviceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Decoded gesture event rescued from a raw Even G2 EvenHub protobuf response (`G2: res: <HEX>`).
 */
data class RescuedG2Gesture(
    val gestureName: String,
    val eventSource: Int?,
    val isSwipe: Boolean,
)

/**
 * Pure parser that rescues Even G2 / Even R1 touch & swipe events from raw EvenHub protobuf logs
 * (`G2: res: <HEX>`).
 *
 * Why this exists:
 * In Mentra Bluetooth SDK 3.4.0, `G2.handleEvenHubResponse()` shares a single 250ms debounce
 * (`lastClickTimestamp`) across ALL `OS_NOTIFY_EVENT_TO_APP` frames — including `IMU_DATA_REPORT`
 * packets arriving every second. Any R1 swipe or tap arriving within 250ms of an IMU packet is
 * silently dropped by `G2.kt` AFTER logging `G2: res: <HEX>`. Decoding the logged frame here
 * recovers those dropped ring gestures, while `RingGestureRecognizer` deduplicates any gesture
 * that `G2.kt` already delivered via `onTouch`.
 */
object G2RawEventRescue {
    private const val CMD_OS_NOTIFY_EVENT_TO_APP = 2

    private const val OS_EVENT_CLICK = 0
    private const val OS_EVENT_SCROLL_TOP = 1
    private const val OS_EVENT_SCROLL_BOTTOM = 2
    private const val OS_EVENT_DOUBLE_CLICK = 3

    fun hexToBytes(hex: String): ByteArray? {
        val cleaned = hex.replace(" ", "").replace(":", "").trim()
        if (cleaned.length < 2 || cleaned.length % 2 != 0) return null
        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val b = cleaned.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            out[i] = b.toByte()
        }
        return out
    }

    /**
     * Extracts a `G2: res: <HEX>` payload from an SDK log message and decodes it if it is a
     * user gesture (`CLICK`, `DOUBLE_CLICK`, `SCROLL_TOP`, `SCROLL_BOTTOM`).
     * Returns `null` for heartbeats, IMU reports, `SYSTEM_EXIT`, or non-gesture frames.
     */
    fun parseEvenHubGestureFromLog(logMessage: String): RescuedG2Gesture? {
        val marker = "G2: res: "
        val idx = logMessage.indexOf(marker)
        if (idx < 0) return null
        val hex = logMessage.substring(idx + marker.length).trim().takeWhile {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
        }
        if (hex.length < 6) return null
        return parseEvenHubGestureHex(hex)
    }

    fun parseEvenHubGestureHex(hex: String): RescuedG2Gesture? {
        val bytes = hexToBytes(hex) ?: return null
        val root = parseProtoFields(bytes)
        val cmd = (root[1] as? Long)?.toInt() ?: return null
        if (cmd != CMD_OS_NOTIFY_EVENT_TO_APP) return null

        val devEventBytes = root[13] as? ByteArray ?: return null
        val devFields = parseProtoFields(devEventBytes)

        // Field 3: SysEvent (field 1 = eventType, field 2 = eventSource [2 = R1 ring], field 3 = imuData)
        (devFields[3] as? ByteArray)?.let { sysBytes ->
            val sysFields = parseProtoFields(sysBytes)
            // Ignore IMU reports explicitly
            if (sysFields.containsKey(3)) return null
            val rawType = (sysFields[1] as? Long)?.toInt() ?: OS_EVENT_CLICK
            val source = (sysFields[2] as? Long)?.toInt()
            return mapOsEventType(rawType, source)
        }

        // Field 2: TextEvent (field 3 = eventType)
        (devFields[2] as? ByteArray)?.let { textBytes ->
            val textFields = parseProtoFields(textBytes)
            val rawType = (textFields[3] as? Long)?.toInt() ?: return null
            return mapOsEventType(rawType, null)
        }

        return null
    }

    /**
     * Parses raw `R1: <shortUuid> -> <HEX BYTES>` SDK log lines into `(shortUuid, bytes)`.
     */
    fun parseR1NotificationLog(logMessage: String): Pair<String, ByteArray>? {
        val marker = "R1: "
        val idx = logMessage.indexOf(marker)
        if (idx < 0) return null
        val rest = logMessage.substring(idx + marker.length)
        val arrowIdx = rest.indexOf(" -> ")
        if (arrowIdx <= 0) return null
        val shortUuid = rest.substring(0, arrowIdx).trim()
        val hexPart = rest.substring(arrowIdx + 4).trim()
        val bytes = hexToBytes(hexPart) ?: return null
        return shortUuid to bytes
    }

    private fun mapOsEventType(rawType: Int, source: Int?): RescuedG2Gesture? = when (rawType) {
        OS_EVENT_CLICK -> RescuedG2Gesture("single_tap", source, isSwipe = false)
        OS_EVENT_DOUBLE_CLICK -> RescuedG2Gesture("double_tap", source, isSwipe = false)
        OS_EVENT_SCROLL_TOP -> RescuedG2Gesture("swipe_up", source, isSwipe = true)
        OS_EVENT_SCROLL_BOTTOM -> RescuedG2Gesture("swipe_down", source, isSwipe = true)
        else -> null
    }

    /**
     * Minimal protobuf wire parser supporting varint (0), 64-bit (1), length-delimited (2),
     * and 32-bit (5) fields.
     */
    internal fun parseProtoFields(data: ByteArray): Map<Int, Any> {
        val out = mutableMapOf<Int, Any>()
        var i = 0
        while (i < data.size) {
            val (tag, nextAfterTag) = readVarint(data, i) ?: break
            i = nextAfterTag
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            when (wireType) {
                0 -> {
                    val (v, nextIdx) = readVarint(data, i) ?: break
                    out[fieldNum] = v
                    i = nextIdx
                }
                1 -> {
                    if (i + 8 > data.size) break
                    i += 8
                }
                2 -> {
                    val (lenLong, start) = readVarint(data, i) ?: break
                    val len = lenLong.toInt()
                    if (len < 0 || start + len > data.size) break
                    out[fieldNum] = data.copyOfRange(start, start + len)
                    i = start + len
                }
                5 -> {
                    if (i + 4 > data.size) break
                    i += 4
                }
                else -> break
            }
        }
        return out
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var idx = start
        while (idx < data.size && shift < 64) {
            val b = data[idx].toInt() and 0xFF
            idx++
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) {
                return result to idx
            }
            shift += 7
        }
        return null
    }
}

/**
 * Parsed biometric reading from the Even R1 / Bravechip BCL603 BLE link or standard BLE GATT
 * health services (`0x180D` Heart Rate / `0x1822` Pulse Oximeter).
 */
data class R1BiometricsReading(
    val heartRateBpm: Int? = null,
    val spO2Percent: Int? = null,
    val isWearingRing: Boolean? = null,
) {
    val hasVitals: Boolean
        get() = heartRateBpm != null || spO2Percent != null
}

/**
 * Pure packet builder and parser for Bravechip BCL603 (`BAE80001` / `0x31` HR, `0x32` SpO₂)
 * and standard Bluetooth SIG Heart Rate (`0x2A37`) / Pulse Oximeter (`0x2A5E`/`0x2A5F`) frames.
 */
object R1BiometricsPacketParser {
    const val CMD_HEART_RATE: Byte = 0x31
    const val CMD_SPO2: Byte = 0x32
    const val MIN_VALID_HR_BPM = 35
    const val MAX_VALID_HR_BPM = 220
    const val MIN_VALID_SPO2_PERCENT = 75
    const val MAX_VALID_SPO2_PERCENT = 100

    /**
     * Builds a low-power BCL603 real-time Heart Rate measurement frame (`cmd = 0x31`).
     * Sets `waveForm = 0` to keep BLE radio & PPG power consumption minimal.
     */
    fun buildHeartRateCommand(seq: Byte, acqSeconds: Int = 30): ByteArray {
        val clampedSec = acqSeconds.coerceIn(10, 60).toByte()
        return byteArrayOf(0x00, seq, CMD_HEART_RATE, 0x00, clampedSec, 0x00)
    }

    /**
     * Builds a BCL603 real-time Blood Oxygen (SpO₂) + Heart Rate measurement frame (`cmd = 0x32`).
     */
    fun buildSpO2Command(seq: Byte): ByteArray {
        return byteArrayOf(0x00, seq, CMD_SPO2, 0x00)
    }

    /**
     * Parses a raw notification payload from either BCL603 private characteristics (`BAE80011` /
     * `BAE80013`) or standard BLE health characteristics (`2A37`, `2A5E`, `2A5F`).
     */
    fun parse(shortUuid: String, data: ByteArray): R1BiometricsReading? {
        if (data.isEmpty()) return null
        val uuidLower = shortUuid.lowercase()

        // Standard BLE Heart Rate Measurement (0x2A37)
        if (uuidLower.endsWith("2a37")) {
            return parseStandardHeartRate(data)
        }

        // Standard BLE Pulse Oximeter Spot-Check (0x2A5E) or Continuous (0x2A5F)
        if (uuidLower.endsWith("2a5e") || uuidLower.endsWith("2a5f")) {
            return parseStandardPulseOximeter(data)
        }

        // Ignore R1 gesture packets [0xFF, ...]
        if (data[0] == RingGestureRecognizer.R1_GESTURE_MARKER) return null

        // Bravechip BCL603 frames: [frameType(0x00), seq, cmd(0x31/0x32), subCmd/status, ...]
        if (data.size >= 5 && data[0] == 0x00.toByte()) {
            return when (data[2]) {
                CMD_HEART_RATE -> parseBcl603HeartRate(data)
                CMD_SPO2 -> parseBcl603SpO2(data)
                else -> null
            }
        }

        return null
    }

    internal fun parseStandardHeartRate(data: ByteArray): R1BiometricsReading? {
        if (data.size < 2) return null
        val flags = data[0].toInt() and 0xFF
        val is16Bit = (flags and 0x01) != 0
        val contactSupported = (flags and 0x04) != 0
        val contactDetected = (flags and 0x02) != 0
        val wearing = if (contactSupported) contactDetected else null

        val bpm = if (is16Bit) {
            if (data.size < 3) return null
            (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
        } else {
            data[1].toInt() and 0xFF
        }
        val validHr = bpm.takeIf { it in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM }
        return if (validHr != null || wearing != null) {
            R1BiometricsReading(heartRateBpm = validHr, isWearingRing = wearing)
        } else {
            null
        }
    }

    internal fun parseStandardPulseOximeter(data: ByteArray): R1BiometricsReading? {
        // Byte 0 = flags, Bytes 1..2 = SpO2 (IEEE-11073 SFLOAT), Bytes 3..4 = Pulse Rate (SFLOAT)
        if (data.size < 5) return null
        val spo2Float = decodeSfloat(data[1], data[2])
        val prFloat = decodeSfloat(data[3], data[4])
        val spo2 = spo2Float?.roundToInt()?.takeIf { it in MIN_VALID_SPO2_PERCENT..MAX_VALID_SPO2_PERCENT }
        val hr = prFloat?.roundToInt()?.takeIf { it in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM }
        return if (spo2 != null || hr != null) {
            R1BiometricsReading(heartRateBpm = hr, spO2Percent = spo2)
        } else {
            null
        }
    }

    private fun parseBcl603HeartRate(data: ByteArray): R1BiometricsReading? {
        // Common BCL603 0x31 response layouts:
        // - [0x00, seq, 0x31, statusOrSub, bpm, ...] where status 0x00/0x01/0x02 = result,
        //   0x04 = not worn / off finger
        val sub = data[3].toInt() and 0xFF
        if (sub == 0x04) {
            return R1BiometricsReading(isWearingRing = false)
        }
        // Ignore raw waveform frames (sub == 0x03) and progress-only frames
        if (sub == 0x03) return null
        val candidateBpm = data[4].toInt() and 0xFF
        val validHr = candidateBpm.takeIf { it in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM } ?: return null
        return R1BiometricsReading(heartRateBpm = validHr, isWearingRing = true)
    }

    private fun parseBcl603SpO2(data: ByteArray): R1BiometricsReading? {
        // Common BCL603 0x32 response layouts:
        // - [0x00, seq, 0x32, statusOrSub, spo2, hr, ...] (or [..., hr, spo2])
        val sub = data[3].toInt() and 0xFF
        if (sub == 0x04) {
            return R1BiometricsReading(isWearingRing = false)
        }
        val b4 = data[4].toInt() and 0xFF
        val b5 = if (data.size >= 6) data[5].toInt() and 0xFF else 0

        // Standard BCL603 0x32 order: byte 4 = SpO2 (75..100), byte 5 = HR (35..220)
        // If byte 4 is outside 75..100 but byte 5 is in 75..100, handle swapped firmware layout cleanly.
        val spo2: Int?
        val hr: Int?
        if (b4 in MIN_VALID_SPO2_PERCENT..MAX_VALID_SPO2_PERCENT) {
            spo2 = b4
            hr = b5.takeIf { it in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM }
        } else if (b5 in MIN_VALID_SPO2_PERCENT..MAX_VALID_SPO2_PERCENT) {
            spo2 = b5
            hr = b4.takeIf { it in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM }
        } else {
            return null
        }
        return R1BiometricsReading(heartRateBpm = hr, spO2Percent = spo2, isWearingRing = true)
    }

    private fun decodeSfloat(low: Byte, high: Byte): Float? {
        val raw = (low.toInt() and 0xFF) or ((high.toInt() and 0xFF) shl 8)
        if (raw == 0x07FF || raw == 0x0800 || raw == 0x07FE || raw == 0x0802) return null
        var mantissa = raw and 0x0FFF
        if ((mantissa and 0x0800) != 0) mantissa -= 0x1000
        var exponent = (raw ushr 12) and 0x0F
        if ((exponent and 0x08) != 0) exponent -= 0x10
        return (mantissa * 10.0.pow(exponent.toDouble())).toFloat()
    }
}

enum class ScheduledBiometricAction {
    NONE,
    MEASURE_HEART_RATE,
    MEASURE_SPO2,
}

data class RingBiometricsState(
    val autoMeasureEnabled: Boolean = true,
    val isRingConnected: Boolean = false,
    val hasDirectBleGatt: Boolean = false,
    val isWearingRing: Boolean = false,
    val ringReportedOffFinger: Boolean = false,
    val activeMeasurement: VitalType? = null,
    val lastHeartRateAttemptMs: Long? = null,
    val lastSpO2AttemptMs: Long? = null,
    val lastHeartRateSuccessMs: Long? = null,
    val lastSpO2SuccessMs: Long? = null,
    val lastMeasurementFinishedMs: Long? = null,
    val wearingStartedAtMs: Long? = null,
    val nextHeartRateDueMs: Long? = null,
    val nextSpO2DueMs: Long? = null,
    val lastTelemetryStatus: String = "Connect & wear Even R1 ring to start auto-monitoring",
    val heartRateIntervalMinutes: Int = RingBiometricsSchedulePolicy.HEART_RATE_INTERVAL_MINUTES,
    val spo2IntervalMinutes: Int = RingBiometricsSchedulePolicy.SPO2_INTERVAL_MINUTES,
)

/**
 * Pure, deterministic battery-saving scheduling policy for Even R1 automatic measurements:
 * - Heart Rate: every 5 minutes while wearing the ring.
 * - Blood Oxygen (SpO₂): every 30 minutes while wearing the ring.
 * - Automatically pauses when not wearing the ring (or ring disconnected).
 * - Staggers HR and SpO₂ by [STAGGER_COOLDOWN_MS] so green & red PPG LEDs never fire simultaneously.
 */
object RingBiometricsSchedulePolicy {
    const val HEART_RATE_INTERVAL_MINUTES = 5
    const val SPO2_INTERVAL_MINUTES = 30
    const val HEART_RATE_INTERVAL_MS = HEART_RATE_INTERVAL_MINUTES * 60_000L
    const val SPO2_INTERVAL_MS = SPO2_INTERVAL_MINUTES * 60_000L
    const val INITIAL_WEAR_SETTLE_MS = 10_000L
    const val STAGGER_COOLDOWN_MS = 45_000L

    fun nextHeartRateDueAtMs(state: RingBiometricsState, nowMs: Long): Long? {
        if (!state.autoMeasureEnabled || !state.isWearingRing) return null
        val lastHr = listOfNotNull(state.lastHeartRateAttemptMs, state.lastHeartRateSuccessMs).maxOrNull()
        val baseDue = if (lastHr != null) {
            lastHr + HEART_RATE_INTERVAL_MS
        } else {
            (state.wearingStartedAtMs ?: nowMs) + INITIAL_WEAR_SETTLE_MS
        }
        val cooldownFloor = state.lastMeasurementFinishedMs?.let { it + STAGGER_COOLDOWN_MS } ?: 0L
        return maxOf(baseDue, cooldownFloor)
    }

    fun nextSpO2DueAtMs(state: RingBiometricsState, nowMs: Long): Long? {
        if (!state.autoMeasureEnabled || !state.isWearingRing) return null
        val lastSpo2 = listOfNotNull(state.lastSpO2AttemptMs, state.lastSpO2SuccessMs).maxOrNull()
        val baseDue = if (lastSpo2 != null) {
            lastSpo2 + SPO2_INTERVAL_MS
        } else {
            // On fresh wear session, stagger first SpO2 after first HR so green & red PPG don't collide
            (state.wearingStartedAtMs ?: nowMs) + INITIAL_WEAR_SETTLE_MS + STAGGER_COOLDOWN_MS
        }
        val cooldownFloor = state.lastMeasurementFinishedMs?.let { it + STAGGER_COOLDOWN_MS } ?: 0L
        return maxOf(baseDue, cooldownFloor)
    }

    fun nextDueAction(state: RingBiometricsState, nowMs: Long): ScheduledBiometricAction {
        if (!state.autoMeasureEnabled || !state.isWearingRing) return ScheduledBiometricAction.NONE
        if (state.activeMeasurement != null) return ScheduledBiometricAction.NONE

        val spo2Due = nextSpO2DueAtMs(state, nowMs)
        val hrDue = nextHeartRateDueAtMs(state, nowMs)

        // Prioritize SpO2 when both are due because a BCL603 SpO2 check also captures Heart Rate,
        // saving an extra PPG LED cycle!
        if (spo2Due != null && nowMs >= spo2Due) {
            return ScheduledBiometricAction.MEASURE_SPO2
        }
        if (hrDue != null && nowMs >= hrDue) {
            return ScheduledBiometricAction.MEASURE_HEART_RATE
        }
        return ScheduledBiometricAction.NONE
    }

    fun formatCountdown(dueAtMs: Long?, nowMs: Long): String {
        if (dueAtMs == null) return "Paused"
        val remainingSec = ((dueAtMs - nowMs) / 1_000L).coerceAtLeast(0L)
        if (remainingSec <= 0L) return "Due now"
        val mins = remainingSec / 60L
        val secs = remainingSec % 60L
        return when {
            mins > 0L -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }
}

/**
 * Coordinates automatic battery-saving Heart Rate (every 5 minutes) and Blood Oxygen / SpO₂
 * (every 30 minutes) measurements while the user is wearing their Even R1 ring.
 */
object RingBiometricsMonitor {
    private const val TAG = "RingBiometricsMonitor"
    private const val PREFS_NAME = "dailydriver_ring_biometrics"
    private const val KEY_AUTO_ENABLED = "auto_measure_enabled"
    private const val MEASUREMENT_TIMEOUT_MS = 32_000L
    private const val TICK_INTERVAL_MS = 1_000L

    private val HRS_SERVICE_UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val HRS_MEASUREMENT_UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val PLX_SERVICE_UUID = UUID.fromString("00001822-0000-1000-8000-00805f9b34fb")
    private val PLX_SPOT_UUID = UUID.fromString("00002a5e-0000-1000-8000-00805f9b34fb")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var prefs: SharedPreferences? = null
    private var initialized = false
    private var schedulerJob: Job? = null
    private var measurementJob: Job? = null
    private var seqCounter: Int = 1

    private val _state = MutableStateFlow(RingBiometricsState())
    val state: StateFlow<RingBiometricsState> = _state.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sharedPrefs
        val enabled = sharedPrefs.getBoolean(KEY_AUTO_ENABLED, true)
        _state.value = _state.value.copy(autoMeasureEnabled = enabled)
    }

    fun setAutoMeasureEnabled(enabled: Boolean) {
        prefs?.edit { putBoolean(KEY_AUTO_ENABLED, enabled) }
        val now = System.currentTimeMillis()
        val updated = _state.value.copy(
            autoMeasureEnabled = enabled,
            lastTelemetryStatus = when {
                !enabled -> "Auto-monitoring paused by user"
                _state.value.isWearingRing -> "Auto-monitoring active · HR every 5m, SpO₂ every 30m"
                else -> "Waiting for Even R1 ring to be worn"
            },
        )
        _state.value = withComputedNextDue(updated, now)
        syncSchedulerLoop()
    }

    /**
     * Called by [GlassesManager] whenever the Even R1 ring connects, disconnects, or updates state.
     * Wearing state automatically follows ring connection (unless the ring explicitly reports off-finger).
     */
    fun updateRingConnection(isConnected: Boolean, hasDirectBleGatt: Boolean) {
        val now = System.currentTimeMillis()
        val prev = _state.value
        val wearing = isConnected && !prev.ringReportedOffFinger
        val wearingStarted = when {
            !wearing -> null
            prev.isWearingRing && prev.wearingStartedAtMs != null -> prev.wearingStartedAtMs
            else -> now
        }
        val statusMsg = when {
            !isConnected -> "Ring offline — auto-measurements paused to save battery"
            !prev.autoMeasureEnabled -> "Ring connected — auto-monitoring turned off"
            !wearing -> "Ring off finger — auto-measurements paused to save battery"
            prev.activeMeasurement != null -> prev.lastTelemetryStatus
            !hasDirectBleGatt -> "Ring linked via G2 · HR every 5m, SpO₂ every 30m"
            else -> "Wearing Even R1 · HR every 5m, SpO₂ every 30m"
        }

        val updated = prev.copy(
            isRingConnected = isConnected,
            hasDirectBleGatt = hasDirectBleGatt,
            isWearingRing = wearing,
            ringReportedOffFinger = if (!isConnected) false else prev.ringReportedOffFinger,
            wearingStartedAtMs = wearingStarted,
            lastTelemetryStatus = statusMsg,
        )
        _state.value = withComputedNextDue(updated, now)
        syncSchedulerLoop()
    }

    /**
     * Allows manually marking whether the ring is currently on-finger (pauses PPG polling
     * immediately when set off-finger to conserve ring battery).
     */
    fun setWearingRing(wearing: Boolean) {
        val now = System.currentTimeMillis()
        val prev = _state.value
        val effectiveWearing = wearing && prev.isRingConnected
        val updated = prev.copy(
            ringReportedOffFinger = !wearing,
            isWearingRing = effectiveWearing,
            wearingStartedAtMs = if (effectiveWearing) prev.wearingStartedAtMs ?: now else null,
            lastTelemetryStatus = when {
                !prev.isRingConnected -> "Connect Even R1 ring first"
                !wearing -> "Paused (ring not worn) to save battery"
                else -> "Wearing Even R1 · HR every 5m, SpO₂ every 30m"
            },
        )
        _state.value = withComputedNextDue(updated, now)
        syncSchedulerLoop()
    }

    /**
     * Triggers an immediate Heart Rate measurement (outside the 5-minute schedule).
     */
    fun measureHeartRateNow() {
        startMeasurement(VitalType.HEART_RATE, manual = true)
    }

    /**
     * Triggers an immediate Blood Oxygen (SpO₂) measurement (outside the 30-minute schedule).
     */
    fun measureSpO2Now() {
        startMeasurement(VitalType.SPO2, manual = true)
    }

    /**
     * Processes raw notification packets arriving from `R1` over BLE (`BAE80011`, `BAE80013`,
     * or standard BLE health UUIDs `2A37`, `2A5E`, `2A5F`).
     */
    fun onRingNotificationBytes(shortUuid: String, data: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        val reading = R1BiometricsPacketParser.parse(shortUuid, data) ?: return

        if (reading.isWearingRing == false) {
            setWearingRing(false)
            return
        }

        if (!reading.hasVitals) return

        var updated = _state.value
        val recordedParts = mutableListOf<String>()

        reading.heartRateBpm?.let { bpm ->
            HealthRepository.logVital(
                type = VitalType.HEART_RATE,
                value = bpm.toFloat(),
                source = "Even R1 Ring",
                nowMs = nowMs,
            )
            recordedParts += "$bpm bpm"
            updated = updated.copy(
                lastHeartRateSuccessMs = nowMs,
                lastHeartRateAttemptMs = nowMs,
                isWearingRing = true,
                ringReportedOffFinger = false,
            )
        }

        reading.spO2Percent?.let { spo2 ->
            HealthRepository.logVital(
                type = VitalType.SPO2,
                value = spo2.toFloat(),
                source = "Even R1 Ring",
                nowMs = nowMs,
            )
            recordedParts += "SpO₂ $spo2%"
            updated = updated.copy(
                lastSpO2SuccessMs = nowMs,
                lastSpO2AttemptMs = nowMs,
                isWearingRing = true,
                ringReportedOffFinger = false,
            )
        }

        // If this satisfies the active measurement, finish it cleanly
        val active = updated.activeMeasurement
        val satisfied = (active == VitalType.HEART_RATE && reading.heartRateBpm != null) ||
            (active == VitalType.SPO2 && reading.spO2Percent != null)

        if (satisfied) {
            measurementJob?.cancel()
            measurementJob = null
            updated = updated.copy(
                activeMeasurement = null,
                lastMeasurementFinishedMs = nowMs,
                lastTelemetryStatus = "Measured ${recordedParts.joinToString(" · ")} from Even R1",
            )
        } else {
            updated = updated.copy(
                lastTelemetryStatus = "Received ${recordedParts.joinToString(" · ")} from Even R1",
            )
        }

        _state.value = withComputedNextDue(updated, nowMs)
    }

    private fun syncSchedulerLoop() {
        val s = _state.value
        if (!s.autoMeasureEnabled || !s.isWearingRing) {
            schedulerJob?.cancel()
            schedulerJob = null
            return
        }
        if (schedulerJob?.isActive == true) return
        schedulerJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val cur = _state.value
                if (!cur.autoMeasureEnabled || !cur.isWearingRing) break

                _state.value = withComputedNextDue(cur, now)

                when (RingBiometricsSchedulePolicy.nextDueAction(_state.value, now)) {
                    ScheduledBiometricAction.MEASURE_SPO2 -> startMeasurement(VitalType.SPO2, manual = false)
                    ScheduledBiometricAction.MEASURE_HEART_RATE -> startMeasurement(VitalType.HEART_RATE, manual = false)
                    ScheduledBiometricAction.NONE -> Unit
                }
                delay(TICK_INTERVAL_MS)
            }
            schedulerJob = null
        }
    }

    private fun startMeasurement(type: VitalType, manual: Boolean) {
        val now = System.currentTimeMillis()
        val cur = _state.value
        if (!cur.isRingConnected) {
            _state.value = cur.copy(
                lastTelemetryStatus = "Connect Even R1 ring in Settings to measure ${type.label}",
            )
            return
        }
        if (!manual && !cur.isWearingRing) return
        if (cur.activeMeasurement != null) return

        val sent = sendBleBiometricCommand(type)
        val label = if (type == VitalType.HEART_RATE) "Heart Rate" else "Blood Oxygen (SpO₂)"

        val startedState = cur.copy(
            activeMeasurement = type,
            lastHeartRateAttemptMs = if (type == VitalType.HEART_RATE) now else cur.lastHeartRateAttemptMs,
            lastSpO2AttemptMs = if (type == VitalType.SPO2) now else cur.lastSpO2AttemptMs,
            lastTelemetryStatus = if (sent) {
                "Measuring $label on Even R1..."
            } else {
                "Ring linked via G2 only — sync Even R1 directly in Settings for BLE $label"
            },
        )
        _state.value = withComputedNextDue(startedState, now)

        if (!sent) {
            // Release lock immediately while keeping the 5m / 30m backoff so we don't spam logs
            _state.value = withComputedNextDue(
                startedState.copy(
                    activeMeasurement = null,
                    lastMeasurementFinishedMs = now,
                ),
                now,
            )
            return
        }

        measurementJob?.cancel()
        measurementJob = scope.launch {
            delay(MEASUREMENT_TIMEOUT_MS)
            val finishMs = System.currentTimeMillis()
            val latest = _state.value
            if (latest.activeMeasurement == type) {
                val retryLabel = if (type == VitalType.HEART_RATE) "5 min" else "30 min"
                val finished = latest.copy(
                    activeMeasurement = null,
                    lastMeasurementFinishedMs = finishMs,
                    lastTelemetryStatus = "No PPG reply from Even R1 firmware for $label · next check in $retryLabel",
                )
                _state.value = withComputedNextDue(finished, finishMs)
            }
        }
    }

    /**
     * Reuses the Mentra SDK's existing `R1` `BluetoothGatt` handle (`BAE80010` / `BAE80012`) or
     * standard BLE HRS (`0x180D`) / PLX (`0x1822`) without opening a competing GATT connection.
     */
    @Suppress("DEPRECATION")
    private fun sendBleBiometricCommand(type: VitalType): Boolean {
        return try {
            val controller = DeviceManager.getInstance().controller ?: return false
            val clazz = controller.javaClass
            val gattField = clazz.getDeclaredField("ringGatt").apply { isAccessible = true }
            val gatt = gattField.get(controller) as? BluetoothGatt ?: return false

            // Check if standard BLE HRS/PLX read is exposed first
            if (type == VitalType.HEART_RATE) {
                gatt.getService(HRS_SERVICE_UUID)?.getCharacteristic(HRS_MEASUREMENT_UUID)?.let { hrsChar ->
                    if ((hrsChar.properties and BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                        gatt.readCharacteristic(hrsChar)
                    }
                }
            } else if (type == VitalType.SPO2) {
                gatt.getService(PLX_SERVICE_UUID)?.getCharacteristic(PLX_SPOT_UUID)?.let { plxChar ->
                    if ((plxChar.properties and BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                        gatt.readCharacteristic(plxChar)
                    }
                }
            }

            // Send low-power Bravechip BCL603 command on BAE80010 (fallback BAE80012)
            val writeChar1 = clazz.getDeclaredField("writeChar1").apply { isAccessible = true }
                .get(controller) as? BluetoothGattCharacteristic
            val writeChar2 = clazz.getDeclaredField("writeChar2").apply { isAccessible = true }
                .get(controller) as? BluetoothGattCharacteristic
            val targetChar = writeChar1 ?: writeChar2 ?: return false

            val seq = ((seqCounter++) and 0xFF).toByte()
            val payload = when (type) {
                VitalType.HEART_RATE -> R1BiometricsPacketParser.buildHeartRateCommand(seq = seq, acqSeconds = 30)
                VitalType.SPO2 -> R1BiometricsPacketParser.buildSpO2Command(seq = seq)
                else -> return false
            }

            targetChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            targetChar.value = payload
            val ok = gatt.writeCharacteristic(targetChar)
            Log.d(
                TAG,
                "Sent R1 ${type.label} BLE command (${payload.joinToString(" ") { "%02X".format(it) }}) ok=$ok",
            )
            ok
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing Bluetooth permission for R1 biometric command: ${e.message}")
            false
        } catch (e: Exception) {
            Log.w(TAG, "Unable to send R1 biometric command: ${e.message}")
            false
        }
    }

    internal fun hasActiveDirectBleGatt(): Boolean {
        return runCatching {
            val controller = DeviceManager.getInstance().controller ?: return false
            val gattField = controller.javaClass.getDeclaredField("ringGatt").apply { isAccessible = true }
            gattField.get(controller) != null
        }.getOrDefault(false)
    }

    private fun withComputedNextDue(state: RingBiometricsState, nowMs: Long): RingBiometricsState {
        return state.copy(
            nextHeartRateDueMs = RingBiometricsSchedulePolicy.nextHeartRateDueAtMs(state, nowMs),
            nextSpO2DueMs = RingBiometricsSchedulePolicy.nextSpO2DueAtMs(state, nowMs),
        )
    }
}
