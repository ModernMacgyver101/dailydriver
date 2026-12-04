package com.hardlinecoding.dailydriver.data

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.hardlinecoding.dailydriver.engine.MiniAppEngine
import com.hardlinecoding.dailydriver.engine.apps.MainHudLayout
import com.mentra.bluetoothsdk.BatteryStatusEvent
import com.mentra.bluetoothsdk.BluetoothError
import com.mentra.bluetoothsdk.ButtonPressEvent
import com.mentra.bluetoothsdk.ConnectOptions
import com.mentra.bluetoothsdk.Device
import com.mentra.bluetoothsdk.DeviceManager
import com.mentra.bluetoothsdk.DeviceModel
import com.mentra.bluetoothsdk.DeviceStore
import com.mentra.bluetoothsdk.GlassesConnectionState
import com.mentra.bluetoothsdk.GlassesRuntimeState
import com.mentra.bluetoothsdk.MentraBluetoothScanCallback
import com.mentra.bluetoothsdk.MentraBluetoothSdk
import com.mentra.bluetoothsdk.MentraBluetoothSdkCallback
import com.mentra.bluetoothsdk.MicPcmEvent
import com.mentra.bluetoothsdk.ScanDiagnostic
import com.mentra.bluetoothsdk.ScanSession
import com.mentra.bluetoothsdk.ScanStopReason
import com.mentra.bluetoothsdk.SwipeEvent
import com.mentra.bluetoothsdk.TouchEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class GlassesModelPreference(val label: String) {
    AUTO("Auto (G2 / G1)"),
    G2("Even G2"),
    G1("Even G1"),
}

data class GlassesStatus(
    val glassesConnectionState: GlassesConnectionState = GlassesConnectionState.DISCONNECTED,
    val isLeftGlassesConnected: Boolean = false,
    val isRightGlassesConnected: Boolean = false,
    val isGlassesReady: Boolean = false,
    val isRingConnected: Boolean = false,
    val isRingReady: Boolean = false,
    val isCaseConnected: Boolean = false,
    val isSyncingGlasses: Boolean = false,
    val isSyncingRing: Boolean = false,
    val isWorn: Boolean = false,
    val isHeadUp: Boolean = false,
    val glassesModel: DeviceModel? = null,
    val deviceName: String = "Even Realities",
    val glassesDeviceName: String? = null,
    val ringDeviceName: String? = null,
    val ringMacAddress: String? = null,
    val caseDeviceName: String? = null,
    val glassesBattery: Int? = null,
    val isGlassesCharging: Boolean = false,
    val ringBattery: Int? = null,
    val caseBattery: Int? = null,
    val isCaseCharging: Boolean = false,
    val isCaseOpen: Boolean? = null,
    val isCaseRemoved: Boolean? = null,
    val glassesSignalDbm: Int? = null,
    val ringSignalDbm: Int? = null,
    val firmwareVersion: String? = null,
    val leftFirmwareVersion: String? = null,
    val rightFirmwareVersion: String? = null,
    val serialNumber: String? = null,
    val style: String? = null,
    val color: String? = null,
    val lastConnectedDevice: String? = null,
    val lastConnectedModel: String? = null,
    val lastConnectedRing: String? = null,
    val selectedModelPreference: GlassesModelPreference = GlassesModelPreference.AUTO,
    val discoveredGlasses: List<Device> = emptyList(),
    val discoveredRings: List<Device> = emptyList(),
    val scanStatusMessage: String? = null,
    val lastErrorMessage: String? = null,
    val lastDisplayedText: String = "",
    val lastHudLayout: MainHudLayout? = null,
    val isDisplayAwake: Boolean = false,
    val lastMetricsUpdatedMs: Long? = null,
    val displayComfort: DisplayComfortSettings = DisplayComfortSettings(),
    val headTiltCalibration: HeadTiltCalibration = HeadTiltCalibration(),
    val calibrationStep: CalibrationStep = CalibrationStep.IDLE,
    val calibrationHint: String? = null,
    val currentTiltDegrees: Float? = null,
    val isImuStreaming: Boolean = false,
    val lastRingGesture: RingGestureEvent? = null,
    val recentGestures: List<RingGestureEvent> = emptyList(),
    val ringGestureCount: Int = 0,
    val invertRingSwipe: Boolean = false,
    val isGlassesMicActive: Boolean = false,
) {
    val isGlassesConnected: Boolean
        get() = isLeftGlassesConnected || isRightGlassesConnected ||
            glassesConnectionState == GlassesConnectionState.CONNECTED

    val isSyncing: Boolean
        get() = isSyncingGlasses || isSyncingRing

    val isConnected: Boolean
        get() = isGlassesConnected || isRingConnected

    val displayModelLabel: String
        get() = when (glassesModel) {
            DeviceModel.G1 -> "Even Realities G1"
            DeviceModel.G2 -> "Even Realities G2"
            else -> lastConnectedModel ?: deviceName
        }

    val activeDisplayProfile: DisplayHardwareProfile
        get() = resolveDisplayHardwareProfile(glassesModel, selectedModelPreference, lastConnectedModel)
}

class GlassesManager private constructor(context: Context) {
    var teleprompterPayload: String? = null
    var teleprompterIsPlaying: Boolean by mutableStateOf(false)
    var teleprompterWpm: Int by mutableIntStateOf(120)
    var teleprompterScript: String by mutableStateOf("")
    var teleprompterWordIndex: Int by mutableIntStateOf(0)
    
    var translatorPayload: String? = null
    var translatorState: String by mutableStateOf("IDLE") // IDLE, LISTENING, THINKING, ERROR, RESULT
    var translatorDetectedLanguage: String by mutableStateOf("")
    var translatorResult: String by mutableStateOf("")

    private var teleprompterJob: Job? = null
    
    private val appContext: Context = context.applicationContext

