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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.hardlinecoding.dailydriver.data.AiChatMessage
import com.hardlinecoding.dailydriver.data.AiConversation
import com.hardlinecoding.dailydriver.data.AiHelperConfig
import com.hardlinecoding.dailydriver.data.AiHelperRepository
import com.hardlinecoding.dailydriver.data.AiMessageRole
import com.hardlinecoding.dailydriver.data.AiProvider
import com.hardlinecoding.dailydriver.data.AiSessionPhase
import com.hardlinecoding.dailydriver.data.AiSessionState
import com.hardlinecoding.dailydriver.data.GlassesManager
import com.hardlinecoding.dailydriver.data.GlassesStatus
import com.hardlinecoding.dailydriver.data.OllamaClient
import com.hardlinecoding.dailydriver.data.OllamaConfig
import com.hardlinecoding.dailydriver.data.OllamaKeepAliveOption
import com.hardlinecoding.dailydriver.ui.theme.DailydriverTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AiReadyGreen = Color(0xFF2E7D32)
private val AiListeningAmber = Color(0xFFE65100)
private val AiErrorRed = Color(0xFFC62828)

@Composable
fun AiHelperScreen(
    modifier: Modifier = Modifier,
    glassesManager: GlassesManager? = null,
    previewConfig: AiHelperConfig? = null,
    previewConversations: List<AiConversation>? = null,
    previewSession: AiSessionState? = null,
    initialTab: Int = 0,
) {
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current

    if (!isPreview) {
        LaunchedEffect(context) {
            AiHelperRepository.init(context)
        }
    }

    val repoConfig by AiHelperRepository.config.collectAsState()
    val repoConversations by AiHelperRepository.conversations.collectAsState()
    val repoActiveConvId by AiHelperRepository.activeConversationId.collectAsState()
    val controller = glassesManager?.aiHelperController
    val liveSessionState = controller?.session?.collectAsState()

    val config = previewConfig ?: repoConfig
    val conversations = previewConversations ?: repoConversations
    val activeConversationId = if (previewConversations != null) {
        previewConversations.firstOrNull()?.id
    } else {
        repoActiveConvId
    }
    val activeConversation = conversations.firstOrNull { it.id == activeConversationId }
        ?: conversations.firstOrNull()
    val session = previewSession ?: liveSessionState?.value ?: AiSessionState()
    val glassesStatus = glassesManager?.status ?: GlassesStatus()

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var draftPrompt by rememberSaveable { mutableStateOf("") }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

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
        if (granted) {
            controller?.refreshWakeWordListener()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        // 1. Top Tab Switcher (Chat | History | Providers)
        AiHelperTabSwitcher(
            selectedTab = selectedTab,
            conversationCount = conversations.size,
            onSelectTab = { selectedTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )

        // 2. Compact Status Bar (Active LLM + Glasses Mic + Wake Word readiness)
        AiStatusStrip(
            config = config,
            session = session,
            glassesStatus = glassesStatus,
            onOpenProviders = { selectedTab = 2 },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        if (!hasMicPermission) {
            Spacer(modifier = Modifier.height(8.dp))
            MicPermissionBanner(
                onGrantPermission = {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 3. Active Tab Content
        when (selectedTab) {
            0 -> AiChatTab(
                config = config,
                conversation = activeConversation,
                session = session,
                isGlassesReady = glassesStatus.isGlassesReady,
                draftPrompt = draftPrompt,
                onDraftPromptChange = { draftPrompt = it },
                onSendPrompt = { text ->
                    controller?.sendTextPrompt(text, source = "Phone", pushToGlasses = true)
                    draftPrompt = ""
                },
                onStartVoice = {
                    if (!hasMicPermission) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        controller?.startVoicePrompt(preferGlassesMic = true, forceNewConversation = false)
                    }
                },
                onStopVoiceAndSend = { controller?.stopVoiceAndSend() },
                onCancelSession = { controller?.cancelSession(restoreDashboard = true) },
                onDismissHud = { controller?.dismissHudResponse(restoreDashboard = true) },
                onNewConversation = { AiHelperRepository.createConversation() },
                onOpenHistory = { selectedTab = 1 },
                onOpenProviders = { selectedTab = 2 },
                onPushReplyToGlasses = { msg ->
                    controller?.pushReplyToGlasses(msg.content, activeConversation?.modelName.orEmpty())
                },
                modifier = Modifier.weight(1f),
            )

            1 -> AiHistoryTab(
                conversations = conversations,
                activeConversationId = activeConversation?.id,
                onSelectConversation = { id ->
                    AiHelperRepository.selectConversation(id)
                    selectedTab = 0
                },
                onNewConversation = {
                    AiHelperRepository.createConversation()
                    selectedTab = 0
                },
                onDeleteConversation = { id -> AiHelperRepository.deleteConversation(id) },
                onRequestClearAll = { showClearHistoryDialog = true },
                modifier = Modifier.weight(1f),
            )

            else -> AiProvidersTab(
                config = config,
                session = session,
                hasMicPermission = hasMicPermission,
                onRequestMicPermission = {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onSelectProvider = { provider -> AiHelperRepository.selectProvider(provider) },
                onUpdateOllama = { transform -> AiHelperRepository.updateOllamaConfig(transform) },
                onTestOllama = { host, port -> controller?.testOllamaConnection(host, port) },
                onWarmUpOllama = { controller?.warmUpOllamaModelNow() },
                onUpdatePlaceholder = { transform -> AiHelperRepository.updateConfig(transform) },
                onOpenChat = { selectedTab = 0 },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear All Conversations?") },
            text = {
                Text("This permanently deletes all ${conversations.size} saved AI Helper conversations from this device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AiHelperRepository.clearAllConversations()
                        showClearHistoryDialog = false
                    },
                ) {
                    Text("Clear All", color = AiErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun AiHelperTabSwitcher(
    selectedTab: Int,
    conversationCount: Int,
    onSelectTab: (Int) -> Unit,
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
            AiTabChip(
                label = "Chat",
                icon = Icons.AutoMirrored.Filled.Chat,
                selected = selectedTab == 0,
                onClick = { onSelectTab(0) },
                modifier = Modifier.weight(1f),
            )
            AiTabChip(
                label = if (conversationCount > 0) "History ($conversationCount)" else "History",
                icon = Icons.Default.History,
                selected = selectedTab == 1,
                onClick = { onSelectTab(1) },
                modifier = Modifier.weight(1f),
            )
            AiTabChip(
                label = "Providers",
                icon = Icons.Default.Tune,
                selected = selectedTab == 2,
                onClick = { onSelectTab(2) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AiTabChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AiStatusStrip(
    config: AiHelperConfig,
    session: AiSessionState,
    glassesStatus: GlassesStatus,
    onOpenProviders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val providerReady = config.selectedProvider == AiProvider.OLLAMA && config.ollama.isConfigured
    val subtitleText = when {
        session.isWakeWordListening ->
            "Wake word \"${config.ollama.effectiveWakeWord}\" active · or triple-tap"
        config.selectedProvider == AiProvider.OLLAMA && config.ollama.keepAliveEnabled && session.keepAliveSucceeded == true ->
            "Model warm (${config.ollama.keepAliveOption.label}) · Triple-tap glasses/ring"
        glassesStatus.isGlassesReady ->
            "Triple-tap glasses or ring to open AI Helper HUD & talk"
        else ->
            "Glasses offline · Phone mic & AI Helper HUD preview active"
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenProviders),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (providerReady) AiReadyGreen else AiListeningAmber),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = config.activeProviderSummary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (glassesStatus.isGlassesReady) {
                    AiReadyGreen.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = if (glassesStatus.isGlassesReady) AiReadyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (glassesStatus.isGlassesReady) "Glasses" else "Phone",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (glassesStatus.isGlassesReady) AiReadyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MicPermissionBanner(
    onGrantPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = AiListeningAmber.copy(alpha = 0.12f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MicOff,
                    contentDescription = null,
                    tint = AiListeningAmber,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Microphone permission is required for voice-to-LLM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            TextButton(onClick = onGrantPermission) {
                Text("Grant")
            }
        }
    }
}

@Composable
private fun AiChatTab(
    config: AiHelperConfig,
    conversation: AiConversation?,
    session: AiSessionState,
    isGlassesReady: Boolean,
    draftPrompt: String,
    onDraftPromptChange: (String) -> Unit,
    onSendPrompt: (String) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoiceAndSend: () -> Unit,
    onCancelSession: () -> Unit,
    onDismissHud: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenProviders: () -> Unit,
    onPushReplyToGlasses: (AiChatMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val messages = conversation?.messages.orEmpty()
    val listState = rememberLazyListState()
    val providerReady = config.selectedProvider == AiProvider.OLLAMA && config.ollama.isConfigured

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Conversation Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation?.title ?: "New Conversation",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (messages.isEmpty()) {
                        "Ask by triple-tapping glasses/ring or typing below"
                    } else {
                        "${messages.size} ${if (messages.size == 1) "message" else "messages"}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onOpenHistory) {
                    Text("History")
                }
                FilledTonalButton(
                    onClick = onNewConversation,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        // Active Voice / Thinking / Glasses Display Status Card
        if (session.phase != AiSessionPhase.IDLE) {
            AiLiveSessionBanner(
                session = session,
                onStopVoiceAndSend = onStopVoiceAndSend,
                onCancel = onCancelSession,
                onDismissHud = onDismissHud,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        // Messages List or Empty State
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                AiEmptyChatCard(
                    config = config,
                    providerReady = providerReady,
                    isGlassesReady = isGlassesReady,
                    onStartVoice = onStartVoice,
                    onOpenProviders = onOpenProviders,
                    onSelectQuickPrompt = { prompt ->
                        if (providerReady) {
                            onSendPrompt(prompt)
                        } else {
                            onDraftPromptChange(prompt)
                            onOpenProviders()
                        }
                    },
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        onPushToGlasses = if (msg.role == AiMessageRole.ASSISTANT && !msg.isError && msg.content.isNotBlank()) {
                            { onPushReplyToGlasses(msg) }
                        } else {
                            null
                        },
                    )
                }
            }
        }

        // Bottom Composer
        HorizontalDivider()
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val isListening = session.phase == AiSessionPhase.LISTENING
                FilledIconButton(
                    onClick = {
                        if (isListening) onStopVoiceAndSend() else onStartVoice()
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isListening) {
                            AiListeningAmber
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (isListening) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    ),
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isListening) "Stop listening and send" else "Talk to AI Helper",
                    )
                }

                OutlinedTextField(
                    value = draftPrompt,
                    onValueChange = onDraftPromptChange,
                    placeholder = {
                        Text(
                            if (providerReady) "Ask AI Helper..." else "Set up Ollama in Providers...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (draftPrompt.isNotBlank() && !session.isBusy) {
                                onSendPrompt(draftPrompt)
                            }
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )

                FilledIconButton(
                    onClick = { onSendPrompt(draftPrompt) },
                    enabled = draftPrompt.isNotBlank() && !session.isBusy,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send prompt",
                    )
                }
            }
        }
    }
}

@Composable
private fun AiLiveSessionBanner(
    session: AiSessionState,
    onStopVoiceAndSend: () -> Unit,
    onCancel: () -> Unit,
    onDismissHud: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = when (session.phase) {
        AiSessionPhase.LISTENING -> AiListeningAmber.copy(alpha = 0.12f)
        AiSessionPhase.THINKING, AiSessionPhase.RESPONDING -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        AiSessionPhase.SHOWING_RESPONSE -> AiReadyGreen.copy(alpha = 0.12f)
        AiSessionPhase.ERROR -> AiErrorRed.copy(alpha = 0.12f)
        AiSessionPhase.IDLE -> MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    when (session.phase) {
                        AiSessionPhase.LISTENING -> Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = AiListeningAmber,
                            modifier = Modifier.size(18.dp),
                        )

                        AiSessionPhase.THINKING, AiSessionPhase.RESPONDING -> CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )

                        AiSessionPhase.SHOWING_RESPONSE -> Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = AiReadyGreen,
                            modifier = Modifier.size(18.dp),
                        )

                        AiSessionPhase.ERROR -> Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = AiErrorRed,
                            modifier = Modifier.size(18.dp),
                        )

                        AiSessionPhase.IDLE -> {}
                    }
                    Text(
                        text = session.errorMessage ?: session.statusMessage ?: session.phase.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (session.phase == AiSessionPhase.ERROR) AiErrorRed else MaterialTheme.colorScheme.onSurface,
                    )
                }

                IconButton(
                    onClick = if (session.phase == AiSessionPhase.SHOWING_RESPONSE || session.phase == AiSessionPhase.ERROR) {
                        onDismissHud
                    } else {
                        onCancel
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (session.phase == AiSessionPhase.LISTENING) {
                LinearProgressIndicator(
                    progress = { session.audioLevel.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = AiListeningAmber,
                )
                if (session.liveTranscript.isNotBlank()) {
                    Text(
                        text = "\"${session.liveTranscript}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onStopVoiceAndSend,
                        colors = ButtonDefaults.buttonColors(containerColor = AiListeningAmber),
                    ) {
                        Text("Send Now")
                    }
                    OutlinedButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                }
            } else if (session.phase == AiSessionPhase.SHOWING_RESPONSE) {
                Text(
                    text = "Swipe glasses/ring for more pages · Triple-tap for follow-up · Hold to return to Dashboard",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiEmptyChatCard(
    config: AiHelperConfig,
    providerReady: Boolean,
    isGlassesReady: Boolean,
    onStartVoice: () -> Unit,
    onOpenProviders: () -> Unit,
    onSelectQuickPrompt: (String) -> Unit,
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
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Text(
                text = "Daily Driver AI Helper",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = if (providerReady) {
                    "Triple-tap your glasses or Even R1 ring anytime to jump straight to the AI Helper dashboard page and speak. Responses appear right on that page."
                } else {
                    "Connect your Ollama server IP in Providers to activate hands-free voice answers on your glasses."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (providerReady) {
                Button(
                    onClick = onStartVoice,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isGlassesReady) "Talk via Glasses Mic" else "Talk via Phone Mic")
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "Give me a quick fun fact",
                        "Explain quantum tunneling simply",
                        "Quick 10-minute dinner idea",
                    ).forEach { sample ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectQuickPrompt(sample) },
                            label = { Text(sample, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            } else {
                Button(
                    onClick = onOpenProviders,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Dns,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (config.selectedProvider == AiProvider.OLLAMA) {
                            "Configure Ollama Server IP"
                        } else {
                            "Choose Active Provider"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: AiChatMessage,
    onPushToGlasses: (() -> Unit)?,
) {
    val isUser = message.role == AiMessageRole.USER
    val bubbleColor = when {
        message.isError -> AiErrorRed.copy(alpha = 0.12f)
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        message.isError -> AiErrorRed
        isUser -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp,
            ),
            color = bubbleColor,
            shadowElevation = if (isUser) 0.dp else 1.dp,
            border = if (!isUser && !message.isError) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            } else {
                null
            },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = message.content.ifBlank { "Thinking..." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${message.source} · ${formatAiTimestamp(message.timestampMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.7f),
                    )
                    if (onPushToGlasses != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onPushToGlasses),
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Visibility,
                                    contentDescription = "Show on glasses",
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "HUD",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiHistoryTab(
    conversations: List<AiConversation>,
    activeConversationId: String?,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit,
    onDeleteConversation: (String) -> Unit,
    onRequestClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Conversations",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${conversations.size} saved ${if (conversations.size == 1) "thread" else "threads"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (conversations.isNotEmpty()) {
                    TextButton(onClick = onRequestClearAll) {
                        Text("Clear All")
                    }
                }
                Button(onClick = onNewConversation) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Chat")
                }
            }
        }

        if (conversations.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forum,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "No conversation history yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Triple-tap your glasses or ring, or send a message in Chat to start your first conversation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(conversations, key = { it.id }) { conv ->
                    val isActive = conv.id == activeConversationId
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectConversation(conv.id) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = if (isActive) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = conv.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isActive) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "Active",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = conv.lastMessagePreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildList {
                                        add(conv.provider.shortName)
                                        if (conv.modelName.isNotBlank()) add(conv.modelName)
                                        add("${conv.messages.size} msgs")
                                        add(formatConversationDate(conv.updatedAtMs))
                                    }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onDeleteConversation(conv.id) },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete conversation",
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProvidersTab(
    config: AiHelperConfig,
    session: AiSessionState,
    hasMicPermission: Boolean,
    onRequestMicPermission: () -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onUpdateOllama: ((OllamaConfig) -> OllamaConfig) -> Unit,
    onTestOllama: (String, Int) -> Unit,
    onWarmUpOllama: () -> Unit,
    onUpdatePlaceholder: ((AiHelperConfig) -> AiHelperConfig) -> Unit,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hostInput by remember(config.ollama.host) { mutableStateOf(config.ollama.host) }
    var portInput by remember(config.ollama.port) { mutableStateOf(config.ollama.port.toString()) }
    var modelInput by remember(config.ollama.selectedModel) { mutableStateOf(config.ollama.selectedModel) }
    var systemPromptInput by remember(config.ollama.systemPrompt) { mutableStateOf(config.ollama.systemPrompt) }
    var wakeWordInput by remember(config.ollama.wakeWord) { mutableStateOf(config.ollama.wakeWord) }

    val parsedPort = portInput.toIntOrNull()?.takeIf { it in 1..65535 } ?: OllamaConfig.DEFAULT_PORT
    val previewBaseUrl = OllamaClient.normalizeBaseUrl(hostInput, parsedPort)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "LLM Host & Providers",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Select which AI backend responds when you triple-tap your glasses or chat in Daily Driver. Ollama is fully supported today; additional providers are ready for future account linking.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // 1. OLLAMA SERVER (FULLY IMPLEMENTED)
        ProviderCardContainer(
            title = AiProvider.OLLAMA.displayName,
            subtitle = AiProvider.OLLAMA.subtitle,
            icon = Icons.Default.Dns,
            selected = config.selectedProvider == AiProvider.OLLAMA,
            badgeText = if (config.ollama.isConfigured) "Ready" else "Supported",
            badgeColor = if (config.ollama.isConfigured) AiReadyGreen else MaterialTheme.colorScheme.primary,
            onSelect = { onSelectProvider(AiProvider.OLLAMA) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { value ->
                            hostInput = value
                            onUpdateOllama { it.copy(host = value.trim()) }
                        },
                        label = { Text("Server IP / Host") },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        modifier = Modifier.weight(2.2f),
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { value ->
                            val digits = value.filter { it.isDigit() }.take(5)
                            portInput = digits
                            digits.toIntOrNull()?.takeIf { it in 1..65535 }?.let { validPort ->
                                onUpdateOllama { it.copy(port = validPort) }
                            }
                        },
                        label = { Text("Port") },
                        placeholder = { Text("11434") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                if (previewBaseUrl != null) {
                    Text(
                        text = "Endpoint: $previewBaseUrl",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onTestOllama(hostInput, parsedPort) },
                        enabled = !session.isTestingConnection && hostInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (session.isTestingConnection) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connecting...")
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test & Load Models")
                        }
                    }

                    if (config.ollama.isConfigured) {
                        OutlinedButton(onClick = onOpenChat) {
                            Text("Open Chat")
                        }
                    }
                }

                session.connectionTestMessage?.let { testMsg ->
                    val succeeded = session.connectionTestSucceeded
                    val tint = when (succeeded) {
                        true -> AiReadyGreen
                        false -> AiErrorRed
                        null -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tint.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (succeeded == true) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else if (succeeded == false) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = testMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = tint,
                            )
                        }
                    }
                }

                // Discovered models chip picker
                if (config.ollama.availableModels.isNotEmpty()) {
                    Text(
                        text = "Installed Server Models",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        config.ollama.availableModels.forEach { modelName ->
                            FilterChip(
                                selected = config.ollama.selectedModel == modelName,
                                onClick = {
                                    modelInput = modelName
                                    onUpdateOllama { it.copy(selectedModel = modelName) }
                                },
                                label = { Text(modelName) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { value ->
                        modelInput = value
                        onUpdateOllama { it.copy(selectedModel = value.trim()) }
                    },
                    label = { Text("Active Model Name") },
                    placeholder = { Text("e.g. llama3.2, gemma3, qwen2.5") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = systemPromptInput,
                    onValueChange = { value ->
                        systemPromptInput = value
                        onUpdateOllama { it.copy(systemPrompt = value) }
                    },
                    label = { Text("Glasses HUD System Prompt") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Tip: Run `OLLAMA_HOST=0.0.0.0 ollama serve` for LAN access.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            systemPromptInput = OllamaConfig.DEFAULT_SYSTEM_PROMPT
                            onUpdateOllama { it.copy(systemPrompt = OllamaConfig.DEFAULT_SYSTEM_PROMPT) }
                        },
                    ) {
                        Text("Reset Prompt")
                    }
                }

                HorizontalDivider()

                // --- CUSTOM WAKE WORD SECTION ---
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
                            imageVector = Icons.Default.Hearing,
                            contentDescription = null,
                            tint = if (config.ollama.wakeWordEnabled) AiReadyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = "Custom Wake Word",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Hands-free activation — opens AI Helper page & listens like triple-tap",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = config.ollama.wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !hasMicPermission) {
                                onRequestMicPermission()
                            }
                            onUpdateOllama { it.copy(wakeWordEnabled = enabled) }
                        },
                    )
                }

                OutlinedTextField(
                    value = wakeWordInput,
                    onValueChange = { value ->
                        wakeWordInput = value
                        onUpdateOllama { it.copy(wakeWord = value) }
                    },
                    label = { Text("Wake Word Phrase") },
                    placeholder = { Text("e.g. hey driver, hey ollama, jarvis") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                session.wakeWordStatusMessage?.let { wakeStatus ->
                    val tint = if (session.isWakeWordListening) AiReadyGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tint.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = wakeStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = tint,
                            )
                        }
                    }
                }

                HorizontalDivider()

                // --- OLLAMA KEEP-ALIVE SECTION ---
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
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = if (config.ollama.keepAliveEnabled) AiReadyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = "Keep Model Awake (Keep-Alive)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Prevents Ollama from unloading your LLM so you avoid 3–5 min cold starts",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = config.ollama.keepAliveEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateOllama { it.copy(keepAliveEnabled = enabled) }
                        },
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OllamaKeepAliveOption.entries.forEach { option ->
                        FilterChip(
                            selected = config.ollama.keepAliveOption == option,
                            onClick = {
                                onUpdateOllama { it.copy(keepAliveOption = option) }
                            },
                            label = { Text(option.label) },
                        )
                    }
                }

                OutlinedButton(
                    onClick = onWarmUpOllama,
                    enabled = config.ollama.isConfigured && !session.isWarmingUpModel,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (session.isWarmingUpModel) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Warming Up Model...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Warm Up Model Now")
                    }
                }

                session.keepAliveStatusMessage?.let { kaMsg ->
                    val tint = when (session.keepAliveSucceeded) {
                        true -> AiReadyGreen
                        false -> AiErrorRed
                        null -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tint.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (session.keepAliveSucceeded == false) {
                                    Icons.Default.ErrorOutline
                                } else {
                                    Icons.Default.Bolt
                                },
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = kaMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = tint,
                            )
                        }
                    }
                }
            }
        }

        // 2. GOOGLE GEMINI (PLACEHOLDER)
        ProviderCardContainer(
            title = AiProvider.GEMINI.displayName,
            subtitle = AiProvider.GEMINI.subtitle,
            icon = Icons.Default.AutoAwesome,
            selected = config.selectedProvider == AiProvider.GEMINI,
            badgeText = "Placeholder",
            badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
            onSelect = { onSelectProvider(AiProvider.GEMINI) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                Text(
                    text = "Sign in with Google OAuth to connect your Gemini account for fast multimodal voice responses on your glasses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = config.geminiAccountPlaceholder,
                    onValueChange = { value ->
                        onUpdatePlaceholder { it.copy(geminiAccountPlaceholder = value) }
                    },
                    label = { Text("Google Account (Placeholder)") },
                    placeholder = { Text("you@gmail.com") },
                    singleLine = true,
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Link Google Account to Gemini (Coming Soon)")
                }
            }
        }

        // 3. LOCAL ON-DEVICE LLM (PLACEHOLDER)
        ProviderCardContainer(
            title = AiProvider.LOCAL_LLM.displayName,
            subtitle = AiProvider.LOCAL_LLM.subtitle,
            icon = Icons.Default.Memory,
            selected = config.selectedProvider == AiProvider.LOCAL_LLM,
            badgeText = "Placeholder",
            badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
            onSelect = { onSelectProvider(AiProvider.LOCAL_LLM) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                Text(
                    text = "Run an offline quantized model directly on your phone's CPU/GPU (e.g. Gemma / Qwen via LiteRT-LM) with zero network dependency.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Planned Model: ${config.localModelPlaceholder}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Status: On-device model download & inference runtime coming soon",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedButton(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Download & Enable Local Model (Coming Soon)")
                }
            }
        }

        // 4. CHATGPT (PLACEHOLDER)
        ProviderCardContainer(
            title = AiProvider.CHATGPT.displayName,
            subtitle = AiProvider.CHATGPT.subtitle,
            icon = Icons.Default.SmartToy,
            selected = config.selectedProvider == AiProvider.CHATGPT,
            badgeText = "Placeholder",
            badgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
            onSelect = { onSelectProvider(AiProvider.CHATGPT) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                Text(
                    text = "Link your OpenAI account to send voice queries from your glasses directly to ChatGPT.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = config.chatGptAccountPlaceholder,
                    onValueChange = { value ->
                        onUpdatePlaceholder { it.copy(chatGptAccountPlaceholder = value) }
                    },
                    label = { Text("OpenAI Account (Placeholder)") },
                    placeholder = { Text("Not linked") },
                    singleLine = true,
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.SmartToy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Link OpenAI Account to ChatGPT (Coming Soon)")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ProviderCardContainer(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    badgeText: String,
    badgeColor: Color,
    onSelect: () -> Unit,
    expandedContent: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSelect),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeColor.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                RadioButton(
                    selected = selected,
                    onClick = onSelect,
                )
            }

            if (selected) {
                expandedContent()
            }
        }
    }
}

private fun formatAiTimestamp(timestampMs: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))

private fun formatConversationDate(timestampMs: Long): String =
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(timestampMs))

@Preview(showBackground = true, heightDp = 780)
@Composable
fun AiHelperChatPreview() {
    val now = 1_733_300_000_000L
    DailydriverTheme {
        AiHelperScreen(
            previewConfig = AiHelperConfig(
                selectedProvider = AiProvider.OLLAMA,
                ollama = OllamaConfig(
                    host = "192.168.1.50",
                    port = 11434,
                    selectedModel = "llama3.2:latest",
                    availableModels = listOf("llama3.2:latest", "gemma3:4b"),
                ),
            ),
            previewConversations = listOf(
                AiConversation(
                    id = "conv-1",
                    title = "Weather & dinner ideas",
                    provider = AiProvider.OLLAMA,
                    modelName = "llama3.2:latest",
                    messages = listOf(
                        AiChatMessage(
                            id = "m1",
                            role = AiMessageRole.USER,
                            content = "Give me a quick 10-minute dinner idea",
                            timestampMs = now - 60_000L,
                            source = "Glasses Mic",
                        ),
                        AiChatMessage(
                            id = "m2",
                            role = AiMessageRole.ASSISTANT,
                            content = "Try garlic butter shrimp with quick-cook pasta or a spinach feta omelet with toast.",
                            timestampMs = now,
                            source = "Ollama (llama3.2:latest)",
                        ),
                    ),
                    createdAtMs = now - 60_000L,
                    updatedAtMs = now,
                ),
            ),
            initialTab = 0,
        )
    }
}

@Preview(showBackground = true, heightDp = 1280)
@Composable
fun AiHelperProvidersPreview() {
    DailydriverTheme {
        AiHelperScreen(
            previewConfig = AiHelperConfig(
                selectedProvider = AiProvider.OLLAMA,
                ollama = OllamaConfig(
                    host = "192.168.1.50",
                    port = 11434,
                    selectedModel = "llama3.2:latest",
                    availableModels = listOf("llama3.2:latest", "gemma3:4b", "qwen2.5:7b"),
                ),
            ),
            previewSession = AiSessionState(
                connectionTestSucceeded = true,
                connectionTestMessage = "Connected to http://192.168.1.50:11434 (24ms) · Found 3 models",
            ),
            initialTab = 2,
        )
    }
}
