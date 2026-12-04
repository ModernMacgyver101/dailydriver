package com.hardlinecoding.dailydriver.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.GlassesStatus
import com.hardlinecoding.dailydriver.data.HealthMetricsCalculator
import com.hardlinecoding.dailydriver.data.HealthRepository
import com.hardlinecoding.dailydriver.data.HealthSnapshot
import com.hardlinecoding.dailydriver.data.RingBiometricsMonitor
import com.hardlinecoding.dailydriver.data.RingBiometricsSchedulePolicy
import com.hardlinecoding.dailydriver.data.RingBiometricsState
import com.hardlinecoding.dailydriver.data.VitalEntry
import com.hardlinecoding.dailydriver.data.VitalType
import com.hardlinecoding.dailydriver.ui.theme.DailydriverTheme
import com.mentra.bluetoothsdk.DeviceModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val HealthGreen = Color(0xFF2E7D32)
private val HealthHeartRed = Color(0xFFC62828)
private val HealthBlue = Color(0xFF1565C0)
private val HealthAmber = Color(0xFFF57C00)
private val HealthIndigo = Color(0xFF4527A0)

@Composable
fun HealthScreen(
    modifier: Modifier = Modifier,
    glassesManager: GlassesManager? = null,
    onOpenSettings: () -> Unit = {},
    previewSnapshot: HealthSnapshot? = null,
    previewStatus: GlassesStatus? = null,
    previewBiometrics: RingBiometricsState? = null,
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current

    if (!isPreview) {
        LaunchedEffect(context) {
            HealthRepository.refreshSensorStatus(context)
            RingBiometricsMonitor.init(context)
        }
        DisposableEffect(lifecycleOwner, context) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    HealthRepository.refreshSensorStatus(context)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    val liveSnapshot by HealthRepository.snapshot.collectAsState()
    val liveBiometrics by RingBiometricsMonitor.state.collectAsState()
    val snapshot = previewSnapshot ?: liveSnapshot
    val status = previewStatus ?: glassesManager?.status ?: GlassesStatus()
    val biometrics = previewBiometrics ?: liveBiometrics

    var nowMs by remember { mutableLongStateOf(if (isPreview) 1_764_800_000_000L else System.currentTimeMillis()) }
    if (!isPreview) {
        LaunchedEffect(biometrics.autoMeasureEnabled, biometrics.isWearingRing) {
            while (biometrics.autoMeasureEnabled && biometrics.isWearingRing) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
            nowMs = System.currentTimeMillis()
        }
    }

    var logDialogType by remember { mutableStateOf<VitalType?>(null) }
    var showStepGoalDialog by remember { mutableStateOf(false) }

    val activityPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        if (!isPreview) {
            HealthRepository.refreshSensorStatus(context)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Daily Activity & Step Counter Hero Card
        DailyActivityCard(
            snapshot = snapshot,
            isGlassesConnected = status.isGlassesConnected,
            onRequestStepPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                }
            },
            onEditGoal = { showStepGoalDialog = true },
            onPushToGlasses = {
                val payload = HealthMetricsCalculator.buildGlassesHealthSummary(snapshot)
                glassesManager?.pushToDisplay(payload, force = true)
            },
        )

        // 2. Automatic Even R1 Ring Biometrics Card (HR every 5 min · SpO₂ every 30 min while worn)
        R1AutoBiometricsCard(
            biometrics = biometrics,
            nowMs = nowMs,
            onToggleAutoMeasure = { RingBiometricsMonitor.setAutoMeasureEnabled(it) },
            onToggleWearing = { RingBiometricsMonitor.setWearingRing(it) },
            onMeasureHeartRate = { RingBiometricsMonitor.measureHeartRateNow() },
            onMeasureSpO2 = { RingBiometricsMonitor.measureSpO2Now() },
            onOpenSettings = onOpenSettings,
        )

        // 2. Vitals & Hydration 2x2 Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Vitals & Wellness",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { logDialogType = VitalType.HEART_RATE }) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Log Vital")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VitalSummaryCard(
                title = "Heart Rate",
                valueText = snapshot.latestHeartRate?.let { "${it.value.roundToInt()} bpm" } ?: "-- bpm",
                subtitle = snapshot.latestHeartRate?.let { formatVitalTime(it.timestampMs) } ?: "Tap to log",
                icon = Icons.Default.Favorite,
                accentColor = HealthHeartRed,
                onClick = { logDialogType = VitalType.HEART_RATE },
                modifier = Modifier.weight(1f),
            )
            VitalSummaryCard(
                title = "Blood Oxygen",
                valueText = snapshot.latestSpO2?.let { "${it.value.roundToInt()}%" } ?: "--%",
                subtitle = snapshot.latestSpO2?.let { formatVitalTime(it.timestampMs) } ?: "Tap to log",
                icon = Icons.Default.Air,
                accentColor = HealthBlue,
                onClick = { logDialogType = VitalType.SPO2 },
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VitalSummaryCard(
                title = "Sleep",
                valueText = snapshot.latestSleep?.let {
                    String.format(Locale.US, "%.1f hrs", it.value)
                } ?: "-- hrs",
                subtitle = snapshot.latestSleep?.let {
                    "Goal ${snapshot.sleepGoalHours.roundToInt()}h · ${formatVitalTime(it.timestampMs)}"
                } ?: "Goal ${snapshot.sleepGoalHours.roundToInt()}h · Tap to log",
                icon = Icons.Default.Bedtime,
                accentColor = HealthIndigo,
                onClick = { logDialogType = VitalType.SLEEP },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            HydrationCard(
                glasses = snapshot.waterGlassesToday,
                goal = snapshot.waterGoal,
                progress = snapshot.waterProgress,
                onDecrement = { HealthRepository.adjustWaterGlasses(-1) },
                onIncrement = { HealthRepository.adjustWaterGlasses(+1) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }

        // 3. Wearables & Ring Telemetry Card
        WearablesWellnessCard(
            status = status,
            snapshot = snapshot,
            onOpenSettings = onOpenSettings,
        )

        // 4. Recent Vitals History
        RecentVitalsCard(
            entries = snapshot.vitalEntries,
            onAddVital = { logDialogType = VitalType.HEART_RATE },
            onDeleteVital = { HealthRepository.deleteVital(it) },
        )
    }

    logDialogType?.let { initialType ->
        LogVitalDialog(
            initialType = initialType,
            onDismiss = { logDialogType = null },
            onSave = { type, value ->
                HealthRepository.logVital(type = type, value = value)
                logDialogType = null
            },
        )
    }

    if (showStepGoalDialog) {
        StepGoalDialog(
            currentGoal = snapshot.stepGoal,
            onDismiss = { showStepGoalDialog = false },
            onSave = { newGoal ->
                HealthRepository.setStepGoal(newGoal)
                showStepGoalDialog = false
            },
        )
    }
}

@Composable
private fun DailyActivityCard(
    snapshot: HealthSnapshot,
    isGlassesConnected: Boolean,
    onRequestStepPermission: () -> Unit,
    onEditGoal: () -> Unit,
    onPushToGlasses: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = HealthGreen.copy(alpha = 0.14f),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                                contentDescription = "Steps",
                                tint = HealthGreen,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Daily Activity",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when {
                                snapshot.isStepTrackingActive -> "Live device step counter active"
                                !snapshot.hasActivityPermission -> "Permission needed for live step tracking"
                                !snapshot.hasStepSensor -> "Step sensor unavailable on this device"
                                else -> "Waiting for first step reading"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                IconButton(onClick = onEditGoal) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit step goal",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Big Step Count + Goal
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "%,d", snapshot.stepsToday),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "/ ${String.format(Locale.US, "%,d", snapshot.stepGoal)} steps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(
                    text = "${snapshot.stepPercent}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HealthGreen,
                )
            }

            LinearProgressIndicator(
                progress = { snapshot.stepProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = HealthGreen,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            // Distance & Calories Stat Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActivityStatPill(
                    icon = Icons.Default.Route,
                    label = "Distance",
                    value = String.format(Locale.US, "%.2f mi", snapshot.estimatedDistanceMiles),
                    tint = HealthBlue,
                    modifier = Modifier.weight(1f),
                )
                ActivityStatPill(
                    icon = Icons.Default.LocalFireDepartment,
                    label = "Active Burn",
                    value = "${snapshot.estimatedCalories} kcal",
                    tint = HealthAmber,
                    modifier = Modifier.weight(1f),
                )
            }

            if (!snapshot.hasActivityPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Grant Activity permission to count steps automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onRequestStepPermission) {
                            Text("Enable")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onPushToGlasses,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (isGlassesConnected) "Push Health Summary to Glasses"
                    else "Preview Health Summary on HUD",
                )
            }
        }
    }
}

