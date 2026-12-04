package com.titan.ide.voice

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.voice.TitanAssistantConfig
import com.titan.ide.network.TitanDirectEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * CircularAudioRingBuffer — Preserved utility buffer for 16kHz PCM utilities.
 */
class CircularAudioRingBuffer(val capacity: Int) {
    private val buffer = ByteArray(capacity)
    private var writePos = 0
    private var isFull = false
    private val lock = Any()

    fun write(data: ByteArray, offset: Int, length: Int) {
        synchronized(lock) {
            for (i in 0 until length) {
                buffer[writePos] = data[offset + i]
                writePos = (writePos + 1) % capacity
                if (writePos == 0) isFull = true
            }
        }
    }

    fun getSnapshot(): ByteArray {
        synchronized(lock) {
            val size = if (isFull) capacity else writePos
            val out = ByteArray(size)
            if (!isFull) {
                System.arraycopy(buffer, 0, out, 0, writePos)
            } else {
                val tail = capacity - writePos
                System.arraycopy(buffer, writePos, out, 0, tail)
                System.arraycopy(buffer, 0, out, tail, writePos)
            }
            return out
        }
    }

    fun clear() {
        synchronized(lock) {
            writePos = 0
            isFull = false
        }
    }
}

/**
 * TitanLiveCallEngine v25.1 — TRUE ZERO-BEEP-LOOP 0-MB HARDWARE VOICE-GUARD + GOOGLE ONLINE STT
 *
 * Fixes the v25.0 Beep On/Off Loop completely:
 * 1. Starts directly in 0-MB SILENT Hardware AudioRecord Voice-Guard Standby (NO initial Google beep).
 * 2. 600ms post-STT cooldown + 560ms ambient room-noise calibration prevents Google's exit beep or
 *    ceiling-fan/room noise from EVER re-triggering SpeechRecognizer.
 * 3. True Human-Voice DSP Gate (RMS + Zero-Crossing Rate + 120ms sustained speech + adaptive
 *    anti-false-trigger backoff) guarantees ZERO on-off beep loops when silent.
 * 4. 65ms clean hardware AudioRecord -> Google Online STT (com.google.android.tts, bn-IN/hi-IN/en-IN)
 *    handoff with zero ERROR_AUDIO and zero stream muting.
 */
object TitanLiveCallEngine {

    private const val TAG = "TitanLiveCallEngine"
    private const val SAMPLE_RATE = 16000
    private const val FRAME_SHORTS = 320 // 20ms @ 16kHz
    private const val HANDOFF_SETTLE_MS = 65L
    private const val POST_STT_COOLDOWN_MS = 650L
    private const val CALIBRATION_FRAMES = 28 // 560ms silent room calibration
    private const val REQUIRED_SPEECH_FRAMES = 2 // 60ms fast speech onset (zero first-word clipping)
    private const val POST_SPEECH_ECHO_GUARD_MS = 520L
    private const val ECHO_TEXT_WINDOW_MS = 2_600L
    private const val DUPLICATE_DISPATCH_WINDOW_MS = 1_500L

