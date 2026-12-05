package ru.smartwarehouse.worker

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

private const val voicePreferenceKey = "voice_name"
private val russianSpeechLocale = Locale.forLanguageTag("ru-RU")

@Composable
internal fun rememberWarehouseSpeech(): WarehouseSpeech {
    val context = LocalContext.current.applicationContext
    val speech = remember(context) {
        WarehouseSpeech(context.getSharedPreferences("warehouse_voice", Context.MODE_PRIVATE))
    }
    DisposableEffect(context, speech) {
        val mainHandler = Handler(Looper.getMainLooper())
        var disposed = false
        val engine = TextToSpeech(context) { status ->
            mainHandler.post {
                if (!disposed) speech.onInit(status)
            }
        }
        speech.attach(engine)
        onDispose {
            disposed = true
            speech.release()
        }
    }
    return speech
}

internal class WarehouseSpeech(private val preferences: SharedPreferences) {
    private var engine: TextToSpeech? = null
    private var pendingSpeech: String? = null
    private var initializationFinished = false

    var isReady by mutableStateOf(false)
        private set
    var voices by mutableStateOf(emptyList<Voice>())
        private set
    var selectedVoiceName by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    fun attach(engine: TextToSpeech) {
        this.engine = engine
    }

    fun onInit(status: Int) {
        val tts = engine ?: return
        initializationFinished = true
        isReady = status == TextToSpeech.SUCCESS &&
            tts.setLanguage(russianSpeechLocale) >= TextToSpeech.LANG_AVAILABLE
        if (!isReady) {
            pendingSpeech = null
            notice = "Русское озвучивание недоступно на этом устройстве."
            return
        }

        voices = tts.voices.orEmpty()
            .filter { it.locale.language == russianSpeechLocale.language }
            .sortedBy { it.name }
        val savedName = preferences.getString(voicePreferenceKey, null)
        val savedVoice = voices.firstOrNull { it.name == savedName }
        if (savedVoice != null && tts.setVoice(savedVoice) == TextToSpeech.SUCCESS) {
            selectedVoiceName = savedVoice.name
        }

        val text = pendingSpeech
        pendingSpeech = null
        text?.let(::speak)
    }

    fun chooseVoice(voice: Voice?): Boolean {
        val tts = engine ?: return false
        val applied = if (voice == null) {
            tts.setLanguage(russianSpeechLocale) >= TextToSpeech.LANG_AVAILABLE
        } else {
            tts.setVoice(voice) == TextToSpeech.SUCCESS
        }
        if (!applied) {
            notice = "Не удалось выбрать этот голос."
            return false
        }

        selectedVoiceName = voice?.name
        preferences.edit().putString(voicePreferenceKey, selectedVoiceName).apply()
        return true
    }

    fun speak(text: String) {
        if (!initializationFinished) {
            pendingSpeech = text
            return
        }
        if (!isReady) return

        val status = engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "warehouse-result")
        notice = if (status == TextToSpeech.SUCCESS) null else "Не удалось озвучить ответ."
    }

    fun stop() {
        pendingSpeech = null
        engine?.stop()
    }

    fun release() {
        stop()
        engine?.shutdown()
        engine = null
    }
}
