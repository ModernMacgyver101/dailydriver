package com.hardlinecoding.dailydriver.data

/**
 * Origin of a hardware touch, swipe, or button event.
 */
enum class GestureSource(val label: String) {
    R1_RING_DIRECT("Even R1 Ring"),
    R1_RING_VIA_GLASSES("Even R1 (via G2)"),
    GLASSES_TEMPLE("Glasses Temple"),
    SIMULATOR("Simulator");

    val isFromRing: Boolean
        get() = this == R1_RING_DIRECT || this == R1_RING_VIA_GLASSES
}

/**
 * Normalized hardware gestures supported by Even R1 Ring and Even G1/G2 glasses.
 */
enum class RingGestureType(
    val label: String,
    val engineAction: String,
    val isSwipe: Boolean,
    val isTap: Boolean,
) {
    SWIPE_UP("Swipe Up", "SWIPE_FORWARD", isSwipe = true, isTap = false),
    SWIPE_DOWN("Swipe Down", "SWIPE_BACK", isSwipe = true, isTap = false),
    SWIPE_LEFT("Swipe Left", "SWIPE_BACK", isSwipe = true, isTap = false),
    SWIPE_RIGHT("Swipe Right", "SWIPE_FORWARD", isSwipe = true, isTap = false),
    SINGLE_TAP("Single Tap", "TAP", isSwipe = false, isTap = true),
    DOUBLE_TAP("Double Tap", "DOUBLE_TAP", isSwipe = false, isTap = true),
    TRIPLE_TAP("Triple Tap", "TRIPLE_TAP", isSwipe = false, isTap = true),
    HOLD("Hold", "LONG_PRESS", isSwipe = false, isTap = false);

    fun invertedIfNeeded(invertSwipe: Boolean): RingGestureType {
        if (!invertSwipe) return this
        return when (this) {
            SWIPE_UP -> SWIPE_DOWN
            SWIPE_DOWN -> SWIPE_UP
            SWIPE_LEFT -> SWIPE_RIGHT
            SWIPE_RIGHT -> SWIPE_LEFT
            else -> this
        }
    }
}

/**
 * Immutable record of a recognized hardware gesture for UI feedback and telemetry.
 */
data class RingGestureEvent(
    val id: Long,
    val type: RingGestureType,
    val source: GestureSource,
    val rawGestureName: String,
    val timestampMs: Long,
    val actionDescription: String = "",
)

/**
 * Recognizes, normalizes, and deduplicates swipe and tap gestures from the Even R1 Ring
 * (both direct BLE from [com.mentra.bluetoothsdk.controllers.R1] and G2-relayed events with
 * `source == 2` from [com.mentra.bluetoothsdk.sgcs.G2]) as well as glasses temple touch input.
 *
 * Key responsibilities:
 * 1. Source classification: distinguishes Even R1 direct BLE, Even R1 relayed through G2,
 *    and glasses temple touches.
 * 2. Deduplication: prevents double-firing when the SDK dispatches both `onTouch` and
 *    `onSwipe` for a swipe event, or when the R1 ring delivers the same gesture over both
 *    direct BLE and G2 relay simultaneously.
 * 3. Triple-tap synthesis: detects 3 rapid single taps (or double-tap + single-tap) within
 *    [tripleTapWindowMs] so firmware that only emits single/double tap can still trigger
 *    triple-tap actions.
 * 4. Optional swipe inversion for left/right-hand ring orientation.
 */
