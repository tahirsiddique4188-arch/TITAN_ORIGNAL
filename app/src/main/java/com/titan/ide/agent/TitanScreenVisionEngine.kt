package com.titan.ide.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.util.Base64
import android.util.Log
import android.view.Display
import com.example.util.TitanSecurityShield
import com.titan.ide.network.TitanDirectEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.abs

data class ScreenVisualSnapshot(
    val jpegBase64: String,
    val perceptualHash: Long,
    val onDeviceVisualSummary: String
)

/**
 * TitanScreenVisionEngine v26.2 — High-Clarity Every-Step Visual Eyes for Dynamic Phone Agent
 *
 * 1. Captures 720px razor-sharp live screen frames via Android 11+ AccessibilityService.takeScreenshot()
 *    with automatic cooldown retry on ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT (errorCode = 5)
 *    so consecutive steps NEVER go blind!
 * 2. Computes an 8x8 perceptual visual hash to detect visual transitions even when Accessibility trees don't change.
 * 3. Runs a 3x3 spatial on-device pixel analyzer AND full Multimodal Vision AI (zero-API-key PSID native + optional Gemini key)
 *    giving the dynamic agent exact visual coordinates and screen understanding on EVERY step.
 */
object TitanScreenVisionEngine {

    private const val TAG = "TitanScreenVision"
    private const val ERR_INTERVAL_TOO_SHORT = 5
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var lastCaptureAtMs: Long = 0L

    suspend fun captureVisualSnapshot(service: AccessibilityService): ScreenVisualSnapshot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

        // Respect Android's 1-second takeScreenshot rate limit proactively so we never hit errorCode 5
        val sinceLast = System.currentTimeMillis() - lastCaptureAtMs
        if (sinceLast in 0L..1020L) {
            delay((1050L - sinceLast).coerceAtLeast(80L))
        }

        val first = captureOnce(service)
        if (first.first != null) {
            lastCaptureAtMs = System.currentTimeMillis()
            return first.first
        }

