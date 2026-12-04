package ru.smartwarehouse.worker

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale

private const val examplePhrase = "Остатки в ячейке А один один"

@Composable
internal fun VoiceScreen(getCellStock: (String) -> CellStock?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var phrase by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var speechEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var speechReady by remember { mutableStateOf(false) }
    var speechNotice by remember { mutableStateOf<String?>(null) }
    var pendingSpeech by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context) {
        val mainHandler = Handler(Looper.getMainLooper())
        var disposed = false
        val engine = TextToSpeech(context) { status ->
            mainHandler.post {
                if (!disposed) {
                    val language = if (status == TextToSpeech.SUCCESS) {
                        speechEngine?.setLanguage(Locale.forLanguageTag("ru-RU"))
                    } else {
                        null
                    }
                    speechReady = language != null && language >= TextToSpeech.LANG_AVAILABLE
                    if (!speechReady) {
                        speechNotice = "Русское озвучивание недоступно на этом устройстве."
                    }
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

    fun checkPhrase(text: String) {
        val address = parseCellAddress(text)
        if (address == null) {
            result = "Команда не распознана. Скажите «$examplePhrase» или введите A-1-1."
            pendingSpeech = result
            return
        }

        val stock = getCellStock(address)
        val spokenAddress = address.replace('-', ' ').replace('A', 'А').replace('B', 'Б')
        val message = when {
            stock == null -> "Ячейка не найдена."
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

    val microphone = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { reply ->
        val phrases = reply.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (reply.resultCode == Activity.RESULT_OK && phrases.isNotEmpty()) {
            phrase = phrases.firstOrNull { parseCellAddress(it) != null } ?: phrases.first()
            checkPhrase(phrase)
        } else {
            result = "Фраза не получена. Попробуйте ещё раз или введите адрес."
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
        Text("Тестовые остатки", style = MaterialTheme.typography.labelLarge)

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
                pendingSpeech = null
                speechEngine?.stop()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, examplePhrase)
                    .putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )

                try {
                    microphone.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    result = "Распознавание речи недоступно. Введите фразу или адрес."
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Микрофон")
        }

        OutlinedButton(
            onClick = { checkPhrase(phrase) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Проверить текст")
        }

        if (result.isNotEmpty()) Text(result)
        speechNotice?.let { Text(it) }
    }
}
