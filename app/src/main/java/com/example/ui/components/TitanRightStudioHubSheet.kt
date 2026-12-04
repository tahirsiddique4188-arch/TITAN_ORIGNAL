package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * TitanRightStudioHubSheet — Clean Obsidian Dark IDE Right-Side 3-Line Menu Drawer.
 * Dedicated standalone page buttons only (AI Call Assistant, Code Studio, Power Toolbox & Creative Studio removed).
 */
@Composable
fun TitanRightStudioHubSheet(
    onOpenAgentHub: () -> Unit = {},
    onOpenNeuralBrain: () -> Unit,
    onOpenChatAutomation: () -> Unit,
    onOpenTitanOsHud: () -> Unit,
    onOpenNotificationsHub: () -> Unit,
    onOpenPermissionsHub: () -> Unit,
    onOpen3DOrbs: () -> Unit,
    onOpenTokenUsage: () -> Unit,
    onOpenAppBuilder: () -> Unit,
    onOpenBroadcastStudio: () -> Unit,
    onOpenProjectRefactor: () -> Unit,
    onOpenMakeVideo: () -> Unit,
    onOpenVoices: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onOpenDeveloperHub: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val obsidianBg = Color(0xFFF8FAFC)
    val cardBg = Color(0xFFFFFFFF)
    val cardBorder = Color(0xFFE2E8F0)
    val cyanAccent = Color(0xFF06B6D4)
    val textPrimary = Color(0xFF0F172A)
    val textSecondary = Color(0xFF475569)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(312.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp),
                color = obsidianBg,
                border = BorderStroke(1.dp, cardBorder)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Header
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "TITAN STUDIOS",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    color = cyanAccent
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = textSecondary
                                )
                            }
                        }
                    }

                    // SECTION 1: AI & AUTOMATION
                                        item { RightHubSectionLabel("AI & AUTOMATION", textSecondary) }

                    item {
                        RightHubItemButton(
                            title = "Agent Hub",
                            subtitle = "",
                            icon = Icons.Default.AutoAwesome,
                            accent = Color(0xFF2563EB),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenAgentHub() }
                        )
                    }

                    item {
                        RightHubItemButton(
                            title = "Neural Brain",
                            subtitle = "3D Memory & Character",
                            icon = Icons.Default.Psychology,
                            accent = cyanAccent,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenNeuralBrain() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Chat Automation",
                            subtitle = "WhatsApp & Social Auto-Reply",
                            icon = Icons.Default.Forum,
                            accent = Color(0xFF10B981),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenChatAutomation() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Titan OS HUD",
                            subtitle = "Autonomous Phone Controller",
                            icon = Icons.Default.Memory,
                            accent = Color(0xFF38BDF8),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenTitanOsHud() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Notifications Hub",
                            subtitle = "Live Reader & Announcer",
                            icon = Icons.Default.NotificationsActive,
                            accent = Color(0xFFF59E0B),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenNotificationsHub() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "System Permissions",
                            subtitle = "Accessibility & OS Access",
                            icon = Icons.Default.Security,
                            accent = Color(0xFF34D399),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenPermissionsHub() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "3D Orbs",
                            subtitle = "Interactive 3D AI Orbs",
                            icon = Icons.Default.SmartToy,
                            accent = Color(0xFF8B5CF6),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpen3DOrbs() }
                        )
                    }

                    // SECTION 2: BUILD & VOICE
                    item { RightHubSectionLabel("BUILD & BROADCAST", textSecondary) }

                    item {
                        RightHubItemButton(
                            title = "App Builder",
                            subtitle = "Full-Stack Autonomous Projects",
                            icon = Icons.Default.Code,
                            accent = Color(0xFF3B82F6),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenAppBuilder() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Broadcast Studio",
                            subtitle = "2-Voice Audio, Video & WhatsApp",
                            icon = Icons.Default.Podcasts,
                            accent = Color(0xFF8B5CF6),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenBroadcastStudio() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Make Video",
                            subtitle = "Script & Storyboard Studio",
                            icon = Icons.Default.Videocam,
                            accent = Color(0xFFEC4899),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenMakeVideo() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Voices & Personas",
                            subtitle = "Edge Neural Voices & Modes",
                            icon = Icons.Default.RecordVoiceOver,
                            accent = Color(0xFF10B981),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenVoices() }
                        )
                    }

                    // SECTION 3: WORKSPACE & SYSTEM
                    item { RightHubSectionLabel("WORKSPACE & SYSTEM", textSecondary) }

                    item {
                        RightHubItemButton(
                            title = "Token Usage",
                            subtitle = "Live Today, Session & Total",
                            icon = Icons.Default.DataUsage,
                            accent = cyanAccent,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenTokenUsage() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Workspace Files",
                            subtitle = "Local Project Explorer",
                            icon = Icons.Default.FolderOpen,
                            accent = Color(0xFFFFB74D),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenFiles() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "AI Surgical Refactor",
                            subtitle = "1-Click Code Theme & Bug Fix",
                            icon = Icons.Default.AutoFixHigh,
                            accent = Color(0xFF06B6D4),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenProjectRefactor() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Memory Vault",
                            subtitle = "Saved Facts & Context",
                            icon = Icons.Default.Storage,
                            accent = Color(0xFFEC4899),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenMemoryVault() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Developer API Hub",
                            subtitle = "Local REST Server",
                            icon = Icons.Default.Dns,
                            accent = Color(0xFF10B981),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenDeveloperHub() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Themes",
                            subtitle = "Obsidian Dark & Light Palettes",
                            icon = Icons.Default.Palette,
                            accent = Color(0xFF8B5CF6),
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenThemes() }
                        )
                    }
                    item {
                        RightHubItemButton(
                            title = "Titan Settings",
                            subtitle = "Reset IP, Voice Logs & Updates",
                            icon = Icons.Default.Settings,
                            accent = cyanAccent,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onDismiss(); onOpenSettings() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RightHubSectionLabel(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        color = color,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 4.dp)
    )
}

@Composable
private fun RightHubItemButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (false && subtitle.isNotBlank()) { Text(text = subtitle, fontSize = 11.sp, color = textSecondary) }
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = textSecondary.copy(alpha = 0.65f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
