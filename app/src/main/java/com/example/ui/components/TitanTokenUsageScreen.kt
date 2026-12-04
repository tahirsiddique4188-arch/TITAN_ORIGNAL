package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.titan.ide.network.TitanTokenUsageTracker
import com.titan.ide.network.TokenUsageEvent
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TitanTokenUsageScreen — Clean Obsidian Dark IDE Standalone Page for Live Token Usage Analytics.
 * Shows Today's, Session's, and All-Time Total token usage with Input/Output split and Reset controls.
 */
@Composable
fun TitanTokenUsageScreen(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        TitanTokenUsageTracker.ensureLoaded(context)
    }

    val usage by TitanTokenUsageTracker.snapshot.collectAsState()
    var showConfirmResetAll by remember { mutableStateOf(false) }

    val obsidianBg = Color(0xFFF8FAFC)
    val cardBg = Color(0xFFFFFFFF)
    val cardBorder = Color(0xFFE2E8F0)
    val cyanAccent = Color(0xFF06B6D4)
    val violetAccent = Color(0xFF8B5CF6)
    val emeraldAccent = Color(0xFF10B981)
    val redAccent = Color(0xFFEF4444)
    val textPrimary = Color(0xFF0F172A)
    val textSecondary = Color(0xFF475569)

    val numFmt = remember { NumberFormat.getNumberInstance(Locale.US) }

    if (showConfirmResetAll) {
        AlertDialog(
            onDismissRequest = { showConfirmResetAll = false },
            containerColor = cardBg,
            title = {
                Text(
                    text = "Reset All Token Counters?",
                    color = textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "This clears Today, Session, and All-Time token usage statistics back to 0.",
                    color = textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        TitanTokenUsageTracker.resetAll(context)
                        showConfirmResetAll = false
                        Toast.makeText(context, "All token counters reset to 0", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = redAccent, contentColor = Color.White)
                ) {
                    Text("Reset All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmResetAll = false }) {
                    Text("Cancel", color = textSecondary)
                }
            }
        )
    }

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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cyanAccent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DataUsage,
                                    contentDescription = null,
                                    tint = cyanAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "TOKEN USAGE",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    color = textPrimary
                                )
                                Text(
                                    text = "Live Today, Session & All-Time Metrics",
                                    fontSize = 11.5.sp,
                                    color = textSecondary
                                )
                            }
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

                // Today Card
                item {
                    TokenBucketCard(
                        title = "TODAY (${usage.todayDate.ifBlank { "Live" }})",
                        totalTokens = numFmt.format(usage.todayTotalTokens),
                        inputTokens = numFmt.format(usage.todayInputTokens),
                        outputTokens = numFmt.format(usage.todayOutputTokens),
                        requests = usage.todayRequests,
                        accent = cyanAccent,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        inputRatio = if (usage.todayTotalTokens > 0) usage.todayInputTokens.toFloat() / usage.todayTotalTokens.toFloat() else 0.5f
                    )
                }

                // Session Card
                item {
                    TokenBucketCard(
                        title = "CURRENT SESSION",
                        totalTokens = numFmt.format(usage.sessionTotalTokens),
                        inputTokens = numFmt.format(usage.sessionInputTokens),
                        outputTokens = numFmt.format(usage.sessionOutputTokens),
                        requests = usage.sessionRequests,
                        accent = violetAccent,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        inputRatio = if (usage.sessionTotalTokens > 0) usage.sessionInputTokens.toFloat() / usage.sessionTotalTokens.toFloat() else 0.5f
                    )
                }

                // All-Time Total Card
                item {
                    TokenBucketCard(
                        title = "ALL-TIME TOTAL",
                        totalTokens = numFmt.format(usage.allTimeTotalTokens),
                        inputTokens = numFmt.format(usage.totalInputTokens),
                        outputTokens = numFmt.format(usage.totalOutputTokens),
                        requests = usage.totalRequests,
                        accent = emeraldAccent,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        inputRatio = if (usage.allTimeTotalTokens > 0) usage.totalInputTokens.toFloat() / usage.allTimeTotalTokens.toFloat() else 0.5f
                    )
                }

                // Reset Actions Card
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
                            Text(
                                text = "RESET CONTROLS",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        TitanTokenUsageTracker.resetSession()
                                        Toast.makeText(context, "Session tokens reset", Toast.LENGTH_SHORT).show()
                                    },
                                    border = BorderStroke(1.dp, violetAccent.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, tint = violetAccent, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Session", color = violetAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        TitanTokenUsageTracker.resetToday(context)
                                        Toast.makeText(context, "Today's tokens reset", Toast.LENGTH_SHORT).show()
                                    },
                                    border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, tint = cyanAccent, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Today", color = cyanAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { showConfirmResetAll = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = redAccent.copy(alpha = 0.16f),
                                        contentColor = redAccent
                                    ),
                                    border = BorderStroke(1.dp, redAccent.copy(alpha = 0.55f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Reset All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Live Session Activity Log
                item {
                    Text(
                        text = "RECENT LIVE ACTIVITY",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = textSecondary,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                    )
                }

                if (usage.recentEvents.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No requests recorded in this session yet. Send a chat message or start a voice call to see live token counts.",
                                fontSize = 12.sp,
                                color = textSecondary,
                                lineHeight = 18.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(usage.recentEvents) { event ->
                        TokenEventRow(
                            event = event,
                            numFmt = numFmt,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            cyanAccent = cyanAccent,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenBucketCard(
    title: String,
    totalTokens: String,
    inputTokens: String,
    outputTokens: String,
    requests: Int,
    accent: Color,
    cardBg: Color,
    cardBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    inputRatio: Float
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = accent
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "$requests req",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "$totalTokens tokens",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = textPrimary
            )

            // Input vs Output proportional bar
            val clampedIn = inputRatio.coerceIn(0.05f, 0.95f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(cardBorder)
            ) {
                Box(
                    modifier = Modifier
                        .weight(clampedIn)
                        .fillMaxHeight()
                        .background(accent)
                )
                Box(
                    modifier = Modifier
                        .weight(1f - clampedIn)
                        .fillMaxHeight()
                        .background(accent.copy(alpha = 0.35f))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Input: $inputTokens",
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = textSecondary
                )
                Text(
                    text = "Output: $outputTokens",
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = textSecondary
                )
            }
        }
    }
}

@Composable
private fun TokenEventRow(
    event: TokenUsageEvent,
    numFmt: NumberFormat,
    cardBg: Color,
    cardBorder: Color,
    cyanAccent: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    val timeStr = remember(event.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(event.timestampMs))
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "${event.source} • ${event.modelId}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$timeStr  •  In ${numFmt.format(event.inputTokens)} / Out ${numFmt.format(event.outputTokens)}",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = textSecondary
                )
            }
            Text(
                text = "+${numFmt.format(event.totalTokens)}",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = cyanAccent
            )
        }
    }
}