    companion object {
        private const val TAG = "GlassesManager"
        private const val PREFS_NAME = "glasses_prefs"
        private const val METRICS_POLL_INTERVAL_MS = 45_000L
        private const val DASHBOARD_CLOCK_REFRESH_MS = 60_000L
        private const val GLASSES_SCAN_TIMEOUT_MS = 9_000L
        private const val RING_SCAN_TIMEOUT_MS = 10_000L
        private const val DEFAULT_CONNECT_FALLBACK_MS = 8_000L

        @Volatile
        var instance: GlassesManager? = null
            private set

        fun getInstance(context: Context): GlassesManager {
            return instance ?: synchronized(this) {
                instance ?: GlassesManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var status by mutableStateOf(loadInitialStatus())
        private set

    val aiHelperController: AiHelperController = AiHelperController(appContext, this)
    val translatorController: TranslatorController = TranslatorController(appContext, this)
    val meetingController: MeetingController = MeetingController(appContext, this)
    val miniAppEngine: MiniAppEngine = MiniAppEngine(this, appContext)

    @Volatile
    var onMicPcmListener: ((MicPcmEvent) -> Unit)? = null

    private var activeScanSession: ScanSession? = null
    private var syncFlowJob: Job? = null
    private var metricsPollJob: Job? = null
    private var dashboardClockJob: Job? = null
    private var displayComfortSyncJob: Job? = null
    private var displayPreviewRestoreJob: Job? = null
    private var displayAutoHideJob: Job? = null
    private var calibrationJob: Job? = null
    private val headTiltTracker = HeadTiltTracker()
    private val ringGestureRecognizer = RingGestureRecognizer()
    private val calibrationSamples = mutableListOf<Vec3>()
    private var lastTiltUiUpdateMs: Long = 0L
    private var lastHandledHeadUp: Boolean? = null
    private var lastDoubleTapAtMs: Long = 0L
    private var pendingDisplayText: String? = null
    private var pendingHudLayout: MainHudLayout? = null
    private var lastPushedText: String? = null
    private var lastPushedAtMs: Long = 0L
    private var storeListenerId: String? = null
    private var syncRingAfterGlasses: Boolean = false
    private var ringLinkJob: Job? = null

    init {
        startTeleprompterLoop()
    }

    private fun startTeleprompterLoop() {
        teleprompterJob?.cancel()
        teleprompterJob = scope.launch {
            while (isActive) {
                if (teleprompterIsPlaying && teleprompterScript.isNotBlank()) {
                    val words = teleprompterScript.split(Regex("\\s+"))
                    if (teleprompterWordIndex < words.size) {
                        val visibleWords = words.drop(teleprompterWordIndex).take(12).joinToString(" ")
                        val status = "Playing ($teleprompterWpm WPM)"
                        teleprompterPayload = "TELEPROMPTER\n$status\n\n$visibleWords"
                        
                        if (miniAppEngine.dashboardCardIndex == com.hardlinecoding.dailydriver.engine.apps.DashboardApp.CARD_TELEPROMPTER) {
                            miniAppEngine.refreshDisplay(resetAutoHide = false)
                        }
                        
                        teleprompterWordIndex++
                        val msPerWord = (60_000 / teleprompterWpm).toLong()
                        delay(msPerWord)
                    } else {
                        teleprompterIsPlaying = false
                        teleprompterPayload = "TELEPROMPTER\nFinished\n\n" + words.takeLast(12).joinToString(" ")
                        if (miniAppEngine.dashboardCardIndex == com.hardlinecoding.dailydriver.engine.apps.DashboardApp.CARD_TELEPROMPTER) {
                            miniAppEngine.refreshDisplay(resetAutoHide = false)
                        }
                        delay(500)
                    }
                } else {
                    val words = teleprompterScript.split(Regex("\\s+"))
                    val visibleWords = if (words.isEmpty() || teleprompterScript.isBlank()) {
                        "Open Teleprompter in phone app\nto load script and begin."
                    } else {
                        words.drop(teleprompterWordIndex).take(12).joinToString(" ")
                    }
                    val status = if (teleprompterScript.isNotBlank()) "Paused (Tap to play)" else ""
                    teleprompterPayload = "TELEPROMPTER\n$status\n\n$visibleWords".trim()
                    
                    delay(200)
                }
            }
        }
    }

    private val listener = object : MentraBluetoothSdkCallback() {
        override fun onGlassesChanged(glasses: GlassesRuntimeState) {
            Log.d(
                TAG,
                "onGlassesChanged: connection=${glasses.connection}, connected=${glasses.connected}, ready=${glasses.ready}",
            )
            syncFromStoreAndRuntime(glasses)
        }

        override fun onDeviceDiscovered(device: Device) {
            Log.d(
                TAG,
                "onDeviceDiscovered: model=${device.model}, name=${device.name}, address=${device.address}",
            )
            if (device.model == DeviceModel.R1) {
                val updated = (status.discoveredRings + device).distinctBy { it.id }
                status = status.copy(discoveredRings = updated)
            } else if (device.model == DeviceModel.G1 || device.model == DeviceModel.G2) {
                val updated = (status.discoveredGlasses + device).distinctBy { it.id }
                status = status.copy(discoveredGlasses = updated)
            }
        }

        override fun onDefaultDeviceChanged(device: Device?) {
            Log.d(TAG, "onDefaultDeviceChanged: ${device?.model} / ${device?.name}")
            if (device != null && (device.model == DeviceModel.G1 || device.model == DeviceModel.G2)) {
                val modelLabel = modelDisplayName(device.model)
                prefs.edit {
                    putString("glasses_device_name", device.name)
                    putString("last_connected_device", device.name)
                    putString("last_connected_model", modelLabel)
                }
                status = status.copy(
                    glassesModel = device.model,
                    deviceName = modelLabel,
                    glassesDeviceName = device.name,
                    lastConnectedDevice = device.name,
                    lastConnectedModel = modelLabel,
                )
            }
        }

        override fun onBatteryStatus(event: BatteryStatusEvent) {
            Log.d(TAG, "onBatteryStatus: level=${event.level}, charging=${event.charging}")
            val level = event.level?.takeIf { it in 0..100 }
            val charging = event.charging
            if (level != null) {
                prefs.edit { putInt("glasses_battery", level) }
                status = status.copy(
                    glassesBattery = level,
                    isGlassesCharging = charging ?: status.isGlassesCharging,
                    lastMetricsUpdatedMs = System.currentTimeMillis(),
                )
                refreshDashboardIfActive()
            } else if (charging != null) {
                status = status.copy(
                    isGlassesCharging = charging,
                    lastMetricsUpdatedMs = System.currentTimeMillis(),
                )
            }
        }

        override fun onHeadUpChanged(headUp: Boolean) {
            Log.d(TAG, "onHeadUpChanged: headUp=$headUp")
            // Ignore synthetic headUp toggles emitted by Even G2 right after DOUBLE_CLICK
            if ((System.currentTimeMillis() - lastDoubleTapAtMs) < 700L) return
            // When calibrated IMU streaming is active (Even G2), real pitch angle drives head-up
            // state directly so G2's double-tap headUp toggle does not fight the tilt angle sensor.
            if (status.isImuStreaming && status.headTiltCalibration.isLevelCalibrated) return
            status = status.copy(isHeadUp = headUp)
            handleHeadUpTransition(headUp)
        }

        override fun onRawEvent(eventName: String, values: Map<String, Any>) {
            when (eventName) {
                "accel_event" -> {
                    val x = (values["x"] as? Number)?.toFloat() ?: return
                    val y = (values["y"] as? Number)?.toFloat() ?: return
                    val z = (values["z"] as? Number)?.toFloat() ?: return
                    val ts = (values["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis()
                    scope.launch {
                        handleAccelSample(Vec3(x, y, z), ts)
                    }
                }

                "log" -> {
                    val msg = values["message"] as? String ?: return
                    // 1. Rescue G2/R1 touch & swipe events that G2.kt's 250ms debounce drops when
                    //    IMU_DATA_REPORT packets arrive right before a ring swipe/tap.
                    G2RawEventRescue.parseEvenHubGestureFromLog(msg)?.let { rescued ->
                        scope.launch {
                            handleIncomingHardwareGesture(
                                deviceModel = "Even Realities G2",
                                rawGestureName = rescued.gestureName,
                                eventSource = rescued.eventSource,
                                isSwipe = rescued.isSwipe,
                                timestampMs = System.currentTimeMillis(),
                            )
                        }
                    }
                    // 2. Inspect raw direct-BLE Even R1 notifications for gestures & PPG biometrics
                    G2RawEventRescue.parseR1NotificationLog(msg)?.let { (shortUuid, bytes) ->
                        val ts = System.currentTimeMillis()
                        RingGestureRecognizer.parseRawR1Packet(bytes)?.let { gestureType ->
                            scope.launch {
                                handleIncomingHardwareGesture(
                                    deviceModel = "Even Realities R1",
                                    rawGestureName = gestureType.name.lowercase(),
                                    eventSource = null,
                                    isSwipe = gestureType.isSwipe,
                                    timestampMs = ts,
                                )
                            }
                        }
                        scope.launch {
                            RingBiometricsMonitor.onRingNotificationBytes(shortUuid, bytes, ts)
                        }
                    }
                }
            }
        }

        override fun onTouch(event: TouchEvent) {
            val eventSource = (event.values["source"] as? Number)?.toInt()
            Log.d(
                TAG,
                "onTouch: model=${event.deviceModel}, gesture=${event.gestureName}, source=$eventSource, isSwipe=${event.isSwipe}",
            )
            handleIncomingHardwareGesture(
                deviceModel = event.deviceModel,
                rawGestureName = event.gestureName,
                eventSource = eventSource,
                isSwipe = event.isSwipe,
                timestampMs = event.timestamp ?: System.currentTimeMillis(),
            )
        }

        override fun onSwipe(event: SwipeEvent) {
            val eventSource = (event.values["source"] as? Number)?.toInt()
            Log.d(
                TAG,
                "onSwipe: model=${event.deviceModel}, gesture=${event.gestureName}, source=$eventSource",
            )
            // Routed through RingGestureRecognizer which deduplicates identical onTouch+onSwipe
            // callbacks within 240ms while ensuring swipe-only SDK paths are never dropped.
            handleIncomingHardwareGesture(
                deviceModel = event.deviceModel,
                rawGestureName = event.gestureName,
                eventSource = eventSource,
                isSwipe = true,
                timestampMs = event.timestamp ?: System.currentTimeMillis(),
            )
        }

        override fun onButtonPress(event: ButtonPressEvent) {
            Log.d(TAG, "onButtonPress: pressType=${event.pressType}, buttonId=${event.buttonId}")
            handleIncomingHardwareGesture(
                deviceModel = status.displayModelLabel,
                rawGestureName = event.pressType,
                eventSource = null,
                isSwipe = false,
                timestampMs = event.timestamp ?: System.currentTimeMillis(),
            )
        }

        override fun onMicPcm(event: MicPcmEvent) {
            onMicPcmListener?.invoke(event)
        }

        override fun onScanStopped(reason: ScanStopReason) {
            Log.d(TAG, "onScanStopped: reason=$reason")
        }

        override fun onError(error: BluetoothError) {
            Log.e(TAG, "SDK Error: ${error.message} (code: ${error.code})")
            status = status.copy(
                lastErrorMessage = error.message,
                scanStatusMessage = null,
            )
        }
    }

    private val mentraSdk: MentraBluetoothSdk = MentraBluetoothSdk.create(appContext, listener)

    init {
        instance = this
        // Avoid MentraOS's 3-second boot banner clearing our dashboard right after connection
        runCatching {
            DeviceStore.set("bluetooth", "shouldSendBootingMessage", false)
            DeviceStore.set("bluetooth", "use_native_dashboard", false)
            DeviceStore.set("bluetooth", "imu_enabled", status.displayComfort.dismissMode.allowsHeadTilt)
            seedDisplayComfortToStore(status.activeDisplayProfile, status.displayComfort)
        }

        // Initialize persistent local stores for customizable dashboard, notes, notification filter & health
        NotesRepository.init(appContext)
        DashboardConfigRepository.init(appContext)
        NotificationFilterRepository.init(appContext)
        HealthRepository.init(appContext)
        RingBiometricsMonitor.init(appContext)
        AiHelperRepository.init(appContext)

        // Observe DeviceStore directly so we capture G1/G2/R1/Case metrics that aren't all
        // surfaced through GlassesRuntimeState (e.g. R1 ring battery & connection, case battery,
        // left/right firmware versions, signal strength).
        storeListenerId = DeviceStore.store.addListener { category, _ ->
            if (category == "glasses" || category == "bluetooth") {
                scope.launch {
                    syncFromStoreAndRuntime(null)
                }
            }
        }

        // Sync initial live state from the SDK (in case foreground service kept a session alive)
        syncFromStoreAndRuntime(mentraSdk.getGlasses())

        // Start periodic dashboard clock updater, weather & calendar refresh
        WeatherRepository.updateWeather(appContext) {
            scope.launch { refreshDashboardIfActive() }
        }
        CalendarRepository.refresh(appContext) {
            scope.launch { refreshDashboardIfActive() }
        }
        startDashboardClockLoop()
    }

    private fun loadInitialStatus(): GlassesStatus {
        val savedPrefName = prefs.getString("selected_model_pref", GlassesModelPreference.AUTO.name)
        val modelPref = GlassesModelPreference.entries.firstOrNull { it.name == savedPrefName }
            ?: GlassesModelPreference.AUTO
        val savedDismissName = prefs.getString("dismiss_mode", DisplayDismissMode.BOTH.name)
        val dismissMode = DisplayDismissMode.entries.firstOrNull { it.name == savedDismissName }
            ?: DisplayDismissMode.BOTH
        val displayComfort = DisplayComfortSettings(
            g2Height = DisplayHardwareProfile.EVEN_G2.clampHeight(
                prefs.getInt("g2_display_height", DisplayHardwareProfile.EVEN_G2.defaultHeight),
            ),
            g2Depth = DisplayHardwareProfile.EVEN_G2.clampDepth(
                prefs.getInt("g2_display_depth", DisplayHardwareProfile.EVEN_G2.defaultDepth),
            ),
            g1Height = DisplayHardwareProfile.EVEN_G1.clampHeight(
                prefs.getInt("g1_display_height", DisplayHardwareProfile.EVEN_G1.defaultHeight),
            ),
            g1Depth = DisplayHardwareProfile.EVEN_G1.clampDepth(
                prefs.getInt("g1_display_depth", DisplayHardwareProfile.EVEN_G1.defaultDepth),
            ),
            headUpAngle = prefs.getInt(
                "head_up_angle",
                DisplayComfortSettings.DEFAULT_HEAD_UP_ANGLE,
            ).coerceIn(DisplayComfortSettings.HEAD_UP_ANGLE_RANGE),
            screenTimeoutSeconds = prefs.getInt(
                "screen_timeout_seconds",
                DisplayComfortSettings.DEFAULT_SCREEN_TIMEOUT_SECONDS,
            ).coerceIn(DisplayComfortSettings.SCREEN_TIMEOUT_RANGE),
            dismissMode = dismissMode,
            keepScreenOn = prefs.getBoolean("keep_screen_on", false),
        )
        val calibration = loadHeadTiltCalibration()
        return GlassesStatus(
            deviceName = prefs.getString("device_name", "Even Realities") ?: "Even Realities",
            glassesDeviceName = prefs.getString("glasses_device_name", null),
            ringDeviceName = prefs.getString("ring_device_name", null),
            caseDeviceName = prefs.getString("case_device_name", null),
            lastConnectedDevice = prefs.getString("last_connected_device", null),
            lastConnectedModel = prefs.getString("last_connected_model", null),
            lastConnectedRing = prefs.getString("last_connected_ring", null),
            selectedModelPreference = modelPref,
            displayComfort = displayComfort,
            headTiltCalibration = calibration,
            invertRingSwipe = prefs.getBoolean("invert_ring_swipe", false),
        )
    }

    private fun loadHeadTiltCalibration(): HeadTiltCalibration {
        if (!prefs.contains("cal_level_x")) return HeadTiltCalibration()
        val level = Vec3(
            x = prefs.getFloat("cal_level_x", 0f),
            y = prefs.getFloat("cal_level_y", 0f),
            z = prefs.getFloat("cal_level_z", 1f),
        ).normalized() ?: return HeadTiltCalibration()
        val up = if (prefs.contains("cal_up_x")) {
            Vec3(
                x = prefs.getFloat("cal_up_x", 0f),
                y = prefs.getFloat("cal_up_y", 1f),
                z = prefs.getFloat("cal_up_z", 0f),
            ).normalized()
        } else {
            null
        }
        val ts = prefs.getLong("cal_timestamp_ms", 0L).takeIf { it > 0L }
        return HeadTiltCalibration(levelGravity = level, upTangent = up, calibratedAtMs = ts)
    }

    private fun persistHeadTiltCalibration(calibration: HeadTiltCalibration) {
        prefs.edit {
            val level = calibration.levelGravity
            if (level == null) {
                remove("cal_level_x")
                remove("cal_level_y")
                remove("cal_level_z")
                remove("cal_up_x")
                remove("cal_up_y")
                remove("cal_up_z")
                remove("cal_timestamp_ms")
            } else {
                putFloat("cal_level_x", level.x)
                putFloat("cal_level_y", level.y)
                putFloat("cal_level_z", level.z)
                val up = calibration.upTangent
                if (up != null) {
                    putFloat("cal_up_x", up.x)
                    putFloat("cal_up_y", up.y)
                    putFloat("cal_up_z", up.z)
                } else {
                    remove("cal_up_x")
                    remove("cal_up_y")
                    remove("cal_up_z")
                }
                putLong("cal_timestamp_ms", calibration.calibratedAtMs ?: System.currentTimeMillis())
            }
        }
    }

    fun setModelPreference(pref: GlassesModelPreference) {
        prefs.edit { putString("selected_model_pref", pref.name) }
        status = status.copy(selectedModelPreference = pref)
    }

    fun hasBlePermissions(): Boolean {
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    fun isBluetoothEnabled(): Boolean {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    private fun syncFromStoreAndRuntime(runtimeGlasses: GlassesRuntimeState?) {
        val glassesMap = DeviceStore.store.getCategory("glasses")
        val btMap = DeviceStore.store.getCategory("bluetooth")

        val wasReady = status.isGlassesReady
        val wasRingConnected = status.isRingConnected

        val storeConnected = glassesMap["connected"] as? Boolean ?: false
        val storeFullyBooted = glassesMap["fullyBooted"] as? Boolean ?: false
        val storeConnState = GlassesConnectionState.fromValue(glassesMap["connectionState"] as? String)

        val effectiveConnState = when {
            runtimeGlasses != null -> runtimeGlasses.connection
            storeConnected || storeFullyBooted -> GlassesConnectionState.CONNECTED
            else -> storeConnState
        }
        val effectiveConnected = (runtimeGlasses?.connected == true) || storeConnected || storeFullyBooted ||
            effectiveConnState == GlassesConnectionState.CONNECTED
        val effectiveReady = (runtimeGlasses?.ready == true) || storeFullyBooted

        val rawModel = (glassesMap["deviceModel"] as? String)?.takeIf { it.isNotBlank() }
        val connectedRuntime = runtimeGlasses as? GlassesRuntimeState.Connected
        val resolvedModel = connectedRuntime?.device?.deviceModel
            ?: rawModel?.let { DeviceModel.fromDeviceType(it) }?.takeIf { it == DeviceModel.G1 || it == DeviceModel.G2 }
            ?: status.glassesModel

        val storeBtName = (glassesMap["bluetoothName"] as? String)?.takeIf { it.isNotBlank() }
            ?: (btMap["device_name"] as? String)?.takeIf { it.isNotBlank() }
        val resolvedGlassesName = connectedRuntime?.device?.bluetoothName
            ?: storeBtName
            ?: status.glassesDeviceName

        val batteryFromRuntime = connectedRuntime?.battery?.level?.takeIf { it in 0..100 }
        val batteryFromStore = (glassesMap["batteryLevel"] as? Number)?.toInt()?.takeIf { it in 0..100 }
        val resolvedGlassesBattery = batteryFromRuntime ?: batteryFromStore ?: if (effectiveConnected) status.glassesBattery else null
        val resolvedGlassesCharging = connectedRuntime?.battery?.charging
            ?: (glassesMap["charging"] as? Boolean)
            ?: false

        // Case metrics (especially reported by Even G1)
        val caseBattery = (glassesMap["caseBatteryLevel"] as? Number)?.toInt()?.takeIf { it in 0..100 }
        val caseCharging = glassesMap["caseCharging"] as? Boolean ?: false
        val caseOpen = glassesMap["caseOpen"] as? Boolean
        val caseRemoved = glassesMap["caseRemoved"] as? Boolean
        val caseConnected = caseBattery != null || caseCharging || (caseRemoved == false)

        // R1 Ring metrics
        val ringConnected = glassesMap["controllerConnected"] as? Boolean ?: false
        val ringReady = glassesMap["controllerFullyBooted"] as? Boolean ?: false
        val ringBattery = (glassesMap["controllerBatteryLevel"] as? Number)?.toInt()?.takeIf { it in 0..100 }
        val ringMac = (glassesMap["controllerMacAddress"] as? String)?.takeIf { it.isNotBlank() }
        val ringNameFromStore = (btMap["controller_device_name"] as? String)?.takeIf { it.isNotBlank() }
            ?.let { if (it.startsWith("EVEN", ignoreCase = true)) it else "Even R1 ($it)" }
        val resolvedRingName = ringNameFromStore ?: status.ringDeviceName

        // Signal & firmware metrics
        val signalDbm = connectedRuntime?.signal?.strengthDbm
            ?: (glassesMap["signalStrength"] as? Number)?.toInt()?.takeIf { it != -1 && it != 0 }
        val ringSignal = (glassesMap["ringSignalStrength"] as? Number)?.toInt()?.takeIf { it != -1 && it != 0 }
            ?: (glassesMap["controllerSignalStrength"] as? Number)?.toInt()?.takeIf { it != -1 && it != 0 }
        val fwVersion = connectedRuntime?.firmware?.version
            ?: (glassesMap["firmwareVersion"] as? String)?.takeIf { it.isNotBlank() }
        val leftFw = (glassesMap["leftFirmwareVersion"] as? String)?.takeIf { it.isNotBlank() }
        val rightFw = (glassesMap["rightFirmwareVersion"] as? String)?.takeIf { it.isNotBlank() }
        val serial = connectedRuntime?.device?.serialNumber
            ?: (glassesMap["serialNumber"] as? String)?.takeIf { it.isNotBlank() }
        val style = connectedRuntime?.device?.style
            ?: (glassesMap["style"] as? String)?.takeIf { it.isNotBlank() }
        val color = connectedRuntime?.device?.color
            ?: (glassesMap["color"] as? String)?.takeIf { it.isNotBlank() }
        val headUp = glassesMap["headUp"] as? Boolean ?: status.isHeadUp

        val modelLabel = resolvedModel?.let { modelDisplayName(it) } ?: status.deviceName

        if (effectiveConnected && resolvedGlassesName != null) {
            prefs.edit {
                putString("glasses_device_name", resolvedGlassesName)
                putString("device_name", modelLabel)
                putString("last_connected_device", resolvedGlassesName)
                putString("last_connected_model", modelLabel)
            }
        }
        if (ringConnected && resolvedRingName != null) {
            prefs.edit {
                putString("ring_device_name", resolvedRingName)
                putString("last_connected_ring", resolvedRingName)
            }
        }

        val batteryChanged = resolvedGlassesBattery != status.glassesBattery || ringBattery != status.ringBattery
        val hasLiveMetrics = resolvedGlassesBattery != null || ringBattery != null || caseBattery != null || signalDbm != null

        status = status.copy(
            glassesConnectionState = effectiveConnState,
            isLeftGlassesConnected = effectiveConnected,
            isRightGlassesConnected = effectiveConnected,
            isGlassesReady = effectiveReady,
            isRingConnected = ringConnected || ringReady,
            isRingReady = ringReady,
            isCaseConnected = caseConnected,
            isSyncingGlasses = if (effectiveConnected && effectiveReady) false else status.isSyncingGlasses,
            isSyncingRing = if (ringConnected || ringReady) false else status.isSyncingRing,
            isWorn = effectiveConnected && effectiveReady,
            isHeadUp = headUp,
            glassesModel = resolvedModel,
            deviceName = modelLabel,
            glassesDeviceName = resolvedGlassesName,
            ringDeviceName = resolvedRingName,
            ringMacAddress = ringMac,
            glassesBattery = resolvedGlassesBattery,
            isGlassesCharging = resolvedGlassesCharging,
            ringBattery = if (ringConnected || ringReady) ringBattery ?: status.ringBattery else null,
            caseBattery = caseBattery,
            isCaseCharging = caseCharging,
            isCaseOpen = caseOpen,
            isCaseRemoved = caseRemoved,
            glassesSignalDbm = signalDbm,
            ringSignalDbm = ringSignal,
            firmwareVersion = fwVersion ?: status.firmwareVersion,
            leftFirmwareVersion = leftFw ?: status.leftFirmwareVersion,
            rightFirmwareVersion = rightFw ?: status.rightFirmwareVersion,
            serialNumber = serial ?: status.serialNumber,
            style = style ?: status.style,
            color = color ?: status.color,
            lastConnectedDevice = if (effectiveConnected) resolvedGlassesName ?: status.lastConnectedDevice else status.lastConnectedDevice,
            lastConnectedModel = if (effectiveConnected) modelLabel else status.lastConnectedModel,
            lastConnectedRing = if (ringConnected || ringReady) resolvedRingName ?: status.lastConnectedRing else status.lastConnectedRing,
            scanStatusMessage = when {
                effectiveReady && !status.isSyncingRing -> null
                else -> status.scanStatusMessage
            },
            lastErrorMessage = if (effectiveConnected || ringConnected) null else status.lastErrorMessage,
            lastMetricsUpdatedMs = if (hasLiveMetrics) System.currentTimeMillis() else status.lastMetricsUpdatedMs,
        )

        // Keep RingBiometricsMonitor synchronized with live R1 connection & wear state
        RingBiometricsMonitor.updateRingConnection(
            isConnected = status.isRingConnected,
            hasDirectBleGatt = RingBiometricsMonitor.hasActiveDirectBleGatt(),
        )

        // Transition: Glasses just became ready!
        if (effectiveReady && !wasReady) {
            Log.d(TAG, "Glasses became READY ($modelLabel). Polling metrics and pushing HUD...")
            startMetricsPolling()
            requestMetricsNow()
            scope.launch {
                // Short settle delay so G2 EvenHub page / G1 UART finishes setup
                delay(400)
                val queuedLayout = pendingHudLayout
                val queuedText = pendingDisplayText
                pendingHudLayout = null
                pendingDisplayText = null
                when {
                    queuedLayout != null -> pushHudLayout(queuedLayout, force = true)
                    queuedText != null -> pushToDisplay(queuedText, force = true)
                    else -> miniAppEngine.refreshDisplay()
                }
                // Start IMU streaming for head-tilt angle detection (Even G2) once EvenHub page is live
                syncImuStreamingState()
                // Link R1 ring to G2 if the ring connected before glasses finished booting
                if (status.isRingConnected || !status.ringMacAddress.isNullOrBlank()) {
                    ensureRingLinkedToGlasses()
                }
            }
            // Re-apply saved optical height, distance, and head-up angle after DeviceManager's
            // 2000ms reconnect restore (which clamps depth to 1..4 and would lose G2 Near=0 or G1 5..9).
            scope.launch {
                delay(2400)
                if (status.isGlassesReady) {
                    applyAllDisplayComfortToHardware(status.activeDisplayProfile, status.displayComfort)
                    syncImuStreamingState()
                }
            }
            // If user tapped Sync All and ring isn't connected yet, start ring sync now
            if (syncRingAfterGlasses && !status.isRingConnected && !status.isSyncingRing) {
                syncRingAfterGlasses = false
                scope.launch {
                    delay(800)
                    syncRing()
                }
            }
        }

        // Transition: Ring just connected!
        if ((ringConnected || ringReady) && !wasRingConnected) {
            Log.d(TAG, "Even R1 Ring connected! Requesting ring battery, linking to G2 & starting metrics poll...")
            startMetricsPolling()
            scope.launch {
                delay(500)
                requestRingMetricsNow()
                if (status.isGlassesReady) {
                    ensureRingLinkedToGlasses()
                }
            }
        }

        // Transition: Head-up state changed in DeviceStore while ready (G1 firmware sensor fallback)
        if (effectiveReady &&
            !(status.isImuStreaming && status.headTiltCalibration.isLevelCalibrated) &&
            headUp != lastHandledHeadUp
        ) {
            handleHeadUpTransition(headUp)
        }

        // Transition: Glasses disconnected while previously ready
        if (wasReady && !effectiveReady) {
            displayAutoHideJob?.cancel()
            displayAutoHideJob = null
            calibrationJob?.cancel()
            headTiltTracker.reset()
            lastHandledHeadUp = null
            status = status.copy(
                isDisplayAwake = false,
                isImuStreaming = false,
                currentTiltDegrees = null,
                calibrationStep = CalibrationStep.IDLE,
            )
        }

        // Stop polling if both glasses and ring disconnected
        if (!status.isConnected) {
            stopMetricsPolling()
        } else if (batteryChanged && effectiveReady) {
            refreshDashboardIfActive()
        }
    }

    /**
     * Connects to both Even Realities glasses (G2/G1) and Even R1 ring sequentially so scans never
     * collide inside the SDK's shared DeviceManager scan slot.
     */
    fun syncAll(forceFreshScan: Boolean = false) {
        if (!ensureBleReady()) return
        syncRingAfterGlasses = !status.isRingConnected
        if (!status.isGlassesConnected) {
            syncGlasses(forceFreshScan = forceFreshScan)
        } else if (!status.isRingConnected) {
            syncRingAfterGlasses = false
            syncRing(forceFreshScan = forceFreshScan)
        } else {
            refreshMetrics()
            miniAppEngine.refreshDisplay()
        }
    }

    /**
     * Scans for and connects Even Realities G2 or G1 glasses according to [GlassesModelPreference].
     */
    fun syncGlasses(forceFreshScan: Boolean = false) {
        Log.d(TAG, "syncGlasses(forceFreshScan=$forceFreshScan, pref=${status.selectedModelPreference})")
        if (!ensureBleReady()) return

        stopActiveScan()
        syncFlowJob?.cancel()

        status = status.copy(
            isSyncingGlasses = true,
            lastErrorMessage = null,
            scanStatusMessage = "Preparing glasses connection...",
            discoveredGlasses = emptyList(),
        )

        syncFlowJob = scope.launch {
            try {
                // 1. Fast path: try reconnecting saved default glasses if it matches preference
                val defaultDevice = mentraSdk.getDefaultDevice()
                val matchesPref = defaultDevice != null && when (status.selectedModelPreference) {
                    GlassesModelPreference.AUTO -> defaultDevice.model == DeviceModel.G2 || defaultDevice.model == DeviceModel.G1
                    GlassesModelPreference.G2 -> defaultDevice.model == DeviceModel.G2
                    GlassesModelPreference.G1 -> defaultDevice.model == DeviceModel.G1
                }

                if (!forceFreshScan && matchesPref) {
                    status = status.copy(
                        scanStatusMessage = "Reconnecting to ${defaultDevice.name} (${modelDisplayName(defaultDevice.model)})...",
                    )
                    Log.d(TAG, "Trying connectDefault() for ${defaultDevice.model} / ${defaultDevice.name}")
                    mentraSdk.connectDefault()

                    // Wait up to DEFAULT_CONNECT_FALLBACK_MS for connection; if not connected, fall back to scan
                    val deadline = System.currentTimeMillis() + DEFAULT_CONNECT_FALLBACK_MS
                    while (isActive && System.currentTimeMillis() < deadline) {
                        if (status.isGlassesConnected || status.isGlassesReady) {
                            return@launch
                        }
                        delay(300)
                    }
                    if (status.isGlassesConnected) return@launch
                    Log.d(TAG, "Default reconnect timed out; falling back to BLE scan...")
                }

                // 2. Active scan based on model preference
                val modelsToScan = when (status.selectedModelPreference) {
                    GlassesModelPreference.AUTO -> listOf(DeviceModel.G2, DeviceModel.G1)
                    GlassesModelPreference.G2 -> listOf(DeviceModel.G2)
                    GlassesModelPreference.G1 -> listOf(DeviceModel.G1)
                }

                var connectedTarget: Device? = null
                var diagnosticHint: String? = null

                for (model in modelsToScan) {
                    if (!isActive || status.isGlassesConnected) break
                    status = status.copy(
                        scanStatusMessage = "Scanning for ${modelDisplayName(model)}...",
                    )
                    val (found, diagnostic) = scanOnce(model, GLASSES_SCAN_TIMEOUT_MS, autoStopOnFirst = true)
                    if (diagnostic != null) {
                        diagnosticHint = diagnostic.message
                    }
                    val first = found.firstOrNull()
                    if (first != null) {
                        connectedTarget = first
                        status = status.copy(
                            scanStatusMessage = "Connecting to ${first.name} (${modelDisplayName(first.model)})...",
                        )
                        mentraSdk.connect(first, ConnectOptions(saveAsDefault = true))
                        break
                    }
                }

                if (connectedTarget == null && !status.isGlassesConnected) {
                    status = status.copy(
                        isSyncingGlasses = false,
                        scanStatusMessage = null,
                        lastErrorMessage = diagnosticHint
                            ?: "No Even Realities G2 or G1 glasses found nearby. Ensure they are awake and not connected to another app.",
                    )
                    // Still try ring if Sync All was requested
                    if (syncRingAfterGlasses && !status.isRingConnected) {
                        syncRingAfterGlasses = false
                        syncRing(forceFreshScan = forceFreshScan)
                    }
                } else {
                    // Wait briefly for GATT handshake before clearing spinner if stalled
                    val connectDeadline = System.currentTimeMillis() + 15_000L
                    while (isActive && System.currentTimeMillis() < connectDeadline) {
                        if (status.isGlassesReady) return@launch
                        delay(300)
                    }
                    if (!status.isGlassesReady && !status.isGlassesConnected) {
                        status = status.copy(
                            isSyncingGlasses = false,
                            scanStatusMessage = null,
                            lastErrorMessage = "Connection timed out. Put glasses near phone and tap Sync again.",
                        )
                    } else {
                        status = status.copy(isSyncingGlasses = false, scanStatusMessage = null)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in syncGlasses: ${e.message}", e)
                status = status.copy(
                    isSyncingGlasses = false,
                    scanStatusMessage = null,
                    lastErrorMessage = e.message ?: "Failed to sync glasses",
                )
            }
        }
    }

    /**
     * Scans for and connects the Even R1 Ring without disturbing an active glasses connection.
     */
    fun syncRing(forceFreshScan: Boolean = false) {
        Log.d(TAG, "syncRing(forceFreshScan=$forceFreshScan)")
        if (!ensureBleReady()) return

        stopActiveScan()
        status = status.copy(
            isSyncingRing = true,
            lastErrorMessage = null,
            scanStatusMessage = "Searching for Even R1 ring...",
            discoveredRings = emptyList(),
        )

        scope.launch {
            try {
                // Fast path: reconnect saved default controller if present
                val savedController = DeviceStore.get("bluetooth", "default_controller") as? String
                val savedRingName = DeviceStore.get("bluetooth", "controller_device_name") as? String
                if (!forceFreshScan && !savedController.isNullOrBlank() && !savedRingName.isNullOrBlank()) {
                    status = status.copy(scanStatusMessage = "Reconnecting to Even R1 ($savedRingName)...")
                    DeviceManager.getInstance().connectDefaultController()
                    val deadline = System.currentTimeMillis() + 5_000L
                    while (isActive && System.currentTimeMillis() < deadline) {
                        if (status.isRingConnected) return@launch
                        delay(250)
                    }
                }

                // Active BLE scan for Even R1
                status = status.copy(scanStatusMessage = "Scanning for Even R1 ring...")
                val (foundRings, diagnostic) = scanOnce(DeviceModel.R1, RING_SCAN_TIMEOUT_MS, autoStopOnFirst = true)
                val ring = foundRings.firstOrNull()
                if (ring != null) {
                    status = status.copy(scanStatusMessage = "Connecting to Even R1 (${ring.name})...")
                    mentraSdk.connect(
                        ring,
                        ConnectOptions(saveAsDefault = false, cancelExistingConnectionAttempt = true),
                    )
                    val connectDeadline = System.currentTimeMillis() + 12_000L
                    while (isActive && System.currentTimeMillis() < connectDeadline) {
                        if (status.isRingConnected) return@launch
                        delay(250)
                    }
                    if (!status.isRingConnected) {
                        status = status.copy(
                            isSyncingRing = false,
                            scanStatusMessage = null,
                            lastErrorMessage = "Even R1 ring connection timed out. Wake the ring and try again.",
                        )
                    }
                } else {
                    status = status.copy(
                        isSyncingRing = false,
                        scanStatusMessage = null,
                        lastErrorMessage = diagnostic?.message
                            ?: "No Even R1 ring found nearby. Make sure the ring is awake and charged.",
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in syncRing: ${e.message}", e)
                status = status.copy(
                    isSyncingRing = false,
                    scanStatusMessage = null,
                    lastErrorMessage = e.message ?: "Failed to connect Even R1 ring",
                )
            }
        }
    }

    /**
     * Connects directly to a specific discovered [Device] (G1, G2, or R1).
     */
    fun connectDevice(device: Device) {
        if (!ensureBleReady()) return
        stopActiveScan()
        try {
            if (device.model == DeviceModel.R1) {
                status = status.copy(
                    isSyncingRing = true,
                    scanStatusMessage = "Connecting to Even R1 (${device.name})...",
                    lastErrorMessage = null,
                )
                mentraSdk.connect(device, ConnectOptions(saveAsDefault = false))
            } else {
                status = status.copy(
                    isSyncingGlasses = true,
                    scanStatusMessage = "Connecting to ${device.name} (${modelDisplayName(device.model)})...",
                    lastErrorMessage = null,
                )
                mentraSdk.connect(device, ConnectOptions(saveAsDefault = true))
            }
        } catch (e: Exception) {
            Log.e(TAG, "connectDevice failed: ${e.message}", e)
            status = status.copy(
                isSyncingGlasses = false,
                isSyncingRing = false,
                scanStatusMessage = null,
                lastErrorMessage = e.message ?: "Connection failed",
            )
        }
    }

    private suspend fun scanOnce(
        model: DeviceModel,
        timeoutMs: Long,
        autoStopOnFirst: Boolean,
    ): Pair<List<Device>, ScanDiagnostic?> {
        val deferred = kotlinx.coroutines.CompletableDeferred<Pair<List<Device>, ScanDiagnostic?>>()
        var latestDiagnostic: ScanDiagnostic? = null
        var session: ScanSession? = null

        val callback = object : MentraBluetoothScanCallback() {
            override fun onResults(devices: List<Device>) {
                val filtered = devices.filter { it.model == model }
                if (filtered.isEmpty()) return
                if (model == DeviceModel.R1) {
                    status = status.copy(discoveredRings = (status.discoveredRings + filtered).distinctBy { it.id })
                } else {
                    status = status.copy(discoveredGlasses = (status.discoveredGlasses + filtered).distinctBy { it.id })
                }
                if (autoStopOnFirst && !deferred.isCompleted) {
                    deferred.complete(filtered to latestDiagnostic)
                    session?.stop()
                }
            }

            override fun onDiagnostic(diagnostic: ScanDiagnostic) {
                latestDiagnostic = diagnostic
            }

            override fun onComplete(devices: List<Device>) {
                if (!deferred.isCompleted) {
                    deferred.complete(devices.filter { it.model == model } to latestDiagnostic)
                }
            }

            override fun onError(error: BluetoothError) {
                if (!deferred.isCompleted) {
                    deferred.complete(emptyList<Device>() to ScanDiagnostic(error.code, error.message))
                }
            }
        }

        try {
            session = mentraSdk.scan(model, callback, timeoutMs)
            activeScanSession = session
            return deferred.await()
        } catch (e: Exception) {
            return emptyList<Device>() to ScanDiagnostic("scan_error", e.message ?: "Scan failed")
        } finally {
            session?.stop()
            if (activeScanSession === session) {
                activeScanSession = null
            }
        }
    }

    fun stopActiveScan() {
        activeScanSession?.stop()
        activeScanSession = null
        runCatching { mentraSdk.stopScan() }
    }

    /**
     * Pushes the reorganized two-corner Main Dashboard HUD layout into the single full-screen
     * EvenHub container (Container 1 + `evt-0` event-capture = 2 total containers).
     *
     * Keeping Even G2 on a single full-screen text container prevents G2 firmware's 4-container
     * limit (`080A6202080A` / `SYSTEM_EXIT`) from tearing down our EvenHub page, ensuring R1 ring
     * swipes, taps, and IMU updates stay continuously active with zero page rebuilds.
     */
    fun pushHudLayout(
        layout: MainHudLayout,
        force: Boolean = false,
        resetAutoHide: Boolean = true,
    ) {
        val sgc = DeviceManager.getInstance().sgc
        val isG2 = status.glassesModel == DeviceModel.G2 || sgc?.javaClass?.simpleName == "G2"
        val renderedText = sanitizeDisplayText(
            layout.toMonospaceText(widthChars = if (isG2) 44 else 38),
        )
        status = status.copy(
            lastDisplayedText = renderedText,
            lastHudLayout = layout,
        )

        if (!status.isGlassesConnected) {
            Log.d(TAG, "pushHudLayout preview-only (glasses disconnected)")
            return
        }

        if (!status.isGlassesReady) {
            Log.d(TAG, "pushHudLayout queued until glasses finish booting")
            pendingHudLayout = layout
            pendingDisplayText = null
            return
        }

        val now = System.currentTimeMillis()
        if (!force && renderedText == lastPushedText && (now - lastPushedAtMs) < 350L) {
            if (resetAutoHide) {
                scheduleDisplayAutoHide()
            }
            return
        }
        lastPushedText = renderedText
        lastPushedAtMs = now
        status = status.copy(isDisplayAwake = true)
        if (resetAutoHide) {
            scheduleDisplayAutoHide()
        }

        scope.launch(Dispatchers.Main.immediate) {
            try {
                mentraSdk.displayText(renderedText)
            } catch (e: Exception) {
                Log.e(TAG, "Error pushing HUD layout: ${e.message}", e)
            }
        }
    }

    /**
     * Sends text to display on the connected Even Realities G1/G2 glasses.
     * Queues the payload if glasses are currently mid-boot and automatically flushes once ready.
     */
    fun pushToDisplay(
        text: String,
        force: Boolean = false,
        resetAutoHide: Boolean = true,
    ) {
        val sanitized = sanitizeDisplayText(text)
        status = status.copy(
            lastDisplayedText = sanitized,
            lastHudLayout = null,
        )

        if (!status.isGlassesConnected) {
            Log.d(TAG, "pushToDisplay preview-only (glasses disconnected)")
            return
        }

        if (!status.isGlassesReady) {
            Log.d(TAG, "pushToDisplay queued until glasses finish booting")
            pendingDisplayText = sanitized
            pendingHudLayout = null
            return
        }

        val now = System.currentTimeMillis()
        if (!force && sanitized == lastPushedText && (now - lastPushedAtMs) < 350L) {
            if (resetAutoHide && sanitized.isNotBlank()) {
                scheduleDisplayAutoHide()
            }
            return
        }
        lastPushedText = sanitized
        lastPushedAtMs = now

        val isMeaningfulContent = sanitized.isNotBlank()
        if (isMeaningfulContent) {
            status = status.copy(isDisplayAwake = true)
            if (resetAutoHide) {
                scheduleDisplayAutoHide()
            } else {
                displayAutoHideJob?.cancel()
                displayAutoHideJob = null
            }
        }

        scope.launch(Dispatchers.Main.immediate) {
            try {
                mentraSdk.displayText(sanitized)
            } catch (e: Exception) {
                Log.e(TAG, "Error pushing text to display: ${e.message}", e)
            }
        }
    }

    /**
     * Wakes the glasses HUD by pushing the active mini-app (e.g., Dashboard) and resetting
     * the auto-hide timer.
     */
    fun wakeDisplay() {
        displayPreviewRestoreJob?.cancel()
        if (!status.isGlassesReady) return
        Log.d(TAG, "Waking glasses display")
        val layout = miniAppEngine.currentMainHudLayout()
        if (layout != null) {
            pushHudLayout(layout, force = true, resetAutoHide = true)
        } else {
            val payload = miniAppEngine.currentDisplayPayload()
            pushToDisplay(payload, force = true, resetAutoHide = true)
        }
    }

    /**
     * Hides the glasses display (due to auto-hide timeout, head tilt down, or tap away)
     * without erasing the saved mini-app state.
     */
    fun hideDisplay(reason: String = "manual") {
        Log.d(TAG, "Hiding glasses display (reason=$reason)")
        displayAutoHideJob?.cancel()
        displayAutoHideJob = null
        displayPreviewRestoreJob?.cancel()
        pendingDisplayText = null
        pendingHudLayout = null
        lastPushedText = null
        status = status.copy(isDisplayAwake = false)
        if (!status.isGlassesConnected) return
        scope.launch(Dispatchers.Main.immediate) {
            try {
                mentraSdk.clearDisplay()
            } catch (e: Exception) {
                Log.e(TAG, "Error hiding display: ${e.message}", e)
            }
        }
    }

    fun clearDisplay() {
        displayAutoHideJob?.cancel()
        displayAutoHideJob = null
        pendingDisplayText = null
        pendingHudLayout = null
        lastPushedText = null
        displayPreviewRestoreJob?.cancel()
        status = status.copy(lastDisplayedText = "", lastHudLayout = null, isDisplayAwake = false)
        if (!status.isGlassesConnected) return
        scope.launch(Dispatchers.IO) {
            try {
                mentraSdk.clearDisplay()
            } catch (e: Exception) {
                Log.e(TAG, "Error clearing display: ${e.message}", e)
            }
        }
    }

    /**
     * Sets how many seconds the glasses display remains visible before automatically hiding.
     */
    fun setScreenTimeoutSeconds(seconds: Int) {
        val updated = status.displayComfort.withScreenTimeoutSeconds(seconds)
        if (updated == status.displayComfort) return
        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)
        if (status.isGlassesReady && status.isDisplayAwake && !updated.keepScreenOn) {
            scheduleDisplayAutoHide()
        }
    }

    /**
     * Sets whether the user prefers Head Tilt, Tap Away, or Both to wake/dismiss the HUD.
     */
    fun setDismissMode(mode: DisplayDismissMode) {
        val updated = status.displayComfort.withDismissMode(mode)
        if (updated == status.displayComfort) return
        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)
        syncImuStreamingState()
    }

    /**
     * Toggles keeping the glasses HUD continuously awake (disables auto-hide timeout).
     */
    fun setKeepScreenOn(enabled: Boolean) {
        val updated = status.displayComfort.withKeepScreenOn(enabled)
        if (updated == status.displayComfort) return
        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)

        if (enabled) {
            displayAutoHideJob?.cancel()
            displayAutoHideJob = null
            if (status.isGlassesReady && !status.isDisplayAwake) {
                wakeDisplay()
            }
        } else if (status.isGlassesReady && status.isDisplayAwake) {
            scheduleDisplayAutoHide()
        }
    }

    /**
     * Step 1 of Head Tilt calibration: captures the user's natural level (0°) gravity vector
     * from the glasses IMU so tilt angle detection matches the Head-Up Angle setting.
     */
    fun startLevelCalibration() {
        calibrationJob?.cancel()

        if (!status.isGlassesReady) {
            status = status.copy(
                calibrationStep = CalibrationStep.IDLE,
                calibrationHint = "Connect your glasses first to calibrate level.",
            )
            return
        }

        // Even G1 uses built-in firmware head-up angle detection without raw accel streaming.
        if (status.glassesModel == DeviceModel.G1) {
            val angle = status.displayComfort.headUpAngle
            setHeadUpAngle(angle, sendImmediately = true)
            status = status.copy(
                calibrationStep = CalibrationStep.COMPLETED,
                calibrationHint = "Even G1 uses built-in hardware level sensing. Synced wake angle ($angle°) to glasses.",
            )
            pushToDisplay("G1 HEAD-UP SYNCED\nWake Angle: $angle deg", force = true)
            displayPreviewRestoreJob?.cancel()
            displayPreviewRestoreJob = scope.launch {
                delay(3_000L)
                if (status.isGlassesReady) miniAppEngine.refreshDisplay()
            }
            return
        }

        syncImuStreamingState(forceEnable = true)
        calibrationSamples.clear()
        status = status.copy(
            calibrationStep = CalibrationStep.CAPTURING_LEVEL,
            calibrationHint = "Look straight ahead comfortably and hold steady...",
        )
        pushToDisplay("CALIBRATION 1/2\nLook straight ahead\nHold steady...", force = true)

        calibrationJob = scope.launch {
            val startMs = System.currentTimeMillis()
            var firstSampleMs: Long? = null
            while (isActive) {
                val now = System.currentTimeMillis()
                if (calibrationSamples.isNotEmpty() && firstSampleMs == null) {
                    firstSampleMs = now
                }
                val elapsedSinceFirst = firstSampleMs?.let { now - it } ?: 0L
                if (calibrationSamples.size >= 3 || (calibrationSamples.size >= 2 && elapsedSinceFirst >= 900L)) break
                if (now - startMs >= 2_800L) break
                delay(60L)
            }

            val captured = calibrationSamples.toList()
            val updatedCal = HeadTiltCalibration.fromLevelSamples(
                samples = captured,
                existingUpTangent = status.headTiltCalibration.upTangent,
            )
            if (updatedCal == null) {
                status = status.copy(
                    calibrationStep = CalibrationStep.IDLE,
                    calibrationHint = "No motion data received from glasses yet. Make sure you are wearing them and try again.",
                )
                if (status.isGlassesReady) miniAppEngine.refreshDisplay()
                return@launch
            }

            persistHeadTiltCalibration(updatedCal)
            headTiltTracker.reset()
            status = status.copy(
                headTiltCalibration = updatedCal,
                calibrationStep = CalibrationStep.AWAITING_UP_TILT,
                currentTiltDegrees = 0f,
                calibrationHint = "Level (0°) captured! Now tilt your head UP (~25°) and tap Capture Up Tilt.",
            )
            pushToDisplay("LEVEL SAVED (0 deg)\nTilt head UP (~25 deg)\nTap Capture Up Tilt", force = true)
        }
    }

    /**
     * Step 2 of Head Tilt calibration: captures the upward-tilt direction so the glasses can
     * distinguish looking UP (+°) from looking DOWN (-°) and ignore sideways head roll.
     */
    fun captureUpTiltCalibration() {
        calibrationJob?.cancel()
        if (!status.isGlassesReady || !status.headTiltCalibration.isLevelCalibrated) {
            status = status.copy(
                calibrationStep = CalibrationStep.IDLE,
                calibrationHint = "Run Step 1 (Calibrate Level) first.",
            )
            return
        }

        syncImuStreamingState(forceEnable = true)
        calibrationSamples.clear()
        status = status.copy(
            calibrationStep = CalibrationStep.CAPTURING_UP_TILT,
            calibrationHint = "Hold your head tilted UP...",
        )
        pushToDisplay("CALIBRATION 2/2\nHold head tilted UP\nCapturing...", force = true)

        calibrationJob = scope.launch {
            val startMs = System.currentTimeMillis()
            var firstSampleMs: Long? = null
            while (isActive) {
                val now = System.currentTimeMillis()
                if (calibrationSamples.isNotEmpty() && firstSampleMs == null) {
                    firstSampleMs = now
                }
                val elapsedSinceFirst = firstSampleMs?.let { now - it } ?: 0L
                if (calibrationSamples.size >= 2 || (calibrationSamples.isNotEmpty() && elapsedSinceFirst >= 900L)) break
                if (now - startMs >= 2_500L) break
                delay(60L)
            }

            val captured = calibrationSamples.toList()
            val fullCal = status.headTiltCalibration.withUpTiltSamples(captured)
            if (fullCal == null) {
                status = status.copy(
                    calibrationStep = CalibrationStep.AWAITING_UP_TILT,
                    calibrationHint = "Tilt your head a little higher (~20–30° above level) and tap Capture Up Tilt again.",
                )
                pushToDisplay("TILT A BIT HIGHER\nHold head tilted UP\nTap Capture again", force = true)
                return@launch
            }

            persistHeadTiltCalibration(fullCal)
            headTiltTracker.reset()
            val wakeAngle = status.displayComfort.headUpAngle
            status = status.copy(
                headTiltCalibration = fullCal,
                calibrationStep = CalibrationStep.COMPLETED,
                calibrationHint = "Calibration complete! Tilt up to $wakeAngle° to wake the glasses HUD.",
            )
            pushToDisplay("CALIBRATED!\nTilt to $wakeAngle deg\nto wake display", force = true)
            displayPreviewRestoreJob?.cancel()
            displayPreviewRestoreJob = scope.launch {
                delay(3_000L)
                if (status.isGlassesReady) miniAppEngine.refreshDisplay()
            }
            syncImuStreamingState()
        }
    }

    fun finishCalibrationLevelOnly() {
        calibrationJob?.cancel()
        headTiltTracker.reset()
        status = status.copy(
            calibrationStep = CalibrationStep.COMPLETED,
            calibrationHint = "Level saved. Tilt to ${status.displayComfort.headUpAngle}° to wake HUD.",
        )
        if (status.isGlassesReady) miniAppEngine.refreshDisplay()
        syncImuStreamingState()
    }

    fun cancelCalibration() {
        calibrationJob?.cancel()
        status = status.copy(
            calibrationStep = CalibrationStep.IDLE,
            calibrationHint = null,
        )
        if (status.isGlassesReady) miniAppEngine.refreshDisplay()
        syncImuStreamingState()
    }

    fun clearHeadTiltCalibration() {
        calibrationJob?.cancel()
        headTiltTracker.reset()
        val empty = HeadTiltCalibration()
        persistHeadTiltCalibration(empty)
        status = status.copy(
            headTiltCalibration = empty,
            calibrationStep = CalibrationStep.IDLE,
            calibrationHint = null,
            currentTiltDegrees = null,
        )
    }

    private fun syncImuStreamingState(forceEnable: Boolean = false) {
        val activelyCalibrating = status.calibrationStep == CalibrationStep.CAPTURING_LEVEL ||
            status.calibrationStep == CalibrationStep.AWAITING_UP_TILT ||
            status.calibrationStep == CalibrationStep.CAPTURING_UP_TILT
        val shouldEnable = forceEnable || activelyCalibrating || status.displayComfort.dismissMode.allowsHeadTilt

        runCatching {
            DeviceStore.apply("bluetooth", "imu_enabled", shouldEnable)
        }

        if (!status.isGlassesReady) return
        if (status.glassesModel == DeviceModel.G1) return

        scope.launch(Dispatchers.IO) {
            runCatching {
                DeviceManager.getInstance().sgc?.setImuEnabled(shouldEnable)
                Log.d(TAG, "Set glasses IMU streaming enabled=$shouldEnable")
            }.onFailure {
                Log.w(TAG, "Failed to set IMU streaming ($shouldEnable): ${it.message}")
            }
        }
        if (!shouldEnable) {
            headTiltTracker.reset()
            status = status.copy(isImuStreaming = false, currentTiltDegrees = null)
        }
    }

    private fun handleAccelSample(sample: Vec3, timestampMs: Long) {
        val step = status.calibrationStep
        if (step == CalibrationStep.CAPTURING_LEVEL || step == CalibrationStep.CAPTURING_UP_TILT) {
            calibrationSamples.add(sample)
        }

        if (!status.isImuStreaming) {
            status = status.copy(isImuStreaming = true)
        }

        val cal = status.headTiltCalibration
        if (!cal.isLevelCalibrated) return

        val reading = headTiltTracker.update(
            rawSample = sample,
            calibration = cal,
            targetAngleDegrees = status.displayComfort.headUpAngle,
            nowMs = timestampMs,
        ) ?: return

        val isCalibratingNow = step == CalibrationStep.CAPTURING_LEVEL ||
            step == CalibrationStep.AWAITING_UP_TILT ||
            step == CalibrationStep.CAPTURING_UP_TILT

        if (reading.transition != HeadTiltTransition.NONE || (timestampMs - lastTiltUiUpdateMs) >= 90L) {
            lastTiltUiUpdateMs = timestampMs
            status = status.copy(
                currentTiltDegrees = reading.pitchDegrees,
                isHeadUp = reading.isTiltedUp,
            )
        }

        if (isCalibratingNow) return
        if (!status.displayComfort.dismissMode.allowsHeadTilt) return

        when (reading.transition) {
            HeadTiltTransition.WOKE_UP -> {
                Log.d(
                    TAG,
                    "Head tilt matched target (${reading.pitchDegrees.toInt()}° >= ${status.displayComfort.headUpAngle}°): waking HUD",
                )
                wakeDisplay()
            }
            HeadTiltTransition.TILTED_DOWN -> {
                if (!status.displayComfort.keepScreenOn &&
                    status.isDisplayAwake &&
                    !aiHelperController.session.value.isBusy
                ) {
                    Log.d(TAG, "Head tilted back down (${reading.pitchDegrees.toInt()}°): hiding HUD")
                    hideDisplay(reason = "head_tilt_down")
                }
            }
            HeadTiltTransition.NONE -> Unit
        }
    }

    private fun scheduleDisplayAutoHide() {
        displayAutoHideJob?.cancel()
        displayAutoHideJob = null

        val comfort = status.displayComfort
        if (comfort.keepScreenOn || !status.isGlassesReady || aiHelperController.session.value.isBusy) return

        val timeoutMs = comfort.screenTimeoutSeconds * 1_000L
        displayAutoHideJob = scope.launch {
            delay(timeoutMs)
            if (status.isGlassesReady &&
                status.isDisplayAwake &&
                !status.displayComfort.keepScreenOn &&
                !aiHelperController.session.value.isBusy
            ) {
                hideDisplay(reason = "timeout_${comfort.screenTimeoutSeconds}s")
            }
        }
    }

    private fun handleHeadUpTransition(headUp: Boolean) {
        val previous = lastHandledHeadUp
        lastHandledHeadUp = headUp
        if (previous == headUp) return
        if (!status.isGlassesReady) return
        if (!status.displayComfort.dismissMode.allowsHeadTilt) return

        if (headUp) {
            wakeDisplay()
        } else if (!status.displayComfort.keepScreenOn &&
            status.isDisplayAwake &&
            !aiHelperController.session.value.isBusy
        ) {
            hideDisplay(reason = "head_tilt_down")
        }
    }

    /**
     * Adjusts the vertical HUD height on the active glasses model (G2: 0..12, G1: 0..8).
     * Persists immediately and sends smoothly to the connected glasses with optional live preview.
     */
    fun setDisplayHeight(height: Int, sendImmediately: Boolean = false) {
        val profile = status.activeDisplayProfile
        val updated = status.displayComfort.withHeight(profile, height)
        if (updated == status.displayComfort && !sendImmediately) return

        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)
        seedDisplayComfortToStore(profile, updated)
        scheduleDisplayComfortWrite(
            profile = profile,
            comfort = updated,
            immediate = sendImmediately,
            sendHeightOnly = profile == DisplayHardwareProfile.EVEN_G2,
            sendDepthOnly = false,
            sendAngleOnly = false,
            showCalibrationOverlay = true,
        )
    }

    /**
     * Adjusts the optical focal distance / depth on the active glasses model
     * (G2: 0=Near, 1=Medium, 2=Far; G1: 1..9).
     */
    fun setDisplayDepth(depth: Int, sendImmediately: Boolean = false) {
        val profile = status.activeDisplayProfile
        val updated = status.displayComfort.withDepth(profile, depth)
        if (updated == status.displayComfort && !sendImmediately) return

        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)
        seedDisplayComfortToStore(profile, updated)
        scheduleDisplayComfortWrite(
            profile = profile,
            comfort = updated,
            immediate = sendImmediately,
            sendHeightOnly = false,
            sendDepthOnly = profile == DisplayHardwareProfile.EVEN_G2,
            sendAngleOnly = false,
            showCalibrationOverlay = true,
        )
    }

    /**
     * Adjusts the head-up tilt trigger angle (0..60 degrees) supported on both G1 and G2.
     */
    fun setHeadUpAngle(angleDegrees: Int, sendImmediately: Boolean = false) {
        val profile = status.activeDisplayProfile
        val updated = status.displayComfort.withHeadUpAngle(angleDegrees)
        if (updated == status.displayComfort && !sendImmediately) return

        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)
        seedDisplayComfortToStore(profile, updated)
        scheduleDisplayComfortWrite(
            profile = profile,
            comfort = updated,
            immediate = sendImmediately,
            sendHeightOnly = false,
            sendDepthOnly = false,
            sendAngleOnly = true,
            showCalibrationOverlay = false,
        )
    }

    /**
     * Resets display height, focal distance, and head-up angle for the active glasses model to defaults.
     */
    fun resetDisplayComfort() {
        val profile = status.activeDisplayProfile
        val updated = status.displayComfort.resetFor(profile)
        status = status.copy(displayComfort = updated)
        persistDisplayComfort(updated)
        seedDisplayComfortToStore(profile, updated)

        displayComfortSyncJob?.cancel()
        if (status.isGlassesReady) {
            scope.launch(Dispatchers.IO) {
                applyAllDisplayComfortToHardware(profile, updated)
            }
            previewDisplayPositionOnGlasses()
        }
    }

    /**
     * Pushes a crisp optical alignment frame to the glasses HUD so the user can visually verify
     * their height and focal distance in real time, then automatically restores the Dashboard.
     */
    fun previewDisplayPositionOnGlasses() {
        val profile = status.activeDisplayProfile
        val comfort = status.displayComfort
        val h = comfort.heightFor(profile)
        val d = comfort.depthFor(profile)

        val previewFrame = buildString {
            appendLine("+-- DISPLAY ALIGNMENT --+")
            appendLine("Height:   ${profile.formatHeightLabel(h)}")
            appendLine("Distance: ${profile.formatDepthShortLabel(d)}")
            appendLine("Head-Up:  ${comfort.headUpAngle} deg")
            append("+-----------------------+")
        }

        if (status.isGlassesReady) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    DeviceManager.getInstance().sgc?.setDashboardPosition(h, d)
                }
            }
        }

        pushToDisplay(previewFrame, force = true)
        displayPreviewRestoreJob?.cancel()
        displayPreviewRestoreJob = scope.launch {
            delay(3_500L)
            if (status.isGlassesReady) {
                miniAppEngine.refreshDisplay()
            }
        }
    }

    private fun scheduleDisplayComfortWrite(
        profile: DisplayHardwareProfile,
        comfort: DisplayComfortSettings,
        immediate: Boolean,
        sendHeightOnly: Boolean,
        sendDepthOnly: Boolean,
        sendAngleOnly: Boolean,
        showCalibrationOverlay: Boolean,
    ) {
        if (!status.isGlassesReady) return
        displayComfortSyncJob?.cancel()
        displayComfortSyncJob = scope.launch {
            if (!immediate) {
                delay(110L)
            }
            val height = comfort.heightFor(profile)
            val depth = comfort.depthFor(profile)
            val angle = comfort.headUpAngle
            launch(Dispatchers.IO) {
                runCatching {
                    val sgc = DeviceManager.getInstance().sgc ?: return@runCatching
                    when {
                        sendAngleOnly -> sgc.setHeadUpAngle(angle)
                        sendHeightOnly -> sgc.setDashboardHeightOnly(height)
                        sendDepthOnly -> sgc.setDashboardDepthOnly(depth)
                        else -> sgc.setDashboardPosition(height, depth)
                    }
                    Log.d(
                        TAG,
                        "Applied display comfort (${profile.displayName}): height=$height, depth=$depth, angle=$angle",
                    )
                }.onFailure {
                    Log.e(TAG, "Failed to apply display comfort: ${it.message}", it)
                }
            }
            if (showCalibrationOverlay) {
                val previewFrame = buildString {
                    appendLine("+-- DISPLAY ALIGNMENT --+")
                    appendLine("Height:   ${profile.formatHeightLabel(height)}")
                    appendLine("Distance: ${profile.formatDepthShortLabel(depth)}")
                    append("+-----------------------+")
                }
                pushToDisplay(previewFrame, force = immediate)
                displayPreviewRestoreJob?.cancel()
                displayPreviewRestoreJob = scope.launch {
                    delay(3_500L)
                    if (status.isGlassesReady) {
                        miniAppEngine.refreshDisplay()
                    }
                }
            }
        }
    }

    private fun applyAllDisplayComfortToHardware(
        profile: DisplayHardwareProfile,
        comfort: DisplayComfortSettings,
    ) {
        val height = comfort.heightFor(profile)
        val depth = comfort.depthFor(profile)
        seedDisplayComfortToStore(profile, comfort)
        runCatching {
            val sgc = DeviceManager.getInstance().sgc ?: return
            sgc.setDashboardPosition(height, depth)
            sgc.setHeadUpAngle(comfort.headUpAngle)
            Log.d(
                TAG,
                "Synced saved display comfort (${profile.displayName}): height=$height, depth=$depth, angle=${comfort.headUpAngle}",
            )
        }.onFailure {
            Log.w(TAG, "Failed syncing display comfort on ready: ${it.message}")
        }
    }

    private fun seedDisplayComfortToStore(
        profile: DisplayHardwareProfile,
        comfort: DisplayComfortSettings,
    ) {
        runCatching {
            DeviceStore.set("bluetooth", "dashboard_height", comfort.heightFor(profile))
            DeviceStore.set("bluetooth", "dashboard_depth", comfort.depthFor(profile))
            DeviceStore.set("bluetooth", "head_up_angle", comfort.headUpAngle)
        }
    }

    private fun persistDisplayComfort(comfort: DisplayComfortSettings) {
        prefs.edit {
            putInt("g2_display_height", comfort.g2Height)
            putInt("g2_display_depth", comfort.g2Depth)
            putInt("g1_display_height", comfort.g1Height)
            putInt("g1_display_depth", comfort.g1Depth)
            putInt("head_up_angle", comfort.headUpAngle)
            putInt("screen_timeout_seconds", comfort.screenTimeoutSeconds)
            putString("dismiss_mode", comfort.dismissMode.name)
            putBoolean("keep_screen_on", comfort.keepScreenOn)
        }
    }

    fun refreshMetrics() {
        requestMetricsNow()
        requestRingMetricsNow()
        WeatherRepository.updateWeather(appContext, force = true) {
            scope.launch { refreshDashboardIfActive() }
        }
        CalendarRepository.refresh(appContext, force = true) {
            scope.launch { refreshDashboardIfActive() }
        }
    }

    fun notifyDashboardDataChanged() {
        refreshDashboardIfActive()
    }

    private fun requestMetricsNow() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                DeviceManager.getInstance().sgc?.getBatteryStatus()
            }.onFailure {
                Log.w(TAG, "Failed to poll glasses battery: ${it.message}")
            }
        }
    }

    private fun requestRingMetricsNow() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                DeviceManager.getInstance().controller?.getBatteryStatus()
            }.onFailure {
                Log.w(TAG, "Failed to poll ring battery: ${it.message}")
            }
        }
    }

    private fun startMetricsPolling() {
        if (metricsPollJob?.isActive == true) return
        metricsPollJob = scope.launch {
            while (isActive && status.isConnected) {
                delay(METRICS_POLL_INTERVAL_MS)
                if (status.isGlassesReady) requestMetricsNow()
                if (status.isRingConnected) requestRingMetricsNow()
            }
        }
    }

    private fun stopMetricsPolling() {
        metricsPollJob?.cancel()
        metricsPollJob = null
    }

    private fun startDashboardClockLoop() {
        dashboardClockJob?.cancel()
        dashboardClockJob = scope.launch {
            while (isActive) {
                delay(DASHBOARD_CLOCK_REFRESH_MS)
                CalendarRepository.refresh(appContext)
                if (status.isGlassesConnected || status.isRingConnected) {
                    HealthRepository.recordWearMinute(
                        glassesConnected = status.isGlassesConnected,
                        ringConnected = status.isRingConnected,
                    )
                }
                if (!status.isGlassesReady) continue
                if (aiHelperController.session.value.isBusy) continue
                val keepOn = status.displayComfort.keepScreenOn
                if (!status.isDisplayAwake && !keepOn) continue

                if (miniAppEngine.activeApp?.appId == "system.dashboard") {
                    miniAppEngine.refreshDisplay(resetAutoHide = false)
                } else if (keepOn && status.lastDisplayedText.isNotBlank()) {
                    // Keep-alive refresh for custom text when Keep Screen On is active
                    pushToDisplay(status.lastDisplayedText, force = true, resetAutoHide = false)
                }
            }
        }
    }

    private fun refreshDashboardIfActive() {
        if (aiHelperController.session.value.isBusy) return
        if (miniAppEngine.activeApp?.appId == "system.dashboard" &&
            (status.isDisplayAwake || status.displayComfort.keepScreenOn || !status.isGlassesConnected)
        ) {
            miniAppEngine.refreshDisplay(resetAutoHide = false)
        }
    }

    /**
     * Enables or disables the built-in microphone on the connected Even Realities G1/G2 glasses.
     * Decoded 16kHz 16-bit mono PCM audio frames arrive via [onMicPcmListener].
     */
    fun setGlassesMicEnabled(enabled: Boolean) {
        status = status.copy(isGlassesMicActive = enabled && status.isGlassesReady)
        if (!status.isGlassesReady && enabled) return
        scope.launch(Dispatchers.Main.immediate) {
            try {
                mentraSdk.setMicState(
                    enabled = enabled,
                    useGlassesMic = true,
                    sendTranscript = false,
                    sendLc3Data = false,
                )
                Log.d(TAG, "setGlassesMicEnabled($enabled) dispatched to Mentra SDK")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to set glasses mic state ($enabled): ${e.message}", e)
                status = status.copy(isGlassesMicActive = false)
            }
        }
    }

    fun disconnectRing() {
        stopActiveScan()
        try {
            DeviceManager.getInstance().disconnectController()
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting ring: ${e.message}", e)
        }
        status = status.copy(
            isRingConnected = false,
            isRingReady = false,
            isSyncingRing = false,
            ringBattery = null,
            ringSignalDbm = null,
            scanStatusMessage = null,
        )
    }

    fun disconnectGlasses() {
        syncRingAfterGlasses = false
        syncFlowJob?.cancel()
        displayAutoHideJob?.cancel()
        displayAutoHideJob = null
        displayPreviewRestoreJob?.cancel()
        calibrationJob?.cancel()
        headTiltTracker.reset()
        lastHandledHeadUp = null
        stopActiveScan()
        stopMetricsPolling()
        pendingDisplayText = null
        pendingHudLayout = null
        lastPushedText = null
        ringLinkJob?.cancel()
        ringLinkJob = null

        try {
            mentraSdk.disconnect()
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting: ${e.message}", e)
        }

        RingBiometricsMonitor.updateRingConnection(isConnected = false, hasDirectBleGatt = false)

        status = status.copy(
            glassesConnectionState = GlassesConnectionState.DISCONNECTED,
            isLeftGlassesConnected = false,
            isRightGlassesConnected = false,
            isGlassesReady = false,
            isDisplayAwake = false,
            isImuStreaming = false,
            currentTiltDegrees = null,
            calibrationStep = CalibrationStep.IDLE,
            isCaseConnected = false,
            isRingConnected = false,
            isRingReady = false,
            isSyncingGlasses = false,
            isSyncingRing = false,
            isWorn = false,
            isHeadUp = false,
            glassesBattery = null,
            isGlassesCharging = false,
            ringBattery = null,
            caseBattery = null,
            isCaseCharging = false,
            glassesSignalDbm = null,
            ringSignalDbm = null,
            scanStatusMessage = null,
        )
    }

    fun forgetSavedDevices() {
        syncRingAfterGlasses = false
        syncFlowJob?.cancel()
        calibrationJob?.cancel()
        ringLinkJob?.cancel()
        headTiltTracker.reset()
        stopActiveScan()
        stopMetricsPolling()
        runCatching { mentraSdk.forget() }
        runCatching { DeviceManager.getInstance().forgetController() }
        RingBiometricsMonitor.updateRingConnection(isConnected = false, hasDirectBleGatt = false)
        prefs.edit {
            remove("glasses_device_name")
            remove("ring_device_name")
            remove("case_device_name")
            remove("last_connected_device")
            remove("last_connected_model")
            remove("last_connected_ring")
            remove("glasses_battery")
        }
        status = GlassesStatus(
            selectedModelPreference = status.selectedModelPreference,
            displayComfort = status.displayComfort,
            headTiltCalibration = status.headTiltCalibration,
        )
    }

    /**
     * Links the Even R1 ring to Even G2 glasses (`RING_CONNECT_INFO`) whenever both are ready so
     * ring swipes and taps are forwarded cleanly through the active EvenHub session.
     */
    fun relinkRingToGlasses() {
        ensureRingLinkedToGlasses(force = true)
    }

    private fun ensureRingLinkedToGlasses(force: Boolean = false) {
        if (!status.isGlassesReady) return
        val mac = (DeviceStore.get("glasses", "controllerMacAddress") as? String)
            ?.takeIf { it.isNotBlank() }
            ?: status.ringMacAddress
        if (mac.isNullOrBlank()) return
        if (!force && status.isRingReady) return

        ringLinkJob?.cancel()
        ringLinkJob = scope.launch {
            runCatching {
                DeviceManager.getInstance().sgc?.connectController()
                Log.d(TAG, "Sent RING_CONNECT_INFO to link Even R1 ($mac) with glasses")
            }.onFailure {
                Log.w(TAG, "Failed linking R1 ring to glasses: ${it.message}")
            }
            delay(1_800L)
            if (status.isGlassesReady && !status.isRingReady) {
                runCatching {
                    DeviceManager.getInstance().sgc?.connectController()
                    Log.d(TAG, "Retried RING_CONNECT_INFO for Even R1 ($mac)")
                }
            }
        }
    }

    private fun ensureBleReady(): Boolean {
        if (!hasBlePermissions()) {
            status = status.copy(
                lastErrorMessage = "Bluetooth permissions are required. Grant Bluetooth permission in Settings > Permissions.",
            )
            return false
        }
        if (!isBluetoothEnabled()) {
            status = status.copy(
                lastErrorMessage = "Bluetooth is turned off. Turn on Bluetooth and try again.",
            )
            return false
        }
        return true
    }

    fun setInvertRingSwipe(invert: Boolean) {
        prefs.edit { putBoolean("invert_ring_swipe", invert) }
        status = status.copy(invertRingSwipe = invert)
    }

    fun clearGestureHistory() {
        ringGestureRecognizer.reset()
        status = status.copy(
            lastRingGesture = null,
            recentGestures = emptyList(),
            ringGestureCount = 0,
        )
    }

    fun simulateGesture(type: RingGestureType, fromRing: Boolean = true) {
        handleIncomingHardwareGesture(
            deviceModel = if (fromRing) "Even Realities R1" else status.displayModelLabel,
            rawGestureName = type.name.lowercase(),
            eventSource = null,
            isSwipe = type.isSwipe,
            timestampMs = System.currentTimeMillis(),
            explicitSource = if (fromRing) GestureSource.R1_RING_DIRECT else GestureSource.SIMULATOR,
        )
    }

    private fun handleIncomingHardwareGesture(
        deviceModel: String?,
        rawGestureName: String?,
        eventSource: Int?,
        isSwipe: Boolean,
        timestampMs: Long,
        explicitSource: GestureSource? = null,
    ) {
        val recognized = ringGestureRecognizer.process(
            deviceModel = deviceModel,
            rawGestureName = rawGestureName,
            eventSource = eventSource,
            isSwipe = isSwipe,
            timestampMs = timestampMs,
            invertSwipe = status.invertRingSwipe,
            explicitSource = explicitSource,
        ) ?: return

        if (recognized.type == RingGestureType.DOUBLE_TAP) {
            lastDoubleTapAtMs = timestampMs
        }

        val actionSummary = miniAppEngine.handleHardwareGesture(
            gesture = recognized.type.engineAction,
            source = recognized.source,
        )
        val recorded = recognized.copy(actionDescription = actionSummary)
        val updatedHistory = (listOf(recorded) + status.recentGestures).take(10)
        val hardwareRingActive = recognized.source.isFromRing && explicitSource == null

        status = status.copy(
            isRingConnected = status.isRingConnected || hardwareRingActive,
            isRingReady = status.isRingReady || (recognized.source == GestureSource.R1_RING_VIA_GLASSES && explicitSource == null),
            lastRingGesture = if (recognized.source.isFromRing) recorded else status.lastRingGesture,
            recentGestures = updatedHistory,
            ringGestureCount = if (recognized.source.isFromRing) {
                status.ringGestureCount + 1
            } else {
                status.ringGestureCount
            },
        )
        if (hardwareRingActive) {
            RingBiometricsMonitor.updateRingConnection(
                isConnected = true,
                hasDirectBleGatt = RingBiometricsMonitor.hasActiveDirectBleGatt(),
            )
        }
        Log.d(
            TAG,
            "Gesture recognized: ${recorded.type.label} from ${recorded.source.label} -> $actionSummary",
        )
    }

    private fun sanitizeDisplayText(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trimEnd()
            .ifBlank { " " }
    }

    private fun modelDisplayName(model: DeviceModel): String = when (model) {
        DeviceModel.G1 -> "Even Realities G1"
        DeviceModel.G2 -> "Even Realities G2"
        DeviceModel.R1 -> "Even R1 Ring"
        else -> model.deviceType
    }
}