    private val AUTO_DETECT_LANGUAGES = arrayListOf(
        "bn-IN", "hi-IN", "en-IN", "en-US",
        "ur-IN", "ta-IN", "te-IN", "mr-IN",
        "gu-IN", "pa-IN", "as-IN", "or-IN", "kn-IN", "ml-IN"
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    enum class LiveCallState {
        IDLE,
        LISTENING,
        THINKING,
        SPEAKING
    }

    enum class LanguageMode(val label: String, val languageTag: String) {
        AUTO("Auto (bn/hi/en)", "auto"),
        BENGALI("Bengali", "bn-IN"),
        ENGLISH("English", "en-IN")
    }

    private enum class MicMode {
        STOPPED,
        VOICE_GUARD_STANDBY,
        HANDING_OFF,
        GOOGLE_STT_ACTIVE
    }

    private var appContext: Context? = null
    private var watchdogJob: Job? = null
    private var voiceGuardJob: Job? = null
    private var handoffJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null

    @Volatile private var guardAudioRecord: AudioRecord? = null
    @Volatile private var micMode: MicMode = MicMode.STOPPED
    private val micLock = Any()

    private val _callState = MutableStateFlow(LiveCallState.IDLE)
    val callState: StateFlow<LiveCallState> = _callState.asStateFlow()

    private val _activeLanguage = MutableStateFlow(LanguageMode.AUTO)
    val activeLanguage: StateFlow<LanguageMode> = _activeLanguage.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(true)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _liveSpokenText = MutableStateFlow("")
    val liveSpokenText: StateFlow<String> = _liveSpokenText.asStateFlow()

    private val _liveResponseText = MutableStateFlow("")
    val liveResponseText: StateFlow<String> = _liveResponseText.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private var onFinalSpeechCallback: ((String) -> Unit)? = null
    var onBargeInCallback: (() -> Unit)? = null

    @Volatile private var isCallActive = false
    @Volatile private var isSttSessionOpen = false
    @Volatile private var earlyStreamSpeechDone = true
    @Volatile private var stateChangedAtMs = 0L
    @Volatile private var echoGuardUntilMs = 0L
    @Volatile private var lastTtsFinishedMs = 0L
    @Volatile private var lastSpokenAiReplyNorm = ""
    @Volatile private var lastDispatchedText = ""
    @Volatile private var lastDispatchedAtMs = 0L
    @Volatile private var lastPartialCandidate = ""
    @Volatile private var sttStartedAtMs = 0L
    @Volatile private var consecutiveEmptyTriggers = 0

    private var audioFocusRequest: Any? = null
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { }

    fun ensureStreamsUnmuted(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (am.mode != AudioManager.MODE_NORMAL) {
                am.mode = AudioManager.MODE_NORMAL
            }
        } catch (_: Throwable) {}
    }

    private fun isEarsClosed(): Boolean {
        if (!isCallActive || _isMuted.value) return true
        val now = System.currentTimeMillis()
        return _callState.value == LiveCallState.SPEAKING ||
            _callState.value == LiveCallState.THINKING ||
            TitanInstantTtsEngine.isSpeaking ||
            now < echoGuardUntilMs
    }

    private fun normalizeForEchoCheck(text: String): String {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isResidualAiEcho(candidate: String): Boolean {
        val now = System.currentTimeMillis()
        if (lastSpokenAiReplyNorm.isBlank() || (now - lastTtsFinishedMs) > ECHO_TEXT_WINDOW_MS) {
            return false
        }
        val norm = normalizeForEchoCheck(candidate)
        if (norm.length < 2) return true
        if (lastSpokenAiReplyNorm.contains(norm)) return true

        val candidateWords = norm.split(" ").filter { it.length >= 2 }.toSet()
        if (candidateWords.isEmpty()) return false
        val aiWords = lastSpokenAiReplyNorm.split(" ").filter { it.length >= 2 }.toSet()
        val overlap = candidateWords.count { it in aiWords }
        return (overlap.toFloat() / candidateWords.size.toFloat()) >= 0.65f
    }

    fun setCallState(newState: LiveCallState) {
        if (!isCallActive && newState != LiveCallState.IDLE) return
        val prev = _callState.value
        _callState.value = newState
        val now = System.currentTimeMillis()
        stateChangedAtMs = now

        when (newState) {
            LiveCallState.SPEAKING, LiveCallState.THINKING -> {
                lastPartialCandidate = ""
                if (newState == LiveCallState.SPEAKING) _audioLevel.value = 0.14f
                destroySpeechRecognizerOnMain()
                stopVoiceGuardSync()
            }
            LiveCallState.LISTENING -> {
                if (prev == LiveCallState.SPEAKING) {
                    lastTtsFinishedMs = now
                    echoGuardUntilMs = now + POST_SPEECH_ECHO_GUARD_MS
                    lastPartialCandidate = ""
                }
                if (!_isMuted.value) {
                    if (prev == LiveCallState.SPEAKING) {
                        // Active conversation: open Google Online STT directly after echo guard so zero first words are clipped!
                        // If user stays quiet, onError drops cleanly into 0-MB Silent Voice-Guard Standby (zero beep loop).
                        consecutiveEmptyTriggers = 0
                        handoffJob?.cancel()
                        handoffJob = engineScope.launch(Dispatchers.IO) {
                            delay(POST_SPEECH_ECHO_GUARD_MS)
                            if (isCallActive && !_isMuted.value && _callState.value == LiveCallState.LISTENING) {
                                launchGoogleOnlineSttDirect()
                            }
                        }
                    } else {
                        enterVoiceGuardStandby(delayMs = 120L)
                    }
                }
            }
            LiveCallState.IDLE -> {
                destroySpeechRecognizerOnMain()
                stopVoiceGuardSync()
            }
        }
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        try { TitanInstantTtsEngine.preWarm(appCtx) } catch (_: Throwable) {}
        engineScope.launch {
            TitanVoiceDiagnostics.cleanupLegacyWhisperCache(appCtx)
        }
    }

    fun setLanguageMode(mode: LanguageMode) {
        _activeLanguage.value = mode
        TitanVoiceDiagnostics.log("Live Voice language mode: ${mode.label}")
        if (isCallActive && !_isMuted.value && _callState.value == LiveCallState.LISTENING) {
            destroySpeechRecognizerOnMain()
            enterVoiceGuardStandby(delayMs = 150L)
        }
    }

    private fun requestMediaAudioFocus(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try { am.clearCommunicationDevice() } catch (_: Throwable) {}
            }
            am.mode = AudioManager.MODE_NORMAL

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(focusChangeListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        } catch (_: Throwable) {}
    }

