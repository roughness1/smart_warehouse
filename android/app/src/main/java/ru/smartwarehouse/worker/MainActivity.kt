package ru.smartwarehouse.worker

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import java.io.IOException
import kotlinx.coroutines.launch
import org.json.JSONException
import ru.smartwarehouse.worker.ui.theme.SmartWarehouseTheme
import ru.smartwarehouse.worker.ui.theme.WarehouseBody
import ru.smartwarehouse.worker.ui.theme.WarehouseButton
import ru.smartwarehouse.worker.ui.theme.WarehouseConnection
import ru.smartwarehouse.worker.ui.theme.WarehouseDot
import ru.smartwarehouse.worker.ui.theme.WarehouseGreen
import ru.smartwarehouse.worker.ui.theme.WarehouseHeader
import ru.smartwarehouse.worker.ui.theme.WarehouseLavender
import ru.smartwarehouse.worker.ui.theme.WarehouseLoading
import ru.smartwarehouse.worker.ui.theme.WarehouseNotice
import ru.smartwarehouse.worker.ui.theme.WarehouseNoticeTone
import ru.smartwarehouse.worker.ui.theme.WarehousePanel
import ru.smartwarehouse.worker.ui.theme.WarehouseSecondaryButton
import ru.smartwarehouse.worker.ui.theme.WarehouseSegments
import ru.smartwarehouse.worker.ui.theme.WarehouseYellow
import ru.smartwarehouse.worker.ui.theme.warehouseColors
import ru.smartwarehouse.worker.ui.theme.warehouseFieldColors

class MainActivity : ComponentActivity() {
    private val connection by viewModels<ConnectionViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appearance = getSharedPreferences("warehouse_appearance", MODE_PRIVATE)
        var darkTheme by mutableStateOf(appearance.getBoolean("dark_theme", false))
        updateSystemBars(darkTheme)

