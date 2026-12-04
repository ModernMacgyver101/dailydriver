package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

enum class VitalType(val label: String, val unit: String) {
    HEART_RATE("Heart Rate", "bpm"),
    SPO2("Blood Oxygen", "%"),
    SLEEP("Sleep", "hrs"),
}

data class VitalEntry(
    val id: String,
    val type: VitalType,
    val value: Float,
    val timestampMs: Long,
    val source: String = "Manual",
) {
    fun formattedValue(): String = when (type) {
        VitalType.HEART_RATE -> "${value.roundToInt()} bpm"
        VitalType.SPO2 -> "${value.roundToInt()}%"
        VitalType.SLEEP -> String.format(Locale.US, "%.1f hrs", value)
    }
}

data class HealthSnapshot(
    val dayKey: String = "",
    val stepsToday: Int = 0,
    val stepGoal: Int = DEFAULT_STEP_GOAL,
    val hasStepSensor: Boolean = false,
    val hasActivityPermission: Boolean = false,
    val isStepTrackingActive: Boolean = false,
    val waterGlassesToday: Int = 0,
    val waterGoal: Int = DEFAULT_WATER_GOAL,
    val sleepGoalHours: Float = DEFAULT_SLEEP_GOAL_HOURS,
    val glassesWearMinutesToday: Int = 0,
    val ringWearMinutesToday: Int = 0,
    val vitalEntries: List<VitalEntry> = emptyList(),
    val lastStepUpdateMs: Long? = null,
) {
    val stepProgress: Float
        get() = if (stepGoal <= 0) 0f else (stepsToday.toFloat() / stepGoal.toFloat()).coerceIn(0f, 1f)

    val stepPercent: Int
        get() = (stepProgress * 100f).roundToInt()

    val estimatedDistanceMiles: Float
        get() = HealthMetricsCalculator.estimateDistanceMiles(stepsToday)

    val estimatedCalories: Int
        get() = HealthMetricsCalculator.estimateCalories(stepsToday)

    val latestHeartRate: VitalEntry?
        get() = vitalEntries.firstOrNull { it.type == VitalType.HEART_RATE }

    val latestSpO2: VitalEntry?
        get() = vitalEntries.firstOrNull { it.type == VitalType.SPO2 }

    val latestSleep: VitalEntry?
        get() = vitalEntries.firstOrNull { it.type == VitalType.SLEEP }

    val waterProgress: Float
        get() = if (waterGoal <= 0) 0f else (waterGlassesToday.toFloat() / waterGoal.toFloat()).coerceIn(0f, 1f)

    companion object {
        const val DEFAULT_STEP_GOAL = 8_000
        const val MIN_STEP_GOAL = 1_000
        const val MAX_STEP_GOAL = 30_000
        const val DEFAULT_WATER_GOAL = 8
        const val DEFAULT_SLEEP_GOAL_HOURS = 8.0f
    }
}

/**
 * Pure calculation and HUD formatting helpers for Health metrics.
 */
object HealthMetricsCalculator {
    /** Average adult stride length (~2.5 feet ≈ 0.0004735 miles per step). */
    private const val MILES_PER_STEP = 0.0004735f

    /** Average walking expenditure (~0.04 kcal per step). */
    private const val KCAL_PER_STEP = 0.04f

    fun estimateDistanceMiles(steps: Int): Float =
        (steps.coerceAtLeast(0) * MILES_PER_STEP)

    fun estimateCalories(steps: Int): Int =
        (steps.coerceAtLeast(0) * KCAL_PER_STEP).roundToInt()

    /**
     * Computes today's step delta from Android's monotonic-since-boot [Sensor.TYPE_STEP_COUNTER].
     * Handles device reboots gracefully (when `rawCounter < baselineCounter`, carries forward
     * previously recorded steps and resets the baseline to 0).
     */
    fun computeDailySteps(
        rawCounter: Int,
        baselineCounter: Int?,
        previousStepsBeforeReboot: Int = 0,
    ): Pair<Int, Int> {
        val safeRaw = rawCounter.coerceAtLeast(0)
        if (baselineCounter == null || baselineCounter < 0) {
            return previousStepsBeforeReboot.coerceAtLeast(0) to safeRaw
        }
        return if (safeRaw < baselineCounter) {
            // Device rebooted mid-day; sensor counter restarted from 0
            (previousStepsBeforeReboot.coerceAtLeast(0) + safeRaw) to 0
        } else {
            (previousStepsBeforeReboot.coerceAtLeast(0) + (safeRaw - baselineCounter)) to baselineCounter
        }
    }

