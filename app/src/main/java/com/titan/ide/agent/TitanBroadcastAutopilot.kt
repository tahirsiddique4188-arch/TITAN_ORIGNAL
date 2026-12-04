package com.titan.ide.agent

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Environment
import android.util.Log
import androidx.core.content.FileProvider
import com.example.services.TitanAccessibilityService
import com.titan.ide.media.video.Titan2DCartoonVideoEngine
import com.titan.ide.media.video.TitanStoryDirectorEngine
import com.titan.ide.network.TitanDirectEngine
import com.titan.ide.voice.TitanEdgeNeuralTts
import com.titan.ide.voice.TitanInstantTtsEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BroadcastArtifact(
    val id: String,
    val title: String,
    val mediaType: String, // "AUDIO" or "VIDEO"
    val filePath: String,
    val scriptText: String,
    val createdAt: String,
    val sharedTo: String = ""
)

data class BroadcastIntentRequest(
    val topic: String,
    val wantsVideo: Boolean,
    val recipientName: String
)

/**
 * TitanBroadcastAutopilot v26.1 — 100% Zero-Tap Hands-Free Autonomous Broadcast Engine
 *
 * User simply speaks or types:
 *  - "টাইটান, পটেটো চিপস বানানোর একটা ব্রডকাস্ট তৈরি করো"
 *  - "পটেটো চিপস বানানোর ব্রডকাস্ট ভিডিও বানিয়ে WhatsApp-এ রাহুলকে সেন্ড করে দাও"
 *
 * Without tapping a single button, Titan automatically:
 *  1. Writes a lively 2-speaker natural broadcast script (Host 1 + Host 2) in the user's language.
 *  2. Synthesizes every line with distinct Microsoft Edge Neural Voices into a real MP3 file
 *     (OR renders a full MP4 video with Titan2DCartoonVideoEngine if video was requested).
 *  3. Saves the artifact to Downloads/TitanBroadcasts/ and records it in Broadcast Studio history.
 *  4. If a WhatsApp recipient was mentioned, automatically opens WhatsApp share with the MP3/MP4
 *     AND uses Accessibility (TitanDynamicAgentLoop) to search the contact and tap Send!
 *  5. If no recipient was mentioned, automatically plays the finished broadcast audio aloud!
 */
object TitanBroadcastAutopilot {

    private const val TAG = "TitanBroadcastAutopilot"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _artifacts = MutableStateFlow<List<BroadcastArtifact>>(emptyList())
    val artifacts: StateFlow<List<BroadcastArtifact>> = _artifacts.asStateFlow()

    @Volatile private var activeJob: Job? = null
    @Volatile private var previewPlayer: MediaPlayer? = null

    fun stopActiveBroadcast() {
        try { activeJob?.cancel() } catch (_: Throwable) {}
        activeJob = null
        _isRunning.value = false
        _statusText.value = ""
        stopAudioPreview()
    }

    fun stopAudioPreview() {
        try {
            previewPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        } catch (_: Throwable) {}
        previewPlayer = null
    }

