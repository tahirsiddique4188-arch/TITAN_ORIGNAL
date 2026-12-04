package com.titan.ide.network

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TokenUsageEvent(
    val timestampMs: Long,
    val modelId: String,
    val source: String,
    val inputTokens: Long,
    val outputTokens: Long
) {
    val totalTokens: Long get() = inputTokens + outputTokens
}

data class TokenUsageSnapshot(
    val todayDate: String = "",
    val todayInputTokens: Long = 0L,
    val todayOutputTokens: Long = 0L,
    val todayRequests: Int = 0,
    val sessionInputTokens: Long = 0L,
    val sessionOutputTokens: Long = 0L,
    val sessionRequests: Int = 0,
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val totalRequests: Int = 0,
    val recentEvents: List<TokenUsageEvent> = emptyList()
) {
    val todayTotalTokens: Long get() = todayInputTokens + todayOutputTokens
    val sessionTotalTokens: Long get() = sessionInputTokens + sessionOutputTokens
    val allTimeTotalTokens: Long get() = totalInputTokens + totalOutputTokens
}

/**
 * TitanTokenUsageTracker — Live Persistent Token Usage Analytics (Today, Session & All-Time Total).
 * Zero network overhead; automatically resets Today bucket at local midnight.
 */
object TitanTokenUsageTracker {
    private const val PREFS_NAME = "titan_token_usage_v25"
    private const val KEY_TODAY_DATE = "today_date"
    private const val KEY_TODAY_IN = "today_in"
    private const val KEY_TODAY_OUT = "today_out"
    private const val KEY_TODAY_REQ = "today_req"
    private const val KEY_TOTAL_IN = "total_in"
    private const val KEY_TOTAL_OUT = "total_out"
    private const val KEY_TOTAL_REQ = "total_req"

    private val lock = Any()
    @Volatile private var loaded = false

    private val _snapshot = MutableStateFlow(TokenUsageSnapshot(todayDate = currentDateKey()))
    val snapshot: StateFlow<TokenUsageSnapshot> = _snapshot.asStateFlow()

    private fun currentDateKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    fun ensureLoaded(context: Context) {
        synchronized(lock) {
            val today = currentDateKey()
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedDate = prefs.getString(KEY_TODAY_DATE, today) ?: today
            val isSameDay = savedDate == today

            val todayIn = if (isSameDay) prefs.getLong(KEY_TODAY_IN, 0L) else 0L
            val todayOut = if (isSameDay) prefs.getLong(KEY_TODAY_OUT, 0L) else 0L
            val todayReq = if (isSameDay) prefs.getInt(KEY_TODAY_REQ, 0) else 0

            if (!isSameDay) {
                prefs.edit()
                    .putString(KEY_TODAY_DATE, today)
                    .putLong(KEY_TODAY_IN, 0L)
                    .putLong(KEY_TODAY_OUT, 0L)
                    .putInt(KEY_TODAY_REQ, 0)
                    .apply()
            }

            val totalIn = prefs.getLong(KEY_TOTAL_IN, 0L)
            val totalOut = prefs.getLong(KEY_TOTAL_OUT, 0L)
            val totalReq = prefs.getInt(KEY_TOTAL_REQ, 0)

            val prev = _snapshot.value
            _snapshot.value = prev.copy(
                todayDate = today,
                todayInputTokens = todayIn,
                todayOutputTokens = todayOut,
                todayRequests = todayReq,
                totalInputTokens = totalIn,
                totalOutputTokens = totalOut,
                totalRequests = totalReq
            )
            loaded = true
        }
    }

    /**
     * Multilingual token estimator tuned for English + Bengali/Hindi UTF-8 scripts.
     */
    fun estimateTokens(text: String): Long {
        val clean = text.trim()
        if (clean.isEmpty()) return 0L
        var indicChars = 0
        var otherChars = 0
        for (ch in clean) {
            if (ch in '\u0900'..'\u0DFF') {
                indicChars++
            } else {
                otherChars++
            }
        }
        val estimated = (indicChars / 1.8) + (otherChars / 3.8)
        return estimated.toLong().coerceAtLeast(1L)
    }

