package ru.smartwarehouse.worker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.launch
import org.json.JSONException

private const val examplePhrase = "Остатки в ячейке А один один"
private const val noSpeechResult = "Фраза не получена. Попробуйте ещё раз или введите адрес."
private const val microphonePermissionRequired =
    "Для голосового запроса разрешите доступ к микрофону в настройках приложения."
private const val voicePreferenceKey = "voice_name"
private val russianSpeechLocale = Locale.forLanguageTag("ru-RU")

private enum class RecognitionState(val status: String?) {
    Idle(null),
    Listening("Слушаю…"),
    Processing("Распознаю…"),
}

@Composable
internal fun VoiceScreen(
    getCellStock: suspend (String) -> CellStock?,
    onBack: () -> Unit,
    demoMode: Boolean,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val voicePreferences = remember(context) {
        context.getSharedPreferences("warehouse_voice", Context.MODE_PRIVATE)
    }
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val fetchCellStock by rememberUpdatedState(getCellStock)
    var phrase by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var recognitionState by remember { mutableStateOf(RecognitionState.Idle) }
    var speechEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var speechReady by remember { mutableStateOf(false) }
    var speechNotice by remember { mutableStateOf<String?>(null) }
    var pendingSpeech by remember { mutableStateOf<String?>(null) }
    var russianVoices by remember { mutableStateOf(emptyList<Voice>()) }
    var selectedVoiceName by remember { mutableStateOf<String?>(null) }
    var voiceMenuOpen by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val mainHandler = Handler(Looper.getMainLooper())
        var disposed = false
        val engine = TextToSpeech(context) { status ->
            mainHandler.post {
                if (disposed) return@post

                val tts = speechEngine
                speechReady = status == TextToSpeech.SUCCESS && tts != null &&
                    tts.setLanguage(russianSpeechLocale) >= TextToSpeech.LANG_AVAILABLE
                if (!speechReady || tts == null) {
                    speechNotice = "Русское озвучивание недоступно на этом устройстве."
                    return@post
                }

                russianVoices = tts.voices.orEmpty()
                    .filter { it.locale.language == russianSpeechLocale.language }
                    .sortedBy { it.name }
                val savedName = voicePreferences.getString(voicePreferenceKey, null)
                val savedVoice = russianVoices.firstOrNull { it.name == savedName }
                if (savedVoice != null && tts.setVoice(savedVoice) == TextToSpeech.SUCCESS) {
                    selectedVoiceName = savedVoice.name
                }
            }
        }
        speechEngine = engine

        onDispose {
            disposed = true
            engine.shutdown()
        }
    }

    LaunchedEffect(speechReady, pendingSpeech) {
        val text = pendingSpeech
        if (speechReady && text != null) {
            pendingSpeech = null
            val status = speechEngine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cell-stock")
            speechNotice = if (status == TextToSpeech.SUCCESS) null else "Не удалось озвучить ответ."
        }
    }

    fun chooseVoice(voice: Voice?) {
        val tts = speechEngine ?: return
        val applied = if (voice == null) {
            tts.setLanguage(russianSpeechLocale) >= TextToSpeech.LANG_AVAILABLE
        } else {
            tts.setVoice(voice) == TextToSpeech.SUCCESS
        }
        if (!applied) {
            speechNotice = "Не удалось выбрать этот голос."
            return
        }

        selectedVoiceName = voice?.name
        voicePreferences.edit().putString(voicePreferenceKey, selectedVoiceName).apply()
        pendingSpeech = "Проверка озвучки. Ячейка А один один."
    }

    fun answer(message: String) {
        result = message
        pendingSpeech = message
    }

    fun showStock(address: String, stock: CellStock?) {
        val spokenAddress = address.replace('-', ' ').replace('A', 'А').replace('B', 'Б')
        val message = when {
            stock == null -> "Ячейка не найдена. Проверьте адрес."
            stock.items.isEmpty() -> "Ячейка пуста."
            else -> null
        }
        if (message != null) {
            result = "$address\n$message"
            pendingSpeech = "$spokenAddress. $message"
        } else if (stock != null) {
            val items = stock.items.joinToString("\n") { item ->
                "${item.itemName}, ${item.quantity} ${item.unit}"
            }
            val spokenItems = stock.items.joinToString(". ") { item ->
                val unit = when (item.unit) {
                    "шт." -> "штук"
                    "упак." -> "упаковок"
                    "бут." -> "бутылок"
                    else -> item.unit
                }
                "${item.itemName}. Количество $unit — ${item.quantity}"
            }
            result = "${stock.address}\n$items"
            pendingSpeech = "Ячейка $spokenAddress. $spokenItems"
        }
    }

    fun checkQuery(query: CellQuery) {
        if (isLoading) return

        val address = when (query) {
            is CellQuery.Address -> query.value
            CellQuery.MissingAddress -> return answer("Укажите адрес ячейки. Например, А один один.")
            CellQuery.InvalidAddress -> return answer(
                "Некорректный адрес ячейки. Назовите зону и два числа, например А один один.",
            )
            CellQuery.Unrecognized -> return answer(
                "Команда не распознана. Скажите «$examplePhrase» или введите A-1-1.",
            )
        }

        pendingSpeech = null
        speechEngine?.stop()
        result = ""
        isLoading = true
        scope.launch {
            try {
                showStock(address, fetchCellStock(address))
            } catch (error: IOException) {
                result = "$address\nНе удалось загрузить остатки. ${error.message.orEmpty()}"
            } catch (_: JSONException) {
                result = "$address\n1С вернула остатки в неожиданном формате."
            } finally {
                isLoading = false
            }
        }
    }

    DisposableEffect(context, lifecycle) {
        val recognizer = if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onEndOfSpeech() {
                if (recognitionState == RecognitionState.Listening) {
                    recognitionState = RecognitionState.Processing
                }
            }

            override fun onResults(results: Bundle?) {
                if (recognitionState == RecognitionState.Idle) return
                recognitionState = RecognitionState.Idle

                val phrases = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    .orEmpty()
                if (phrases.isEmpty()) {
                    result = noSpeechResult
                    return
                }
                val candidates = phrases.map { it to parseCellQuery(it) }
                val (recognizedPhrase, query) = candidates.firstOrNull { it.second is CellQuery.Address }
                    ?: candidates.firstOrNull { it.second != CellQuery.Unrecognized }
                    ?: candidates.first()
                phrase = recognizedPhrase
                checkQuery(query)
            }

            override fun onError(error: Int) {
                if (recognitionState == RecognitionState.Idle) return
                recognitionState = RecognitionState.Idle
                result = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        noSpeechResult
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> microphonePermissionRequired
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Проверьте подключение к интернету или введите адрес."
                    else -> "Распознавание речи недоступно. Введите фразу или адрес."
                }
            }
        })
        speechRecognizer = recognizer

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && recognitionState != RecognitionState.Idle) {
                recognitionState = RecognitionState.Idle
                recognizer?.cancel()
            }
        }
        lifecycle?.addObserver(observer)

        onDispose {
            lifecycle?.removeObserver(observer)
            recognitionState = RecognitionState.Idle
            recognizer?.destroy()
        }
    }

    fun startListening() {
        if (isLoading) return

        val recognizer = speechRecognizer ?: return
        pendingSpeech = null
        speechEngine?.stop()
        result = ""
        recognitionState = RecognitionState.Listening

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            .putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
        try {
            recognizer.startListening(intent)
        } catch (_: SecurityException) {
            recognitionState = RecognitionState.Idle
            result = microphonePermissionRequired
        }
    }

    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            result = microphonePermissionRequired
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("К списку") }
        Text("Голосовой запрос", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (demoMode) "Тестовые остатки" else "Остатки из 1С",
            style = MaterialTheme.typography.labelLarge,
        )

        Box {
            val selectedIndex = russianVoices.indexOfFirst { it.name == selectedVoiceName }
            OutlinedButton(
                onClick = { voiceMenuOpen = true },
                enabled = speechReady && russianVoices.isNotEmpty() && !isLoading &&
                    recognitionState == RecognitionState.Idle,
            ) {
                Text(if (selectedIndex < 0) "Голос: по умолчанию" else "Голос ${selectedIndex + 1}")
            }
            DropdownMenu(expanded = voiceMenuOpen, onDismissRequest = { voiceMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("По умолчанию") },
                    onClick = {
                        voiceMenuOpen = false
                        chooseVoice(null)
                    },
                )
                russianVoices.forEachIndexed { index, voice ->
                    val label = if (voice.isNetworkConnectionRequired) {
                        "Голос ${index + 1} · нужен интернет"
                    } else {
                        "Голос ${index + 1}"
                    }
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            voiceMenuOpen = false
                            chooseVoice(voice)
                        },
                    )
                }
            }
        }

        OutlinedTextField(
            value = phrase,
            onValueChange = { phrase = it },
            label = { Text("Фраза или адрес") },
            placeholder = { Text(examplePhrase) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                when {
                    recognitionState == RecognitionState.Listening -> {
                        recognitionState = RecognitionState.Processing
                        speechRecognizer?.stopListening()
                    }
                    speechRecognizer == null -> {
                        result = "Распознавание речи недоступно. Введите фразу или адрес."
                    }
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED -> startListening()
                    else -> microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            enabled = !isLoading && recognitionState != RecognitionState.Processing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (recognitionState == RecognitionState.Listening) "Остановить" else "Микрофон")
        }
        recognitionState.status?.let { status ->
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }

        OutlinedButton(
            onClick = { checkQuery(parseCellQuery(phrase)) },
            enabled = !isLoading && recognitionState == RecognitionState.Idle,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Проверить текст")
        }

        if (isLoading) Text("Загружаем остатки…")
        if (result.isNotEmpty()) Text(result)
        speechNotice?.let { Text(it) }
    }
}
