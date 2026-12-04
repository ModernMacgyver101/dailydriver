package com.hardlinecoding.dailydriver.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.hardlinecoding.dailydriver.data.ContinuousSpeechTranscriber
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.NoteItem
import com.hardlinecoding.dailydriver.data.NotesRepository
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DictationActiveGreen = Color(0xFF2E7D32)
private val DictationStopRed = Color(0xFFC62828)

@Composable
fun NotesScreen(
    modifier: Modifier = Modifier,
    glassesManager: GlassesManager? = null,
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    if (!isPreview) {
        LaunchedEffect(context) {
            NotesRepository.init(context)
        }
    }

    val allNotes by NotesRepository.notes.collectAsState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editingNote by remember { mutableStateOf<NoteItem?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var autoStartVoiceNote by remember { mutableStateOf(false) }

    val filteredNotes = remember(allNotes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            allNotes
        } else {
            allNotes.filter { note ->
                note.title.contains(q, ignoreCase = true) ||
                    note.body.contains(q, ignoreCase = true)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FloatingActionButton(
                    onClick = {
                        autoStartVoiceNote = true
                        isCreatingNew = true
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice note",
                    )
                }
                FloatingActionButton(
                    onClick = {
                        autoStartVoiceNote = false
                        isCreatingNew = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New note",
                    )
                }
            }
        },
    ) { fabPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = fabPadding.calculateBottomPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Search & count header
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search all notes...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (searchQuery.isBlank()) {
                        "${allNotes.size} ${if (allNotes.size == 1) "note" else "notes"} · Sorted by most recent"
                    } else {
                        "${filteredNotes.size} of ${allNotes.size} matching"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            autoStartVoiceNote = true
                            isCreatingNew = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Voice")
                    }
                    TextButton(
                        onClick = {
                            autoStartVoiceNote = false
                            isCreatingNew = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.NoteAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New")
                    }
                }
            }

            if (filteredNotes.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Notes,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (allNotes.isEmpty()) "No notes yet" else "No matching notes",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (allNotes.isEmpty()) {
                                "Create or dictate voice notes here to view the 5 most recent on your Dashboard and project any note to your glasses."
                            } else {
                                "Try a different search query or create a new note."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (allNotes.isEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = {
                                        autoStartVoiceNote = true
                                        isCreatingNew = true
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Voice Note")
                                }
                                Button(
                                    onClick = {
                                        autoStartVoiceNote = false
                                        isCreatingNew = true
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Type Note")
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 148.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        NoteListCard(
                            note = note,
                            onEdit = { editingNote = note },
                            onSendToGlasses = {
                                val payload = buildString {
                                    append(note.displayTitle)
                                    if (note.body.isNotBlank() && note.body.trim() != note.displayTitle) {
                                        append("\n")
                                        append(note.body.trim())
                                    }
                                }
                                glassesManager?.pushToDisplay(payload, force = true)
                            },
                            onDelete = {
                                NotesRepository.deleteNote(note.id)
                                glassesManager?.notifyDashboardDataChanged()
                            },
                        )
                    }
                }
            }
        }
    }

    if (isCreatingNew) {
        NoteEditorDialog(
            initialNote = null,
            glassesManager = glassesManager,
            autoStartDictation = autoStartVoiceNote,
            onDismiss = {
                isCreatingNew = false
                autoStartVoiceNote = false
            },
            onSave = { title, body ->
                NotesRepository.addNote(title, body)
                glassesManager?.notifyDashboardDataChanged()
                isCreatingNew = false
                autoStartVoiceNote = false
            },
        )
    }

    editingNote?.let { target ->
        NoteEditorDialog(
            initialNote = target,
            glassesManager = glassesManager,
            onDismiss = { editingNote = null },
            onSave = { title, body ->
                NotesRepository.updateNote(target.id, title, body)
                glassesManager?.notifyDashboardDataChanged()
                editingNote = null
            },
            onDelete = {
                NotesRepository.deleteNote(target.id)
                glassesManager?.notifyDashboardDataChanged()
                editingNote = null
            },
        )
    }
}