    fun formatDurationMinutes(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hrs = safe / 60
        val mins = safe % 60
        return when {
            hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
            hrs > 0 -> "${hrs}h"
            else -> "${mins}m"
        }
    }

    fun buildGlassesHealthSummary(snapshot: HealthSnapshot): String {
        val lines = mutableListOf("HEALTH SUMMARY")
        val stepsFormatted = String.format(Locale.US, "%,d", snapshot.stepsToday)
        val goalFormatted = String.format(Locale.US, "%,d", snapshot.stepGoal)
        lines += "Steps: $stepsFormatted / $goalFormatted (${snapshot.stepPercent}%)"
        lines += String.format(
            Locale.US,
            "Dist: %.1f mi  Cal: %d kcal",
            snapshot.estimatedDistanceMiles,
            snapshot.estimatedCalories,
        )

        val vitalsParts = buildList {
            snapshot.latestHeartRate?.let { add("HR ${it.value.roundToInt()} bpm") }
            snapshot.latestSpO2?.let { add("SpO2 ${it.value.roundToInt()}%") }
            snapshot.latestSleep?.let { add(String.format(Locale.US, "Sleep %.1fh", it.value)) }
        }
        if (vitalsParts.isNotEmpty()) {
            lines += vitalsParts.take(2).joinToString("  ")
        }

        val wearText = formatDurationMinutes(maxOf(snapshot.glassesWearMinutesToday, snapshot.ringWearMinutesToday))
        lines += "Water: ${snapshot.waterGlassesToday}/${snapshot.waterGoal}  Wear: $wearText"
        return lines.joinToString("\n")
    }
}

object HealthRepository {
    private const val TAG = "HealthRepository"
    private const val PREFS_NAME = "dailydriver_health"
    private const val KEY_DAY = "day_key"
    private const val KEY_STEPS_TODAY = "steps_today"
    private const val KEY_STEP_BASELINE = "step_baseline"
    private const val KEY_STEP_REBOOT_CARRY = "step_reboot_carry"
    private const val KEY_STEP_GOAL = "step_goal"
    private const val KEY_WATER_TODAY = "water_today"
    private const val KEY_WATER_GOAL = "water_goal"
    private const val KEY_GLASSES_WEAR_MIN = "glasses_wear_min"
    private const val KEY_RING_WEAR_MIN = "ring_wear_min"
    private const val KEY_VITALS_JSON = "vitals_json"
    private const val MAX_VITAL_ENTRIES = 25

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private var sensorManager: SensorManager? = null
    private var stepSensor: Sensor? = null
    private var isSensorRegistered = false
    private var initialized = false

    private var stepBaseline: Int? = null
    private var stepRebootCarry: Int = 0

    private val _snapshot = MutableStateFlow(HealthSnapshot(dayKey = todayKey()))
    val snapshot: StateFlow<HealthSnapshot> = _snapshot.asStateFlow()

    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
            val rawTotal = event.values.firstOrNull()?.toInt() ?: return
            onStepCounterReading(rawTotal, System.currentTimeMillis())
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun init(context: Context) {
        synchronized(lock) {
            val ctx = context.applicationContext
            appContext = ctx
            if (!initialized) {
                val sharedPrefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs = sharedPrefs
                val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                sensorManager = sm
                stepSensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
                initialized = true
                loadFromPrefsLocked(sharedPrefs)
            }
            refreshPermissionAndSensorLocked(ctx)
        }
    }

    fun hasActivityRecognitionPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun refreshSensorStatus(context: Context) {
        init(context)
        synchronized(lock) {
            rolloverDayIfNeededLocked()
            refreshPermissionAndSensorLocked(context.applicationContext)
        }
    }

    fun setStepGoal(goal: Int) {
        val clamped = goal.coerceIn(HealthSnapshot.MIN_STEP_GOAL, HealthSnapshot.MAX_STEP_GOAL)
        synchronized(lock) {
            val updated = _snapshot.value.copy(stepGoal = clamped)
            _snapshot.value = updated
            prefs?.edit { putInt(KEY_STEP_GOAL, clamped) }
        }
    }

    fun adjustWaterGlasses(delta: Int) {
        synchronized(lock) {
            rolloverDayIfNeededLocked()
            val next = (_snapshot.value.waterGlassesToday + delta).coerceIn(0, 30)
            _snapshot.value = _snapshot.value.copy(waterGlassesToday = next)
            prefs?.edit { putInt(KEY_WATER_TODAY, next) }
        }
    }

    fun setWaterGoal(goal: Int) {
        val clamped = goal.coerceIn(1, 24)
        synchronized(lock) {
            _snapshot.value = _snapshot.value.copy(waterGoal = clamped)
            prefs?.edit { putInt(KEY_WATER_GOAL, clamped) }
        }
    }

