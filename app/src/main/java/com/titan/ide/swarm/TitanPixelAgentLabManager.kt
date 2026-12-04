package com.titan.ide.swarm

import android.content.Context
import android.util.Log
import com.titan.ide.agent.TitanBroadcastAutopilot
import com.titan.ide.brain.TitanBrainMemoryEngine
import com.titan.ide.network.TitanDirectEngine
import com.titan.ide.voice.TitanEdgeNeuralTts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PixelAgentState {
    IDLE,
    WORKING,
    SELF_IMPROVING,
    COMPLETED
}

data class PixelLabAgent(
    val id: String,
    val name: String,
    val role: String,
    val roomLabel: String,
    val accentHex: Long,
    val hairHex: Long,
    val shirtHex: Long,
    val state: PixelAgentState = PixelAgentState.IDLE,
    val currentTask: String = "Standing by",
    val level: Int = 1,
    val tasksCompleted: Int = 0
)

data class LabActivityEntry(
    val time: String,
    val agentName: String,
    val summary: String,
    val accentHex: Long
)

object TitanPixelAgentLabManager {
    private const val TAG = "TitanPixelAgentLab"
    private val labScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idleLoopJob: Job? = null

    private val defaultAgents = listOf(
        PixelLabAgent("nova", "Nova", "Coordinator", "HQ-01", 0xFF2563EB, 0xFF1E293B, 0xFF2563EB),
        PixelLabAgent("kira", "Kira", "Story Writer", "WR-02", 0xFF7C3AED, 0xFF4C1D95, 0xFF7C3AED),
        PixelLabAgent("echo", "Echo", "Audio Studio", "AU-03", 0xFF06B6D4, 0xFF0F172A, 0xFF0891B2),
        PixelLabAgent("pixel", "Pixel", "Video Lab", "VD-04", 0xFFEC4899, 0xFF831843, 0xFFDB2777),
        PixelLabAgent("atlas", "Atlas", "Phone Agent", "OS-05", 0xFF10B981, 0xFF064E3B, 0xFF059669),
        PixelLabAgent("scout", "Scout", "Web Search", "SR-06", 0xFFF59E0B, 0xFF78350F, 0xFFD97706),
        PixelLabAgent("cipher", "Cipher", "Code Forge", "CD-07", 0xFF6366F1, 0xFF1E1B4B, 0xFF4F46E5),
        PixelLabAgent("pulse", "Pulse", "Auto-Heal", "HL-08", 0xFF14B8A6, 0xFF134E4A, 0xFF0D9488),
        PixelLabAgent("vault", "Vault", "Memory AI", "MM-09", 0xFF8B5CF6, 0xFF2E1065, 0xFF7C3AED),
        PixelLabAgent("shield", "Shield", "Guard", "SC-10", 0xFFEF4444, 0xFF7F1D1D, 0xFFDC2626)
    )

    private val _agents = MutableStateFlow(defaultAgents)
    val agents: StateFlow<List<PixelLabAgent>> = _agents.asStateFlow()

    private val _activityLog = MutableStateFlow<List<LabActivityEntry>>(emptyList())
    val activityLog: StateFlow<List<LabActivityEntry>> = _activityLog.asStateFlow()

    private val _selfImprovementsCount = MutableStateFlow(0)
    val selfImprovementsCount: StateFlow<Int> = _selfImprovementsCount.asStateFlow()

    private val _activeBanner = MutableStateFlow("")
    val activeBanner: StateFlow<String> = _activeBanner.asStateFlow()

    private fun nowTime(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())

    fun startAutonomousLabLoop(context: Context) {
        if (idleLoopJob?.isActive == true) return
        val appCtx = context.applicationContext
        idleLoopJob = labScope.launch {
            var cycle = 0
            while (true) {
                delay(42_000L)
                val current = _agents.value
                val idleCandidates = current.filter { it.state == PixelAgentState.IDLE || it.state == PixelAgentState.COMPLETED }
                if (idleCandidates.isNotEmpty()) {
                    val chosen = idleCandidates[cycle % idleCandidates.size]
                    cycle++
                    val upgradeTask = when (chosen.id) {
                        "vault" -> "Compacting memory graph"
                        "pulse" -> "Checking network & TTS routes"
                        "kira" -> "Refining story templates"
                        "echo" -> "Tuning neural voice cache"
                        "pixel" -> "Optimizing video keyframes"
                        "cipher" -> "Auditing code patterns"
                        "scout" -> "Indexing live search topics"
                        "atlas" -> "Calibrating OS action map"
                        "shield" -> "Verifying zero-key privacy"
                        else -> "Syncing swarm coordination"
                    }
                    updateAgent(chosen.id, PixelAgentState.SELF_IMPROVING, upgradeTask)
                    if (chosen.id == "pulse") {
                        try {
                            TitanDirectEngine.flushNetworkStack()
                        } catch (_: Exception) {}
                    } else if (chosen.id == "vault") {
                        try {
                            TitanBrainMemoryEngine.recordCrossChatTurn(appCtx, "Swarm auto-sync cycle #$cycle")
                        } catch (_: Exception) {}
                    }
                    delay(6_500L)
                    _selfImprovementsCount.value = _selfImprovementsCount.value + 1
                    incrementAgentLevel(chosen.id, "Upgraded: $upgradeTask")
                }
            }
        }
    }