    fun recordUsage(
        context: Context,
        promptText: String,
        responseText: String,
        modelId: String = "titan-engine",
        source: String = "Chat"
    ) {
        val inTok = estimateTokens(promptText)
        val outTok = estimateTokens(responseText)
        if (inTok == 0L && outTok == 0L) return
        recordExactUsage(context, inTok, outTok, modelId, source)
    }

    fun recordExactUsage(
        context: Context,
        inputTokens: Long,
        outputTokens: Long,
        modelId: String = "titan-engine",
        source: String = "Chat"
    ) {
        val safeIn = inputTokens.coerceAtLeast(0L)
        val safeOut = outputTokens.coerceAtLeast(0L)
        if (safeIn == 0L && safeOut == 0L) return

        synchronized(lock) {
            if (!loaded) ensureLoaded(context)
            val today = currentDateKey()
            val prev = _snapshot.value
            val sameDay = prev.todayDate == today

            val nextTodayIn = (if (sameDay) prev.todayInputTokens else 0L) + safeIn
            val nextTodayOut = (if (sameDay) prev.todayOutputTokens else 0L) + safeOut
            val nextTodayReq = (if (sameDay) prev.todayRequests else 0) + 1

            val nextSessionIn = prev.sessionInputTokens + safeIn
            val nextSessionOut = prev.sessionOutputTokens + safeOut
            val nextSessionReq = prev.sessionRequests + 1

            val nextTotalIn = prev.totalInputTokens + safeIn
            val nextTotalOut = prev.totalOutputTokens + safeOut
            val nextTotalReq = prev.totalRequests + 1

            val event = TokenUsageEvent(
                timestampMs = System.currentTimeMillis(),
                modelId = modelId.ifBlank { "titan-engine" },
                source = source,
                inputTokens = safeIn,
                outputTokens = safeOut
            )
            val updatedEvents = (listOf(event) + prev.recentEvents).take(20)

            _snapshot.value = TokenUsageSnapshot(
                todayDate = today,
                todayInputTokens = nextTodayIn,
                todayOutputTokens = nextTodayOut,
                todayRequests = nextTodayReq,
                sessionInputTokens = nextSessionIn,
                sessionOutputTokens = nextSessionOut,
                sessionRequests = nextSessionReq,
                totalInputTokens = nextTotalIn,
                totalOutputTokens = nextTotalOut,
                totalRequests = nextTotalReq,
                recentEvents = updatedEvents
            )

            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TODAY_DATE, today)
                .putLong(KEY_TODAY_IN, nextTodayIn)
                .putLong(KEY_TODAY_OUT, nextTodayOut)
                .putInt(KEY_TODAY_REQ, nextTodayReq)
                .putLong(KEY_TOTAL_IN, nextTotalIn)
                .putLong(KEY_TOTAL_OUT, nextTotalOut)
                .putInt(KEY_TOTAL_REQ, nextTotalReq)
                .apply()
        }
    }

    fun resetSession() {
        synchronized(lock) {
            val prev = _snapshot.value
            _snapshot.value = prev.copy(
                sessionInputTokens = 0L,
                sessionOutputTokens = 0L,
                sessionRequests = 0,
                recentEvents = emptyList()
            )
        }
    }

    fun resetToday(context: Context) {
        synchronized(lock) {
            val today = currentDateKey()
            val prev = _snapshot.value
            _snapshot.value = prev.copy(
                todayDate = today,
                todayInputTokens = 0L,
                todayOutputTokens = 0L,
                todayRequests = 0
            )
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TODAY_DATE, today)
                .putLong(KEY_TODAY_IN, 0L)
                .putLong(KEY_TODAY_OUT, 0L)
                .putInt(KEY_TODAY_REQ, 0)
                .apply()
        }
    }

    fun resetAll(context: Context) {
        synchronized(lock) {
            val today = currentDateKey()
            _snapshot.value = TokenUsageSnapshot(todayDate = today)
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .putString(KEY_TODAY_DATE, today)
                .apply()
        }
    }
}
