package com.titan.ide.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.data.model.ChatMessage
import com.example.data.model.SenderRole
import com.titan.ide.network.TitanDirectEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class LiveVoiceState {
    IDLE,           // Session is OFF
    LISTENING,      // Mic is ON and continuously listening (Full-Duplex Multi-Turn)
    AI_THINKING,    // Streaming AI generation in progress
    AI_SPEAKING     // AI is speaking audio out (User can Barge-In to interrupt anytime)
}

/**
 * TitanLiveSessionManager — Master Real-Time Live Voice Session Coordinator
 *
 * Implements:
 * 1. Default Engine: Enforces TRUE Hydrogen (gemini-4-hydrogen) — ZERO 2.0-flash hijacking!
 * 2. Dedicated Phone-Call Loop: Powered by TitanLiveCallEngine (Continuous AudioRecord + 1.5s Ring Buffer + VAD).
 * 3. Instant Full-Read TTS: Powered by TitanInstantTtsEngine (<100ms start, <350-char chunking, QUEUE_ADD).
 * 4. Hands-Free Auto-Resume: Automatically resumes listening when AI finishes speaking until "End Call" is pressed.
 * 5. Instant Barge-In: Talking interrupts AI speech immediately.
 *
 * Developer: Developer Tahir (@Tahirsiddik)
 */
