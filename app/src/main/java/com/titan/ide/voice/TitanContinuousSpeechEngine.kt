package com.titan.ide.voice

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * TitanContinuousSpeechEngine v4.2 — Media-Mode Keyless Continuous Multilingual Speech Engine
 *
 * - Strictly stays in AudioManager.MODE_NORMAL (ZERO Phone Call mode).
 * - Works 100% without API key or PSID using Google Speech Services + Android 13+ Segmented
 *   Session + Android 14+ Multi-Language Auto-Detection.
 */
object TitanContinuousSpeechEngine {

    private const val TAG = "TitanSpeechEngine"
    private const val SEGMENTED_SILENCE_MS = 60_000L
    private const val PAUSE_SAFETY_TIMEOUT_MS = 45_000L

    private val AUTO_DETECT_LANGUAGES = arrayListOf(
        "bn-IN", "hi-IN", "en-IN", "en-US",
        "ur-IN", "ta-IN", "te-IN", "mr-IN",
        "gu-IN", "pa-IN", "as-IN", "or-IN", "kn-IN", "ml-IN"
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null

    @Volatile private var shouldKeepListening = false
    @Volatile private var isSessionOpen = false
    @Volatile private var useSegmentedMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    @Volatile private var sessionStartedAtMs = 0L
    @Volatile private var isEchoFilterActive = false
    @Volatile private var pausedAtMs = 0L
    @Volatile private var appContext: Context? = null
    @Volatile private var ownsCallService = false
    @Volatile private var lastPartial = ""

    private var onPartialCallback: ((String) -> Unit)? = null
    private var onFinalCallback: ((String) -> Unit)? = null
    var onBargeInTriggered: (() -> Unit)? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _activeLanguageTag = MutableStateFlow("auto")
    val activeLanguageTag: StateFlow<String> = _activeLanguageTag.asStateFlow()

    private val restartRunnable = Runnable {
        if (shouldKeepListening && !isSessionOpen) {
            startRecognizerOnMain()
        }
    }

    fun startContinuousListening(
        context: Context,
        languageTag: String? = null,
        pauseOnResultForLiveTurn: Boolean = false,
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit
    ) {
        val appCtx = context.applicationContext
        if (!TitanAudioSessionManager.requestMicOwnership("TitanContinuousSpeechEngine")) {
            Log.w(TAG, "Mic ownership held by higher-priority live call")
            return
        }

        appContext = appCtx
        if (!languageTag.isNullOrBlank()) {
            _activeLanguageTag.value = languageTag
        }
        onPartialCallback = onPartial
        onFinalCallback = onResult
        shouldKeepListening = true
        isSessionOpen = false
        useSegmentedMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        isEchoFilterActive = false
        pausedAtMs = 0L
        lastPartial = ""
        _isListening.value = true
        _partialText.value = ""

        try {
            (appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode =
                AudioManager.MODE_NORMAL
        } catch (_: Throwable) {}

        if (!ownsCallService && !TitanCallForegroundService.isCallServiceRunning) {
            try {
                TitanCallForegroundService.startCall(appCtx)
                ownsCallService = true
            } catch (e: Throwable) {
                Log.w(TAG, "Foreground service start failed: ${e.message}")
            }
        }

        scheduleRestart(60L)
    }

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

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (!shouldKeepListening) return
        mainHandler.postDelayed(restartRunnable, delayMs.coerceAtLeast(60L))
    }

    private fun recreateAndRestart(delayMs: Long) {
        mainHandler.post {
            isSessionOpen = false
            try { speechRecognizer?.cancel() } catch (_: Throwable) {}
            try { speechRecognizer?.destroy() } catch (_: Throwable) {}
            speechRecognizer = null
            if (shouldKeepListening) {
                scheduleRestart(delayMs)
            }
        }
    }

    @SuppressLint("InlinedApi")
    private fun startRecognizerOnMain() {
        val ctx = appContext ?: return
        if (!shouldKeepListening) return

        mainHandler.post {
            if (!shouldKeepListening) return@post
            try {
                if (speechRecognizer == null) {
                    if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                        Log.w(TAG, "SpeechRecognizer unavailable on device")
                        return@post
                    }
                    val googleComp = findGoogleRecognitionComponent(ctx)
                    speechRecognizer = if (googleComp != null) {
                        SpeechRecognizer.createSpeechRecognizer(ctx, googleComp)
                    } else {
                        SpeechRecognizer.createSpeechRecognizer(ctx)
                    }.apply {
                        setRecognitionListener(createListener())
                    }
                }

                val pref = _activeLanguageTag.value.trim()
                val explicitTag = if (pref.isNotBlank() && !pref.equals("auto", ignoreCase = true)) {
                    pref
                } else {
                    val selected = TitanAssistantConfig.getSelectedLanguage(ctx)
                    if (selected.code != TitanAssistantConfig.LANG_AUTO) selected.bcp47Tag else null
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)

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

                    if (useSegmentedMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        putExtra(
                            RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                            RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS
                        )
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SEGMENTED_SILENCE_MS)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, SEGMENTED_SILENCE_MS)
                    }
                }

