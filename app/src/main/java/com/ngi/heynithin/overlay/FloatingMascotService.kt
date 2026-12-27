package com.ngi.heynithin.overlay

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.ngi.heynithin.HeyNithinApp
import com.ngi.heynithin.R
import com.ngi.heynithin.agent.AgentOrchestrator
import com.ngi.heynithin.memory.SettingsAndMemoryStore
import com.ngi.heynithin.model.MascotState
import com.ngi.heynithin.ui.MainActivity
import com.ngi.heynithin.voice.VoiceConversationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingMascotService : Service() {

    companion object {
        const val ACTION_STOP = "com.ngi.heynithin.ACTION_STOP_PILOT"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning
    }

    private lateinit var windowManager: WindowManager
    private lateinit var mascotView: ImageView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var voiceManager: VoiceConversationManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        startForegroundNotification()

        val store = SettingsAndMemoryStore(this)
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

        setupFloatingMascot(store)
        observeMascotState()
    }

    private fun startForegroundNotification() {
        val stopIntent = Intent(this, FloatingMascotService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, HeyNithinApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_ngi_notif)
            .setContentTitle("Hey Nithin · NGI AI")
            .setContentText("Tap orb to talk · Tap Close to hide")
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close Pilot", stopPending)
            .setOngoing(true)
            .build()
        startForeground(101, notif)
    }

    private fun setupFloatingMascot(store: SettingsAndMemoryStore) {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val sizePx = (58 * resources.displayMetrics.density).toInt()
        val padPx = (12 * resources.displayMetrics.density).toInt()

        mascotView = ImageView(this).apply {
            setImageResource(R.drawable.ic_ngi_orb)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(padPx, padPx, padPx, padPx)
            background = buildOrbBackground(Color.parseColor("#0F172A"), Color.parseColor("#38BDF8"))
            elevation = 16f
        }

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 320
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var downTime = 0L

        mascotView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(mascotView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - initialTouchX) + abs(event.rawY - initialTouchY)
                    val heldMs = System.currentTimeMillis() - downTime
                    if (moved < 18) {
                        if (heldMs > 550) {
                            val openIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(openIntent)
                        } else {
                            voiceManager.startListening(store.speechLanguage)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(mascotView, params)
    }

    private fun observeMascotState() {
        serviceScope.launch {
            AgentOrchestrator.mascotState.collect { state ->
                when (state) {
                    MascotState.IDLE -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#0F172A"), Color.parseColor("#38BDF8"))
                        mascotView.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(200).start()
                    }
                    MascotState.LISTENING -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#0C4A6E"), Color.parseColor("#22D3EE"))
                        mascotView.animate().scaleX(1.16f).scaleY(1.16f).setDuration(180).start()
                    }
                    MascotState.THINKING -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#2E1065"), Color.parseColor("#A78BFA"))
                        mascotView.animate().rotationBy(360f).setDuration(600).start()
                    }
                    MascotState.SPEAKING -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#1E3A8A"), Color.parseColor("#60A5FA"))
                    }
                    MascotState.ACTING -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#1E1B4B"), Color.parseColor("#818CF8"))
                    }
                    MascotState.SUCCESS -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#064E3B"), Color.parseColor("#34D399"))
                        mascotView.animate().scaleX(1.18f).scaleY(1.18f).setDuration(200).start()
                    }
                    MascotState.ERROR -> {
                        mascotView.background = buildOrbBackground(Color.parseColor("#7F1D1D"), Color.parseColor("#F87171"))
                        mascotView.animate().rotation(18f).setDuration(200).start()
                    }
                }
            }
        }
    }

    private fun buildOrbBackground(fillColor: Int, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(6, strokeColor)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        serviceScope.cancel()
        voiceManager.destroy()
        runCatching { windowManager.removeView(mascotView) }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
