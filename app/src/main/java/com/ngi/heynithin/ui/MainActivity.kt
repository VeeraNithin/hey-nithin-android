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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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

private val ObsidianBg = Color(0xFF060A14)
private val SurfaceCard = Color(0xFF0F172A)
private val SurfaceElevated = Color(0xFF16213A)
private val BorderSubtle = Color(0xFF1E293B)
private val AccentCyan = Color(0xFF38BDF8)
private val AccentIndigo = Color(0xFF818CF8)
private val StatusGreen = Color(0xFF34D399)
private val StatusAmber = Color(0xFFFBBF24)
private val StatusRed = Color(0xFFF87171)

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
                    onToggleOverlay = { toggleMascotOverlay() }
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

    private fun toggleMascotOverlay() {
        if (FloatingMascotService.isRunning.value) {
            val stopIntent = Intent(this, FloatingMascotService::class.java).apply {
                action = FloatingMascotService.ACTION_STOP
            }
            startService(stopIntent)
            return
        }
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
        primary = AccentCyan,
        secondary = AccentIndigo,
        background = ObsidianBg,
        surface = SurfaceCard,
        surfaceVariant = SurfaceElevated,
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
    onToggleOverlay: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val pendingConfirm by AgentOrchestrator.pendingConfirmation.collectAsState()
    val isPilotRunning by FloatingMascotService.isRunning.collectAsState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    if (pendingConfirm != null) {
        AlertDialog(
            onDismissRequest = { AgentOrchestrator.cancelPendingAction() },
            containerColor = SurfaceCard,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Confirm Action", fontWeight = FontWeight.Bold)
                }
            },
            text = { Text(pendingConfirm?.confirmReason ?: pendingConfirm?.speak ?: "Allow Hey Nithin to proceed?") },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        AgentOrchestrator.approvePendingAction(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = ObsidianBg)
                ) { Text("Approve", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { AgentOrchestrator.cancelPendingAction() }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0B1221),
                    titleContentColor = Color.White
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E3A8A)))
                                )
                                .padding(7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_ngi_orb),
                                contentDescription = "NGI Logo",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = store.wakeName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    color = Color(0xFF1E3A8A),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.5.dp, Color(0xFF38BDF8))
                                ) {
                                    Text(
                                        "NGI",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFFBAE6FD),
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (HeyNithinAccessibilityService.isRunning) StatusGreen else StatusAmber)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (HeyNithinAccessibilityService.isRunning) "Agent Protected · v3.0" else "Setup Accessibility · v3.0",
                                    fontSize = 11.sp,
                                    color = if (HeyNithinAccessibilityService.isRunning) StatusGreen else StatusAmber
                                )
                            }
                        }
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleOverlay()
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isPilotRunning) Color(0xFF450A0A) else SurfaceElevated,
                            contentColor = if (isPilotRunning) StatusRed else AccentCyan
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (isPilotRunning) Icons.Default.Stop else Icons.Default.SmartToy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(if (isPilotRunning) "Stop" else "Pilot", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0B1221), tonalElevation = 0.dp) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Mic, contentDescription = "Talk") },
                    label = { Text("Talk", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.TaskAlt, contentDescription = "Tasks") },
                    label = { Text("Tasks", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Psychology, contentDescription = "Memory") },
                    label = { Text("Memory", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Shield, contentDescription = "Setup") },
                    label = { Text("Setup", fontSize = 11.sp) }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize().background(ObsidianBg)) {
            when (selectedTab) {
                0 -> VoiceChatTab(onStartVoice)
                1 -> TasksTab()
                2 -> MemoryTab(store)
                3 -> SetupTab(store, onToggleOverlay)
            }
        }
    }
}

