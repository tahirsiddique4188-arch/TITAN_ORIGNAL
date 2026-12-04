package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ModelInfo
import com.example.data.model.ModelProvider

@Composable
fun GeminiTopAppBar(
    selectedModel: ModelInfo,
    onMenuClick: () -> Unit,
    onModelSelectorClick: () -> Unit,
    onCodeStudioClick: () -> Unit,
    onCreativeStudioClick: () -> Unit,
    onVideoStudioClick: () -> Unit = {},
    onPodcastStudioClick: () -> Unit = {},
    onLiveVoiceClick: () -> Unit = {},
    onApiHubClick: () -> Unit = {},
    onAutomationClick: () -> Unit,
    onVoiceEngineClick: () -> Unit,
    onMemoryVaultClick: () -> Unit,
    onExtraSettingsClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onNewChatClick: () -> Unit,
    onNetworkShieldClick: () -> Unit = {},
    onWarRoomClick: () -> Unit = {},
    onAppBuilderStudioClick: () -> Unit = {},
    onCookieVaultClick: () -> Unit = {},
    onRightStudioMenuClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // Symmetrical Row: Left = New Chat Sidebar, Center = Model Pill, Right = History + 3-Line A-Z Studio Menu
            Box(modifier = Modifier.fillMaxWidth()) {
                // LEFT: New Chat / Chats Drawer Button
                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Default.EditNote,
                        contentDescription = "New Chat & Chats",
                        tint = Color(0xFF06B6D4),
                        modifier = Modifier.size(21.dp)
                    )
                }

                // CENTER: Sleek Model Selector Pill (Dead-Center)
                Surface(
                    onClick = onModelSelectorClick,
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .height(40.dp)
                        .widthIn(max = 186.dp)
                        .clip(RoundedCornerShape(24.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        val isFlow = selectedModel.provider == ModelProvider.FLOW
                        val isImagen = selectedModel.provider == ModelProvider.IMAGEN
                        val isVoice = selectedModel.provider == ModelProvider.VOICE

                        val iconVector = when {
                            isFlow -> Icons.Default.Videocam
                            isVoice -> Icons.Default.RecordVoiceOver
                            else -> Icons.Default.AutoAwesome
                        }
                        val iconTint = when {
                            isFlow -> Color(0xFF8B5CF6)
                            isImagen -> Color(0xFF06B6D4)
                            isVoice -> Color(0xFF10B981)
                            else -> MaterialTheme.colorScheme.primary
                        }

                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(iconTint)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Icon(
                            imageVector = iconVector,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(16.dp)
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = selectedModel.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Select Model",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // RIGHT: History + 3-Line Menu (opens Right A-to-Z Studio Hub!)
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onHistoryClick,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Search History",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = onRightStudioMenuClick,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "All Titan Studios",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
