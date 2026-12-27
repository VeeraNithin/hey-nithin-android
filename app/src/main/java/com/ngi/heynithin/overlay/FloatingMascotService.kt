package com.ngi.heynithin.overlay

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.ngi.heynithin.HeyNithinApp
import com.ngi.heynithin.agent.AgentOrchestrator
import com.ngi.heynithin.memory.SettingsAndMemoryStore
import com.ngi.heynithin.model.MascotState
import com.ngi.heynithin.ui.MainActivity
import com.ngi.heynithin.voice.VoiceConversationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingMascotService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var mascotView: TextView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var voiceManager: VoiceConversationManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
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
        val notif = NotificationCompat.Builder(this, HeyNithinApp.CHANNEL_OVERLAY)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hey Nithin is active")
            .setContentText("Tap the floating pilot on screen to talk.")
            .setOngoing(true)
            .build()
        startForeground(101, notif)
    }

    private fun setupFloatingMascot(store: SettingsAndMemoryStore) {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val sizePx = (58 * resources.displayMetrics.density).toInt()

        mascotView = TextView(this).apply {
            text = "HN"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            background = buildOrbBackground(Color.parseColor("#1D4ED8"))
            elevation = 14f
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
                        mascotView.text = "HN"
                        mascotView.background = buildOrbBackground(Color.parseColor("#1D4ED8"))
                        mascotView.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(200).start()
                    }
                    MascotState.LISTENING -> {
                        mascotView.text = "MIC"
                        mascotView.background = buildOrbBackground(Color.parseColor("#0891B2"))
                        mascotView.animate().scaleX(1.14f).scaleY(1.14f).setDuration(180).start()
                    }
                    MascotState.THINKING -> {
                        mascotView.text = "..."
                        mascotView.background = buildOrbBackground(Color.parseColor("#7C3AED"))
                        mascotView.animate().rotationBy(360f).setDuration(600).start()
                    }
                    MascotState.SPEAKING -> {
                        mascotView.text = "AI"
                        mascotView.background = buildOrbBackground(Color.parseColor("#2563EB"))
                    }
                    MascotState.ACTING -> {
                        mascotView.text = "GO"
                        mascotView.background = buildOrbBackground(Color.parseColor("#4F46E5"))
                    }
                    MascotState.SUCCESS -> {
                        mascotView.text = "OK"
                        mascotView.background = buildOrbBackground(Color.parseColor("#16A34A"))
                        mascotView.animate().scaleX(1.18f).scaleY(1.18f).setDuration(200).start()
                    }
                    MascotState.ERROR -> {
                        mascotView.text = "!"
                        mascotView.background = buildOrbBackground(Color.parseColor("#DC2626"))
                        mascotView.animate().rotation(20f).setDuration(200).start()
                    }
                }
            }
        }
    }

    private fun buildOrbBackground(fillColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(4, Color.parseColor("#93C5FD"))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        voiceManager.destroy()
        runCatching { windowManager.removeView(mascotView) }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
