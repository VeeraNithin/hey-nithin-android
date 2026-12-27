package com.ngi.heynithin.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ngi.heynithin.R
import com.ngi.heynithin.agent.AgentOrchestrator
import com.ngi.heynithin.agent.HeyNithinAccessibilityService
import com.ngi.heynithin.memory.SettingsAndMemoryStore
import com.ngi.heynithin.model.AgentTask
import com.ngi.heynithin.model.BrainMode
import com.ngi.heynithin.model.MascotState
import com.ngi.heynithin.overlay.FloatingMascotService
import com.ngi.heynithin.tasks.TaskManager
import com.ngi.heynithin.voice.VoiceConversationManager

class MainActivity : ComponentActivity() {

    private lateinit var voiceManager: VoiceConversationManager
    private lateinit var store: SettingsAndMemoryStore

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SettingsAndMemoryStore(this)

        requestRuntimePermissions()

        voiceManager = VoiceConversationManager(
            context = this,
            onFinalText = { spoken -> AgentOrchestrator.handleUserCommand(this, spoken) },
            onListeningStateChanged = { listening ->
                AgentOrchestrator.setMascotState(if (listening) MascotState.LISTENING else MascotState.IDLE)
            },
            onSpeakingStateChanged = { speaking ->
                if (speaking) AgentOrchestrator.setMascotState(MascotState.SPEAKING)
            }
        )

        AgentOrchestrator.onSpeakCallback = { text, keepListening ->
            voiceManager.speak(text) {
                if (keepListening) {
                    voiceManager.startListening(store.speechLanguage)
                }
            }
        }

        setContent {
            HeyNithinTheme {
                HeyNithinAppScreen(
                    store = store,
                    onStartVoice = { voiceManager.startListening(store.speechLanguage) },
                    onStartOverlay = { startMascotOverlay() }
                )
            }
        }
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun startMascotOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
            return
        }
        val svc = Intent(this, FloatingMascotService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.destroy()
    }
}

@Composable
fun HeyNithinTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Color(0xFF38BDF8),
        secondary = Color(0xFF818CF8),
        background = Color(0xFF090D16),
        surface = Color(0xFF111827),
        onBackground = Color(0xFFF8FAFC),
        onSurface = Color(0xFFE2E8F0)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeyNithinAppScreen(
    store: SettingsAndMemoryStore,
    onStartVoice: () -> Unit,
    onStartOverlay: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val pendingConfirm by AgentOrchestrator.pendingConfirmation.collectAsState()
    val context = LocalContext.current

    if (pendingConfirm != null) {
        AlertDialog(
            onDismissRequest = { AgentOrchestrator.cancelPendingAction() },
            title = { Text("Confirm Sensitive Action") },
            text = { Text(pendingConfirm?.confirmReason ?: pendingConfirm?.speak ?: "Allow Hey Nithin to proceed?") },
            confirmButton = {
                Button(onClick = { AgentOrchestrator.approvePendingAction(context) }) {
                    Text("Approve")
                }
            },
            dismissButton = {
                TextButton(onClick = { AgentOrchestrator.cancelPendingAction() }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_ngi_orb),
                            contentDescription = "NGI Signal N Logo",
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0F172A))
                                .padding(5.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(store.wakeName, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    color = Color(0xFF1E3A8A),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        "NGI",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF7DD3FC),
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (HeyNithinAccessibilityService.isRunning) "Agent Eyes Active · ngiai.me" else "Enable Accessibility · ngiai.me",
                                fontSize = 10.sp,
                                color = if (HeyNithinAccessibilityService.isRunning) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                            )
                        }
                    }
                },
                actions = {
                    FilledTonalButton(onClick = onStartOverlay, modifier = Modifier.padding(end = 8.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_ngi_orb),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Pilot", fontSize = 12.sp)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Mic, contentDescription = "Talk") },
                    label = { Text("Talk") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.TaskAlt, contentDescription = "Tasks") },
                    label = { Text("Tasks") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Psychology, contentDescription = "Memory") },
                    label = { Text("Memory") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "Setup") },
                    label = { Text("Setup") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            when (selectedTab) {
                0 -> VoiceChatTab(onStartVoice)
                1 -> TasksTab()
                2 -> MemoryTab(store)
                3 -> SetupTab(store, onStartOverlay)
            }
        }
    }
}

