package ru.smartwarehouse.worker

import android.net.Uri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class WarehouseApi(settings: ConnectionSettings) {
    private val baseUrl = settings.baseUrl
    private val authorization = settings.username.takeIf { it.isNotEmpty() }?.let { username ->
        val credentials = "$username:${settings.password}".toByteArray(Charsets.UTF_8)
        "Basic ${Base64.getEncoder().encodeToString(credentials)}"
    }

    suspend fun getTasks(): List<WarehouseTask> =
        parseTasks(get("tasks"))

    suspend fun getCellStock(address: String): CellStock? {
        val json = try {
            get("cells/${Uri.encode(address)}/stock")
        } catch (error: WarehouseHttpException) {
            if (error.status == 404 && error.code == "cell_not_found") {
                return null
            }
            throw error
        }

        return parseCellStock(JSONObject(json))
    }

    suspend fun getWarehouseStock(): List<CellStock> {
        val cells = JSONArray(get("stock"))
        return List(cells.length()) { index -> parseCellStock(cells.getJSONObject(index)) }
    }

    suspend fun getWarehouseLocations(): List<WarehouseLocation> {
        val locations = JSONArray(get("cells"))
        return List(locations.length()) { index ->
            val location = locations.getJSONObject(index)
            WarehouseLocation(
                address = location.getString("address"),
                zone = location.getString("zone"),
                aisle = location.getInt("aisle"),
                rack = location.getInt("rack"),
                level = location.getInt("level"),
            )
        }
    }

    suspend fun findItemByCode(code: String): WarehouseItem {
        val item = JSONObject(get("items/by-code?code=${Uri.encode(code)}"))
        return WarehouseItem(
            itemId = item.getString("itemId"),
            itemName = item.getString("itemName"),
        )
    }

    suspend fun confirmTask(
        taskId: String,
        actualQuantity: Int,
        scannedCode: String? = null,
    ) {
        val body = JSONObject().put("actualQuantity", actualQuantity)
        if (scannedCode != null) {
            body.put("scannedCode", scannedCode)
        }

        val response = JSONObject(
            request("POST", "tasks/${Uri.encode(taskId)}/confirm", body),
        )

        if (response.getString("id") != taskId ||
            response.getString("status") != "completed"
        ) {
            throw org.json.JSONException("Неожиданный ответ на подтверждение задания")
        }
    }

    private suspend fun get(path: String): String = request("GET", path)

    private suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
    ): String = withContext(Dispatchers.IO) {
        val connection = URL("$baseUrl/$path").openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 5_000
            connection.readTimeout = 7_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            authorization?.let { connection.setRequestProperty("Authorization", it) }

            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { stream ->
                    stream.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }

            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBody = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText().removePrefix("\uFEFF") }

                val errorJson = errorBody?.let {
                    runCatching { JSONObject(it) }.getOrNull()
                }

                throw WarehouseHttpException(
                    status = status,
                    code = errorJson?.optString("code")?.takeIf { it.isNotBlank() },
                    serverMessage = errorJson?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: when (status) {
                            401 -> "Проверь логин и пароль 1С в настройках подключения."
                            403 -> "У пользователя 1С нет доступа к этой операции."
                            else -> null
                        },
                )
            }

            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().removePrefix("\uFEFF") }
        } finally {
            connection.disconnect()
        }
    }
}

private fun parseCellStock(cell: JSONObject): CellStock {
    val items = cell.getJSONArray("items")
    return CellStock(
        address = cell.getString("address"),
        items = List(items.length()) { index ->
            val item = items.getJSONObject(index)
            StockItem(
                itemId = item.getString("itemId"),
                itemName = item.getString("itemName"),
                quantity = item.getInt("quantity"),
                unit = item.getString("unit"),
            )
        },
    )
}

internal data class WarehouseItem(
    val itemId: String,
    val itemName: String,
)

internal class WarehouseHttpException(
    val status: Int,
    val code: String?,
    val serverMessage: String?,
) : IOException(serverMessage ?: "HTTP $status${code?.let { " ($it)" }.orEmpty()}")
