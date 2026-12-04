package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titan.ide.swarm.PixelAgentState
import com.titan.ide.swarm.TitanPixelAgentLabManager
import com.titan.ide.voice.LiveVoiceState
import com.titan.ide.voice.TitanLiveSessionManager

@Composable
fun TitanDynamicIslandBar(
    onOpenAgentHub: () -> Unit,
    onToggleLiveVoice: () -> Unit,
    onOpen3DOrbs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liveState by TitanLiveSessionManager.globalSessionState.collectAsState()
    val agents by TitanPixelAgentLabManager.agents.collectAsState()
    val activeBanner by TitanPixelAgentLabManager.activeBanner.collectAsState()

    var expanded by remember { mutableStateOf(false) }

    val workingAgents = agents.filter { it.state == PixelAgentState.WORKING }
    val improvingAgents = agents.filter { it.state == PixelAgentState.SELF_IMPROVING }

    val eyeGlow = when {
        liveState == LiveVoiceState.LISTENING -> Color(0xFF10B981)
        liveState == LiveVoiceState.AI_SPEAKING -> Color(0xFF38BDF8)
        liveState == LiveVoiceState.AI_THINKING -> Color(0xFFA855F7)
        workingAgents.isNotEmpty() -> Color(0xFF06B6D4)
        improvingAgents.isNotEmpty() -> Color(0xFFF59E0B)
        else -> Color(0xFF60A5FA)
    }

    val statusLabel = when {
        liveState == LiveVoiceState.LISTENING -> "Listening..."
        liveState == LiveVoiceState.AI_SPEAKING -> "Speaking"
        liveState == LiveVoiceState.AI_THINKING -> "Thinking..."
        activeBanner.isNotBlank() -> activeBanner
        improvingAgents.isNotEmpty() -> "Lab upgrading"
        else -> "Titan Ready"
    }

    val infinite = rememberInfiniteTransition(label = "island_eyes")
    val blinkPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )
    val lookPhase by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "look"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(if (expanded) 24.dp else 999.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, eyeGlow.copy(alpha = 0.55f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .animateContentSize()
                .clickable { expanded = !expanded }
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = if (expanded) 16.dp else 14.dp,
                    vertical = if (expanded) 12.dp else 7.dp
                ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Cute Animated Expressive Eyes
                    Canvas(modifier = Modifier.size(width = 40.dp, height = 18.dp)) {
                        val isBlinking = blinkPhase > 0.93f
                        val eyeH = if (isBlinking) size.height * 0.18f else size.height * 0.78f
                        val eyeY = (size.height - eyeH) / 2f
                        val eyeW = size.width * 0.34f
                        val gazeShift = lookPhase * 2.2f

                        // Left cute eye
                        drawRoundRect(
                            color = eyeGlow,
                            topLeft = Offset(3f + gazeShift, eyeY),
                            size = Size(eyeW, eyeH),
                            cornerRadius = CornerRadius(eyeH / 2f, eyeH / 2f)
                        )
                        // Right cute eye
                        drawRoundRect(
                            color = eyeGlow,
                            topLeft = Offset(size.width - eyeW - 3f + gazeShift, eyeY),
                            size = Size(eyeW, eyeH),
                            cornerRadius = CornerRadius(eyeH / 2f, eyeH / 2f)
                        )
                        // Cute white specular sparkle dots when eyes open
                        if (!isBlinking) {
                            drawCircle(
                                color = Color.White,
                                radius = 2.1f,
                                center = Offset(3f + gazeShift + eyeW * 0.32f, eyeY + eyeH * 0.32f)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 2.1f,
                                center = Offset(size.width - eyeW - 3f + gazeShift + eyeW * 0.32f, eyeY + eyeH * 0.32f)
                            )
                        }
                    }

                    Text(
                        text = statusLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF8FAFC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp)
                    )

                    if (workingAgents.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981))
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Row(
                        modifier = Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IslandPillButton(
                            label = if (liveState != LiveVoiceState.IDLE) "Live ON" else "Live",
                            icon = Icons.Default.GraphicEq,
                            tint = Color(0xFF10B981),
                            onClick = {
                                expanded = false
                                onToggleLiveVoice()
                            }
                        )
                        IslandPillButton(
                            label = "Agent Hub",
                            icon = Icons.Default.AutoAwesome,
                            tint = Color(0xFF38BDF8),
                            onClick = {
                                expanded = false
                                onOpenAgentHub()
                            }
                        )
                        IslandPillButton(
                            label = "3D Orb",
                            icon = Icons.Default.SmartToy,
                            tint = Color(0xFFA855F7),
                            onClick = {
                                expanded = false
                                onOpen3DOrbs()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IslandPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}
