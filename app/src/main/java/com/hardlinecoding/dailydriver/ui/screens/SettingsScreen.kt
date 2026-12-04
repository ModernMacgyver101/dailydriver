package com.hardlinecoding.dailydriver.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwipeDown
import androidx.compose.material.icons.filled.SwipeUp
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hardlinecoding.dailydriver.data.CalibrationStep
import com.hardlinecoding.dailydriver.data.DisplayComfortSettings
import com.hardlinecoding.dailydriver.data.DisplayDismissMode
import com.hardlinecoding.dailydriver.data.DisplayHardwareProfile
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.GlassesModelPreference
import com.hardlinecoding.dailydriver.data.GlassesStatus
import com.hardlinecoding.dailydriver.data.HeadTiltCalibration
import com.hardlinecoding.dailydriver.data.NotificationFilterRepository
import com.hardlinecoding.dailydriver.data.RingGestureEvent
import com.hardlinecoding.dailydriver.data.RingGestureType
import com.hardlinecoding.dailydriver.data.Vec3
import com.hardlinecoding.dailydriver.ui.theme.DailydriverTheme
import com.mentra.bluetoothsdk.Device
import com.mentra.bluetoothsdk.DeviceModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val WaveguideBackground = Color(0xFF07110A)
private val WaveguideBorder = Color(0xFF215A34)
private val WaveguideGreen = Color(0xFF4BFF91)
private val WaveguideGreenDim = Color(0xFF1F7A44)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    glassesManager: GlassesManager? = null,
    modifier: Modifier = Modifier,
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToPermissions: () -> Unit = {},
    previewStatus: GlassesStatus? = null,
) {
    val glassesStatus = glassesManager?.status ?: previewStatus ?: GlassesStatus()
    val notificationFilter by NotificationFilterRepository.config.collectAsState()
    var customHudText by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Even Realities Glasses & Ring",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()

        // Model Preference Selector (Auto / G2 / G1)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Glasses Model",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassesModelPreference.entries.forEach { pref ->
                    FilterChip(
                        selected = glassesStatus.selectedModelPreference == pref,
                        onClick = { glassesManager?.setModelPreference(pref) },
                        label = { Text(pref.label) },
                    )
                }
            }
        }

        // Active Sync Progress Banner
        if (glassesStatus.isSyncing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
                Text(
                    text = glassesStatus.scanStatusMessage
                        ?: "Searching for Even Realities G2/G1 glasses and Even R1 ring...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Error / Diagnostic Banner
        glassesStatus.lastErrorMessage?.let { errorMsg ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFFC62828).copy(alpha = 0.1f),
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC62828),
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // Live Device Status Rows
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                DeviceStatusRow(
                    title = "Glasses: ${glassesStatus.glassesDeviceName ?: glassesStatus.displayModelLabel}",
                    subtitle = buildList {
                        add(
                            when {
                                glassesStatus.isGlassesReady -> "Connected (Ready)"
                                glassesStatus.isGlassesConnected -> "Connecting..."
                                else -> "Disconnected"
                            },
                        )
                        glassesStatus.glassesBattery?.let {
                            add("Battery: $it%${if (glassesStatus.isGlassesCharging) " (Charging)" else ""}")
                        }
                        glassesStatus.glassesSignalDbm?.let { add("$it dBm") }
                        glassesStatus.firmwareVersion?.let { add("FW $it") }
                    }.joinToString(" · "),
                    isConnected = glassesStatus.isGlassesConnected,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                DeviceStatusRow(
                    title = "Ring: ${glassesStatus.ringDeviceName ?: "Even R1"}",
                    subtitle = buildList {
                        add(if (glassesStatus.isRingConnected) "Connected" else "Disconnected")
                        glassesStatus.ringBattery?.let { add("Battery: $it%") }
                        glassesStatus.lastRingGesture?.let { add("Last: ${it.type.label}") }
                        glassesStatus.ringMacAddress?.let { add(it) }
                    }.joinToString(" · "),
                    isConnected = glassesStatus.isRingConnected,
                )

                if (glassesStatus.caseBattery != null || glassesStatus.isCaseConnected) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    DeviceStatusRow(
                        title = "Case: ${glassesStatus.caseDeviceName ?: "Charging Case"}",
                        subtitle = buildList {
                            glassesStatus.caseBattery?.let {
                                add("Battery: $it%${if (glassesStatus.isCaseCharging) " (Charging)" else ""}")
                            }
                            if (glassesStatus.isCaseOpen == true) add("Open")
                        }.joinToString(" · ").ifBlank { "Detected" },
                        isConnected = glassesStatus.isCaseConnected,
                    )
                }
            }
        }

        // Primary Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    if (glassesStatus.isConnected) {
                        glassesManager?.disconnectGlasses()
                    } else {
                        glassesManager?.syncAll()
                    }
                },
                enabled = glassesStatus.isConnected || !glassesStatus.isSyncing,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = when {
                        glassesStatus.isConnected -> "Disconnect All"
                        glassesStatus.isSyncing -> "Syncing..."
                        else -> "Sync Glasses & Ring"
                    },
                )
            }

            if (glassesStatus.isConnected) {
                OutlinedButton(
                    onClick = { glassesManager?.refreshMetrics() },
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh metrics",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Individual Device Controls (Glasses vs R1 Ring)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (glassesStatus.isGlassesConnected) {
                        glassesManager?.disconnectGlasses()
                    } else {
                        glassesManager?.syncGlasses(forceFreshScan = true)
                    }
                },
                enabled = !glassesStatus.isSyncingGlasses,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    if (glassesStatus.isGlassesConnected) "Disconnect Glasses" else "Scan Glasses",
                )
            }

            OutlinedButton(
                onClick = {
                    if (glassesStatus.isRingConnected) {
                        glassesManager?.disconnectRing()
                    } else {
                        glassesManager?.syncRing(forceFreshScan = true)
                    }
                },
                enabled = !glassesStatus.isSyncingRing,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    if (glassesStatus.isRingConnected) "Disconnect Ring" else "Connect R1 Ring",
                )
            }
        }

        // Discovered Nearby Devices Picker (if any found during scan)
        val allDiscovered = glassesStatus.discoveredGlasses + glassesStatus.discoveredRings
        if (allDiscovered.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Discovered Devices",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            allDiscovered.forEach { device ->
                DiscoveredDeviceRow(
                    device = device,
                    onConnect = { glassesManager?.connectDevice(device) },
                )
            }
        }

        if (glassesStatus.lastConnectedDevice != null || glassesStatus.lastConnectedRing != null) {
            TextButton(
                onClick = { glassesManager?.forgetSavedDevices() },
            ) {
                Text("Forget Saved Glasses & Ring")
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Display Position & Comfort (Height & Distance)
        DisplayPositionSection(
            profile = glassesStatus.activeDisplayProfile,
            comfort = glassesStatus.displayComfort,
            isGlassesReady = glassesStatus.isGlassesReady,
            onHeightChange = { height, immediate ->
                glassesManager?.setDisplayHeight(height, sendImmediately = immediate)
            },
            onDepthChange = { depth, immediate ->
                glassesManager?.setDisplayDepth(depth, sendImmediately = immediate)
            },
            onPreviewOnGlasses = { glassesManager?.previewDisplayPositionOnGlasses() },
            onReset = { glassesManager?.resetDisplayComfort() },
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Screen Auto-Hide Timeout, Keep Screen On, Dismiss Mode & Head Tilt Calibration
        DisplayBehaviorSection(
            comfort = glassesStatus.displayComfort,
            calibration = glassesStatus.headTiltCalibration,
            calibrationStep = glassesStatus.calibrationStep,
            calibrationHint = glassesStatus.calibrationHint,
            currentTiltDegrees = glassesStatus.currentTiltDegrees,
            isGlassesReady = glassesStatus.isGlassesReady,
            isImuStreaming = glassesStatus.isImuStreaming,
            onKeepScreenOnChange = { enabled -> glassesManager?.setKeepScreenOn(enabled) },
            onTimeoutChange = { seconds -> glassesManager?.setScreenTimeoutSeconds(seconds) },
            onDismissModeChange = { mode -> glassesManager?.setDismissMode(mode) },
            onHeadUpAngleChange = { angle, immediate ->
                glassesManager?.setHeadUpAngle(angle, sendImmediately = immediate)
            },
            onStartLevelCalibration = { glassesManager?.startLevelCalibration() },
            onCaptureUpTilt = { glassesManager?.captureUpTiltCalibration() },
            onSkipUpTilt = { glassesManager?.finishCalibrationLevelOnly() },
            onCancelCalibration = { glassesManager?.cancelCalibration() },
            onClearCalibration = { glassesManager?.clearHeadTiltCalibration() },
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "General Settings",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()

        // Notifications App Filter Entry
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onNavigateToNotifications),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Notifications",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notifications",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Choose which apps display on your glasses · ${notificationFilter.summaryLabel()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open notification app settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Permissions Entry
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onNavigateToPermissions),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Permissions",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Permissions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Bluetooth, Notification Access, Calendar, Location & battery optimization",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open permissions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Diagnostic Section (Send to Glasses Display & Even R1 Ring Gestures)
        Text(
            text = "Diagnostic",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()

        QuickSendCard(
            text = customHudText,
            onTextChange = { customHudText = it },
            isConnected = glassesStatus.isGlassesConnected,
            onSend = {
                val payload = customHudText.trim()
                if (payload.isNotEmpty()) {
                    glassesManager?.pushToDisplay(payload, force = true)
                    customHudText = ""
                }
            },
        )

        R1RingGesturePanel(
            status = glassesStatus,
            onToggleInvertSwipe = { glassesManager?.setInvertRingSwipe(it) },
            onClearHistory = { glassesManager?.clearGestureHistory() },
            onSimulateGesture = { gesture -> glassesManager?.simulateGesture(gesture, fromRing = true) },
            onSyncOrRelinkRing = {
                if (glassesStatus.isRingConnected && glassesStatus.isGlassesReady) {
                    glassesManager?.relinkRingToGlasses()
                } else {
                    glassesManager?.syncRing()
                }
            },
        )
    }
}

@Composable
private fun DisplayPositionSection(
    profile: DisplayHardwareProfile,
    comfort: DisplayComfortSettings,
    isGlassesReady: Boolean,
    onHeightChange: (Int, Boolean) -> Unit,
    onDepthChange: (Int, Boolean) -> Unit,
    onPreviewOnGlasses: () -> Unit,
    onReset: () -> Unit,
) {
    val currentHeight = comfort.heightFor(profile)
    val currentDepth = comfort.depthFor(profile)
    val heightSteps = (profile.heightRange.last - profile.heightRange.first - 1).coerceAtLeast(0)
    val depthSteps = (profile.depthRange.last - profile.depthRange.first - 1).coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Display Position & Comfort",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = profile.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        HorizontalDivider()

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                // Live optical waveguide lens preview
                OpticalPositionPreview(
                    profile = profile,
                    height = currentHeight,
                    depth = currentDepth,
                    isGlassesReady = isGlassesReady,
                )

                // --- Display Height Control ---
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Display Height",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = profile.formatHeightLabel(currentHeight),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                if (currentHeight > profile.heightRange.first) {
                                    onHeightChange(currentHeight - 1, true)
                                }
                            },
                            enabled = currentHeight > profile.heightRange.first,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = "Lower display height",
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Slider(
                            value = currentHeight.toFloat(),
                            onValueChange = { onHeightChange(it.roundToInt(), false) },
                            onValueChangeFinished = { onHeightChange(currentHeight, true) },
                            valueRange = profile.heightRange.first.toFloat()..profile.heightRange.last.toFloat(),
                            steps = heightSteps,
                            modifier = Modifier.weight(1f),
                        )

                        FilledTonalIconButton(
                            onClick = {
                                if (currentHeight < profile.heightRange.last) {
                                    onHeightChange(currentHeight + 1, true)
                                }
                            },
                            enabled = currentHeight < profile.heightRange.last,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Raise display height",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Lower",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Higher",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                // --- Display Distance (Optical Depth) Control ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Display Distance",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = profile.formatDepthLabel(currentDepth),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    if (profile.usesDiscreteDepthPresets) {
                        // Even G2 supports 3 hardware optical distance presets: Near (0), Medium (1), Far (2)
                        val presets = listOf(
                            Triple(0, "Near", "~1.5m"),
                            Triple(1, "Medium", "~3.0m"),
                            Triple(2, "Far", "~5.0m"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            presets.forEach { (level, title, meters) ->
                                val selected = currentDepth == level
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onDepthChange(level, true) },
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    ) {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                        Text(
                                            text = meters,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Even G1 supports 9 fine optical depth steps (1..9)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    if (currentDepth > profile.depthRange.first) {
                                        onDepthChange(currentDepth - 1, true)
                                    }
                                },
                                enabled = currentDepth > profile.depthRange.first,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = "Closer display distance",
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            Slider(
                                value = currentDepth.toFloat(),
                                onValueChange = { onDepthChange(it.roundToInt(), false) },
                                onValueChangeFinished = { onDepthChange(currentDepth, true) },
                                valueRange = profile.depthRange.first.toFloat()..profile.depthRange.last.toFloat(),
                                steps = depthSteps,
                                modifier = Modifier.weight(1f),
                            )

                            FilledTonalIconButton(
                                onClick = {
                                    if (currentDepth < profile.depthRange.last) {
                                        onDepthChange(currentDepth + 1, true)
                                    }
                                },
                                enabled = currentDepth < profile.depthRange.last,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Farther display distance",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 40.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Near (1.5m)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Far (5.5m)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // --- Actions Row ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onPreviewOnGlasses,
                        enabled = isGlassesReady,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Align on Glasses")
                    }

                    TextButton(
                        onClick = onReset,
                        enabled = !comfort.isDefaultFor(profile),
                    ) {
                        Text("Reset Defaults")
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplayBehaviorSection(
    comfort: DisplayComfortSettings,
    calibration: HeadTiltCalibration,
    calibrationStep: CalibrationStep,
    calibrationHint: String?,
    currentTiltDegrees: Float?,
    isGlassesReady: Boolean,
    isImuStreaming: Boolean,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onTimeoutChange: (Int) -> Unit,
    onDismissModeChange: (DisplayDismissMode) -> Unit,
    onHeadUpAngleChange: (Int, Boolean) -> Unit,
    onStartLevelCalibration: () -> Unit,
    onCaptureUpTilt: () -> Unit,
    onSkipUpTilt: () -> Unit,
    onCancelCalibration: () -> Unit,
    onClearCalibration: () -> Unit,
) {
    val timeoutEnabled = !comfort.keepScreenOn
    val headTiltEnabled = comfort.dismissMode.allowsHeadTilt

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Screen Timeout & Interaction",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                // --- Keep Screen On Toggle ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    ) {
                        Text(
                            text = "Keep Screen On",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Keep the glasses HUD awake continuously without auto-hiding.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = comfort.keepScreenOn,
                        onCheckedChange = onKeepScreenOnChange,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                // --- Screen Disappear Delay (Auto-Hide Timeout) ---
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.alpha(if (timeoutEnabled) 1f else 0.48f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Screen Auto-Hide Delay",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = comfort.formatScreenTimeoutLabel(),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    // Quick timeout preset pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DisplayComfortSettings.SCREEN_TIMEOUT_PRESETS.forEach { presetSec ->
                            val selected = timeoutEnabled && comfort.screenTimeoutSeconds == presetSec
                            val label = if (presetSec >= 60) "1m" else "${presetSec}s"
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = timeoutEnabled) {
                                        onTimeoutChange(presetSec)
                                    },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Fine-grained 5s stepped slider
                    Slider(
                        value = comfort.screenTimeoutSeconds.toFloat(),
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(
                                DisplayComfortSettings.SCREEN_TIMEOUT_RANGE,
                            )
                            onTimeoutChange(snapped)
                        },
                        enabled = timeoutEnabled,
                        valueRange = DisplayComfortSettings.SCREEN_TIMEOUT_RANGE.first.toFloat()..
                            DisplayComfortSettings.SCREEN_TIMEOUT_RANGE.last.toFloat(),
                        steps = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (timeoutEnabled) "5s (Quick)" else "Paused while Keep Screen On is enabled",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (timeoutEnabled) {
                            Text(
                                text = "60s (Extended)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                // --- Head Tilt vs Tap Away Preference ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Dismiss & Wake Preference",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DisplayDismissMode.entries.forEach { mode ->
                            val selected = comfort.dismissMode == mode
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onDismissModeChange(mode) },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = comfort.dismissMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                // --- Head Tilt Calibration & Wake Angle ---
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.alpha(if (headTiltEnabled) 1f else 0.58f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Head Tilt Calibration",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        val (badgeText, badgeColor) = when {
                            calibration.isFullyCalibrated -> "Calibrated" to Color(0xFF2E7D32)
                            calibration.isLevelCalibrated -> "Level Only" to Color(0xFFEF6C00)
                            else -> "Not Calibrated" to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                        )
                    }

                    // Live Tilt Angle Gauge (Level 0°, Wake Target, Live Pitch)
                    HeadTiltGauge(
                        currentTiltDegrees = currentTiltDegrees,
                        targetAngleDegrees = comfort.headUpAngle,
                        isCalibrated = calibration.isLevelCalibrated,
                        isImuStreaming = isImuStreaming,
                    )

                    // Calibration Hint / Step Banner
                    calibrationHint?.let { hint ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    // Guided Calibration Actions
                    when (calibrationStep) {
                        CalibrationStep.CAPTURING_LEVEL, CalibrationStep.CAPTURING_UP_TILT -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = if (calibrationStep == CalibrationStep.CAPTURING_LEVEL) {
                                        "Capturing level (0°)..."
                                    } else {
                                        "Capturing upward tilt direction..."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onCancelCalibration) {
                                    Text("Cancel")
                                }
                            }
                        }

                        CalibrationStep.AWAITING_UP_TILT -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = onCaptureUpTilt,
                                    enabled = isGlassesReady,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Capture Up Tilt")
                                }
                                OutlinedButton(onClick = onSkipUpTilt) {
                                    Text("Skip")
                                }
                            }
                        }

                        CalibrationStep.IDLE, CalibrationStep.COMPLETED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = onStartLevelCalibration,
                                    enabled = isGlassesReady,
                                ) {
                                    Text(
                                        if (calibration.isLevelCalibrated) "Recalibrate Level" else "Calibrate Level",
                                    )
                                }
                                if (calibration.isLevelCalibrated) {
                                    TextButton(onClick = onClearCalibration) {
                                        Text("Clear")
                                    }
                                }
                            }
                            if (!isGlassesReady) {
                                Text(
                                    text = "Connect your glasses to calibrate level and track head tilt angle.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // --- Head-Up Wake Angle Slider ---
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Wake Tilt Angle",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val currentRounded = currentTiltDegrees?.roundToInt()
                                if (currentRounded != null &&
                                    currentRounded in DisplayComfortSettings.HEAD_UP_ANGLE_RANGE
                                ) {
                                    TextButton(
                                        onClick = { onHeadUpAngleChange(currentRounded, true) },
                                    ) {
                                        Text("Use ${currentRounded}°")
                                    }
                                }
                                Text(
                                    text = "${comfort.headUpAngle}°",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        Slider(
                            value = comfort.headUpAngle.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(
                                    DisplayComfortSettings.HEAD_UP_ANGLE_RANGE,
                                )
                                onHeadUpAngleChange(snapped, false)
                            },
                            onValueChangeFinished = {
                                onHeadUpAngleChange(comfort.headUpAngle, true)
                            },
                            valueRange = DisplayComfortSettings.HEAD_UP_ANGLE_RANGE.first.toFloat()..
                                DisplayComfortSettings.HEAD_UP_ANGLE_RANGE.last.toFloat(),
                            steps = 10,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Slight Tilt (5°)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "High Tilt (60°)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Live inclinometer bar showing calibrated level (0°), the configured wake angle threshold,
 * and the user's real-time head pitch angle from the glasses IMU.
 */
@Composable
private fun HeadTiltGauge(
    currentTiltDegrees: Float?,
    targetAngleDegrees: Int,
    isCalibrated: Boolean,
    isImuStreaming: Boolean,
) {
    val minDeg = -30f
    val maxDeg = 60f
    val span = maxDeg - minDeg

    val animatedTilt by animateFloatAsState(
        targetValue = (currentTiltDegrees ?: 0f).coerceIn(minDeg, maxDeg),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "liveTiltAnim",
    )
    val isWakeMatched = currentTiltDegrees != null && currentTiltDegrees >= targetAngleDegrees.toFloat()

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(WaveguideBackground)
            .border(1.dp, WaveguideBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    !isCalibrated -> "LEVEL NOT SET"
                    currentTiltDegrees == null -> if (isImuStreaming) "WAITING FOR TILT" else "IMU STANDBY"
                    isWakeMatched -> "TILT ${formatSignedDeg(currentTiltDegrees)} · WAKE!"
                    else -> "TILT ${formatSignedDeg(currentTiltDegrees)}"
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (isWakeMatched) WaveguideGreen else WaveguideGreen.copy(alpha = 0.85f),
            )
            Text(
                text = "WAKE AT +${targetAngleDegrees}°",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFFFD54F),
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
        ) {
            val w = size.width
            val midY = size.height * 0.5f

            fun degToX(deg: Float): Float = ((deg - minDeg) / span).coerceIn(0f, 1f) * w

            val levelX = degToX(0f)
            val targetX = degToX(targetAngleDegrees.toFloat())
            val liveX = degToX(animatedTilt)

            // Base track
            drawLine(
                color = WaveguideGreenDim.copy(alpha = 0.45f),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 6f,
            )

            // Wake zone highlight (>= targetAngleDegrees)
            drawLine(
                color = Color(0xFFFFD54F).copy(alpha = 0.28f),
                start = Offset(targetX, midY),
                end = Offset(w, midY),
                strokeWidth = 6f,
            )

            // Active fill from 0° level to live head angle
            if (isCalibrated && currentTiltDegrees != null) {
                drawLine(
                    color = if (isWakeMatched) WaveguideGreen else WaveguideGreen.copy(alpha = 0.72f),
                    start = Offset(levelX, midY),
                    end = Offset(liveX, midY),
                    strokeWidth = 7f,
                )
            }

            // 0° Level tick mark
            drawLine(
                color = Color.White.copy(alpha = 0.7f),
                start = Offset(levelX, 3f),
                end = Offset(levelX, size.height - 3f),
                strokeWidth = 2f,
            )

            // Target Wake Angle tick mark
            drawLine(
                color = Color(0xFFFFD54F),
                start = Offset(targetX, 1f),
                end = Offset(targetX, size.height - 1f),
                strokeWidth = 3f,
            )

            // Live pitch dot
            if (isCalibrated && currentTiltDegrees != null) {
                drawCircle(
                    color = if (isWakeMatched) WaveguideGreen else Color.White,
                    radius = 7f,
                    center = Offset(liveX, midY),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "-30° Down",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = Color(0xFF90A4AE),
            )
            Text(
                text = "0° Level",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = Color(0xFFCFD8DC),
            )
            Text(
                text = "+60° Up",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = Color(0xFF90A4AE),
            )
        }
    }
}

private fun formatSignedDeg(deg: Float): String {
    val rounded = deg.roundToInt()
    return if (rounded > 0) "+$rounded°" else "$rounded°"
}

/**
 * Interactive lens field-of-view simulator inspired by the Even Realities companion app.
 * Animates vertical HUD placement for Height and optical scale/perspective for Distance.
 */
@Composable
private fun OpticalPositionPreview(
    profile: DisplayHardwareProfile,
    height: Int,
    depth: Int,
    isGlassesReady: Boolean,
) {
    val targetHeightFraction = profile.heightFraction(height)
    val targetDepthFraction = profile.depthFraction(depth)

    val animatedHeight by animateFloatAsState(
        targetValue = targetHeightFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "hudHeightAnim",
    )
    val animatedDepth by animateFloatAsState(
        targetValue = targetDepthFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "hudDepthAnim",
    )

    // Near (0f) feels larger & closer; Far (1f) projects deeper & slightly smaller in FOV
    val hudScale = 1.06f - (animatedDepth * 0.26f)
    val hudAlpha = 0.96f - (animatedDepth * 0.14f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(188.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A170E), WaveguideBackground, Color(0xFF050D07)),
                ),
            )
            .border(1.dp, WaveguideBorder, RoundedCornerShape(12.dp)),
    ) {
        // Optical perspective tunnel & right-edge vertical ruler
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerX = w * 0.5f
            val horizonY = h * 0.50f
            val gridColor = WaveguideGreenDim.copy(alpha = 0.28f)
            val dashed = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

            // Horizon line
            drawLine(
                color = gridColor,
                start = Offset(16f, horizonY),
                end = Offset(w - 30f, horizonY),
                strokeWidth = 1f,
                pathEffect = dashed,
            )

            // Perspective converging depth rails
            drawLine(gridColor, Offset(w * 0.08f, h * 0.14f), Offset(centerX - 36f, horizonY - 12f), 1f)
            drawLine(gridColor, Offset(w * 0.92f, h * 0.14f), Offset(centerX + 36f, horizonY - 12f), 1f)
            drawLine(gridColor, Offset(w * 0.08f, h * 0.86f), Offset(centerX - 36f, horizonY + 12f), 1f)
            drawLine(gridColor, Offset(w * 0.92f, h * 0.86f), Offset(centerX + 36f, horizonY + 12f), 1f)

            // Depth plane indicator frames
            val depthInsetX = (w * 0.14f) + (animatedDepth * w * 0.12f)
            val depthInsetY = (h * 0.20f) + (animatedDepth * h * 0.09f)
            drawRect(
                color = WaveguideGreen.copy(alpha = 0.10f),
                topLeft = Offset(depthInsetX, depthInsetY),
                size = androidx.compose.ui.geometry.Size(
                    width = (w - depthInsetX * 2f).coerceAtLeast(24f),
                    height = (h - depthInsetY * 2f).coerceAtLeast(24f),
                ),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
            )

            // Vertical height ruler on right margin
            val rulerX = w - 18f
            val rulerTop = h * 0.20f
            val rulerBottom = h * 0.80f
            drawLine(
                color = WaveguideGreenDim.copy(alpha = 0.5f),
                start = Offset(rulerX, rulerTop),
                end = Offset(rulerX, rulerBottom),
                strokeWidth = 2f,
            )
            val markerY = rulerBottom - (animatedHeight * (rulerBottom - rulerTop))
            drawCircle(
                color = WaveguideGreen,
                radius = 5f,
                center = Offset(rulerX, markerY),
            )
        }

        // Top overlay pills (Optics + Live Sync status)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "LENS VIEW",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = WaveguideGreen.copy(alpha = 0.72f),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isGlassesReady) WaveguideGreen else Color(0xFF9E9E9E)),
                )
                Text(
                    text = if (isGlassesReady) "Live Sync" else "Applies on Connect",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isGlassesReady) WaveguideGreen else Color(0xFFB0BEC5),
                )
            }
        }

        // Floating animated waveguide HUD block inside the lens viewport
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 30.dp, bottom = 26.dp, start = 20.dp, end = 32.dp),
        ) {
            val hudBoxHeight = 64.dp
            val travelDp = (maxHeight - hudBoxHeight).coerceAtLeast(0.dp)
            // animatedHeight = 1f -> top (offsetY = 0), animatedHeight = 0f -> bottom (offsetY = travelDp)
            val offsetY = travelDp * (1f - animatedHeight)

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = offsetY)
                    .graphicsLayer {
                        scaleX = hudScale
                        scaleY = hudScale
                        alpha = hudAlpha
                    }
                    .fillMaxWidth(0.76f)
                    .height(hudBoxHeight)
                    .clip(RoundedCornerShape(8.dp))
                    .background(WaveguideGreen.copy(alpha = 0.08f))
                    .border(1.2.dp, WaveguideGreen.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "09:42 · 72F",
                            color = WaveguideGreen,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "G 88%",
                            color = WaveguideGreen.copy(alpha = 0.85f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                        )
                    }
                    Text(
                        text = "[MSG] Alex: See you soon!",
                        color = WaveguideGreen.copy(alpha = 0.92f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // Bottom live coordinate readout
        Text(
            text = "H: ${profile.formatHeightLabel(height)}   ·   D: ${profile.formatDepthShortLabel(depth)}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = WaveguideGreen.copy(alpha = 0.82f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 7.dp),
        )
    }
}

