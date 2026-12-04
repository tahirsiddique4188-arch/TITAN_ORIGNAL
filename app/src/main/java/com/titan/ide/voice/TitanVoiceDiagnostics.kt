package com.titan.ide.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TitanVoiceDiagnostics — Lightweight live log buffer for Titan Settings -> Voice Diagnostics -> View Logs.
 */
object TitanVoiceDiagnostics {

    private const val TAG = "TitanVoiceDiag"
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _statusMessage = MutableStateFlow("Continuous Hardware Mic + Gemini Multilingual Ready")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _diagnosticLogs = MutableStateFlow<List<String>>(emptyList())
    val diagnosticLogs: StateFlow<List<String>> = _diagnosticLogs.asStateFlow()

    fun setStatus(status: String) {
        _statusMessage.value = status
    }

    fun log(msg: String) {
        val stamp = timeFmt.format(Date())
        val line = "[$stamp] $msg"
        Log.i(TAG, msg)
        _diagnosticLogs.value = (_diagnosticLogs.value + line).takeLast(80)
    }

    fun clearLogs() {
        _diagnosticLogs.value = emptyList()
    }

    fun cleanupLegacyWhisperCache(context: Context) {
        try {
            val appFiles = context.applicationContext.filesDir
            val whisperDir = File(appFiles, "whisper_cpp")
            if (whisperDir.exists()) {
                whisperDir.deleteRecursively()
                log("Cleaned legacy whisper.cpp cache (freed ~75 MB)")
            }
            TitanOfflineWhisperStt.cleanupLegacyModels(context)
        } catch (_: Throwable) {}
    }
}
