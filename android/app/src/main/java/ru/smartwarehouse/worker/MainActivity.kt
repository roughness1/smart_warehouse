package ru.smartwarehouse.worker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import java.io.IOException
import org.json.JSONException
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.isActive

class MainActivity : ComponentActivity() {
    private val connection by viewModels<ConnectionViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val settings = connection.settings
                    val api = remember(settings) {
                        if (settings.useServer) WarehouseApi(settings) else null
                    }
                    val initialTasks = remember(api) {
                        if (api == null) readDemoTasks(assets) else emptyList()
                    }
                    var showConnection by rememberSaveable { mutableStateOf(false) }

                    key(settings) {
                        WarehouseApp(initialTasks, api, onOpenConnection = { showConnection = true })
                    }
                    if (showConnection) {
                        ConnectionDialog(
                            settings = settings,
                            onDismiss = { showConnection = false },
                            onApply = {
                                connection.save(it)
                                showConnection = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WarehouseApp(
    initialTasks: List<WarehouseTask>,
    api: WarehouseApi?,
    onOpenConnection: () -> Unit,
) {
    var tasks by remember { mutableStateOf(initialTasks) }
    var selectedTaskId by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    var showVoiceScreen by rememberSaveable { mutableStateOf(false) }
    val taskScroll = rememberScrollState()

    val selectedTask = tasks.firstOrNull { it.id == selectedTaskId }

    var isLoading by remember { mutableStateOf(api != null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    var isConfirming by remember { mutableStateOf(false) }
    var confirmError by remember(selectedTaskId) { mutableStateOf<String?>(null) }

    LaunchedEffect(api, refreshKey) {
        if (api == null) return@LaunchedEffect

        isLoading = true
        loadError = null

        try {
            tasks = api.getTasks()
        } catch (error: IOException) {
            loadError = "Не удалось загрузить задания. ${error.message.orEmpty()}"
        } catch (_: JSONException) {
            loadError = "1С вернула задания в неожиданном формате."
        } finally {
            isLoading = false
        }
    }

    fun finishTask(taskId: String, message: String) {
        tasks = tasks.filterNot { it.id == taskId }
        confirmation = message
        selectedTaskId = null

        if (api != null) {
            refreshKey++
        }
    }

    BackHandler(enabled = showVoiceScreen || selectedTask != null) {
        if (showVoiceScreen) {
            showVoiceScreen = false
        } else
            if (!isConfirming) {
                selectedTaskId = null
            }
    }

    if (showVoiceScreen) {
        VoiceScreen(
            getCellStock = { address ->
                if (api == null) getCellStock(address) else api.getCellStock(address)
            },
            onBack = { showVoiceScreen = false },
            demoMode = api == null,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(taskScroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectedTask == null) {
            TextButton(onClick = onOpenConnection) {
                Text(
                    when {
                        api == null -> "Деморежим"
                        isLoading -> "Подключение…"
                        loadError != null -> "Ошибка связи с 1С"
                        else -> "1С · Онлайн"
                    },
                )
            }
            Text("Открытые задания", style = MaterialTheme.typography.headlineSmall)
            Button(
                onClick = { showVoiceScreen = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Голосовой запрос")
            }
            confirmation?.let { Text(it) }

            if (api != null) {
                OutlinedButton(
                    onClick = { refreshKey++ },
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Обновить задания")
                }
            }

            if (isLoading) Text("Загружаем задания…")
            loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            val openTasks = tasks.filter { it.status == "open" }
            if (!isLoading && loadError == null && openTasks.isEmpty()) {
                Text("Открытых заданий нет")
            }

            openTasks.forEach { task ->
                Card(
                    onClick = {
                        confirmation = null
                        selectedTaskId = task.id
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "${task.typeLabel} · ${task.id}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(task.itemName)
                        TaskAddresses(task)
                        Text("По плану: ${task.quantity} ${task.unit}")
                    }
                }
            }
        } else {
            Text(if (api == null) "Тестовые данные" else "Задания из 1С", style = MaterialTheme.typography.labelLarge)
            TaskDetails(
                task = selectedTask,
                onBack = { selectedTaskId = null },
                api = api,
                isConfirming = isConfirming,
                confirmError = confirmError,
                onConfirm = confirm@{ actualQuantity, scannedCode ->
                    if (isConfirming) return@confirm

                    confirmError = null
                    val successMessage =
                        "Задание подтверждено: $actualQuantity ${selectedTask.unit}"

                    if (api == null) {
                        finishTask(selectedTask.id, successMessage)
                        return@confirm
                    }

                    isConfirming = true
                    scope.launch {
                        try {
                            api.confirmTask(selectedTask.id, actualQuantity, scannedCode)
                            finishTask(selectedTask.id, successMessage)
                        } catch (error: WarehouseHttpException) {
                            if (error.code == "already_completed") {
                                finishTask(selectedTask.id, "Задание уже завершено в 1С.")
                            } else {
                                confirmError = error.serverMessage ?: when (error.code) {
                                    "insufficient_stock" -> "В исходной ячейке недостаточно товара."
                                    "invalid_quantity" -> "Укажи положительное целое количество."
                                    "task_not_found" -> "Задание не найдено. Обнови список."
                                    else -> "1С отклонила подтверждение (${error.status})."
                                }
                            }
                        } catch (_: IOException) {
                            confirmError =
                                "Не удалось получить ответ от 1С. Обнови список и проверь статус задания перед повтором."
                        } catch (_: JSONException) {
                            confirmError =
                                "Получен неожиданный ответ. Обнови список, чтобы проверить статус задания."
                        } finally {
                            isConfirming = false
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun TaskDetails(
    task: WarehouseTask,
    onBack: () -> Unit,
    onConfirm: (Int, String?) -> Unit,
    api: WarehouseApi?,
    isConfirming: Boolean,
    confirmError: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val demoMode = api == null
    val scanApi = api?.takeIf {
        task.type == "putaway" || task.type == "pick"
    }

    var quantityInput by remember(task.id) { mutableStateOf("") }
    var showError by remember(task.id) { mutableStateOf(false) }
    var isScanning by remember(task.id) { mutableStateOf(false) }
    var verifiedCode by remember(task.id) { mutableStateOf<String?>(null) }
    var foundItem by remember(task.id) { mutableStateOf<WarehouseItem?>(null) }
    var scanError by remember(task.id) { mutableStateOf<String?>(null) }

    fun scanProduct(client: WarehouseApi) {
        verifiedCode = null
        foundItem = null
        scanError = null
        isScanning = true

        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13)
            .build()

        GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnCompleteListener scanDone@{ scan ->
                if (!scope.isActive) return@scanDone

                if (!scan.isSuccessful) {
                    isScanning = false
                    if (!scan.isCanceled) {
                        scanError = "Не удалось запустить сканер. Попробуй ещё раз."
                    }
                    return@scanDone
                }

                val code = scan.result?.rawValue
                if (code == null || code.length != 13 || code.any { it !in '0'..'9' }) {
                    isScanning = false
                    scanError = "Считай товарный штрихкод EAN‑13."
                    return@scanDone
                }

                scope.launch {
                    try {
                        val item = client.findItemByCode(code)
                        foundItem = item

                        if (item.itemId == task.itemId) {
                            verifiedCode = code
                        } else {
                            scanError = "Этот товар отличается от товара в задании."
                        }
                    } catch (error: WarehouseHttpException) {
                        scanError = if (error.code == "unknown_code") {
                            "Штрихкод не найден в справочнике 1С."
                        } else {
                            error.serverMessage ?: "1С отклонила поиск (${error.status})."
                        }
                    } catch (_: IOException) {
                        scanError = "Не удалось связаться с 1С. Повтори сканирование."
                    } catch (_: JSONException) {
                        scanError = "1С вернула товар в неожиданном формате."
                    } finally {
                        isScanning = false
                    }
                }
            }
    }

    TextButton(onClick = onBack, enabled = !isConfirming) {
        Text("К списку")
    }

    Text(
        "${task.typeLabel} · ${task.id}",
        style = MaterialTheme.typography.headlineSmall,
    )
    Text(task.itemName)
    TaskAddresses(task)
    Text("По плану: ${task.quantity} ${task.unit}")

    if (api != null && task.type != "move" && scanApi == null) {
        Text("Этот тип задания пока недоступен.")
        return
    }

    if (scanApi != null) {
        OutlinedButton(
            onClick = { scanProduct(scanApi) },
            enabled = !isScanning && !isConfirming,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isScanning) "Проверяем товар…" else "Сканировать товар")
        }

        foundItem?.let { Text("Найден товар: ${it.itemName}") }
        verifiedCode?.let { Text("Товар соответствует заданию. Код: $it") }
        scanError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    OutlinedTextField(
        value = quantityInput,
        onValueChange = { input ->
            quantityInput = input
            showError = false
        },
        label = { Text("Фактическое количество (${task.unit})") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = showError,
        modifier = Modifier.fillMaxWidth(),
        enabled = !isConfirming,
    )

    if (showError) {
        Text(
            "Введи целое число больше нуля",
            color = MaterialTheme.colorScheme.error,
        )
    }

    confirmError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    Button(
        onClick = {
            val actualQuantity = quantityInput.trim().toIntOrNull()
            if (actualQuantity == null || actualQuantity <= 0) {
                showError = true
            } else {
                onConfirm(actualQuantity, verifiedCode)
            }
        },
        enabled = !isConfirming &&
                !isScanning &&
                (scanApi == null || verifiedCode != null),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            when {
                isConfirming -> "Подтверждаем…"
                demoMode -> "Подтвердить в тестовом режиме"
                else -> "Подтвердить"
            },
        )
    }
}

@Composable
private fun TaskAddresses(task: WarehouseTask) {
    task.fromCell?.let { address -> Text("Откуда: $address") }
    task.toCell?.let { address -> Text("Куда: $address") }
}