@Composable
private fun DeviceStatusRow(
    title: String,
    subtitle: String,
    isConnected: Boolean,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = if (isConnected) Icons.Default.BluetoothConnected else Icons.Default.BluetoothDisabled,
            contentDescription = if (isConnected) "Connected" else "Disconnected",
            tint = if (isConnected) Color(0xFF2E7D32) else Color(0xFFC62828),
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DiscoveredDeviceRow(
    device: Device,
    onConnect: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${device.model.deviceType}${device.rssi?.let { " · $it dBm" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onConnect) {
                Text("Connect")
            }
        }
    }
}

@Composable
private fun R1RingGesturePanel(
    status: GlassesStatus,
    onToggleInvertSwipe: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onSimulateGesture: (RingGestureType) -> Unit,
    onSyncOrRelinkRing: () -> Unit,
) {
    val activeGreen = Color(0xFF2E7D32)
    val latest = status.lastRingGesture ?: status.recentGestures.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.RadioButtonChecked,
                        contentDescription = "Even R1 Ring",
                        tint = if (status.isRingConnected) activeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Even R1 Ring Gestures",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (status.isRingConnected) {
                                "Swipe & Tap recognition active (${status.ringGestureCount} detected)"
                            } else {
                                "Connect Even R1 Ring above or test below"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = onSyncOrRelinkRing) {
                        Text(
                            when {
                                status.isRingConnected && status.isGlassesReady -> "Re-link G2"
                                status.isSyncingRing -> "Syncing..."
                                else -> "Sync R1"
                            },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (status.isRingConnected) activeGreen else Color(0xFFC62828)),
                    )
                }
            }

            // Live Last Recognized Gesture Banner
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val icon = when {
                        latest?.type == RingGestureType.SWIPE_UP -> Icons.Default.SwipeUp
                        latest?.type == RingGestureType.SWIPE_DOWN -> Icons.Default.SwipeDown
                        else -> Icons.Default.TouchApp
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (latest != null) activeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = latest?.let { "${it.type.label} · ${it.source.label}" }
                                ?: "Waiting for R1 swipe or tap...",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = latest?.let {
                                buildString {
                                    if (it.actionDescription.isNotBlank()) append(it.actionDescription)
                                    append(" · ")
                                    append(formatGestureTimestamp(it.timestampMs))
                                }
                            } ?: "Swipe Up/Down changes HUD pages · Tap wakes/dismisses · Double-Tap refreshes · Hold returns Home",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Invert Swipe Direction Preference
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Invert R1 Swipe Direction",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Flip Swipe Up / Down for left or right hand wear",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = status.invertRingSwipe,
                    onCheckedChange = onToggleInvertSwipe,
                )
            }

            HorizontalDivider()

            Text(
                text = "Test R1 Ring Gestures",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = { onSimulateGesture(RingGestureType.SWIPE_DOWN) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Swipe Down")
                }
                OutlinedButton(
                    onClick = { onSimulateGesture(RingGestureType.SINGLE_TAP) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Tap")
                }
                OutlinedButton(
                    onClick = { onSimulateGesture(RingGestureType.SWIPE_UP) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Swipe Up")
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = { onSimulateGesture(RingGestureType.DOUBLE_TAP) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Double-Tap")
                }
                OutlinedButton(
                    onClick = { onSimulateGesture(RingGestureType.TRIPLE_TAP) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Triple-Tap (AI)")
                }
                OutlinedButton(
                    onClick = { onSimulateGesture(RingGestureType.HOLD) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Hold")
                }
            }

            // Recent Gesture Feed
            if (status.recentGestures.isNotEmpty()) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Recent Gestures",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onClearHistory) {
                        Text("Clear")
                    }
                }
                status.recentGestures.take(5).forEach { event ->
                    GestureHistoryRow(event = event)
                }
            }
        }
    }
}

