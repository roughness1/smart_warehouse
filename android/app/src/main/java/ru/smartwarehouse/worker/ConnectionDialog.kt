package ru.smartwarehouse.worker

import android.security.NetworkSecurityPolicy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
        title = { Text("Подключение") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !useServer,
                    onClick = { useServer = false },
                    label = { Text("Деморежим") },
                )
                FilterChip(
                    selected = useServer,
                    onClick = { useServer = true },
                    label = { Text("1С:Предприятие") },
                )
                if (useServer) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            urlError = null
                        },
                        label = { Text("Адрес HTTP-сервиса") },
                        placeholder = { Text("http://сервер/публикация/hs/api") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = urlError != null,
                        supportingText = if (urlError != null) { { Text(urlError.orEmpty()) } } else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Логин (если требуется)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Пароль") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = apply@{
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
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
