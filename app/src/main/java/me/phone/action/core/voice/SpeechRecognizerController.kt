package me.phone.action.core.voice

import android.content.Context
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

enum class MicState { IDLE, READY, LISTENING, PROCESSING, ERROR }

class SpeechRecognizerController(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioManager: AudioManager? = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _micState = MutableStateFlow(MicState.IDLE)
    val micState: StateFlow<MicState> = _micState

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage

    var languageTag: String = "en-US"

    private val listeners = mutableListOf<(String) -> Unit>()

    fun addFinalResultListener(listener: (String) -> Unit) {
        listeners.add(listener)
    }

    fun removeFinalResultListener(listener: (String) -> Unit) {
        listeners.remove(listener)
    }

    fun isAvailable(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (e: Exception) {
            false
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (!isAvailable()) {
            _errorMessage.value = "Speech recognition service is not available on this device."
            _micState.value = MicState.ERROR
            return null
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(listener)
            }
        }
        return recognizer
    }

    fun startListening(continuous: Boolean = false) {
        mainHandler.post {
            val r = ensureRecognizer() ?: return@post
            _errorMessage.value = null
            _partialText.value = ""
            requestAudioFocus()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            try {
                r.startListening(intent)
            } catch (e: SecurityException) {
                _errorMessage.value = "Microphone permission denied."
                _micState.value = MicState.ERROR
                abandonAudioFocus()
            } catch (e: Exception) {
                _errorMessage.value = "Could not start listening: ${e.message}"
                _micState.value = MicState.ERROR
                abandonAudioFocus()
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                recognizer?.stopListening()
                _micState.value = MicState.PROCESSING
            } catch (e: Exception) {
                _micState.value = MicState.IDLE
            }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            try {
                recognizer?.cancel()
            } catch (e: Exception) { }
            _micState.value = MicState.IDLE
            _partialText.value = ""
            abandonAudioFocus()
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (audioFocusRequest == null) {
                    audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setAudioAttributes(
                            android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .build()
                }
                audioFocusRequest?.let { am.requestAudioFocus(it) }
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            }
        } catch (e: Exception) {
            // Non-fatal
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (e: Exception) { }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _micState.value = MicState.READY
        }

        override fun onBeginningOfSpeech() {
            _micState.value = MicState.LISTENING
        }

        override fun onRmsChanged(rmsdB: Float) { }

        override fun onBufferReceived(buffer: ByteArray?) { }

        override fun onEndOfSpeech() {
            _micState.value = MicState.PROCESSING
        }

        override fun onError(error: Int) {
            val msg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_CLIENT -> "Speech client error (or cancelled)."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
                SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network timeout."
                SpeechRecognizer.ERROR_NO_MATCH -> "Could not understand speech. Please try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition service is busy. Try again shortly."
                SpeechRecognizer.ERROR_SERVER -> "Speech server error."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the microphone to try again."
                else -> "Speech recognition error ($error)."
            }
            // ERROR_CLIENT often means user cancelled; avoid noisy error banner for that case.
            if (error != SpeechRecognizer.ERROR_CLIENT) {
                _errorMessage.value = msg
            }
            _micState.value = MicState.IDLE
            abandonAudioFocus()
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            _micState.value = MicState.IDLE
            abandonAudioFocus()
            if (text.isNotBlank()) {
                _partialText.value = text
                mainHandler.post {
                    listeners.toList().forEach { it(text) }
                }
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim()
            if (!text.isNullOrBlank()) {
                _partialText.value = text
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) { }
    }

    fun release() {
        mainHandler.post {
            try {
                recognizer?.destroy()
            } catch (e: Exception) { }
            recognizer = null
            _micState.value = MicState.IDLE
            abandonAudioFocus()
        }
    }
}
