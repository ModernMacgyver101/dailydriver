package com.hardlinecoding.dailydriver.ui.screens

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hardlinecoding.dailydriver.data.ActiveNotification
import com.hardlinecoding.dailydriver.data.CalendarEventItem
import com.hardlinecoding.dailydriver.data.CalendarRepository
import com.hardlinecoding.dailydriver.data.DashboardConfig
import com.hardlinecoding.dailydriver.data.DashboardConfigRepository
import com.hardlinecoding.dailydriver.data.DashboardWidget
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.GlassesStatus
import com.hardlinecoding.dailydriver.data.NoteItem
import com.hardlinecoding.dailydriver.data.NotesRepository
import com.hardlinecoding.dailydriver.data.NotificationRepository
import com.hardlinecoding.dailydriver.data.WeatherInfo
import com.hardlinecoding.dailydriver.data.WeatherRepository
import com.hardlinecoding.dailydriver.engine.apps.DashboardApp
import com.hardlinecoding.dailydriver.engine.apps.DashboardPayloadBuilder
import com.hardlinecoding.dailydriver.engine.apps.MainHudLayout
import com.hardlinecoding.dailydriver.ui.theme.DailydriverTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val HudBackground = Color(0xFF0A140D)
private val HudBorder = Color(0xFF1F4A2C)
private val HudGreen = Color(0xFF5CF28E)
private val HudGreenMuted = Color(0xFF39A35D)
private val ConnectedGreen = Color(0xFF2E7D32)
private val PendingAmber = Color(0xFFF57C00)
private val DisconnectedRed = Color(0xFFC62828)
private val MessageAccent = Color(0xFF1565C0)
private val CalendarAccent = Color(0xFF00796B)
private val WeatherAccent = Color(0xFFE65100)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    glassesManager: GlassesManager? = null,
    onOpenSettings: () -> Unit = {},
    onOpenAllNotes: () -> Unit = {},
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    if (!isPreview) {
        LaunchedEffect(context) {
            NotesRepository.init(context)
            DashboardConfigRepository.init(context)
            CalendarRepository.refresh(context)
        }
    }

    val status = glassesManager?.status ?: GlassesStatus()
    val notifications by NotificationRepository.notifications.collectAsState()
    val weatherInfo by WeatherRepository.weatherInfoFlow.collectAsState()
    val calendarEvents by CalendarRepository.events.collectAsState()
    val hasCalendarPermission by CalendarRepository.hasPermission.collectAsState()
    val allNotes by NotesRepository.notes.collectAsState()
    val dashboardConfig by DashboardConfigRepository.config.collectAsState()
    val displayRevision = glassesManager?.miniAppEngine?.displayRevision ?: 0
    val hudCardIndex = glassesManager?.miniAppEngine?.dashboardCardIndex ?: DashboardApp.CARD_MAIN
    val hudCardTitle = glassesManager?.miniAppEngine?.dashboardCardTitle ?: "Main"
    val hudCardCount = glassesManager?.miniAppEngine?.dashboardCardCount ?: DashboardApp.TOTAL_CARDS

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var isAddingNote by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteItem?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var hasNotificationAccess by remember {
        mutableStateOf(
            isPreview || NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
        )
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            CalendarRepository.refresh(context, force = true) {
                glassesManager?.notifyDashboardDataChanged()
            }
        }
    }

    // Live clock ticker for Time & Date widgets
    if (!isPreview) {
        LaunchedEffect(Unit) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    hasNotificationAccess =
                        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
                    CalendarRepository.refresh(context)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    val recentFiveNotes = remember(allNotes) { allNotes.take(5) }
    val messageCount = remember(notifications) { notifications.count { it.isMessage } }

    val liveHudLayout = remember(
        status.lastHudLayout,
        status.lastDisplayedText,
        notifications,
        weatherInfo,
        calendarEvents,
        hasCalendarPermission,
        allNotes,
        dashboardConfig,
        hudCardIndex,
        nowMs / 30_000L,
        displayRevision,
    ) {
        when {
            status.lastHudLayout != null -> status.lastHudLayout
            status.lastDisplayedText.isBlank() && hudCardIndex == DashboardApp.CARD_MAIN -> {
                DashboardPayloadBuilder.buildMainHudLayout(
                    config = dashboardConfig,
                    nowMs = nowMs,
                    weatherInfo = weatherInfo,
                    calendarEvents = calendarEvents,
                    hasCalendarPermission = hasCalendarPermission,
                    recentNotes = recentFiveNotes,
                    notifications = notifications,
                )
            }
            else -> null
        }
    }

    val liveHudPreview = remember(
        status.lastDisplayedText,
        liveHudLayout,
        notifications,
        weatherInfo,
        calendarEvents,
        allNotes,
        dashboardConfig,
        hudCardIndex,
        displayRevision,
    ) {
        status.lastDisplayedText.ifBlank {
            liveHudLayout?.toMonospaceText()
                ?: glassesManager?.miniAppEngine?.currentDisplayPayload()
                ?: "Daily Driver Dashboard\nConnect G1 or G2 glasses to begin"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Dashboard Page Selector (Page 0: Customizable Main Dashboard | Page 1: Notes Recent 5)
        DashboardPageSwitcher(
            selectedPage = pagerState.currentPage,
            recentNotesCount = recentFiveNotes.size,
            onSelectPage = { target ->
                scope.launch { pagerState.animateScrollToPage(target) }
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            when (page) {
                0 -> MainDashboardPage(
                    status = status,
                    hudLayout = liveHudLayout,
                    hudText = liveHudPreview,
                    hudCardIndex = hudCardIndex,
                    hudCardTitle = hudCardTitle,
                    hudCardCount = hudCardCount,
                    dashboardConfig = dashboardConfig,
                    nowMs = nowMs,
                    weatherInfo = weatherInfo,
                    calendarEvents = calendarEvents,
                    hasCalendarPermission = hasCalendarPermission,
                    recentNotes = recentFiveNotes,
                    totalNotesCount = allNotes.size,
                    notifications = notifications,
                    messageCount = messageCount,
                    hasNotificationAccess = hasNotificationAccess,
                    onPrevHudCard = {
                        glassesManager?.miniAppEngine?.selectDashboardCard(hudCardIndex - 1)
                    },
                    onNextHudCard = {
                        glassesManager?.miniAppEngine?.selectDashboardCard(hudCardIndex + 1)
                    },
                    onSyncAll = { glassesManager?.syncAll() },
                    onPushDashboard = { glassesManager?.miniAppEngine?.refreshDisplay() },
                    onClearHud = { glassesManager?.clearDisplay() },
                    onOpenSettings = onOpenSettings,
                    onOpenCustomize = { showCustomizeSheet = true },
                    onRefreshWeather = {
                        WeatherRepository.updateWeather(context, force = true) {
                            glassesManager?.notifyDashboardDataChanged()
                        }
                    },
                    onRefreshCalendar = {
                        CalendarRepository.refresh(context, force = true) {
                            glassesManager?.notifyDashboardDataChanged()
                        }
                    },
                    onGrantCalendarPermission = {
                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                    },
                    onPushTextToGlasses = { text ->
                        glassesManager?.pushToDisplay(text, force = true)
                    },
                    onAddNote = { isAddingNote = true },
                    onEditNote = { editingNote = it },
                    onOpenNotesDashboardPage = {
                        scope.launch { pagerState.animateScrollToPage(1) }
                    },
                    onOpenAllNotes = onOpenAllNotes,
                    onGrantNotificationAccess = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    },
                    onClearAllNotifications = {
                        NotificationRepository.clearAll()
                        glassesManager?.miniAppEngine?.refreshDisplay()
                    },
                )

                else -> DashboardNotesPage(
                    recentNotes = recentFiveNotes,
                    totalNotesCount = allNotes.size,
                    isGlassesConnected = status.isGlassesConnected,
                    onAddNote = { isAddingNote = true },
                    onEditNote = { editingNote = it },
                    onPushNoteToGlasses = { note ->
                        val payload = buildString {
                            append(note.displayTitle)
                            if (note.body.isNotBlank() && note.body.trim() != note.displayTitle) {
                                append("\n")
                                append(note.body.trim())
                            }
                        }
                        glassesManager?.pushToDisplay(payload, force = true)
                    },
                    onShowNotesPageOnGlasses = {
                        glassesManager?.miniAppEngine?.selectDashboardCard(
                            DashboardApp.CARD_NOTES,
                            pushToGlasses = true,
                        )
                    },
                    onOpenAllNotes = onOpenAllNotes,
                )
            }
        }
    }

    if (showCustomizeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCustomizeSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            CustomizeDashboardSheetContent(
                config = dashboardConfig,
                onToggleWidget = { widget, enabled ->
                    DashboardConfigRepository.update { it.setWidgetEnabled(widget, enabled) }
                    glassesManager?.notifyDashboardDataChanged()
                },
                onMoveWidget = { widget, delta ->
                    DashboardConfigRepository.update { it.moveWidget(widget, delta) }
                    glassesManager?.notifyDashboardDataChanged()
                },
                onResetDefault = {
                    DashboardConfigRepository.resetToDefault()
                    glassesManager?.notifyDashboardDataChanged()
                },
                onDone = { showCustomizeSheet = false },
            )
        }
    }

    if (isAddingNote) {
        NoteEditorDialog(
            initialNote = null,
            glassesManager = glassesManager,
            onDismiss = { isAddingNote = false },
            onSave = { title, body ->
                NotesRepository.addNote(title, body)
                glassesManager?.notifyDashboardDataChanged()
                isAddingNote = false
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
private fun DashboardPageSwitcher(
    selectedPage: Int,
    recentNotesCount: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            DashboardPageTab(
                label = "Main Dashboard",
                selected = selectedPage == 0,
                onClick = { onSelectPage(0) },
                modifier = Modifier.weight(1f),
            )
            DashboardPageTab(
                label = if (recentNotesCount > 0) "Notes ($recentNotesCount)" else "Notes",
                selected = selectedPage == 1,
                onClick = { onSelectPage(1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DashboardPageTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MainDashboardPage(
    status: GlassesStatus,
    hudLayout: MainHudLayout?,
    hudText: String,
    hudCardIndex: Int,
    hudCardTitle: String,
    hudCardCount: Int,
    dashboardConfig: DashboardConfig,
    nowMs: Long,
    weatherInfo: WeatherInfo,
    calendarEvents: List<CalendarEventItem>,
    hasCalendarPermission: Boolean,
    recentNotes: List<NoteItem>,
    totalNotesCount: Int,
    notifications: List<ActiveNotification>,
    messageCount: Int,
    hasNotificationAccess: Boolean,
    onPrevHudCard: () -> Unit,
    onNextHudCard: () -> Unit,
    onSyncAll: () -> Unit,
    onPushDashboard: () -> Unit,
    onClearHud: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCustomize: () -> Unit,
    onRefreshWeather: () -> Unit,
    onRefreshCalendar: () -> Unit,
    onGrantCalendarPermission: () -> Unit,
    onPushTextToGlasses: (String) -> Unit,
    onAddNote: () -> Unit,
    onEditNote: (NoteItem) -> Unit,
    onOpenNotesDashboardPage: () -> Unit,
    onOpenAllNotes: () -> Unit,
    onGrantNotificationAccess: () -> Unit,
    onClearAllNotifications: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val activeWidgets = dashboardConfig.activeWidgets

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Live HUD Projection Card with HUD Page Selector
        HudPreviewCard(
            status = status,
            hudLayout = hudLayout,
            hudText = hudText,
            hudCardIndex = hudCardIndex,
            hudCardTitle = hudCardTitle,
            hudCardCount = hudCardCount,
            onPrevHudCard = onPrevHudCard,
            onNextHudCard = onNextHudCard,
            onSyncAll = onSyncAll,
            onPushDashboard = onPushDashboard,
            onClearHud = onClearHud,
            onOpenSettings = onOpenSettings,
        )

        // 2. Customizable Widgets Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Dashboard Widgets",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${activeWidgets.size} of ${DashboardWidget.entries.size} enabled · Synced with HUD",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = onOpenCustomize,
                shape = RoundedCornerShape(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Customize")
            }
        }

        // 3. Enabled Customizable Widgets (in user's exact configured order)
        if (activeWidgets.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "No dashboard widgets enabled",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Tap Customize to add Time, Date, Weather, Calendar Updates, Notes, or Notifications.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onOpenCustomize) {
                        Text("Customize Dashboard")
                    }
                }
            }
        } else {
            activeWidgets.forEach { widget ->
                when (widget) {
                    DashboardWidget.TIME -> TimeWidgetCard(
                        nowMs = nowMs,
                        onPushToGlasses = {
                            val formatted = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(nowMs))
                            onPushTextToGlasses(formatted)
                        },
                    )

                    DashboardWidget.DATE -> DateWidgetCard(
                        nowMs = nowMs,
                        onPushToGlasses = {
                            val formatted = SimpleDateFormat("EEEE, MMM d, yyyy", Locale.getDefault()).format(Date(nowMs))
                            onPushTextToGlasses(formatted)
                        },
                    )

                    DashboardWidget.WEATHER -> WeatherWidgetCard(
                        weatherInfo = weatherInfo,
                        onRefresh = onRefreshWeather,
                        onPushToGlasses = { onPushTextToGlasses(weatherInfo.hudText) },
                    )

                    DashboardWidget.CALENDAR -> CalendarWidgetCard(
                        events = calendarEvents,
                        hasPermission = hasCalendarPermission,
                        nowMs = nowMs,
                        onGrantPermission = onGrantCalendarPermission,
                        onRefresh = onRefreshCalendar,
                        onPushEvent = { event ->
                            val loc = event.location?.let { "\n$it" } ?: ""
                            onPushTextToGlasses("${event.formatCompactPrefix(nowMs)}\n${event.title}$loc")
                        },
                    )

                    DashboardWidget.NOTES -> NotesWidgetCard(
                        recentNotes = recentNotes,
                        totalCount = totalNotesCount,
                        onAddNote = onAddNote,
                        onEditNote = onEditNote,
                        onPushNote = { note ->
                            val payload = buildString {
                                append(note.displayTitle)
                                if (note.body.isNotBlank() && note.body.trim() != note.displayTitle) {
                                    append("\n")
                                    append(note.body.trim())
                                }
                            }
                            onPushTextToGlasses(payload)
                        },
                        onViewRecentFive = onOpenNotesDashboardPage,
                        onViewAllNotes = onOpenAllNotes,
                    )

                    DashboardWidget.NOTIFICATIONS -> NotificationsDashboardSection(
                        notifications = notifications,
                        messageCount = messageCount,
                        hasNotificationAccess = hasNotificationAccess,
                        onGrantNotificationAccess = onGrantNotificationAccess,
                        onPushNotification = { notif ->
                            val prefix = if (notif.isMessage) "[MSG] ${notif.displayTitle}" else "[${notif.appName}] ${notif.displayTitle}"
                            onPushTextToGlasses("$prefix\n${notif.shortPreview(90)}")
                        },
                        onClearAll = onClearAllNotifications,
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardNotesPage(
    recentNotes: List<NoteItem>,
    totalNotesCount: Int,
    isGlassesConnected: Boolean,
    onAddNote: () -> Unit,
    onEditNote: (NoteItem) -> Unit,
    onPushNoteToGlasses: (NoteItem) -> Unit,
    onShowNotesPageOnGlasses: () -> Unit,
    onOpenAllNotes: () -> Unit,
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header card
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Notes,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = "Recent Notes",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Last 5 recently added or modified",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "${recentNotes.size} / 5",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onAddNote,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Note")
                    }
                    OutlinedButton(
                        onClick = onShowNotesPageOnGlasses,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isGlassesConnected) "Show on HUD" else "Preview HUD")
                    }
                }
            }
        }

        if (recentNotes.isEmpty()) {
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
                        imageVector = Icons.AutoMirrored.Filled.Notes,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "No recent notes yet",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Add a note here or from Apps → Notes. Your 5 most recently added or edited notes automatically appear on this dashboard page and on your glasses.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            recentNotes.forEachIndexed { index, note ->
                val modifiedStr = remember(note.updatedAtMs) { formatNoteTimestamp(note.updatedAtMs) }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditNote(note) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = note.displayTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (note.body.isNotBlank()) {
                                Text(
                                    text = note.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "Updated $modifiedStr · Tap to edit",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        IconButton(
                            onClick = { onPushNoteToGlasses(note) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send note to glasses",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onOpenAllNotes,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (totalNotesCount > 0) "View All Notes ($totalNotesCount)" else "Open All Notes",
            )
        }
    }
}

@Composable
private fun TimeWidgetCard(
    nowMs: Long,
    onPushToGlasses: () -> Unit,
) {
    val timeText = remember(nowMs) { SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(nowMs)) }
    val amPm = remember(nowMs) { SimpleDateFormat("a", Locale.getDefault()).format(Date(nowMs)) }
    val secAnd24 = remember(nowMs) {
        val sec = SimpleDateFormat("ss", Locale.getDefault()).format(Date(nowMs))
        val h24 = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs))
        val tz = TimeZone.getDefault().getDisplayName(false, TimeZone.SHORT)
        ":$sec · $h24 $tz"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPushToGlasses),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Time",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "Time",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = secAnd24,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = amPm,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DateWidgetCard(
    nowMs: Long,
    onPushToGlasses: () -> Unit,
) {
    val dayOfWeek = remember(nowMs / 60_000L) {
        SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(nowMs))
    }
    val fullDate = remember(nowMs / 60_000L) {
        SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date(nowMs))
    }
    val weekOfYear = remember(nowMs / 60_000L) {
        SimpleDateFormat("'Week' w", Locale.getDefault()).format(Date(nowMs))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPushToGlasses),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = "Date",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = dayOfWeek,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = fullDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = weekOfYear,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun WeatherWidgetCard(
    weatherInfo: WeatherInfo,
    onRefresh: () -> Unit,
    onPushToGlasses: () -> Unit,
) {
    val icon = weatherIconForCondition(weatherInfo.displayCondition)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPushToGlasses),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    shape = CircleShape,
                    color = WeatherAccent.copy(alpha = 0.14f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = weatherInfo.displayCondition,
                            tint = WeatherAccent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "Weather",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = weatherInfo.displayCondition,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = weatherInfo.displayTemp,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh weather",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private fun weatherIconForCondition(condition: String): ImageVector = when {
    condition.contains("Thunderstorm", ignoreCase = true) -> Icons.Default.Thunderstorm
    condition.contains("Snow", ignoreCase = true) -> Icons.Default.AcUnit
    condition.contains("Rain", ignoreCase = true) ||
        condition.contains("Drizzle", ignoreCase = true) -> Icons.Default.WaterDrop
    condition.contains("Partly Cloudy", ignoreCase = true) -> Icons.Default.WbCloudy
    condition.contains("Cloud", ignoreCase = true) ||
        condition.contains("Fog", ignoreCase = true) -> Icons.Default.Cloud
    else -> Icons.Default.WbSunny
}

