package ru.smartwarehouse.worker

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject

data class WarehouseTask(
    val id: String,
    val type: String,
    val status: String,
    val itemId: String,
    val itemName: String,
    val quantity: Int,
    val unit: String,
    val fromCell: String?,
    val toCell: String?,
) {
    val typeLabel: String
        get() = when (type) {
            "putaway" -> "Размещение"
            "move" -> "Перемещение"
            "pick" -> "Отбор"
            else -> type
        }
}

fun readDemoTasks(assets: AssetManager): List<WarehouseTask> {
    val json = assets.open("tasks.json")
        .bufferedReader(Charsets.UTF_8)
        .use { reader -> reader.readText() }

    return parseTasks(json)
}

internal fun parseTasks(json: String): List<WarehouseTask> {
    val records = JSONArray(json)

    return List(records.length()) { index ->
        val record = records.getJSONObject(index)
        WarehouseTask(
            id = record.getString("id"),
            type = record.getString("type"),
            status = record.getString("status"),
            itemId = record.getString("itemId"),
            itemName = record.getString("itemName"),
            quantity = record.getInt("quantity"),
            unit = record.getString("unit"),
            fromCell = record.readAddress("fromCell"),
            toCell = record.readAddress("toCell"),
        )
    }
}

private fun JSONObject.readAddress(field: String): String? =
    if (isNull(field)) null else getString(field)