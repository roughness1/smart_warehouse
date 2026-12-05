package ru.smartwarehouse.worker

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONException
import ru.smartwarehouse.worker.ui.theme.WarehouseNotice
import ru.smartwarehouse.worker.ui.theme.WarehouseNoticeTone
import ru.smartwarehouse.worker.ui.theme.WarehousePanel

internal suspend fun lookupProduct(
    code: String,
    api: WarehouseApi?,
    demoTasks: List<WarehouseTask>,
): ProductLookupResult? {
    if (api == null) {
        if (code != "2000000000015") return null
        val item = WarehouseItem("P0001", "Вода питьевая")
        return ProductLookupResult(
            code,
            item,
            summarizeProductStock(getDemoWarehouseStock(), item.itemId),
            matchingProductTasks(demoTasks, item.itemId),
        )
    }

    val item = api.findItemByCode(code)
    return coroutineScope {
        val stock = async { readLookupDetails { summarizeProductStock(api.getWarehouseStock(), item.itemId) } }
        val tasks = async { readLookupDetails { matchingProductTasks(api.getTasks(), item.itemId) } }
        ProductLookupResult(code, item, stock.await(), tasks.await())
    }
}

private suspend fun <T> readLookupDetails(read: suspend () -> T): T? = try {
    read()
} catch (_: IOException) {
    null
} catch (_: JSONException) {
    null
}

internal data class ProductLookupResult(
    val code: String,
    val item: WarehouseItem,
    val stock: ProductStock?,
    val tasks: List<WarehouseTask>?,
)

internal data class ProductStock(val quantity: Long, val unit: String?)

internal fun ProductLookupResult.spokenSummary(demoMode: Boolean): String {
    val stockLabel = if (demoMode) "Тестовый остаток" else "Всего на складе"
    val stockSummary = if (stock == null) {
        "Остаток недоступен."
    } else {
        val unit = stock.unit ?: tasks?.firstOrNull()?.unit
        "$stockLabel — ${spokenProductAmount(stock.quantity, unit)}."
    }
    val taskSummary = when {
        tasks == null -> "Не удалось проверить задания."
        tasks.isEmpty() -> "Заданий по этому товару нет."
        else -> "Количество заданий — ${tasks.size}."
    }
    return "${item.itemName}. $stockSummary $taskSummary"
}

private fun spokenProductAmount(quantity: Long, unit: String?): String {
    val forms = when (unit) {
        "шт." -> Triple("штука", "штуки", "штук")
        "упак." -> Triple("упаковка", "упаковки", "упаковок")
        "бут." -> Triple("бутылка", "бутылки", "бутылок")
        else -> return if (unit.isNullOrBlank()) "$quantity" else "$quantity $unit"
    }
    val lastTwoDigits = kotlin.math.abs(quantity % 100)
    val spokenUnit = when {
        lastTwoDigits in 11L..14L -> forms.third
        lastTwoDigits % 10 == 1L -> forms.first
        lastTwoDigits % 10 in 2L..4L -> forms.second
        else -> forms.third
    }
    return "$quantity $spokenUnit"
}

internal fun summarizeProductStock(cells: List<CellStock>, itemId: String): ProductStock {
    val stocks = cells.asSequence().flatMap { it.items.asSequence() }.filter { it.itemId == itemId }.toList()
    return ProductStock(stocks.sumOf { it.quantity.toLong() }, stocks.firstOrNull()?.unit)
}

internal fun matchingProductTasks(tasks: List<WarehouseTask>, itemId: String): List<WarehouseTask> =
    tasks.filter { it.itemId == itemId }.sortedBy { it.status != "open" }

@Composable
internal fun ProductLookupCard(result: ProductLookupResult, demoMode: Boolean) {
    WarehousePanel {
        Text(result.item.itemName, style = MaterialTheme.typography.titleLarge)
        Text("${result.item.itemId} · EAN-13 ${result.code}", color = MaterialTheme.colorScheme.onSurfaceVariant)

        val stock = result.stock
        if (stock == null) {
            WarehouseNotice("Не удалось загрузить остаток из 1С.", WarehouseNoticeTone.Error)
        } else {
            val label = if (demoMode) "Тестовый остаток" else "Всего на складе"
            val unit = stock.unit ?: result.tasks?.firstOrNull()?.unit
            val amount = listOfNotNull(stock.quantity.toString(), unit).joinToString(" ")
            Text("$label: $amount", style = MaterialTheme.typography.titleMedium)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val tasks = result.tasks
        when {
            tasks == null -> WarehouseNotice("Не удалось проверить задания в 1С.", WarehouseNoticeTone.Error)
            tasks.isEmpty() -> Text("Заданий по этому товару нет")
            else -> {
                Text("Задания по товару", style = MaterialTheme.typography.titleMedium)
                tasks.forEach { task ->
                    val status = when (task.status) {
                        "open" -> "Открыто"
                        "completed" -> "Выполнено"
                        "cancelled" -> "Отменено"
                        else -> task.status
                    }
                    Text(
                        "${task.typeLabel} · $status · по плану ${task.quantity} ${task.unit}\n${task.id}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