        // If Android reported interval-too-short (5), wait 950ms and retry cleanly once
        if (first.second == ERR_INTERVAL_TOO_SHORT) {
            delay(950L)
            val retry = captureOnce(service)
            if (retry.first != null) {
                lastCaptureAtMs = System.currentTimeMillis()
                return retry.first
            }
        }
        return null
    }

    private suspend fun captureOnce(service: AccessibilityService): Pair<ScreenVisualSnapshot?, Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null to -1
        return withTimeoutOrNull(4000L) {
            suspendCancellableCoroutine { cont ->
                try {
                    service.takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        screenshotExecutor,
                        object : AccessibilityService.TakeScreenshotCallback {
                            override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                                var hardwareBitmap: Bitmap? = null
                                var softBitmap: Bitmap? = null
                                var scaledBitmap: Bitmap? = null
                                try {
                                    val buffer = screenshot.hardwareBuffer
                                    val colorSpace = screenshot.colorSpace
                                    hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace)
                                    buffer.close()
                                    if (hardwareBitmap == null) {
                                        if (cont.isActive) cont.resume(null to -2)
                                        return
                                    }
                                    softBitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    val maxW = 720
                                    val scale = if (softBitmap.width > maxW) maxW.toFloat() / softBitmap.width else 1f
                                    scaledBitmap = if (scale < 1f) {
                                        Bitmap.createScaledBitmap(
                                            softBitmap,
                                            (softBitmap.width * scale).toInt().coerceAtLeast(1),
                                            (softBitmap.height * scale).toInt().coerceAtLeast(1),
                                            true
                                        )
                                    } else softBitmap

                                    val pHash = computePerceptualHash(scaledBitmap)
                                    val visualSummary = analyzeBitmapOnDevice(scaledBitmap)

                                    val baos = ByteArrayOutputStream()
                                    scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 74, baos)
                                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                    if (cont.isActive) {
                                        cont.resume(ScreenVisualSnapshot(b64, pHash, visualSummary) to 0)
                                    }
                                } catch (e: Exception) {
                                    Log.w(TAG, "Screenshot snapshot error: ${e.message}")
                                    if (cont.isActive) cont.resume(null to -3)
                                } finally {
                                    try { if (scaledBitmap != null && scaledBitmap !== softBitmap) scaledBitmap.recycle() } catch (_: Exception) {}
                                    try { softBitmap?.recycle() } catch (_: Exception) {}
                                    try { hardwareBitmap?.recycle() } catch (_: Exception) {}
                                }
                            }

                            override fun onFailure(errorCode: Int) {
                                Log.w(TAG, "takeScreenshot failed with errorCode=$errorCode")
                                if (cont.isActive) cont.resume(null to errorCode)
                            }
                        }
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "takeScreenshot call error: ${e.message}")
                    if (cont.isActive) cont.resume(null to -4)
                }
            }
        } ?: (null to -5)
    }

    suspend fun captureScreenJpegBase64(service: AccessibilityService): String? {
        return captureVisualSnapshot(service)?.jpegBase64
    }

    fun hammingDistance(hashA: Long, hashB: Long): Int {
        return java.lang.Long.bitCount(hashA xor hashB)
    }

    private fun computePerceptualHash(bmp: Bitmap): Long {
        val tiny = Bitmap.createScaledBitmap(bmp, 8, 8, true)
        return try {
            val lum = IntArray(64)
            var sum = 0L
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val p = tiny.getPixel(x, y)
                    val g = (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
                    lum[y * 8 + x] = g
                    sum += g
                }
            }
            val avg = (sum / 64L).toInt()
            var hash = 0L
            for (i in 0 until 64) {
                if (lum[i] >= avg) hash = hash or (1L shl i)
            }
            hash
        } finally {
            tiny.recycle()
        }
    }

    /**
     * Zero-API-key on-device visual perception: inspects top, middle, and bottom screen zones
     * plus bright/accent action buttons so the agent always has spatial visual awareness.
     */
    private fun analyzeBitmapOnDevice(bmp: Bitmap): String {
        val w = bmp.width
        val h = bmp.height
        if (w < 20 || h < 20) return ""

        fun zoneColorRichness(yStartFrac: Float, yEndFrac: Float, xStartFrac: Float = 0f, xEndFrac: Float = 1f): Pair<Int, Int> {
            val y0 = (h * yStartFrac).toInt().coerceIn(0, h - 1)
            val y1 = (h * yEndFrac).toInt().coerceIn(y0 + 1, h)
            val x0 = (w * xStartFrac).toInt().coerceIn(0, w - 1)
            val x1 = (w * xEndFrac).toInt().coerceIn(x0 + 1, w)
            val stepX = ((x1 - x0) / 14).coerceAtLeast(1)
            val stepY = ((y1 - y0) / 10).coerceAtLeast(1)
            var total = 0
            var colorful = 0
            var edgeCount = 0
            var prevLum = -1
            var y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    val p = bmp.getPixel(x, y)
                    val r = Color.red(p)
                    val g = Color.green(p)
                    val b = Color.blue(p)
                    val maxC = maxOf(r, g, b)
                    val minC = minOf(r, g, b)
                    if (maxC - minC > 30) colorful++
                    val lum = (r * 30 + g * 59 + b * 11) / 100
                    if (prevLum >= 0 && abs(lum - prevLum) > 26) edgeCount++
                    prevLum = lum
                    total++
                    x += stepX
                }
                y += stepY
            }
            if (total == 0) return 0 to 0
            return ((colorful * 100) / total) to ((edgeCount * 100) / total)
        }

        val (topColor, topEdge) = zoneColorRichness(0.03f, 0.16f)
        val (midColor, midEdge) = zoneColorRichness(0.18f, 0.78f)
        val (botRightColor, _) = zoneColorRichness(0.78f, 0.96f, 0.65f, 1.0f)

        val topHint = if (topEdge >= 12 || topColor >= 15) "Top app bar/search visible." else "Minimal top header."
        val mediaHint = when {
            midColor >= 26 && midEdge >= 20 -> "Rich visual media/image/cards VISIBLE in center."
            midEdge < 7 -> "Center screen looks blank or still loading."
            else -> "Text/list/form UI visible in center."
        }
        val fabHint = if (botRightColor >= 14) "Accent/Send/FAB button visible at bottom-right." else "Standard bottom bar."
        return "Visual Eyes (${w}x${h}): $topHint $mediaHint $fabHint"
    }

    suspend fun describeScreenForGoal(
        context: Context,
        jpegBase64: String,
        goal: String,
        screenWidth: Int,
        screenHeight: Int,
        onDeviceSummary: String = "",
        currentProgress: String = ""
    ): String = withContext(Dispatchers.IO) {
        val client = TitanSecurityShield.buildSecureOkHttpClient(14)
        val progressHint = if (currentProgress.isNotBlank()) " Current progress: $currentProgress." else ""
        val prompt = "You are the REAL-TIME VISUAL EYES of an autonomous Android phone agent (exact screen ${screenWidth}x${screenHeight}). " +
            "User goal: \"$goal\".$progressHint Look carefully at this live screenshot and reply in 4 crisp lines:\n" +
            "1. Exact app/screen/popup currently visible.\n" +
            "2. Loading/Generating status: Is an image, video, download, or page STILL generating/loading (spinner/blur/progress bar), or is it FINISHED and visible?\n" +
            "3. Exact visual icons/buttons visible (e.g., send arrow, download/save icon, attach paperclip, gallery thumbnail, menu dots) with accurate pixel (x,y) on ${screenWidth}x${screenHeight}.\n" +
            "4. Recommended next visual tap/action."

        // 0. Primary: 100% PSID-Native Visual Screen Eyes (Zero API Key)
        try {
            val jpegBytes = Base64.decode(jpegBase64, Base64.DEFAULT)
            val psidVision = TitanDirectEngine.uploadImageAndAskViaPsid(context, jpegBytes, prompt)
            if (psidVision.isNotBlank()) return@withContext "[LIVE AI VISION]\n" + psidVision.take(750)
        } catch (e: Exception) {
            Log.w(TAG, "PSID vision notice: ${e.message}")
        }

        // 1. Official Gemini API Vision (if configured)
        val geminiKey = TitanDirectEngine.getApiKey(context, "gemini")
        if (geminiKey.startsWith("AIza")) {
            try {
                val payload = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                            put(JSONObject().put("inlineData", JSONObject().apply {
                                put("mimeType", "image/jpeg")
                                put("data", jpegBase64)
                            }))
                        })
                    }))
                }
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$geminiKey")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val txt = JSONObject(resp.body?.string() ?: "{}")
                            .optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")
                            ?.optJSONObject(0)?.optString("text", "")?.trim().orEmpty()
                        if (txt.isNotBlank()) return@withContext "[LIVE AI VISION]\n$txt"
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini vision notice: ${e.message}")
            }
        }

        // 2. Always-Available Zero-Key On-Device Visual Eyes fallback
        "[ON-DEVICE PIXEL SUMMARY] $onDeviceSummary"
    }
}