    fun recordWearMinute(glassesConnected: Boolean, ringConnected: Boolean) {
        if (!glassesConnected && !ringConnected) return
        synchronized(lock) {
            rolloverDayIfNeededLocked()
            val current = _snapshot.value
            val nextGlasses = current.glassesWearMinutesToday + if (glassesConnected) 1 else 0
            val nextRing = current.ringWearMinutesToday + if (ringConnected) 1 else 0
            _snapshot.value = current.copy(
                glassesWearMinutesToday = nextGlasses,
                ringWearMinutesToday = nextRing,
            )
            prefs?.edit {
                putInt(KEY_GLASSES_WEAR_MIN, nextGlasses)
                putInt(KEY_RING_WEAR_MIN, nextRing)
            }
        }
    }

    fun logVital(
        type: VitalType,
        value: Float,
        source: String = "Manual",
        nowMs: Long = System.currentTimeMillis(),
    ): VitalEntry {
        val clamped = when (type) {
            VitalType.HEART_RATE -> value.coerceIn(30f, 230f)
            VitalType.SPO2 -> value.coerceIn(70f, 100f)
            VitalType.SLEEP -> value.coerceIn(0.5f, 20f)
        }
        val entry = VitalEntry(
            id = UUID.randomUUID().toString(),
            type = type,
            value = clamped,
            timestampMs = nowMs,
            source = source,
        )
        synchronized(lock) {
            val updated = (listOf(entry) + _snapshot.value.vitalEntries)
                .sortedByDescending { it.timestampMs }
                .take(MAX_VITAL_ENTRIES)
            _snapshot.value = _snapshot.value.copy(vitalEntries = updated)
            persistVitalsLocked(updated)
        }
        return entry
    }

    fun deleteVital(id: String) {
        synchronized(lock) {
            val updated = _snapshot.value.vitalEntries.filterNot { it.id == id }
            _snapshot.value = _snapshot.value.copy(vitalEntries = updated)
            persistVitalsLocked(updated)
        }
    }