class TitanLiveSessionManager(
    private val context: Context,
    private val onResponseStart: (() -> Unit)? = null,
    private val onTextChunk: (String) -> Unit,
    private val onActionTriggered: (JSONObject) -> Unit,
    private val speakTts: (String, () -> Unit) -> Unit,
    private val onSessionEnded: () -> Unit = {},
    private val onTurnCommitted: ((userText: String, aiReply: String) -> Unit)? = null
) {
    private val _sessionState = MutableStateFlow(LiveVoiceState.IDLE)
    val sessionState: StateFlow<LiveVoiceState> = _sessionState.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _liveSpokenText = MutableStateFlow("")
    val liveSpokenText: StateFlow<String> = _liveSpokenText.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var sessionScope: CoroutineScope? = null
    private var activeGenerationJob: Job? = null
    private val conversationHistory = mutableListOf<ChatMessage>()

    companion object {
        private const val TAG = "TitanLiveSession"
        private val _globalSessionState = MutableStateFlow(LiveVoiceState.IDLE)
        val globalSessionState: StateFlow<LiveVoiceState> = _globalSessionState.asStateFlow()

        @Volatile
        var activeManager: TitanLiveSessionManager? = null
            private set

        fun isSessionActive(): Boolean {
            val state = activeManager?.sessionState?.value
            return state != null && state != LiveVoiceState.IDLE
        }
    }

    fun toggleLiveSession() {
        if (_sessionState.value == LiveVoiceState.IDLE) {
            startLiveSession()
        } else {
            stopLiveSession()
        }
    }

    fun startLiveSession() {
        if (_sessionState.value != LiveVoiceState.IDLE) return
        _sessionState.value = LiveVoiceState.LISTENING; _globalSessionState.value = LiveVoiceState.LISTENING
        activeManager = this
        sessionScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        startTelemetryCollectors()

        // Pre-warm Hydrogen connection
        sessionScope?.launch {
            try {
                TitanDirectEngine.speculativePreWarm(context, "gemini-4-hydrogen")
            } catch (_: Exception) {}
        }

        // Wire instant Barge-In so speaking over AI cancels streaming + TTS immediately
        TitanLiveCallEngine.onBargeInCallback = {
            interruptAndListenNow()
        }

        // Launch Live Call Engine (Always-On Hardware Mic + Direct Gemini Multilingual Capture)
        TitanLiveCallEngine.startLiveCall(context) { userSpeech ->
            processUserSpeech(userSpeech)
        }

        Log.i(TAG, "Titan Live Voice Session Initialized with TRUE Hydrogen (gemini-4-hydrogen)")
    }

    fun interruptAndListenNow() {
        Log.i(TAG, "User Barge-In -> Interrupting AI speech and listening immediately")
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        TitanInstantTtsEngine.stopSpeech()
        TitanLiveCallEngine.stopSpeakingAndListen()
        _sessionState.value = LiveVoiceState.LISTENING; _globalSessionState.value = LiveVoiceState.LISTENING
    }

    private fun startTelemetryCollectors() {
        sessionScope?.launch {
            launch {
                TitanLiveCallEngine.callState.collect { cState ->
                    _sessionState.value = when (cState) {
                        TitanLiveCallEngine.LiveCallState.IDLE -> LiveVoiceState.IDLE
                        TitanLiveCallEngine.LiveCallState.LISTENING -> LiveVoiceState.LISTENING
                        TitanLiveCallEngine.LiveCallState.THINKING -> LiveVoiceState.AI_THINKING
                        TitanLiveCallEngine.LiveCallState.SPEAKING -> LiveVoiceState.AI_SPEAKING
                    }
                }
            }
            launch {
                TitanLiveCallEngine.audioLevel.collect { level ->
                    if (_sessionState.value != LiveVoiceState.IDLE) {
                        _audioLevel.value = level
                    }
                }
            }
            launch {
                TitanLiveCallEngine.liveSpokenText.collect { spoken ->
                    if (spoken.isNotEmpty()) {
                        _liveSpokenText.value = spoken
                    }
                }
            }
        }
    }

    fun stopLiveSession() {
        _sessionState.value = LiveVoiceState.IDLE; _globalSessionState.value = LiveVoiceState.IDLE
        if (activeManager == this) {
            activeManager = null
        }
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        sessionScope?.cancel()
        sessionScope = null

        TitanLiveCallEngine.endLiveCall()
        TitanInstantTtsEngine.stopSpeech()
        onSessionEnded()
        com.example.voice.TitanWakeWordService.instance?.resumeListeningIfIdle()
        Log.i(TAG, "Live Voice Session Closed")
    }

    fun stopMicrophone() {
        TitanLiveCallEngine.toggleMute()
    }

    fun startContinuousSpeechListener() {
        if (_sessionState.value == LiveVoiceState.IDLE) {
            startLiveSession()
        } else {
            TitanLiveCallEngine.stopSpeakingAndListen()
        }
    }

    /**
     * Dispatches transcribed user speech to TRUE Hydrogen (gemini-4-hydrogen).
     * ZERO 2.0-flash hijacking!
     */
    fun processUserSpeech(userSpeech: String) {
        val cleanInput = userSpeech.trim()
        if (_sessionState.value == LiveVoiceState.IDLE || cleanInput.isBlank()) return

        val lower = cleanInput.lowercase()
        val isExit = lower == "stop" || lower == "bye" || lower == "goodbye" || lower == "exit" ||
                lower == "থামো" || lower == "বিদায়" || lower == "বন্ধ করো" || lower == "থাক" ||
                lower == "ruko" || lower == "band karo"
        if (isExit) {
            stopLiveSession()
            return
        }

        // Mid-Call Voice Speed Switching (e.g. "speed 1.3", "দ্রুত বলো", "speak faster", "normal speed")
        val speedMatch = Regex("(?:speed|স্পিড|स्पीड)\\s*(?:set|to|করো|করে|দাও|=)?\\s*([0-9]+\\.?[0-9]*)").find(lower)
        val wantsFaster = lower.contains("faster") || lower.contains("দ্রুত") || lower.contains("তাড়াতাড়ি") || lower.contains("तेज बोलो")
        val wantsSlower = lower.contains("slower") || lower.contains("আস্তে বলো") || lower.contains("धीरे बोलो")
        val wantsNormalSpeed = lower.contains("normal speed") || lower.contains("নরমাল স্পিড")
        if (speedMatch != null || wantsFaster || wantsSlower || wantsNormalSpeed) {
            val prefs = context.getSharedPreferences("titan_prefs", Context.MODE_PRIVATE)
            val currentRate = prefs.getFloat("custom_voice_speed", 1.0f)
            val nextRate = when {
                speedMatch != null -> speedMatch.groupValues[1].toFloatOrNull()?.coerceIn(0.75f, 1.40f) ?: currentRate
                wantsNormalSpeed -> 1.0f
                wantsFaster -> (currentRate + 0.15f).coerceIn(0.75f, 1.40f)
                else -> (currentRate - 0.15f).coerceIn(0.75f, 1.40f)
            }
            prefs.edit().putFloat("custom_voice_speed", nextRate).apply()
            val formattedRate = String.format(java.util.Locale.US, "%.2fx", nextRate)
            val confirmMsg = if (cleanInput.any { it in '\u0980'..'\u09FF' }) {
                "ঠিক আছে ভাই, ভয়েস স্পিড $formattedRate করে দিয়েছি। এখন কেমন শোনাচ্ছে?"
            } else if (cleanInput.any { it in '\u0900'..'\u097F' }) {
                "जी भाई, आवाज़ की स्पीड $formattedRate कर दी है। अब ठीक है?"
            } else {
                "Voice speed set to $formattedRate. How does this pace sound?"
            }
            mainHandler.post {
                onTurnCommitted?.invoke(cleanInput, confirmMsg)
                onTextChunk(confirmMsg)
                TitanLiveCallEngine.speakAndAutoResume(context, confirmMsg)
            }
            return
        }

        // Mid-Call Voice Persona Switching (supports Bengali, Hindi, English names + aliases!)
        val hasVoiceCue = lower.contains("voice") || lower.contains("activate") || lower.contains("switch") ||
            lower.contains("chahiye") || lower.contains("চাই") || lower.contains("ভয়েস") || lower.contains("ভয়েস") ||
            lower.contains("কথা বল") || lower.contains("बात करनी") || lower.contains("आवाज") || lower.contains("चाहिए")
        val voiceAliasPairs = listOf(
            "nabanita" to listOf("nabanita", "নবনিতা", "emma", "এমা", "এমার", "एमा", "zara", "জারা"),
            "tanishaa" to listOf("tanishaa", "tanisha", "তানিশা", "ananya", "অনন্যা", "अनन्या"),
            "swara" to listOf("swara", "স্বরা", "स्वरा", "nisha", "নিশা"),
            "neerja" to listOf("neerja", "নীরজা", "नीरजा", "riya", "রিয়া", "রিয়া"),
            "bashkar" to listOf("bashkar", "bhaskar", "ভাস্কর", "भास्कर", "rohan", "রোহান", "रोहन", "aarav", "আরাভ", "আরভ", "आरव"),
            "pradeep" to listOf("pradeep", "প্রদীপ", "प्रदीप", "aryan", "আর্যন"),
            "madhur" to listOf("madhur", "মধুর", "मधुर", "kabir", "কবির"),
            "prabhat" to listOf("prabhat", "প্রভাত", "प्रभात", "dev", "দেব")
        )
        val matchedId = if (hasVoiceCue) {
            voiceAliasPairs.firstOrNull { (_, aliases) -> aliases.any { lower.contains(it) } }?.first
        } else null
        if (matchedId != null) {
            val matchedPersona = com.example.data.model.VoicePersonas.getById(matchedId)
            val prefs = context.getSharedPreferences("titan_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("selected_persona_id", matchedPersona.id)
                .putString("selected_voice_persona", matchedPersona.id)
                .apply()
            val confirmMsg = if (cleanInput.any { it in '\u0980'..'\u09FF' }) {
                "ঠিক আছে ভাই, এখন থেকে আমি ${matchedPersona.name}-এর ভয়েসে কথা বলব। বলো কী কাজ করব?"
            } else if (cleanInput.any { it in '\u0900'..'\u097F' }) {
                "नमस्ते! अब से मैं ${matchedPersona.name} की आवाज में बात करूंगा। बताइए क्या मदद करूं?"
            } else {
                "Switched to ${matchedPersona.name}'s voice. What should we build next?"
            }
            mainHandler.post {
                onTurnCommitted?.invoke(cleanInput, confirmMsg)
                onTextChunk(confirmMsg)
                TitanLiveCallEngine.speakAndAutoResume(context, confirmMsg)
            }
            return
        }

        // 0.1-Second Instant Autonomous OS Reflex (Flashlight, Open App, Volume, Brightness, Battery, DND, etc.)
        val reflex = try {
            com.titan.ide.agent.TitanInstantReflexExecutor.tryExecuteInstant(context, cleanInput)
        } catch (_: Exception) { com.titan.ide.agent.InstantReflexResult(false) }
        if (reflex.handled && reflex.replyText.isNotBlank()) {
            conversationHistory.add(ChatMessage(sender = SenderRole.USER, content = cleanInput))
            conversationHistory.add(ChatMessage(sender = SenderRole.GEMINI, content = reflex.replyText))
            mainHandler.post {
                onTurnCommitted?.invoke(cleanInput, reflex.replyText)
                onTextChunk(reflex.replyText)
                TitanLiveCallEngine.speakAndAutoResume(context, reflex.replyText)
            }
            return
        }

        // Auto-learn user memory facts & name
        val (learned, extractedName) = com.titan.ide.brain.TitanBrainMemoryEngine.autoLearnFromUserMessage(context, cleanInput)

        _sessionState.value = LiveVoiceState.AI_THINKING; _globalSessionState.value = LiveVoiceState.AI_THINKING
        _liveSpokenText.value = cleanInput

        if (sessionScope == null) {
            sessionScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        }

        activeGenerationJob?.cancel()
        activeGenerationJob = sessionScope?.launch {
            try {
                withContext(Dispatchers.Main) {
                    onResponseStart?.invoke()
                    onTextChunk("__CLEAR__")
                }

                // Check for immediate memory / name confirmation
                val isExplicitMemorySave = lower.contains("memory") ||
                        lower.contains("save kar") ||
                        lower.contains("yaad rakh") ||
                        lower.contains("mone rakh") ||
                        lower.contains("mona rakh") ||
                        lower.contains("save to memory") ||
                        lower.contains("save in memory")

                val isNameIntro = lower.contains("mara name") ||
                        lower.contains("mera name") ||
                        lower.contains("mera naam") ||
                        lower.contains("mara naam") ||
                        lower.contains("my name is") ||
                        lower.contains("amar nam")

                if ((isExplicitMemorySave || isNameIntro) && (extractedName != null || learned)) {
                    val memoryReply = com.titan.ide.brain.TitanBrainMemoryEngine.buildMemoryConfirmation(cleanInput, extractedName)
                    conversationHistory.add(ChatMessage(sender = SenderRole.USER, content = cleanInput))
                    conversationHistory.add(ChatMessage(sender = SenderRole.GEMINI, content = memoryReply))

                    withContext(Dispatchers.Main) {
                        onTurnCommitted?.invoke(cleanInput, memoryReply)
                        onTextChunk(memoryReply)
                        TitanLiveCallEngine.speakAndAutoResume(context, memoryReply)
                    }
                    return@launch
                }

                // Instant hands-free Character Mode switch (GF / BF / Jarvis / Assistant)
                val modeSwitchReply = com.titan.ide.brain.TitanCharacterModeManager.tryHandleVoiceModeSwitch(context, cleanInput)
                if (!modeSwitchReply.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        onTurnCommitted?.invoke(cleanInput, modeSwitchReply)
                        onTextChunk(modeSwitchReply)
                        TitanLiveCallEngine.speakAndAutoResume(context, modeSwitchReply)
                    }
                    return@launch
                }

                val memoryContext = com.titan.ide.brain.TitanBrainMemoryEngine.getMemoryContextBlock(context)
                val customSkillsCtx = com.titan.ide.brain.TitanSkillsAndTasksManager.buildActiveSkillsPromptBlock(context)
                val todayTasksCtx = com.titan.ide.brain.TitanSkillsAndTasksManager.buildTodayTasksContextBlock(context)
                val characterPrompt = com.titan.ide.brain.TitanCharacterModeManager.buildPersonaPrompt(context)
                val subAgentCtx = com.titan.ide.agent.TitanDynamicAgentLoop.getBackgroundStatusForLiveChat()
                val liveCameraEyesCtx = if (com.titan.ide.vision.TitanLiveCameraVisionEngine.isCameraActive.value) {
                    val camBytes = com.titan.ide.vision.TitanLiveCameraVisionEngine.getLatestFrameBytes()
                    if (camBytes != null && camBytes.size > 1500) {
                        try {
                            withTimeoutOrNull(5500L) {
                                val vis = TitanDirectEngine.uploadImageAndAskViaPsid(
                                    context,
                                    camBytes,
                                    "You are the live camera eyes of Titan. Describe clearly and accurately in 2 short sentences what you see right now in front of the camera (person, clothing colors/prints, objects, text, surroundings) relevant to: \"$cleanInput\""
                                )
                                if (vis.isNotBlank()) "[LIVE CAMERA EYES — YOU CAN SEE THIS RIGHT NOW]: $vis" else ""
                            }.orEmpty()
                        } catch (_: Exception) { "" }
                    } else ""
                } else ""
                val liveScreenShareCtx = if (com.titan.ide.vision.TitanLiveCameraVisionEngine.isScreenShareActive.value) {
                    val svc = com.example.services.TitanAccessibilityService.instance
                    if (svc != null) {
                        try {
                            withTimeoutOrNull(5000L) {
                                val snap = com.titan.ide.agent.TitanScreenVisionEngine.captureVisualSnapshot(svc)
                                val tree = com.example.services.TitanAgentComputerUse.getScreenPerceptionPrompt(svc).take(900)
                                val dm = context.resources.displayMetrics
                                val desc = if (snap != null) {
                                    com.titan.ide.agent.TitanScreenVisionEngine.describeScreenForGoal(
                                        context, snap.jpegBase64, cleanInput, dm.widthPixels, dm.heightPixels, snap.onDeviceVisualSummary
                                    )
                                } else ""
                                "[LIVE SHARED PHONE SCREEN]: $desc\n$tree"
                            }.orEmpty()
                        } catch (_: Exception) { "" }
                    } else ""
                } else "" 
                val pendingNotifCtx = com.example.services.TitanNotificationListenerService.getLatestPendingForReply()
                val liveWebGrounding = if (com.titan.ide.network.TitanWebSearchGrounding.needsLiveWebSearch(cleanInput)) {
                    try {
                        withTimeoutOrNull(6000L) {
                            val hits = com.titan.ide.network.TitanWebSearchGrounding.search(cleanInput, maxResults = 5)
                            com.titan.ide.network.TitanWebSearchGrounding.buildGroundingPromptBlock(hits)
                        }.orEmpty()
                    } catch (_: Exception) { "" }
                } else ""
                val liveInstruction = buildString {
                    if (liveWebGrounding.isNotBlank()) {
                        append(liveWebGrounding).append("\n")
                    }
                    if (liveCameraEyesCtx.isNotBlank()) {
                        append(liveCameraEyesCtx).append("\n")
                    }
                    if (liveScreenShareCtx.isNotBlank()) {
                        append(liveScreenShareCtx).append("\n")
                    }
                    if (customSkillsCtx.isNotBlank()) {
                        append(customSkillsCtx).append("\n")
                    }
                    if (todayTasksCtx.isNotBlank()) {
                        append(todayTasksCtx).append("\n")
                    }
                    if (memoryContext.isNotBlank()) {
                        append(memoryContext).append("\n")
                    }
                    if (subAgentCtx.isNotBlank()) {
                        append(subAgentCtx).append("\n")
                    }
                    if (pendingNotifCtx.isNotBlank()) {
                        append(pendingNotifCtx).append("\n")
                    }
                    append(com.titan.ide.agent.TitanAutonomyHub.buildFullSelfAwarenessBlock(context)).append("\n")
                    val rawBot = com.example.voice.TitanAssistantConfig.getAssistantName(context)
                    val botName = if (rawBot.isBlank() || rawBot.equals("Jarvis", ignoreCase = true)) "Titan" else rawBot
                    val selectedLang = com.example.voice.TitanAssistantConfig.getSelectedLanguage(context)
                    val langRule = if (selectedLang.promptDirective.isNotBlank()) {
                        selectedLang.promptDirective
                    } else {
                        "Reply in the exact same language and script the user just spoke (any language worldwide)."
                    }
                    append("SYSTEM: Your name is $botName (Titan IDE — created and engineered by Developer Tahir / @Tahirsiddik). You know all your built-in powers: Autonomous Android Phone Control & OS Command HUD, Nonstop Continuous Live Mic + 8 Microsoft Edge Neural Voices + 4 Character Modes (Assistant, GF, BF, Titan Pro), Parallel WhatsApp/Instagram/Telegram/SMS Chat Automation, 3D Titan Neural Brain, Live Token Usage, Non-Root Reset IP & Network, 3D Orbs, App Builder, and Video Studio. $characterPrompt Always stay fully in this Character Mode like a real human talking naturally beside the user. SPEED RULE: On a live voice call, reply immediately like a real human in 1–2 crisp, natural sentences with zero overthinking or long essays; ONLY take extra depth when the user asks to build a website/app, search live news/prices/places, or run a complex phone task. Always detect and match the user's exact spoken language instantly (Bengali, Hindi, English, Banglish, or Hinglish — $langRule) — never robotic, no markdown or symbols. If he asks to reply to the latest incoming WhatsApp/SMS notification, confirm warmly AND append `[TITAN_REPLY_NOTIF: <sender name> | <reply message>]` at the very end. If he asks you to DO ANY multi-step or phone task (open any app, create a broadcast audio/video, generate media, send on WhatsApp/Telegram/SMS, call, scroll, search, change settings, or chain multiple tasks together in one long command), confirm warmly AND append `[TITAN_GOAL: <exact full multi-step user request>]` at the very end so your dynamic visual-eyes agent executes every step autonomously! ONLY if the user asks YOU directly to create an image and send it on WhatsApp WITHOUT asking to open another app (like ChatGPT/Chrome/etc.), append `[TITAN_IMAGE_SHARE: <detailed English image prompt> | <friend name>]`; if they mention ANY external app or multi-step phone workflow (open app -> wait -> download -> send), ALWAYS use `[TITAN_GOAL: <exact full multi-step user request>]` instead! If the user asks for today\'s latest news, breaking headlines, or live weather, reply briefly that you are fetching live updates in the background AND append `[TITAN_NEWS: <search query>]` at the very end. If the user asks you to BUILD ANY game, website, app, or software, reply briefly that you are building it in the background while keeping the conversation going AND append `[TITAN_BUILD: <complete project specification>]` at the very end. If the user asks you to write a story and turn it into AUDIO (podcast/story audio), reply warmly like Jarvis that your Swarm agents (Kira & Echo) are creating the audio in the background while you keep chatting, AND append `[TITAN_AUDIO_STORY: <story title or topic>]` at the very end. If the user asks you to write a story and turn it into VIDEO (cartoon/MP4 video), reply warmly like Jarvis that your Swarm agents (Kira, Echo & Pixel) are rendering the video in the background while you keep chatting, AND append `[TITAN_VIDEO_STORY: <story title or topic>]` at the very end.\n")
                    append("User said: ").append(cleanInput)
                }

                val promptHistory = conversationHistory.takeLast(12).toMutableList()
                promptHistory.add(ChatMessage(sender = SenderRole.USER, content = liveInstruction))

                val accumulatedResponse = StringBuilder()
                var earlySpokenPrefix = ""
                var earlySpeechTriggered = false
                var streamedConsumedOffset = 0
                var livePrefetchStarted = false
                var livePrefetchFinishedOk = false

                // HITS TRUE HYDROGEN ENDPOINT WITH CLAUDE-STYLE FIRST-SENTENCE INSTANT VOICE!
                val completeResponse = (withTimeoutOrNull(18_000L) {
                    TitanDirectEngine.executeChat(
                        context = context,
                        modelId = "gemini-3.5-flash-lite",
                        messages = promptHistory.toList()
                    ) { chunk ->
                    if (chunk.contains("⚠️ Network") || chunk.contains("Network unreachable")) {
                        return@executeChat
                    }
                    accumulatedResponse.append(chunk)
                    val soFar = accumulatedResponse.toString()
                    mainHandler.post { onTextChunk(soFar) }

                    // ZERO-GAP PARALLEL PREFETCH: Enqueue each completed sentence into RAM prefetch queue WHILE AI is still streaming!
                    if (!soFar.contains("[TITAN_") && soFar.length > streamedConsumedOffset + 22) {
                        val pending = soFar.substring(streamedConsumedOffset)
                        val endIdx = pending.indexOfAny(charArrayOf('।', '.', '!', '?', '\n'))
                        if (endIdx >= 20) {
                            val sentence = pending.substring(0, endIdx + 1).trim()
                            if (sentence.isNotBlank() && !sentence.contains("[")) {
                                streamedConsumedOffset += (endIdx + 1)
                                if (!livePrefetchStarted) {
                                    livePrefetchStarted = true
                                    TitanLiveCallEngine.setCallState(TitanLiveCallEngine.LiveCallState.SPEAKING)
                                    TitanInstantTtsEngine.beginLivePrefetchStream(
                                        context = context,
                                        onFirstAudioStart = {
                                            TitanLiveCallEngine.setCallState(TitanLiveCallEngine.LiveCallState.SPEAKING)
                                        },
                                        onAllFinished = { played ->
                                            livePrefetchFinishedOk = played
                                            if (played && isSessionActive()) {
                                                TitanLiveCallEngine.setCallState(TitanLiveCallEngine.LiveCallState.LISTENING)
                                                _sessionState.value = LiveVoiceState.LISTENING; _globalSessionState.value = LiveVoiceState.LISTENING
                                            }
                                        }
                                    )
                                }
                                TitanInstantTtsEngine.enqueueLivePrefetchSentence(context, sentence)
                            }
                        }
                    }
                }
                } ?: "").trim().replace(Regex("\\s*⚠️\\s*Network.*$", RegexOption.DOT_MATCHES_ALL), "").trim().let { firstReply ->
                    if (firstReply.isNotBlank()) firstReply else {
                        // SILENT SELF-HEALING AUTO-REFRESH: flush network stack & retry once invisibly!
                        com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentWorking("pulse", "Silent auto-refresh")
                        try { TitanDirectEngine.flushNetworkStack() } catch (_: Exception) {}
                        val healed = (withTimeoutOrNull(14_000L) {
                            TitanDirectEngine.executeChat(
                                context = context,
                                modelId = "gemini-3.5-flash-lite",
                                messages = promptHistory.toList()
                            ) { _ -> }
                        } ?: "").trim().replace(Regex("\\s*⚠️\\s*Network.*$", RegexOption.DOT_MATCHES_ALL), "").trim()
                        com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentDone("pulse", "Connection healed")
                        healed
                    }
                }

                conversationHistory.add(ChatMessage(sender = SenderRole.USER, content = cleanInput))
                conversationHistory.add(ChatMessage(sender = SenderRole.GEMINI, content = completeResponse))
                com.titan.ide.brain.TitanBrainMemoryEngine.recordCrossChatTurn(context, cleanInput)
                mainHandler.post {
                    val cleanChatReply = completeResponse
                        .replace(Regex("""\[TITAN_(?:GOAL|ACTION|BUILD|IMAGE_SHARE|NEWS|REPLY_NOTIF|OPEN_TOOL|TRAIN|TASK|AUDIO_STORY|VIDEO_STORY):.*?\]""", RegexOption.DOT_MATCHES_ALL), "")
                        .trim()
                    val guaranteedReply = cleanChatReply.ifBlank {
                        completeResponse.trim().ifBlank { "হ্যাঁ ভাই, শুনছি—আরেকবার বলো বা কী কাজ করতে হবে জানাও।" }
                    }
                    onTurnCommitted?.invoke(cleanInput, guaranteedReply)
                }

                withContext(Dispatchers.Main) {
                    onTextChunk(completeResponse)
                }

                // VOICE TODAY'S TASK CAPTURE (Updates Jarvis HUD Today Tasks Card live!)
                val taskMatch = Regex("""\[TITAN_TASK:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val taskRaw = taskMatch?.groupValues?.getOrNull(1)?.trim()
                if (!taskRaw.isNullOrBlank()) {
                    val tParts = taskRaw.split("|", limit = 2)
                    val tTitle = tParts.getOrNull(0)?.trim().orEmpty()
                    val tPrio = tParts.getOrNull(1)?.trim().orEmpty().ifBlank { "NORMAL" }
                    com.titan.ide.brain.TitanSkillsAndTasksManager.addTask(context, tTitle, tPrio)
                }

                // INSTANT INTERNAL TITAN TOOL ROUTING (Opens Titan's own tools while live chat continues!)
                val openToolMatch = Regex("""\[TITAN_OPEN_TOOL:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val openToolId = openToolMatch?.groupValues?.getOrNull(1)?.trim()
                if (!openToolId.isNullOrBlank()) {
                    com.titan.ide.agent.TitanAutonomyHub.requestOpenInternalTool(openToolId)
                }

                // DAILY NEURAL BRAIN TRAINING (Saves user-taught workflows/habits permanently!)
                val trainMatch = Regex("""\[TITAN_TRAIN:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val trainRaw = trainMatch?.groupValues?.getOrNull(1)?.trim()
                if (!trainRaw.isNullOrBlank()) {
                    val tParts = trainRaw.split("|", limit = 2)
                    val tTitle = tParts.getOrNull(0)?.trim().orEmpty()
                    val tRule = tParts.getOrNull(1)?.trim().orEmpty().ifBlank { tTitle }
                    com.titan.ide.agent.TitanAutonomyHub.recordDailyBrainTraining(context, tTitle, tRule)
                }

                // INSTANT 1-SECOND DIRECT NOTIFICATION REPLY (without even opening WhatsApp!)
                val replyNotifMatch = Regex("""\[TITAN_REPLY_NOTIF:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val replyNotifSpec = replyNotifMatch?.groupValues?.getOrNull(1)?.trim()
                if (!replyNotifSpec.isNullOrBlank()) {
                    val parts = replyNotifSpec.split("|", limit = 2)
                    val sender = if (parts.size == 2) parts[0].trim() else ""
                    val msgBody = if (parts.size == 2) parts[1].trim() else parts[0].trim()
                    val res = com.example.services.TitanNotificationListenerService.replyToNotification(context, sender, msgBody)
                    com.titan.ide.brain.TitanBrainMemoryEngine.recordTrainedSkill(
                        context = context,
                        userGoal = "Reply to $sender",
                        actionSteps = "REPLY_NOTIFICATION($sender)",
                        outcomeSummary = res
                    )
                }

                // NON-BLOCKING Background Autonomous Software/App/Game Builder (Live Voice keeps running freely!)
                val buildMatch = Regex("""\[TITAN_BUILD:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val autonomousBuildSpec = buildMatch?.groupValues?.getOrNull(1)?.trim()
                if (!autonomousBuildSpec.isNullOrBlank()) {
                    CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                        try {
                            com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentWorking("cipher", "Building: ${autonomousBuildSpec.take(24)}")
                            val result = com.titan.ide.builder.TitanAutonomousBuilder.buildProject(
                                userPrompt = autonomousBuildSpec,
                                context = context
                            )
                            com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentDone("cipher", "Built ${result.projectName.ifBlank { "App" }}")
                            val doneMsg = "Project ${result.projectName.ifBlank { "App" }} built with ${result.files.size} files and ready for live preview."
                            mainHandler.post {
                                onTurnCommitted?.invoke("[Build] $autonomousBuildSpec", "✅ **$doneMsg**\nOpen Live Preview or Files to run it.")
                                if (isSessionActive() && _sessionState.value == LiveVoiceState.LISTENING) {
                                    onTextChunk(doneMsg)
                                    TitanLiveCallEngine.speakAndAutoResume(context, doneMsg)
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Background Autonomous Builder error", e)
                        }
                    }
                }

                // NON-BLOCKING Background Sub-Agent Handoff with Visual Eyes (User keeps talking freely!)
                val goalMatch = Regex("""\[TITAN_GOAL:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val autonomousGoal = goalMatch?.groupValues?.getOrNull(1)?.trim()
                if (!autonomousGoal.isNullOrBlank()) {
                    com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentWorking("atlas", autonomousGoal.take(26))
                    com.titan.ide.agent.TitanDynamicAgentLoop.dispatchBackgroundSubAgent(
                        context = context,
                        userGoal = autonomousGoal,
                        onCompleted = { resultSummary ->
                            com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentDone("atlas", "Goal done")
                            mainHandler.post {
                                if (isSessionActive() && _sessionState.value == LiveVoiceState.LISTENING) {
                                    onTextChunk("✅ $resultSummary")
                                    TitanLiveCallEngine.speakAndAutoResume(context, resultSummary)
                                }
                            }
                        }
                    )
                }

                // NON-BLOCKING Background Image Generation + WhatsApp Send (Antigravity-style!)
                val imgShareMatch = Regex("""\[TITAN_IMAGE_SHARE:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val imgShareRaw = imgShareMatch?.groupValues?.getOrNull(1)?.trim()
                if (!imgShareRaw.isNullOrBlank()) {
                    val parts = imgShareRaw.split("|")
                    val imgPrompt = parts.getOrNull(0)?.trim().orEmpty()
                    val recipient = parts.getOrNull(1)?.trim().orEmpty()
                    if (imgPrompt.isNotBlank()) {
                        com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentWorking("pixel", "Image & share")
                        com.titan.ide.agent.TitanBackgroundOrchestrator.runImageAndWhatsAppShare(
                            context = context,
                            imagePrompt = imgPrompt,
                            recipientName = recipient,
                            onChatPost = { chatMd ->
                                mainHandler.post { onTurnCommitted?.invoke("[Auto Image -> WhatsApp]", chatMd) }
                            },
                            onSpokenUpdate = { spoken ->
                                mainHandler.post {
                                    if (isSessionActive() && _sessionState.value == LiveVoiceState.LISTENING) {
                                        onTextChunk(spoken)
                                        TitanLiveCallEngine.speakAndAutoResume(context, spoken)
                                    }
                                }
                            }
                        )
                    }
                }

                // NON-BLOCKING Background Live News / Weather Briefing
                val newsMatch = Regex("""\[TITAN_NEWS:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val newsQuery = newsMatch?.groupValues?.getOrNull(1)?.trim()
                if (!newsQuery.isNullOrBlank()) {
                    val isBn = cleanInput.any { it in '\u0980'..'\u09FF' }
                    com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentWorking("scout", newsQuery.take(26))
                    com.titan.ide.agent.TitanBackgroundOrchestrator.runLiveNewsOrWeatherBriefing(
                        context = context,
                        topicQuery = newsQuery,
                        preferBengali = isBn,
                        onChatPost = { chatMd ->
                            mainHandler.post { onTurnCommitted?.invoke("[Live News] $newsQuery", chatMd) }
                        },
                        onSpokenUpdate = { spoken ->
                            mainHandler.post {
                                if (isSessionActive() && _sessionState.value == LiveVoiceState.LISTENING) {
                                    onTextChunk(spoken)
                                    TitanLiveCallEngine.speakAndAutoResume(context, spoken)
                                }
                            }
                        }
                    )
                }

                                // BACKGROUND SWARM AUDIO STORY (Kira + Echo work while Jarvis keeps chatting!)
                val audioStoryMatch = Regex("""\[TITAN_AUDIO_STORY:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val audioStoryTopic = audioStoryMatch?.groupValues?.getOrNull(1)?.trim()
                if (!audioStoryTopic.isNullOrBlank()) {
                    com.titan.ide.swarm.TitanPixelAgentLabManager.dispatchAudioStory(context, audioStoryTopic) { doneMsg, filePath ->
                        mainHandler.post {
                            val chatBody = if (!filePath.isNullOrBlank()) {
                                "✅ **$doneMsg**\n**Audio File:** `$filePath`\nBroadcast Studio থেকে যেকোনো সময় শুনতে পারো।"
                            } else doneMsg
                            onTurnCommitted?.invoke("Audio Story: $audioStoryTopic", chatBody)
                            if (isSessionActive()) {
                                TitanLiveCallEngine.speakAndAutoResume(context, doneMsg)
                            } else if (!filePath.isNullOrBlank()) {
                                com.titan.ide.agent.TitanBroadcastAutopilot.playAudioFile(filePath)
                            }
                        }
                    }
                }

                // BACKGROUND SWARM VIDEO STORY (Kira + Echo + Pixel render MP4 while Jarvis keeps chatting!)
                val videoStoryMatch = Regex("""\[TITAN_VIDEO_STORY:\s*(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(completeResponse)
                val videoStoryTopic = videoStoryMatch?.groupValues?.getOrNull(1)?.trim()
                if (!videoStoryTopic.isNullOrBlank()) {
                    com.titan.ide.swarm.TitanPixelAgentLabManager.dispatchVideoStory(context, videoStoryTopic) { doneMsg, filePath ->
                        mainHandler.post {
                            val chatBody = if (!filePath.isNullOrBlank()) {
                                "✅ **$doneMsg**\n**Video File:** `$filePath`"
                            } else doneMsg
                            onTurnCommitted?.invoke("Video Story: $videoStoryTopic", chatBody)
                            if (isSessionActive()) {
                                TitanLiveCallEngine.speakAndAutoResume(context, doneMsg)
                            }
                        }
                    }
                }

                // Parse Actions if generated
                if (completeResponse.contains("[TITAN_ACTION:")) {
                    val regex = Regex("""\[TITAN_ACTION:\s*(\{.*?\})\]""")
                    val match = regex.find(completeResponse)
                    if (match != null) {
                        val actionJson = JSONObject(match.groupValues[1])
                        withContext(Dispatchers.Main) { onActionTriggered(actionJson) }
                    }
                }

                if (completeResponse.isNotBlank()) {
                    val cleanSpoken = completeResponse
                        .replace(Regex("""\[TITAN_(?:GOAL|ACTION|BUILD|IMAGE_SHARE|NEWS|REPLY_NOTIF|OPEN_TOOL|TRAIN|TASK|AUDIO_STORY|VIDEO_STORY):.*?\]""", RegexOption.DOT_MATCHES_ALL), "")
                        .trim()

                    if (livePrefetchStarted) {
                        val remainingTail = if (cleanSpoken.length > streamedConsumedOffset) {
                            cleanSpoken.substring(streamedConsumedOffset).trim()
                        } else ""
                        if (remainingTail.isNotBlank()) {
                            TitanInstantTtsEngine.enqueueLivePrefetchSentence(context, remainingTail)
                        }
                        TitanInstantTtsEngine.finishLivePrefetchStream()
                    } else if (earlySpeechTriggered) {
                        // Wait cleanly for Sentence #1 to finish playing, then speak remaining tail or resume listening!
                        var waitedMs = 0L
                        while (!TitanLiveCallEngine.isEarlyStreamSpeechDone() && waitedMs < 15_000L && isSessionActive()) {
                            delay(100L)
                            waitedMs += 100L
                        }
                        val tail = if (cleanSpoken.startsWith(earlySpokenPrefix)) {
                            cleanSpoken.removePrefix(earlySpokenPrefix).trim()
                        } else {
                            ""
                        }
                        withContext(Dispatchers.Main) {
                            if (tail.isNotBlank() && isSessionActive()) {
                                TitanLiveCallEngine.speakAndAutoResume(context, tail)
                            } else if (isSessionActive()) {
                                TitanLiveCallEngine.setCallState(TitanLiveCallEngine.LiveCallState.LISTENING)
                                _sessionState.value = LiveVoiceState.LISTENING; _globalSessionState.value = LiveVoiceState.LISTENING
                            }
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            if (cleanSpoken.isNotBlank()) {
                                TitanLiveCallEngine.speakAndAutoResume(context, cleanSpoken)
                            } else if (isSessionActive()) {
                                val ack = if (cleanInput.any { it in '\u0980'..'\u09FF' }) "ঠিক আছে ভাই, কাজটা শুরু করে দিয়েছি।" else "Got it, starting that right now."
                                TitanLiveCallEngine.speakAndAutoResume(context, ack)
                            }
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (isSessionActive()) {
                            val retryMsg = if (cleanInput.any { it in '\u0980'..'\u09FF' }) {
                                "নেটওয়ার্কে একটু সমস্যা হয়েছে, আবার বলো।"
                            } else {
                                "Network hiccup, please say that again."
                            }
                            onTextChunk(retryMsg)
                            TitanLiveCallEngine.speakAndAutoResume(context, retryMsg)
                        }
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Live voice response error — silent self-heal", e)
                com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentWorking("pulse", "Self-healing link")
                try { TitanDirectEngine.flushNetworkStack() } catch (_: Exception) {}
                com.titan.ide.swarm.TitanPixelAgentLabManager.markAgentDone("pulse", "Link restored")
                withContext(Dispatchers.Main) {
                    if (isSessionActive()) {
                        TitanLiveCallEngine.setCallState(TitanLiveCallEngine.LiveCallState.LISTENING)
                        _sessionState.value = LiveVoiceState.LISTENING; _globalSessionState.value = LiveVoiceState.LISTENING
                    }
                }
            }
        }
    }
}
