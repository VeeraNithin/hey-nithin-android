package com.ngi.heynithin.memory

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ngi.heynithin.model.AgentTask
import com.ngi.heynithin.model.BrainMode
import com.ngi.heynithin.security.SecureVault

class SettingsAndMemoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("hey_nithin_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    var brainMode: BrainMode
        get() = runCatching {
            BrainMode.valueOf(prefs.getString("brain_mode", BrainMode.GEMINI_FREE.name)!!)
        }.getOrDefault(BrainMode.GEMINI_FREE)
        set(value) = prefs.edit().putString("brain_mode", value.name).apply()

    var geminiApiKey: String
        get() = SecureVault.decrypt(prefs.getString("gemini_api_key", "") ?: "")
        set(value) = prefs.edit().putString("gemini_api_key", SecureVault.encrypt(value.trim())).apply()

    var geminiModel: String
        get() {
            val saved = prefs.getString("gemini_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
            return if (saved.isBlank() || saved == "gemini-2.5-flash" || saved == "gemini-1.5-flash") {
                "gemini-3.5-flash-lite"
            } else saved
        }
        set(value) = prefs.edit().putString("gemini_model", value.trim()).apply()

    var openRouterApiKey: String
        get() = SecureVault.decrypt(prefs.getString("openrouter_api_key", "") ?: "")
        set(value) = prefs.edit().putString("openrouter_api_key", SecureVault.encrypt(value.trim())).apply()

    var openRouterModel: String
        get() {
            val saved = prefs.getString("openrouter_model", "openrouter/free") ?: "openrouter/free"
            return if (saved.isBlank() || saved == "openrouter/auto") "openrouter/free" else saved
        }
        set(value) = prefs.edit().putString("openrouter_model", value.trim()).apply()

    var customBaseUrl: String
        get() = prefs.getString("custom_base_url", "http://127.0.0.1:11434/v1/chat/completions") ?: ""
        set(value) = prefs.edit().putString("custom_base_url", value.trim()).apply()

    var customModel: String
        get() = prefs.getString("custom_model", "llama3.2") ?: "llama3.2"
        set(value) = prefs.edit().putString("custom_model", value.trim()).apply()

    var wakeName: String
        get() = prefs.getString("wake_name", "Hey Nithin") ?: "Hey Nithin"
        set(value) = prefs.edit().putString("wake_name", value.trim().ifEmpty { "Hey Nithin" }).apply()

    var speechLanguage: String
        get() = prefs.getString("speech_lang", "te-IN") ?: "te-IN"
        set(value) = prefs.edit().putString("speech_lang", value).apply()

    var speakRepliesAloud: Boolean
        get() = prefs.getBoolean("speak_replies", true)
        set(value) = prefs.edit().putBoolean("speak_replies", value).apply()

    var continuousConversation: Boolean
        get() = prefs.getBoolean("continuous_convo", true)
        set(value) = prefs.edit().putBoolean("continuous_convo", value).apply()

    var accessibilityDisclosureAccepted: Boolean
        get() = prefs.getBoolean("accessibility_disclosure_accepted", false)
        set(value) = prefs.edit().putBoolean("accessibility_disclosure_accepted", value).apply()

    fun getMemories(): MutableList<String> {
        val json = prefs.getString("memories_json", "[]") ?: "[]"
        val type = object : TypeToken<MutableList<String>>() {}.type
        return runCatching { gson.fromJson<MutableList<String>>(json, type) }.getOrDefault(mutableListOf())
    }

    fun addMemory(fact: String) {
        val clean = fact.trim()
        if (clean.isEmpty()) return
        val list = getMemories()
        if (list.none { it.equals(clean, ignoreCase = true) }) {
            list.add(0, clean)
            prefs.edit().putString("memories_json", gson.toJson(list.take(50))).apply()
        }
    }

    fun removeMemory(fact: String) {
        val list = getMemories()
        list.removeAll { it == fact }
        prefs.edit().putString("memories_json", gson.toJson(list)).apply()
    }

    fun getTasks(): MutableList<AgentTask> {
        val json = prefs.getString("tasks_json", "[]") ?: "[]"
        val type = object : TypeToken<MutableList<AgentTask>>() {}.type
        return runCatching { gson.fromJson<MutableList<AgentTask>>(json, type) }.getOrDefault(mutableListOf())
    }

    fun saveTasks(tasks: List<AgentTask>) {
        prefs.edit().putString("tasks_json", gson.toJson(tasks)).apply()
    }

    /**
     * Play Store Data Safety control: wipes all local encrypted keys, memory, and tasks.
     */
    fun wipeAllData() {
        prefs.edit().clear().apply()
    }
}
