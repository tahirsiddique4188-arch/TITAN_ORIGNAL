package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assistant
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ModelInfo
import com.example.services.TitanFloatingBubbleService
import com.titan.ide.voice.TitanVoiceDiagnostics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtraFeaturesSettingsSheet(
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    selectedModel: ModelInfo,
    onOpenModelSelector: () -> Unit,
    onOpenCodeStudio: () -> Unit,
    onOpenBroadcastStudio: () -> Unit,
    onOpenAutomationDevice: () -> Unit,
    onOpenVoiceEngine: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onOpenApiKeyManager: () -> Unit,
    onNewChatClick: () -> Unit,
    isSearchGroundingEnabled: Boolean,
    onToggleSearchGrounding: () -> Unit,
    isWakeWordActive: Boolean = false,
    onToggleWakeWord: () -> Unit = {},
    onSetDefaultAssistant: () -> Unit = {},
    onOpenSwarmRoom: () -> Unit = {},
    onOpenFileExplorer: () -> Unit = {},
    onOpenProjectRefactor: () -> Unit = {},
    onOpenThemes: () -> Unit = {},
    onOpenNetworkShield: () -> Unit = {},
    onOpenVoiceSecurity: () -> Unit = {},
    onOpenAppBuilderStudio: () -> Unit = {},
    onOpenDeveloperHub: () -> Unit = {},
    onOpenVideoStudio: () -> Unit = {},
    wakeWordSensitivity: Float = 0.5f,
    onSensitivityChange: (Float) -> Unit = {},
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("titan_prefs", Context.MODE_PRIVATE) }

    var showLanguageAndNameSetup by remember { mutableStateOf(false) }
    var showVoiceLogsDialog by remember { mutableStateOf(false) }

    var reasoningBudget by remember {
        mutableStateOf(prefs.getString("reasoning_budget_level", "HIGH") ?: "HIGH")
    }
    var isDynamicIslandEnabled by remember {
        mutableStateOf(TitanFloatingBubbleService.isRunning)
    }

    val voiceLogs by TitanVoiceDiagnostics.diagnosticLogs.collectAsState()
    val livePublicIp by com.example.util.TitanNetworkManager.publicIp.collectAsState()
    val liveNetStatus by com.example.util.TitanNetworkManager.networkStatus.collectAsState()
    val isResettingIp by com.example.util.TitanNetworkManager.isRefreshingIp.collectAsState()
    val lastNetResetStatus by com.example.util.TitanNetworkManager.lastResetStatus.collectAsState()
    LaunchedEffect(Unit) {
        com.example.util.TitanNetworkManager.updateNetworkStatus(ctx)
        if (livePublicIp.contains("Tap") || livePublicIp.contains("Fetching")) {
            com.example.util.TitanNetworkManager.refreshPublicIp()
        }
    }
    val whisperStatus by TitanVoiceDiagnostics.statusMessage.collectAsState()

    val currentLangLabel = remember(showLanguageAndNameSetup) {
        com.example.voice.TitanAssistantConfig.getSelectedLanguage(ctx).displayName
    }
    val currentBotName = remember(showLanguageAndNameSetup) {
        com.example.voice.TitanAssistantConfig.getAssistantName(ctx)
    }

    val obsidianBg = MaterialTheme.colorScheme.background
    val cardBg = MaterialTheme.colorScheme.surface
    val cardBorder = MaterialTheme.colorScheme.outline
    val cyanAccent = Color(0xFF06B6D4)
    val emeraldAccent = Color(0xFF10B981)
    val violetAccent = Color(0xFFA855F7)

    if (showLanguageAndNameSetup) {
        Dialog(
            onDismissRequest = { showLanguageAndNameSetup = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            TitanOnboardingScreen(
                isEditMode = true,
                onCompleted = { showLanguageAndNameSetup = false }
            )
        }
    }

    if (showVoiceLogsDialog) {
        Dialog(
            onDismissRequest = { showVoiceLogsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .padding(16.dp),
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "VOICE DIAGNOSTICS LOG",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = cyanAccent
                            )
                            Text(
                                text = whisperStatus,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            TextButton(onClick = { TitanVoiceDiagnostics.clearLogs() }) {
                                Text("Clear", color = Color(0xFFEF4444), fontSize = 12.sp)
                            }
                            IconButton(onClick = { showVoiceLogsDialog = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    HorizontalDivider(color = cardBorder, modifier = Modifier.padding(vertical = 8.dp))

                    if (voiceLogs.isEmpty()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No voice logs yet.\nStart a Live Call to see live 0-MB Voice-Guard & Google Online STT logs.",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(voiceLogs.reversed()) { line ->
                                Text(
                                    text = line,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = obsidianBg,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: IDE SETTINGS + Close X
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = cyanAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "TITAN SETTINGS",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 1. Engine Status Card (Matches clean Obsidian Settings card)
                item {
                    Surface(
                        onClick = {
                            onDismiss()
                            onOpenModelSelector()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(emeraldAccent)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = selectedModel.name.uppercase(),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = cyanAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = emeraldAccent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, emeraldAccent.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = "UNLIMITED",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                        color = emeraldAccent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Unlimited code generation, autonomous phone control & 0-MB Hardware Voice-Guard + Google Online STT continuous call active.",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = cyanAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Engine Pipeline: Online & Active",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // 2. Reasoning & Thinking Budget Card (High 12k | Medium 6k | Low 2k | Off 0k)
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, violetAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Psychology,
                                        contentDescription = null,
                                        tint = violetAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "REASONING & THINKING BUDGET",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.5.sp,
                                        color = violetAccent
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = violetAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, violetAccent.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = reasoningBudget,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = violetAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Configure reasoning depth and thinking token allocation:",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val tiers = listOf(
                                Triple("HIGH", "High", "12k"),
                                Triple("MEDIUM", "Medium", "6k"),
                                Triple("LOW", "Low", "2k"),
                                Triple("OFF", "Off", "0k")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                tiers.forEach { (key, label, tokens) ->
                                    val selected = reasoningBudget == key
                                    Surface(
                                        onClick = {
                                            reasoningBudget = key
                                            prefs.edit().putString("reasoning_budget_level", key).apply()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) violetAccent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) violetAccent else cardBorder
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) violetAccent else MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = tokens,
                                                fontSize = 11.sp,
                                                color = if (selected) violetAccent.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                                // 2B. Reset IP & Network Card (Non-Root OkHttp + DNS + Socket Cache Flush, Zero Airplane Mode)
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Router,
                                        contentDescription = null,
                                        tint = cyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "RESET IP & NETWORK",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                        color = cyanAccent
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = emeraldAccent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, emeraldAccent.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = livePublicIp,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = emeraldAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Text(
                                text = "$liveNetStatus • $lastNetResetStatus",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )

                            Button(
                                onClick = {
                                    com.example.util.TitanNetworkManager.resetIpAndNetwork(ctx) { freshIp ->
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            Toast.makeText(ctx, "Network flushed • Public IP: $freshIp", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = !isResettingIp,
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cyanAccent,
                                    contentColor = Color(0xFF041018),
                                    disabledContainerColor = cyanAccent.copy(alpha = 0.35f),
                                    disabledContentColor = Color(0xFF041018)
                                ),
                                modifier = Modifier.fillMaxWidth().height(42.dp)
                            ) {
                                if (isResettingIp) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF041018)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Flushing Sockets & Refreshing IP...", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reset IP & Network", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // 3. Voice Diagnostics & Error Logs (with View Logs button)
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "VOICE DIAGNOSTICS & LOGS",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Inspect live 0-MB Voice-Guard & Google Online STT logs",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                onClick = { showVoiceLogsDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF1E3A8A).copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = "View Logs",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF60A5FA),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }

                // 4. Dynamic Island Top Capsule Toggle
                item {
                    ObsidianToggleCard(
                        title = "DYNAMIC ISLAND TOP CAPSULE",
                        subtitle = "Floating futuristic top capsule overlay with quick access",
                        checked = isDynamicIslandEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) {
                                    Toast.makeText(ctx, "Allow overlay permission for Dynamic Island", Toast.LENGTH_SHORT).show()
                                    val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                    ctx.startActivity(i)
                                } else {
                                    val i = Intent(ctx, TitanFloatingBubbleService::class.java)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
                                    isDynamicIslandEnabled = true
                                }
                            } else {
                                ctx.stopService(Intent(ctx, TitanFloatingBubbleService::class.java))
                                isDynamicIslandEnabled = false
                            }
                        }
                    )
                }

                // 5. Background Assistant Service Toggle
                item {
                    ObsidianToggleCard(
                        title = "BACKGROUND ASSISTANT SERVICE",
                        subtitle = "Keep $currentBotName active in background when Titan is minimized",
                        checked = isWakeWordActive,
                        onCheckedChange = { onToggleWakeWord() }
                    )
                }

                // 6. Live Web Search Toggle
                item {
                    ObsidianToggleCard(
                        title = "LIVE WEB SEARCH",
                        subtitle = "Automatic real-time web grounding for news, prices & facts",
                        checked = isSearchGroundingEnabled,
                        onCheckedChange = { onToggleSearchGrounding() }
                    )
                }

                // 7. Compact Quick Settings Rows
                item {
                    ObsidianActionRow(
                        title = "Language & Assistant ($currentLangLabel • $currentBotName)",
                        actionText = "EDIT",
                        icon = Icons.Default.Language,
                        tint = emeraldAccent,
                        onClick = { showLanguageAndNameSetup = true }
                    )
                }

                item {
                    ObsidianActionRow(
                        title = "Themes & Appearance",
                        actionText = "CHANGE",
                        icon = Icons.Default.Palette,
                        tint = cyanAccent,
                        onClick = {
                            onDismiss()
                            onOpenThemes()
                        }
                    )
                }

                item {
                    ObsidianActionRow(
                        title = "Memory Vault",
                        actionText = "OPEN",
                        icon = Icons.Default.Storage,
                        tint = violetAccent,
                        onClick = {
                            onDismiss()
                            onOpenMemoryVault()
                        }
                    )
                }

                item {
                    ObsidianActionRow(
                        title = "Default Phone Assistant",
                        actionText = "SET",
                        icon = Icons.Default.Assistant,
                        tint = Color(0xFF38BDF8),
                        onClick = { onSetDefaultAssistant() }
                    )
                }

                item {
                    ObsidianActionRow(
                        title = "App Update (v${com.example.BuildConfig.VERSION_NAME})",
                        actionText = "CHECK",
                        icon = Icons.Default.SystemUpdate,
                        tint = emeraldAccent,
                        onClick = {
                            onDismiss()
                            com.titan.ide.update.TitanInAppUpdater.checkForUpdates(ctx, manual = true)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ObsidianToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun ObsidianActionRow(
    title: String,
    actionText: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = actionText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                color = tint
            )
        }
    }
}
