package com.example.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.util.AssistantRoleManager
import com.example.util.TitanApiKeyManager
import com.example.util.TitanLocalServerManager
import com.example.voice.TitanWakeWordService
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.GeminiViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: GeminiViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val sessions by viewModel.sessions.collectAsState()
    val activeSessionId by viewModel.activeSessionId.collectAsState()
    val selectedModel by viewModel.selectedModel.collectAsState()
    val userMemories by viewModel.userMemories.collectAsState()
    val selectedPersona by viewModel.selectedPersona.collectAsState()
    val speechRate by viewModel.speechRate.collectAsState()
    val selectedLanguage by viewModel.selectedLanguage.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val isSearchGroundingEnabled by viewModel.isSearchGroundingEnabled.collectAsState()
    val baseUrl by viewModel.baseUrl.collectAsState()
    val apiKey by viewModel.apiKey.collectAsState()
    val userName by viewModel.userName.collectAsState()
    val currentTheme by viewModel.currentTheme.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val wakeWordSensitivity by viewModel.wakeWordSensitivity.collectAsState()

    val htmlCode by viewModel.htmlCode.collectAsState()
    val cssCode by viewModel.cssCode.collectAsState()
    val jsCode by viewModel.jsCode.collectAsState()

    val scannedTextResult by viewModel.scannedTextResult.collectAsState()
    val isFloatingBubbleActive by viewModel.isFloatingBubbleActive.collectAsState()

    val availableModels by viewModel.availableModels.collectAsState()
    val inputText by viewModel.inputText.collectAsState()
    val attachedImageUri by viewModel.attachedImageUri.collectAsState()
    val attachedFileName by viewModel.attachedFileName.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val isLiveActive by viewModel.isLiveActive.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val liveSpokenText by viewModel.liveSpokenText.collectAsState()
    val liveResponseText by viewModel.liveResponseText.collectAsState()
    val isMuted by viewModel.isMuted.collectAsState()
    val isSpeakerOn by viewModel.isSpeakerOn.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val voiceSessionState by viewModel.voiceSessionState.collectAsState()
    val voiceAudioLevel by viewModel.voiceAudioLevel.collectAsState()
    val voiceSpokenText by viewModel.voiceSpokenText.collectAsState()
    val isDictating by viewModel.isDictating.collectAsState()
    val dictationSeconds by viewModel.dictationSeconds.collectAsState()
    val dictationAudioLevel by viewModel.dictationAudioLevel.collectAsState()

    // Sheet visibility toggles
    var showModelSelector by remember { mutableStateOf(false) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showCodeStudio by remember { mutableStateOf(false) }
    var showMakeVideoStudio by remember { mutableStateOf(false) }
    var showTitanBrainStudio by remember { mutableStateOf(false) }
    var showJarvisHud by remember { mutableStateOf(false) }
    var showPowerToolbox by remember { mutableStateOf(false) }
    var jarvisHudInitialTab by remember { mutableIntStateOf(0) }
    var isLiveExpanded by remember { mutableStateOf(false) }
    val bgOrchStatus by com.titan.ide.agent.TitanBackgroundOrchestrator.taskStatus.collectAsState()
    val bgAgentRunning by com.titan.ide.agent.TitanDynamicAgentLoop.isExecutingGoal.collectAsState()
    val bgAgentLog by com.titan.ide.agent.TitanDynamicAgentLoop.statusLog.collectAsState()
    val bgBroadcastStatus by com.titan.ide.agent.TitanBroadcastAutopilot.statusText.collectAsState()
    val activeBgTaskText = remember(bgOrchStatus, bgAgentRunning, bgAgentLog, bgBroadcastStatus) {
        when {
            bgBroadcastStatus.isNotBlank() -> bgBroadcastStatus
            bgOrchStatus.isNotBlank() -> bgOrchStatus
            bgAgentRunning -> bgAgentLog.ifBlank { "Background Agent running..." }
            else -> ""
        }
    }
    LaunchedEffect(isLiveActive) {
        if (!isLiveActive) isLiveExpanded = false
    }
    var showCreativeStudio by remember { mutableStateOf(false) }
    var creativeStudioTab by remember { mutableIntStateOf(0) }
    var showAutomationDevice by remember { mutableStateOf(false) }
    var showVoiceEngine by remember { mutableStateOf(false) }
    var showMemoryVault by remember { mutableStateOf(false) }
    var showExtraFeaturesSheet by remember { mutableStateOf(false) }
    var showInChatVoiceSettings by remember { mutableStateOf(false) }
    var livePreviewHtml by remember { mutableStateOf<String?>(null) }
    var showImageSourceDialog by remember { mutableStateOf(false) }
    var isWakeWordActive by remember { mutableStateOf(TitanWakeWordService.isServiceRunning) }
    var showThemeSelector by remember { mutableStateOf(false) }
    var show3DOrbs by remember { mutableStateOf(false) }
    var showAgentLab by remember { mutableStateOf(false) }
    var showBroadcastStudio by remember { mutableStateOf(false) }
    val requestedInternalTool by com.titan.ide.agent.TitanAutonomyHub.requestedInternalTool.collectAsState()
    LaunchedEffect(requestedInternalTool) {
        val tool = requestedInternalTool ?: return@LaunchedEffect
        isLiveExpanded = false // Keep Compact Live Bar docked so user keeps talking while using the tool!
        when {
            tool.contains("AGENT") || tool.contains("LAB") || tool.contains("HUB") || tool.contains("SWARM") -> showAgentLab = true
            tool.contains("ORB") -> show3DOrbs = true
            tool.contains("BROADCAST") -> showBroadcastStudio = true
            tool.contains("VIDEO") -> showMakeVideoStudio = true
            tool.contains("BRAIN") -> showTitanBrainStudio = true
            tool.contains("CALL") -> { jarvisHudInitialTab = 4; showJarvisHud = true }
            tool.contains("NOTIF") -> { jarvisHudInitialTab = 2; showJarvisHud = true }
            tool.contains("PERM") -> { jarvisHudInitialTab = 3; showJarvisHud = true }
            tool.contains("HUD") || tool.contains("COMMAND") -> { jarvisHudInitialTab = 0; showJarvisHud = true }
            tool.contains("POWER") || tool.contains("TOOLBOX") -> showPowerToolbox = true
            tool.contains("CODE") -> showCodeStudio = true
            tool.contains("CREATIVE") || tool.contains("IMAGE") || tool.contains("PODCAST") -> showCreativeStudio = true
            tool.contains("AUTO") -> showAutomationDevice = true
            tool.contains("VOICE") -> showInChatVoiceSettings = true
            tool.contains("MEMORY") -> showMemoryVault = true
            tool.contains("THEME") -> showThemeSelector = true
        }
        com.titan.ide.agent.TitanAutonomyHub.consumeInternalToolRequest()
    }
    var showSearchHistory by remember { mutableStateOf(false) }

    // Full-Stack Mobile IDE Sheet States
    var showSwarmScreen by remember { mutableStateOf(false) }
    var showFileExplorerSheet by remember { mutableStateOf(false) }
    var showProjectRefactorSheet by remember { mutableStateOf(false) }
    var showDeveloperHubSheet by remember { mutableStateOf(false) }
    var showNetworkShieldSheet by remember { mutableStateOf(false) }
    var showVoiceSecuritySheet by remember { mutableStateOf(false) }
    var showAppBuilderStudio by remember { mutableStateOf(false) }
    var showRightStudioHub by remember { mutableStateOf(false) }
    var showTokenUsage by remember { mutableStateOf(false) }
    var showVideoPlayerCardDialog by remember { mutableStateOf(false) }
    var activeProjectFolder by remember { mutableStateOf<File?>(null) }

    val listState = rememberLazyListState()

    val activeSession = remember(sessions, activeSessionId) {
        sessions.find { it.id == activeSessionId }
    }
    val messages = activeSession?.messages ?: emptyList()

    // Initialize Local Server & API Key Manager
    LaunchedEffect(Unit) {
        com.titan.ide.swarm.TitanPixelAgentLabManager.startAutonomousLabLoop(context)
        TitanLocalServerManager.startServer()
        TitanApiKeyManager.init(context)
    }

    // Smart Upward Auto-Scroll: long replies scroll UP smoothly so latest lines stay visible above input bar!
    val lastMessageContentLength = messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(messages.size, lastMessageContentLength, isGenerating) {
        if (messages.isEmpty()) return@LaunchedEffect
        if (listState.isScrollInProgress) return@LaunchedEffect
        val lastIdx = messages.lastIndex
        val layoutInfo = listState.layoutInfo
        val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
        val lastVisibleInfo = layoutInfo.visibleItemsInfo.lastOrNull()
        val isNearBottom = lastVisibleInfo == null || lastVisibleInfo.index >= (lastIdx - 1).coerceAtLeast(0)
        if (isNearBottom) {
            val lastItemSize = if (lastVisibleInfo?.index == lastIdx) lastVisibleInfo.size else 0
            val overflowOffset = (lastItemSize - viewportHeight + 140).coerceAtLeast(0)
            listState.scrollToItem(lastIdx, scrollOffset = overflowOffset)
        }
    }

    val showScrollToBottom by remember {
        derivedStateOf {
            if (messages.isEmpty()) return@derivedStateOf false
            val layoutInfo = listState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            val viewportEnd = layoutInfo.viewportEndOffset
            lastVisible.index < messages.lastIndex || (lastVisible.offset + lastVisible.size) > (viewportEnd + 160)
        }
    }

    // Scroll Progress Calculation
    val scrollProgress by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems <= 1) return@derivedStateOf 0f
            
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@derivedStateOf 0f
            
            val lastVisibleIndex = visibleItems.last().index
            val progress = (lastVisibleIndex.toFloat() + 1) / totalItems.toFloat()
            progress.coerceIn(0f, 1f)
        }
    }

    val animatedScrollProgress by animateFloatAsState(
        targetValue = if (messages.size > 5) scrollProgress else 0f,
        animationSpec = tween(durationMillis = 300, easing = LinearOutSlowInEasing),
        label = "ScrollProgressAnimation"
    )

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let { viewModel.onAttachImage(it.toString()) }
    }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        bitmap?.let { viewModel.onAttachBitmap(it) }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            cameraCaptureLauncher.launch(null)
        } else {
            Toast.makeText(context, "Camera permission needed for Vision Coding", Toast.LENGTH_SHORT).show()
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { fileUri ->
            try {
                val inputStream = context.contentResolver.openInputStream(fileUri)
                val text = inputStream?.bufferedReader()?.use { it.readText() } ?: ""
                val fileName = fileUri.lastPathSegment ?: "document.txt"
                viewModel.onAttachFile(fileName, text.take(3000))
            } catch (e: Exception) {
                viewModel.onInputTextChange("Attached file URI: $fileUri")
            }
        }
    }

    var userInitiatedLiveVoice by remember { mutableStateOf(false) }
    var userInitiatedDictation by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted && userInitiatedLiveVoice) {
            userInitiatedLiveVoice = false
            viewModel.startLiveVoiceSession()
        } else {
            userInitiatedLiveVoice = false
            if (!isGranted) {
                Toast.makeText(context, "Microphone permission is required for Gemini Live Voice", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val dictationAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted && userInitiatedDictation) {
            userInitiatedDictation = false
            viewModel.toggleDictation()
        } else {
            userInitiatedDictation = false
            if (!isGranted) {
                Toast.makeText(context, "Microphone permission is required for speech-to-text dictation", Toast.LENGTH_SHORT).show()
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            GeminiNavigationDrawerContent(
                sessions = sessions,
                activeSessionId = activeSessionId,
                onSessionSelect = { id ->
                    viewModel.selectSession(id)
                    scope.launch { drawerState.close() }
                },
                onSessionDelete = { id -> viewModel.deleteSession(id) },
                onNewChatClick = {
                    viewModel.createNewSession()
                    scope.launch { drawerState.close() }
                },
                onOpenFileExplorer = {
                    showFileExplorerSheet = true
                    scope.launch { drawerState.close() }
                },
                onOpenThemes = {
                    showThemeSelector = true
                    scope.launch { drawerState.close() }
                },
                onOpenDeveloperHub = {
                    showDeveloperHubSheet = true
                    scope.launch { drawerState.close() }
                },
                onOpenAppBuilderStudio = {
                    showAppBuilderStudio = true
                    scope.launch { drawerState.close() }
                },
                onOpenMakeVideo = {
                    showMakeVideoStudio = true
                    scope.launch { drawerState.close() }
                },
                onOpenJarvisHud = {
                        jarvisHudInitialTab = 0
                        scope.launch { drawerState.close() }
                        showJarvisHud = true
                    },
                    onOpenCallAssistant = {
                        jarvisHudInitialTab = 4
                        scope.launch { drawerState.close() }
                        showJarvisHud = true
                    },
                    onOpenPowerToolbox = {
                        scope.launch { drawerState.close() }
                        showPowerToolbox = true
                    },
                    onOpenTitanBrain = {
                    showTitanBrainStudio = true
                    scope.launch { drawerState.close() }
                },
                onOpenCreativeStudio = {
                    showCreativeStudio = true
                    scope.launch { drawerState.close() }
                },
                onOpenAutomation = {
                    showAutomationDevice = true
                    scope.launch { drawerState.close() }
                },
                onOpenSwarmRoom = {
                    showSwarmScreen = true
                    scope.launch { drawerState.close() }
                },
                onOpenVoicePersona = {
                    showVoiceEngine = true
                    scope.launch { drawerState.close() }
                },
                onOpenVoiceSecurity = {
                    showVoiceSecuritySheet = true
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Scaffold(
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                GeminiTopAppBar(
                    selectedModel = selectedModel,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onModelSelectorClick = { showModelSelector = true },
                    onCodeStudioClick = { showCodeStudio = true },
                    onCreativeStudioClick = { creativeStudioTab = 0; showCreativeStudio = true },
                    onVideoStudioClick = { showBroadcastStudio = true },
                    onPodcastStudioClick = { creativeStudioTab = 2; showCreativeStudio = true },
                    onLiveVoiceClick = { viewModel.toggleLiveVoiceSession() },
                    onApiHubClick = { showDeveloperHubSheet = true },
                    onAutomationClick = { showAutomationDevice = true },
                    onVoiceEngineClick = { showVoiceEngine = true },
                    onMemoryVaultClick = { showMemoryVault = true },
                    onExtraSettingsClick = { showExtraFeaturesSheet = true },
                    onHistoryClick = { showSearchHistory = true },
                    onNewChatClick = { viewModel.createNewSession() },
                    onNetworkShieldClick = { showNetworkShieldSheet = true },
                    onAppBuilderStudioClick = { showAppBuilderStudio = true },
                    onCookieVaultClick = { showAttachmentSheet = true },
                    onRightStudioMenuClick = { showRightStudioHub = true },
                    onWarRoomClick = {
                        viewModel.onInputTextChange("Build a web app")
                        viewModel.sendMessage()
                    }
                )
                TitanDynamicIslandBar(
                    onOpenAgentHub = { showAgentLab = true },
                    onToggleLiveVoice = { viewModel.toggleLiveVoiceSession() },
                    onOpen3DOrbs = { show3DOrbs = true }
                )
                }
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // In-Chat Voice Settings Panel (Emma, Rohan, Aarav, Ananya & Speed Multiplier)
                    AnimatedVisibility(visible = showInChatVoiceSettings) {
                        VoiceSettingsInChatPanel(
                            currentPersona = selectedPersona,
                            currentSpeed = speechRate,
                            onPersonaSelected = { persona -> viewModel.selectVoicePersona(persona) },
                            onSpeedChanged = { rate -> viewModel.setSpeechRate(rate) },
                            onTestVoiceClick = {
                                val sampleText = when {
                                    selectedPersona.locale.language == "bn" -> "নমস্কার, আমি ${selectedPersona.name}। আপনার টাইটান ভয়েস এখন পুরোপুরি রেডি।"
                                    selectedPersona.locale.language == "hi" -> "नमस्ते, मैं ${selectedPersona.name} हूँ। आपकी टाइटन आवाज़ अब पूरी तरह तैयार है।"
                                    else -> "Hello, I am ${selectedPersona.name}. Your Titan neural voice is ready."
                                }
                                viewModel.speakAloud(sampleText)
                            },
                            onCloseClick = { showInChatVoiceSettings = false }
                        )
                    }

                    // Sleek Compact Floating Live Voice Bar right above Chat Input Box (no forced full-screen call!)
                    if (isLiveActive && !isLiveExpanded) {
                        TitanCompactLiveBar(
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            isMuted = isMuted,
                            isSpeakerOn = isSpeakerOn,
                            audioLevel = audioLevel,
                            liveSpokenText = liveSpokenText,
                            liveResponseText = liveResponseText,
                            backgroundTaskStatus = activeBgTaskText,
                            onStopBackgroundTask = {
                                com.titan.ide.agent.TitanBackgroundOrchestrator.stopActiveTask(); com.titan.ide.agent.TitanBroadcastAutopilot.stopActiveBroadcast()
                            },
                            onToggleMute = { viewModel.toggleMute() },
                            onToggleSpeaker = { viewModel.toggleSpeaker() },
                            onExpandFullScreen = { isLiveExpanded = true },
                            onEndLiveClick = { viewModel.stopLiveVoiceSession() }
                        )
                    } else if (!isLiveActive && activeBgTaskText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF8B5CF6))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = activeBgTaskText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { com.titan.ide.agent.TitanBackgroundOrchestrator.stopActiveTask(); com.titan.ide.agent.TitanBroadcastAutopilot.stopActiveBroadcast() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("Stop", fontSize = 11.5.sp, color = Color(0xFFEF4444))
                                }
                            }
                        }
                    }

                    GeminiBottomInputBar(
                        textValue = inputText,
                        onTextChange = { viewModel.onInputTextChange(it) },
                        onSendClick = { viewModel.sendMessage() },
                        onPlusClick = { showAttachmentSheet = true },
                        onCameraClick = {
                            showImageSourceDialog = true
                        },
                        onMicClick = {
                            if (androidx.core.content.ContextCompat.checkSelfPermission(
                                    context,
                                    android.Manifest.permission.RECORD_AUDIO
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                viewModel.toggleLiveVoiceSession()
                            } else {
                                userInitiatedLiveVoice = true
                                audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onDictationClick = {
                            if (androidx.core.content.ContextCompat.checkSelfPermission(
                                    context,
                                    android.Manifest.permission.RECORD_AUDIO
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                viewModel.toggleDictation()
                            } else {
                                userInitiatedDictation = true
                                dictationAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        isDictating = isDictating,
                        dictationSeconds = dictationSeconds,
                        dictationAudioLevel = dictationAudioLevel,
                        onVoiceSettingsClick = {
                            showInChatVoiceSettings = !showInChatVoiceSettings
                        },
                        isVoiceSettingsOpen = showInChatVoiceSettings,
                        onToggleSearchGrounding = {
                            viewModel.toggleSearchGrounding()
                        },
                        isSearchGroundingActive = isSearchGroundingEnabled,
                        attachedImageUri = attachedImageUri,
                        attachedFileName = attachedFileName,
                        onRemoveAttachment = { viewModel.clearAttachment() },
                        isGenerating = isGenerating
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty()) {
                    WelcomeView(
                        userName = userName,
                        onBuildAppClick = { showAppBuilderStudio = true },
                        onCodeStudioClick = { showCodeStudio = true },
                        onCookieVaultClick = { showAttachmentSheet = true },
                        onVideoStudioClick = { showBroadcastStudio = true },
                        onSwarmRoomClick = { showSwarmScreen = true },
                        onRefactorCodeClick = { showProjectRefactorSheet = true },
                        onOpenApiHubClick = { showDeveloperHubSheet = true },
                        onQuickActionClick = { actionText -> viewModel.onQuickActionClick(actionText) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(top = 16.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(messages, key = { it.id }) { message ->
                                ChatMessageBubble(
                                    onEditImage = { imgUrl, editPrompt -> viewModel.editGeneratedImage(imgUrl, editPrompt) },
                                    message = message,
                                    onSpeakClick = { text -> viewModel.speakAloud(text) },
                                    onLiveRunClick = { html -> livePreviewHtml = html },
                                    onOpenCodeEditor = { h, c, j ->
                                        viewModel.updateCodeStudio(h, c, j)
                                        showCodeStudio = true
                                    },
                                    onSendMessage = { prompt ->
                                        viewModel.onInputTextChange(prompt)
                                        viewModel.sendMessage()
                                    }
                                )
                            }
                        }

                        // Animated Scroll Progress Bar at the top of chat area
                        if (messages.size > 5) {
                            LinearProgressIndicator(
                                progress = { animatedScrollProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .align(Alignment.TopCenter),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.Transparent,
                                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                        }

                        // Floating Scroll-to-Bottom Button for long replies
                        if (showScrollToBottom) {
                            Surface(
                                onClick = {
                                    scope.launch {
                                        if (messages.isNotEmpty()) {
                                            val lastIdx = messages.lastIndex
                                            val layoutInfo = listState.layoutInfo
                                            val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
                                            val lastItemSize = layoutInfo.visibleItemsInfo.lastOrNull()?.takeIf { it.index == lastIdx }?.size ?: 0
                                            val overflowOffset = (lastItemSize - viewportHeight + 140).coerceAtLeast(0)
                                            listState.animateScrollToItem(lastIdx, scrollOffset = overflowOffset)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, Color(0xFF06B6D4).copy(alpha = 0.65f)),
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 14.dp, bottom = 10.dp)
                                    .size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Scroll to latest",
                                        tint = Color(0xFF06B6D4),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    // Modal Sheets
    if (showModelSelector) {
        ModelSelectorModal(
            currentModel = selectedModel,
            availableModels = availableModels,
            onModelSelected = { model -> viewModel.selectModel(model) },
            onDismiss = { showModelSelector = false }
        )
    }

    if (showAttachmentSheet) {
        AttachmentSheet(
            onUploadFileClick = { documentPickerLauncher.launch("*/*") },
            onGalleryClick = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            baseUrl = baseUrl,
            apiKey = apiKey,
            onUpdateBaseUrl = { viewModel.updateBaseUrl(it) },
            onUpdateApiKey = { viewModel.updateApiKey(it) },
            onDismiss = { showAttachmentSheet = false }
        )
    }

    if (showCodeStudio) {
        CodeStudioSheet(
            htmlCode = htmlCode,
            cssCode = cssCode,
            jsCode = jsCode,
            onCodeChange = { h, c, j -> viewModel.updateCodeStudio(h, c, j) },
            onAutoFixBug = { src -> viewModel.autoFixCodeBug(src) },
            onDismiss = { showCodeStudio = false }
        )
    }

    if (showCreativeStudio) {
        com.titan.ide.media.ui.TitanMediaStudio(
            initialTab = creativeStudioTab,
            onDismiss = { showCreativeStudio = false }
        )
    }

    if (showAutomationDevice) {
        AutomationDeviceSheet(
            isAccessibilityEnabled = true,
            isFloatingBubbleActive = isFloatingBubbleActive,
            onToggleAccessibilityService = {},
            onToggleFloatingBubble = { viewModel.toggleFloatingBubbleService() },
            onTriggerGoHome = { viewModel.triggerGoHome() },
            onTriggerSwipeUp = { viewModel.triggerSwipeUp() },
            onToggleFlashlight = { on -> viewModel.toggleFlashlight(on) },
            onScanScreenText = { viewModel.scanScreenText() },
            onSearchPlayStore = { q -> viewModel.searchPlayStore(q) },
            scannedTextResult = scannedTextResult,
            onDismiss = { showAutomationDevice = false }
        )
    }

    if (showVoiceEngine) {
        VoicePersonaSheet(
            currentPersona = selectedPersona,
            currentSpeed = speechRate,
            currentLanguage = selectedLanguage,
            onPersonaSelected = { persona -> viewModel.selectVoicePersona(persona) },
            onSpeedChanged = { rate -> viewModel.setSpeechRate(rate) },
            onLanguageSelected = { lang -> viewModel.setLanguage(lang) },
            onTestVoiceClick = { persona ->
                viewModel.speakAloud(
                    text = persona.sampleText,
                    voiceName = persona.id,
                    pitch = persona.pitchMultiplier
                )
            },
            onDismiss = { showVoiceEngine = false }
        )
    }

    if (showMemoryVault) {
        MemoryVaultSheet(
            memories = userMemories,
            onAddMemory = { k, v -> viewModel.addMemoryFact(k, v) },
            onDeleteMemory = { k -> viewModel.deleteMemoryFact(k) },
            onClearAllMemories = { viewModel.clearAllMemories() },
            onDismiss = { showMemoryVault = false }
        )
    }

    if (showExtraFeaturesSheet) {
        ExtraFeaturesSettingsSheet(
            isDarkTheme = isDarkTheme,
            onToggleTheme = { viewModel.toggleTheme() },
            selectedModel = selectedModel,
            onOpenModelSelector = { showModelSelector = true },
            onOpenCodeStudio = { showCodeStudio = true },
            onOpenBroadcastStudio = { showCreativeStudio = true },
            onOpenAutomationDevice = { showAutomationDevice = true },
            onOpenVoiceEngine = { showVoiceEngine = true },
            onOpenMemoryVault = { showMemoryVault = true },
            onOpenApiKeyManager = { showAttachmentSheet = true },
            onNewChatClick = { viewModel.createNewSession() },
            isSearchGroundingEnabled = isSearchGroundingEnabled,
            onToggleSearchGrounding = { viewModel.toggleSearchGrounding() },
            isWakeWordActive = isWakeWordActive,
            onToggleWakeWord = {
                val serviceIntent = Intent(context, TitanWakeWordService::class.java)
                if (isWakeWordActive) {
                    serviceIntent.action = TitanWakeWordService.ACTION_STOP
                    context.stopService(serviceIntent)
                    isWakeWordActive = false
                    Toast.makeText(context, "Titan Wake-Word Engine stopped", Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        serviceIntent.action = TitanWakeWordService.ACTION_START
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            context.startForegroundService(serviceIntent)
                        } else {
                            context.startService(serviceIntent)
                        }
                        isWakeWordActive = true
                        Toast.makeText(context, "Titan Wake-Word Engine Active. Say 'Hey Titan'!", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(context, "Service error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onSetDefaultAssistant = {
                AssistantRoleManager.requestDefaultAssistantRole(context)
            },
            onOpenSwarmRoom = { showSwarmScreen = true },
            onOpenFileExplorer = { showFileExplorerSheet = true },
            onOpenProjectRefactor = { showProjectRefactorSheet = true },
            onOpenThemes = { showThemeSelector = true },
            onOpenNetworkShield = { showNetworkShieldSheet = true },
            onOpenVoiceSecurity = { showVoiceSecuritySheet = true },
            onOpenAppBuilderStudio = { showAppBuilderStudio = true },
            onOpenDeveloperHub = { showDeveloperHubSheet = true },
            onOpenVideoStudio = { showVideoPlayerCardDialog = true },
            wakeWordSensitivity = wakeWordSensitivity,
            onSensitivityChange = { viewModel.setWakeWordSensitivity(it) },
            onDismiss = { showExtraFeaturesSheet = false }
        )
    }

    if (showNetworkShieldSheet) {
        NetworkShieldSheet(
            onDismiss = { showNetworkShieldSheet = false }
        )
    }

    if (showVoiceSecuritySheet) {
        VoiceSecuritySheet(
            onDismiss = { showVoiceSecuritySheet = false }
        )
    }

    // Theme Selector Sheet
    if (showThemeSelector) {
        ThemeSelectorSheet(
            currentTheme = currentTheme,
            userName = userName,
            onThemeSelected = { themeId -> viewModel.setTheme(themeId) },
            onUserNameChanged = { newName -> viewModel.setUserName(name = newName) },
            onDismiss = { showThemeSelector = false }
        )
    }

    // Search History Sheet
    if (showSearchHistory) {
        SearchHistorySheet(
            history = searchHistory,
            onQueryClick = { query ->
                viewModel.onInputTextChange(query)
                viewModel.sendMessage()
            },
            onDeleteItem = { query -> viewModel.deleteSearchHistoryItem(query) },
            onClearAll = { viewModel.clearSearchHistory() },
            onDismiss = { showSearchHistory = false }
        )
    }

    // Titan Swarm Command Screen (Sub-Agents)
    if (showSwarmScreen) {
        com.titan.ide.swarm.TitanSwarmRoomScreen(
            onDismiss = { showSwarmScreen = false }
        )
    }

    // File Explorer Sheet
    if (showFileExplorerSheet) {
        TitanFileExplorerSheet(
            onLiveRunProject = { projFolder ->
                activeProjectFolder = projFolder
                livePreviewHtml = "http://127.0.0.1:8080/"
            },
            onEditWithAiPrompt = { path, code ->
                viewModel.onInputTextChange("Refactor code in file [$path]:\n```\n$code\n```\nPlease modify and fix.")
            },
            onDismiss = { showFileExplorerSheet = false }
        )
    }

    // AI Surgical Refactor Sheet
    if (showProjectRefactorSheet) {
        ProjectRefactorSheet(
            projectFolder = activeProjectFolder,
            onApplyAiRefactorPrompt = { prompt ->
                viewModel.onInputTextChange(prompt)
                viewModel.sendMessage()
            },
            onDismiss = { showProjectRefactorSheet = false }
        )
    }

    // Titan Developer API Hub & Local Gateway Sheet
    if (showDeveloperHubSheet) {
        ApiDeveloperHubScreen(
            onDismiss = { showDeveloperHubSheet = false },
            onScaffoldApi = { prompt ->
                viewModel.onQuickActionClick(prompt)
            }
        )
    }

    // Dedicated Titan App Builder Studio Screen
    if (showAppBuilderStudio) {
        Dialog(
            onDismissRequest = { showAppBuilderStudio = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            com.titan.ide.builder.studio.TitanAppBuilderScreen(
                onDismiss = { showAppBuilderStudio = false }
            )
        }
    }


    // Continuous Long Video & YouTube Shorts Studio Full-Screen Page
    if (showVideoPlayerCardDialog) {
        com.titan.ide.media.ui.TitanMediaStudio(
            initialTab = 1,
            onDismiss = { showVideoPlayerCardDialog = false }
        )
    }

    // Vision Coding Image Source Chooser (Live Camera vs Gallery)
    if (showImageSourceDialog) {
        AlertDialog(
            onDismissRequest = { showImageSourceDialog = false },
            title = {
                Text(
                    text = "Vision Coding & Image Input",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "Capture a live photo of handwriting, whiteboard wireframe, or UI screenshot, or pick from gallery to convert directly into code.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImageSourceDialog = false
                        cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text("Take Live Photo (Camera)", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showImageSourceDialog = false
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Text("Pick from Gallery", color = MaterialTheme.colorScheme.onSurface)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp)
        )
    }

    livePreviewHtml?.let { code ->
        LivePreviewDialog(
            htmlCode = if (code.startsWith("http")) "" else code,
            serverUrl = if (code.startsWith("http")) code else "http://127.0.0.1:8080/",
            onDismiss = { livePreviewHtml = null },
            onFixBugWithAi = { brokenCode, errorTrace ->
                viewModel.autoFixRuntimeError(brokenCode, errorTrace)
            }
        )
    }

    if (showJarvisHud) {
        TitanJarvisCommandCenter(
            initialTab = jarvisHudInitialTab,
            standaloneMode = true,
            onDismiss = { showJarvisHud = false }
        )
    }

    if (showAgentLab) {
        TitanPixelAgentLabScreen(
            onDismiss = { showAgentLab = false }
        )
    }

    if (show3DOrbs) {
        Titan3DOrbsScreen(
            onDismiss = { show3DOrbs = false }
        )
    }

    if (showTokenUsage) {
        TitanTokenUsageScreen(
            onDismiss = { showTokenUsage = false }
        )
    }

    if (showBroadcastStudio) {
        TitanBroadcastStudioScreen(
            onDismiss = { showBroadcastStudio = false }
        )
    }

    if (showPowerToolbox) {
        TitanPowerHubScreen(
            onOpenAppBuilder = {
                showPowerToolbox = false
                showAppBuilderStudio = true
            },
            onDismiss = { showPowerToolbox = false }
        )
    }

    if (showRightStudioHub) {
        TitanRightStudioHubSheet(
            onOpenAgentHub = { showAgentLab = true },
            onOpenNeuralBrain = { showTitanBrainStudio = true },
            onOpenChatAutomation = { jarvisHudInitialTab = 1; showJarvisHud = true },
            onOpenTitanOsHud = { jarvisHudInitialTab = 0; showJarvisHud = true },
            onOpenNotificationsHub = { jarvisHudInitialTab = 2; showJarvisHud = true },
            onOpenPermissionsHub = { jarvisHudInitialTab = 3; showJarvisHud = true },
            onOpen3DOrbs = { show3DOrbs = true },
            onOpenTokenUsage = { showTokenUsage = true },
            onOpenAppBuilder = { showAppBuilderStudio = true },
            onOpenBroadcastStudio = { showBroadcastStudio = true },
            onOpenProjectRefactor = { showProjectRefactorSheet = true },
            onOpenMakeVideo = { showMakeVideoStudio = true },
            onOpenVoices = { showVoiceEngine = true },
            onOpenFiles = { showFileExplorerSheet = true },
            onOpenMemoryVault = { showMemoryVault = true },
            onOpenDeveloperHub = { showDeveloperHubSheet = true },
            onOpenThemes = { showThemeSelector = true },
            onOpenSettings = { showExtraFeaturesSheet = true },
            onDismiss = { showRightStudioHub = false }
        )
    }

    if (showTitanBrainStudio) {
        Dialog(
            onDismissRequest = { showTitanBrainStudio = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            TitanBrainStudioScreen(onDismiss = { showTitanBrainStudio = false })
        }
    }

    if (showMakeVideoStudio) {
        Dialog(
            onDismissRequest = { showMakeVideoStudio = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            TitanVideoStudioScreen(
                defaultVoicePersona = selectedPersona,
                onDismiss = { showMakeVideoStudio = false }
            )
        }
    }

    if (isLiveActive && isLiveExpanded) {
        TitanLiveVoiceOverlay(
            isListening = isListening,
            isSpeaking = isSpeaking,
            isMuted = isMuted,
            isSpeakerOn = isSpeakerOn,
            audioLevel = audioLevel,
            liveSpokenText = liveSpokenText,
            liveResponseText = liveResponseText,
            activePersonaName = "${selectedPersona.name} • ${selectedPersona.characterTag}",
            activeModel = selectedModel,
            webSocketStatusLabel = "🟢 HTTP SSE Stream Live (Reliable)",
            onModelSelected = { model -> viewModel.selectModel(model) },
            onToggleMute = { viewModel.toggleMute() },
            onToggleSpeaker = { viewModel.toggleSpeaker() },
            onOpenVoicePicker = { showVoiceEngine = true },
            onTapToSpeak = { viewModel.restartLiveListening() },
            onSendLiveMessage = { text -> viewModel.sendLiveVoiceMessage(text) },
            onMinimizeToChat = { isLiveExpanded = false },
            onEndLiveClick = { isLiveExpanded = false; viewModel.stopLiveVoiceSession() }
        )
    }
}

@Composable
fun WelcomeView(
    userName: String,
    onBuildAppClick: () -> Unit,
    onCodeStudioClick: () -> Unit = {},
    onCookieVaultClick: () -> Unit = {},
    onVideoStudioClick: () -> Unit = {},
    onSwarmRoomClick: () -> Unit = {},
    onRefactorCodeClick: () -> Unit,
    onOpenApiHubClick: () -> Unit = {},
    onQuickActionClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cyanAccent = Color(0xFF06B6D4)
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Clean Rounded-Square Logo Badge (Obsidian IDE Style)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(82.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.titan_cyber_heart_logo),
                    contentDescription = "Titan IDE",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.size(58.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Sleek Cyan Engine Pill
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cyanAccent.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.40f))
        ) {
            Text(
                text = "TITAN AUTONOMOUS AI ENGINE",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                color = cyanAccent,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "TITAN AUTONOMOUS IDE",
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Build apps, run autonomous phone actions, and talk continuously in Bengali, Hindi or English.",
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(modifier = Modifier.height(26.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                CleanWelcomeCard(
                    title = "Deep Web Research",
                    icon = Icons.Default.Search,
                    accent = Color(0xFF06B6D4),
                    onClick = { onQuickActionClick("Search live web for latest tech news today") },
                    modifier = Modifier.weight(1f)
                )
                CleanWelcomeCard(
                    title = "Phone Agent",
                    icon = Icons.Default.SmartToy,
                    accent = Color(0xFF10B981),
                    onClick = { onQuickActionClick("Check battery status and device health") },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                CleanWelcomeCard(
                    title = "App Builder",
                    icon = Icons.Default.Code,
                    accent = Color(0xFF8B5CF6),
                    onClick = onBuildAppClick,
                    modifier = Modifier.weight(1f)
                )
                CleanWelcomeCard(
                    title = "Broadcast Studio",
                    icon = Icons.Default.RecordVoiceOver,
                    accent = Color(0xFFEC4899),
                    onClick = onVideoStudioClick,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CleanWelcomeCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.height(56.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}
