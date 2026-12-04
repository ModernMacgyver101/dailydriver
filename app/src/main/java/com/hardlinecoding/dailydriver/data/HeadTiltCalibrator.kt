package com.hardlinecoding.dailydriver.data

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Immutable 3D vector for gravity-normalized IMU accelerometer samples (`|v| ≈ 1.0` at rest).
 */
data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float,
) {
    fun magnitude(): Float = sqrt((x * x) + (y * y) + (z * z))

    fun normalized(): Vec3? {
        val m = magnitude()
        if (!m.isFinite() || m < 1e-4f) return null
        return Vec3(x / m, y / m, z / m)
    }

    fun dot(other: Vec3): Float = (x * other.x) + (y * other.y) + (z * other.z)

    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)

    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)

    operator fun times(scalar: Float): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)

    fun lerp(target: Vec3, alpha: Float): Vec3 {
        val a = alpha.coerceIn(0f, 1f)
        val inv = 1f - a
        return Vec3(
            x = x * inv + target.x * a,
            y = y * inv + target.y * a,
            z = z * inv + target.z * a,
        )
    }
}

enum class CalibrationStep {
    IDLE,
    CAPTURING_LEVEL,
    AWAITING_UP_TILT,
    CAPTURING_UP_TILT,
    COMPLETED,
}

enum class HeadTiltTransition {
    NONE,
    WOKE_UP,
    TILTED_DOWN,
}

data class HeadTiltReading(
    val pitchDegrees: Float,
    val isTiltedUp: Boolean,
    val transition: HeadTiltTransition,
)

/**
 * Orientation-independent 3D head-level and upward-tilt calibration.
 *
 * Capturing the unit gravity vector at level (`levelGravity`) plus an upward-tilt reference
 * yields an orthonormal `(levelGravity, upTangent)` plane in the glasses' own IMU frame:
 *   - Looking straight ahead => `0°`
 *   - Tilting head UP => positive degrees (`+°`)
 *   - Looking DOWN => negative degrees (`-°`)
 *   - Sideways head roll => ~`0°` (orthogonal to `upTangent`, rejected automatically)
 */
