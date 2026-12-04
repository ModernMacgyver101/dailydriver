package com.hardlinecoding.dailydriver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Subject
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.ui.navigation.Screen
import com.hardlinecoding.dailydriver.ui.screens.AiHelperScreen
import com.hardlinecoding.dailydriver.ui.screens.AppsScreen
import com.hardlinecoding.dailydriver.ui.screens.HealthScreen
import com.hardlinecoding.dailydriver.ui.screens.HomeScreen
import com.hardlinecoding.dailydriver.ui.screens.MeetingsScreen
import com.hardlinecoding.dailydriver.ui.screens.NotesScreen
import com.hardlinecoding.dailydriver.ui.screens.NotificationSettingsScreen
import com.hardlinecoding.dailydriver.ui.screens.PermissionsScreen
import com.hardlinecoding.dailydriver.ui.screens.SettingsScreen
import com.hardlinecoding.dailydriver.ui.screens.TranslatorScreen
import com.hardlinecoding.dailydriver.ui.screens.TeleprompterScreen
import com.hardlinecoding.dailydriver.ui.theme.DailydriverTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DailydriverTheme {
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val glassesManager = remember(context) {
        if (!isPreview) GlassesManager.getInstance(context) else null
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var currentScreen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var notesReturnScreen by rememberSaveable { mutableStateOf(Screen.APPS) }
    val status = glassesManager?.status

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(280.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                drawerContentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    text = "Daily Driver",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = "Dashboard",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Dashboard",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.HOME,
                    onClick = {
                        currentScreen = Screen.HOME
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Health",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Health",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.HEALTH,
                    onClick = {
                        currentScreen = Screen.HEALTH
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Helper",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "AI Helper",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.AI_HELPER,
                    onClick = {
                        currentScreen = Screen.AI_HELPER
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
                
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = "Translator",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Translator",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.TRANSLATOR,
                    onClick = {
                        currentScreen = Screen.TRANSLATOR
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Subject,
                            contentDescription = "Teleprompter",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Teleprompter",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.TELEPROMPTER,
                    onClick = {
                        currentScreen = Screen.TELEPROMPTER
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Groups,
                            contentDescription = "Meetings",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Meetings",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.MEETINGS,
                    onClick = {
                        currentScreen = Screen.MEETINGS
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Apps,
                            contentDescription = "Apps",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Apps",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.APPS || currentScreen == Screen.NOTES,
                    onClick = {
                        currentScreen = Screen.APPS
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )

                NavigationDrawerItem(
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    label = {
                        Text(
                            text = "Settings",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    selected = currentScreen == Screen.SETTINGS ||
                        currentScreen == Screen.NOTIFICATIONS ||
                        currentScreen == Screen.PERMISSIONS,
                    onClick = {
                        currentScreen = Screen.SETTINGS
                        scope.launch { drawerState.close() }
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = currentScreen.title,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    navigationIcon = {
                        when (currentScreen) {
                            Screen.PERMISSIONS, Screen.NOTIFICATIONS -> {
                                IconButton(onClick = { currentScreen = Screen.SETTINGS }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }

                            Screen.NOTES -> {
                                IconButton(onClick = { currentScreen = notesReturnScreen }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }

                            else -> {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(
                                        imageVector = Icons.Default.Menu,
                                        contentDescription = "Open menu",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (status != null) {
                            Surface(
                                onClick = { currentScreen = Screen.SETTINGS },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.padding(end = 12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    status.isGlassesReady -> Color(0xFF2E7D32)
                                                    status.isGlassesConnected || status.isSyncing -> Color(0xFFF57C00)
                                                    else -> Color(0xFFC62828)
                                                },
                                            ),
                                    )
                                    val glassesTag = status.glassesBattery?.let { "G $it%" }
                                        ?: if (status.isGlassesConnected) "G On" else "G Off"
                                    val ringTag = status.ringBattery?.let { "R $it%" }
                                        ?: if (status.isRingConnected) "R On" else "R Off"
                                    Text(
                                        text = "$glassesTag · $ringTag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { innerPadding ->
            when (currentScreen) {
                Screen.HOME -> HomeScreen(
                    glassesManager = glassesManager,
                    onOpenSettings = { currentScreen = Screen.SETTINGS },
                    onOpenAllNotes = {
                        notesReturnScreen = Screen.HOME
                        currentScreen = Screen.NOTES
                    },
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.HEALTH -> HealthScreen(
                    glassesManager = glassesManager,
                    onOpenSettings = { currentScreen = Screen.SETTINGS },
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.AI_HELPER -> AiHelperScreen(
                    glassesManager = glassesManager,
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.TRANSLATOR -> TranslatorScreen(
                    glassesManager = glassesManager,
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.TELEPROMPTER -> TeleprompterScreen(
                    glassesManager = glassesManager,
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.MEETINGS -> MeetingsScreen(
                    glassesManager = glassesManager,
                    onOpenAiProviders = { currentScreen = Screen.AI_HELPER },
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.APPS -> AppsScreen(
                    glassesManager = glassesManager,
                    onOpenNotes = {
                        notesReturnScreen = Screen.APPS
                        currentScreen = Screen.NOTES
                    },
                    onOpenMeetings = { currentScreen = Screen.MEETINGS },
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.NOTES -> NotesScreen(
                    glassesManager = glassesManager,
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.SETTINGS -> SettingsScreen(
                    glassesManager = glassesManager,
                    onNavigateToNotifications = { currentScreen = Screen.NOTIFICATIONS },
                    onNavigateToPermissions = { currentScreen = Screen.PERMISSIONS },
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.NOTIFICATIONS -> NotificationSettingsScreen(
                    glassesManager = glassesManager,
                    modifier = Modifier.padding(innerPadding),
                )

                Screen.PERMISSIONS -> PermissionsScreen(
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    DailydriverTheme {
        MainScreen()
    }
}
