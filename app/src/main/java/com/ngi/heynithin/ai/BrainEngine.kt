package com.ngi.heynithin.ai

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.ngi.heynithin.memory.SettingsAndMemoryStore
import com.ngi.heynithin.model.BrainDecision
import com.ngi.heynithin.model.BrainMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class BrainEngine(private val store: SettingsAndMemoryStore) {

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun buildSystemPrompt(): String {
        val memories = store.getMemories()
        val tasks = store.getTasks().filter { !it.isCompleted }
        val memBlock = if (memories.isEmpty()) "None yet." else memories.joinToString("\n- ", prefix = "- ")
        val taskBlock = if (tasks.isEmpty()) "No active tasks." else tasks.joinToString("\n- ", prefix = "- ") {
            "${it.title}${if (it.isScheduledRoutine) " [Recurring every ${it.intervalHours}h]" else ""}"
        }

        return """
You are "${store.wakeName}", a fast, conversational, agentic Android AI assistant created for Nithin.
You fluently understand and reply in English, Telugu, and Tenglish (match the user's language naturally).
You do THREE things seamlessly:
1. Talk naturally like a sharp personal companion (keep spoken replies crisp: 1-2 sentences).
2. Control the Android phone step-by-step using the provided live UI screen map.
3. Manage personal tasks, reminders, and scheduled recurring AI routines (like Gemini Scheduled Actions).

User Memory:
$memBlock

Active Tasks:
$taskBlock

SAFETY RULES:
- Never tap or type on banking/UPI/payment/OTP screens.
- Before sending a WhatsApp/SMS message or deleting anything, use action "ask_confirmation".

ALWAYS respond with ONLY a single valid JSON object (no markdown fences) matching this schema:
{
  "speak": "Natural spoken reply to the user in their language",
  "action": "chat_only | open_app | tap | type | scroll | back | home | create_task | complete_task | list_tasks | save_memory | ask_confirmation | done",
  "x": 0,
  "y": 0,
  "text": "text to type or search",
  "direction": "down | up",
  "appName": "YouTube",
  "taskTitle": "Short task title",
  "taskPrompt": "Optional AI prompt to run when scheduled routine triggers",
  "intervalHours": 0,
  "memoryFact": "Enduring fact to remember",
  "confirmReason": "What needs user approval",
  "keepListening": false
}
""".trimIndent()
    }

    suspend fun decide(
        userGoal: String,
        screenSnapshot: String,
        stepHistory: List<String> = emptyList()
    ): BrainDecision = withContext(Dispatchers.IO) {
        val userPrompt = buildString {
            append("User request: $userGoal\n\n")
            if (stepHistory.isNotEmpty()) {
                append("Previous steps taken:\n${stepHistory.joinToString("\n")}\n\n")
            }
            append("Live Screen Snapshot:\n$screenSnapshot")
        }

        val rawText = when (store.brainMode) {
            BrainMode.GEMINI_FREE -> callGeminiWithFallback(buildSystemPrompt(), userPrompt)
            BrainMode.OPENROUTER -> callOpenAICompatible(
                url = "https://openrouter.ai/api/v1/chat/completions",
                apiKey = store.openRouterApiKey,
                model = store.openRouterModel,
                systemPrompt = buildSystemPrompt(),
                userPrompt = userPrompt
            )
            BrainMode.CUSTOM_LOCAL -> callOpenAICompatible(
                url = store.customBaseUrl,
                apiKey = "local",
                model = store.customModel,
                systemPrompt = buildSystemPrompt(),
                userPrompt = userPrompt
            )
        }

        parseDecision(rawText)
    }

    private fun callGeminiWithFallback(systemPrompt: String, userPrompt: String): String {
        val apiKey = store.geminiApiKey
        if (apiKey.isBlank()) {
            return """{"speak":"Please add your free Google AI Studio API key in Setup first.","action":"chat_only"}"""
        }

        val modelsToTry = linkedSetOf(
            store.geminiModel,
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-hydrogen"
        )

        var lastCode = 0
        var lastError = ""

        for (model in modelsToTry) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val bodyJson = JsonObject().apply {
                add("system_instruction", JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", systemPrompt) })
                    })
                })
                add("contents", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", userPrompt) })
                        })
                    })
                })
                add("generationConfig", JsonObject().apply {
                    addProperty("responseMimeType", "application/json")
                    addProperty("temperature", 0.3)
                })
            }

            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val parsed = JsonParser.parseString(raw).asJsonObject
                    return parsed.getAsJsonArray("candidates")
                        ?.firstOrNull()?.asJsonObject
                        ?.getAsJsonObject("content")
                        ?.getAsJsonArray("parts")
                        ?.firstOrNull()?.asJsonObject
                        ?.get("text")?.asString
                        ?: """{"speak":"I didn't get a clear reply from Gemini.","action":"chat_only"}"""
                } else {
                    lastCode = resp.code
                    lastError = model
                    if (resp.code != 404 && resp.code != 429 && resp.code != 503) {
                        return """{"speak":"Gemini API error $lastCode on $model. Check your API key in Setup.","action":"chat_only"}"""
                    }
                }
            }
        }
        return """{"speak":"Gemini returned error $lastCode across free models (last: $lastError). Try OpenRouter (openrouter/free) or check your AI Studio key.","action":"chat_only"}"""
    }

    private fun callOpenAICompatible(
        url: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String
    ): String {
        if (apiKey.isBlank()) {
            return """{"speak":"Please add your API key in Setup first.","action":"chat_only"}"""
        }
        val bodyJson = JsonObject().apply {
            addProperty("model", model)
            addProperty("temperature", 0.3)
            add("messages", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", systemPrompt)
                })
                add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", userPrompt)
                })
            })
        }

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val hint = if (resp.code == 402) " Set model to openrouter/free for zero-cost usage." else ""
                return """{"speak":"Model server returned error ${resp.code} ($model).$hint","action":"chat_only"}"""
            }
            val parsed = JsonParser.parseString(raw).asJsonObject
            return parsed.getAsJsonArray("choices")
                ?.firstOrNull()?.asJsonObject
                ?.getAsJsonObject("message")
                ?.get("content")?.asString
                ?: """{"speak":"No response from model.","action":"chat_only"}"""
        }
    }

    private fun parseDecision(raw: String): BrainDecision {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        return runCatching {
            gson.fromJson(cleaned, BrainDecision::class.java)
        }.getOrElse {
            BrainDecision(speak = cleaned.take(240), action = "chat_only")
        }
    }
}