data class HeadTiltCalibration(
    val levelGravity: Vec3? = null,
    val upTangent: Vec3? = null,
    val calibratedAtMs: Long? = null,
) {
    val isLevelCalibrated: Boolean
        get() = levelGravity != null

    val isFullyCalibrated: Boolean
        get() = levelGravity != null && upTangent != null

    /**
     * Computes head pitch relative to calibrated level in degrees.
     * Returns signed degrees (`+` = up, `-` = down) when fully calibrated, or unsigned
     * angular deflection from level when only Step 1 (level) has been calibrated.
     */
    fun computePitchDegrees(sample: Vec3): Float? {
        val g0 = levelGravity ?: return null
        val g = sample.normalized() ?: return null
        val u = upTangent
        return if (u != null) {
            val cosTerm = g.dot(g0)
            val sinTerm = g.dot(u)
            (atan2(sinTerm.toDouble(), cosTerm.toDouble()) * (180.0 / PI)).toFloat()
        } else {
            val dot = g.dot(g0).coerceIn(-1f, 1f)
            (acos(dot.toDouble()) * (180.0 / PI)).toFloat()
        }
    }

    /**
     * Completes Step 2 by computing the unit upward-tilt tangent vector orthogonal to [levelGravity].
     * Returns null if the user tilted less than ~5 degrees from level so an invalid axis isn't saved.
     */
    fun withUpTiltSamples(
        samples: List<Vec3>,
        timestampMs: Long = System.currentTimeMillis(),
    ): HeadTiltCalibration? {
        val g0 = levelGravity ?: return null
        val gUp = averageNormalized(samples) ?: return null
        val projection = gUp.dot(g0)
        val tangent = gUp - (g0 * projection)
        // sin(5 deg) ≈ 0.087; require at least ~5° of real tilt to establish a clean upward axis
        if (tangent.magnitude() < 0.085f) return null
        val unitUp = tangent.normalized() ?: return null
        return copy(
            upTangent = unitUp,
            calibratedAtMs = timestampMs,
        )
    }

    companion object {
        fun averageNormalized(samples: List<Vec3>): Vec3? {
            if (samples.isEmpty()) return null
            var sx = 0f
            var sy = 0f
            var sz = 0f
            var count = 0
            for (s in samples) {
                val mag = s.magnitude()
                // Prefer near-1g samples during calibration if available
                if (mag < 0.5f || mag > 1.6f) continue
                val n = s.normalized() ?: continue
                sx += n.x
                sy += n.y
                sz += n.z
                count++
            }
            // Fallback to all valid samples if every sample had dynamic acceleration
            if (count == 0) {
                for (s in samples) {
                    val n = s.normalized() ?: continue
                    sx += n.x
                    sy += n.y
                    sz += n.z
                    count++
                }
            }
            if (count == 0) return null
            return Vec3(sx / count, sy / count, sz / count).normalized()
        }

        /**
         * Builds a level calibration from a batch of level-head IMU samples.
         * If [existingUpTangent] is provided, it is re-orthogonalized against the new level vector
         * so quick re-leveling preserves signed up/down pitch detection.
         */
        fun fromLevelSamples(
            samples: List<Vec3>,
            existingUpTangent: Vec3? = null,
            timestampMs: Long = System.currentTimeMillis(),
        ): HeadTiltCalibration? {
            val g0 = averageNormalized(samples) ?: return null
            val preservedUp = existingUpTangent?.let { prev ->
                val ortho = prev - (g0 * prev.dot(g0))
                if (ortho.magnitude() >= 0.2f) ortho.normalized() else null
            }
            return HeadTiltCalibration(
                levelGravity = g0,
                upTangent = preservedUp,
                calibratedAtMs = timestampMs,
            )
        }
    }
}

/**
 * Sample-rate-adaptive head tilt tracker.
 *
 * On Even G2 hardware, IMU packets arrive at ~1 Hz (~1000 ms interval) already filtered by
 * firmware. Applying a fixed low-alpha EMA + dwell delay to a 1 Hz stream caused 5–10s latency.
 *
 * Instead, this tracker measures the live inter-sample interval `dtMs`:
 * - **Low-rate stream (`dtMs >= 400ms`, e.g. G2 ~1 Hz)**: uses direct orientation (`alpha = 1.0`)
 *   and triggers immediately (`0 ms` extra dwell) on the first steady (~1g) sample crossing the
 *   threshold, cutting latency from 5–10s down to the single sample interval (~0.5–1.0s).
 * - **High-rate stream (`dtMs < 400ms`, e.g. 5–20 Hz)**: applies a fast time-constant EMA
 *   (`tau = 120ms`) and brief dwell (`wakeDwellMs` / `dismissDwellMs`) to prevent jitter.
 */
