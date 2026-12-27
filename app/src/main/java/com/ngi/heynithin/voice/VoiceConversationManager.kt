package com.ngi.heynithin.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class VoiceConversationManager(
    private val context: Context,
    private val onPartialText: (String) -> Unit = {},
    private val onFinalText: (String) -> Unit,
    private val onListeningStateChanged: (Boolean) -> Unit = {},
    private val onSpeakingStateChanged: (Boolean) -> Unit = {},
    private val onError: (String) -> Unit = {}
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(context) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                tts?.language = Locale("en", "IN")
                tts?.setSpeechRate(1.05f)
            }
        }
    }

    fun startListening(languageTag: String = "te-IN") {
        mainHandler.post {
            stopSpeaking()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError("Speech recognition is not available on this device.")
                return@post
            }
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = onListeningStateChanged(true)
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() = onListeningStateChanged(false)
                    override fun onError(error: Int) {
                        onListeningStateChanged(false)
                        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            onError("Mic error code: $error")
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        onListeningStateChanged(false)
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!spoken.isNullOrBlank()) {
                            onFinalText(spoken)
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) onPartialText(partial)
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speechRecognizer?.startListening(intent)
        }
    }

    fun stopListening() {
        mainHandler.post {
            speechRecognizer?.stopListening()
            onListeningStateChanged(false)
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (text.isBlank() || !ttsReady) {
            onDone?.invoke()
            return
        }
        val utteranceId = "hn_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = onSpeakingStateChanged(true)
            override fun onDone(id: String?) {
                onSpeakingStateChanged(false)
                if (onDone != null) mainHandler.post { onDone() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                onSpeakingStateChanged(false)
                if (onDone != null) mainHandler.post { onDone() }
            }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() {
        tts?.stop()
        onSpeakingStateChanged(false)
    }

    fun destroy() {
        mainHandler.post {
            speechRecognizer?.destroy()
            tts?.stop()
            tts?.shutdown()
        }
    }
}