        setContent {
            SmartWarehouseTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val settings = connection.settings
                    val api = remember(settings) {
                        if (settings.useServer) WarehouseApi(settings) else null
                    }
                    val initialTasks = remember(api) {
                        if (api == null) readDemoTasks(assets) else emptyList()
                    }
                    var showConnection by rememberSaveable { mutableStateOf(false) }

                    key(settings) {
                        WarehouseApp(
                            initialTasks = initialTasks,
                            api = api,
                            darkTheme = darkTheme,
                            onOpenConnection = { showConnection = true },
                            onToggleTheme = {
                                darkTheme = !darkTheme
                                appearance.edit().putBoolean("dark_theme", darkTheme).apply()
                                updateSystemBars(darkTheme)
                            },
                        )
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

    private fun updateSystemBars(darkTheme: Boolean) {
        val background = warehouseColors(darkTheme).background.toArgb()
        val bars = if (darkTheme) SystemBarStyle.dark(background) else SystemBarStyle.light(background, background)
        window.setBackgroundDrawable(ColorDrawable(background))
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }
}

private enum class WarehouseScreen(val label: String) {
    Tasks("Задания"), Scanners("Сканеры"), Voice("Голос"),
}

@Composable
private fun WarehouseApp(
    initialTasks: List<WarehouseTask>,
    api: WarehouseApi?,
    darkTheme: Boolean,
    onOpenConnection: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    var tasks by remember { mutableStateOf(initialTasks) }
    var selectedTaskId by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    var completedTask by remember { mutableStateOf<WarehouseTask?>(null) }
    var locations by remember(api) { mutableStateOf(if (api == null) demoWarehouseLocations else null) }
    var screen by rememberSaveable { mutableStateOf(WarehouseScreen.Tasks) }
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

    LaunchedEffect(api, completedTask) {
        if (api == null || completedTask == null || locations != null) return@LaunchedEffect
        locations = try {
            api.getWarehouseLocations()
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        }
    }

    val nearbyTask = remember(tasks, completedTask, locations) {
        val completed = completedTask ?: return@remember null
        findNearbyTask(completed, tasks, locations.orEmpty())
    }

    fun finishTask(taskId: String, message: String, justCompleted: WarehouseTask? = null) {
        tasks = tasks.filterNot { it.id == taskId }
        confirmation = message
        completedTask = justCompleted
        selectedTaskId = null
        scope.launch { taskScroll.scrollTo(0) }

        if (api != null) {
            isLoading = true
            refreshKey++
        }
    }

    BackHandler(enabled = screen != WarehouseScreen.Tasks || selectedTask != null) {
        if (screen != WarehouseScreen.Tasks) {
            screen = WarehouseScreen.Tasks
        } else if (!isConfirming) {
            selectedTaskId = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 660.dp).fillMaxSize()) {
            val connection = when {
                selectedTask != null -> null
                api == null -> WarehouseConnection.Demo
                isLoading -> WarehouseConnection.Loading
                loadError != null -> WarehouseConnection.Offline
                else -> WarehouseConnection.Online
            }
            WarehouseHeader(connection, darkTheme, onOpenConnection, onToggleTheme)
            if (selectedTask == null) {
                WarehouseSegments(
                    labels = WarehouseScreen.entries.map { it.label },
                    selectedIndex = screen.ordinal,
                    onSelectionChanged = { screen = WarehouseScreen.entries[it] },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            if (screen == WarehouseScreen.Voice) {
                VoiceScreen(
                    getCellStock = { address ->
                        if (api == null) getCellStock(address) else api.getCellStock(address)
                    },
                    demoMode = api == null,
                )
            } else if (screen == WarehouseScreen.Scanners) {
                ScanningScreen(api = api, demoTasks = tasks)
            } else if (selectedTask == null) {
                TaskList(
                    tasks = tasks.filter { it.status == "open" },
                    scrollState = taskScroll,
                    confirmation = confirmation,
                    nearbyTask = nearbyTask?.takeIf { !isLoading && loadError == null },
                    isLoading = isLoading,
                    loadError = loadError,
                    onRefresh = if (api != null) ({ refreshKey++ }) else null,
                    onSelect = { task ->
                        confirmation = null
                        completedTask = null
                        selectedTaskId = task.id
                    },
                )
            } else {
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
                            finishTask(selectedTask.id, successMessage, selectedTask)
                            return@confirm
                        }

                        isConfirming = true
                        scope.launch {
                            try {
                                api.confirmTask(selectedTask.id, actualQuantity, scannedCode)
                                finishTask(selectedTask.id, successMessage, selectedTask)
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
}

@Composable
private fun TaskList(
    tasks: List<WarehouseTask>,
    scrollState: ScrollState,
    confirmation: String?,
    nearbyTask: NearbyTask?,
    isLoading: Boolean,
    loadError: String?,
    onRefresh: (() -> Unit)?,
    onSelect: (WarehouseTask) -> Unit,
) {
    WarehouseBody(scrollState) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Открытые задания", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (onRefresh != null) {
                WarehouseSecondaryButton("Обновить", onRefresh, Modifier, enabled = !isLoading)
            }
        }
        confirmation?.let { WarehouseNotice(it, WarehouseNoticeTone.Success) }
        nearbyTask?.let { next ->
            WarehousePanel {
                Text("Следующее задание рядом", style = MaterialTheme.typography.titleMedium)
                Text("${next.reason} · ${next.address}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TaskSummary(next.task, detail = false)
                WarehouseSecondaryButton("Открыть задание", onClick = { onSelect(next.task) })
            }
        }
        if (isLoading) WarehouseLoading("Загружаем задания…")
        loadError?.let { WarehouseNotice(it, WarehouseNoticeTone.Error) }
        if (!isLoading && loadError == null && tasks.isEmpty()) {
            WarehousePanel { Text("Открытых заданий нет", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        tasks.forEach { task ->
            Card(
                onClick = { onSelect(task) },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TaskSummary(task, detail = false)
                }
            }
        }
    }
}

private enum class TaskScan { Product, Location }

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
    val isPlacement = task.type == "putaway"
    val scanApi = api?.takeIf { isPlacement || task.type == "pick" }
    val placementDestination = task.toCell.takeIf { isPlacement }
    val speech = if (scanApi != null || placementDestination != null) rememberWarehouseSpeech() else null

    var quantityInput by remember(task.id) { mutableStateOf("") }
    var showError by remember(task.id) { mutableStateOf(false) }
    var scanInProgress by remember(task.id) { mutableStateOf<TaskScan?>(null) }
    var verifiedCode by remember(task.id) { mutableStateOf<String?>(null) }
    var foundItem by remember(task.id) { mutableStateOf<WarehouseItem?>(null) }
    var scanError by remember(task.id) { mutableStateOf<String?>(null) }
    var locationCheck by remember(task.id, placementDestination) { mutableStateOf<PlacementCellCheck?>(null) }
    var locationScannerError by remember(task.id, placementDestination) { mutableStateOf<String?>(null) }
    val canScan = scanInProgress == null && !isConfirming

    fun showProductError(message: String) {
        scanError = message
        speech?.speak(message)
    }

    fun scanProduct(client: WarehouseApi) {
        if (scanInProgress != null || isConfirming) return
        speech?.stop()
        verifiedCode = null
        foundItem = null
        scanError = null
        scanInProgress = TaskScan.Product
        scope.launch {
            try {
                val raw = scanWarehouseCode(context, Barcode.FORMAT_EAN_13) ?: return@launch
                val code = readProductBarcode(raw)
                if (code == null) {
                    showProductError("Считай товарный штрихкод EAN‑13.")
                    return@launch
                }

                val item = client.findItemByCode(code)
                foundItem = item
                if (item.itemId == task.itemId) {
                    verifiedCode = code
                    speech?.speak("${item.itemName}. Товар соответствует заданию.")
                } else {
                    showProductError("Этот товар отличается от товара в задании.")
                }
            } catch (_: WarehouseScanException) {
                showProductError("Не удалось запустить сканер. Попробуй ещё раз.")
            } catch (error: WarehouseHttpException) {
                val message = if (error.code == "unknown_code") {
                    "Штрихкод не найден в справочнике 1С."
                } else {
                    error.serverMessage ?: "1С отклонила поиск (${error.status})."
                }
                showProductError(message)
            } catch (_: IOException) {
                showProductError("Не удалось связаться с 1С. Повтори сканирование.")
            } catch (_: JSONException) {
                showProductError("1С вернула товар в неожиданном формате.")
            } finally {
                scanInProgress = null
            }
        }
    }

    fun scanLocation(destination: String) {
        if (scanInProgress != null || isConfirming) return
        speech?.stop()
        locationScannerError = null
        scanInProgress = TaskScan.Location
        scope.launch {
            try {
                val raw = scanWarehouseCode(context, Barcode.FORMAT_QR_CODE) ?: return@launch
                val check = checkPlacementCell(raw, destination)
                locationCheck = check
                speech?.speak(check.message(destination, spoken = true))
            } catch (_: WarehouseScanException) {
                val message = "Не удалось запустить сканер QR. Попробуй ещё раз."
                locationScannerError = message
                speech?.speak(message)
            } finally {
                scanInProgress = null
            }
        }
    }

    WarehouseBody {
        TextButton(onClick = onBack, enabled = !isConfirming) {
            Text("К списку", color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        WarehousePanel { TaskSummary(task, detail = true) }
        TaskWarehouseMap(task = task, api = api)

        if (api != null && task.type != "move" && scanApi == null) {
            WarehouseNotice("Этот тип задания пока недоступен.", WarehouseNoticeTone.Error)
            return@WarehouseBody
        }

        WarehousePanel {
            if (scanApi != null) {
                val label = if (scanInProgress == TaskScan.Product) "Проверяем товар…" else "Сканировать товар"
                val onScan = { scanProduct(scanApi) }
                if (isPlacement) {
                    WarehouseButton(label, onScan, enabled = canScan)
                } else {
                    WarehouseSecondaryButton(label, onScan, enabled = canScan)
                }
                foundItem?.let { item ->
                    Text("Найден товар: ${item.itemName} · ${item.itemId}")
                }
                verifiedCode?.let { WarehouseNotice("Товар соответствует заданию. Код: $it", WarehouseNoticeTone.Success) }
                scanError?.let { WarehouseNotice(it, WarehouseNoticeTone.Error) }
            }
            if (placementDestination != null) {
                WarehouseButton(
                    text = if (scanInProgress == TaskScan.Location) "Проверяем ячейку…" else "Сканировать QR ячейки",
                    onClick = { scanLocation(placementDestination) },
                    enabled = canScan,
                )
                locationCheck?.let { check ->
                    val tone = if (check is PlacementCellCheck.Match) {
                        WarehouseNoticeTone.Success
                    } else {
                        WarehouseNoticeTone.Error
                    }
                    WarehouseNotice(check.message(placementDestination), tone)
                }
                locationScannerError?.let { WarehouseNotice(it, WarehouseNoticeTone.Error) }
            }
            if (foundItem != null || scanError != null || locationCheck != null || locationScannerError != null) {
                speech?.notice?.let { WarehouseNotice(it) }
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
                supportingText = if (showError) { { Text("Введи целое число больше нуля") } } else null,
                shape = MaterialTheme.shapes.medium,
                colors = warehouseFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                enabled = !isConfirming,
            )

            confirmError?.let { WarehouseNotice(it, WarehouseNoticeTone.Error) }

            WarehouseButton(
                text = when {
                    isConfirming -> "Подтверждаем…"
                    demoMode -> "Подтвердить в тестовом режиме"
                    else -> "Подтвердить"
                },
                onClick = {
                    val actualQuantity = quantityInput.trim().toIntOrNull()
                    if (actualQuantity == null || actualQuantity <= 0) {
                        showError = true
                    } else {
                        onConfirm(actualQuantity, verifiedCode)
                    }
                },
                enabled = canScan && (scanApi == null || verifiedCode != null) &&
                    (locationCheck == null || locationCheck is PlacementCellCheck.Match),
            )
        }
    }
}

@Composable
private fun TaskSummary(task: WarehouseTask, detail: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WarehouseDot(when (task.type) {
            "putaway" -> WarehouseLavender
            "pick" -> WarehouseYellow
            "move" -> WarehouseGreen
            else -> MaterialTheme.colorScheme.outline
        })
        Text(
            text = task.typeLabel,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!detail) {
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Canvas(Modifier.size(12.dp)) {
                val start = Offset(size.width * 0.32f, size.height * 0.15f)
                val point = Offset(size.width * 0.68f, size.height / 2f)
                val end = Offset(start.x, size.height * 0.85f)
                drawLine(color, start, point, 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(color, point, end, 1.5.dp.toPx(), StrokeCap.Round)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(task.itemName, style = if (detail) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge)
        Text(task.itemId, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        task.fromCell?.let { TaskFact("Откуда", it, Modifier.weight(1f)) }
        task.toCell?.let { TaskFact("Куда", it, Modifier.weight(1f)) }
        TaskFact("По плану", "${task.quantity} ${task.unit}", Modifier.weight(1f))
    }
    if (detail) {
        Text("ID задания: ${task.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TaskFact(label: String, value: String, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
