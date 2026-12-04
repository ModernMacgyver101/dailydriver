package com.hardlinecoding.dailydriver.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.hardlinecoding.dailydriver.data.AiHelperRepository
import com.hardlinecoding.dailydriver.data.AiProvider
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.MeetingRecord
import com.hardlinecoding.dailydriver.data.MeetingRepository
import com.hardlinecoding.dailydriver.data.MeetingSessionState
import com.hardlinecoding.dailydriver.data.formatElapsedClock

private val RecordingRed = Color(0xFFC62828)
private val SummaryGreen = Color(0xFF2E7D32)
private val PausedAmber = Color(0xFFF57C00)

@Composable
fun MeetingsScreen(
    modifier: Modifier = Modifier,
    glassesManager: GlassesManager? = null,
    onOpenAiProviders: () -> Unit = {},
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current

    if (!isPreview) {
        LaunchedEffect(context) {
            MeetingRepository.init(context)
            AiHelperRepository.init(context)
        }
    }

    val controller = glassesManager?.meetingController
    val meetings by MeetingRepository.meetings.collectAsState()
    val aiConfig by AiHelperRepository.config.collectAsState()
    val session by (controller?.session?.collectAsState() ?: remember { mutableStateOf(MeetingSessionState()) })
    val isGlassesReady = glassesManager?.status?.isGlassesReady ?: false

    var titleDraft by rememberSaveable { mutableStateOf("") }
    var preferGlassesMic by rememberSaveable { mutableStateOf(true) }
    var selectedMeetingId by rememberSaveable { mutableStateOf<String?>(null) }

    var hasMicPermission by remember {
        mutableStateOf(
            isPreview || ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted && !session.isRecording) {
            controller?.startRecording(title = titleDraft, preferGlassesMic = preferGlassesMic)
            titleDraft = ""
        }
    }

    val activeMeeting = remember(meetings, session.activeMeetingId) {
        session.activeMeetingId?.let { id -> meetings.firstOrNull { it.id == id } }
    }
    val selectedMeeting = remember(meetings, selectedMeetingId) {
        selectedMeetingId?.let { id -> meetings.firstOrNull { it.id == id } }
    }
    val ollamaReady = aiConfig.selectedProvider == AiProvider.OLLAMA && aiConfig.ollama.isConfigured

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Live Meeting Recorder Card
        item(key = "recorder_card") {
            MeetingRecorderCard(
                session = session,
                activeMeeting = activeMeeting,
                titleDraft = titleDraft,
                onTitleDraftChange = { titleDraft = it },
                preferGlassesMic = preferGlassesMic,
                onPreferGlassesMicChange = { preferGlassesMic = it },
                isGlassesReady = isGlassesReady,
                ollamaReady = ollamaReady,
                onStartRecording = {
                    if (!hasMicPermission) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        controller?.startRecording(
                            title = titleDraft,
                            preferGlassesMic = preferGlassesMic,
                        )
                        titleDraft = ""
                    }
                },
                onPause = { controller?.pauseRecording() },
                onResume = { controller?.resumeRecording() },
                onStopOnly = {
                    val savedId = controller?.stopRecording(autoSummarize = false)
                    if (savedId != null) selectedMeetingId = savedId
                },
                onStopAndSummarize = {
                    val savedId = controller?.stopRecording(autoSummarize = true)
                    if (savedId != null) selectedMeetingId = savedId
                },
            )
        }

        // Status / Error Banner
        if (!session.statusMessage.isNullOrBlank() || !session.errorMessage.isNullOrBlank()) {
            item(key = "status_banner") {
                val isError = !session.errorMessage.isNullOrBlank()
                val tint = if (isError) RecordingRed else SummaryGreen
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tint.copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = session.errorMessage ?: session.statusMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = tint,
                            modifier = Modifier.weight(1f),
                        )
                        if (isError && !ollamaReady) {
                            TextButton(onClick = onOpenAiProviders) {
                                Text("Providers")
                            }
                        }
                    }
                }
            }
        }

        // 2. Selected Meeting Detail View (Summary + Key Points + Action Items + Transcript)
        if (selectedMeeting != null && selectedMeeting.id != session.activeMeetingId) {
            item(key = "selected_detail_${selectedMeeting.id}") {
                MeetingDetailCard(
                    meeting = selectedMeeting,
                    isSummarizingThis = session.isSummarizing && session.summarizingMeetingId == selectedMeeting.id,
                    streamingSummary = if (session.summarizingMeetingId == selectedMeeting.id) {
                        session.streamingSummary
                    } else {
                        ""
                    },
                    ollamaReady = ollamaReady,
                    onSummarize = { controller?.summarizeMeeting(selectedMeeting.id) },
                    onSaveToNotes = { controller?.saveMeetingToNotes(selectedMeeting.id) },
                    onSendToGlasses = { controller?.pushSummaryToGlasses(selectedMeeting.id) },
                    onOpenAiProviders = onOpenAiProviders,
                    onClose = { selectedMeetingId = null },
                )
            }
        }

        // 3. Recorded Meetings Header
        item(key = "meetings_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recorded Meetings (${meetings.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!ollamaReady) {
                    TextButton(onClick = onOpenAiProviders) {
                        Text("Configure Ollama")
                    }
                }
            }
        }

        if (meetings.isEmpty()) {
            item(key = "empty_meetings") {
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
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Groups,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "No recorded meetings yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Start a recording above to transcribe a meeting continuously into text, then generate an AI summary, key points, and action items with Ollama.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(meetings, key = { it.id }) { meeting ->
                val isSelected = selectedMeetingId == meeting.id
                val isActive = session.activeMeetingId == meeting.id
                MeetingListItemCard(
                    meeting = meeting,
                    isSelected = isSelected,
                    isRecordingNow = isActive && session.isRecording,
                    isSummarizing = session.isSummarizing && session.summarizingMeetingId == meeting.id,
                    onSelect = {
                        selectedMeetingId = if (isSelected) null else meeting.id
                    },
                    onSummarize = {
                        selectedMeetingId = meeting.id
                        controller?.summarizeMeeting(meeting.id)
                    },
                    onDelete = {
                        if (selectedMeetingId == meeting.id) selectedMeetingId = null
                        MeetingRepository.deleteMeeting(meeting.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun MeetingRecorderCard(
    session: MeetingSessionState,
    activeMeeting: MeetingRecord?,
    titleDraft: String,
    onTitleDraftChange: (String) -> Unit,
    preferGlassesMic: Boolean,
    onPreferGlassesMicChange: (Boolean) -> Unit,
    isGlassesReady: Boolean,
    ollamaReady: Boolean,
    onStartRecording: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStopOnly: () -> Unit,
    onStopAndSummarize: () -> Unit,
) {
    val borderColor = when {
        session.isRecording && !session.isPaused -> RecordingRed
        session.isPaused -> PausedAmber
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    session.isRecording && !session.isPaused -> RecordingRed
                                    session.isPaused -> PausedAmber
                                    else -> MaterialTheme.colorScheme.primary
                                },
                            ),
                    )
                    Text(
                        text = when {
                            session.isRecording && !session.isPaused -> "Recording Meeting"
                            session.isPaused -> "Recording Paused"
                            else -> "Meeting Recorder & Summarizer"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (session.isRecording) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = RecordingRed.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = formatElapsedClock(session.elapsedSeconds),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = RecordingRed,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (!session.isRecording) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = onTitleDraftChange,
                    label = { Text("Meeting Title (Optional)") },
                    placeholder = { Text("e.g. Weekly Design Sync") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Mic:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilterChip(
                        selected = preferGlassesMic && isGlassesReady,
                        enabled = isGlassesReady,
                        onClick = { onPreferGlassesMicChange(true) },
                        label = { Text(if (isGlassesReady) "Glasses Mic" else "Glasses (Offline)") },
                    )
                    FilterChip(
                        selected = !preferGlassesMic || !isGlassesReady,
                        onClick = { onPreferGlassesMicChange(false) },
                        label = { Text("Phone Mic") },
                    )
                }

                Button(
                    onClick = onStartRecording,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RecordingRed,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.FiberManualRecord,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Recording Meeting")
                }
            } else {
                // Live recording telemetry + live transcript preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${activeMeeting?.title ?: "Live Meeting"} · ${session.audioSource}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${activeMeeting?.wordCount ?: 0} words",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!session.isPaused) {
                    LinearProgressIndicator(
                        progress = { session.audioLevel.coerceIn(0.06f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = RecordingRed,
                    )
                }

                // Live transcript box (last 6 segments + current partial)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val recentSegments = activeMeeting?.segments?.takeLast(6).orEmpty()
                        if (recentSegments.isEmpty() && session.livePartialText.isBlank()) {
                            Text(
                                text = "Listening continuously... Spoken meeting dialogue will appear here in real time.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontStyle = FontStyle.Italic,
                            )
                        } else {
                            recentSegments.forEach { seg ->
                                Text(
                                    text = "[${seg.formattedOffset}] ${seg.text}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (session.livePartialText.isNotBlank()) {
                                Text(
                                    text = session.livePartialText,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = if (session.isPaused) onResume else onPause,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (session.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (session.isPaused) "Resume" else "Pause")
                    }

                    OutlinedButton(
                        onClick = onStopOnly,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop & Save")
                    }
                }

                if (ollamaReady) {
                    Button(
                        onClick = onStopAndSummarize,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Stop & Summarize with Ollama")
                    }
                }
            }
        }
    }
}

@Composable
private fun MeetingDetailCard(
    meeting: MeetingRecord,
    isSummarizingThis: Boolean,
    streamingSummary: String,
    ollamaReady: Boolean,
    onSummarize: () -> Unit,
    onSaveToNotes: () -> Unit,
    onSendToGlasses: () -> Unit,
    onOpenAiProviders: () -> Unit,
    onClose: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meeting.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${formatNoteTimestamp(meeting.startedAtMs)} · ${meeting.formattedDuration} · ${meeting.wordCount} words",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onClose) {
                    Text("Close")
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = if (ollamaReady) onSummarize else onOpenAiProviders,
                    enabled = !isSummarizingThis && meeting.plainTranscript.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isSummarizingThis) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Summarizing...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (meeting.hasSummary) "Re-Summarize" else "Summarize")
                    }
                }

                FilledTonalButton(onClick = onSaveToNotes) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Notes,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save Note")
                }

                IconButton(onClick = onSendToGlasses) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send summary to glasses",
                    )
                }
            }

            if (isSummarizingThis && streamingSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Generating Summary...",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = streamingSummary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            if (meeting.hasSummary) {
                HorizontalDivider()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SummaryGreen.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "AI Meeting Summary",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = SummaryGreen,
                            )
                            if (meeting.summaryModel.isNotBlank()) {
                                Text(
                                    text = meeting.summaryModel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (meeting.summary.isNotBlank()) {
                            Text(
                                text = meeting.summary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        if (meeting.keyPoints.isNotEmpty()) {
                            Text(
                                text = "Key Points",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            meeting.keyPoints.forEach { point ->
                                Text(
                                    text = "• $point",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }

                        if (meeting.actionItems.isNotEmpty()) {
                            Text(
                                text = "Action Items",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            meeting.actionItems.forEach { item ->
                                Text(
                                    text = "☐ $item",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            // Full Transcript Section
            HorizontalDivider()
            Text(
                text = "Full Transcript (${meeting.segments.size} segments)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (meeting.segments.isEmpty()) {
                Text(
                    text = "No spoken segments recorded in this meeting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        meeting.segments.forEach { seg ->
                            Text(
                                text = "[${seg.formattedOffset}] ${seg.text}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeetingListItemCard(
    meeting: MeetingRecord,
    isSelected: Boolean,
    isRecordingNow: Boolean,
    isSummarizing: Boolean,
    onSelect: () -> Unit,
    onSummarize: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meeting.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(formatNoteTimestamp(meeting.startedAtMs))
                            append(" · ")
                            append(meeting.formattedDuration)
                            append(" · ")
                            append("${meeting.wordCount} words")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isRecordingNow) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = RecordingRed.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = RecordingRed,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    } else if (isSummarizing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else if (meeting.hasSummary) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SummaryGreen.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "Summarized",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = SummaryGreen,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    } else if (meeting.plainTranscript.isNotBlank()) {
                        IconButton(
                            onClick = onSummarize,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Summarize meeting",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (!isRecordingNow) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete meeting",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            val previewText = meeting.summary.ifBlank { meeting.plainTranscript }
            if (previewText.isNotBlank()) {
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
