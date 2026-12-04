package com.hardlinecoding.dailydriver.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp

@Composable
fun TeleprompterScreen(
    glassesManager: GlassesManager?,
    modifier: Modifier = Modifier
) {
    var scriptText by remember { mutableStateOf(glassesManager?.teleprompterScript ?: "") }

    // Sync script to manager whenever it changes
    LaunchedEffect(scriptText) {
        if (glassesManager != null) {
            glassesManager.teleprompterScript = scriptText
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Teleprompter Script",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )

        OutlinedTextField(
            value = scriptText,
            onValueChange = { scriptText = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp),
            placeholder = { Text("Paste your script here...") },
            textStyle = MaterialTheme.typography.bodyLarge
        )

        if (glassesManager != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("HUD Controls", style = MaterialTheme.typography.titleSmall)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Speed: ${glassesManager.teleprompterWpm} WPM")

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                if (glassesManager.teleprompterWpm > 40) glassesManager.teleprompterWpm -= 20
                            }) {
                                Text("-")
                            }
                            OutlinedButton(onClick = {
                                glassesManager.teleprompterWpm += 20
                            }) {
                                Text("+")
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                glassesManager.teleprompterIsPlaying = !glassesManager.teleprompterIsPlaying
                                glassesManager.miniAppEngine.refreshDisplay(resetAutoHide = false)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (glassesManager.teleprompterIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (glassesManager.teleprompterIsPlaying) "Pause" else "Play")
                        }

                        OutlinedButton(
                            onClick = {
                                glassesManager.teleprompterWordIndex = 0
                                glassesManager.teleprompterIsPlaying = false
                                glassesManager.miniAppEngine.refreshDisplay(resetAutoHide = false)
                            },
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset")
                        }
                    }

                    Text(
                        text = "You can also tap the glasses to play/pause and swipe to change speed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            Button(
                onClick = {
                    glassesManager.miniAppEngine.selectDashboardCard(DashboardApp.CARD_TELEPROMPTER)
                    glassesManager.wakeDisplay()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open on Glasses HUD")
            }
        }
    }
}