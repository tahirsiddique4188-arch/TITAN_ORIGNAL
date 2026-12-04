package com.example.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import com.titan.ide.network.TitanDirectEngine
import com.titan.ide.voice.TitanNativeVoiceEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * TitanAgentComputerUse - Universal Android OS Computer-Use & Dynamic Perception Engine
 * 
 * Unlike static pre-programmed assistants, this engine has ZERO pre-configured tasks.
 * It provides fundamental OS interaction primitives (Perceive, Click, Type, Scroll, Gesture, Launch, Generate, Share)
 * allowing Gemini Live to autonomously control ANY app, screen, or website dynamically on the fly.
 */
object TitanAgentComputerUse {

    private const val TAG = "TitanAgentComputerUse"
    private val agentScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _agentActivityStatus = MutableStateFlow("Idle")
    val agentActivityStatus: StateFlow<String> = _agentActivityStatus.asStateFlow()

    private val _isAgentBusy = MutableStateFlow(false)
    val isAgentBusy: StateFlow<Boolean> = _isAgentBusy.asStateFlow()

    // Agent execution memory variables (for sharing generated media across steps)
    private val memoryVariables = mutableMapOf<String, Any>()

    data class UiElement(
        val index: Int,
        val text: String,
        val contentDesc: String,
        val viewId: String,
        val className: String,
        val isClickable: Boolean,
        val isEditable: Boolean,
        val bounds: Rect,
        val centerX: Float,
        val centerY: Float
    )

    // =========================================================================
    // 1. SCREEN PERCEPTION ENGINE (স্ক্রিন পারসেপশন ও নোড বিশ্লেষণ)
    // =========================================================================

