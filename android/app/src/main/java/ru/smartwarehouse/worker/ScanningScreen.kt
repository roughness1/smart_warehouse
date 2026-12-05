package ru.smartwarehouse.worker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import java.io.IOException
import kotlinx.coroutines.launch
import org.json.JSONException
import ru.smartwarehouse.worker.ui.theme.WarehouseBody
import ru.smartwarehouse.worker.ui.theme.WarehouseBorder
import ru.smartwarehouse.worker.ui.theme.WarehouseButton
import ru.smartwarehouse.worker.ui.theme.WarehouseLoading
import ru.smartwarehouse.worker.ui.theme.WarehouseNotice
import ru.smartwarehouse.worker.ui.theme.WarehouseNoticeTone
import ru.smartwarehouse.worker.ui.theme.WarehousePanel

private enum class ScanTarget(val format: Int, val loadingMessage: String) {
    Product(Barcode.FORMAT_EAN_13, "Ищем товар…"),
    Location(Barcode.FORMAT_QR_CODE, "Загружаем остатки ячейки…"),
}

private sealed interface ScanResult {
    data class Product(val details: ProductLookupResult) : ScanResult
    data class Location(val stock: CellStock) : ScanResult
    data class Error(val message: String) : ScanResult
}

@Composable
internal fun ScanningScreen(api: WarehouseApi?, demoTasks: List<WarehouseTask>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speech = rememberWarehouseSpeech()
    var pending by remember { mutableStateOf<ScanTarget?>(null) }
    var loading by remember { mutableStateOf<ScanTarget?>(null) }
    var result by remember { mutableStateOf<ScanResult?>(null) }

    fun scan(target: ScanTarget) {
        if (pending != null) return
        speech.stop()
        pending = target
        scope.launch {
            val scanResult = try {
                val raw = scanWarehouseCode(context, target.format) ?: return@launch
                result = null
                loading = target
                when (target) {
                    ScanTarget.Product -> inspectProduct(raw, api, demoTasks)
                    ScanTarget.Location -> inspectLocation(raw, api)
                }
            } catch (_: WarehouseScanException) {
                ScanResult.Error("Не удалось запустить сканер. Попробуй ещё раз.")
            } catch (error: WarehouseHttpException) {
                ScanResult.Error(
                    if (target == ScanTarget.Product && error.code == "unknown_code") {
                        "Штрихкод не найден в справочнике 1С."
                    } else {
                        error.serverMessage ?: "1С отклонила запрос (${error.status})."
                    },
                )
            } catch (_: IOException) {
                ScanResult.Error("Не удалось связаться с 1С. Повтори сканирование.")
            } catch (_: JSONException) {
                ScanResult.Error("1С вернула данные в неожиданном формате.")
            } finally {
                loading = null
                pending = null
            }
            result = scanResult
            val spokenResult = when (scanResult) {
                is ScanResult.Product -> scanResult.details.spokenSummary(demoMode = api == null)
                is ScanResult.Location -> scanResult.stock.spokenSummary()
                is ScanResult.Error -> scanResult.message
            }
            speech.speak(spokenResult)
        }
    }

    WarehouseBody {
        Text("Сканирование", style = MaterialTheme.typography.headlineSmall)
        WarehousePanel {
            WarehouseButton(
                text = "Сканировать штрихкод",
                onClick = { scan(ScanTarget.Product) },
                enabled = pending == null,
            )
            WarehouseButton(
                text = "Сканировать QR",
                onClick = { scan(ScanTarget.Location) },
                enabled = pending == null,
            )
        }

        loading?.let { WarehouseLoading(it.loadingMessage) }
        when (val current = result) {
            is ScanResult.Product -> ProductLookupCard(current.details, demoMode = api == null)
            is ScanResult.Location -> LocationLookupCard(current.stock)
            is ScanResult.Error -> WarehouseNotice(current.message, WarehouseNoticeTone.Error)
            null -> Unit
        }
        if (result != null) speech.notice?.let { WarehouseNotice(it) }
    }
}

private suspend fun inspectProduct(raw: String, api: WarehouseApi?, demoTasks: List<WarehouseTask>): ScanResult {
    val code = readProductBarcode(raw) ?: return ScanResult.Error("Считай товарный штрихкод EAN-13.")
    val details = lookupProduct(code, api, demoTasks)
        ?: return ScanResult.Error("Штрихкод $code не найден в демоданных.")
    return ScanResult.Product(details)
}

private suspend fun inspectLocation(raw: String, api: WarehouseApi?): ScanResult {
    val address = readLocationAddress(raw) ?: return ScanResult.Error("Считай QR-код складской ячейки.")
    val stock = if (api == null) getCellStock(address) else api.getCellStock(address)
    return if (stock == null) {
        val source = if (api == null) "демоданных" else "1С"
        ScanResult.Error("Ячейка $address не найдена в $source.")
    } else {
        ScanResult.Location(stock)
    }
}

@Composable
private fun LocationLookupCard(stock: CellStock) {
    WarehousePanel {
        Text("Ячейка ${stock.address}", style = MaterialTheme.typography.titleLarge)
        if (stock.items.isEmpty()) {
            Text("Ячейка пуста", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            HorizontalDivider(color = WarehouseBorder)
            stock.items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.itemName, style = MaterialTheme.typography.titleSmall)
                        Text(item.itemId, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "${item.quantity} ${item.unit}",
                        modifier = Modifier.widthIn(max = 112.dp),
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}
