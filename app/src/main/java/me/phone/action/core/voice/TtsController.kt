package me.phone.action.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

class TtsController(private val context: Context) {

    private var tts: TextToSpeech? = null
    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    var rate: Float = 1.0f
    var pitch: Float = 1.0f
    var languageTag: String = "en-US"

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    _initialized.value = true
                    applyLanguageAndVoice()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _speaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _speaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _speaking.value = false
                            _statusMessage.value = "Text-to-speech playback failed."
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _speaking.value = false
                            _statusMessage.value = "Text-to-speech error ($errorCode)."
                        }
                    })
                } else {
                    _initialized.value = false
                    _statusMessage.value = "Text-to-speech engine failed to initialize on this device."
                }
            }
        } catch (e: Exception) {
            _statusMessage.value = "TTS error: ${e.message}"
        }
    }

    private fun applyLanguageAndVoice() {
        val t = tts ?: return
        val locale = Locale.forLanguageTag(languageTag)
        try {
            val availability = t.isLanguageAvailable(locale)
            if (availability == TextToSpeech.LANG_AVAILABLE || availability == TextToSpeech.LANG_COUNTRY_AVAILABLE || availability == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) {
                t.language = locale
            } else {
                t.language = Locale.ENGLISH
            }
            t.setSpeechRate(rate.coerceIn(0.5f, 2.5f))
            t.setPitch(pitch.coerceIn(0.5f, 2.0f))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                t.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
            }
        } catch (e: Exception) {
            _statusMessage.value = "Could not apply voice settings: ${e.message}"
        }
    }

    fun updateSettings(enabledLanguage: String, newRate: Float, newPitch: Float) {
        languageTag = enabledLanguage
        rate = newRate
        pitch = newPitch
        applyLanguageAndVoice()
    }

    fun speak(text: String, queueMode: Int = TextToSpeech.QUEUE_FLUSH): Boolean {
        val clean = text.trim()
        if (clean.isBlank()) return false
        val t = tts
        if (t == null || !_initialized.value) {
            _statusMessage.value = "Speech synthesis is not ready."
            return false
        }
        applyLanguageAndVoice()
        return try {
            val id = "pa_${System.currentTimeMillis()}"
            val result = t.speak(clean, queueMode, null, id)
            result == TextToSpeech.SUCCESS
        } catch (e: Exception) {
            _statusMessage.value = "Failed to speak: ${e.message}"
            false
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (e: Exception) { }
        _speaking.value = false
    }

    fun release() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) { }
        tts = null
        _initialized.value = false
    }
}
