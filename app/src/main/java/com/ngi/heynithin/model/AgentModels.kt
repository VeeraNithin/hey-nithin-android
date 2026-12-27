package com.ngi.heynithin.model

enum class BrainMode {
    GEMINI_FREE,
    OPENROUTER,
    CUSTOM_LOCAL
}

enum class MascotState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ACTING,
    SUCCESS,
    ERROR
}

data class ChatMessage(
    val id: Long = System.currentTimeMillis(),
    val isUser: Boolean,
    val text: String,
    val actionBadge: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class AgentTask(
    val id: String,
    val title: String,
    val prompt: String = "",
    val isCompleted: Boolean = false,
    val isScheduledRoutine: Boolean = false,
    val intervalHours: Long = 0L,
    val lastRunResult: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class ScreenElement(
    val index: Int,
    val text: String,
    val contentDesc: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val centerX: Int,
    val centerY: Int
)

data class BrainDecision(
    val speak: String = "",
    val action: String = "chat_only",
    val x: Int? = null,
    val y: Int? = null,
    val text: String? = null,
    val direction: String? = null,
    val appName: String? = null,
    val taskTitle: String? = null,
    val taskPrompt: String? = null,
    val intervalHours: Long? = null,
    val memoryFact: String? = null,
    val confirmReason: String? = null,
    val keepListening: Boolean = false
)
