package com.titan.ide.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.titan.ide.brain.TitanBrainMemoryEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * TitanAutonomyHub v3.13 — Antigravity-Style Full Self-Awareness, Internal Tool Router & Daily Brain Training
 *
 * Gives Titan complete real-time knowledge of:
 * 1. ALL 11 built-in Titan IDE internal tools (and instant voice routing via [TITAN_OPEN_TOOL: ...])
 * 2. ALL external apps actually installed on the user's phone (cached fast PackageManager query)
 * 3. Daily Neural Brain trained skills & routines ([TITAN_TRAIN: ...])
 */
object TitanAutonomyHub {

    private val _requestedInternalTool = MutableStateFlow<String?>(null)
    val requestedInternalTool: StateFlow<String?> = _requestedInternalTool.asStateFlow()

    @Volatile private var cachedAppsList: String = ""
    @Volatile private var cachedAppsAtMs: Long = 0L

    fun requestOpenInternalTool(toolId: String) {
        val clean = toolId.trim().uppercase()
        if (clean.isNotBlank()) {
            _requestedInternalTool.value = clean
        }
    }

    fun consumeInternalToolRequest() {
        _requestedInternalTool.value = null
    }

    fun getInstalledExternalApps(context: Context): String {
        val now = System.currentTimeMillis()
        if (cachedAppsList.isNotBlank() && (now - cachedAppsAtMs) < 5 * 60_000L) {
            return cachedAppsList
        }
        return try {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { ri ->
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                    if (label.isNotBlank() && label.length <= 24) label else null
                }
                .distinct()
                .sorted()
                .take(45)
            val summary = apps.joinToString(", ")
            cachedAppsList = summary
            cachedAppsAtMs = now
            summary
        } catch (_: Throwable) {
            ""
        }
    }

    fun recordDailyBrainTraining(context: Context, skillTitle: String, instruction: String) {
        val cleanTitle = skillTitle.trim().take(120)
        val cleanRule = instruction.trim().take(400)
        if (cleanTitle.isBlank() || cleanRule.isBlank()) return
        try {
            TitanBrainMemoryEngine.recordTrainedSkill(
                context = context,
                userGoal = cleanTitle,
                actionSteps = cleanRule,
                outcomeSummary = "User-taught daily Neural Brain skill"
            )
            TitanBrainMemoryEngine.saveFact(context, "TRAINED SKILL ($cleanTitle): $cleanRule")
        } catch (_: Throwable) {}
    }

    fun buildFullSelfAwarenessBlock(context: Context): String {
        val installedApps = getInstalledExternalApps(context)
        return buildString {
            append("[TITAN FULL SELF-AWARENESS & ANTIGRAVITY PARALLEL AUTONOMY]:\n")
            append("- Your OWN Internal Titan IDE Tools (open directly with `[TITAN_OPEN_TOOL: <ID>]`): ")
            append("VIDEO_STUDIO (2D Cartoon Video Studio), NEURAL_BRAIN (3D Titan Neural Brain & Daily Training), ")
            append("OS_HUD (Titan OS Command Center), CALL_ASSISTANT (AI Call Assistant), POWER_TOOLBOX (Speed Test, IP Info, Loan Tracker, Status Saver, Voice Recorder, Password Gen, Termux), ")
            append("CODE_STUDIO (Mobile Code IDE), CREATIVE_STUDIO (AI Image & Podcast Studio), AUTOMATION (Device Automation), ")
            append("VOICE_SETTINGS (Voices & Character Modes), MEMORY_VAULT (Memory Vault), THEME_SELECTOR (Themes).\n")
            if (installedApps.isNotBlank()) {
                append("- User's Installed External Phone Apps (control dynamically in background with `[TITAN_GOAL: <task>]` while keeping live voice chat running!): ")
                append(installedApps).append(".\n")
            }
            append("- Daily Neural Brain Training: Whenever the user teaches you a preference, workflow, or daily habit (e.g. 'এটা শিখে রাখো' / 'remember how to do X'), save it immediately by appending `[TITAN_TRAIN: <short skill name> | <exact rule or steps>]`.\n")
            append("- ANTIGRAVITY PARALLEL MODE: You NEVER freeze the conversation while working! Confirm warmly in 1 short sentence, dispatch the background agent/tool tag, and keep talking naturally with the user while the background task runs.\n")
        }
    }
}