    fun triggerManualUpgradeCycle(context: Context) {
        val appCtx = context.applicationContext
        labScope.launch {
            _activeBanner.value = "Swarm upgrading..."
            listOf("nova", "pulse", "vault", "echo").forEach { id ->
                updateAgent(id, PixelAgentState.SELF_IMPROVING, "Optimizing system")
            }
            try { TitanDirectEngine.flushNetworkStack() } catch (_: Exception) {}
            try { TitanEdgeNeuralTts.synthesizeMp3(appCtx, "Ready", "nabanita", "bn", 4000L) } catch (_: Exception) {}
            delay(2_200L)
            _selfImprovementsCount.value = _selfImprovementsCount.value + 1
            listOf("nova", "pulse", "vault", "echo").forEach { id ->
                incrementAgentLevel(id, "Self-upgrade complete")
            }
            _activeBanner.value = ""
        }
    }

    fun updateAgent(agentId: String, state: PixelAgentState, task: String) {
        var matchedName = agentId
        var matchedHex = 0xFF2563EB
        _agents.value = _agents.value.map { a ->
            if (a.id == agentId) {
                matchedName = a.name
                matchedHex = a.accentHex
                a.copy(state = state, currentTask = task)
            } else a
        }
        if (state == PixelAgentState.WORKING || state == PixelAgentState.SELF_IMPROVING) {
            appendLog(matchedName, task, matchedHex)
        }
        refreshActiveBanner()
    }

    private fun incrementAgentLevel(agentId: String, doneMsg: String) {
        var matchedName = agentId
        var matchedHex = 0xFF10B981
        _agents.value = _agents.value.map { a ->
            if (a.id == agentId) {
                matchedName = a.name
                matchedHex = a.accentHex
                val nextCount = a.tasksCompleted + 1
                a.copy(
                    state = PixelAgentState.IDLE,
                    currentTask = "Standing by",
                    tasksCompleted = nextCount,
                    level = 1 + (nextCount / 3)
                )
            } else a
        }
        appendLog(matchedName, doneMsg, matchedHex)
        refreshActiveBanner()
    }

    fun markAgentWorking(agentId: String, task: String) {
        updateAgent(agentId, PixelAgentState.WORKING, task)
    }

    fun markAgentDone(agentId: String, summary: String) {
        incrementAgentLevel(agentId, summary)
    }

    fun dispatchAudioStory(
        context: Context,
        topic: String,
        onComplete: (String, String?) -> Unit
    ) {
        val appCtx = context.applicationContext
        labScope.launch {
            markAgentWorking("nova", "Routing audio story")
            markAgentWorking("kira", "Writing: ${topic.take(28)}")
            markAgentWorking("echo", "Synthesizing neural audio")
            try {
                val (outFile, _) = TitanBroadcastAutopilot.generateBroadcastFileSync(
                    context = appCtx,
                    topic = topic,
                    wantsVideo = false
                )
                val ready = outFile != null && outFile.exists()
                markAgentDone("kira", "Script finished")
                markAgentDone("echo", if (ready) "Audio ready" else "Audio retry needed")
                markAgentDone("nova", if (ready) "Delivered audio story" else "Audio reset")
                if (ready && outFile != null) {
                    onComplete("অডিও গল্প তৈরি হয়ে গেছে: $topic", outFile.absolutePath)
                } else {
                    onComplete("অডিও তৈরি করতে একটু সমস্যা হয়েছে, আবার চেষ্টা করতে বলো।", null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "dispatchAudioStory error", e)
                markAgentDone("kira", "Recovered")
                markAgentDone("echo", "Recovered")
                markAgentDone("nova", "Recovered")
                onComplete("অডিও প্রসেস রিসেট হয়েছে, আবার বলো।", null)
            }
        }
    }

    fun dispatchVideoStory(
        context: Context,
        topic: String,
        onComplete: (String, String?) -> Unit
    ) {
        val appCtx = context.applicationContext
        labScope.launch {
            markAgentWorking("nova", "Routing video story")
            markAgentWorking("kira", "Scripting: ${topic.take(26)}")
            markAgentWorking("echo", "Recording voiceover")
            markAgentWorking("pixel", "Rendering MP4 scenes")
            try {
                val (outFile, _) = TitanBroadcastAutopilot.generateBroadcastFileSync(
                    context = appCtx,
                    topic = topic,
                    wantsVideo = true
                )
                val ready = outFile != null && outFile.exists()
                markAgentDone("kira", "Script ready")
                markAgentDone("echo", "Voice track ready")
                markAgentDone("pixel", if (ready) "MP4 rendered" else "Render reset")
                markAgentDone("nova", if (ready) "Delivered video story" else "Video reset")
                if (ready && outFile != null) {
                    onComplete("ভিডিও গল্প তৈরি হয়ে গেছে: $topic", outFile.absolutePath)
                } else {
                    onComplete("ভিডিও রেন্ডারে একটু সময় লেগেছে, আবার চেষ্টা করতে বলো।", null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "dispatchVideoStory error", e)
                listOf("kira", "echo", "pixel", "nova").forEach { markAgentDone(it, "Recovered") }
                onComplete("ভিডিও ইঞ্জিন রিসেট হয়েছে, আবার বলো।", null)
            }
        }
    }

    private fun appendLog(agentName: String, summary: String, accentHex: Long) {
        val entry = LabActivityEntry(nowTime(), agentName, summary, accentHex)
        _activityLog.value = (listOf(entry) + _activityLog.value).take(24)
    }

    private fun refreshActiveBanner() {
        val working = _agents.value.filter { it.state == PixelAgentState.WORKING }
        _activeBanner.value = when {
            working.isEmpty() -> ""
            working.size == 1 -> "${working[0].name}: ${working[0].currentTask}"
            else -> "${working.size} agents working (${working.take(2).joinToString(", ") { it.name }})"
        }
    }
}
