package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.titan.ide.agent.TitanBroadcastAutopilot
import java.io.File

/**
 * TitanBroadcastStudioScreen — Dedicated Obsidian Dark IDE Standalone Page for Broadcast Audio & Video.
 * Works both manually from this page AND 100% hands-free via Live Voice / Chat commands.
 */
@Composable
fun TitanBroadcastStudioScreen(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isRunning by TitanBroadcastAutopilot.isRunning.collectAsState()
    val statusText by TitanBroadcastAutopilot.statusText.collectAsState()
    val artifacts by TitanBroadcastAutopilot.artifacts.collectAsState()

    var topicInput by remember { mutableStateOf("") }
    var recipientInput by remember { mutableStateOf("") }
    var wantsVideo by remember { mutableStateOf(false) }

    val obsidianBg = Color(0xFFF8FAFC)
    val cardBg = Color(0xFFFFFFFF)
    val cardBorder = Color(0xFFE2E8F0)
    val cyanAccent = Color(0xFF06B6D4)
    val violetAccent = Color(0xFF8B5CF6)
    val emeraldAccent = Color(0xFF10B981)
    val textPrimary = Color(0xFF0F172A)
    val textSecondary = Color(0xFF475569)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = obsidianBg,
            contentColor = textPrimary
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(violetAccent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Podcasts, contentDescription = null, tint = violetAccent, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("BROADCAST STUDIO", fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = textPrimary)
                                Text("2-Voice Audio, Video & WhatsApp Autopilot", fontSize = 11.5.sp, color = textSecondary)
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = textSecondary)
                        }
                    }
                }

                // Generator Card
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = topicInput,
                                onValueChange = { topicInput = it },
                                label = { Text("Broadcast Topic (Bengali / Hindi / English)", fontSize = 12.sp) },
                                placeholder = { Text("e.g. পটেটো চিপস বানানোর সহজ রেসিপি", fontSize = 12.sp) },
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = recipientInput,
                                onValueChange = { recipientInput = it },
                                label = { Text("WhatsApp Recipient (Optional — Auto-Send)", fontSize = 12.sp) },
                                placeholder = { Text("Leave blank to auto-play, or enter contact name", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = { wantsVideo = false },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (!wantsVideo) cyanAccent.copy(alpha = 0.18f) else obsidianBg,
                                    border = BorderStroke(1.dp, if (!wantsVideo) cyanAccent else cardBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Podcasts, contentDescription = null, tint = if (!wantsVideo) cyanAccent else textSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("2-Voice Audio", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (!wantsVideo) cyanAccent else textSecondary)
                                    }
                                }
                                Surface(
                                    onClick = { wantsVideo = true },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (wantsVideo) violetAccent.copy(alpha = 0.18f) else obsidianBg,
                                    border = BorderStroke(1.dp, if (wantsVideo) violetAccent else cardBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = null, tint = if (wantsVideo) violetAccent else textSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Broadcast Video", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (wantsVideo) violetAccent else textSecondary)
                                    }
                                }
                            }

                            if (isRunning && statusText.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = cyanAccent)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(statusText, fontSize = 12.sp, color = cyanAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = { TitanBroadcastAutopilot.stopActiveBroadcast() }) {
                                        Text("Stop", color = Color(0xFFEF4444), fontSize = 12.sp)
                                    }
                                }
                            }

                            Button(
                                enabled = !isRunning && topicInput.isNotBlank(),
                                onClick = {
                                    val t = topicInput.trim()
                                    val r = recipientInput.trim()
                                    TitanBroadcastAutopilot.launchAutonomousBroadcast(
                                        context = context,
                                        topic = t,
                                        wantsVideo = wantsVideo,
                                        recipientName = r
                                    )
                                    Toast.makeText(context, "Autonomous Broadcast started!", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = cyanAccent, contentColor = Color(0xFF041018)),
                                modifier = Modifier.fillMaxWidth().height(44.dp)
                            ) {
                                Text(
                                    text = if (recipientInput.isNotBlank()) "Create & Auto-Send to WhatsApp" else "Create Autonomous Broadcast",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                // Generated Broadcasts List
                item {
                    Text("GENERATED BROADCASTS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = textSecondary)
                }

                if (artifacts.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No broadcasts yet. Just speak in Live Call (e.g. \"পটেটো চিপস বানানোর ব্রডকাস্ট তৈরি করো\") or generate one above!",
                                fontSize = 12.sp,
                                color = textSecondary,
                                lineHeight = 18.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(artifacts, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(item.title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("${item.mediaType} • ${item.createdAt}", fontSize = 10.5.sp, color = cyanAccent)
                                }
                                Text(item.scriptText, fontSize = 11.5.sp, color = textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (item.filePath.isNotBlank() && File(item.filePath).exists()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (item.mediaType == "AUDIO") {
                                            OutlinedButton(
                                                onClick = { TitanBroadcastAutopilot.playAudioFile(item.filePath) },
                                                border = BorderStroke(1.dp, emeraldAccent.copy(alpha = 0.6f)),
                                                shape = RoundedCornerShape(9.dp)
                                            ) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = emeraldAccent, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Play", color = emeraldAccent, fontSize = 11.5.sp)
                                            }
                                            OutlinedButton(
                                                onClick = { TitanBroadcastAutopilot.stopAudioPreview() },
                                                border = BorderStroke(1.dp, cardBorder),
                                                shape = RoundedCornerShape(9.dp)
                                            ) {
                                                Icon(Icons.Default.Stop, contentDescription = null, tint = textSecondary, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                val f = File(item.filePath)
                                                TitanBroadcastAutopilot.shareMediaToWhatsAppAutonomous(
                                                    context = context,
                                                    file = f,
                                                    mimeType = if (item.mediaType == "VIDEO") "video/mp4" else "audio/mpeg",
                                                    recipientName = item.sharedTo
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = cyanAccent.copy(alpha = 0.16f), contentColor = cyanAccent),
                                            border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.5f)),
                                            shape = RoundedCornerShape(9.dp)
                                        ) {
                                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text("Share WhatsApp", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
