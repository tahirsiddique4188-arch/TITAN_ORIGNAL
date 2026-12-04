package com.titan.ide.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.data.model.ChatMessage
import com.example.data.model.SenderRole
import com.example.services.TitanAccessibilityService
import com.example.services.TitanAgentComputerUse
import com.titan.ide.network.TitanDirectEngine
import com.titan.ide.voice.TitanAudioSessionManager
import com.titan.ide.voice.TitanContinuousSpeechEngine
import com.titan.ide.voice.TitanInstantTtsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import android.telephony.SmsManager
import com.titan.ide.os.TitanSystemTelemetry
import com.example.services.TitanNotificationListenerService

/**
 * TitanDynamicAgentLoop — Zero-Hardcode Universal Android Autonomous UI Agent
 *
 * Research-backed ReAct + Self-Reflection Architecture (inspired by DroidRun / MobileAgent / MobileUse):
 *  1. ZERO Hardcoded Tasks or App Scripts: Reasons purely from the live pruned Accessibility UI Tree (#1, #2, ...).
 *  2. 25-Step Observe -> Reflect -> Plan -> Act Loop: Handles complex multi-app goals end-to-end.
 *  3. Automatic Stuck-Screen Detection & Recovery: Compares screen tree hashes across steps; if a tap/action
 *     fails to change the screen, automatically prompts the LLM to reflect and try an alternate strategy.
 *  4. Universal OS Primitives Only: OPEN_APP, CLICK_TEXT (supports #index or label + XY fallback), TAP_XY,
 *     LONG_PRESS_XY, SWIPE, TYPE_TEXT, SCROLL_DOWN/UP, PRESS_BACK/HOME/RECENTS, OPEN_NOTIFICATIONS,
 *     OPEN_QUICK_SETTINGS, CALL_NUMBER, OPEN_URL, READ_NOTIFICATIONS, REPLY_NOTIFICATION (target, text), GET_DEVICE_STATUS, SET_BRIGHTNESS (percent), SET_VOLUME (percent, stream), TOGGLE_FLASHLIGHT (enable), TOGGLE_DND (enable), SET_ALARM (hour, minute, message), SEND_SMS (number, message), LOCK_SCREEN, WAIT, DONE.
 *  5. Unified Selected Voice: Speaks updates/completion using the user's selected VoicePersona via TitanInstantTtsEngine.
 */
data class MissionStepLog(
    val step: Int,
    val action: String,
    val thought: String,
    val outcome: String
)

object TitanDynamicAgentLoop {

    private const val TAG = "TitanDynamicAgent"
    private const val MAX_STEPS = 60
    private val agentScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isAssistantModeActive = MutableStateFlow(false)
    val isAssistantModeActive: StateFlow<Boolean> = _isAssistantModeActive.asStateFlow()

    private val _isExecutingGoal = MutableStateFlow(false)
    val isExecutingGoal: StateFlow<Boolean> = _isExecutingGoal.asStateFlow()

    private val _statusLog = MutableStateFlow("Autonomous Agent Standby")
    val statusLog: StateFlow<String> = _statusLog.asStateFlow()

    private val _activeSubAgentSummary = MutableStateFlow("")
    val activeSubAgentSummary: StateFlow<String> = _activeSubAgentSummary.asStateFlow()

    private val _missionLogs = MutableStateFlow<List<MissionStepLog>>(emptyList())
    val missionLogs: StateFlow<List<MissionStepLog>> = _missionLogs.asStateFlow()

    private val _currentStep = MutableStateFlow(0)
    val currentStep: StateFlow<Int> = _currentStep.asStateFlow()

    private val _activeGoalText = MutableStateFlow("")
    val activeGoalText: StateFlow<String> = _activeGoalText.asStateFlow()

    private var activeGoalJob: Job? = null
    @Volatile private var lastGeneratedMediaFile: java.io.File? = null
    @Volatile private var lastGeneratedMediaMime: String = "audio/mpeg"

    fun emergencyStop() {
        activeGoalJob?.cancel()
        activeGoalJob = null
        _isExecutingGoal.value = false
        _statusLog.value = "Mission Aborted by User"
    }

    /**
     * Spawns a NON-BLOCKING Background Sub-Agent so the user can keep talking freely in Live Call
     * while the sub-agent operates the phone with BOTH Accessibility UI Tree + Real Screen Vision Eyes.
     */
    fun dispatchBackgroundSubAgent(
        context: Context,
        userGoal: String,
        onCompleted: ((String) -> Unit)? = null
    ) {
        _activeSubAgentSummary.value = "Sub-Agent running: $userGoal (starting...)"
        executeDynamicGoal(
            context = context.applicationContext,
            userGoal = userGoal,
            speakCompletion = false,
            useVisionEyes = true,
            onGoalFinishedWithResult = { finalMsg ->
                _activeSubAgentSummary.value = ""
                onCompleted?.invoke(finalMsg)
            }
        )
    }

    fun getBackgroundStatusForLiveChat(): String {
        val summary = _activeSubAgentSummary.value
        return if (summary.isNotBlank()) {
            "[BACKGROUND SUB-AGENT LIVE STATUS: $summary | Latest step: ${_statusLog.value}]"
        } else ""
    }