@Composable
private fun ActivityStatPill(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun VitalSummaryCard(
    title: String,
    valueText: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Log $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HydrationCard(
    glasses: Int,
    goal: Int,
    progress: Float,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = HealthBlue.copy(alpha = 0.14f),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.WaterDrop,
                            contentDescription = "Hydration",
                            tint = HealthBlue,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(onClick = onDecrement),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Remove glass",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(HealthBlue.copy(alpha = 0.16f))
                            .clickable(onClick = onIncrement),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add glass",
                            tint = HealthBlue,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Text(
                text = "Hydration",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "$glasses / $goal cups",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = HealthBlue,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
    }
}

@Composable
private fun WearablesWellnessCard(
    status: GlassesStatus,
    snapshot: HealthSnapshot,
    onOpenSettings: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Wearables & R1 Ring",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onOpenSettings) {
                    Text("Devices")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WearTimeChip(
                    title = status.displayModelLabel.replace("Even Realities ", "Even "),
                    connected = status.isGlassesConnected,
                    battery = status.glassesBattery,
                    wearText = "Worn ${HealthMetricsCalculator.formatDurationMinutes(snapshot.glassesWearMinutesToday)}",
                    icon = if (status.isGlassesConnected) Icons.Default.BluetoothConnected else Icons.Default.BluetoothDisabled,
                    modifier = Modifier.weight(1f),
                )
                WearTimeChip(
                    title = "Even R1 Ring",
                    connected = status.isRingConnected,
                    battery = status.ringBattery,
                    wearText = "Active ${HealthMetricsCalculator.formatDurationMinutes(snapshot.ringWearMinutesToday)}",
                    icon = Icons.Default.RadioButtonChecked,
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = "Even R1 streams swipe & tap gestures, battery, and battery-saving periodic vitals (HR every 5 min · SpO₂ every 30 min while worn); daily steps use your phone's hardware step sensor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun R1AutoBiometricsCard(
    biometrics: RingBiometricsState,
    nowMs: Long,
    onToggleAutoMeasure: (Boolean) -> Unit,
    onToggleWearing: (Boolean) -> Unit,
    onMeasureHeartRate: () -> Unit,
    onMeasureSpO2: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val active = biometrics.autoMeasureEnabled && biometrics.isWearingRing
    val statusColor = when {
        active -> HealthGreen
        biometrics.isRingConnected -> HealthAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Even R1 Auto-Monitoring",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Text(
                            text = when {
                                active -> "Wearing ring · Battery-saving schedule active"
                                !biometrics.isRingConnected -> "Ring offline · Paused to save battery"
                                !biometrics.isWearingRing -> "Ring not worn · Paused to save battery"
                                else -> "Auto-monitoring paused"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                        )
                    }
                }
                Switch(
                    checked = biometrics.autoMeasureEnabled,
                    onCheckedChange = onToggleAutoMeasure,
                )
            }

            if (biometrics.isRingConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Currently wearing Even R1 ring",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Switch(
                        checked = biometrics.isWearingRing,
                        onCheckedChange = onToggleWearing,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            // Heart Rate schedule row (Every 5 minutes)
            BiometricScheduleRow(
                icon = Icons.Default.Favorite,
                accentColor = HealthHeartRed,
                title = "Heart Rate",
                cadenceLabel = "Every ${biometrics.heartRateIntervalMinutes} min while worn",
                countdownLabel = when {
                    biometrics.activeMeasurement == VitalType.HEART_RATE -> "Measuring..."
                    active -> "Next in ${RingBiometricsSchedulePolicy.formatCountdown(biometrics.nextHeartRateDueMs, nowMs)}"
                    else -> "Paused"
                },
                enabled = biometrics.isRingConnected && biometrics.activeMeasurement == null,
                onMeasureNow = onMeasureHeartRate,
            )

            // Blood Oxygen schedule row (Every 30 minutes)
            BiometricScheduleRow(
                icon = Icons.Default.Air,
                accentColor = HealthBlue,
                title = "Blood Oxygen (SpO₂)",
                cadenceLabel = "Every ${biometrics.spo2IntervalMinutes} min to save battery",
                countdownLabel = when {
                    biometrics.activeMeasurement == VitalType.SPO2 -> "Measuring..."
                    active -> "Next in ${RingBiometricsSchedulePolicy.formatCountdown(biometrics.nextSpO2DueMs, nowMs)}"
                    else -> "Paused"
                },
                enabled = biometrics.isRingConnected && biometrics.activeMeasurement == null,
                onMeasureNow = onMeasureSpO2,
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = biometrics.lastTelemetryStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (!biometrics.isRingConnected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = onOpenSettings) {
                            Text("Sync R1")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BiometricScheduleRow(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    cadenceLabel: String,
    countdownLabel: String,
    enabled: Boolean,
    onMeasureNow: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.14f),
            modifier = Modifier.size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "$cadenceLabel · $countdownLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        OutlinedButton(
            onClick = onMeasureNow,
            enabled = enabled,
        ) {
            Text("Measure")
        }
    }
}

@Composable
private fun WearTimeChip(
    title: String,
    connected: Boolean,
    battery: Int?,
    wearText: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (connected) HealthGreen else Color(0xFFC62828)),
                )
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (connected) HealthGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = wearText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = buildString {
                    append(if (connected) "Connected" else "Offline")
                    battery?.let { append(" · $it%") }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentVitalsCard(
    entries: List<VitalEntry>,
    onAddVital: () -> Unit,
    onDeleteVital: (String) -> Unit,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent Vitals Log",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onAddVital) {
                    Text("+ Add")
                }
            }

            if (entries.isEmpty()) {
                Text(
                    text = "No vitals recorded yet. Tap any card above to log Heart Rate, SpO₂, or Sleep.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else {
                entries.take(8).forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${entry.type.label}: ${entry.formattedValue()}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${entry.source} · ${formatVitalTime(entry.timestampMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onDeleteVital(entry.id) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete entry",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogVitalDialog(
    initialType: VitalType,
    onDismiss: () -> Unit,
    onSave: (VitalType, Float) -> Unit,
) {
    var selectedType by remember(initialType) { mutableStateOf(initialType) }
    var rawValue by remember(initialType) { mutableStateOf("") }
    val parsed = rawValue.trim().toFloatOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log ${selectedType.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VitalType.entries.forEach { type ->
                        val selected = selectedType == type
                        Surface(
                            onClick = {
                                selectedType = type
                                rawValue = ""
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                            ) {
                                Text(
                                    text = when (type) {
                                        VitalType.HEART_RATE -> "HR"
                                        VitalType.SPO2 -> "SpO₂"
                                        VitalType.SLEEP -> "Sleep"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = rawValue,
                    onValueChange = { rawValue = it },
                    label = {
                        Text(
                            when (selectedType) {
                                VitalType.HEART_RATE -> "Beats per minute (e.g. 72)"
                                VitalType.SPO2 -> "Oxygen saturation % (e.g. 98)"
                                VitalType.SLEEP -> "Hours slept (e.g. 7.5)"
                            },
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (selectedType == VitalType.SLEEP) {
                            KeyboardType.Decimal
                        } else {
                            KeyboardType.Number
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { parsed?.let { onSave(selectedType, it) } },
                enabled = parsed != null && parsed > 0f,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun StepGoalDialog(
    currentGoal: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var input by remember(currentGoal) { mutableStateOf(currentGoal.toString()) }
    val parsed = input.trim().toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Daily Step Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Steps per day (1,000 - 30,000)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(5_000, 8_000, 10_000, 12_000).forEach { preset ->
                        OutlinedButton(
                            onClick = { input = preset.toString() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("${preset / 1000}k")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { parsed?.let { onSave(it) } },
                enabled = parsed != null && parsed in HealthSnapshot.MIN_STEP_GOAL..HealthSnapshot.MAX_STEP_GOAL,
            ) {
                Text("Save Goal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

private fun formatVitalTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Just now"
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(timestampMs))
}

@Preview(showBackground = true)
@Composable
fun HealthScreenPreview() {
    DailydriverTheme {
        HealthScreen(
            previewSnapshot = HealthSnapshot(
                dayKey = "2026-12-03",
                stepsToday = 5_420,
                stepGoal = 8_000,
                hasStepSensor = true,
                hasActivityPermission = true,
                isStepTrackingActive = true,
                waterGlassesToday = 5,
                waterGoal = 8,
                glassesWearMinutesToday = 135,
                ringWearMinutesToday = 95,
                vitalEntries = listOf(
                    VitalEntry(
                        id = "1",
                        type = VitalType.HEART_RATE,
                        value = 68f,
                        timestampMs = 1_764_800_000_000L,
                    ),
                    VitalEntry(
                        id = "2",
                        type = VitalType.SPO2,
                        value = 98f,
                        timestampMs = 1_764_796_000_000L,
                    ),
                    VitalEntry(
                        id = "3",
                        type = VitalType.SLEEP,
                        value = 7.5f,
                        timestampMs = 1_764_760_000_000L,
                    ),
                ),
            ),
            previewStatus = GlassesStatus(
                glassesModel = DeviceModel.G2,
                isGlassesReady = true,
                isLeftGlassesConnected = true,
                isRightGlassesConnected = true,
                glassesBattery = 84,
                isRingConnected = true,
                ringBattery = 91,
            ),
            previewBiometrics = RingBiometricsState(
                autoMeasureEnabled = true,
                isRingConnected = true,
                hasDirectBleGatt = true,
                isWearingRing = true,
                nextHeartRateDueMs = 1_764_800_252_000L,
                nextSpO2DueMs = 1_764_801_680_000L,
                lastTelemetryStatus = "Wearing Even R1 · HR every 5m, SpO₂ every 30m",
            ),
        )
    }
}
