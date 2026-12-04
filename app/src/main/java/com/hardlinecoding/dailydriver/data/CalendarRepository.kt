package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class CalendarEventItem(
    val id: Long,
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isAllDay: Boolean,
    val location: String? = null,
) {
    fun hudLine(nowMs: Long = System.currentTimeMillis(), maxChars: Int = 38): String {
        val timePrefix = formatCompactPrefix(nowMs)
        val combined = "$timePrefix $title"
        return if (combined.length <= maxChars) combined else combined.take(maxChars - 1).trimEnd() + "…"
    }

    fun formatCompactPrefix(nowMs: Long = System.currentTimeMillis()): String {
        if (isAllDay) return "All day"
        if (startTimeMs <= nowMs && endTimeMs > nowMs) return "Now"
        val sameDay = isSameDay(nowMs, startTimeMs)
        val pattern = if (sameDay) "HH:mm" else "EEE HH:mm"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(startTimeMs))
    }

    fun formatPhoneTimeRange(nowMs: Long = System.currentTimeMillis()): String {
        if (isAllDay) {
            return if (isSameDay(nowMs, startTimeMs)) "Today · All day"
            else SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(startTimeMs)) + " · All day"
        }
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val startStr = timeFmt.format(Date(startTimeMs))
        val endStr = timeFmt.format(Date(endTimeMs))
        return when {
            startTimeMs <= nowMs && endTimeMs > nowMs -> "Now · until $endStr"
            isSameDay(nowMs, startTimeMs) -> "Today · $startStr – $endStr"
            else -> {
                val dayStr = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(startTimeMs))
                "$dayStr · $startStr"
            }
        }
    }

    private fun isSameDay(aMs: Long, bMs: Long): Boolean {
        val calA = Calendar.getInstance().apply { timeInMillis = aMs }
        val calB = Calendar.getInstance().apply { timeInMillis = bMs }
        return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
            calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
    }
}

object CalendarRepository {
    private const val TAG = "CalendarRepository"
    private const val REFRESH_INTERVAL_MS = 2 * 60 * 1000L // 2 minutes
    private const val LOOKAHEAD_MS = 7L * 24L * 60L * 60L * 1000L // 7 days
    private const val ONGOING_GRACE_MS = 15L * 60L * 1000L // Include events started recently
    private const val MAX_EVENTS = 10

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _events = MutableStateFlow<List<CalendarEventItem>>(emptyList())
    val events: StateFlow<List<CalendarEventItem>> = _events.asStateFlow()

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    @Volatile
    private var lastFetchMs: Long = 0L

    @Volatile
    private var isFetching: Boolean = false

    fun hasCalendarPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context.applicationContext,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED

    fun refresh(
        context: Context,
        force: Boolean = false,
        onUpdated: (() -> Unit)? = null,
    ) {
        val appContext = context.applicationContext
        val granted = hasCalendarPermission(appContext)
        _hasPermission.value = granted
        if (!granted) {
            _events.value = emptyList()
            return
        }

        val now = System.currentTimeMillis()
        if (!force && (isFetching || (now - lastFetchMs) < REFRESH_INTERVAL_MS)) {
            return
        }
        isFetching = true

        scope.launch {
            try {
                val loaded = queryUpcomingEvents(appContext, now)
                _events.value = loaded
                lastFetchMs = System.currentTimeMillis()
                onUpdated?.invoke()
            } catch (e: SecurityException) {
                Log.w(TAG, "Calendar permission denied: ${e.message}")
                _hasPermission.value = false
                _events.value = emptyList()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load calendar events: ${e.message}")
            } finally {
                isFetching = false
            }
        }
    }

    private fun queryUpcomingEvents(context: Context, nowMs: Long): List<CalendarEventItem> {
        val startWindow = nowMs - ONGOING_GRACE_MS
        val endWindow = nowMs + LOOKAHEAD_MS

        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, startWindow)
        ContentUris.appendId(builder, endWindow)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        )

        val results = mutableListOf<CalendarEventItem>()
        context.contentResolver.query(
            builder.build(),
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
            val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
            val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
            val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
            val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
            val locIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)

            while (cursor.moveToNext() && results.size < MAX_EVENTS) {
                val end = if (endIdx >= 0) cursor.getLong(endIdx) else 0L
                val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false
                // Skip events that have already ended (unless all-day covering today)
                if (!allDay && end > 0L && end < nowMs) continue

                val id = if (idIdx >= 0) cursor.getLong(idIdx) else results.size.toLong()
                val title = (if (titleIdx >= 0) cursor.getString(titleIdx) else null)
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?: "(No Title)"
                val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else nowMs
                val location = (if (locIdx >= 0) cursor.getString(locIdx) else null)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }

                results += CalendarEventItem(
                    id = id,
                    title = title,
                    startTimeMs = begin,
                    endTimeMs = if (end >= begin) end else begin,
                    isAllDay = allDay,
                    location = location,
                )
            }
        }
        return results
    }
}