    fun toggleAssistantMode(context: Context) {
        if (_isAssistantModeActive.value) {
            stopAssistantMode()
        } else {
            startAssistantMode(context)
        }
    }

    fun startAssistantMode(context: Context) {
        if (_isAssistantModeActive.value) return
        TitanAudioSessionManager.requestMicOwnership("TitanDynamicAgentLoop")
        _isAssistantModeActive.value = true
        _statusLog.value = "Autonomous Mode Active — Speak any task..."

        TitanInstantTtsEngine.speakWithPersona(
            context = context,
            rawText = "Ready. Tell me what to do on your phone.",
            onDone = {
                if (_isAssistantModeActive.value) {
                    listenForNextDynamicGoal(context)
                }
            }
        )
    }

    fun stopAssistantMode() {
        _isAssistantModeActive.value = false
        _isExecutingGoal.value = false
        activeGoalJob?.cancel()
        activeGoalJob = null
        TitanContinuousSpeechEngine.stopListening()
        TitanAudioSessionManager.releaseMicOwnership("TitanDynamicAgentLoop")
        _statusLog.value = "Autonomous Mode Stopped"
    }

    private fun listenForNextDynamicGoal(context: Context) {
        if (!_isAssistantModeActive.value) return
        TitanContinuousSpeechEngine.startContinuousListening(
            context = context,
            languageTag = "auto",
            pauseOnResultForLiveTurn = true,
            onPartial = { partial ->
                if (_isAssistantModeActive.value && !_isExecutingGoal.value && partial.isNotBlank()) {
                    _statusLog.value = "🗣️ \"$partial\""
                }
            },
            onResult = { goal ->
                if (_isAssistantModeActive.value && goal.isNotBlank()) {
                    executeDynamicGoal(context, goal)
                }
            }
        )
    }