@Composable
private fun NoteListCard(
    note: NoteItem,
    onEdit: () -> Unit,
    onSendToGlasses: () -> Unit,
    onDelete: () -> Unit,
) {
    val modifiedLabel = remember(note.updatedAtMs) { formatNoteTimestamp(note.updatedAtMs) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = note.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onSendToGlasses,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send note to glasses",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete note",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            if (note.body.isNotBlank()) {
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = "Modified $modifiedLabel · Tap to edit",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
fun NoteEditorDialog(
    initialNote: NoteItem?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String) -> Unit,
    onDelete: (() -> Unit)? = null,
    glassesManager: GlassesManager? = null,
    autoStartDictation: Boolean = false,
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current

    var title by rememberSaveable(initialNote?.id) { mutableStateOf(initialNote?.title ?: "") }
    var body by rememberSaveable(initialNote?.id) { mutableStateOf(initialNote?.body ?: "") }
    var isDictating by remember { mutableStateOf(false) }
    var dictationSource by remember { mutableStateOf("Phone Mic") }
    var livePartial by remember { mutableStateOf("") }
    var dictationAudioLevel by remember { mutableFloatStateOf(0f) }
    var dictationError by remember { mutableStateOf<String?>(null) }

    val transcriber = remember(context, glassesManager) {
        if (!isPreview && glassesManager != null) {
            ContinuousSpeechTranscriber(context, glassesManager, tag = "NoteDictation")
        } else {
            null
        }
    }

    fun appendDictatedSegment(segment: String) {
        val cleaned = segment.trim()
        if (cleaned.isEmpty()) return
        body = if (body.isBlank()) {
            cleaned
        } else if (body.endsWith("\n") || body.endsWith(" ")) {
            body + cleaned
        } else {
            "$body $cleaned"
        }
    }

    fun stopDictation(flushPartial: Boolean = true) {
        transcriber?.stop(flushPendingPartial = flushPartial)
        isDictating = false
        livePartial = ""
        dictationAudioLevel = 0f
        glassesManager?.aiHelperController?.releaseExternalMic("note_dictation")
    }

    fun startDictation() {
        if (transcriber == null) {
            dictationError = "Voice transcription is unavailable in preview."
            return
        }
        dictationError = null
        glassesManager?.aiHelperController?.suspendWakeWordForExternalMic("note_dictation")
        isDictating = true
        transcriber.start(
            preferGlassesMic = true,
            preferOnDevice = false,
            callback = object : ContinuousSpeechTranscriber.Callback {
                override fun onStarted(audioSourceLabel: String) {
                    dictationSource = audioSourceLabel
                    isDictating = true
                    dictationError = null
                }

                override fun onPartialTranscript(text: String, audioSourceLabel: String) {
                    dictationSource = audioSourceLabel
                    livePartial = text
                }

                override fun onFinalSegment(text: String, audioSourceLabel: String) {
                    dictationSource = audioSourceLabel
                    livePartial = ""
                    appendDictatedSegment(text)
                }

                override fun onAudioLevel(level: Float) {
                    dictationAudioLevel = level
                }

                override fun onError(message: String, fatal: Boolean) {
                    dictationError = message
                    if (fatal) {
                        stopDictation(flushPartial = false)
                    }
                }

                override fun onStopped() {
                    isDictating = false
                    livePartial = ""
                    dictationAudioLevel = 0f
                }
            },
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startDictation()
        } else {
            dictationError = "Microphone permission is required for speech-to-text notes."
        }
    }

    fun requestOrToggleDictation() {
        if (isDictating) {
            stopDictation(flushPartial = true)
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startDictation()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(autoStartDictation) {
        if (autoStartDictation && !isPreview && transcriber != null) {
            requestOrToggleDictation()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopDictation(flushPartial = false)
        }
    }

    val combinedBodyForSave = remember(body, livePartial) {
        val partial = livePartial.trim()
        when {
            partial.isEmpty() -> body
            body.isBlank() -> partial
            body.endsWith("\n") || body.endsWith(" ") -> body + partial
            else -> "$body $partial"
        }
    }
    val canSave = title.isNotBlank() || combinedBodyForSave.isNotBlank()

    AlertDialog(
        onDismissRequest = {
            stopDictation(flushPartial = false)
            onDismiss()
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (initialNote == null) "New Note" else "Edit Note",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (transcriber != null) {
                    Button(
                        onClick = { requestOrToggleDictation() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDictating) DictationStopRed else MaterialTheme.colorScheme.primary,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = if (isDictating) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = if (isDictating) "Stop dictation" else "Dictate note",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isDictating) "Stop" else "Dictate")
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isDictating) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DictationActiveGreen.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = null,
                                    tint = DictationActiveGreen,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "Transcribing via $dictationSource...",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DictationActiveGreen,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { dictationAudioLevel.coerceIn(0.08f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = DictationActiveGreen,
                            )
                            if (livePartial.isNotBlank()) {
                                Text(
                                    text = "\"$livePartial\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                dictationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Note (type or dictate)") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalBody = combinedBodyForSave
                    stopDictation(flushPartial = false)
                    onSave(title, finalBody)
                },
                enabled = canSave,
            ) {
                Text(if (initialNote == null) "Add" else "Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initialNote != null && onDelete != null) {
                    TextButton(
                        onClick = {
                            stopDictation(flushPartial = false)
                            onDelete()
                        },
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedButton(
                    onClick = {
                        stopDictation(flushPartial = false)
                        onDismiss()
                    },
                ) {
                    Text("Cancel")
                }
            }
        },
    )
}

fun formatNoteTimestamp(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return "just now"
    val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
    val calTarget = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val sameDay = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
        calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        "Today, " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))
    } else {
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(timestampMs))
    }
}
