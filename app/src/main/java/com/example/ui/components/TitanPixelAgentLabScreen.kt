package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.titan.ide.swarm.PixelAgentState
import com.titan.ide.swarm.PixelLabAgent
import com.titan.ide.swarm.TitanPixelAgentLabManager

@Composable
fun TitanPixelAgentLabScreen(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val agents by TitanPixelAgentLabManager.agents.collectAsState()
    val logs by TitanPixelAgentLabManager.activityLog.collectAsState()
    val upgradeCount by TitanPixelAgentLabManager.selfImprovementsCount.collectAsState()

    var selectedAgent by remember { mutableStateOf<PixelLabAgent?>(null) }
    var quickTopic by remember { mutableStateOf("") }
    var showQuickPromptMode by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        TitanPixelAgentLabManager.startAutonomousLabLoop(context)
    }

    val bgColor = Color(0xFFF8FAFC)
    val cardBg = Color(0xFFFFFFFF)
    val borderColor = Color(0xFFE2E8F0)
    val textPrimary = Color(0xFF0F172A)
    val textSecondary = Color(0xFF475569)

    val workingCount = agents.count { it.state == PixelAgentState.WORKING }
    val upgradingCount = agents.count { it.state == PixelAgentState.SELF_IMPROVING }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bgColor,
            contentColor = textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                // Clean Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF2563EB).copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = Color(0xFF2563EB),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "AGENT HUB",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = textPrimary
                            )
                            Text(
                                text = "10 AI Labs • $workingCount Active • $upgradeCount Upgrades",
                                fontSize = 11.sp,
                                color = textSecondary
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            TitanPixelAgentLabManager.triggerManualUpgradeCycle(context)
                            Toast.makeText(context, "Swarm self-upgrade triggered", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Upgrade", tint = Color(0xFF10B981))
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = textSecondary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Quick Dispatch Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LabActionChip(
                        label = "Audio Story",
                        icon = Icons.Default.GraphicEq,
                        accent = Color(0xFF06B6D4),
                        modifier = Modifier.weight(1f),
                        onClick = { showQuickPromptMode = "AUDIO" }
                    )
                    LabActionChip(
                        label = "Video Story",
                        icon = Icons.Default.Movie,
                        accent = Color(0xFFEC4899),
                        modifier = Modifier.weight(1f),
                        onClick = { showQuickPromptMode = "VIDEO" }
                    )
                    LabActionChip(
                        label = if (upgradingCount > 0) "Upgrading" else "Boost Lab",
                        icon = Icons.Default.AutoAwesome,
                        accent = Color(0xFF7C3AED),
                        modifier = Modifier.weight(1f),
                        onClick = { TitanPixelAgentLabManager.triggerManualUpgradeCycle(context) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 10 Pixel-Art Rooms Grid (2 columns x 5 rows)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 10.dp)
                ) {
                    items(agents, key = { it.id }) { agent ->
                        PixelAgentRoomCard(
                            agent = agent,
                            cardBg = cardBg,
                            borderColor = borderColor,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { selectedAgent = agent }
                        )
                    }
                }

                // Live Swarm Ticker Strip
                if (logs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(logs.take(8)) { entry ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, Color(entry.accentHex).copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(entry.accentHex))
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${entry.agentName}: ${entry.summary}",
                                        fontSize = 11.sp,
                                        color = textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Quick Audio/Video Story Dispatch Dialog
    if (showQuickPromptMode != null) {
        val isVideo = showQuickPromptMode == "VIDEO"
        AlertDialog(
            onDismissRequest = { showQuickPromptMode = null },
            containerColor = Color.White,
            titleContentColor = textPrimary,
            textContentColor = textSecondary,
            title = {
                Text(
                    text = if (isVideo) "Video Story" else "Audio Story",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = quickTopic,
                    onValueChange = { quickTopic = it },
                    placeholder = { Text("Story title or topic") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val t = quickTopic.trim().ifBlank { "A Magical Journey" }
                        showQuickPromptMode = null
                        quickTopic = ""
                        if (isVideo) {
                            TitanPixelAgentLabManager.dispatchVideoStory(context, t) { msg, _ ->
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            TitanPixelAgentLabManager.dispatchAudioStory(context, t) { msg, filePath ->
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (!filePath.isNullOrBlank()) {
                                        com.titan.ide.agent.TitanBroadcastAutopilot.playAudioFile(filePath)
                                    }
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) {
                    Text("Start", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickPromptMode = null }) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }

    // Individual Agent Room Inspector
    selectedAgent?.let { agent ->
        AlertDialog(
            onDismissRequest = { selectedAgent = null },
            containerColor = Color.White,
            titleContentColor = textPrimary,
            textContentColor = textSecondary,
            title = {
                Text("${agent.name} • ${agent.roomLabel}", fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Role: ${agent.role}", color = textPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Status: ${agent.state.name}", color = Color(agent.accentHex), fontWeight = FontWeight.Bold)
                    Text("Task: ${agent.currentTask}", color = textSecondary)
                    Text("Level ${agent.level} • ${agent.tasksCompleted} runs", color = textSecondary, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedAgent = null }) {
                    Text("Close", color = Color(0xFF2563EB))
                }
            }
        )
    }
}

@Composable
private fun LabActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PixelAgentRoomCard(
    agent: PixelLabAgent,
    cardBg: Color,
    borderColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onClick: () -> Unit
) {
    val accent = Color(agent.accentHex)
    val isActive = agent.state == PixelAgentState.WORKING || agent.state == PixelAgentState.SELF_IMPROVING
    val infinite = rememberInfiniteTransition(label = "pixel_${agent.id}")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 650 else 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_${agent.id}"
    )

    val statusColor = when (agent.state) {
        PixelAgentState.WORKING -> Color(0xFF10B981)
        PixelAgentState.SELF_IMPROVING -> Color(0xFFF59E0B)
        PixelAgentState.COMPLETED -> Color(0xFF2563EB)
        PixelAgentState.IDLE -> Color(0xFF94A3B8)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) accent else borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = agent.roomLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = accent
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "LV.${agent.level}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Pixel-Art Room + Desk + Glowing PC + Animated Pixel Avatar Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF1F5F9))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val px = size.width / 24f
                    val py = size.height / 14f

                    // Back wall & subtle floor tiles
                    drawRect(Color(0xFFE2E8F0), Offset(0f, 0f), Size(size.width, py * 8.5f))
                    drawRect(Color(0xFFF8FAFC), Offset(0f, py * 8.5f), Size(size.width, py * 5.5f))
                    // Accent wall banner
                    drawRect(accent.copy(alpha = 0.22f), Offset(px * 1.5f, py * 1.5f), Size(px * 6f, py * 3f))
                    drawRect(accent, Offset(px * 2.2f, py * 2.2f), Size(px * 4.6f, py * 0.7f))

                    // Pixel Desk
                    drawRect(Color(0xFF94A3B8), Offset(px * 11f, py * 8f), Size(px * 11f, py * 1.3f))
                    drawRect(Color(0xFF64748B), Offset(px * 12f, py * 9.3f), Size(px * 1.1f, py * 3.5f))
                    drawRect(Color(0xFF64748B), Offset(px * 20f, py * 9.3f), Size(px * 1.1f, py * 3.5f))

                    // Pixel PC Monitor + Glowing Screen
                    drawRect(Color(0xFF1E293B), Offset(px * 14f, py * 3.2f), Size(px * 6.5f, py * 4.2f))
                    drawRect(Color(0xFF334155), Offset(px * 16.5f, py * 7.4f), Size(px * 1.6f, py * 0.7f))
                    val screenGlow = if (isActive) accent.copy(alpha = 0.55f + 0.4f * pulse) else Color(0xFF38BDF8).copy(alpha = 0.35f)
                    drawRect(screenGlow, Offset(px * 14.6f, py * 3.8f), Size(px * 5.3f, py * 3f))
                    // Animated code lines on PC screen
                    val lineLen = if (isActive) (1.8f + 2.4f * pulse) else 2.2f
                    drawRect(Color.White, Offset(px * 15.1f, py * 4.4f), Size(px * lineLen, py * 0.45f))
                    drawRect(Color.White.copy(alpha = 0.8f), Offset(px * 15.1f, py * 5.3f), Size(px * (4.0f - lineLen * 0.4f), py * 0.45f))

                    // Pixel-Art Agent Character (bobbing slightly when active)
                    val bob = if (isActive) (pulse * py * 0.55f) else 0f
                    val ax = px * 6.2f
                    val ay = py * 4.4f - bob
                    // Hair
                    drawRect(Color(agent.hairHex), Offset(ax, ay), Size(px * 3.2f, py * 1.2f))
                    // Face
                    drawRect(Color(0xFFFDE68A), Offset(ax + px * 0.3f, ay + py * 1.2f), Size(px * 2.6f, py * 2.1f))
                    // Eyes (blink occasionally)
                    if (pulse < 0.92f) {
                        drawRect(Color(0xFF0F172A), Offset(ax + px * 0.8f, ay + py * 1.9f), Size(px * 0.45f, py * 0.55f))
                        drawRect(Color(0xFF0F172A), Offset(ax + px * 1.9f, ay + py * 1.9f), Size(px * 0.45f, py * 0.55f))
                    }
                    // Shirt / Torso
                    drawRect(Color(agent.shirtHex), Offset(ax - px * 0.2f, ay + py * 3.3f), Size(px * 3.6f, py * 3.0f))
                    // Typing arm reaching toward PC desk
                    val armOffset = if (isActive && pulse > 0.5f) py * 0.35f else 0f
                    drawRect(Color(0xFFFDE68A), Offset(ax + px * 3.4f, ay + py * 4.0f - armOffset), Size(px * 2.0f, py * 0.8f))
                    // Legs
                    drawRect(Color(0xFF1E293B), Offset(ax + px * 0.2f, ay + py * 6.3f), Size(px * 1.1f, py * 2.2f))
                    drawRect(Color(0xFF1E293B), Offset(ax + px * 1.9f, ay + py * 6.3f), Size(px * 1.1f, py * 2.2f))
                }
            }

            Spacer(modifier = Modifier.height(7.dp))

            Text(
                text = agent.name,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isActive) agent.currentTask else agent.role,
                fontSize = 11.sp,
                color = if (isActive) accent else textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