    fun executeDynamicGoal(
        context: Context,
        userGoal: String,
        speakCompletion: Boolean = true,
        onGoalFinished: (() -> Unit)? = null,
        useVisionEyes: Boolean = true,
        onGoalFinishedWithResult: ((String) -> Unit)? = null
    ) {
        activeGoalJob?.cancel()
        _isExecutingGoal.value = true
        _activeGoalText.value = userGoal
        _currentStep.value = 0
        _missionLogs.value = emptyList()
        // Only pause speech engine when running standalone Assistant Mode (NOT when spawned as background sub-agent during Live Call!)
        if (onGoalFinishedWithResult == null) {
            TitanContinuousSpeechEngine.setPaused(true)
        }

        activeGoalJob = agentScope.launch {
            val stepHistory = mutableListOf<String>()
                val trainedShortcut = com.titan.ide.brain.TitanBrainMemoryEngine.findMatchingTrainedSkill(context, userGoal)
            var lastScreenHash = 0
            var lastVisualHash = 0L
            var lastPackage = ""
            var consecutiveSameScreen = 0
            var rejectedFakeDoneCount = 0
            var pendingVerifierFeedback = ""
            var progressLedger = "Starting mission"
            var lastSpokenStepMs = 0L
            var finalReply = "Task completed."
            val activePersonaPrompt = com.titan.ide.brain.TitanCharacterModeManager.buildPersonaPrompt(context)
            val wakeLock = try {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "TitanIDE:DynamicAgentLoop")?.apply {
                    setReferenceCounted(false)
                    acquire(8 * 60 * 1000L)
                }
            } catch (_: Exception) { null }

            try {
                // FAST-PATH 0.1s INSTANT HARDWARE & OS REFLEX (Zero LLM wait!)
                val reflex = TitanInstantReflexExecutor.tryExecuteInstant(context, userGoal)
                if (reflex.handled) {
                    _currentStep.value = 1
                    _missionLogs.value = listOf(MissionStepLog(1, reflex.actionLabel, "Instant 0.1s OS Reflex", reflex.replyText))
                    stepHistory.add("${reflex.actionLabel}(Instant)")
                    finalReply = reflex.replyText
                } else {
                for (step in 1..MAX_STEPS) {
                    _currentStep.value = step
                    val svc = TitanAccessibilityService.instance
                    val activeRoot = svc?.getBestRootWindow() ?: svc?.rootInActiveWindow
                    val currentPackage = activeRoot?.packageName?.toString().orEmpty()
                    val screenTree = if (svc != null) {
                        TitanAgentComputerUse.getScreenPerceptionPrompt(svc)
                    } else {
                        "[Accessibility Service is OFF — you can still use OPEN_APP, CALL_NUMBER, OPEN_URL. If on-screen tapping is needed, return DONE asking the user to enable Titan Accessibility Service.]"
                    }

                    val packageChanged = step > 1 && currentPackage != lastPackage
                    lastPackage = currentPackage

                    // ACTIVE VISUAL EYES: Capture live screenshot on Step 1, app switches, every 2nd step,
                    // sparse UI trees (<12 lines), or whenever stuck!
                    var visualEyesBlock = ""
                    var visualChanged = false
                    // EVERY-STEP VISUAL EYES: Capture live screenshot on every step so agent genuinely sees the real screen!
                    val shouldUseEyes = useVisionEyes && svc != null
                    if (shouldUseEyes && svc != null) {
                        try {
                            val snap = TitanScreenVisionEngine.captureVisualSnapshot(svc)
                            if (snap != null) {
                                if (lastVisualHash != 0L) {
                                    visualChanged = TitanScreenVisionEngine.hammingDistance(lastVisualHash, snap.perceptualHash) >= 4
                                }
                                lastVisualHash = snap.perceptualHash
                                val dm = context.resources.displayMetrics
                                val vis = TitanScreenVisionEngine.describeScreenForGoal(
                                    context = context,
                                    jpegBase64 = snap.jpegBase64,
                                    goal = userGoal,
                                    screenWidth = dm.widthPixels,
                                    screenHeight = dm.heightPixels,
                                    onDeviceSummary = snap.onDeviceVisualSummary,
                                    currentProgress = progressLedger
                                )
                                val diffTag = if (step > 1) {
                                    if (visualChanged) " [Visual frame CHANGED since last step]" else " [Visual frame UNCHANGED since last step]"
                                } else ""
                                if (vis.isNotBlank()) {
                                    visualEyesBlock = "\nLIVE VISUAL SCREENSHOT EYES$diffTag:\n$vis\n"
                                }
                            }
                        } catch (_: Exception) {}
                    }

                    val screenHash = (currentPackage + "|" + screenTree).hashCode()
                    if (step > 1 && screenHash == lastScreenHash && !visualChanged) {
                        consecutiveSameScreen++
                    } else {
                        consecutiveSameScreen = 0
                    }
                    lastScreenHash = screenHash

                    val reflectionWarning = buildString {
                        if (consecutiveSameScreen >= 2) {
                            append("\n⚠️ REFLECTION ALERT: Neither the UI tree nor visual screen changed for $consecutiveSameScreen steps! Do NOT repeat the same action. Try tapping exact (x,y), scrolling, waiting if generating, or pressing BACK.")
                        }
                        if (pendingVerifierFeedback.isNotBlank()) {
                            append("\n🛑 VERIFICATION REJECTED PREMATURE DONE: $pendingVerifierFeedback — DO NOT return DONE until EVERY part of the user's goal is visually confirmed completed on screen!")
                            pendingVerifierFeedback = ""
                        }
                    }

                    val shortPkg = currentPackage.substringAfterLast('.').ifBlank { "OS" }
                    _statusLog.value = "👁️ Step $step/$MAX_STEPS ($shortPkg)"
                    if (_activeSubAgentSummary.value.isNotBlank()) {
                        _activeSubAgentSummary.value = "Watching screen & working on '$userGoal' — Step $step/$MAX_STEPS ($shortPkg)"
                    }

                    val agentPrompt = """
                        You are Titan Universal Autonomous Android Agent. You have ZERO hardcoded scripts — reason dynamically from the live Accessibility UI tree to complete ANY user goal on the phone.
                        $activePersonaPrompt
                        USER GOAL: "$userGoal"
                        ${if (!trainedShortcut.isNullOrBlank()) "TRAINED NEURAL BRAIN FAST-PATH: $trainedShortcut" else ""}
                        STEP: $step of $MAX_STEPS
                        ACTIVE APP PACKAGE: ${currentPackage.ifBlank { "unknown" }}
                        PROGRESS LEDGER: $progressLedger
                        HISTORY: ${stepHistory.takeLast(24).joinToString(" -> ").ifBlank { "None" }}$reflectionWarning

                        LIVE SCREEN ELEMENTS (#index, Type, Label, Center XY):
                        $screenTree$visualEyesBlock

                        Pick the SINGLE NEXT atomic action to advance toward the goal.
                        Universal JSON Actions:
                        1. {"action":"OPEN_APP","app":"app name or package"}
                        2. {"action":"CLICK_TEXT","target":"#index or visible text/content-desc"}
                        3. {"action":"TAP_XY","x":540,"y":1200}
                        4. {"action":"LONG_PRESS_XY","x":540,"y":1200}
                        5. {"action":"SWIPE","x1":540,"y1":1600,"x2":540,"y2":500,"ms":300}
                        6. {"action":"TYPE_TEXT","text":"text to type","submit":false} or {"action":"CLICK_AND_TYPE","target":"#index or field label","text":"text to type","submit":true} or {"action":"PRESS_ENTER"}
                        7. {"action":"SCROLL_DOWN"} or {"action":"SCROLL_UP"}
                        8. {"action":"PRESS_BACK"} or {"action":"PRESS_HOME"} or {"action":"PRESS_RECENTS"}
                        9. {"action":"OPEN_NOTIFICATIONS"} or {"action":"OPEN_QUICK_SETTINGS"}
                        10. {"action":"CALL_NUMBER","number":"+91..."}
                        11. {"action":"OPEN_URL","url":"https://..."}
                        12. {"action":"READ_NOTIFICATIONS"} or {"action":"REPLY_NOTIFICATION","target":"sender","text":"reply"}
                        13. {"action":"GET_DEVICE_STATUS"}
                        14. {"action":"SET_BRIGHTNESS","percent":50} or {"action":"SET_VOLUME","percent":60,"stream":"media"}
                        15. {"action":"TOGGLE_FLASHLIGHT","enable":true} or {"action":"TOGGLE_DND","enable":true}
                        16. {"action":"SET_ALARM","hour":7,"minute":0,"message":"Wake up"}
                        17. {"action":"SEND_SMS","number":"+91...","message":"text"}
                        18. {"action":"LOCK_SCREEN"}
                        19. {"action":"WAIT","ms":4000} (short fixed pause up to 15000ms)
                        20. {"action":"WAIT_FOR_CHANGE","max_seconds":40,"reason":"waiting for image/video generation, page load, or download to finish"} (SMART POLL: watches live screen every 3s without wasting steps and wakes immediately when the result appears!)
                        21. {"action":"GENERATE_BROADCAST_MEDIA","topic":"any topic","format":"audio or video"}
                        22. {"action":"GENERATE_IMAGE","prompt":"detailed English image prompt"}
                        23. {"action":"PLAY_LAST_MEDIA"}
                        24. {"action":"SHARE_LAST_MEDIA","package":"com.whatsapp or org.telegram.messenger or empty for chooser"}
                        25. {"action":"SHARE_LATEST_DOWNLOAD","package":"com.whatsapp or org.telegram.messenger or empty for chooser","media_type":"image or video or audio or any"} (automatically grabs the newest file downloaded/saved on the phone in the last 15 mins and opens Share directly into the target app!)
                        26. {"action":"DONE","reply":"short natural confirmation in the user's exact language and active Character Mode tone"}

                        STRICT LONG-TASK & HONESTY RULES:
                        - Include a concise "progress":"step1 [done] | step2 [active] | step3 [pending]" field in your JSON on every step so you never forget earlier or remaining parts of a long multi-app request.
                        - Whenever ANY app is generating an image/video, loading a response, or downloading a file, ALWAYS use WAIT_FOR_CHANGE (e.g. max_seconds: 35-45) until you visually see the finished result on screen! NEVER tap away or return DONE while something is still loading/generating.
                        - NEVER return DONE unless EVERY SINGLE PART of the user's goal is visibly completed on screen. If something is genuinely blocked or impossible, explain honestly what failed instead of claiming success.
                        HUMAN LIVE COMMENTARY: You may optionally add "say":"short 3-8 word natural update in the user's language and active Character Mode" ONLY on meaningful milestones (opening an app, finding a contact, typing/sending a message) so you talk naturally like a real human while working. Omit "say" on minor taps/scrolls.
                        Reply ONLY with one valid JSON object. No markdown, no extra text.
                    """.trimIndent()

                    val aiRaw = TitanDirectEngine.executeChat(
                        context = context,
                        modelId = "gemini-3.5-flash-lite",
                        messages = listOf(ChatMessage(sender = SenderRole.USER, content = agentPrompt))
                    )

                    val json = extractJsonObject(aiRaw)
                    if (json == null) {
                        stepHistory.add("S$step:ParseRetry")
                        if (step >= 3 && stepHistory.takeLast(3).all { it.contains("ParseRetry") }) {
                            finalReply = "Unable to read screen. Please try again."
                            break
                        }
                        delay(500L)
                        continue
                    }

                    val action = json.optString("action", "").uppercase()
                    val liveSay = json.optString("say", "").trim()
                    val nextProgress = json.optString("progress", "").trim()
                    if (nextProgress.isNotBlank()) progressLedger = nextProgress.take(260)
                    _statusLog.value = if (liveSay.isNotBlank()) "🗣️ $liveSay" else "⚡ Step $step: $action"

                    if (action == "DONE") {
                        val proposedReply = json.optString("reply", finalReply)
                        val hasRealAction = stepHistory.any { h ->
                            !h.startsWith("WAIT") && !h.startsWith("S") && !h.startsWith("GET_DEVICE_STATUS")
                        }
                        val isErrorOrBlockedReply = proposedReply.contains("Accessibility", ignoreCase = true) ||
                            proposedReply.contains("not installed", ignoreCase = true) ||
                            proposedReply.contains("unable", ignoreCase = true) ||
                            proposedReply.contains("failed", ignoreCase = true) ||
                            proposedReply.contains("পারিনি") ||
                            proposedReply.contains("অন করুন")

                        // ANTI-FAKE-DONE GUARD #1: Reject claiming success on Step 1 with ZERO executed actions!
                        if (!hasRealAction && !isErrorOrBlockedReply && rejectedFakeDoneCount < 2 && svc != null) {
                            rejectedFakeDoneCount++
                            pendingVerifierFeedback = "You have executed ZERO actions so far and are still in $shortPkg. Actually open the required app and perform the task step-by-step!"
                            stepHistory.add("REJECTED_PREMATURE_DONE(no actions yet)")
                            delay(400L)
                            continue
                        }

                        // ANTI-FAKE-DONE GUARD #2: Strict Final Screen + History Proof Check before accepting DONE!
                        if (hasRealAction && !isErrorOrBlockedReply && rejectedFakeDoneCount < 2 && svc != null) {
                            val verifyTree = TitanAgentComputerUse.getScreenPerceptionPrompt(svc)
                            val verifySnap = if (useVisionEyes) TitanScreenVisionEngine.captureVisualSnapshot(svc) else null
                            val verifyPrompt = """
                                Strict Task Completion Auditor for Android Agent.
                                USER GOAL: "$userGoal"
                                EXECUTED STEPS SO FAR: ${stepHistory.joinToString(" -> ")}
                                CURRENT FOREGROUND APP: ${svc.rootInActiveWindow?.packageName?.toString().orEmpty()}
                                CURRENT SCREEN VISUAL: ${verifySnap?.onDeviceVisualSummary.orEmpty()}
                                CURRENT SCREEN ELEMENTS:
                                ${verifyTree.take(1800)}

                                Did the agent ACTUALLY finish EVERY SINGLE PART of the user's goal (for example, if asked to generate/find an image AND send it to a friend, was it BOTH created AND actually sent to that friend)?
                                Reply ONLY with JSON: {"verified":true} OR {"verified":false,"missing":"exact remaining step still needed"}
                            """.trimIndent()
                            val verifyRaw = try {
                                TitanDirectEngine.executeChat(
                                    context = context,
                                    modelId = "gemini-3.5-flash-lite",
                                    messages = listOf(ChatMessage(sender = SenderRole.USER, content = verifyPrompt))
                                )
                            } catch (_: Exception) { "" }
                            val verifyJson = extractJsonObject(verifyRaw)
                            if (verifyJson != null && !verifyJson.optBoolean("verified", true)) {
                                rejectedFakeDoneCount++
                                val missing = verifyJson.optString("missing", "Remaining part of the user's goal is not finished yet.")
                                pendingVerifierFeedback = missing
                                _statusLog.value = "👁️ Verifying: $missing"
                                stepHistory.add("VERIFIER_CONTINUE($missing)")
                                delay(500L)
                                continue
                            }
                        }

                        finalReply = proposedReply
                        break
                    }

                    // Human-like live voice narration while continuing screen execution without blocking!
                    val nowStepMs = System.currentTimeMillis()
                    if (speakCompletion && liveSay.isNotBlank() && (nowStepMs - lastSpokenStepMs) >= 3200L && !TitanInstantTtsEngine.isSpeaking) {
                        lastSpokenStepMs = nowStepMs
                        TitanInstantTtsEngine.speakWithPersona(context = context, rawText = liveSay)
                    }

                    val thoughtText = json.optString("thought", liveSay.ifBlank { "Executing $action on $shortPkg" })
                    val isWaitAction = action == "WAIT" || action == "WAIT_FOR_CHANGE"
                    val outcome = if (!isWaitAction && consecutiveSameScreen >= 3 && stepHistory.lastOrNull()?.startsWith(action) == true) {
                        // Auto-recovery if stuck repeating the same action 3+ times on an unchanged screen
                        if (svc != null) {
                            val dm = context.resources.displayMetrics
                            TitanAgentComputerUse.swipeSuspend(
                                svc,
                                dm.widthPixels * 0.5f, dm.heightPixels * 0.72f,
                                dm.widthPixels * 0.5f, dm.heightPixels * 0.30f,
                                320L
                            )
                        }
                        "AutoRecovery(Scrolled to unblock stuck screen)"
                    } else {
                        executeSingleAction(context, svc, json)
                    }

                    stepHistory.add("$action($outcome)")
                    _missionLogs.value = _missionLogs.value + MissionStepLog(
                        step = step,
                        action = action,
                        thought = thoughtText,
                        outcome = outcome
                    )

                    // Smart settle wait based on action type so UI finishes transitioning before next observation
                    when (action) {
                        "OPEN_APP", "OPEN_URL" -> {
                            val startWait = System.currentTimeMillis()
                            while (System.currentTimeMillis() - startWait < 2100L) {
                                delay(250L)
                                val newPkg = (svc?.getBestRootWindow() ?: svc?.rootInActiveWindow)?.packageName?.toString().orEmpty()
                                if (newPkg.isNotBlank() && newPkg != currentPackage) {
                                    delay(450L)
                                    break
                                }
                            }
                        }
                        "CLICK_TEXT", "TAP_XY", "LONG_PRESS_XY" -> delay(800L)
                        "TYPE_TEXT", "CLICK_AND_TYPE", "PRESS_ENTER" -> delay(550L)
                        "SCROLL_DOWN", "SCROLL_UP", "SWIPE" -> delay(700L)
                        "WAIT", "WAIT_FOR_CHANGE" -> {}
                        else -> delay(650L)
                    }
                }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Dynamic agent error: ${e.message}", e)
                finalReply = "Task failed: ${e.message}"
            } finally {
                try { if (wakeLock?.isHeld == true) wakeLock.release() } catch (_: Exception) {}
                _isExecutingGoal.value = false
                withContext(Dispatchers.Main) {
                    _statusLog.value = "✅ $finalReply"
                    if (stepHistory.isNotEmpty() && !finalReply.startsWith("Task failed")) {
                        com.titan.ide.brain.TitanBrainMemoryEngine.recordTrainedSkill(
                            context = context,
                            userGoal = userGoal,
                            actionSteps = stepHistory.joinToString(" -> "),
                            outcomeSummary = finalReply
                        )
                    }
                    onGoalFinishedWithResult?.invoke(finalReply)
                    if (speakCompletion && finalReply.isNotBlank()) {
                        TitanInstantTtsEngine.speakWithPersona(
                            context = context,
                            rawText = finalReply,
                            onDone = {
                                if (onGoalFinished != null) {
                                    onGoalFinished()
                                } else if (_isAssistantModeActive.value) {
                                    TitanContinuousSpeechEngine.setPaused(false)
                                }
                            }
                        )
                    } else {
                        if (onGoalFinished != null) {
                            onGoalFinished()
                        } else if (_isAssistantModeActive.value) {
                            TitanContinuousSpeechEngine.setPaused(false)
                        }
                    }
                }
            }
        }
    }

