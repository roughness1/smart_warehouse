package ru.smartwarehouse.worker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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

private const val WAREHOUSE_API_URL = "http://25.8.56.159:8080/wms/hs/api"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val api = WAREHOUSE_API_URL.takeIf { it.isNotBlank() }?.let { WarehouseApi(it) }
        val initialTasks = if (api == null) readDemoTasks(assets) else emptyList()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WarehouseApp(initialTasks, api)
                }
            }
        }
    }
}

@Composable
private fun WarehouseApp(initialTasks: List<WarehouseTask>, api: WarehouseApi?) {
    var tasks by remember { mutableStateOf(initialTasks) }
    var selectedTaskId by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    var showVoiceScreen by rememberSaveable { mutableStateOf(false) }
    val taskScroll = rememberScrollState()

    val selectedTask = tasks.firstOrNull { it.id == selectedTaskId }

    var isLoading by remember { mutableStateOf(api != null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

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

    BackHandler(enabled = showVoiceScreen || selectedTask != null) {
        if (showVoiceScreen) {
            showVoiceScreen = false
        } else {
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
        Text(if (api == null) "Тестовые данные" else "Задания из 1С", style = MaterialTheme.typography.labelLarge)

        if (selectedTask == null) {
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
            TaskDetails(
                task = selectedTask,
                onBack = { selectedTaskId = null },
                onConfirm = { actualQuantity ->
                    tasks = tasks.map { task ->
                        if (task.id == selectedTask.id) {
                            task.copy(status = "completed")
                        } else {
                            task
                        }
                    }
                    confirmation =
                        "${selectedTask.id} подтверждено: $actualQuantity ${selectedTask.unit}"
                    selectedTaskId = null
                },
                demoMode = api == null
            )
        }
    }
}

@Composable
private fun TaskDetails(
    task: WarehouseTask,
    onBack: () -> Unit,
    onConfirm: (Int) -> Unit,
    demoMode: Boolean
) {
    var quantityInput by remember(task.id) { mutableStateOf("") }
    var showError by remember(task.id) { mutableStateOf(false) }

    TextButton(onClick = onBack) {
        Text("К списку")
    }

    Text(
        "${task.typeLabel} · ${task.id}",
        style = MaterialTheme.typography.headlineSmall,
    )
    Text(task.itemName)
    TaskAddresses(task)
    Text("По плану: ${task.quantity} ${task.unit}")

    if (!demoMode) {
        Text("Просмотр задания из 1С")
        return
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
    )

    if (showError) {
        Text(
            "Введи целое число больше нуля",
            color = MaterialTheme.colorScheme.error,
        )
    }

    Button(
        onClick = {
            val actualQuantity = quantityInput.trim().toIntOrNull()
            if (actualQuantity == null || actualQuantity <= 0) {
                showError = true
            } else {
                onConfirm(actualQuantity)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Подтвердить в тестовом режиме")
    }
}

@Composable
private fun TaskAddresses(task: WarehouseTask) {
    task.fromCell?.let { address -> Text("Откуда: $address") }
    task.toCell?.let { address -> Text("Куда: $address") }
}