    internal fun onStepCounterReading(rawCounter: Int, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            rolloverDayIfNeededLocked(nowMs)
            val prevSteps = _snapshot.value.stepsToday
            val prevBaseline = stepBaseline
            val (todaySteps, nextBaseline) = if (prevBaseline != null && rawCounter < prevBaseline) {
                stepRebootCarry = prevSteps
                HealthMetricsCalculator.computeDailySteps(rawCounter, prevBaseline, stepRebootCarry)
            } else {
                HealthMetricsCalculator.computeDailySteps(rawCounter, prevBaseline, stepRebootCarry)
            }
            stepBaseline = nextBaseline
            _snapshot.value = _snapshot.value.copy(
                stepsToday = todaySteps,
                lastStepUpdateMs = nowMs,
            )
            prefs?.edit {
                putString(KEY_DAY, _snapshot.value.dayKey)
                putInt(KEY_STEPS_TODAY, todaySteps)
                putInt(KEY_STEP_BASELINE, nextBaseline)
                putInt(KEY_STEP_REBOOT_CARRY, stepRebootCarry)
            }
        }
    }

    private fun refreshPermissionAndSensorLocked(ctx: Context) {
        val hasPerm = hasActivityRecognitionPermission(ctx)
        val hasSensor = stepSensor != null
        if (hasPerm && hasSensor && !isSensorRegistered) {
            try {
                isSensorRegistered = sensorManager?.registerListener(
                    stepListener,
                    stepSensor,
                    SensorManager.SENSOR_DELAY_NORMAL,
                ) == true
                Log.d(TAG, "Step counter sensor registered=$isSensorRegistered")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to register step sensor: ${e.message}")
                isSensorRegistered = false
            }
        } else if (!hasPerm && isSensorRegistered) {
            runCatching { sensorManager?.unregisterListener(stepListener) }
            isSensorRegistered = false
        }

        _snapshot.value = _snapshot.value.copy(
            hasStepSensor = hasSensor,
            hasActivityPermission = hasPerm,
            isStepTrackingActive = isSensorRegistered,
        )
    }

    private fun loadFromPrefsLocked(sharedPrefs: SharedPreferences) {
        val today = todayKey()
        val savedDay = sharedPrefs.getString(KEY_DAY, today) ?: today
        val isSameDay = savedDay == today
        val stepGoal = sharedPrefs.getInt(KEY_STEP_GOAL, HealthSnapshot.DEFAULT_STEP_GOAL)
            .coerceIn(HealthSnapshot.MIN_STEP_GOAL, HealthSnapshot.MAX_STEP_GOAL)
        val waterGoal = sharedPrefs.getInt(KEY_WATER_GOAL, HealthSnapshot.DEFAULT_WATER_GOAL)
            .coerceIn(1, 24)
        val vitals = deserializeVitals(sharedPrefs.getString(KEY_VITALS_JSON, null))

        if (isSameDay) {
            stepBaseline = sharedPrefs.getInt(KEY_STEP_BASELINE, -1).takeIf { it >= 0 }
            stepRebootCarry = sharedPrefs.getInt(KEY_STEP_REBOOT_CARRY, 0).coerceAtLeast(0)
            _snapshot.value = HealthSnapshot(
                dayKey = today,
                stepsToday = sharedPrefs.getInt(KEY_STEPS_TODAY, 0).coerceAtLeast(0),
                stepGoal = stepGoal,
                waterGlassesToday = sharedPrefs.getInt(KEY_WATER_TODAY, 0).coerceAtLeast(0),
                waterGoal = waterGoal,
                glassesWearMinutesToday = sharedPrefs.getInt(KEY_GLASSES_WEAR_MIN, 0).coerceAtLeast(0),
                ringWearMinutesToday = sharedPrefs.getInt(KEY_RING_WEAR_MIN, 0).coerceAtLeast(0),
                vitalEntries = vitals,
            )
        } else {
            stepBaseline = null
            stepRebootCarry = 0
            _snapshot.value = HealthSnapshot(
                dayKey = today,
                stepGoal = stepGoal,
                waterGoal = waterGoal,
                vitalEntries = vitals,
            )
            sharedPrefs.edit {
                putString(KEY_DAY, today)
                putInt(KEY_STEPS_TODAY, 0)
                remove(KEY_STEP_BASELINE)
                putInt(KEY_STEP_REBOOT_CARRY, 0)
                putInt(KEY_WATER_TODAY, 0)
                putInt(KEY_GLASSES_WEAR_MIN, 0)
                putInt(KEY_RING_WEAR_MIN, 0)
            }
        }
    }

    private fun rolloverDayIfNeededLocked(nowMs: Long = System.currentTimeMillis()) {
        val today = todayKey(nowMs)
        if (_snapshot.value.dayKey == today) return
        stepBaseline = null
        stepRebootCarry = 0
        _snapshot.value = _snapshot.value.copy(
            dayKey = today,
            stepsToday = 0,
            waterGlassesToday = 0,
            glassesWearMinutesToday = 0,
            ringWearMinutesToday = 0,
            lastStepUpdateMs = null,
        )
        prefs?.edit {
            putString(KEY_DAY, today)
            putInt(KEY_STEPS_TODAY, 0)
            remove(KEY_STEP_BASELINE)
            putInt(KEY_STEP_REBOOT_CARRY, 0)
            putInt(KEY_WATER_TODAY, 0)
            putInt(KEY_GLASSES_WEAR_MIN, 0)
            putInt(KEY_RING_WEAR_MIN, 0)
        }
    }

    private fun persistVitalsLocked(entries: List<VitalEntry>) {
        val sharedPrefs = prefs ?: return
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("type", entry.type.name)
                    put("value", entry.value.toDouble())
                    put("timestampMs", entry.timestampMs)
                    put("source", entry.source)
                },
            )
        }
        sharedPrefs.edit { putString(KEY_VITALS_JSON, arr.toString()) }
    }

    private fun deserializeVitals(raw: String?): List<VitalEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val typeName = obj.optString("type")
                    val type = VitalType.entries.firstOrNull { it.name == typeName } ?: continue
                    val value = obj.optDouble("value", Double.NaN)
                    if (value.isNaN()) continue
                    add(
                        VitalEntry(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            type = type,
                            value = value.toFloat(),
                            timestampMs = obj.optLong("timestampMs", 0L),
                            source = obj.optString("source").ifBlank { "Manual" },
                        ),
                    )
                }
            }.sortedByDescending { it.timestampMs }
        }.getOrDefault(emptyList())
    }

    private fun todayKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    internal fun resetForTesting(dayKey: String = todayKey()) {
        synchronized(lock) {
            if (isSensorRegistered) {
                runCatching { sensorManager?.unregisterListener(stepListener) }
                isSensorRegistered = false
            }
            prefs = null
            appContext = null
            sensorManager = null
            stepSensor = null
            initialized = false
            stepBaseline = null
            stepRebootCarry = 0
            _snapshot.value = HealthSnapshot(dayKey = dayKey)
        }
    }
}
