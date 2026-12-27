package com.ngi.heynithin.agent

import android.content.Context
import com.ngi.heynithin.ai.BrainEngine
import com.ngi.heynithin.memory.SettingsAndMemoryStore
import com.ngi.heynithin.model.BrainDecision
import com.ngi.heynithin.model.ChatMessage
import com.ngi.heynithin.model.MascotState
import com.ngi.heynithin.skills.LocalFastSkills
import com.ngi.heynithin.tasks.TaskManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

object AgentOrchestrator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _messages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                isUser = false,
                text = "Hey! I'm Hey Nithin. Tap the mic to talk in Telugu, Tenglish, or English!"
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages

    private val _mascotState = MutableStateFlow(MascotState.IDLE)
    val mascotState: StateFlow<MascotState> = _mascotState

    private val _pendingConfirmation = MutableStateFlow<BrainDecision?>(null)
    val pendingConfirmation: StateFlow<BrainDecision?> = _pendingConfirmation

    var onSpeakCallback: ((String, Boolean) -> Unit)? = null

    fun setMascotState(state: MascotState) {
        _mascotState.value = state
    }

    fun handleUserCommand(context: Context, rawInput: String) {
        val text = rawInput.trim()
        if (text.isEmpty()) return

        appendMessage(ChatMessage(isUser = true, text = text))
        _mascotState.value = MascotState.THINKING

        scope.launch {
            val store = SettingsAndMemoryStore(context)
            val taskManager = TaskManager(context)

            // Tier-1 Instant Local Fast-Path (Telugu + Tenglish + English, zero API key needed)
            val fastResult = tryFastLocalCommand(context, text)
            if (fastResult != null) {
                replyAndFinish(fastResult.first, fastResult.second, store, keepListening = false)
                return@launch
            }

            // Tier-2 Multi-Step AI Agent Loop
            val brain = BrainEngine(store)
            val history = mutableListOf<String>()

            for (step in 1..6) {
                val screenSnapshot = HeyNithinAccessibilityService.instance?.formatScreenForPrompt()
                    ?: "Accessibility service is OFF. Only conversational, task, memory, and app-launch actions are available."

                val decision = brain.decide(text, screenSnapshot, history)

                if (decision.action == "ask_confirmation" || SafetyGuard.requiresExplicitConfirmation(decision.text)) {
                    _pendingConfirmation.value = decision
                    val msg = decision.speak.ifBlank { "Please confirm: ${decision.confirmReason ?: decision.text}" }
                    replyAndFinish(msg, "CONFIRM_REQUIRED", store, keepListening = false)
                    return@launch
                }

                val badge = executeDecision(context, decision, store, taskManager)
                history.add("Step $step: action=${decision.action} badge=$badge")

                val isTerminal = decision.action in setOf(
                    "chat_only", "done", "create_task", "complete_task", "list_tasks", "save_memory"
                )

                if (isTerminal || step == 6) {
                    val spoken = decision.speak.ifBlank { "Done!" }
                    replyAndFinish(spoken, badge, store, keepListening = decision.keepListening && store.continuousConversation)
                    return@launch
                }

                _mascotState.value = MascotState.ACTING
                delay(900L)
            }
        }
    }

    private fun tryFastLocalCommand(context: Context, raw: String): Pair<String, String>? {
        val lower = raw.lowercase().trim()

        // YouTube search fast-path
        if (lower.startsWith("open youtube and search ") || lower.startsWith("search youtube for ")) {
            val query = raw.substringAfter("search ", "").removePrefix("for ").trim()
            if (query.isNotEmpty()) {
                LocalFastSkills.openYouTubeSearch(context, query)
                return Pair("Opening YouTube search for $query.", "FAST_SKILL")
            }
        }

        // Telugu + Tenglish + English instant app launchers
        val appShortcuts = listOf(
            listOf("యూట్యూబ్", "youtube") to "YouTube",
            listOf("వాట్సాప్", "whatsapp") to "WhatsApp",
            listOf("క్రోమ్", "chrome") to "Chrome",
            listOf("ఇన్స్టాగ్రామ్", "instagram", "ఇంస్టా") to "Instagram",
            listOf("కెమెరా", "camera") to "Camera",
            listOf("సెట్టింగ్స్", "settings") to "Settings",
            listOf("మ్యాప్స్", "maps") to "Maps",
            listOf("జీమెయిల్", "gmail") to "Gmail"
        )

        val wantsOpen = lower.contains("open") || lower.contains("ఓపెన్") || lower.contains("తెరువు") || lower.contains("పెట్టు") || lower.contains("తీయి")
        if (wantsOpen) {
            for ((keywords, appName) in appShortcuts) {
                if (keywords.any { lower.contains(it) }) {
                    val ok = LocalFastSkills.openAppByName(context, appName)
                    if (ok) {
                        val reply = if (raw.any { it in '\u0C00'..'\u0C7F' }) "$appName ఓపెన్ చేస్తున్నా!" else "Opening $appName!"
                        return Pair(reply, "OPENED $appName")
                    }
                }
            }
        }

        // Navigation fast-path
        val acc = HeyNithinAccessibilityService.instance
        if (acc != null) {
            if (lower == "go back" || lower == "back" || lower == "బ్యాక్" || lower == "వెనక్కి") {
                acc.goBack()
                return Pair("Going back.", "BACK")
            }
            if (lower == "go home" || lower == "home" || lower == "హోమ్") {
                acc.goHome()
                return Pair("Going home.", "HOME")
            }
        }

        return null
    }

    fun approvePendingAction(context: Context) {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        scope.launch {
            val store = SettingsAndMemoryStore(context)
            val taskManager = TaskManager(context)
            val badge = executeDecision(context, pending.copy(action = if (pending.x != null) "tap" else "done"), store, taskManager)
            replyAndFinish("Confirmed and executed.", badge, store, keepListening = false)
        }
    }

    fun cancelPendingAction() {
        _pendingConfirmation.value = null
        appendMessage(ChatMessage(isUser = false, text = "Cancelled that action.", actionBadge = "CANCELLED"))
        _mascotState.value = MascotState.IDLE
    }

    private fun executeDecision(
        context: Context,
        d: BrainDecision,
        store: SettingsAndMemoryStore,
        taskManager: TaskManager
    ): String {
        val acc = HeyNithinAccessibilityService.instance
        return when (d.action) {
            "open_app" -> {
                val ok = d.appName?.let { LocalFastSkills.openAppByName(context, it) } ?: false
                if (ok) "OPENED ${d.appName}" else "APP_NOT_FOUND"
            }
            "tap" -> {
                val ok = if (acc != null && d.x != null && d.y != null) acc.tapAt(d.x, d.y) else false
                if (ok) "TAP (${d.x},${d.y})" else "TAP_FAILED"
            }
            "type" -> {
                val ok = if (acc != null && !d.text.isNullOrBlank()) acc.typeIntoFocusedOrFirstInput(d.text) else false
                if (ok) "TYPED" else "TYPE_FAILED"
            }
            "scroll" -> {
                val ok = acc?.scroll(d.direction ?: "down") ?: false
                if (ok) "SCROLL ${d.direction ?: "down"}" else "SCROLL_FAILED"
            }
            "back" -> {
                acc?.goBack()
                "BACK"
            }
            "home" -> {
                acc?.goHome()
                "HOME"
            }
            "create_task" -> {
                val title = d.taskTitle ?: d.text ?: "Untitled Task"
                taskManager.addTask(title, d.taskPrompt ?: title, d.intervalHours ?: 0L)
                if ((d.intervalHours ?: 0L) > 0L) "SCHEDULED ROUTINE" else "TASK ADDED"
            }
            "complete_task" -> {
                val ok = taskManager.completeByTitle(d.taskTitle ?: d.text ?: "")
                if (ok) "TASK COMPLETED" else "TASK NOT FOUND"
            }
            "list_tasks" -> "TASKS"
            "save_memory" -> {
                d.memoryFact?.let { store.addMemory(it) }
                "MEMORY SAVED"
            }
            "done" -> "DONE"
            else -> "CHAT"
        }
    }

    private fun replyAndFinish(
        spoken: String,
        badge: String,
        store: SettingsAndMemoryStore,
        keepListening: Boolean
    ) {
        appendMessage(ChatMessage(isUser = false, text = spoken, actionBadge = badge))
        _mascotState.value = if (badge.contains("FAIL")) MascotState.ERROR else MascotState.SUCCESS
        if (store.speakRepliesAloud) {
            onSpeakCallback?.invoke(spoken, keepListening)
        }
        scope.launch {
            delay(2200L)
            if (_mascotState.value == MascotState.SUCCESS || _mascotState.value == MascotState.ERROR) {
                _mascotState.value = MascotState.IDLE
            }
        }
    }

    private fun appendMessage(msg: ChatMessage) {
        _messages.value = _messages.value + msg
    }
}