class RingGestureRecognizer(
    private val dedupWindowMs: Long = DEFAULT_DEDUP_WINDOW_MS,
    private val tripleTapWindowMs: Long = DEFAULT_TRIPLE_TAP_WINDOW_MS,
) {
    private var nextEventId: Long = 1L
    private var lastEmittedType: RingGestureType? = null
    private var lastEmittedSource: GestureSource? = null
    private var lastEmittedAtMs: Long = -1L

    private val recentTapTimestamps = ArrayDeque<Long>()
    private var lastDoubleTapAtMs: Long = -1L

    fun reset() {
        lastEmittedType = null
        lastEmittedSource = null
        lastEmittedAtMs = -1L
        recentTapTimestamps.clear()
        lastDoubleTapAtMs = -1L
    }

    /**
     * Processes a raw SDK touch/swipe/button callback and returns a [RingGestureEvent]
     * if it represents a valid, non-duplicate user gesture, or `null` if ignored/deduplicated.
     */
    fun process(
        deviceModel: String?,
        rawGestureName: String?,
        eventSource: Int? = null,
        isSwipe: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
        invertSwipe: Boolean = false,
        explicitSource: GestureSource? = null,
    ): RingGestureEvent? {
        val parsed = parseGestureType(rawGestureName, isSwipe) ?: return null
        val effectiveType = parsed.invertedIfNeeded(invertSwipe)
        val source = explicitSource ?: classifySource(deviceModel, eventSource)

        // Deduplicate:
        // - SDK fires both onTouch and onSwipe for the same swipe event (same type & source)
        // - When R1 is paired to both phone BLE and G2 simultaneously, both paths can deliver
        //   the same ring gesture within ~50-220ms.
        if (lastEmittedAtMs >= 0L && effectiveType == lastEmittedType) {
            val dt = timestampMs - lastEmittedAtMs
            val sameOrBothRing = (source == lastEmittedSource) ||
                (source.isFromRing && lastEmittedSource?.isFromRing == true)
            // Same-source single taps don't suffer from dual-path R1 BLE + G2 relay latency,
            // so use a tighter dedup window so rapid human triple-taps (150-350ms) on either
            // the glasses temple or the Even R1 ring aren't dropped.
            val effectiveDedupMs = if (source == lastEmittedSource && effectiveType == RingGestureType.SINGLE_TAP) {
                minOf(dedupWindowMs, TEMPLE_TAP_DEDUP_WINDOW_MS)
            } else {
                dedupWindowMs
            }
            if (dt in 0L..effectiveDedupMs && sameOrBothRing) {
                return null
            }
        }

        // Triple-tap synthesis for rapid taps from firmware that emits only single/double tap
        val resolvedType = resolveMultiTap(effectiveType, timestampMs)

        lastEmittedType = effectiveType
        lastEmittedSource = source
        lastEmittedAtMs = timestampMs

        return RingGestureEvent(
            id = nextEventId++,
            type = resolvedType,
            source = source,
            rawGestureName = rawGestureName?.trim().orEmpty().ifBlank { resolvedType.name.lowercase() },
            timestampMs = timestampMs,
        )
    }

    private fun resolveMultiTap(type: RingGestureType, timestampMs: Long): RingGestureType {
        return when (type) {
            RingGestureType.SINGLE_TAP -> {
                // Double-tap followed quickly by a single tap -> triple tap
                if (lastDoubleTapAtMs >= 0L && (timestampMs - lastDoubleTapAtMs) in 1L..DOUBLE_PLUS_SINGLE_WINDOW_MS) {
                    lastDoubleTapAtMs = -1L
                    recentTapTimestamps.clear()
                    return RingGestureType.TRIPLE_TAP
                }
                while (recentTapTimestamps.isNotEmpty() && (timestampMs - recentTapTimestamps.first()) > tripleTapWindowMs) {
                    recentTapTimestamps.removeFirst()
                }
                recentTapTimestamps.addLast(timestampMs)
                if (recentTapTimestamps.size >= 3) {
                    recentTapTimestamps.clear()
                    RingGestureType.TRIPLE_TAP
                } else {
                    RingGestureType.SINGLE_TAP
                }
            }

            RingGestureType.DOUBLE_TAP -> {
                recentTapTimestamps.clear()
                lastDoubleTapAtMs = timestampMs
                RingGestureType.DOUBLE_TAP
            }

            RingGestureType.TRIPLE_TAP -> {
                recentTapTimestamps.clear()
                lastDoubleTapAtMs = -1L
                RingGestureType.TRIPLE_TAP
            }

            else -> {
                recentTapTimestamps.clear()
                lastDoubleTapAtMs = -1L
                type
            }
        }
    }

    companion object {
        const val DEFAULT_DEDUP_WINDOW_MS = 240L
        const val TEMPLE_TAP_DEDUP_WINDOW_MS = 110L
        const val DEFAULT_TRIPLE_TAP_WINDOW_MS = 1_100L
        private const val DOUBLE_PLUS_SINGLE_WINDOW_MS = 650L

        /** G2 SysEvent field 2 value indicating the Even R1 Ring controller. */
        const val G2_EVENT_SOURCE_RING = 2

        /** Even R1 BLE gesture notification marker byte. */
        const val R1_GESTURE_MARKER: Byte = 0xFF.toByte()

        fun classifySource(deviceModel: String?, eventSource: Int?): GestureSource {
            if (eventSource == G2_EVENT_SOURCE_RING) {
                return GestureSource.R1_RING_VIA_GLASSES
            }
            val model = deviceModel?.trim().orEmpty()
            if (model.contains("R1", ignoreCase = true) || model.contains("ring", ignoreCase = true)) {
                return GestureSource.R1_RING_DIRECT
            }
            return GestureSource.GLASSES_TEMPLE
        }

        fun parseGestureType(rawGestureName: String?, isSwipe: Boolean): RingGestureType? {
            val normalized = rawGestureName?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_')
            if (normalized.isNullOrBlank()) {
                return if (isSwipe) RingGestureType.SWIPE_UP else null
            }
            return when (normalized) {
                "single_tap", "tap", "click", "short_press", "short" -> RingGestureType.SINGLE_TAP
                "double_tap", "double_click", "double_press" -> RingGestureType.DOUBLE_TAP
                "triple_tap", "triple_click", "triple_press" -> RingGestureType.TRIPLE_TAP
                "hold", "long_press", "long", "press_hold" -> RingGestureType.HOLD
                "swipe_up", "swipe_forward", "scroll_top", "scroll_up", "next" -> RingGestureType.SWIPE_UP
                "swipe_down", "swipe_back", "scroll_bottom", "scroll_down", "prev", "previous" -> RingGestureType.SWIPE_DOWN
                "swipe_left" -> RingGestureType.SWIPE_LEFT
                "swipe_right" -> RingGestureType.SWIPE_RIGHT
                // System lifecycle events emitted by Even G2 firmware — never treat as user gestures
                "foreground_enter", "foreground_exit", "system_exit", "abnormal_exit" -> null
                else -> when {
                    normalized.contains("swipe") && (normalized.contains("down") || normalized.contains("back")) ->
                        RingGestureType.SWIPE_DOWN
                    normalized.contains("swipe") && normalized.contains("left") ->
                        RingGestureType.SWIPE_LEFT
                    normalized.contains("swipe") && normalized.contains("right") ->
                        RingGestureType.SWIPE_RIGHT
                    normalized.contains("swipe") || isSwipe ->
                        RingGestureType.SWIPE_UP
                    normalized.contains("tap") || normalized.contains("click") ->
                        RingGestureType.SINGLE_TAP
                    else -> null
                }
            }
        }

        /**
         * Parses a raw Even R1 BLE notification payload (`[0xFF, type, param]`), either at
         * offset 0 or embedded inside a longer packet.
         */
        fun parseRawR1Packet(data: ByteArray): RingGestureType? {
            if (data.size < 3) return null
            val markerIdx = data.indexOfFirst { it == R1_GESTURE_MARKER }
            if (markerIdx < 0 || markerIdx + 2 >= data.size) return null
            val typeByte = data[markerIdx + 1].toInt() and 0xFF
            val paramByte = data[markerIdx + 2].toInt() and 0xFF
            return when (typeByte) {
                0x03 -> RingGestureType.HOLD
                0x04 -> when (paramByte) {
                    0x01 -> RingGestureType.SINGLE_TAP
                    0x02 -> RingGestureType.DOUBLE_TAP
                    0x03 -> RingGestureType.TRIPLE_TAP
                    else -> null
                }
                0x05 -> if (paramByte < 0x80) RingGestureType.SWIPE_UP else RingGestureType.SWIPE_DOWN
                else -> null
            }
        }
    }
}
