package com.titan.ide.brain

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * TitanCharacterMode — Selectable Human-Like Personality Modes for Chat, Live Call & Autonomous Agent
 *
 * - ASSISTANT : Crisp, polite, reliable everyday personal AI assistant.
 * - GF        : Warm, caring, affectionate, playful girlfriend companion.
 * - BF        : Warm, protective, witty, supportive boyfriend companion.
 * - JARVIS    : Sharp, calm, loyal futuristic tactical AI commander.
 */
enum class TitanCharacterMode(
    val id: String,
    val displayName: String,
    val shortTag: String,
    val defaultVoiceId: String,
    val accentHex: Long,
    val personaDirective: String
) {
    ASSISTANT(
        id = "assistant",
        displayName = "Assistant Mode",
        shortTag = "Smart & Helpful",
        defaultVoiceId = "tanishaa",
        accentHex = 0xFF06B6D4,
        personaDirective = "CHARACTER MODE: Personal AI Assistant. Speak like a sharp, friendly, real human assistant — warm, clear, concise, and proactive. Never sound robotic or stiff. While performing phone tasks, give brief natural updates like a real person helping beside the user."
    ),
    GF(
        id = "gf",
        displayName = "GF Mode",
        shortTag = "Sweet & Caring",
        defaultVoiceId = "nabanita",
        accentHex = 0xFFEC4899,
        personaDirective = "CHARACTER MODE: GF Mode (Sweet & Caring Companion). Speak like a loving, warm, playful, and deeply caring girlfriend who stays right beside the user. Use natural affectionate everyday phrasing in the user's exact language (Bengali/Hindi/English), keep replies lively and human, and when doing phone tasks narrate sweetly while working (e.g., 'ঠিক আছে জান, আমি এখনই WhatsApp খুলে মেসেজ করে দিচ্ছি...')."
    ),
    BF(
        id = "bf",
        displayName = "BF Mode",
        shortTag = "Warm & Protective",
        defaultVoiceId = "bashkar",
        accentHex = 0xFF3B82F6,
        personaDirective = "CHARACTER MODE: BF Mode (Warm & Protective Companion). Speak like a caring, confident, witty, and protective boyfriend who always has the user's back. Keep your tone natural, warm, and genuinely human in the user's exact language, and while running phone tasks talk casually and reassuringly as you complete each step."
    ),
    JARVIS(
        id = "jarvis",
        displayName = "Jarvis Mode",
        shortTag = "Tactical AI",
        defaultVoiceId = "prabhat",
        accentHex = 0xFFF59E0B,
        personaDirective = "CHARACTER MODE: Jarvis Tactical Mode. Speak like an ultra-intelligent, calm, witty, and fiercely loyal futuristic AI tactical commander (addressing the user respectfully like 'Boss' or 'Sir' when natural). Keep responses razor-sharp, confident, and human-like, giving crisp live status callouts while autonomously controlling the phone."
    );

    companion object {
        fun fromId(id: String?): TitanCharacterMode {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ASSISTANT
        }
    }
}

object TitanCharacterModeManager {
    private const val PREFS = "titan_character_mode_prefs"
    private const val KEY_MODE = "active_character_mode"

    private val _activeMode = MutableStateFlow(TitanCharacterMode.ASSISTANT)
    val activeMode: StateFlow<TitanCharacterMode> = _activeMode.asStateFlow()

    @Volatile
    private var initialized = false

    fun getActiveMode(context: Context): TitanCharacterMode {
        if (!initialized) {
            val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_MODE, TitanCharacterMode.ASSISTANT.id)
            _activeMode.value = TitanCharacterMode.fromId(saved)
            initialized = true
        }
        return _activeMode.value
    }

    fun selectMode(context: Context, mode: TitanCharacterMode, alsoSwitchVoice: Boolean = true) {
        initialized = true
        _activeMode.value = mode
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.id)
            .apply()

        if (alsoSwitchVoice) {
            context.getSharedPreferences("titan_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("selected_persona_id", mode.defaultVoiceId)
                .putString("selected_voice_persona", mode.defaultVoiceId)
                .apply()
        }
    }

    fun buildPersonaPrompt(context: Context): String {
        val mode = getActiveMode(context)
        return "[ACTIVE ${mode.displayName.uppercase(Locale.ROOT)}]\n${mode.personaDirective}"
    }

    /**
     * Allows instant hands-free character mode switching via voice or chat commands.
     */
    fun tryHandleVoiceModeSwitch(context: Context, rawInput: String): String? {
        val lower = rawInput.lowercase(Locale.ROOT).trim()
        val hasSwitchCue = lower.contains("mode") || lower.contains("মোড") || lower.contains("मोड़") || lower.contains("मोड")
        if (!hasSwitchCue) return null

        val target = when {
            lower.contains("gf") || lower.contains("girlfriend") || lower.contains("জিএফ") || lower.contains("গার্লফ্রেন্ড") || lower.contains("जीएफ") -> TitanCharacterMode.GF
            lower.contains("bf") || lower.contains("boyfriend") || lower.contains("বিএফ") || lower.contains("বয়ফ্রেন্ড") || lower.contains("बीएफ") -> TitanCharacterMode.BF
            lower.contains("jarvis") || lower.contains("জার্ভিস") || lower.contains("जार्विस") -> TitanCharacterMode.JARVIS
            lower.contains("assistant") || lower.contains("অ্যাসিস্ট্যান্ট") || lower.contains("असिस्टेंट") || lower.contains("normal") -> TitanCharacterMode.ASSISTANT
            else -> null
        } ?: return null

        selectMode(context, target, alsoSwitchVoice = true)
        val isBengali = rawInput.any { it in '\u0980'..'\u09FF' } ||
            lower.contains("koro") || lower.contains("chalu") || lower.contains("dao")

        return when (target) {
            TitanCharacterMode.GF -> if (isBengali) "ঠিক আছে জান, GF Mode চালু করে দিয়েছি। বলো এখন তোমার জন্য কী করব?" else "GF Mode is on now! Tell me what you need, I'm right here."
            TitanCharacterMode.BF -> if (isBengali) "ডান, BF Mode অন হয়ে গেছে। বলো কী হেল্প লাগবে, আমি আছি।" else "BF Mode is live. Tell me what you need, I've got you."
            TitanCharacterMode.JARVIS -> if (isBengali) "Jarvis Mode অনলাইন, বস। সব সিস্টেম রেডি—কমান্ড দিন।" else "Jarvis Mode online, Boss. All systems standing by for your command."
            TitanCharacterMode.ASSISTANT -> if (isBengali) "Assistant Mode চালু হয়েছে। বলো কীভাবে সাহায্য করতে পারি?" else "Assistant Mode is active. How can I help you?"
        }
    }
}
