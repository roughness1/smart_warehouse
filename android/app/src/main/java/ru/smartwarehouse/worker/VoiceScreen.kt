package ru.smartwarehouse.worker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import java.io.IOException
import kotlinx.coroutines.launch
import org.json.JSONException
import ru.smartwarehouse.worker.ui.theme.WarehouseBody
import ru.smartwarehouse.worker.ui.theme.WarehouseButton
import ru.smartwarehouse.worker.ui.theme.WarehouseLoading
import ru.smartwarehouse.worker.ui.theme.WarehouseNotice
import ru.smartwarehouse.worker.ui.theme.WarehousePanel
import ru.smartwarehouse.worker.ui.theme.WarehouseSecondaryButton
import ru.smartwarehouse.worker.ui.theme.warehouseFieldColors

private const val examplePhrase = "Остатки в ячейке А один один"
private const val noSpeechResult = "Фраза не получена. Попробуйте ещё раз или введите адрес."
private const val microphonePermissionRequired =
    "Для голосового запроса разрешите доступ к микрофону в настройках приложения."

private enum class RecognitionState(val status: String?) {
    Idle(null),
    Listening("Слушаю…"),
    Processing("Распознаю…"),
}

@Composable
internal fun VoiceScreen(
    getCellStock: suspend (String) -> CellStock?,
    demoMode: Boolean,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val speech = rememberWarehouseSpeech()
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val fetchCellStock by rememberUpdatedState(getCellStock)
    var phrase by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var recognitionState by remember { mutableStateOf(RecognitionState.Idle) }
    var voiceMenuOpen by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    fun chooseVoice(voice: Voice?) {
        if (speech.chooseVoice(voice)) {
            speech.speak("Проверка озвучки. Ячейка А один один.")
        }
    }

    fun answer(message: String) {
        result = message
        speech.speak(message)
    }

    fun showStock(address: String, stock: CellStock?) {
        if (stock == null) {
            val message = "Ячейка не найдена. Проверьте адрес."
            result = "$address\n$message"
            speech.speak("${spokenCellAddress(address)}. $message")
            return
        }

        result = if (stock.items.isEmpty()) {
            "$address\nЯчейка пуста."
        } else {
            val items = stock.items.joinToString("\n") { item ->
                "${item.itemName}, ${item.quantity} ${item.unit}"
            }
            "${stock.address}\n$items"
        }
        speech.speak(stock.spokenSummary(address))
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

        speech.stop()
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
        speech.stop()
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

    WarehouseBody {
        Text("Голосовой запрос", style = MaterialTheme.typography.headlineSmall)
        WarehousePanel {
            Text(
                text = if (demoMode) "Тестовые остатки" else "Остатки из 1С",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box {
                val selectedIndex = speech.voices.indexOfFirst { it.name == speech.selectedVoiceName }
                WarehouseSecondaryButton(
                    text = if (selectedIndex < 0) "Голос: по умолчанию" else "Голос ${selectedIndex + 1}",
                    onClick = { voiceMenuOpen = true },
                    enabled = speech.isReady && speech.voices.isNotEmpty() && !isLoading &&
                        recognitionState == RecognitionState.Idle,
                )
                DropdownMenu(expanded = voiceMenuOpen, onDismissRequest = { voiceMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("По умолчанию") },
                        onClick = {
                            voiceMenuOpen = false
                            chooseVoice(null)
                        },
                    )
                    speech.voices.forEachIndexed { index, voice ->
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
                shape = MaterialTheme.shapes.medium,
                colors = warehouseFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            WarehouseButton(
                text = if (recognitionState == RecognitionState.Listening) "Остановить" else "Микрофон",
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
            )
            recognitionState.status?.let { WarehouseNotice(it) }
            WarehouseSecondaryButton(
                text = "Проверить текст",
                onClick = { checkQuery(parseCellQuery(phrase)) },
                enabled = !isLoading && recognitionState == RecognitionState.Idle,
            )
        }

        if (isLoading) WarehouseLoading("Загружаем остатки…")
        if (result.isNotEmpty()) {
            WarehousePanel {
                Text(result, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        speech.notice?.let { WarehouseNotice(it) }
    }
}