                lastPartial = ""
                isSessionOpen = true
                sessionStartedAtMs = System.currentTimeMillis()
                speechRecognizer?.startListening(intent)
            } catch (e: Throwable) {
                isSessionOpen = false
                Log.w(TAG, "Recognizer start error: ${e.message}")
                recreateAndRestart(250L)
            }
        }
    }

    private fun isPausedNow(): Boolean {
        if (isEchoFilterActive && pausedAtMs > 0L &&
            System.currentTimeMillis() - pausedAtMs > PAUSE_SAFETY_TIMEOUT_MS
        ) {
            isEchoFilterActive = false
            pausedAtMs = 0L
        }
        return isEchoFilterActive
    }

    private fun createListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!shouldKeepListening) return
                isSessionOpen = true
                _audioLevel.value = 0.1f
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                if (!shouldKeepListening || isPausedNow()) return
                _audioLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1.0f)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                if (!useSegmentedMode) isSessionOpen = false
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!shouldKeepListening || isPausedNow()) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                if (partial.isNotBlank()) {
                    lastPartial = partial
                    _partialText.value = partial
                    onPartialCallback?.invoke(partial)
                }
            }

            override fun onSegmentResults(segmentResults: Bundle) {
                if (!shouldKeepListening || isPausedNow()) return
                val text = segmentResults
                    .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                    .ifBlank { lastPartial }
                lastPartial = ""
                if (text.isNotBlank()) {
                    _partialText.value = text
                    onPartialCallback?.invoke(text)
                    onFinalCallback?.invoke(text)
                }
            }

            override fun onEndOfSegmentedSession() {
                isSessionOpen = false
                if (shouldKeepListening) scheduleRestart(60L)
            }

            override fun onResults(results: Bundle?) {
                isSessionOpen = false
                if (!shouldKeepListening) return
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                    .ifBlank { lastPartial }
                lastPartial = ""
                if (!isPausedNow() && text.isNotBlank()) {
                    _partialText.value = text
                    onPartialCallback?.invoke(text)
                    onFinalCallback?.invoke(text)
                }
                if (shouldKeepListening) scheduleRestart(80L)
            }

            override fun onError(error: Int) {
                isSessionOpen = false
                if (!shouldKeepListening) return

                val elapsed = System.currentTimeMillis() - sessionStartedAtMs
                if (useSegmentedMode && elapsed < 1200L &&
                    (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
                ) {
                    useSegmentedMode = false
                    recreateAndRestart(160L)
                    return
                }

                val salvaged = lastPartial.trim()
                lastPartial = ""
                if (!isPausedNow() && salvaged.length >= 2 &&
                    (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                ) {
                    _partialText.value = salvaged
                    onPartialCallback?.invoke(salvaged)
                    onFinalCallback?.invoke(salvaged)
                }

                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleRestart(90L)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_AUDIO -> recreateAndRestart(220L)
                    else -> scheduleRestart(260L)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    fun setPaused(paused: Boolean) {
        isEchoFilterActive = paused
        pausedAtMs = if (paused) System.currentTimeMillis() else 0L
    }

    fun stopListening() {
        shouldKeepListening = false
        isSessionOpen = false
        isEchoFilterActive = false
        pausedAtMs = 0L
        lastPartial = ""
        _isListening.value = false
        _audioLevel.value = 0f
        _partialText.value = ""
        mainHandler.removeCallbacks(restartRunnable)

        mainHandler.post {
            try { speechRecognizer?.cancel() } catch (_: Throwable) {}
            try { speechRecognizer?.destroy() } catch (_: Throwable) {}
            speechRecognizer = null
        }

        if (ownsCallService) {
            ownsCallService = false
            appContext?.let { ctx ->
                try { TitanCallForegroundService.endCall(ctx) } catch (_: Throwable) {}
            }
        }
        try { TitanAudioSessionManager.releaseMicOwnership("TitanContinuousSpeechEngine") } catch (_: Throwable) {}
    }

    fun stopContinuousListening() = stopListening()
    fun getPreferredLanguageTag(context: Context): String = _activeLanguageTag.value
    fun setPreferredLanguageTag(context: Context, langTag: String) {
        _activeLanguageTag.value = langTag.ifBlank { "auto" }
    }
    fun cycleLanguage(context: Context): String = _activeLanguageTag.value
}