    fun playAudioFile(filePath: String, onDone: (() -> Unit)? = null) {
        stopAudioPreview()
        try { TitanInstantTtsEngine.stopSpeech() } catch (_: Throwable) {}
        val f = File(filePath)
        if (!f.exists() || f.length() < 200L) {
            onDone?.invoke()
            return
        }
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(f.absolutePath)
                setOnCompletionListener {
                    stopAudioPreview()
                    onDone?.invoke()
                }
                setOnErrorListener { _, _, _ ->
                    stopAudioPreview()
                    onDone?.invoke()
                    true
                }
                prepare()
                start()
            }
            previewPlayer = mp
        } catch (e: Throwable) {
            Log.e(TAG, "playAudioFile error: ${e.message}")
            onDone?.invoke()
        }
    }

    /**
     * Detects natural Bengali, Banglish, Hindi, Hinglish, or English hands-free broadcast/podcast requests.
     */
    fun detectBroadcastIntent(rawPrompt: String): BroadcastIntentRequest? {
        val clean = rawPrompt.trim()
        if (clean.length < 6) return null
        val lower = clean.lowercase()

        val hasBroadcastKeyword = lower.contains("broadcast") ||
            lower.contains("podcast") ||
            lower.contains("ব্রডকাস্ট") ||
            lower.contains("পডকাস্ট") ||
            lower.contains("ब्रॉडकास्ट") ||
            lower.contains("पॉडकास्ट")
        if (!hasBroadcastKeyword) return null

        val wantsVideo = lower.contains("video") || lower.contains("ভিডিও") ||
            lower.contains("shorts") || lower.contains("শর্টস") || lower.contains("वीडियो")

        val wantsShare = lower.contains("whatsapp") || lower.contains("হোয়াটসঅ্যাপ") ||
            lower.contains("হোয়াটসঅ্যাপ") || lower.contains("সেন্ড") ||
            lower.contains("পাঠিয়ে") || lower.contains("পাঠিয়ে") ||
            lower.contains("পাঠাও") || lower.contains("send") || lower.contains("भेज")

        var recipient = ""
        if (wantsShare) {
            val recipientPatterns = listOf(
                Regex("""(?i)(?:whatsapp[- ]?(?:এ|e|pe|par|me|তে)?\s+)([^\s,।.!?]+?)(?:কে|ke|ko)?\s+(?:সেন্ড|পাঠ|send|bhej)"""),
                Regex("""(?i)(?:send\s+(?:to|it\s+to)\s+)([a-zA-Z0-9\u0980-\u09FF\u0900-\u097F_ ]{2,24})"""),
                Regex("""(?i)([a-zA-Z\u0980-\u09FF\u0900-\u097F]{2,20})(?:কে|ke|ko)\s+(?:সেন্ড|পাঠ|send|bhej)""")
            )
            for (pat in recipientPatterns) {
                val m = pat.find(clean)
                if (m != null) {
                    val cand = m.groupValues[1].trim()
                        .replace(Regex("(?i)^(whatsapp|একে|তাকে|ওকে|him|her|it|video|audio|ব্রডকাস্ট|অডিও|ভিডিও)$"), "")
                        .trim()
                    if (cand.length >= 2) {
                        recipient = cand
                        break
                    }
                }
            }
        }

        return BroadcastIntentRequest(
            topic = clean,
            wantsVideo = wantsVideo,
            recipientName = recipient
        )
    }

    fun launchAutonomousBroadcast(
        context: Context,
        topic: String,
        wantsVideo: Boolean = false,
        recipientName: String = "",
        onChatPost: (String) -> Unit = {},
        onSpokenUpdate: (String) -> Unit = {}
    ) {
        val appCtx = context.applicationContext
        activeJob?.cancel()
        _isRunning.value = true
        _statusText.value = "Step 1/4: Writing 2-speaker broadcast script..."

        activeJob = scope.launch {
            try {
                val isBn = topic.any { it in '\u0980'..'\u09FF' }
                val isHi = topic.any { it in '\u0900'..'\u097F' }
                val langLabel = when {
                    isBn -> "natural conversational Bengali (বাংলা)"
                    isHi -> "natural conversational Hindi (हिन्दी)"
                    else -> "natural conversational English"
                }

                // STEP 1: Generate lively 2-speaker dialogue script
                val scriptPrompt = """
                    Write a crisp, engaging 2-speaker radio/podcast broadcast dialogue about: "$topic"
                    Language: $langLabel.
                    Format STRICTLY as 6 to 8 alternating lines starting with:
                    HOST1: <line>
                    HOST2: <line>
                    Rules:
                    - Make it sound like two real energetic human hosts talking naturally.
                    - Zero markdown, zero asterisks, zero stage directions, zero emojis.
                    - Keep each line 1 to 2 short spoken sentences so audio sounds crisp and fast.
                """.trimIndent()

                val rawScript = TitanDirectEngine.executePrompt(
                    context = appCtx,
                    prompt = scriptPrompt
                ).trim()

                val parsedLines = parseDialogueLines(rawScript, topic, isBn, isHi)
                val formattedScript = parsedLines.joinToString("\n") { (spk, line) -> "$spk: $line" }

                val outDir = getBroadcastOutputDir(appCtx)
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val createdDisplay = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())

                var finalMediaFile: File? = null
                var finalType = "AUDIO"

                if (wantsVideo) {
                    // STEP 2B: Render full MP4 Video Broadcast automatically
                    _statusText.value = "Step 2/4: Rendering Broadcast Video (MP4)..."
                    val videoRes = try {
                        Titan2DCartoonVideoEngine.generate2DCartoonVideo(
                            context = appCtx,
                            rawStory = formattedScript.ifBlank { topic },
                            aspect = TitanStoryDirectorEngine.VideoAspect.PORTRAIT_9_16,
                            fps = 30,
                            defaultVoiceId = if (isBn) "nabanita" else if (isHi) "swara" else "neerja",
                            onProgress = { msg ->
                                _statusText.value = "Video: $msg"
                            }
                        )
                    } catch (_: Throwable) { null }
                    val renderedFile = videoRes?.videoFile
                    if (renderedFile != null && renderedFile.exists() && renderedFile.length() > 1024L) {
                        val targetMp4 = File(outDir, "Titan_Broadcast_Video_$ts.mp4")
                        renderedFile.copyTo(targetMp4, overwrite = true)
                        finalMediaFile = targetMp4
                        finalType = "VIDEO"
                    }
                }

                // STEP 2A: Synthesize Multi-Voice Neural Audio MP3 (primary for Audio, or fallback if Video fails)
                if (finalMediaFile == null) {
                    _statusText.value = "Step 2/4: Synthesizing 2-voice Edge Neural Audio..."
                    val voice1 = when {
                        isBn -> "nabanita"
                        isHi -> "swara"
                        else -> "neerja"
                    }
                    val voice2 = when {
                        isBn -> "bashkar"
                        isHi -> "madhur"
                        else -> "prabhat"
                    }
                    val langCode = when {
                        isBn -> "bn"
                        isHi -> "hi"
                        else -> "en"
                    }

                    val mergedMp3 = ByteArrayOutputStream()
                    parsedLines.forEachIndexed { idx, (spk, line) ->
                        _statusText.value = "Step 2/4: Voice ${idx + 1}/${parsedLines.size} ($spk)..."
                        val vid = if (spk == "HOST1") voice1 else voice2
                        val mp3Chunk = TitanEdgeNeuralTts.synthesizeMp3(
                            context = appCtx,
                            rawText = line,
                            voiceId = vid,
                            langHint = langCode,
                            timeoutMs = 9500L
                        )
                        if (mp3Chunk != null && mp3Chunk.size > 200) {
                            mergedMp3.write(mp3Chunk)
                        }
                    }

                    val audioBytes = mergedMp3.toByteArray()
                    if (audioBytes.size > 400) {
                        val mp3File = File(outDir, "Titan_Broadcast_Audio_$ts.mp3")
                        mp3File.writeBytes(audioBytes)
                        finalMediaFile = mp3File
                        finalType = "AUDIO"
                    }
                }

                // STEP 3: Save to Broadcast Studio History & post to Chat
                val artifact = BroadcastArtifact(
                    id = ts,
                    title = topic.take(48),
                    mediaType = finalType,
                    filePath = finalMediaFile?.absolutePath.orEmpty(),
                    scriptText = formattedScript,
                    createdAt = createdDisplay,
                    sharedTo = recipientName
                )
                _artifacts.value = listOf(artifact) + _artifacts.value.take(19)

                val chatReport = buildString {
                    append("🎙️ **Titan Autonomous Broadcast Ready ($finalType)**\n\n")
                    append(formattedScript)
                    if (finalMediaFile != null) {
                        append("\n\n✅ Saved: `${finalMediaFile.name}`")
                    }
                    if (recipientName.isNotBlank()) {
                        append("\n📤 Auto-sending to **$recipientName** on WhatsApp...")
                    }
                }
                onChatPost(chatReport)

                // STEP 4: Hands-Free Auto-Share to WhatsApp OR Auto-Play!
                if (finalMediaFile != null && recipientName.isNotBlank()) {
                    _statusText.value = "Step 4/4: Auto-sending to $recipientName on WhatsApp..."
                    shareMediaToWhatsAppAutonomous(
                        context = appCtx,
                        file = finalMediaFile,
                        mimeType = if (finalType == "VIDEO") "video/mp4" else "audio/mpeg",
                        recipientName = recipientName,
                        onDone = { summary ->
                            _isRunning.value = false
                            _statusText.value = ""
                            val spoken = if (isBn) {
                                "হয়ে গেছে ভাই! ব্রডকাস্ট $finalType বানিয়ে $recipientName-কে WhatsApp-এ পাঠিয়ে দিয়েছি।"
                            } else {
                                "Done! Broadcast $finalType created and sent to $recipientName on WhatsApp."
                            }
                            onChatPost("✅ WhatsApp status: $summary")
                            onSpokenUpdate(spoken)
                        }
                    )
                } else if (finalMediaFile != null && finalType == "AUDIO") {
                    _statusText.value = "Playing Broadcast Audio..."
                    playAudioFile(finalMediaFile.absolutePath) {
                        _isRunning.value = false
                        _statusText.value = ""
                    }
                } else {
                    _isRunning.value = false
                    _statusText.value = ""
                    val spoken = if (isBn) {
                        "ভাই, তোমার ব্রডকাস্ট রেডি হয়ে গেছে এবং সেভ করা হয়েছে।"
                    } else {
                        "Your broadcast is ready and saved."
                    }
                    onSpokenUpdate(spoken)
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Autonomous broadcast error", e)
                _isRunning.value = false
                _statusText.value = ""
                onChatPost("⚠️ Broadcast generation interrupted: ${e.message}")
            }
        }
    }

    fun shareMediaToWhatsAppAutonomous(
        context: Context,
        file: File,
        mimeType: String,
        recipientName: String,
        onDone: (String) -> Unit = {}
    ) {
        scope.launch {
            try {
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    file
                )
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    context.startActivity(sendIntent)
                } catch (_: Exception) {
                    val chooser = Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = mimeType
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        },
                        "Share Broadcast"
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(chooser)
                }

                if (recipientName.isNotBlank() && TitanAccessibilityService.isServiceRunning()) {
                    delay(1500L)
                    TitanDynamicAgentLoop.dispatchBackgroundSubAgent(
                        context = context,
                        userGoal = "On the open WhatsApp share screen, tap Search, type \"$recipientName\", tap the matching contact \"$recipientName\", tap the green Send arrow button, and if a media preview appears tap the final Send button.",
                        onCompleted = { summary -> onDone(summary) }
                    )
                } else {
                    delay(800L)
                    onDone("Opened WhatsApp share for ${file.name}")
                }
            } catch (e: Throwable) {
                onDone("Share error: ${e.message}")
            }
        }
    }

    /**
     * Composable Dynamic Tool Primitive for TitanDynamicAgentLoop:
     * Generates a 2-voice broadcast MP3 or MP4 video dynamically and returns (File?, summary).
     */
    suspend fun generateBroadcastFileSync(
        context: Context,
        topic: String,
        wantsVideo: Boolean
    ): Pair<File?, String> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val isBn = topic.any { it in '\u0980'..'\u09FF' }
        val isHi = topic.any { it in '\u0900'..'\u097F' }
        val langLabel = when {
            isBn -> "natural conversational Bengali (বাংলা)"
            isHi -> "natural conversational Hindi (हिन्दी)"
            else -> "natural conversational English"
        }
        val scriptPrompt = """
            Write a crisp, engaging 2-speaker radio/podcast broadcast dialogue about: "$topic"
            Language: $langLabel.
            Format STRICTLY as 6 to 8 alternating lines starting with:
            HOST1: <line>
            HOST2: <line>
            Zero markdown, zero asterisks, zero emojis.
        """.trimIndent()
        val rawScript = TitanDirectEngine.executePrompt(context = appCtx, prompt = scriptPrompt).trim()
        val parsedLines = parseDialogueLines(rawScript, topic, isBn, isHi)
        val formattedScript = parsedLines.joinToString("\n") { (spk, line) -> "$spk: $line" }

        val outDir = getBroadcastOutputDir(appCtx)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val createdDisplay = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())

        var finalFile: File? = null
        var mediaType = "AUDIO"
        if (wantsVideo) {
            val videoRes = try {
                Titan2DCartoonVideoEngine.generate2DCartoonVideo(
                    context = appCtx,
                    rawStory = formattedScript.ifBlank { topic },
                    aspect = TitanStoryDirectorEngine.VideoAspect.PORTRAIT_9_16,
                    fps = 30,
                    defaultVoiceId = if (isBn) "nabanita" else if (isHi) "swara" else "neerja"
                )
            } catch (_: Throwable) { null }
            val rf = videoRes?.videoFile
            if (rf != null && rf.exists() && rf.length() > 1024L) {
                val mp4 = File(outDir, "Titan_Broadcast_Video_$ts.mp4")
                rf.copyTo(mp4, overwrite = true)
                finalFile = mp4
                mediaType = "VIDEO"
            }
        }
        if (finalFile == null) {
            val voice1 = if (isBn) "nabanita" else if (isHi) "swara" else "neerja"
            val voice2 = if (isBn) "bashkar" else if (isHi) "madhur" else "prabhat"
            val langCode = if (isBn) "bn" else if (isHi) "hi" else "en"
            val mergedMp3 = ByteArrayOutputStream()
            for ((spk, line) in parsedLines) {
                val vid = if (spk == "HOST1") voice1 else voice2
                val chunk = TitanEdgeNeuralTts.synthesizeMp3(appCtx, line, vid, langCode, timeoutMs = 9500L)
                if (chunk != null && chunk.size > 200) mergedMp3.write(chunk)
            }
            val bytes = mergedMp3.toByteArray()
            if (bytes.size > 400) {
                val mp3 = File(outDir, "Titan_Broadcast_Audio_$ts.mp3")
                mp3.writeBytes(bytes)
                finalFile = mp3
                mediaType = "AUDIO"
            }
        }
        if (finalFile != null) {
            _artifacts.value = listOf(
                BroadcastArtifact(ts, topic.take(48), mediaType, finalFile.absolutePath, formattedScript, createdDisplay)
            ) + _artifacts.value.take(19)
            finalFile to "Generated $mediaType file: ${finalFile.name}"
        } else {
            null to "Broadcast synthesis produced empty media"
        }
    }

    private fun parseDialogueLines(
        rawScript: String,
        topic: String,
        isBn: Boolean,
        isHi: Boolean
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        for (rawLine in rawScript.lines()) {
            val l = rawLine.trim()
            if (l.length < 4) continue
            when {
                l.startsWith("HOST1:", ignoreCase = true) || l.startsWith("Host 1:", ignoreCase = true) -> {
                    val text = l.substringAfter(":").trim()
                    if (text.isNotBlank()) out.add("HOST1" to text)
                }
                l.startsWith("HOST2:", ignoreCase = true) || l.startsWith("Host 2:", ignoreCase = true) -> {
                    val text = l.substringAfter(":").trim()
                    if (text.isNotBlank()) out.add("HOST2" to text)
                }
                l.contains(":") && l.substringBefore(":").length <= 16 -> {
                    val text = l.substringAfter(":").trim()
                    val spk = if (out.size % 2 == 0) "HOST1" else "HOST2"
                    if (text.isNotBlank()) out.add(spk to text)
                }
            }
        }
        if (out.isEmpty()) {
            if (isBn) {
                out.add("HOST1" to "নমস্কার বন্ধুরা, আজকের টাইটান ব্রডকাস্টে আমরা কথা বলব $topic নিয়ে।")
                out.add("HOST2" to "একদম ঠিক! চলো খুব সহজ ভাষায় ধাপে ধাপে পুরো বিষয়টা জেনে নিই।")
            } else if (isHi) {
                out.add("HOST1" to "नमस्ते दोस्तों, आज के टाइटन ब्रॉडकास्ट में हम बात करेंगे $topic के बारे में।")
                out.add("HOST2" to "बिल्कुल सही! चलिए आसान भाषा में स्टेप बाय स्टेप समझते हैं।")
            } else {
                out.add("HOST1" to "Welcome everyone to Titan Broadcast! Today we are exploring $topic.")
                out.add("HOST2" to "Let us dive right in and break it down step by step.")
            }
        }
        return out.take(10)
    }

    private fun getBroadcastOutputDir(context: Context): File {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val dir = File(downloads, "TitanBroadcasts")
        if (!dir.exists() && !dir.mkdirs()) {
            return File(context.getExternalFilesDir(null) ?: context.filesDir, "TitanBroadcasts").apply { mkdirs() }
        }
        return dir
    }
}