@Composable
private fun CalendarWidgetCard(
    events: List<CalendarEventItem>,
    hasPermission: Boolean,
    nowMs: Long,
    onGrantPermission: () -> Unit,
    onRefresh: () -> Unit,
    onPushEvent: (CalendarEventItem) -> Unit,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = CalendarAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Calendar Updates",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (hasPermission) {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh calendar",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (!hasPermission) {
                Surface(
                    color = PendingAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Grant Calendar access to show upcoming meetings and events on your dashboard and glasses.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onGrantPermission) {
                            Text("Allow")
                        }
                    }
                }
            } else if (events.isEmpty()) {
                Text(
                    text = "No upcoming calendar events in the next 7 days.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                events.take(4).forEachIndexed { index, event ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPushEvent(event) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = event.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = event.formatPhoneTimeRange(nowMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = CalendarAccent,
                            )
                            event.location?.let { loc ->
                                Text(
                                    text = loc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send event to glasses",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesWidgetCard(
    recentNotes: List<NoteItem>,
    totalCount: Int,
    onAddNote: () -> Unit,
    onEditNote: (NoteItem) -> Unit,
    onPushNote: (NoteItem) -> Unit,
    onViewRecentFive: () -> Unit,
    onViewAllNotes: () -> Unit,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Notes,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Notes",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onAddNote) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Add")
                    }
                    TextButton(onClick = onViewRecentFive) {
                        Text("Recent 5")
                    }
                }
            }

            if (recentNotes.isEmpty()) {
                Text(
                    text = "No notes yet. Add a quick note here or open Apps → Notes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                recentNotes.take(3).forEachIndexed { index, note ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEditNote(note) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = note.displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val preview = note.snippet(70)
                            if (preview.isNotEmpty() && !preview.equals(note.displayTitle, ignoreCase = true)) {
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onPushNote(note) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send note to glasses",
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                if (totalCount > 3) {
                    TextButton(
                        onClick = onViewAllNotes,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("Show all $totalCount notes")
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomizeDashboardSheetContent(
    config: DashboardConfig,
    onToggleWidget: (DashboardWidget, Boolean) -> Unit,
    onMoveWidget: (DashboardWidget, Int) -> Unit,
    onResetDefault: () -> Unit,
    onDone: () -> Unit,
) {
    val ordered = config.normalizedOrder

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Customize Dashboard",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Toggle and reorder widgets for both the phone and glasses HUD.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onDone) {
                Text("Done")
            }
        }

        HorizontalDivider()

        ordered.forEachIndexed { index, widget ->
            val enabled = config.isEnabled(widget)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.65f else 0.30f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = widgetIcon(widget),
                        contentDescription = null,
                        tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = widget.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = widget.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { onMoveWidget(widget, -1) },
                        enabled = index > 0,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = "Move ${widget.label} up",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(
                        onClick = { onMoveWidget(widget, +1) },
                        enabled = index < ordered.lastIndex,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = "Move ${widget.label} down",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { onToggleWidget(widget, it) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onResetDefault,
                enabled = !config.isDefault(),
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Reset Default")
            }
            Button(onClick = onDone) {
                Text("Apply")
            }
        }
    }
}

private fun widgetIcon(widget: DashboardWidget): ImageVector = when (widget) {
    DashboardWidget.TIME -> Icons.Default.Schedule
    DashboardWidget.DATE -> Icons.Default.DateRange
    DashboardWidget.WEATHER -> Icons.Default.WbCloudy
    DashboardWidget.NOTIFICATIONS -> Icons.Default.Notifications
    DashboardWidget.CALENDAR -> Icons.Default.CalendarMonth
    DashboardWidget.NOTES -> Icons.AutoMirrored.Filled.Notes
}

@Composable
private fun HudPreviewCard(
    status: GlassesStatus,
    hudLayout: MainHudLayout?,
    hudText: String,
    hudCardIndex: Int,
    hudCardTitle: String,
    hudCardCount: Int,
    onPrevHudCard: () -> Unit,
    onNextHudCard: () -> Unit,
    onSyncAll: () -> Unit,
    onPushDashboard: () -> Unit,
    onClearHud: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val (statusLabel, statusColor) = when {
        status.isGlassesReady -> "Live HUD Active (${status.displayModelLabel})" to ConnectedGreen
        status.isGlassesConnected -> "Connected · Initializing Display..." to PendingAmber
        status.isSyncing -> (status.scanStatusMessage ?: "Syncing devices...") to PendingAmber
        else -> "Glasses Disconnected" to DisconnectedRed
    }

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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (status.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = statusColor,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = onOpenSettings) {
                    Text("Devices")
                }
            }

            // Even Realities monochrome green waveguide HUD preview
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp),
                shape = RoundedCornerShape(10.dp),
                color = HudBackground,
                border = BorderStroke(1.dp, HudBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (hudLayout != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Two-corner HUD header: Time & Date (top-left), Temp & Weather (top-right)
                            if (hudLayout.topLeftLines.isNotEmpty() || hudLayout.topRightLines.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(horizontalAlignment = Alignment.Start) {
                                        hudLayout.topLeftLines.forEachIndexed { idx, line ->
                                            Text(
                                                text = line,
                                                color = HudGreen,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = if (idx == 0) 13.sp else 11.sp,
                                                fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                                lineHeight = 16.sp,
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        hudLayout.topRightLines.forEachIndexed { idx, line ->
                                            Text(
                                                text = line,
                                                color = HudGreen,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = if (idx == 0) 13.sp else 11.sp,
                                                fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                                lineHeight = 16.sp,
                                            )
                                        }
                                    }
                                }
                            }
                            if (hudLayout.bodyLines.isNotEmpty()) {
                                Text(
                                    text = hudLayout.bodyLines.joinToString("\n"),
                                    color = HudGreen,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = hudText,
                            color = HudGreen,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (status.isGlassesReady) "WAVEGUIDE HUD · LIVE" else "WAVEGUIDE HUD · PREVIEW",
                            color = HudGreenMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onPrevHudCard,
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous HUD page",
                                    tint = HudGreen,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = "${hudCardIndex + 1}/$hudCardCount $hudCardTitle",
                                color = HudGreen,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                            )
                            IconButton(
                                onClick = onNextHudCard,
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next HUD page",
                                    tint = HudGreen,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            status.lastErrorMessage?.let { errorMsg ->
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = DisconnectedRed,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!status.isGlassesConnected) {
                    Button(
                        onClick = onSyncAll,
                        enabled = !status.isSyncing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (status.isSyncing) "Syncing..." else "Sync Glasses & Ring")
                    }
                } else {
                    Button(
                        onClick = onPushDashboard,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Push Dashboard")
                    }
                    OutlinedButton(
                        onClick = onClearHud,
                    ) {
                        Text("Clear HUD")
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationsDashboardSection(
    notifications: List<ActiveNotification>,
    messageCount: Int,
    hasNotificationAccess: Boolean,
    onGrantNotificationAccess: () -> Unit,
    onPushNotification: (ActiveNotification) -> Unit,
    onClearAll: () -> Unit,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (messageCount > 0) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                        contentDescription = null,
                        tint = if (messageCount > 0) MessageAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "General Notifications",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (messageCount > 0) {
                        Surface(
                            color = MessageAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = "$messageCount MSG",
                                style = MaterialTheme.typography.labelSmall,
                                color = MessageAccent,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (notifications.isNotEmpty()) {
                    IconButton(onClick = onClearAll, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.ClearAll,
                            contentDescription = "Clear notifications",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (!hasNotificationAccess) {
                Surface(
                    color = PendingAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Enable Notification Access to display messages and alerts on your glasses.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onGrantNotificationAccess) {
                            Text("Enable")
                        }
                    }
                }
            }

            if (notifications.isEmpty()) {
                Text(
                    text = "No active notifications. Incoming messages will automatically appear at the top and project to your glasses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                notifications.take(8).forEachIndexed { index, notif ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    NotificationRow(
                        notification = notif,
                        onPushToGlasses = { onPushNotification(notif) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(
    notification: ActiveNotification,
    onPushToGlasses: () -> Unit,
) {
    val timeStr = remember(notification.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(notification.timestamp))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPushToGlasses)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = if (notification.isMessage) MessageAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
            modifier = Modifier.size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (notification.isMessage) Icons.AutoMirrored.Filled.Message else Icons.Default.Notifications,
                    contentDescription = null,
                    tint = if (notification.isMessage) MessageAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (notification.isMessage) {
                        Surface(
                            color = MessageAccent,
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "MSG",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = notification.displayTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (notification.isMessage) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = notification.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = "${notification.appName} · Tap to show on glasses",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreview() {
    DailydriverTheme {
        HomeScreen()
    }
}
