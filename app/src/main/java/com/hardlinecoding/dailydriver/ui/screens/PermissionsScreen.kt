package com.hardlinecoding.dailydriver.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hardlinecoding.dailydriver.ui.theme.DailydriverTheme

data class PermissionInfo(
    val id: String,
    val title: String,
    val description: String,
    val isGranted: Boolean = false,
)

val defaultPermissions = listOf(
    PermissionInfo(
        id = "bluetooth",
        title = "Bluetooth",
        description = "Scans, pairs, and maintains live connections with Even Realities G1/G2 glasses and Even R1 ring.",
    ),
    PermissionInfo(
        id = "notification_listener",
        title = "Notification Listener Access",
        description = "Reads incoming phone notifications and prioritizes messages so they display on your glasses dashboard.",
    ),
    PermissionInfo(
        id = "notifications",
        title = "Post Notifications",
        description = "Allows the background glasses connection service to display its persistent status notification.",
    ),
    PermissionInfo(
        id = "location",
        title = "Location Information",
        description = "Obtains GPS and location data for real-time local weather and navigation features.",
    ),
    PermissionInfo(
        id = "battery_optimization",
        title = "Battery Optimization Disable",
        description = "Prevents Android from terminating the companion BLE connection in the background.",
    ),
    PermissionInfo(
        id = "microphone",
        title = "Microphone",
        description = "Captures audio for voice commands, calls, and audio features on your glasses.",
    ),
    PermissionInfo(
        id = "calendar",
        title = "Calendar Events",
        description = "Views upcoming calendar entries to display schedule reminders and daily briefings on your glasses.",
    ),
    PermissionInfo(
        id = "activity_recognition",
        title = "Physical Activity & Steps",
        description = "Reads the device step counter sensor for live daily step tracking on the Health page.",
    ),
    PermissionInfo(
        id = "storage",
        title = "Storage",
        description = "Accesses storage to save photos, recordings, logs, and offline data.",
    ),
    PermissionInfo(
        id = "camera",
        title = "Camera",
        description = "Accesses camera for photo capture, HUD features, and visual recognition.",
    ),
)

object PermissionsRepository {
    val permissionsList = mutableStateListOf<PermissionInfo>().apply {
        addAll(defaultPermissions)
    }
}

fun getAndroidPermissionsForId(id: String): Array<String> {
    return when (id) {
        "microphone" -> arrayOf(Manifest.permission.RECORD_AUDIO)
        "storage" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        "camera" -> arrayOf(Manifest.permission.CAMERA)
        "bluetooth" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }
        "notifications" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyArray()
        }
        "location" -> arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        "calendar" -> arrayOf(
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR,
        )
        "activity_recognition" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)
        } else {
            emptyArray()
        }
        else -> emptyArray()
    }
}

fun checkSystemPermission(context: Context, id: String): Boolean {
    val reqPermissions = getAndroidPermissionsForId(id)
    if (reqPermissions.isNotEmpty()) {
        return reqPermissions.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }
    return when (id) {
        "notification_listener" ->
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        "notifications" -> NotificationManagerCompat.from(context).areNotificationsEnabled()
        "battery_optimization" -> {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }
        else -> true
    }
}

@Composable
fun PermissionsScreen(
    modifier: Modifier = Modifier,
    permissions: SnapshotStateList<PermissionInfo> = PermissionsRepository.permissionsList,
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showWizard by remember { mutableStateOf(false) }
    var currentStep by remember { mutableIntStateOf(0) }

    fun refreshPermissionStatuses() {
        if (isPreview) return
        permissions.indices.forEach { index ->
            val sysGranted = checkSystemPermission(context, permissions[index].id)
            permissions[index] = permissions[index].copy(isGranted = sysGranted)
        }
    }

    LaunchedEffect(Unit) {
        refreshPermissionStatuses()
    }

    if (!isPreview) {
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    refreshPermissionStatuses()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "Permission Statuses",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalDivider()
        Spacer(modifier = Modifier.height(16.dp))

        permissions.forEach { permission ->
            val statusText = if (permission.isGranted) "Granted" else "Denied"
            val statusColor = if (permission.isGranted) Color(0xFF2E7D32) else Color(0xFFC62828)

            Text(
                text = buildAnnotatedString {
                    append("${permission.title}: ")
                    withStyle(style = SpanStyle(color = statusColor, fontWeight = FontWeight.Bold)) {
                        append(statusText)
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    refreshPermissionStatuses()
                    currentStep = 0
                    showWizard = true
                },
            ) {
                Text(text = "Permission Wizard")
            }

            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                },
            ) {
                Text(text = "Notification Access")
            }
        }
    }

    if (showWizard && permissions.isNotEmpty()) {
        PermissionWizardDialog(
            permissions = permissions,
            currentStep = currentStep,
            onStepChange = { step -> currentStep = step },
            onPermissionResponse = { index, isGranted ->
                permissions[index] = permissions[index].copy(isGranted = isGranted)
                if (currentStep < (permissions.size - 1)) {
                    currentStep++
                } else {
                    refreshPermissionStatuses()
                    showWizard = false
                }
            },
            onDismiss = {
                refreshPermissionStatuses()
                showWizard = false
            },
        )
    }
}

@Composable
fun PermissionWizardDialog(
    permissions: List<PermissionInfo>,
    currentStep: Int,
    onStepChange: (Int) -> Unit,
    onPermissionResponse: (index: Int, isGranted: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val permission = permissions.getOrNull(currentStep) ?: return
    val progress = (currentStep + 1).toFloat() / permissions.size.toFloat()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { resultMap ->
        val allGranted = resultMap.values.all { it }
        onPermissionResponse(currentStep, allGranted)
    }

    fun requestPermissionAndAdvance() {
        val reqPermissions = getAndroidPermissionsForId(permission.id)
        if (reqPermissions.isNotEmpty()) {
            permissionLauncher.launch(reqPermissions)
        } else if (permission.id == "notification_listener") {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            onPermissionResponse(currentStep, checkSystemPermission(context, permission.id))
        } else if (permission.id == "battery_optimization") {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}"),
                )
                context.startActivity(intent)
            }
            onPermissionResponse(currentStep, checkSystemPermission(context, permission.id))
        } else {
            onPermissionResponse(currentStep, true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Permission Wizard (${currentStep + 1}/${permissions.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = permission.title,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        text = {
            Column {
                Text(
                    text = permission.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = buildAnnotatedString {
                        append("Current Status: ")
                        val statusText = if (permission.isGranted) "Granted" else "Denied"
                        val statusColor = if (permission.isGranted) Color(0xFF2E7D32) else Color(0xFFC62828)
                        withStyle(style = SpanStyle(color = statusColor, fontWeight = FontWeight.Bold)) {
                            append(statusText)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { requestPermissionAndAdvance() },
            ) {
                Text(text = "Approve")
            }
        },
        dismissButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentStep > 0) {
                    TextButton(
                        onClick = { onStepChange(currentStep - 1) },
                    ) {
                        Text(text = "Back")
                    }
                }
                OutlinedButton(
                    onClick = { onPermissionResponse(currentStep, false) },
                ) {
                    Text(text = "Skip")
                }
            }
        },
    )
}

@Preview(showBackground = true)
@Composable
fun PermissionsScreenPreview() {
    DailydriverTheme {
        PermissionsScreen()
    }
}