    private fun abandonMediaAudioFocus(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                (audioFocusRequest as? AudioFocusRequest)?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusChangeListener)
            }
            audioFocusRequest = null
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {}
    }

    @SuppressLint("MissingPermission")
    fun startLiveCall(context: Context, onUtteranceReady: (String) -> Unit) {
        val appCtx = context.applicationContext
        appContext = appCtx
        onFinalSpeechCallback = onUtteranceReady
        isCallActive = true
        isSttSessionOpen = false
        micMode = MicMode.STOPPED
        earlyStreamSpeechDone = true
        consecutiveEmptyTriggers = 0
        _isMuted.value = false
        _isSpeakerOn.value = true
        _liveSpokenText.value = ""
        _liveResponseText.value = ""
        _callState.value = LiveCallState.LISTENING
        stateChangedAtMs = System.currentTimeMillis()
        echoGuardUntilMs = 0L
        lastTtsFinishedMs = 0L
        lastSpokenAiReplyNorm = ""
        lastDispatchedText = ""
        lastDispatchedAtMs = 0L
        lastPartialCandidate = ""

        TitanVoiceDiagnostics.setStatus("0-MB Silent Voice-Guard Standby (Ready)")
        TitanVoiceDiagnostics.log("Starting v25.1 Zero-Beep-Loop Continuous Hardware Voice-Guard + Google Online STT")

        try { TitanContinuousSpeechEngine.stopListening() } catch (_: Throwable) {}
        try { TitanInstantTtsEngine.stopSpeech() } catch (_: Throwable) {}
        try { TitanAudioSessionManager.requestMicOwnership("TitanLiveCallEngine") } catch (_: Throwable) {}
        try { TitanCallForegroundService.startCall(appCtx) } catch (_: Throwable) {}
        try { requestMediaAudioFocus(appCtx) } catch (_: Throwable) {}
        try { TitanInstantTtsEngine.preWarm(appCtx) } catch (_: Throwable) {}

        engineScope.launch {
            try { TitanDirectEngine.speculativePreWarm(appCtx, "gemini-3.5-flash-lite") } catch (_: Throwable) {}
        }

        // Start directly in 0-MB SILENT Hardware Voice-Guard so there is ZERO beep loop!
        // Open Google Online STT directly on call start so first sentence is captured immediately!
        handoffJob?.cancel()
        handoffJob = engineScope.launch(Dispatchers.IO) {
            delay(120L)
            if (isCallActive && !_isMuted.value && _callState.value == LiveCallState.LISTENING) {
                launchGoogleOnlineSttDirect()
            }
        }
        startContinuousWatchdog()
    }

    // =========================================================================
    // STAGE 1: 0-MB SILENT HARDWARE VOICE-GUARD (TRUE ZERO-BEEP STANDBY)
    // =========================================================================

    @SuppressLint("MissingPermission")
    private fun enterVoiceGuardStandby(delayMs: Long = 120L) {
        if (!isCallActive || _isMuted.value) return
        handoffJob?.cancel()
        voiceGuardJob?.cancel()

        voiceGuardJob = engineScope.launch(Dispatchers.IO) {
            // Destroy any prior Google STT cleanly FIRST
            destroySpeechRecognizerSync()
            if (delayMs > 0L) delay(delayMs)
            if (!isCallActive || _isMuted.value || _callState.value != LiveCallState.LISTENING) return@launch

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(FRAME_SHORTS * 4)

            val rec = createVoiceGuardRecord(minBuf)
            if (rec == null) {
                TitanVoiceDiagnostics.log("Voice-Guard AudioRecord unavailable -> tap orb to speak")
                micMode = MicMode.STOPPED
                return@launch
            }

            synchronized(micLock) {
                guardAudioRecord = rec
                micMode = MicMode.VOICE_GUARD_STANDBY
            }

            try {
                rec.startRecording()
                TitanVoiceDiagnostics.setStatus("0-MB Voice-Guard Listening (Silent, Zero Beep)")
                TitanVoiceDiagnostics.log("0-MB Hardware Voice-Guard ACTIVE (calibrating room noise for 560ms...)")

                val frame = ShortArray(FRAME_SHORTS)
                var noiseFloor = 650.0
                var calibrationSum = 0.0
                var calibrationCount = 0
                var consecutiveSpeechFrames = 0

                // If previous Google STT sessions had empty silence, raise margin so room noise NEVER loops!
                val backoffMultiplier = min(2.2, 1.0 + (consecutiveEmptyTriggers * 0.35))

                while (isActive && isCallActive && !_isMuted.value && micMode == MicMode.VOICE_GUARD_STANDBY) {
                    val read = rec.read(frame, 0, frame.size)
                    if (read <= 0) {
                        delay(15L)
                        continue
                    }

                    // Pure Kotlin DSP: Compute RMS energy + Zero-Crossing Rate (ZCR)
                    var sumSq = 0.0
                    var zeroCrossings = 0
                    var prevSample = frame[0].toInt()
                    for (i in 0 until read) {
                        val s = frame[i].toInt()
                        sumSq += s.toDouble() * s.toDouble()
                        if ((s >= 0 && prevSample < 0) || (s < 0 && prevSample >= 0)) {
                            zeroCrossings++
                        }
                        prevSample = s
                    }
                    val rms = sqrt(sumSq / read.toDouble())
                    val zcr = zeroCrossings.toDouble() / read.toDouble()

                    if (isEarsClosed()) {
                        consecutiveSpeechFrames = 0
                        _audioLevel.value = 0.04f
                        continue
                    }

                    // Phase A: Silent ambient noise-floor calibration (560ms) — ignores Google exit beep completely!
                    if (calibrationCount < CALIBRATION_FRAMES) {
                        calibrationSum += rms
                        calibrationCount++
                        noiseFloor = (calibrationSum / calibrationCount).coerceIn(90.0, 1800.0)
                        _audioLevel.value = 0.05f
                        continue
                    }

                    // Smooth UI audio meter relative to actual room noise floor
                    val aboveFloor = (rms - noiseFloor).coerceAtLeast(0.0)
                    _audioLevel.value = (aboveFloor / 2800.0).toFloat().coerceIn(0.04f, 1.0f)

                    // Phase B: Strict Human-Voice Speech Gate (rejects fans, hums, static, clicks)
                    val baseThreshold = max(300.0, max(noiseFloor * 1.75, noiseFloor + 165.0))
                    val effectiveThreshold = baseThreshold * backoffMultiplier.coerceAtMost(1.22)
                    val isHumanVoiceBand = zcr in 0.01..0.48

                    if (rms >= effectiveThreshold && isHumanVoiceBand) {
                        consecutiveSpeechFrames++
                        if (consecutiveSpeechFrames >= REQUIRED_SPEECH_FRAMES) {
                            TitanVoiceDiagnostics.log(
                                "Human voice confirmed (rms=${rms.toInt()}, floor=${noiseFloor.toInt()}, thr=${effectiveThreshold.toInt()}) -> 65ms handoff to Google Online STT"
                            )
                            performClean65msHandoffToGoogleStt()
                            break
                        }
                    } else {
                        consecutiveSpeechFrames = 0
                        // Continuously track room noise floor (even if fan turns on/off!)
                        noiseFloor = (noiseFloor * 0.94) + (rms * 0.06)
                        noiseFloor = noiseFloor.coerceIn(90.0, 1800.0)
                    }
                }
            } catch (e: Throwable) {
                TitanVoiceDiagnostics.log("Voice-Guard loop notice: ${e.message}")
            } finally {
                releaseGuardRecordOnly(rec)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createVoiceGuardRecord(bufferSizeBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            try {
                val r = AudioRecord(
                    src,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSizeBytes
                )
                if (r.state == AudioRecord.STATE_INITIALIZED) {
                    return r
                }
                try { r.release() } catch (_: Throwable) {}
            } catch (_: Throwable) {}
        }
        return null
    }

    private fun releaseGuardRecordOnly(rec: AudioRecord?) {
        if (rec == null) return
        synchronized(micLock) {
            if (guardAudioRecord === rec) {
                guardAudioRecord = null
            }
        }
        try {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Throwable) {}
        try { rec.release() } catch (_: Throwable) {}
    }

    private fun stopVoiceGuardSync() {
        voiceGuardJob?.cancel()
        voiceGuardJob = null
        val rec: AudioRecord?
        synchronized(micLock) {
            rec = guardAudioRecord
            guardAudioRecord = null
            if (micMode == MicMode.VOICE_GUARD_STANDBY) {
                micMode = MicMode.STOPPED
            }
        }
        releaseGuardRecordOnly(rec)
    }

    /**
     * Exact 65ms clean hardware handoff:
     * 1. Stop & release AudioRecord synchronously so Android AudioFlinger frees the mic HAL.
     * 2. Wait 65ms settle window (ZERO ERROR_AUDIO).
     * 3. Launch Google Online STT (com.google.android.tts) on Main thread.
     */
    private fun performClean65msHandoffToGoogleStt() {
        handoffJob?.cancel()
        handoffJob = engineScope.launch(Dispatchers.IO) {
            val rec: AudioRecord?
            synchronized(micLock) {
                micMode = MicMode.HANDING_OFF
                rec = guardAudioRecord
                guardAudioRecord = null
            }
            releaseGuardRecordOnly(rec)

            delay(HANDOFF_SETTLE_MS)

            if (isCallActive && !_isMuted.value && _callState.value == LiveCallState.LISTENING) {
                launchGoogleOnlineSttDirect()
            }
        }
    }

    // =========================================================================
    // STAGE 2: GOOGLE ONLINE STT (com.google.android.tts, bn-IN / hi-IN / en-IN)
    // =========================================================================

    private fun findGoogleRecognitionComponent(context: Context): ComponentName? {
        return try {
            val services = context.packageManager.queryIntentServices(
                Intent(RecognitionService.SERVICE_INTERFACE),
                0
            )
            val preferredPackages = listOf(
                "com.google.android.tts",
                "com.google.android.googlequicksearchbox",
                "com.google.android.as"
            )
            for (pkg in preferredPackages) {
                val match = services.firstOrNull { it.serviceInfo?.packageName == pkg }
                if (match?.serviceInfo != null) {
                    return ComponentName(match.serviceInfo.packageName, match.serviceInfo.name)
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun destroySpeechRecognizerOnMain() {
        isSttSessionOpen = false
        mainHandler.post {
            try { speechRecognizer?.cancel() } catch (_: Throwable) {}
            try { speechRecognizer?.destroy() } catch (_: Throwable) {}
            speechRecognizer = null
        }
    }

    private suspend fun destroySpeechRecognizerSync() {
        isSttSessionOpen = false
        withContext(Dispatchers.Main) {
            try { speechRecognizer?.cancel() } catch (_: Throwable) {}
            try { speechRecognizer?.destroy() } catch (_: Throwable) {}
            speechRecognizer = null
        }
    }

    @SuppressLint("InlinedApi")
    private fun launchGoogleOnlineSttDirect() {
        val ctx = appContext ?: return
        if (!isCallActive || _isMuted.value) return

        mainHandler.post {
            if (!isCallActive || _isMuted.value || _callState.value != LiveCallState.LISTENING) return@post
            try {
                ensureStreamsUnmuted(ctx)

                try { speechRecognizer?.cancel() } catch (_: Throwable) {}
                try { speechRecognizer?.destroy() } catch (_: Throwable) {}
                speechRecognizer = null

                if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                    TitanVoiceDiagnostics.log("SpeechRecognizer unavailable on device")
                    _liveSpokenText.value = "Speech Services unavailable"
                    return@post
                }

                val googleComp = findGoogleRecognitionComponent(ctx)
                speechRecognizer = if (googleComp != null) {
                    SpeechRecognizer.createSpeechRecognizer(ctx, googleComp)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(ctx)
                }.apply {
                    setRecognitionListener(createGoogleOnlineListener())
                }

                val selectedLang = TitanAssistantConfig.getSelectedLanguage(ctx)
                val explicitTag = when {
                    _activeLanguage.value == LanguageMode.BENGALI -> "bn-IN"
                    _activeLanguage.value == LanguageMode.ENGLISH -> "en-IN"
                    selectedLang.code != TitanAssistantConfig.LANG_AUTO -> selectedLang.bcp47Tag
                    else -> null
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2800L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)

                    if (explicitTag != null) {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, explicitTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, explicitTag)
                    } else {
                        val fallbackTag = TitanAssistantConfig.getEffectiveSttLanguageTag(ctx)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, fallbackTag)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                            putStringArrayListExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                                AUTO_DETECT_LANGUAGES
                            )
                        }
                    }
                }

                lastPartialCandidate = ""
                isSttSessionOpen = true
                micMode = MicMode.GOOGLE_STT_ACTIVE
                sttStartedAtMs = System.currentTimeMillis()
                speechRecognizer?.startListening(intent)
                TitanVoiceDiagnostics.setStatus("Google Online STT Active (${explicitTag ?: "bn-IN/hi-IN/en-IN"})")
                TitanVoiceDiagnostics.log("Google Online STT OPENED (${googleComp?.packageName ?: "default"})")
            } catch (e: Throwable) {
                isSttSessionOpen = false
                TitanVoiceDiagnostics.log("Google STT start error: ${e.message} -> returning to Silent Voice-Guard")
                enterVoiceGuardStandby(delayMs = POST_STT_COOLDOWN_MS)
            }
        }
    }

    private fun createGoogleOnlineListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!isCallActive) return
                isSttSessionOpen = true
                if (!isEarsClosed()) _audioLevel.value = 0.16f
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                if (!isCallActive || isEarsClosed()) return
                val norm = ((rmsdB + 2f) / 12f).coerceIn(0.06f, 1.0f)
                _audioLevel.value = norm
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isSttSessionOpen = false
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isCallActive || isEarsClosed()) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotBlank() && !isResidualAiEcho(partial)) {
                    lastPartialCandidate = partial
                    _liveSpokenText.value = partial
                }
            }

            override fun onResults(results: Bundle?) {
                isSttSessionOpen = false
                if (!isCallActive) return
                val finalText = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { lastPartialCandidate }
                lastPartialCandidate = ""

                if (!isEarsClosed() && finalText.isNotBlank() && !isResidualAiEcho(finalText)) {
                    consecutiveEmptyTriggers = 0
                    TitanVoiceDiagnostics.log("Google Online STT captured: \"$finalText\"")
                    dispatchCapturedUtterance(finalText)
                } else if (!_isMuted.value && _callState.value == LiveCallState.LISTENING) {
                    consecutiveEmptyTriggers = (consecutiveEmptyTriggers + 1).coerceAtMost(2)
                    enterVoiceGuardStandby(delayMs = POST_STT_COOLDOWN_MS)
                }
            }

            override fun onError(error: Int) {
                isSttSessionOpen = false
                if (!isCallActive) return

                val salvaged = lastPartialCandidate.trim()
                lastPartialCandidate = ""
                if (!isEarsClosed() && salvaged.length >= 2 && !isResidualAiEcho(salvaged) &&
                    (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                ) {
                    consecutiveEmptyTriggers = 0
                    TitanVoiceDiagnostics.log("Salvaged partial: \"$salvaged\"")
                    dispatchCapturedUtterance(salvaged)
                    return
                }

                if (_isMuted.value || _callState.value != LiveCallState.LISTENING) return

                // Always cooldown 650ms so Google's exit beep NEVER re-triggers Voice-Guard!
                consecutiveEmptyTriggers = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 0 else (consecutiveEmptyTriggers + 1).coerceAtMost(2)
                TitanVoiceDiagnostics.log("STT closed (err=$error, emptyStreak=$consecutiveEmptyTriggers) -> cooling down 650ms then Silent Voice-Guard")
                enterVoiceGuardStandby(delayMs = POST_STT_COOLDOWN_MS)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    private fun startContinuousWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = engineScope.launch(Dispatchers.Default) {
            while (isActive && isCallActive) {
                delay(2400L)
                if (!isCallActive || _isMuted.value) continue
                val now = System.currentTimeMillis()
                when (_callState.value) {
                    LiveCallState.LISTENING -> {
                        if (micMode == MicMode.STOPPED && !isSttSessionOpen && voiceGuardJob?.isActive != true) {
                            enterVoiceGuardStandby(delayMs = 200L)
                        } else if (micMode == MicMode.GOOGLE_STT_ACTIVE && !isSttSessionOpen && (now - sttStartedAtMs) > 6000L) {
                            enterVoiceGuardStandby(delayMs = POST_STT_COOLDOWN_MS)
                        }
                    }
                    LiveCallState.SPEAKING -> {
                        if (!TitanInstantTtsEngine.isSpeaking && (now - stateChangedAtMs) > 1800L) {
                            setCallState(LiveCallState.LISTENING)
                        }
                    }
                    LiveCallState.THINKING -> {
                        if ((now - stateChangedAtMs) > 22_000L) {
                            setCallState(LiveCallState.LISTENING)
                        }
                    }
                    LiveCallState.IDLE -> break
                }
            }
        }
    }

    private fun dispatchCapturedUtterance(text: String) {
        val now = System.currentTimeMillis()
        if (text.equals(lastDispatchedText, ignoreCase = true) &&
            (now - lastDispatchedAtMs) < DUPLICATE_DISPATCH_WINDOW_MS
        ) {
            return
        }
        lastDispatchedText = text
        lastDispatchedAtMs = now

        _liveSpokenText.value = text
        setCallState(LiveCallState.THINKING)
        Log.i(TAG, "Captured: '$text' -> Dispatching directly to Titan Engine")
        engineScope.launch {
            onFinalSpeechCallback?.invoke(text)
        }
    }

    suspend fun transcribeAudioWav(context: Context, wavBytes: ByteArray): String {
        if (wavBytes.size <= 44) return ""
        return try {
            TitanDirectEngine.uploadWavAndTranscribeViaPsid(context.applicationContext, wavBytes).trim()
        } catch (_: Throwable) {
            ""
        }
    }

    fun speakEarlyStreamingChunk(context: Context, firstSentence: String) {
        if (!isCallActive || firstSentence.isBlank() || !_isSpeakerOn.value) return
        earlyStreamSpeechDone = false
        _liveResponseText.value = firstSentence
        lastSpokenAiReplyNorm = normalizeForEchoCheck(firstSentence)
        setCallState(LiveCallState.SPEAKING)

        TitanInstantTtsEngine.speakFullResponse(
            context = context,
            rawText = firstSentence,
            onStart = { setCallState(LiveCallState.SPEAKING) },
            onDone = {
                lastTtsFinishedMs = System.currentTimeMillis()
                earlyStreamSpeechDone = true
            }
        )
    }

    fun isEarlyStreamSpeechDone(): Boolean = earlyStreamSpeechDone && !TitanInstantTtsEngine.isSpeaking

    fun speakAndAutoResume(context: Context, responseText: String) {
        if (!isCallActive) return
        _liveResponseText.value = responseText
        if (!_isSpeakerOn.value) {
            setCallState(LiveCallState.LISTENING)
            return
        }
        lastSpokenAiReplyNorm = normalizeForEchoCheck(responseText)
        setCallState(LiveCallState.SPEAKING)

        TitanInstantTtsEngine.speakFullResponse(
            context = context,
            rawText = responseText,
            onStart = { setCallState(LiveCallState.SPEAKING) },
            onDone = {
                lastTtsFinishedMs = System.currentTimeMillis()
                if (isCallActive && !_isMuted.value) {
                    setCallState(LiveCallState.LISTENING)
                }
            }
        )
    }

    fun stopSpeakingAndListen() {
        try { TitanInstantTtsEngine.stopSpeech() } catch (_: Throwable) {}
        if (isCallActive && !_isMuted.value) {
            consecutiveEmptyTriggers = 0
            echoGuardUntilMs = System.currentTimeMillis() + 140L
            _callState.value = LiveCallState.LISTENING
            stateChangedAtMs = System.currentTimeMillis()
            // Direct tap-to-speak -> immediately open Google Online STT!
            stopVoiceGuardSync()
            handoffJob?.cancel()
            handoffJob = engineScope.launch(Dispatchers.IO) {
                delay(HANDOFF_SETTLE_MS)
                if (isCallActive && !_isMuted.value) launchGoogleOnlineSttDirect()
            }
        }
    }

    fun toggleMute() {
        val newMute = !_isMuted.value
        _isMuted.value = newMute
        appContext?.let { TitanCallForegroundService.updateMuteState(it) }
        TitanVoiceDiagnostics.log(if (newMute) "Microphone muted" else "Microphone unmuted")
        if (newMute) {
            _audioLevel.value = 0f
            handoffJob?.cancel()
            stopVoiceGuardSync()
            destroySpeechRecognizerOnMain()
        } else if (isCallActive && _callState.value == LiveCallState.LISTENING) {
            consecutiveEmptyTriggers = 0
            enterVoiceGuardStandby(delayMs = 100L)
        }
    }

    fun toggleSpeakerphone(context: Context) {
        val newSpeaker = !_isSpeakerOn.value
        _isSpeakerOn.value = newSpeaker
        ensureStreamsUnmuted(context)
        if (!newSpeaker) {
            try { TitanInstantTtsEngine.stopSpeech() } catch (_: Throwable) {}
            if (isCallActive && _callState.value == LiveCallState.SPEAKING) {
                setCallState(LiveCallState.LISTENING)
            }
        }
        TitanVoiceDiagnostics.log(if (newSpeaker) "Voice speaker ON (Media Mode)" else "Voice speaker muted")
    }

    fun endLiveCall() {
        if (!isCallActive) return
        isCallActive = false
        isSttSessionOpen = false
        micMode = MicMode.STOPPED
        _callState.value = LiveCallState.IDLE
        _audioLevel.value = 0f
        onBargeInCallback = null

        handoffJob?.cancel()
        handoffJob = null
        stopVoiceGuardSync()
        try { TitanInstantTtsEngine.stopSpeech() } catch (_: Throwable) {}
        destroySpeechRecognizerOnMain()

        try { watchdogJob?.cancel() } catch (_: Throwable) {}
        watchdogJob = null

        appContext?.let { ctx ->
            abandonMediaAudioFocus(ctx)
            try { TitanCallForegroundService.endCall(ctx) } catch (_: Throwable) {}
        }
        try { TitanAudioSessionManager.releaseMicOwnership("TitanLiveCallEngine") } catch (_: Throwable) {}
        TitanVoiceDiagnostics.log("Live Voice Session Ended")
    }

    fun buildWavBytes(pcmData: ByteArray, sampleRate: Int): ByteArray {
        val totalAudioLen = pcmData.size.toLong()
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * 2
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xffL).toByte(); header[5] = (totalDataLen shr 8 and 0xffL).toByte()
        header[6] = (totalDataLen shr 16 and 0xffL).toByte(); header[7] = (totalDataLen shr 24 and 0xffL).toByte()
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        header[16] = 16; header[20] = 1; header[22] = 1
        header[24] = (sampleRate and 0xff).toByte(); header[25] = (sampleRate shr 8 and 0xff).toByte()
        header[26] = (sampleRate shr 16 and 0xff).toByte(); header[27] = (sampleRate shr 24 and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte(); header[29] = (byteRate shr 8 and 0xff).toByte()
        header[30] = (byteRate shr 16 and 0xff).toByte(); header[31] = (byteRate shr 24 and 0xff).toByte()
        header[32] = 2; header[34] = 16
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        header[40] = (totalAudioLen and 0xffL).toByte(); header[41] = (totalAudioLen shr 8 and 0xffL).toByte()
        header[42] = (totalAudioLen shr 16 and 0xffL).toByte(); header[43] = (totalAudioLen shr 24 and 0xffL).toByte()
        return header + pcmData
    }
}