@Composable
fun VoiceChatTab(onStartVoice: () -> Unit) {
    val context = LocalContext.current
    val messages by AgentOrchestrator.messages.collectAsState()
    val mascotState by AgentOrchestrator.mascotState.collectAsState()
    var typedCommand by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (msg.isUser) Color(0xFF1D4ED8) else Color(0xFF1E293B),
                        modifier = Modifier.widthIn(max = 300.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (!msg.actionBadge.isNullOrBlank()) {
                                Text(
                                    msg.actionBadge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF38BDF8)
                                )
                                Spacer(Modifier.height(2.dp))
                            }
                            Text(msg.text, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = typedCommand,
                onValueChange = { typedCommand = it },
                placeholder = { Text("Ask in English, Telugu, or Tenglish...") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = {
                    if (typedCommand.isNotBlank()) {
                        AgentOrchestrator.handleUserCommand(context, typedCommand)
                        typedCommand = ""
                    } else {
                        onStartVoice()
                    }
                }
            ) {
                Icon(
                    imageVector = if (typedCommand.isNotBlank()) Icons.Default.Send else Icons.Default.Mic,
                    contentDescription = "Send or Speak",
                    tint = if (mascotState == MascotState.LISTENING) Color(0xFF22D3EE) else Color(0xFF38BDF8),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
fun TasksTab() {
    val context = LocalContext.current
    val taskManager = remember { TaskManager(context) }
    var tasks by remember { mutableStateOf(taskManager.listTasks()) }
    var newTitle by remember { mutableStateOf("") }
    var intervalHoursText by remember { mutableStateOf("0") }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Text("Tasks & Scheduled AI Routines", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Set interval > 0 (hours) for Gemini-style autonomous recurring AI runs.", fontSize = 12.sp, color = Color.Gray)
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newTitle,
                onValueChange = { newTitle = it },
                label = { Text("Task or AI routine") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = intervalHoursText,
                onValueChange = { intervalHoursText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Hrs") },
                modifier = Modifier.width(72.dp),
                singleLine = true
            )
            Spacer(Modifier.width(6.dp))
            Button(onClick = {
                if (newTitle.isNotBlank()) {
                    taskManager.addTask(newTitle, newTitle, intervalHoursText.toLongOrNull() ?: 0L)
                    newTitle = ""
                    tasks = taskManager.listTasks()
                }
            }) { Text("Add") }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tasks, key = { it.id }) { task: AgentTask ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111827))) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = task.isCompleted,
                                onCheckedChange = {
                                    taskManager.toggleComplete(task.id)
                                    tasks = taskManager.listTasks()
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.title, fontWeight = FontWeight.SemiBold)
                                if (task.isScheduledRoutine) {
                                    Text("Auto-runs every ${task.intervalHours}h", fontSize = 11.sp, color = Color(0xFF38BDF8))
                                }
                            }
                            IconButton(onClick = { taskManager.runTaskNow(task) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Run AI Task Now", tint = Color(0xFF4ADE80))
                            }
                            IconButton(onClick = {
                                taskManager.deleteTask(task.id)
                                tasks = taskManager.listTasks()
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFF87171))
                            }
                        }
                        if (task.lastRunResult.isNotBlank()) {
                            Text("Last AI run: ${task.lastRunResult}", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryTab(store: SettingsAndMemoryStore) {
    var memories by remember { mutableStateOf(store.getMemories().toList()) }
    var newFact by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Text("Personal Memory", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Hey Nithin remembers your name, contacts, and habits across sessions.", fontSize = 12.sp, color = Color.Gray)
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it },
                label = { Text("Add a fact (e.g., My name is Nithin)") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (newFact.isNotBlank()) {
                    store.addMemory(newFact)
                    newFact = ""
                    memories = store.getMemories().toList()
                }
            }) { Text("Save") }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(memories) { fact ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111827))) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(fact, modifier = Modifier.weight(1f), fontSize = 14.sp)
                        IconButton(onClick = {
                            store.removeMemory(fact)
                            memories = store.getMemories().toList()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SetupTab(store: SettingsAndMemoryStore, onStartOverlay: () -> Unit) {
    val context = LocalContext.current
    var brainMode by remember { mutableStateOf(store.brainMode) }
    var geminiKey by remember { mutableStateOf(store.geminiApiKey) }
    var openRouterKey by remember { mutableStateOf(store.openRouterApiKey) }
    var openRouterModel by remember { mutableStateOf(store.openRouterModel) }
    var wakeName by remember { mutableStateOf(store.wakeName) }
    var speechLang by remember { mutableStateOf(store.speechLanguage) }
    var savedBanner by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Permissions", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                modifier = Modifier.weight(1f)
            ) { Text("1. Accessibility") }
            Button(
                onClick = onStartOverlay,
                modifier = Modifier.weight(1f)
            ) { Text("2. Floating Pilot") }
        }

        HorizontalDivider()
        Text("AI Brain Mode", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = brainMode == BrainMode.GEMINI_FREE,
                onClick = { brainMode = BrainMode.GEMINI_FREE },
                label = { Text("Free Gemini") }
            )
            FilterChip(
                selected = brainMode == BrainMode.OPENROUTER,
                onClick = { brainMode = BrainMode.OPENROUTER },
                label = { Text("OpenRouter") }
            )
            FilterChip(
                selected = brainMode == BrainMode.CUSTOM_LOCAL,
                onClick = { brainMode = BrainMode.CUSTOM_LOCAL },
                label = { Text("Local") }
            )
        }

        OutlinedTextField(
            value = geminiKey,
            onValueChange = { geminiKey = it },
            label = { Text("Free Google AI Studio API Key") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        if (brainMode == BrainMode.OPENROUTER) {
            OutlinedTextField(
                value = openRouterKey,
                onValueChange = { openRouterKey = it },
                label = { Text("OpenRouter API Key") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = openRouterModel,
                onValueChange = { openRouterModel = it },
                label = { Text("OpenRouter Model") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        OutlinedTextField(
            value = wakeName,
            onValueChange = { wakeName = it },
            label = { Text("Assistant Name / Wake Name") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = speechLang == "te-IN",
                onClick = { speechLang = "te-IN" },
                label = { Text("Telugu + Tenglish") }
            )
            FilterChip(
                selected = speechLang == "en-IN",
                onClick = { speechLang = "en-IN" },
                label = { Text("English (India)") }
            )
        }

        Button(
            onClick = {
                store.brainMode = brainMode
                store.geminiApiKey = geminiKey
                store.openRouterApiKey = openRouterKey
                store.openRouterModel = openRouterModel
                store.wakeName = wakeName
                store.speechLanguage = speechLang
                savedBanner = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save Settings")
        }

        if (savedBanner) {
            Text("Settings saved!", color = Color(0xFF4ADE80), fontWeight = FontWeight.Medium)
        }

        HorizontalDivider()
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111827))) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_ngi_orb),
                        contentDescription = "NGI",
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Nithin Group of Industries (NGI)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("AI Agents · Web & Apps · Automation", fontSize = 11.sp, color = Color(0xFF94A3B8))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ngiai.me")))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("ngiai.me", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://nithin-portfolio.ngiai.me")))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Portfolio", fontSize = 12.sp) }
                }
            }
        }
    }
}