class HeadTiltTracker(
    private val fastStreamTauMs: Float = 120f,
    private val hysteresisDegrees: Float = 4f,
    private val wakeDwellMs: Long = 120L,
    private val dismissDwellMs: Long = 180L,
    private val lowRateThresholdMs: Long = 400L,
) {
    private var smoothedGravity: Vec3? = null
    private var lastSampleMs: Long? = null
    private var smoothedIntervalMs: Float? = null
    private var isTiltedUp: Boolean = false
    private var wakeConditionSinceMs: Long? = null
    private var dismissConditionSinceMs: Long? = null

    fun reset() {
        smoothedGravity = null
        lastSampleMs = null
        smoothedIntervalMs = null
        isTiltedUp = false
        wakeConditionSinceMs = null
        dismissConditionSinceMs = null
    }

    fun update(
        rawSample: Vec3,
        calibration: HeadTiltCalibration,
        targetAngleDegrees: Int,
        nowMs: Long,
    ): HeadTiltReading? {
        val mag = rawSample.magnitude()
        val norm = rawSample.normalized() ?: return null

        val prevMs = lastSampleMs
        val dtMs = if (prevMs != null && nowMs > prevMs) (nowMs - prevMs) else null
        lastSampleMs = nowMs

        if (dtMs != null && dtMs in 10L..5_000L) {
            smoothedIntervalMs = smoothedIntervalMs?.let { (it * 0.6f) + (dtMs * 0.4f) } ?: dtMs.toFloat()
        }

        val isLowRateStream = (smoothedIntervalMs ?: dtMs?.toFloat() ?: 1_000f) >= lowRateThresholdMs

        // Ignore high-G linear shock frames (e.g. setting glasses down / abrupt bump) for transitions
        val isSteadyGravity = mag in 0.65f..1.45f

        val prev = smoothedGravity
        val smoothed = when {
            prev == null -> norm
            !isSteadyGravity -> prev // hold last steady orientation during brief shock
            isLowRateStream -> norm // 1 Hz firmware output is already steady; zero EMA lag
            else -> {
                val dt = (dtMs ?: 100L).toFloat().coerceAtLeast(1f)
                val alpha = (1.0 - exp((-dt / fastStreamTauMs).toDouble())).toFloat().coerceIn(0.25f, 1f)
                prev.lerp(norm, alpha).normalized() ?: norm
            }
        }
        smoothedGravity = smoothed

        val pitch = calibration.computePitchDegrees(smoothed) ?: return null
        if (!isSteadyGravity) {
            return HeadTiltReading(
                pitchDegrees = pitch,
                isTiltedUp = isTiltedUp,
                transition = HeadTiltTransition.NONE,
            )
        }

        val wakeThreshold = targetAngleDegrees.coerceAtLeast(5).toFloat()
        val dismissThreshold = if (wakeThreshold <= hysteresisDegrees + 2f) {
            wakeThreshold * 0.5f
        } else {
            wakeThreshold - hysteresisDegrees
        }

        // On ~1 Hz streams, waiting for a second sample adds an entire +1s delay unnecessarily
        val effectiveWakeDwell = if (isLowRateStream) 0L else wakeDwellMs
        val effectiveDismissDwell = if (isLowRateStream) 0L else dismissDwellMs

        var transition = HeadTiltTransition.NONE

        if (!isTiltedUp) {
            dismissConditionSinceMs = null
            if (pitch >= wakeThreshold) {
                if (effectiveWakeDwell <= 0L) {
                    isTiltedUp = true
                    wakeConditionSinceMs = null
                    transition = HeadTiltTransition.WOKE_UP
                } else {
                    val started = wakeConditionSinceMs
                    if (started == null) {
                        wakeConditionSinceMs = nowMs
                    } else if (nowMs - started >= effectiveWakeDwell) {
                        isTiltedUp = true
                        wakeConditionSinceMs = null
                        transition = HeadTiltTransition.WOKE_UP
                    }
                }
            } else {
                wakeConditionSinceMs = null
            }
        } else {
            wakeConditionSinceMs = null
            if (pitch <= dismissThreshold) {
                if (effectiveDismissDwell <= 0L) {
                    isTiltedUp = false
                    dismissConditionSinceMs = null
                    transition = HeadTiltTransition.TILTED_DOWN
                } else {
                    val started = dismissConditionSinceMs
                    if (started == null) {
                        dismissConditionSinceMs = nowMs
                    } else if (nowMs - started >= effectiveDismissDwell) {
                        isTiltedUp = false
                        dismissConditionSinceMs = null
                        transition = HeadTiltTransition.TILTED_DOWN
                    }
                }
            } else {
                dismissConditionSinceMs = null
            }
        }

        return HeadTiltReading(
            pitchDegrees = pitch,
            isTiltedUp = isTiltedUp,
            transition = transition,
        )
    }
}