    private suspend fun executeSingleAction(
        context: Context,
        svc: TitanAccessibilityService?,
        json: JSONObject
    ): String {
        return when (json.optString("action", "").uppercase()) {
            "OPEN_APP" -> {
                val app = json.optString("app", json.optString("package", ""))
                val ok = TitanAgentComputerUse.launchApp(context, app)
                if (ok) "Opened $app" else (svc?.openApp(app) ?: "App not found: $app")
            }
            "CLICK_TEXT" -> {
                val target = json.optString("target", "")
                if (svc == null) "Accessibility OFF"
                else if (TitanAgentComputerUse.clickNodeSmartSuspend(svc, target)) "Clicked $target"
                else svc.clickNodeByTextOrId(target)
            }
            "TAP_XY" -> {
                val x = json.optDouble("x", 0.0).toFloat()
                val y = json.optDouble("y", 0.0).toFloat()
                if (svc == null) "Accessibility OFF"
                else {
                    TitanAgentComputerUse.tapAtSuspend(svc, x, y)
                    "Tapped(${x.toInt()},${y.toInt()})"
                }
            }
            "LONG_PRESS_XY" -> {
                val x = json.optDouble("x", 0.0).toFloat()
                val y = json.optDouble("y", 0.0).toFloat()
                if (svc == null) "Accessibility OFF"
                else {
                    TitanAgentComputerUse.longPressAtSuspend(svc, x, y)
                    "LongPressed(${x.toInt()},${y.toInt()})"
                }
            }
            "SWIPE" -> {
                val x1 = json.optDouble("x1", 540.0).toFloat()
                val y1 = json.optDouble("y1", 1500.0).toFloat()
                val x2 = json.optDouble("x2", 540.0).toFloat()
                val y2 = json.optDouble("y2", 500.0).toFloat()
                val ms = json.optLong("ms", 300L).coerceIn(100L, 1500L)
                if (svc == null) "Accessibility OFF"
                else {
                    TitanAgentComputerUse.swipeSuspend(svc, x1, y1, x2, y2, ms)
                    "Swiped"
                }
            }
            "TYPE_TEXT" -> {
                val txt = json.optString("text", "")
                val submit = json.optBoolean("submit", false)
                if (svc == null) "Accessibility OFF"
                else {
                    val ok = TitanAgentComputerUse.typeText(svc, txt, pressEnter = submit) || svc.autoInsertTextIntoFocusedField(txt)
                    if (ok) (if (submit) "Typed & Submitted" else "Typed") else "No editable field"
                }
            }
            "CLICK_AND_TYPE" -> {
                val target = json.optString("target", "")
                val txt = json.optString("text", "")
                val submit = json.optBoolean("submit", false)
                if (svc == null) "Accessibility OFF"
                else {
                    if (target.isNotBlank()) {
                        TitanAgentComputerUse.clickNodeSmartSuspend(svc, target)
                        delay(420L)
                    }
                    val ok = TitanAgentComputerUse.typeText(svc, txt, pressEnter = submit) || svc.autoInsertTextIntoFocusedField(txt)
                    if (ok) (if (submit) "Clicked, Typed & Submitted" else "Clicked & Typed") else "Field click ok, type failed"
                }
            }
            "PRESS_ENTER" -> {
                if (svc == null) "Accessibility OFF"
                else if (TitanAgentComputerUse.pressEnter(svc)) "Pressed Enter" else "IME Enter unavailable"
            }
            "SCROLL_DOWN" -> {
                if (svc == null) "Accessibility OFF"
                else {
                    val dm = context.resources.displayMetrics
                    TitanAgentComputerUse.swipeSuspend(svc, dm.widthPixels * 0.5f, dm.heightPixels * 0.78f, dm.widthPixels * 0.5f, dm.heightPixels * 0.22f, 320L)
                    "ScrolledDown"
                }
            }
            "SCROLL_UP" -> {
                if (svc == null) "Accessibility OFF"
                else {
                    val dm = context.resources.displayMetrics
                    TitanAgentComputerUse.swipeSuspend(svc, dm.widthPixels * 0.5f, dm.heightPixels * 0.25f, dm.widthPixels * 0.5f, dm.heightPixels * 0.80f, 320L)
                    "ScrolledUp"
                }
            }
            "PRESS_BACK" -> {
                svc?.triggerGoBack()
                "Back"
            }
            "PRESS_HOME" -> {
                svc?.triggerGoHome()
                "Home"
            }
            "PRESS_RECENTS" -> {
                svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                "Recents"
            }
            "OPEN_NOTIFICATIONS" -> {
                svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                "Notifications"
            }
            "OPEN_QUICK_SETTINGS" -> {
                svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                "QuickSettings"
            }
            "CALL_NUMBER" -> {
                val num = json.optString("number", "").trim()
                if (num.isBlank()) "No number"
                else try {
                    context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Calling $num"
                } catch (_: Exception) {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Dialer $num"
                }
            }
            "OPEN_URL" -> {
                val url = json.optString("url", "").trim()
                if (url.isBlank()) "No URL"
                else try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Opened URL"
                } catch (e: Exception) {
                    "URL error: ${e.message}"
                }
            }
            "READ_NOTIFICATIONS" -> {
                TitanNotificationListenerService.getSummaryForAi(12)
            }
            "REPLY_NOTIFICATION" -> {
                val target = json.optString("target", json.optString("sender", ""))
                val msg = json.optString("text", json.optString("message", ""))
                TitanNotificationListenerService.replyToNotification(context, target, msg)
            }
            "GET_DEVICE_STATUS" -> {
                TitanSystemTelemetry.formatTelemetryForAi(context)
            }
            "SET_BRIGHTNESS" -> {
                val pct = json.optInt("percent", 50)
                TitanSystemTelemetry.setBrightnessPercent(context, pct)
            }
            "SET_VOLUME" -> {
                val pct = json.optInt("percent", 50)
                val stream = json.optString("stream", "media")
                svc?.setVolumeLevel(pct, stream) ?: "Accessibility OFF"
            }
            "TOGGLE_FLASHLIGHT" -> {
                val en = json.optBoolean("enable", true)
                svc?.toggleFlashlight(en)
                if (en) "Flashlight ON" else "Flashlight OFF"
            }
            "TOGGLE_DND" -> {
                val en = json.optBoolean("enable", true)
                TitanSystemTelemetry.toggleDoNotDisturb(context, en)
            }
            "SET_ALARM" -> {
                val h = json.optInt("hour", 7)
                val m = json.optInt("minute", 0)
                val msg = json.optString("message", "Titan Alarm")
                svc?.setAlarm(h, m, msg) ?: "Accessibility OFF"
            }
            "SEND_SMS" -> {
                val num = json.optString("number", "").trim()
                val msg = json.optString("message", json.optString("text", "")).trim()
                if (num.isBlank() || msg.isBlank()) "Missing SMS number or text"
                else try {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault().sendTextMessage(num, null, msg, null, null)
                    "SMS sent to $num"
                } catch (e: Exception) {
                    "SMS error: ${e.message}"
                }
            }
            "LOCK_SCREEN" -> {
                svc?.lockPhone() ?: "Accessibility OFF"
            }
            "GENERATE_BROADCAST_MEDIA" -> {
                val topic = json.optString("topic", _activeGoalText.value)
                val fmt = json.optString("format", "audio").lowercase()
                val wantsVideo = fmt.contains("video")
                _statusLog.value = "🎙️ Dynamically generating ${if (wantsVideo) "Broadcast Video" else "2-Voice Broadcast Audio"}..."
                val (file, summary) = TitanBroadcastAutopilot.generateBroadcastFileSync(context, topic, wantsVideo)
                if (file != null) {
                    lastGeneratedMediaFile = file
                    lastGeneratedMediaMime = if (file.name.endsWith(".mp4")) "video/mp4" else "audio/mpeg"
                }
                summary
            }
            "GENERATE_IMAGE" -> {
                val prompt = json.optString("prompt", _activeGoalText.value)
                _statusLog.value = "🎨 Dynamically generating image..."
                val url = TitanDirectEngine.generateImageDirect(context, prompt)
                if (!url.isNullOrBlank()) {
                    try {
                        val req = okhttp3.Request.Builder().url(url).get().build()
                        val bytes = okhttp3.OkHttpClient().newCall(req).execute().use { it.body?.bytes() }
                        if (bytes != null && bytes.size > 500) {
                            val out = java.io.File(context.cacheDir, "titan_agent_img_${System.currentTimeMillis()}.jpg")
                            out.writeBytes(bytes)
                            lastGeneratedMediaFile = out
                            lastGeneratedMediaMime = "image/jpeg"
                            "Generated image: ${out.name}"
                        } else "Image download empty"
                    } catch (e: Exception) { "Image save error: ${e.message}" }
                } else "Image generation failed"
            }
            "PLAY_LAST_MEDIA" -> {
                val f = lastGeneratedMediaFile
                if (f != null && f.exists()) {
                    TitanBroadcastAutopilot.playAudioFile(f.absolutePath)
                    "Playing ${f.name}"
                } else "No generated media file to play"
            }
            "SHARE_LAST_MEDIA" -> {
                val f = lastGeneratedMediaFile
                val pkg = json.optString("package", "").trim()
                if (f != null && f.exists()) {
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", f)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = lastGeneratedMediaMime
                            putExtra(Intent.EXTRA_STREAM, uri)
                            if (pkg.isNotBlank()) setPackage(pkg)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(intent)
                        "Opened share for ${f.name} -> ${pkg.ifBlank { "chooser" }}"
                    } catch (e: Exception) { "Share failed: ${e.message}" }
                } else "No generated media file to share"
            }
            "WAIT" -> {
                val ms = json.optLong("ms", 2000L).coerceIn(300L, 15000L)
                delay(ms)
                "Waited ${ms}ms"
            }
            "WAIT_FOR_CHANGE" -> {
                val maxSec = json.optInt("max_seconds", 35).coerceIn(5, 60)
                val reason = json.optString("reason", "loading/generating")
                val initialTreeHash = if (svc != null) TitanAgentComputerUse.getScreenPerceptionPrompt(svc).hashCode() else 0
                val initialSnapHash = if (svc != null) (TitanScreenVisionEngine.captureVisualSnapshot(svc)?.perceptualHash ?: 0L) else 0L
                val startMs = System.currentTimeMillis()
                var changed = false
                while ((System.currentTimeMillis() - startMs) < maxSec * 1000L) {
                    val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                    _statusLog.value = "⏳ Waiting ($elapsedSec/${maxSec}s): $reason"
                    delay(3000L)
                    if (svc != null) {
                        val curTreeHash = TitanAgentComputerUse.getScreenPerceptionPrompt(svc).hashCode()
                        val curSnap = TitanScreenVisionEngine.captureVisualSnapshot(svc)
                        val visualDiff = if (initialSnapHash != 0L && curSnap != null) {
                            TitanScreenVisionEngine.hammingDistance(initialSnapHash, curSnap.perceptualHash) >= 6
                        } else false
                        if (curTreeHash != initialTreeHash || visualDiff) {
                            changed = true
                            delay(1000L)
                            break
                        }
                    }
                }
                val totalSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                if (changed) "Screen updated after ${totalSec}s ($reason)" else "Waited ${totalSec}s (still loading/unchanged)"
            }
            "SHARE_LATEST_DOWNLOAD" -> {
                val pkg = json.optString("package", "").trim()
                val mediaType = json.optString("media_type", "any").lowercase()
                shareLatestDeviceFile(context, pkg, mediaType)
            }
            else -> "Unknown"
        }
    }

    private fun shareLatestDeviceFile(context: Context, targetPackage: String, mediaType: String): String {
        val cutoffMs = System.currentTimeMillis() - (15 * 60 * 1000L)
        var newestFile: java.io.File? = null
        var newestUri: Uri? = null
        var newestMime = when {
            mediaType.contains("image") -> "image/*"
            mediaType.contains("video") -> "video/*"
            mediaType.contains("audio") -> "audio/*"
            else -> "*/*"
        }

        try {
            val collection = when {
                mediaType.contains("image") -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                mediaType.contains("video") -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                mediaType.contains("audio") -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> android.provider.MediaStore.Files.getContentUri("external")
            }
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.MIME_TYPE,
                android.provider.MediaStore.MediaColumns.DATE_MODIFIED
            )
            context.contentResolver.query(
                collection,
                projection,
                "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} >= ?",
                arrayOf((cutoffMs / 1000L).toString()),
                "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val mime = c.getString(1)
                    newestUri = android.content.ContentUris.withAppendedId(collection, id)
                    if (!mime.isNullOrBlank()) newestMime = mime
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore query notice: ${e.message}")
        }

        if (newestUri == null) {
            val dirs = listOfNotNull(
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES),
                java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "ChatGPT"),
                java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DCIM), "Screenshots")
            )
            val candidates = mutableListOf<java.io.File>()
            for (d in dirs) {
                if (d.exists() && d.isDirectory) {
                    d.listFiles()?.filter { it.isFile && it.lastModified() >= cutoffMs && it.length() > 1024 }?.forEach { f ->
                        val n = f.name.lowercase()
                        val matches = when {
                            mediaType.contains("image") -> n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
                            mediaType.contains("video") -> n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm")
                            mediaType.contains("audio") -> n.endsWith(".mp3") || n.endsWith(".wav") || n.endsWith(".m4a")
                            else -> true
                        }
                        if (matches) candidates.add(f)
                    }
                }
            }
            newestFile = candidates.maxByOrNull { it.lastModified() }
            if (newestFile != null) {
                newestUri = try {
                    androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", newestFile)
                } catch (_: Exception) { null }
                val n = newestFile.name.lowercase()
                newestMime = when {
                    n.endsWith(".png") -> "image/png"
                    n.endsWith(".webp") -> "image/webp"
                    n.endsWith(".jpg") || n.endsWith(".jpeg") -> "image/jpeg"
                    n.endsWith(".mp4") -> "video/mp4"
                    n.endsWith(".mp3") -> "audio/mpeg"
                    else -> newestMime
                }
            }
        }

        val uriToShare = newestUri ?: return "No recently downloaded file found (last 15m). Tap Download/Save first or attach via Gallery."
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = newestMime
                putExtra(Intent.EXTRA_STREAM, uriToShare)
                if (targetPackage.isNotBlank()) setPackage(targetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            "Shared latest file (${newestFile?.name ?: newestMime}) -> ${targetPackage.ifBlank { "chooser" }}"
        } catch (e: Exception) {
            "Share latest file error: ${e.message}"
        }
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        return try {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start != -1 && end > start) JSONObject(cleaned.substring(start, end + 1)) else null
        } catch (_: Exception) { null }
    }
}
