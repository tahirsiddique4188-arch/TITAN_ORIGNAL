package com.titan.ide.voice

import android.content.Context
import android.util.Log
import java.io.File

/**
 * TitanOfflineWhisperStt — Lightweight Zero-Bloat Stub + Legacy 103MB Model Auto-Cleaner (v3.12)
 */
object TitanOfflineWhisperStt {

    private const val TAG = "TitanOfflineWhisperStt"

    fun isModelDownloaded(context: Context): Boolean = false

    fun cleanupLegacyModels(context: Context) {
        try {
            val dirs = listOf(
                File(context.filesDir, "whisper_tiny"),
                File(context.filesDir, "sherpa_whisper"),
                File(context.filesDir, "sherpa_models"),
                File(context.cacheDir, "whisper_tiny"),
                File(context.cacheDir, "sherpa_whisper")
            )
            for (d in dirs) {
                if (d.exists()) {
                    val deleted = d.deleteRecursively()
                    Log.i(TAG, "Cleaned legacy model dir ${d.name}: deleted=$deleted")
                }
            }
            // Also sweep any leftover .onnx files in filesDir/cacheDir
            listOf(context.filesDir, context.cacheDir).forEach { base ->
                base.listFiles()?.forEach { f ->
                    if (f.name.endsWith(".onnx", ignoreCase = true) || f.name.contains("whisper", ignoreCase = true)) {
                        f.deleteRecursively()
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    suspend fun ensureReady(
        context: Context,
        onStatus: (String) -> Unit = {}
    ): Boolean {
        onStatus("")
        return false
    }

    suspend fun transcribePcm16k(
        context: Context,
        pcm16kMonoBytes: ByteArray,
        onStatus: (String) -> Unit = {}
    ): String {
        onStatus("")
        return ""
    }

    fun release() {}
}
