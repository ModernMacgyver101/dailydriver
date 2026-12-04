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

data class NoteItem(
    val id: String,
    val title: String,
    val body: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
) {
    val displayTitle: String
        get() = title.trim().ifBlank {
            body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(36)
                ?: "Untitled Note"
        }

    fun snippet(maxChars: Int = 60): String {
        val cleaned = body.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars - 1).trimEnd() + "…"
    }

    fun hudLine(maxChars: Int = 36): String {
        val heading = displayTitle
        val preview = if (title.isNotBlank()) snippet(maxChars) else ""
        val combined = when {
            preview.isNotEmpty() && !preview.equals(heading, ignoreCase = true) -> "$heading: $preview"
            else -> heading
        }
        return if (combined.length <= maxChars) combined else combined.take(maxChars - 1).trimEnd() + "…"
    }
}

object NotesRepository {
    private const val PREFS_NAME = "dailydriver_notes"
    private const val KEY_NOTES_JSON = "notes_json"

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var initialized = false

    private val _notes = MutableStateFlow<List<NoteItem>>(emptyList())
    val notes: StateFlow<List<NoteItem>> = _notes.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs
            initialized = true
            val raw = sharedPrefs.getString(KEY_NOTES_JSON, null)
            _notes.value = sortByMostRecent(deserializeNotes(raw))
        }
    }

    fun recentNotes(limit: Int = 5): List<NoteItem> =
        sortByMostRecent(_notes.value).take(limit.coerceAtLeast(0))

    fun addNote(
        title: String,
        body: String,
        nowMs: Long = System.currentTimeMillis(),
    ): NoteItem {
        val trimmedTitle = title.trim()
        val trimmedBody = body.trim()
        val note = NoteItem(
            id = UUID.randomUUID().toString(),
            title = trimmedTitle,
            body = trimmedBody,
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        synchronized(lock) {
            val updated = sortByMostRecent(_notes.value + note)
            _notes.value = updated
            persistLocked(updated)
        }
        return note
    }

    fun updateNote(
        id: String,
        title: String,
        body: String,
        nowMs: Long = System.currentTimeMillis(),
    ): NoteItem? {
        var result: NoteItem? = null
        synchronized(lock) {
            val updated = _notes.value.map { existing ->
                if (existing.id == id) {
                    existing.copy(
                        title = title.trim(),
                        body = body.trim(),
                        updatedAtMs = nowMs,
                    ).also { result = it }
                } else {
                    existing
                }
            }
            if (result != null) {
                val sorted = sortByMostRecent(updated)
                _notes.value = sorted
                persistLocked(sorted)
            }
        }
        return result
    }

    fun deleteNote(id: String) {
        synchronized(lock) {
            val updated = _notes.value.filterNot { it.id == id }
            if (updated.size != _notes.value.size) {
                _notes.value = updated
                persistLocked(updated)
            }
        }
    }

    internal fun resetForTesting(initial: List<NoteItem> = emptyList()) {
        synchronized(lock) {
            prefs = null
            initialized = false
            _notes.value = sortByMostRecent(initial)
        }
    }

    private fun persistLocked(items: List<NoteItem>) {
        prefs?.edit {
            putString(KEY_NOTES_JSON, serializeNotes(items))
        }
    }

    internal fun sortByMostRecent(items: List<NoteItem>): List<NoteItem> =
        items.sortedWith(
            compareByDescending<NoteItem> { it.updatedAtMs }
                .thenByDescending { it.createdAtMs },
        )

    internal fun serializeNotes(items: List<NoteItem>): String {
        val array = JSONArray()
        items.forEach { item ->
            val obj = JSONObject()
                .put("id", item.id)
                .put("title", item.title)
                .put("body", item.body)
                .put("createdAtMs", item.createdAtMs)
                .put("updatedAtMs", item.updatedAtMs)
            array.put(obj)
        }
        return array.toString()
    }

    internal fun deserializeNotes(raw: String?): List<NoteItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                    val title = obj.optString("title", "")
                    val body = obj.optString("body", "")
                    val created = obj.optLong("createdAtMs", 0L)
                    val updated = obj.optLong("updatedAtMs", created)
                    add(
                        NoteItem(
                            id = id,
                            title = title,
                            body = body,
                            createdAtMs = created,
                            updatedAtMs = updated,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