@Composable
private fun GestureHistoryRow(event: RingGestureEvent) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${event.type.label} (${event.source.label})",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = event.actionDescription.ifBlank { formatGestureTimestamp(event.timestampMs) },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatGestureTimestamp(timestampMs: Long): String =
    SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date(timestampMs))

@Composable
private fun QuickSendCard(
    text: String,
    onTextChange: (String) -> Unit,
    isConnected: Boolean,
    onSend: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Send to Glasses Display",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    placeholder = { Text("Type note or text to show on HUD...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onSend,
                    enabled = text.isNotBlank(),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send to glasses",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (!isConnected) {
                Text(
                    text = "Glasses disconnected — text will preview on Dashboard until connected.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 2680)
@Composable
fun SettingsScreenPreview() {
    DailydriverTheme {
        SettingsScreen(
            previewStatus = GlassesStatus(
                glassesModel = DeviceModel.G2,
                isGlassesReady = true,
                isLeftGlassesConnected = true,
                isRightGlassesConnected = true,
                glassesBattery = 88,
                isRingConnected = true,
                ringBattery = 92,
                isImuStreaming = true,
                currentTiltDegrees = 18f,
                headTiltCalibration = HeadTiltCalibration(
                    levelGravity = Vec3(0f, 0f, 1f),
                    upTangent = Vec3(0f, 1f, 0f),
                ),
                displayComfort = DisplayComfortSettings(
                    g2Height = 8,
                    g2Depth = 1,
                    headUpAngle = 25,
                    screenTimeoutSeconds = 15,
                    dismissMode = DisplayDismissMode.BOTH,
                    keepScreenOn = false,
                ),
            ),
        )
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
fun DisplayBehaviorSectionPreview() {
    DailydriverTheme {
        Column(modifier = Modifier.padding(16.dp)) {
            DisplayBehaviorSection(
                comfort = DisplayComfortSettings(
                    screenTimeoutSeconds = 15,
                    dismissMode = DisplayDismissMode.HEAD_TILT,
                    headUpAngle = 25,
                    keepScreenOn = false,
                ),
                calibration = HeadTiltCalibration(
                    levelGravity = Vec3(0f, 0f, 1f),
                    upTangent = Vec3(0f, 1f, 0f),
                ),
                calibrationStep = CalibrationStep.COMPLETED,
                calibrationHint = "Calibration complete! Tilt up to 25° to wake the glasses HUD.",
                currentTiltDegrees = 26f,
                isGlassesReady = true,
                isImuStreaming = true,
                onKeepScreenOnChange = {},
                onTimeoutChange = {},
                onDismissModeChange = {},
                onHeadUpAngleChange = { _, _ -> },
                onStartLevelCalibration = {},
                onCaptureUpTilt = {},
                onSkipUpTilt = {},
                onCancelCalibration = {},
                onClearCalibration = {},
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
fun SettingsScreenG1DisplayComfortPreview() {
    DailydriverTheme {
        Column(modifier = Modifier.padding(16.dp)) {
            DisplayPositionSection(
                profile = DisplayHardwareProfile.EVEN_G1,
                comfort = DisplayComfortSettings(g1Height = 6, g1Depth = 7, headUpAngle = 30),
                isGlassesReady = true,
                onHeightChange = { _, _ -> },
                onDepthChange = { _, _ -> },
                onPreviewOnGlasses = {},
                onReset = {},
            )
        }
    }
}
