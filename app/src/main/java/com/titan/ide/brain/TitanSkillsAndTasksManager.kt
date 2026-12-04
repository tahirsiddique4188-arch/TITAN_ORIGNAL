package com.titan.ide.brain

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TitanCustomSkill(
    val id: String,
    val title: String,
    val instruction: String,
    val enabled: Boolean = true
)

data class TitanDailyTask(
    val id: String,
    val title: String,
    val priority: String = "NORMAL",
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * TitanSkillsAndTasksManager v27.0 — Archer-Class Custom Skills & Voice Today's Tasks Engine
 */
object TitanSkillsAndTasksManager {

    private const val PREFS_NAME = "titan_skills_tasks_v27"
    private const val KEY_SKILLS = "custom_skills_json"
    private const val KEY_TASKS = "daily_tasks_json"

    private val _skills = MutableStateFlow<List<TitanCustomSkill>>(emptyList())
    val skills: StateFlow<List<TitanCustomSkill>> = _skills.asStateFlow()

    private val _tasks = MutableStateFlow<List<TitanDailyTask>>(emptyList())
    val tasks: StateFlow<List<TitanDailyTask>> = _tasks.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawSkills = prefs.getString(KEY_SKILLS, null)
        val parsedSkills = mutableListOf<TitanCustomSkill>()
        if (!rawSkills.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawSkills)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    parsedSkills.add(
                        TitanCustomSkill(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Custom Skill"),
                            instruction = o.optString("instruction", ""),
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            } catch (_: Exception) {}
        } else {
            parsedSkills.addAll(
                listOf(
                    TitanCustomSkill("skill_morning_ai", "AI Morning News", "When asked for news, prioritize latest AI, Android, and Kolkata/India headlines concisely.", true),
                    TitanCustomSkill("skill_peer_tone", "Natural Peer Voice", "Always speak warmly, naturally, and concisely in the user's exact language without robotic phrasing.", true),
                    TitanCustomSkill("skill_task_auto", "Smart Task Capture", "Whenever the user mentions a meeting, deadline, or reminder, add it to Today Tasks automatically.", true)
                )
            )
        }
        _skills.value = parsedSkills

        val rawTasks = prefs.getString(KEY_TASKS, null)
        val parsedTasks = mutableListOf<TitanDailyTask>()
        if (!rawTasks.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawTasks)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    parsedTasks.add(
                        TitanDailyTask(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", ""),
                            priority = o.optString("priority", "NORMAL"),
                            done = o.optBoolean("done", false),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            } catch (_: Exception) {}
        }
        _tasks.value = parsedTasks
        loaded = true
    }

    private fun persistSkills(context: Context) {
        val arr = JSONArray()
        _skills.value.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("instruction", s.instruction)
                put("enabled", s.enabled)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SKILLS, arr.toString()).apply()
    }

    private fun persistTasks(context: Context) {
        val arr = JSONArray()
        _tasks.value.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("priority", t.priority)
                put("done", t.done)
                put("createdAt", t.createdAt)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_TASKS, arr.toString()).apply()
    }

    fun addSkill(context: Context, title: String, instruction: String) {
        ensureLoaded(context)
        if (title.isBlank() || instruction.isBlank()) return
        _skills.value = _skills.value + TitanCustomSkill(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            instruction = instruction.trim(),
            enabled = true
        )
        persistSkills(context)
    }

    fun toggleSkill(context: Context, id: String) {
        ensureLoaded(context)
        _skills.value = _skills.value.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        persistSkills(context)
    }

    fun deleteSkill(context: Context, id: String) {
        ensureLoaded(context)
        _skills.value = _skills.value.filterNot { it.id == id }
        persistSkills(context)
    }

    fun addTask(context: Context, title: String, priority: String = "NORMAL") {
        ensureLoaded(context)
        val clean = title.trim()
        if (clean.isBlank()) return
        _tasks.value = listOf(
            TitanDailyTask(
                id = UUID.randomUUID().toString(),
                title = clean,
                priority = if (priority.uppercase().contains("HIGH")) "HIGH" else "NORMAL",
                done = false
            )
        ) + _tasks.value
        persistTasks(context)
    }

    fun toggleTaskDone(context: Context, id: String) {
        ensureLoaded(context)
        _tasks.value = _tasks.value.map { if (it.id == id) it.copy(done = !it.done) else it }
        persistTasks(context)
    }

    fun deleteTask(context: Context, id: String) {
        ensureLoaded(context)
        _tasks.value = _tasks.value.filterNot { it.id == id }
        persistTasks(context)
    }

    fun buildActiveSkillsPromptBlock(context: Context): String {
        ensureLoaded(context)
        val active = _skills.value.filter { it.enabled }
        if (active.isEmpty()) return ""
        return buildString {
            append("[ACTIVE USER CUSTOM SKILLS — FOLLOW THESE INSTRUCTIONS]:\n")
            active.forEach { s ->
                append("- ").append(s.title).append(": ").append(s.instruction).append("\n")
            }
        }
    }

    fun buildTodayTasksContextBlock(context: Context): String {
        ensureLoaded(context)
        val pending = _tasks.value.filter { !it.done }.take(8)
        if (pending.isEmpty()) return ""
        return "[USER'S TODAY TASKS]: " + pending.joinToString("; ") { "${it.title} (${it.priority})" }
    }
}