@Composable
fun VoiceChatTab(onStartVoice: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val messages by AgentOrchestrator.messages.collectAsState()
    val mascotState by AgentOrchestrator.mascotState.collectAsState()
    var typedCommand by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "orbPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (mascotState == MascotState.LISTENING) 1.18f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (mascotState == MascotState.LISTENING) 550 else 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val statusText = when (mascotState) {
        MascotState.IDLE -> "Encrypted Vault · Tap mic to talk"
        MascotState.LISTENING -> "Listening..."
        MascotState.THINKING -> "Thinking..."
        MascotState.SPEAKING -> "Speaking..."
        MascotState.ACTING -> "Controlling screen..."
        MascotState.SUCCESS -> "Done!"
        MascotState.ERROR -> "Check setup or try again"
    }

    val statusColor = when (mascotState) {
        MascotState.LISTENING -> Color(0xFF22D3EE)
        MascotState.THINKING -> AccentIndigo
        MascotState.ACTING -> AccentCyan
        MascotState.SUCCESS -> StatusGreen
        MascotState.ERROR -> StatusRed
        else -> Color(0xFF94A3B8)
    }

    val isBusy = mascotState == MascotState.THINKING || mascotState == MascotState.ACTING

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Surface(
            color = SurfaceCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .scale(if (mascotState == MascotState.LISTENING || isBusy) pulseScale else 1f)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(statusColor))
                }
                Spacer(Modifier.width(10.dp))
                Text(statusText, fontSize = 12.sp, color = statusColor, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (isBusy) {
                    TextButton(
                        onClick = { AgentOrchestrator.stopCurrentRun() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("STOP", color = StatusRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
                    verticalAlignment = Alignment.Top
                ) {
                    if (!msg.isUser) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp, top = 2.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(SurfaceElevated)
                                .padding(5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_ngi_orb),
                                contentDescription = "Hey Nithin",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = if (msg.isUser) 18.dp else 6.dp,
                            topEnd = if (msg.isUser) 6.dp else 18.dp,
                            bottomStart = 18.dp,
                            bottomEnd = 18.dp
                        ),
                        color = if (msg.isUser) Color(0xFF1D4ED8) else SurfaceCard,
                        border = if (msg.isUser) null else BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.widthIn(max = 285.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                            if (!msg.actionBadge.isNullOrBlank()) {
                                Surface(
                                    color = Color(0xFF0C4A6E),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.padding(bottom = 5.dp)
                                ) {
                                    Text(
                                        msg.actionBadge,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF7DD3FC),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(msg.text, color = Color(0xFFF8FAFC), fontSize = 14.sp, lineHeight = 20.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        val quickPrompts = listOf(
            "Search NGI" to "open youtube and search Nithin Group of Industries",
            "Torch ON" to "torch on",
            "Torch OFF" to "torch off",
            "Battery" to "battery",
            "5m Timer" to "set timer 5 minutes",
            "Time" to "what time"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { (label, cmd) ->
                SuggestionChip(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        AgentOrchestrator.handleUserCommand(context, cmd)
                    },
                    label = { Text(label, fontSize = 11.sp, color = Color(0xFFBAE6FD)) },
                    icon = { Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(14.dp), tint = AccentCyan) },
                    shape = RoundedCornerShape(10.dp),
                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SurfaceCard),
                    border = BorderStroke(1.dp, BorderSubtle)
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        val micScale by animateFloatAsState(
            targetValue = if (mascotState == MascotState.LISTENING) 1.12f else 1f,
            label = "micScale"
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = typedCommand,
                onValueChange = { typedCommand = it },
                placeholder = { Text("Ask in English, Telugu, or Tenglish...", fontSize = 13.sp, color = Color(0xFF64748B)) },
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = BorderSubtle,
                    focusedContainerColor = SurfaceCard,
                    unfocusedContainerColor = SurfaceCard
                ),
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            FloatingActionButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (typedCommand.isNotBlank()) {
                        AgentOrchestrator.handleUserCommand(context, typedCommand)
                        typedCommand = ""
                    } else {
                        onStartVoice()
                    }
                },
                shape = CircleShape,
                containerColor = if (mascotState == MascotState.LISTENING) Color(0xFF06B6D4) else AccentCyan,
                contentColor = ObsidianBg,
                modifier = Modifier.size(50.dp).scale(micScale)
            ) {
                Icon(
                    imageVector = if (typedCommand.isNotBlank()) Icons.Default.Send else Icons.Default.Mic,
                    contentDescription = "Send or Speak",
                    modifier = Modifier.size(22.dp)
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
        Text("Tasks & AI Routines", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
        Text("Set Hrs > 0 for Gemini-style autonomous background AI runs.", fontSize = 12.sp, color = Color(0xFF94A3B8))
        Spacer(Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, BorderSubtle),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(10.dp)
            ) {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Task or AI routine") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = intervalHoursText,
                    onValueChange = { intervalHoursText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Hrs") },
                    modifier = Modifier.width(68.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (newTitle.isNotBlank()) {
                            taskManager.addTask(newTitle, newTitle, intervalHoursText.toLongOrNull() ?: 0L)
                            newTitle = ""
                            tasks = taskManager.listTasks()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = ObsidianBg)
                ) { Text("Add", fontWeight = FontWeight.Bold) }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (tasks.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No tasks yet", fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text("Add one above or say \"Create a task to call client\"", fontSize = 12.sp, color = Color(0xFF94A3B8))
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(tasks, key = { it.id }) { task: AgentTask ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                        border = BorderStroke(1.dp, if (task.isScheduledRoutine) Color(0xFF0EA5E9) else BorderSubtle),
                        shape = RoundedCornerShape(14.dp)
                    ) {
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
                                    Text(task.title, fontWeight = FontWeight.SemiBold, color = Color.White)
                                    if (task.isScheduledRoutine) {
                                        Text("Auto-runs every ${task.intervalHours}h", fontSize = 11.sp, color = AccentCyan)
                                    }
                                }
                                IconButton(onClick = { taskManager.runTaskNow(task) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Run Now", tint = StatusGreen)
                                }
                                IconButton(onClick = {
                                    taskManager.deleteTask(task.id)
                                    tasks = taskManager.listTasks()
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = StatusRed)
                                }
                            }
                            if (task.lastRunResult.isNotBlank()) {
                                Surface(
                                    color = SurfaceElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                                ) {
                                    Text(
                                        "Last AI run: ${task.lastRunResult}",
                                        fontSize = 12.sp,
                                        color = Color(0xFFCBD5E1),
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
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
        Text("Personal Memory", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
        Text("Stored locally on your device — never synced to third-party servers.", fontSize = 12.sp, color = Color(0xFF94A3B8))
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newFact,
                onValueChange = { newFact = it },
                label = { Text("Add a fact (e.g., My brand is NGI)") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    if (newFact.isNotBlank()) {
                        store.addMemory(newFact)
                        newFact = ""
                        memories = store.getMemories().toList()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = ObsidianBg)
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }

        Spacer(Modifier.height(14.dp))

        if (memories.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Psychology, contentDescription = null, tint = AccentIndigo, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Memory is empty", fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text("Add details once so your AI agent always knows your context.", fontSize = 12.sp, color = Color(0xFF94A3B8))
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(memories) { fact ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(fact, modifier = Modifier.weight(1f), fontSize = 14.sp, color = Color.White)
                            IconButton(onClick = {
                                store.removeMemory(fact)
                                memories = store.getMemories().toList()
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color(0xFF94A3B8))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SetupTab(store: SettingsAndMemoryStore, onToggleOverlay: () -> Unit) {
    val context = LocalContext.current
    val isPilotRunning by FloatingMascotService.isRunning.collectAsState()
    var brainMode by remember { mutableStateOf(store.brainMode) }
    var geminiKey by remember { mutableStateOf(store.geminiApiKey) }
    var openRouterKey by remember { mutableStateOf(store.openRouterApiKey) }
    var openRouterModel by remember { mutableStateOf(store.openRouterModel) }
    var wakeName by remember { mutableStateOf(store.wakeName) }
    var speechLang by remember { mutableStateOf(store.speechLanguage) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var showOrKey by remember { mutableStateOf(false) }
    var savedBanner by remember { mutableStateOf(false) }

    // Mandatory Google Play Prominent Accessibility Disclosure Dialog
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            containerColor = SurfaceCard,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = AccentCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Accessibility Disclosure", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "Hey Nithin uses Android's AccessibilityService API ONLY when you actively give a voice or text command to read on-screen UI labels and perform taps, typing, or scrolling for you.\n\n" +
                    "• Banking, UPI, authenticator, and password apps are blocked.\n" +
                    "• Password fields, OTPs, card numbers, Aadhaar, and PAN are automatically redacted before leaving your device.\n" +
                    "• No screen data is stored on NGI servers; requests go directly to the AI API key you configure.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        store.accessibilityDisclosureAccepted = true
                        showAccessibilityDisclosure = false
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = ObsidianBg)
                ) { Text("Agree & Open Settings", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) { Text("Decline") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = SurfaceCard,
            title = { Text("Privacy & Security Architecture", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "• Hardware Keystore Vault: API keys are encrypted locally using Android Keystore AES-256-GCM.\n" +
                    "• Zero NGI Telemetry: Hey Nithin does not collect analytics, ads, or personal data on external servers.\n" +
                    "• HTTPS Enforced: All network traffic uses TLS/HTTPS.\n" +
                    "• Full User Control: You can wipe all encrypted keys, memory, and tasks anytime.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("Got it") }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            containerColor = SurfaceCard,
            title = { Text("Wipe All Local Data?", fontWeight = FontWeight.Bold, color = StatusRed) },
            text = { Text("This deletes your encrypted API keys, personal memory, tasks, and chat history from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        store.wipeAllData()
                        AgentOrchestrator.clearChat()
                        geminiKey = ""
                        openRouterKey = ""
                        showWipeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = ObsidianBg)
                ) { Text("Wipe Everything", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Permissions & Controls", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { showAccessibilityDisclosure = true },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (HeyNithinAccessibilityService.isRunning) Color(0xFF064E3B) else SurfaceElevated,
                    contentColor = if (HeyNithinAccessibilityService.isRunning) StatusGreen else Color.White
                )
            ) {
                Icon(
                    if (HeyNithinAccessibilityService.isRunning) Icons.Default.CheckCircle else Icons.Default.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (HeyNithinAccessibilityService.isRunning) "Eyes ON" else "1. Accessibility", fontSize = 12.sp)
            }
            Button(
                onClick = onToggleOverlay,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPilotRunning) Color(0xFF450A0A) else Color(0xFF1E3A8A),
                    contentColor = if (isPilotRunning) StatusRed else Color.White
                )
            ) {
                Icon(
                    if (isPilotRunning) Icons.Default.Stop else Icons.Default.RocketLaunch,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isPilotRunning) "Close Pilot" else "2. Start Pilot", fontSize = 12.sp)
            }
        }

        HorizontalDivider(color = BorderSubtle)
        Text("AI Brain (AES-256 Encrypted Keys)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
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
            label = { Text("Google AI Studio API Key (Free)") },
            visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                    Icon(if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        if (brainMode == BrainMode.OPENROUTER) {
            OutlinedTextField(
                value = openRouterKey,
                onValueChange = { openRouterKey = it },
                label = { Text("OpenRouter API Key") },
                visualTransformation = if (showOrKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showOrKey = !showOrKey }) {
                        Icon(if (showOrKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = openRouterModel,
                onValueChange = { openRouterModel = it },
                label = { Text("Model (use openrouter/free)") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        OutlinedTextField(
            value = wakeName,
            onValueChange = { wakeName = it },
            label = { Text("Assistant Name") },
            shape = RoundedCornerShape(12.dp),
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
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = ObsidianBg),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text("Save Encrypted Settings", fontWeight = FontWeight.Bold)
        }

        if (savedBanner) {
            Text("Encrypted & saved cleanly!", color = StatusGreen, fontWeight = FontWeight.Medium, fontSize = 13.sp)
        }

        HorizontalDivider(color = BorderSubtle)

        // Google Play Data Safety & Privacy Controls
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { showPrivacyDialog = true },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(14.dp), tint = StatusGreen)
                Spacer(Modifier.width(5.dp))
                Text("Privacy & Vault", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { showWipeConfirm = true },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusRed),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("Wipe All Data", fontSize = 12.sp)
            }
        }

        // Flagship NGI Business Showcase Card
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, Color(0xFF1E3A8A)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E3A8A))))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_ngi_orb),
                            contentDescription = "NGI Signal-N",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Nithin Group of Industries", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                        Text("AI Agents · Web & Apps · Automation", fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ngiai.me")))
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("ngiai.me", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://nithin-portfolio.ngiai.me")))
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Portfolio", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
