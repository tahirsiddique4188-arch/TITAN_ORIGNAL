package com.example.ui.components

import android.graphics.SurfaceTexture
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.GroundingSource
import com.example.data.model.ModelInfo
import com.titan.ide.brain.TitanBrainMemoryEngine
import com.titan.ide.brain.TitanCharacterMode
import com.titan.ide.brain.TitanCharacterModeManager
import com.titan.ide.brain.TitanSkillsAndTasksManager
import com.titan.ide.network.TitanWebSearchGrounding
import com.titan.ide.vision.TitanLiveCameraVisionEngine
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * TitanLiveVoiceOverlay v27.0 — Archer-Class Zero-Key Jarvis Cyber HUD
 *
 * - Top Action Pills: LIVE CAMERA (+ SWITCH Front/Back), CHAT (minimize), SHARE SCREEN
 * - Split Dual Live Transcript Box: TITAN (left) | YOU (right)
 * - Neon Circuit-Wired Left Nodes (MEMORY, SKILLS, SOUL, VOICE) -> 3D Particle Voice Orb
 * - Bottom 2-Column Live Dashboard: TODAY HEADLINES + TODAY TASKS
 */
@Composable
fun TitanLiveVoiceOverlay(
    isListening: Boolean,
    isSpeaking: Boolean,
    isMuted: Boolean,
    isSpeakerOn: Boolean,
    audioLevel: Float,
    liveSpokenText: String,
    liveResponseText: String,
    activePersonaName: String = "Nabanita",
    activeModel: ModelInfo,
    webSocketStatusLabel: String = "Live Call",
    onModelSelected: (ModelInfo) -> Unit = {},
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onOpenVoicePicker: () -> Unit = {},
    onTapToSpeak: () -> Unit = {},
    onSendLiveMessage: (String) -> Unit = {},
    onMinimizeToChat: () -> Unit = {},
    onEndLiveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val isCameraActive by TitanLiveCameraVisionEngine.isCameraActive.collectAsState()
    val isFrontCamera by TitanLiveCameraVisionEngine.isFrontCamera.collectAsState()
    val isScreenShareActive by TitanLiveCameraVisionEngine.isScreenShareActive.collectAsState()
    val skills by TitanSkillsAndTasksManager.skills.collectAsState()
    val tasks by TitanSkillsAndTasksManager.tasks.collectAsState()

    var headlines by remember { mutableStateOf<List<GroundingSource>>(emptyList()) }
    var loadingHeadlines by remember { mutableStateOf(true) }

    var showSkillsDialog by remember { mutableStateOf(false) }
    var showSoulDialog by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showAddTaskDialog by remember { mutableStateOf(false) }

    var callSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        TitanSkillsAndTasksManager.ensureLoaded(context)
        while (true) {
            delay(1000L)
            callSeconds++
        }
    }
    LaunchedEffect(Unit) {
        loadingHeadlines = true
        headlines = try {
            TitanWebSearchGrounding.search("latest AI technology news today", maxResults = 4)
        } catch (_: Exception) { emptyList() }
        loadingHeadlines = false
    }
    DisposableEffect(Unit) {
        onDispose {
            TitanLiveCameraVisionEngine.detachPreviewSurface()
        }
    }

    val timerFormatted = remember(callSeconds) {
        val mins = (callSeconds % 3600) / 60
        val secs = callSeconds % 60
        String.format("%02d:%02d", mins, secs)
    }

    androidx.activity.compose.BackHandler {
        TitanLiveCameraVisionEngine.stopLiveCamera()
        onEndLiveClick()
    }

    val obsidianBg = Color(0xFFF8FAFC)
    val cardBg = Color(0xFFFFFFFF)
    val borderCol = Color(0xFFE2E8F0)
    val cyan = Color(0xFF2563EB)
    val emerald = Color(0xFF059669)
    val violet = Color(0xFF7C3AED)
    val amber = Color(0xFFF59E0B)

    val inf = rememberInfiniteTransition(label = "JarvisHudOrb")
    val orbAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "OrbRot"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "OrbPulse"
    )
    val liveScale = when {
        isSpeaking -> pulse * 1.04f
        isListening -> (1.0f + audioLevel * 0.14f).coerceIn(0.98f, 1.15f)
        else -> 1.0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(obsidianBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. TOP CYBER HEADER
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isSpeaking) cyan else emerald)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "TITAN JARVIS HUD",
                        color = Color(0xFF0F172A),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = emerald.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "LIVE • $timerFormatted",
                            color = emerald,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier
                            .size(32.dp)
                            .clickable { onOpenVoicePicker() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Settings, contentDescription = "Voice", tint = cyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // 2. TOP 3 ARCHER-STYLE ACTION PILLS: LIVE CAMERA | CHAT | SHARE SCREEN
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudTopPill(
                    label = if (isCameraActive) "STOP CAM" else "LIVE CAMERA",
                    icon = if (isCameraActive) Icons.Default.VideocamOff else Icons.Default.Videocam,
                    active = isCameraActive,
                    accent = emerald,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isCameraActive) {
                            TitanLiveCameraVisionEngine.stopLiveCamera()
                        } else {
                            val ok = TitanLiveCameraVisionEngine.startLiveCamera(context, isFrontCamera)
                            if (!ok) Toast.makeText(context, "Camera permission required", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                HudTopPill(
                    label = if (isCameraActive) "SWITCH" else "CHAT",
                    icon = if (isCameraActive) Icons.Default.Cameraswitch else Icons.Default.Chat,
                    active = false,
                    accent = cyan,
                    modifier = Modifier.weight(0.85f),
                    onClick = {
                        if (isCameraActive) {
                            TitanLiveCameraVisionEngine.switchCamera(context)
                        } else {
                            onMinimizeToChat()
                        }
                    }
                )
                HudTopPill(
                    label = if (isScreenShareActive) "SCREEN ON" else "SHARE SCREEN",
                    icon = Icons.Default.ScreenShare,
                    active = isScreenShareActive,
                    accent = violet,
                    modifier = Modifier.weight(1.05f),
                    onClick = {
                        val nowOn = TitanLiveCameraVisionEngine.toggleScreenShare()
                        Toast.makeText(
                            context,
                            if (nowOn) "Live Screen Vision ON" else "Live Screen Vision OFF",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }

            // LIVE CAMERA PREVIEW STRIP (appears seamlessly when LIVE CAMERA is ON!)
            if (isCameraActive) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black,
                    border = BorderStroke(1.2.dp, emerald.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                            TitanLiveCameraVisionEngine.attachPreviewTexture(ctx, st)
                                        }
                                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                            TitanLiveCameraVisionEngine.detachPreviewSurface()
                                            return true
                                        }
                                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xBB070B12),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = if (isFrontCamera) "FRONT VISION LIVE" else "REAR VISION LIVE",
                                color = emerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // 3. DUAL SPLIT LIVE TRANSCRIPT CARD (TITAN | YOU)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBg,
                border = BorderStroke(1.dp, borderCol),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCameraActive) 86.dp else 104.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                    Text(
                        text = "TRANSCRIPT",
                        color = Color(0xFF64748B),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Text("TITAN", color = cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = liveResponseText.ifBlank { "Listening ready..." },
                                color = Color(0xFF1E293B),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(borderCol))
                        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Text("YOU", color = emerald, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = liveSpokenText.ifBlank { "Speak naturally..." },
                                color = Color(0xFF0F172A),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 4. CENTERPIECE: CIRCUIT-WIRED MODULE NODES (LEFT) + 3D PARTICLE VOICE ORB (RIGHT)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // Glowing neon circuit wires connecting left pills to right orb
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val leftX = w * 0.37f
                    val orbCenterX = w * 0.70f
                    val orbCenterY = h * 0.44f
                    val wireColors = listOf(cyan, amber, emerald, violet)
                    val yFracs = listOf(0.14f, 0.36f, 0.58f, 0.80f)
                    yFracs.forEachIndexed { idx, yf ->
                        val sy = h * yf
                        val midX = w * 0.49f
                        val path = Path().apply {
                            moveTo(leftX, sy)
                            lineTo(midX, sy)
                            lineTo(orbCenterX - w * 0.12f, orbCenterY)
                        }
                        drawPath(
                            path = path,
                            color = wireColors[idx].copy(alpha = 0.48f),
                            style = Stroke(width = 2.2f, cap = StrokeCap.Round)
                        )
                        drawCircle(color = wireColors[idx], radius = 4f, center = Offset(leftX, sy))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left 4 Circuit-Connected Pills
                    Column(
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        HudCircuitNode("MEMORY", Icons.Default.Psychology, cyan) { showMemoryDialog = true }
                        HudCircuitNode("SKILLS (${skills.count { it.enabled }})", Icons.Default.AutoAwesome, amber) { showSkillsDialog = true }
                        HudCircuitNode("SOUL", Icons.Default.Face, emerald) { showSoulDialog = true }
                        HudCircuitNode("VOICE", Icons.Default.GraphicEq, violet) { onOpenVoicePicker() }
                    }

                    // Right Glowing 3D Particle Voice Orb + Compact Call Controls
                    Column(
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(152.dp)
                                .scale(liveScale)
                                .clickable { onTapToSpeak() }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val r = size.minDimension * 0.44f
                                // Outer aura
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            (if (isSpeaking) cyan else emerald).copy(alpha = 0.34f),
                                            violet.copy(alpha = 0.14f),
                                            Color.Transparent
                                        ),
                                        center = Offset(cx, cy),
                                        radius = r * 1.18f
                                    ),
                                    radius = r * 1.18f
                                )
                                // Outer & inner orbital rings
                                drawCircle(
                                    color = (if (isSpeaking) cyan else emerald).copy(alpha = 0.65f),
                                    radius = r * 0.92f,
                                    style = Stroke(width = 2.5f)
                                )
                                drawCircle(
                                    color = violet.copy(alpha = 0.45f),
                                    radius = r * 0.72f,
                                    style = Stroke(width = 1.6f)
                                )
                                // 3D rotating particle constellation
                                val radBase = orbAngle * (PI / 180.0)
                                for (i in 0 until 36) {
                                    val theta = radBase + (i * 0.48)
                                    val phi = (i % 6) * 0.52 + radBase * 0.4
                                    val px = cx + (r * 0.74f * cos(theta) * sin(phi)).toFloat()
                                    val py = cy + (r * 0.74f * sin(theta)).toFloat()
                                    val pColor = when (i % 3) {
                                        0 -> cyan
                                        1 -> emerald
                                        else -> violet
                                    }
                                    drawCircle(
                                        color = pColor.copy(alpha = 0.85f),
                                        radius = if (i % 4 == 0) 3.6f else 2.2f,
                                        center = Offset(px, py)
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = when {
                                        isMuted -> "MUTED"
                                        isSpeaking -> "SPEAKING"
                                        isListening -> "LISTENING"
                                        else -> "STANDBY"
                                    },
                                    color = Color(0xFF0F172A),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.2.sp
                                )
                                Text(
                                    text = activePersonaName.substringBefore("•").trim(),
                                    color = cyan,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        // Symmetrical Compact Controls: Mute | STOP | Speaker
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isMuted) Color(0xFFFEE2E2) else cardBg,
                                border = BorderStroke(1.dp, if (isMuted) Color(0xFFEF4444) else borderCol),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable { onToggleMute() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                        contentDescription = "Mute",
                                        tint = if (isMuted) Color.White else cyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xFFEF4444),
                                border = BorderStroke(1.dp, Color(0xFFEF4444)),
                                modifier = Modifier
                                    .height(38.dp)
                                    .clickable {
                                        TitanLiveCameraVisionEngine.stopLiveCamera()
                                                                        onEndLiveClick()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.CallEnd, contentDescription = "Stop", tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("STOP", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (isSpeakerOn) Color(0xFFDBEAFE) else cardBg,
                                border = BorderStroke(1.dp, if (isSpeakerOn) cyan else borderCol),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable { onToggleSpeaker() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                        contentDescription = "Speaker",
                                        tint = if (isSpeakerOn) cyan else Color(0xFF94A3B8),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. BOTTOM 2-COLUMN LIVE DASHBOARD: TODAY HEADLINES | TODAY TASKS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Left Card: TODAY HEADLINES
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                        Text(
                            text = "TODAY HEADLINES",
                            color = cyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(Modifier.height(5.dp))
                        if (loadingHeadlines) {
                            Text("Fetching live news...", color = Color(0xFF64748B), fontSize = 11.sp)
                        } else if (headlines.isEmpty()) {
                            Text(
                                text = "Tap to ask today's AI news",
                                color = Color(0xFF475569),
                                fontSize = 11.sp,
                                modifier = Modifier.clickable { onSendLiveMessage("আজকের লেটেস্ট AI ও টেক নিউজ বলো") }
                            )
                        } else {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                headlines.take(3).forEach { item ->
                                    Text(
                                        text = "• ${item.title}",
                                        color = Color(0xFF1E293B),
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable {
                                            onSendLiveMessage("এই খবরটা সংক্ষেপে বলো: ${item.title}")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Right Card: TODAY TASKS
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TODAY TASKS (${tasks.count { !it.done }})",
                                color = emerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = "+ ADD",
                                color = cyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { showAddTaskDialog = true }
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        if (tasks.isEmpty()) {
                            Text(
                                text = "Say 'Add task...' or tap + ADD",
                                color = Color(0xFF64748B),
                                fontSize = 11.sp
                            )
                        } else {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                tasks.take(4).forEach { task ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { TitanSkillsAndTasksManager.toggleTaskDone(context, task.id) }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        task.done -> Color(0xFF475569)
                                                        task.priority == "HIGH" -> Color(0xFFEF4444)
                                                        else -> emerald
                                                    }
                                                )
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = task.title,
                                            color = if (task.done) Color(0xFF64748B) else Color(0xFFE2E8F0),
                                            fontSize = 11.sp,
                                            textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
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
    }

    // ================= CUSTOM SKILLS DIALOG =================
    if (showSkillsDialog) {
        var newSkillTitle by remember { mutableStateOf("") }
        var newSkillRule by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSkillsDialog = false },
            containerColor = cardBg,
            title = { Text("Custom AI Skills", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newSkillTitle,
                        onValueChange = { newSkillTitle = it },
                        placeholder = { Text("Skill name (e.g. Morning Brief)", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newSkillRule,
                        onValueChange = { newSkillRule = it },
                        placeholder = { Text("Exact instruction for Titan...", fontSize = 12.sp) },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (newSkillTitle.isNotBlank() && newSkillRule.isNotBlank()) {
                                TitanSkillsAndTasksManager.addSkill(context, newSkillTitle, newSkillRule)
                                newSkillTitle = ""
                                newSkillRule = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add Custom Skill") }

                    LazyColumn(modifier = Modifier.heightIn(max = 190.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(skills, key = { it.id }) { sk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sk.title, color = Color(0xFF0F172A), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(sk.instruction, color = Color(0xFF475569), fontSize = 10.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Switch(
                                    checked = sk.enabled,
                                    onCheckedChange = { TitanSkillsAndTasksManager.toggleSkill(context, sk.id) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSkillsDialog = false }) { Text("Done", color = cyan) } }
        )
    }

    // ================= SOUL / PERSONA SWITCHER DIALOG =================
    if (showSoulDialog) {
        val activeMode = remember(showSoulDialog) { TitanCharacterModeManager.getActiveMode(context) }
        AlertDialog(
            onDismissRequest = { showSoulDialog = false },
            containerColor = cardBg,
            title = { Text("Soul & Character Mode", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TitanCharacterMode.values().forEach { mode ->
                        val selected = mode == activeMode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) cyan.copy(alpha = 0.2f) else obsidianBg,
                            border = BorderStroke(1.dp, if (selected) cyan else borderCol),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    TitanCharacterModeManager.selectMode(context, mode, alsoSwitchVoice = true)
                                    Toast.makeText(context, "Soul switched: ${mode.displayName}", Toast.LENGTH_SHORT).show()
                                    showSoulDialog = false
                                }
                        ) {
                            Text(
                                text = mode.displayName,
                                color = if (selected) cyan else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSoulDialog = false }) { Text("Close", color = cyan) } }
        )
    }

    // ================= MEMORY VAULT DIALOG =================
    if (showMemoryDialog) {
        var newMem by remember { mutableStateOf("") }
        var facts by remember { mutableStateOf(TitanBrainMemoryEngine.getAllFacts(context)) }
        AlertDialog(
            onDismissRequest = { showMemoryDialog = false },
            containerColor = cardBg,
            title = { Text("Titan Memory (${facts.size})", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newMem,
                            onValueChange = { newMem = it },
                            placeholder = { Text("Save new memory...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            if (newMem.isNotBlank()) {
                                TitanBrainMemoryEngine.saveFact(context, newMem.trim(), "user")
                                facts = TitanBrainMemoryEngine.getAllFacts(context)
                                newMem = ""
                            }
                        }) { Text("Save") }
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 190.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(facts.size) { idx ->
                            Text("• ${facts[idx].fact}", color = Color(0xFF1E293B), fontSize = 11.5.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMemoryDialog = false }) { Text("Close", color = cyan) } }
        )
    }

    // ================= ADD TODAY TASK DIALOG =================
    if (showAddTaskDialog) {
        var taskTitle by remember { mutableStateOf("") }
        var highPrio by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddTaskDialog = false },
            containerColor = cardBg,
            title = { Text("Add Today Task", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = taskTitle,
                        onValueChange = { taskTitle = it },
                        placeholder = { Text("e.g. Finish video upload at 8 PM", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = highPrio, onCheckedChange = { highPrio = it })
                        Text("High Priority", color = Color(0xFF0F172A), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (taskTitle.isNotBlank()) {
                        TitanSkillsAndTasksManager.addTask(context, taskTitle, if (highPrio) "HIGH" else "NORMAL")
                        showAddTaskDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddTaskDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun HudTopPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) accent.copy(alpha = 0.22f) else Color(0xFF0E1522),
        border = BorderStroke(1.dp, if (active) accent else Color(0xFFE2E8F0)),
        modifier = modifier
            .height(34.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (active) accent else Color(0xFF475569), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (active) accent else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HudCircuitNode(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFFFFFFFF),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .height(36.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                color = Color(0xFF0F172A),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
