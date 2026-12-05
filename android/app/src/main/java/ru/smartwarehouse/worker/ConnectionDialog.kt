package ru.smartwarehouse.worker

import android.security.NetworkSecurityPolicy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.net.URI
import ru.smartwarehouse.worker.ui.theme.WarehouseSegments
import ru.smartwarehouse.worker.ui.theme.warehouseFieldColors

@Composable
internal fun ConnectionDialog(
    settings: ConnectionSettings,
    onDismiss: () -> Unit,
    onApply: (ConnectionSettings) -> Unit,
) {
    var useServer by remember { mutableStateOf(settings.useServer) }
    var url by remember { mutableStateOf(settings.baseUrl) }
    var username by remember { mutableStateOf(settings.username) }
    var password by remember { mutableStateOf(settings.password) }
    var urlError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Подключение") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WarehouseSegments(
                    first = "Деморежим",
                    second = "1С:Предприятие",
                    secondSelected = useServer,
                    onSelectionChanged = { useServer = it },
                )
                if (useServer) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            urlError = null
                        },
                        label = { Text("Адрес HTTP-сервиса") },
                        placeholder = { Text("https://сервер/публикация/hs/api") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = urlError != null,
                        supportingText = if (urlError != null) { { Text(urlError.orEmpty()) } } else null,
                        shape = MaterialTheme.shapes.medium,
                        colors = warehouseFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Логин (если требуется)") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        colors = warehouseFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Пароль") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = MaterialTheme.shapes.medium,
                        colors = warehouseFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = apply@{
                if (!useServer) {
                    onApply(ConnectionSettings(false, settings.baseUrl, settings.username, settings.password))
                    return@apply
                }
                val baseUrl = normalizeApiUrl(url)
                if (baseUrl == null) {
                    urlError = "Укажи полный адрес HTTP-сервиса 1С без параметров и логина."
                    return@apply
                }
                val address = URI(baseUrl)
                if (address.scheme == "http" &&
                    !NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(address.host)
                ) {
                    urlError = "Используй HTTPS или открой отладочную сборку для HTTP."
                    return@apply
                }
                onApply(ConnectionSettings(true, baseUrl, username.trim(), password))
            }) {
                Text("Применить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    )
}
