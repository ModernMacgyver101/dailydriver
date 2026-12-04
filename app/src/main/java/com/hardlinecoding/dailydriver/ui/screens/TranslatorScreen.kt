package com.hardlinecoding.dailydriver.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp

@Composable
fun TranslatorScreen(
    glassesManager: GlassesManager?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "Live Translator",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Press Start to use the glasses microphone. Speak in any language, and it will be translated to English and displayed on your glasses HUD.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(16.dp))

        if (glassesManager != null) {
            val isListening = glassesManager.translatorState == "LISTENING"
            val isThinking = glassesManager.translatorState == "THINKING"

            Button(
                onClick = {
                    if (isListening) {
                        glassesManager.translatorController.stopListening()
                    } else {
                        glassesManager.translatorController.startTranslation()
                        glassesManager.wakeDisplay()
                    }
                },
                modifier = Modifier
                    .size(120.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(if (isListening) "Stop" else "Start")
                }
            }

            Spacer(Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Translation Status", style = MaterialTheme.typography.titleMedium)

                    Text("State: ${glassesManager.translatorState}", fontWeight = FontWeight.Bold)

                    if (glassesManager.translatorDetectedLanguage.isNotBlank()) {
                        Text("Detected Language: ${glassesManager.translatorDetectedLanguage}", color = MaterialTheme.colorScheme.primary)
                    }

                    if (glassesManager.translatorResult.isNotBlank()) {
                        Text("Translation: ${glassesManager.translatorResult}")
                    }
                }
            }

            if (isThinking) {
                CircularProgressIndicator(modifier = Modifier.padding(16.dp))
            }
        }
    }
}