    /**
     * Traverses the active window and extracts all visible, interactive, or text-bearing UI elements
     */
    private fun resolveBestRoot(service: AccessibilityService): AccessibilityNodeInfo? {
        if (service is TitanAccessibilityService) {
            return service.getBestRootWindow()
        }
        val direct = try { service.rootInActiveWindow } catch (_: Throwable) { null }
        if (direct != null && direct.childCount > 0) return direct
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val appWin = service.windows
                    ?.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
                    ?.sortedByDescending { if (it.isActive) 2 else if (it.isFocused) 1 else 0 }
                    ?.firstOrNull { it.root != null && (it.root?.childCount ?: 0) > 0 }
                if (appWin?.root != null) return appWin.root
            } catch (_: Throwable) {}
        }
        return direct
    }

    fun scanScreenUiElements(service: AccessibilityService): List<UiElement> {
        val root = resolveBestRoot(service) ?: return emptyList()
        val dm = service.resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1)
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val elements = mutableListOf<UiElement>()
        var counter = 0

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28 || elements.size >= 80) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName.orEmpty()
            val className = node.className?.toString().orEmpty()
            val shortClass = className.substringAfterLast('.')
            val isClickable = node.isClickable
            val isEditable = node.isEditable || shortClass.contains("EditText", ignoreCase = true)

            val rect = Rect()
            node.getBoundsInScreen(rect)

            val onScreen = rect.width() > 4 && rect.height() > 4 &&
                rect.right > 0 && rect.bottom > 0 &&
                rect.left < screenW && rect.top < screenH

            if (onScreen) {
                val hasMeaningfulInfo = text.isNotEmpty() || desc.isNotEmpty() || isEditable || (isClickable && viewId.isNotEmpty())
                if (hasMeaningfulInfo) {
                    val cx = rect.exactCenterX().coerceIn(8f, (screenW - 8).toFloat())
                    val cy = rect.exactCenterY().coerceIn(8f, (screenH - 8).toFloat())
                    elements.add(
                        UiElement(
                            index = ++counter,
                            text = text.take(80),
                            contentDesc = desc.take(80),
                            viewId = viewId,
                            className = shortClass,
                            isClickable = isClickable,
                            isEditable = isEditable,
                            bounds = rect,
                            centerX = cx,
                            centerY = cy
                        )
                    )
                }
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), depth + 1)
            }
        }

        traverse(root, 0)
        return elements
    }

    fun getScreenPerceptionPrompt(service: AccessibilityService): String {
        val elements = scanScreenUiElements(service)
        if (elements.isEmpty()) return "Screen is blank or inaccessible."

        val sb = StringBuilder("Current Screen Elements (${elements.size} found):\n")
        for (el in elements.take(60)) {
            val label = when {
                el.text.isNotBlank() && el.contentDesc.isNotBlank() -> "\"${el.text}\" (${el.contentDesc})"
                el.text.isNotBlank() -> "\"${el.text}\""
                el.contentDesc.isNotBlank() -> "[${el.contentDesc}]"
                el.viewId.isNotBlank() -> "<${el.viewId.substringAfterLast('/')}>"
                else -> el.className
            }
            sb.append("#${el.index} ${el.className} $label [Center: (${el.centerX.toInt()}, ${el.centerY.toInt()})]")
            if (el.isClickable) sb.append(" [Clickable]")
            if (el.isEditable) sb.append(" [Editable]")
            sb.append("\n")
        }
        return sb.toString()
    }

    // =========================================================================
    // 2. UNIVERSAL GESTURE & INTERACTION PRIMITIVES (AWAITED & RELIABLE)
    // =========================================================================

    fun tapAt(service: AccessibilityService, x: Float, y: Float, onDone: (() -> Unit)? = null) {
        val dm = service.resources.displayMetrics
        val safeX = x.coerceIn(4f, (dm.widthPixels - 4).toFloat().coerceAtLeast(4f))
        val safeY = y.coerceIn(4f, (dm.heightPixels - 4).toFloat().coerceAtLeast(4f))
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 55)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { onDone?.invoke() }
            override fun onCancelled(gestureDescription: GestureDescription?) { onDone?.invoke() }
        }, null)
    }

    suspend fun tapAtSuspend(service: AccessibilityService, x: Float, y: Float): Boolean {
        return withTimeoutOrNull(1200L) {
            suspendCancellableCoroutine { cont ->
                tapAt(service, x, y) {
                    if (cont.isActive) cont.resume(true) {}
                }
            }
        } ?: false
    }

    fun longPressAt(service: AccessibilityService, x: Float, y: Float, onDone: (() -> Unit)? = null) {
        val dm = service.resources.displayMetrics
        val safeX = x.coerceIn(4f, (dm.widthPixels - 4).toFloat().coerceAtLeast(4f))
        val safeY = y.coerceIn(4f, (dm.heightPixels - 4).toFloat().coerceAtLeast(4f))
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 750)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { onDone?.invoke() }
            override fun onCancelled(gestureDescription: GestureDescription?) { onDone?.invoke() }
        }, null)
    }

    suspend fun longPressAtSuspend(service: AccessibilityService, x: Float, y: Float): Boolean {
        return withTimeoutOrNull(1800L) {
            suspendCancellableCoroutine { cont ->
                longPressAt(service, x, y) {
                    if (cont.isActive) cont.resume(true) {}
                }
            }
        } ?: false
    }

    fun swipe(
        service: AccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 300L,
        onDone: (() -> Unit)? = null
    ) {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(80L, 1500L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { onDone?.invoke() }
            override fun onCancelled(gestureDescription: GestureDescription?) { onDone?.invoke() }
        }, null)
    }

    suspend fun swipeSuspend(
        service: AccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 300L
    ): Boolean {
        return withTimeoutOrNull(durationMs + 1000L) {
            suspendCancellableCoroutine { cont ->
                swipe(service, startX, startY, endX, endY, durationMs) {
                    if (cont.isActive) cont.resume(true) {}
                }
            }
        } ?: false
    }

    /**
     * Smart Node Click v25.0:
     * 1. Supports #index directly from live tree.
     * 2. Prefers exact text/contentDesc match before partial match.
     * 3. Tries Accessibility ACTION_CLICK first (works behind overlays/keyboards), then physical XY tap!
     */
    /**
     * Awaited Smart Click v26.3: waits for physical gesture completion & tries ACTION_CLICK fallback.
     */
    suspend fun clickNodeSmartSuspend(service: AccessibilityService, target: String): Boolean {
        val root = resolveBestRoot(service) ?: return false
        val cleanTarget = target.trim().lowercase()
        if (cleanTarget.isBlank()) return false

        val elements = scanScreenUiElements(service)

        val indexNum = target.trim().removePrefix("#").toIntOrNull()
        if (indexNum != null && indexNum in 1..elements.size) {
            val el = elements[indexNum - 1]
            return tapAtSuspend(service, el.centerX, el.centerY)
        }

        val exactEl = elements.firstOrNull { el ->
            el.text.equals(cleanTarget, ignoreCase = true) ||
                el.contentDesc.equals(cleanTarget, ignoreCase = true)
        }
        if (exactEl != null) {
            return tapAtSuspend(service, exactEl.centerX, exactEl.centerY)
        }

        val partialEl = elements.firstOrNull { el ->
            el.text.lowercase().contains(cleanTarget) ||
                el.contentDesc.lowercase().contains(cleanTarget) ||
                el.viewId.lowercase().contains(cleanTarget)
        }
        if (partialEl != null) {
            return tapAtSuspend(service, partialEl.centerX, partialEl.centerY)
        }

        val textNodes = root.findAccessibilityNodeInfosByText(target)
        if (!textNodes.isNullOrEmpty()) {
            for (node in textNodes) {
                if (performClickRecursive(node)) return true
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    return tapAtSuspend(service, rect.exactCenterX(), rect.exactCenterY())
                }
            }
        }

        val descNode = findNodeByContentDesc(root, cleanTarget)
        if (descNode != null) {
            if (performClickRecursive(descNode)) return true
            val rect = Rect()
            descNode.getBoundsInScreen(rect)
            if (rect.width() > 0 && rect.height() > 0) {
                return tapAtSuspend(service, rect.exactCenterX(), rect.exactCenterY())
            }
        }
        return false
    }

    fun clickNodeSmart(service: AccessibilityService, target: String): Boolean {
        val root = resolveBestRoot(service) ?: return false
        val cleanTarget = target.trim().lowercase()
        if (cleanTarget.isBlank()) return false

        val elements = scanScreenUiElements(service)

        // 1. Direct #index match
        val indexNum = target.trim().removePrefix("#").toIntOrNull()
        if (indexNum != null && indexNum in 1..elements.size) {
            val el = elements[indexNum - 1]
            tapAt(service, el.centerX, el.centerY)
            return true
        }

        // 2. Exact text / contentDesc match before partial match
        val exactEl = elements.firstOrNull { el ->
            el.text.equals(cleanTarget, ignoreCase = true) ||
                el.contentDesc.equals(cleanTarget, ignoreCase = true)
        }
        if (exactEl != null) {
            tapAt(service, exactEl.centerX, exactEl.centerY)
            return true
        }

        // 3. Partial text / contentDesc / viewId match
        val partialEl = elements.firstOrNull { el ->
            el.text.lowercase().contains(cleanTarget) ||
                el.contentDesc.lowercase().contains(cleanTarget) ||
                el.viewId.lowercase().contains(cleanTarget)
        }
        if (partialEl != null) {
            tapAt(service, partialEl.centerX, partialEl.centerY)
            return true
        }

        // 4. Native Accessibility tree search fallback (including contentDescription traversal)
        val textNodes = root.findAccessibilityNodeInfosByText(target)
        if (!textNodes.isNullOrEmpty()) {
            for (node in textNodes) {
                if (performClickRecursive(node)) return true
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    tapAt(service, rect.exactCenterX(), rect.exactCenterY())
                    return true
                }
            }
        }

        val descNode = findNodeByContentDesc(root, cleanTarget)
        if (descNode != null) {
            if (performClickRecursive(descNode)) return true
            val rect = Rect()
            descNode.getBoundsInScreen(rect)
            if (rect.width() > 0 && rect.height() > 0) {
                tapAt(service, rect.exactCenterX(), rect.exactCenterY())
                return true
            }
        }

        return false
    }

    private fun findNodeByContentDesc(node: AccessibilityNodeInfo?, queryLower: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
        if (desc.contains(queryLower)) return node
        for (i in 0 until node.childCount) {
            val found = findNodeByContentDesc(node.getChild(i), queryLower)
            if (found != null) return found
        }
        return null
    }

    private fun performClickRecursive(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            current = current.parent
        }
        return false
    }

    /**
     * Hardened Text Input v25.0:
     * 1. Finds focused input or first visible editable field.
     * 2. Focuses & clicks it first so Compose/WebView/WhatsApp inputs accept text.
     * 3. Tries ACTION_SET_TEXT; if rejected, falls back to Clipboard + ACTION_PASTE.
     * 4. Optionally triggers IME Enter / Search action.
     */
    fun typeText(service: AccessibilityService, textToType: String, pressEnter: Boolean = false): Boolean {
        val root = resolveBestRoot(service) ?: return false
        val targetNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findEditableNode(root)
            ?: return false

        try {
            targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        } catch (_: Throwable) {}

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType)
        }
        var ok = try {
            targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Throwable) { false }

        // Fallback: Clipboard paste for WebView / React Native / Flutter / custom editors
        if (!ok) {
            try {
                val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("titan_input", textToType))
                ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Throwable) {}
        }

        if (ok && pressEnter) {
            pressImeEnterOnNode(targetNode)
        }
        return ok
    }

    fun pressEnter(service: AccessibilityService): Boolean {
        val root = resolveBestRoot(service) ?: return false
        val targetNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditableNode(root) ?: return false
        return pressImeEnterOnNode(targetNode)
    }

    private fun pressImeEnterOnNode(node: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                    return true
                }
            } catch (_: Throwable) {}
        }
        return false
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null || !node.isVisibleToUser) return null
        val cls = node.className?.toString().orEmpty()
        if (node.isEditable || cls.contains("EditText", ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun launchApp(context: Context, appNameOrPackage: String): Boolean {
        val raw = appNameOrPackage.trim()
        if (raw.isBlank()) return false
        val lower = raw.lowercase()
        val normQuery = lower
            .replace("চ্যাট জিপিটি", "chatgpt")
            .replace("চ্যাটজিপিটি", "chatgpt")
            .replace("হোয়াটসঅ্যাপ", "whatsapp")
            .replace("হোয়াটসঅ্যাপ", "whatsapp")
            .replace("ইউটিউব", "youtube")
            .replace("টেলিগ্রাম", "telegram")
            .replace("ইনস্টাগ্রাম", "instagram")
            .replace("ফেসবুক", "facebook")
            .replace("ক্রোম", "chrome")
            .replace("জেমিনি", "gemini")
            .replace("গ্যালারি", "gallery")
            .replace("সেটিংস", "settings")
            .replace("ক্যামেরা", "camera")
            .replace(Regex("[^a-z0-9.]"), "")
        val pm = context.packageManager

        // 1. Direct package or common canonical alias check
        val targetPackage = when {
            normQuery.contains("chatgpt") -> "com.openai.chatgpt"
            normQuery.contains("whatsappbusiness") -> "com.whatsapp.w4b"
            normQuery.contains("whatsapp") -> "com.whatsapp"
            normQuery.contains("youtube") -> "com.google.android.youtube"
            normQuery.contains("chrome") -> "com.android.chrome"
            normQuery.contains("settings") -> "com.android.settings"
            normQuery.contains("camera") -> {
                val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return true
            }
            normQuery.contains("gallery") || normQuery.contains("photos") -> "com.google.android.apps.photos"
            normQuery.contains("telegram") -> "org.telegram.messenger"
            normQuery.contains("facebook") -> "com.facebook.katana"
            normQuery.contains("instagram") -> "com.instagram.android"
            normQuery.contains("maps") -> "com.google.android.apps.maps"
            normQuery.contains("playstore") -> "com.android.vending"
            normQuery.contains("calculator") -> "com.google.android.calculator"
            normQuery.contains("clock") || normQuery.contains("alarm") -> "com.google.android.deskclock"
            normQuery.contains("gemini") -> "com.google.android.apps.bard"
            raw.contains(".") && !raw.contains(" ") -> raw
            else -> null
        }

        if (targetPackage != null) {
            val intent = pm.getLaunchIntentForPackage(targetPackage)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            }
        }

        // 2. Dynamic Launcher Activity Scan (reliable on Android 11-15 with <queries> MAIN/LAUNCHER)
        try {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            val resolved = pm.queryIntentActivities(mainIntent, 0)
            var bestPkg: String? = null
            for (ri in resolved) {
                val labelNorm = ri.loadLabel(pm).toString().lowercase().replace(Regex("[^a-z0-9]"), "")
                val pkgNorm = ri.activityInfo.packageName.lowercase()
                if (labelNorm == normQuery) {
                    bestPkg = ri.activityInfo.packageName
                    break
                }
                if (bestPkg == null && normQuery.length >= 3 && (labelNorm.contains(normQuery) || normQuery.contains(labelNorm) || pkgNorm.contains(normQuery))) {
                    bestPkg = ri.activityInfo.packageName
                }
            }
            if (bestPkg != null) {
                val intent = pm.getLaunchIntentForPackage(bestPkg)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Launcher query error: ${e.message}")
        }

        // 3. Fallback: scan installed applications by normalized display label
        try {
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in apps) {
                val labelNorm = pm.getApplicationLabel(app).toString().lowercase().replace(Regex("[^a-z0-9]"), "")
                if (normQuery.length >= 3 && (labelNorm.contains(normQuery) || normQuery.contains(labelNorm))) {
                    val intent = pm.getLaunchIntentForPackage(app.packageName)
                    if (intent != null) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "App search error: ${e.message}")
        }
        return false
    }

    // =========================================================================
    // 3. AUTONOMOUS AGENT PLAN EXECUTOR (ডায়নামিক এজেন্ট এক্সিকিউটর)
    // =========================================================================

    /**
     * Executes a complete dynamic agent plan:
     * [{"op": "LAUNCH", "target": "..."}, {"op": "WAIT", "ms": 1000}, {"op": "CLICK", "target": "..."}, ...]
     */
    fun executeAgentPlan(service: AccessibilityService, planJsonArray: JSONArray, onComplete: ((String) -> Unit)? = null) {
        agentScope.launch {
            _isAgentBusy.value = true
            val totalSteps = planJsonArray.length()
            val logResults = mutableListOf<String>()

            for (i in 0 until totalSteps) {
                val stepObj = planJsonArray.optJSONObject(i) ?: continue
                val op = stepObj.optString("op", stepObj.optString("action", "")).uppercase()

                _agentActivityStatus.value = "Step ${i + 1}/$totalSteps: $op"
                Log.d(TAG, "Executing Agent Op: $op -> $stepObj")

                when (op) {
                    "LAUNCH", "OPEN_APP" -> {
                        val target = stepObj.optString("target", stepObj.optString("app", ""))
                        val ok = launchApp(service, target)
                        logResults.add("LAUNCH $target: ${if (ok) "Success" else "Not found"}")
                        delay(1200L) // Wait for app window to render
                    }

                    "CLICK", "TAP" -> {
                        val target = stepObj.optString("target", stepObj.optString("text", stepObj.optString("id", "")))
                        val ok = clickNodeSmart(service, target)
                        logResults.add("CLICK '$target': ${if (ok) "Clicked" else "Node not found"}")
                        delay(600L)
                    }

                    "CLICK_COORDINATES", "TAP_COORDS" -> {
                        val metrics = service.resources.displayMetrics
                        val x = if (stepObj.has("x_percent")) {
                            metrics.widthPixels * (stepObj.optDouble("x_percent") / 100.0).toFloat()
                        } else {
                            stepObj.optDouble("x", 500.0).toFloat()
                        }
                        val y = if (stepObj.has("y_percent")) {
                            metrics.heightPixels * (stepObj.optDouble("y_percent") / 100.0).toFloat()
                        } else {
                            stepObj.optDouble("y", 500.0).toFloat()
                        }
                        tapAt(service, x, y)
                        logResults.add("TAP at ($x, $y)")
                        delay(600L)
                    }

                    "TYPE", "INPUT_TEXT" -> {
                        val text = stepObj.optString("text", stepObj.optString("content", ""))
                        val target = stepObj.optString("target", "")
                        if (target.isNotBlank()) {
                            clickNodeSmart(service, target)
                            delay(400L)
                        }
                        val ok = typeText(service, text)
                        logResults.add("TYPE '$text': ${if (ok) "Typed" else "No active input field"}")
                        delay(500L)
                    }

                    "SCROLL" -> {
                        val dir = stepObj.optString("direction", "down").lowercase()
                        val metrics = service.resources.displayMetrics
                        val cx = metrics.widthPixels / 2f
                        if (dir == "up") {
                            swipe(service, cx, metrics.heightPixels * 0.3f, cx, metrics.heightPixels * 0.8f)
                        } else {
                            swipe(service, cx, metrics.heightPixels * 0.8f, cx, metrics.heightPixels * 0.3f)
                        }
                        logResults.add("SCROLL $dir")
                        delay(600L)
                    }

                    "SWIPE" -> {
                        val sx = stepObj.optDouble("start_x", 500.0).toFloat()
                        val sy = stepObj.optDouble("start_y", 1500.0).toFloat()
                        val ex = stepObj.optDouble("end_x", 500.0).toFloat()
                        val ey = stepObj.optDouble("end_y", 500.0).toFloat()
                        val duration = stepObj.optLong("duration", 300L)
                        swipe(service, sx, sy, ex, ey, duration)
                        logResults.add("SWIPE ($sx,$sy) -> ($ex,$ey)")
                        delay(500L)
                    }

                    "KEY" -> {
                        val key = stepObj.optString("key", stepObj.optString("action", "")).uppercase()
                        when (key) {
                            "BACK" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                            "HOME" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                            "RECENTS" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                            "LOCK" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                            }
                            "NOTIFICATIONS" -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                        }
                        logResults.add("KEY $key")
                        delay(500L)
                    }

                    "WAIT" -> {
                        val ms = stepObj.optLong("ms", 1000L).coerceIn(100L, 10000L)
                        delay(ms)
                        logResults.add("WAIT ${ms}ms")
                    }

                    "GENERATE_MEDIA" -> {
                        val type = stepObj.optString("type", "image").lowercase()
                        val prompt = stepObj.optString("prompt", "")
                        val varName = stepObj.optString("var", "generated_media")
                        if (prompt.isNotBlank()) {
                            try {
                                val url = if (type == "video") {
                                    TitanDirectEngine.generateVideoDirect(service, prompt)
                                } else {
                                    TitanDirectEngine.generateImageDirect(service, prompt)
                                }
                                if (url.isNotBlank()) {
                                    // Download bytes and cache locally for sharing
                                    val client = okhttp3.OkHttpClient()
                                    val req = okhttp3.Request.Builder().url(url).build()
                                    val resp = client.newCall(req).execute()
                                    val bytes = resp.body?.bytes()
                                    if (bytes != null && bytes.isNotEmpty()) {
                                        val mediaDir = File(service.cacheDir, "agent_media").apply { if (!exists()) mkdirs() }
                                        val ext = if (type == "video") ".mp4" else ".jpg"
                                        val file = File(mediaDir, "media_${System.currentTimeMillis()}$ext")
                                        file.writeBytes(bytes)
                                        memoryVariables[varName] = file
                                        logResults.add("GENERATE_MEDIA: Saved $varName (${file.absolutePath})")
                                    }
                                }
                            } catch (e: Exception) {
                                logResults.add("GENERATE_MEDIA Error: ${e.message}")
                            }
                        }
                    }

                    "SHARE_MEDIA" -> {
                        val varName = stepObj.optString("media_var", "generated_media")
                        val pkg = stepObj.optString("package", "com.whatsapp")
                        val recipient = stepObj.optString("recipient", "")
                        val file = memoryVariables[varName] as? File
                        if (file != null && file.exists()) {
                            val uri = FileProvider.getUriForFile(service, "${service.packageName}.provider", file)
                            withContext(Dispatchers.Main) {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = if (file.name.endsWith(".mp4")) "video/mp4" else "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    if (pkg.isNotBlank()) setPackage(pkg)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                service.startActivity(shareIntent)

                                if (recipient.isNotBlank()) {
                                    delay(1400L)
                                    clickNodeSmart(service, recipient)
                                }
                            }
                            logResults.add("SHARE_MEDIA: Dispatched $varName to $pkg ($recipient)")
                        } else {
                            logResults.add("SHARE_MEDIA: Media variable '$varName' not found")
                        }
                    }

                    "OBSERVE_SCREEN" -> {
                        val summary = getScreenPerceptionPrompt(service)
                        logResults.add("OBSERVE_SCREEN: Captured ${summary.lines().size} lines")
                        val speak = stepObj.optBoolean("speak_summary", false)
                        if (speak) {
                            val shortSummary = scanScreenUiElements(service)
                                .mapNotNull { it.text.ifBlank { null } }
                                .take(6)
                                .joinToString(", ")
                            if (shortSummary.isNotBlank()) {
                                withContext(Dispatchers.Main) {
                                    TitanNativeVoiceEngine.speakText(service, "On screen: $shortSummary")
                                }
                            }
                        }
                    }

                    "NOTIFY", "SPEAK" -> {
                        val msg = stepObj.optString("message", stepObj.optString("text", ""))
                        if (msg.isNotBlank()) {
                            withContext(Dispatchers.Main) {
                                TitanNativeVoiceEngine.speakText(service, msg)
                            }
                            logResults.add("NOTIFY: '$msg'")
                        }
                    }
                }
            }

            _isAgentBusy.value = false
            _agentActivityStatus.value = "Idle"
            val finalSummary = logResults.joinToString("\n")
            onComplete?.invoke(finalSummary)
        }
    }

    /**
     * Parses any response string from Gemini and executes either:
     * 1. Multi-step dynamic plan: [TITAN_AGENT: {"plan": [...]}]
     * 2. Single action: [TITAN_ACTION: {...}]
     */
    fun parseAndExecuteDynamicAgent(service: AccessibilityService, responseContent: String) {
        // 1. Check for Universal Multi-step Plan [TITAN_AGENT: {...}]
        val agentRegex = Regex("""\[TITAN_AGENT:\s*(\{[\s\S]*?\})\]""")
        val agentMatch = agentRegex.find(responseContent)
        if (agentMatch != null) {
            try {
                val json = JSONObject(agentMatch.groupValues[1])
                val plan = json.optJSONArray("plan")
                if (plan != null && plan.length() > 0) {
                    executeAgentPlan(service, plan)
                    return
                }
            } catch (e: Exception) {
                Log.w(TAG, "Agent plan parse error: ${e.message}")
            }
        }

        // 2. Check for single or chained [TITAN_ACTION: {...}]
        val actionRegex = Regex("""\[TITAN_ACTION:\s*(\{[\s\S]*?\})\]""")
        val matches = actionRegex.findAll(responseContent)
        val planArr = JSONArray()
        for (m in matches) {
            try {
                planArr.put(JSONObject(m.groupValues[1]))
            } catch (e: Exception) {}
        }
        if (planArr.length() > 0) {
            executeAgentPlan(service, planArr)
        }
    }
}

