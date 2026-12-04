package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persistent repository for recorded meeting transcripts and AI-generated summaries.
 */
object MeetingRepository {
    private const val PREFS_NAME = "dailydriver_meetings"
    private const val KEY_MEETINGS_JSON = "meetings_json"
    private const val MAX_STORED_MEETINGS = 50

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var initialized = false

    private val _meetings = MutableStateFlow<List<MeetingRecord>>(emptyList())
    val meetings: StateFlow<List<MeetingRecord>> = _meetings.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs
            initialized = true
            _meetings.value = sortByMostRecent(
                deserializeMeetings(sharedPrefs.getString(KEY_MEETINGS_JSON, null)),
            )
        }
    }

    fun getMeeting(id: String): MeetingRecord? =
        _meetings.value.firstOrNull { it.id == id }

    fun createMeeting(
        title: String = defaultMeetingTitle(),
        nowMs: Long = System.currentTimeMillis(),
    ): MeetingRecord {
        val meeting = MeetingRecord(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { defaultMeetingTitle(nowMs) },
            startedAtMs = nowMs,
        )
        synchronized(lock) {
            val updated = sortByMostRecent(_meetings.value + meeting).take(MAX_STORED_MEETINGS)
            _meetings.value = updated
            persistLocked(updated)
        }
        return meeting
    }

    fun appendSegment(
        meetingId: String,
        segment: MeetingTranscriptSegment,
        durationSeconds: Long,
    ): MeetingRecord? {
        synchronized(lock) {
            var target: MeetingRecord? = null
            val updated = _meetings.value.map { meeting ->
                if (meeting.id == meetingId) {
                    meeting.copy(
                        segments = meeting.segments + segment,
                        durationSeconds = maxOf(meeting.durationSeconds, durationSeconds),
                    ).also { target = it }
                } else {
                    meeting
                }
            }
            if (target != null) {
                val sorted = sortByMostRecent(updated)
                _meetings.value = sorted
                persistLocked(sorted)
            }
            return target
        }
    }

    fun finishMeeting(
        meetingId: String,
        durationSeconds: Long,
        endedAtMs: Long = System.currentTimeMillis(),
    ): MeetingRecord? {
        synchronized(lock) {
            var target: MeetingRecord? = null
            val updated = _meetings.value.map { meeting ->
                if (meeting.id == meetingId) {
                    meeting.copy(
                        endedAtMs = endedAtMs,
                        durationSeconds = maxOf(meeting.durationSeconds, durationSeconds),
                    ).also { target = it }
                } else {
                    meeting
                }
            }
            if (target != null) {
                val sorted = sortByMostRecent(updated)
                _meetings.value = sorted
                persistLocked(sorted)
            }
            return target
        }
    }

    fun updateTitle(meetingId: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        synchronized(lock) {
            val updated = _meetings.value.map { meeting ->
                if (meeting.id == meetingId) meeting.copy(title = trimmed) else meeting
            }
            _meetings.value = updated
            persistLocked(updated)
        }
    }

    fun updateSummary(
        meetingId: String,
        parsed: ParsedMeetingSummary,
        modelName: String,
        generatedAtMs: Long = System.currentTimeMillis(),
    ): MeetingRecord? {
        synchronized(lock) {
            var target: MeetingRecord? = null
            val updated = _meetings.value.map { meeting ->
                if (meeting.id == meetingId) {
                    meeting.copy(
                        summary = parsed.summary,
                        keyPoints = parsed.keyPoints,
                        actionItems = parsed.actionItems,
                        summaryModel = modelName,
                        summaryGeneratedAtMs = generatedAtMs,
                    ).also { target = it }
                } else {
                    meeting
                }
            }
            if (target != null) {
                _meetings.value = updated
                persistLocked(updated)
            }
            return target
        }
    }

    fun deleteMeeting(meetingId: String) {
        synchronized(lock) {
            val updated = _meetings.value.filterNot { it.id == meetingId }
            if (updated.size != _meetings.value.size) {
                _meetings.value = updated
                persistLocked(updated)
            }
        }
    }

    internal fun resetForTesting(initial: List<MeetingRecord> = emptyList()) {
        synchronized(lock) {
            prefs = null
            initialized = false
            _meetings.value = sortByMostRecent(initial)
        }
    }

    private fun sortByMostRecent(items: List<MeetingRecord>): List<MeetingRecord> =
        items.sortedByDescending { it.startedAtMs }

    private fun persistLocked(items: List<MeetingRecord>) {
        prefs?.edit {
            putString(KEY_MEETINGS_JSON, serializeMeetings(items))
        }
    }

    internal fun serializeMeetings(items: List<MeetingRecord>): String {
        val array = JSONArray()
        items.forEach { meeting ->
            val segArray = JSONArray()
            meeting.segments.forEach { seg ->
                segArray.put(
                    JSONObject()
                        .put("id", seg.id)
                        .put("text", seg.text)
                        .put("timestampMs", seg.timestampMs)
                        .put("offsetSeconds", seg.offsetSeconds)
                        .put("source", seg.source),
                )
            }
            val kpArray = JSONArray().apply { meeting.keyPoints.forEach { put(it) } }
            val aiArray = JSONArray().apply { meeting.actionItems.forEach { put(it) } }
            val obj = JSONObject()
                .put("id", meeting.id)
                .put("title", meeting.title)
                .put("startedAtMs", meeting.startedAtMs)
                .put("durationSeconds", meeting.durationSeconds)
                .put("segments", segArray)
                .put("summary", meeting.summary)
                .put("keyPoints", kpArray)
                .put("actionItems", aiArray)
                .put("summaryModel", meeting.summaryModel)
            meeting.endedAtMs?.let { obj.put("endedAtMs", it) }
            meeting.summaryGeneratedAtMs?.let { obj.put("summaryGeneratedAtMs", it) }
            array.put(obj)
        }
        return array.toString()
    }

    internal fun deserializeMeetings(raw: String?): List<MeetingRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val segArray = obj.optJSONArray("segments")
                    val segments = buildList {
                        if (segArray != null) {
                            for (j in 0 until segArray.length()) {
                                val sObj = segArray.optJSONObject(j) ?: continue
                                val text = sObj.optString("text", "").trim()
                                if (text.isNotEmpty()) {
                                    add(
                                        MeetingTranscriptSegment(
                                            id = sObj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                            text = text,
                                            timestampMs = sObj.optLong("timestampMs", 0L),
                                            offsetSeconds = sObj.optLong("offsetSeconds", 0L),
                                            source = sObj.optString("source", "Phone Mic"),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    add(
                        MeetingRecord(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            title = obj.optString("title", "Untitled Meeting").ifBlank { "Untitled Meeting" },
                            startedAtMs = obj.optLong("startedAtMs", 0L),
                            endedAtMs = if (obj.has("endedAtMs")) obj.optLong("endedAtMs") else null,
                            durationSeconds = obj.optLong("durationSeconds", 0L),
                            segments = segments,
                            summary = obj.optString("summary", ""),
                            keyPoints = readStringArray(obj.optJSONArray("keyPoints")),
                            actionItems = readStringArray(obj.optJSONArray("actionItems")),
                            summaryModel = obj.optString("summaryModel", ""),
                            summaryGeneratedAtMs = if (obj.has("summaryGeneratedAtMs")) {
                                obj.optLong("summaryGeneratedAtMs")
                            } else {
                                null
                            },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun readStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }
}
