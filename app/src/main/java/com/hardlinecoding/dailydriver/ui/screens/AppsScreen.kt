package com.hardlinecoding.dailydriver.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.MeetingRepository
import com.hardlinecoding.dailydriver.data.NotesRepository
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.hardlinecoding.dailydriver.engine.MiniApp
import com.hardlinecoding.dailydriver.engine.MiniAppEngine

class SampleCompassApp : MiniApp {
    override val appId = "app.compass"
    override val appName = "Compass"
    override val icon = "🧭"
    override val requiredPermissions = emptyList<String>()
    private var heading = 0

    override fun onStart() {
        heading = 0
    }

    override fun onStop() {}

    override fun onGesture(gesture: String) {
        when (gesture) {
            "SWIPE_FORWARD" -> heading = (heading + 45) % 360
            "SWIPE_BACK" -> heading = (heading - 45 + 360) % 360
        }
    }

    override fun getDisplayPayload(): String = "COMPASS\nHeading: ${heading} deg N"
}

class SampleTimerApp : MiniApp {
    override val appId = "app.timer"
    override val appName = "Stopwatch"
    override val icon = "⏱️"
    override val requiredPermissions = emptyList<String>()
    private var seconds = 0

    override fun onStart() {
        seconds = 0
    }

    override fun onStop() {}

    override fun onGesture(gesture: String) {
        when (gesture) {
            "TAP" -> seconds += 5
            "SWIPE_FORWARD" -> seconds += 10
            "SWIPE_BACK" -> if (seconds >= 10) seconds -= 10
        }
    }

    override fun getDisplayPayload(): String = "STOPWATCH\nElapsed: ${seconds}s"
}

@Composable
fun AppsScreen(
    modifier: Modifier = Modifier,
    glassesManager: GlassesManager? = null,
    onOpenNotes: () -> Unit = {},
    onOpenMeetings: () -> Unit = {},
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    if (!isPreview) {
        LaunchedEffect(context) {
            NotesRepository.init(context)
            MeetingRepository.init(context)
        }
    }

    val engine = glassesManager?.miniAppEngine
    val installedApps = engine?.installedAppsList ?: emptyList()
    val activeApp = engine?.activeApp
    val displayRevision = engine?.displayRevision ?: 0
    val notes by NotesRepository.notes.collectAsState()
    val meetings by MeetingRepository.meetings.collectAsState()
    val hudPayload = remember(activeApp, displayRevision, notes) {
        activeApp?.getDisplayPayload() ?: "Idle"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Companion Apps (All Notes)
        Text(
            text = "Companion Apps",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenNotes),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Notes,
                            contentDescription = "Notes",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (notes.isEmpty()) {
                            "Show all notes · Create and send to glasses"
                        } else {
                            "${notes.size} ${if (notes.size == 1) "note" else "notes"} · Tap to view all notes"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onOpenNotes) {
                    Text("Notes")
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenMeetings),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Groups,
                            contentDescription = "Meetings",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Meetings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (meetings.isEmpty()) {
                            "Record meetings to text & summarize with Ollama"
                        } else {
                            "${meetings.size} ${if (meetings.size == 1) "meeting" else "meetings"} · Record & AI summarize"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onOpenMeetings) {
                    Text("Open")
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 2. Active Mini App Environment
        Text(
            text = "Active Mini App Environment",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Active App: ${activeApp?.icon ?: "🏠"} ${activeApp?.appName ?: "Dashboard"}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = hudPayload,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 3. Installed Glasses Mini Apps
        Text(
            text = "Installed Glasses Mini Apps",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        HorizontalDivider()

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    engine?.registerApp(SampleCompassApp())
                    engine?.registerApp(SampleTimerApp())
                },
            ) {
                Text("Add Sample Apps")
            }

            OutlinedButton(
                onClick = { engine?.closeCurrentApp() },
            ) {
                Text("Return to Dashboard")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            installedApps.forEach { app ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "${app.icon} ${app.appName}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "ID: ${app.appId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Button(
                            onClick = { engine?.launchApp(app.appId) },
                            enabled = activeApp?.appId != app.appId,
                        ) {
                            Text(if (activeApp?.appId == app.appId) "Running" else "Launch")
                        }
                    }
                }
            }
        }
    }
}
