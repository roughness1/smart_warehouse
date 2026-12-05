package ru.smartwarehouse.worker

import android.net.Uri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class WarehouseApi(baseUrl: String) {
    private val baseUrl = baseUrl.trim().trimEnd('/')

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

        val cell = JSONObject(json)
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

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        val connection = URL("$baseUrl/$path").openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5_000
            connection.readTimeout = 7_000
            connection.setRequestProperty("Accept", "application/json")

            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }

                val code = body?.let {
                    runCatching { JSONObject(it).optString("code") }.getOrNull()
                }?.takeIf { it.isNotBlank() }

                throw WarehouseHttpException(status, code)
            }

            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

private class WarehouseHttpException(
    val status: Int,
    val code: String?,
) : IOException("HTTP $status${code?.let { " ($it)" }.orEmpty()}")