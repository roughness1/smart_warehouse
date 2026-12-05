package ru.smartwarehouse.worker

import android.content.Context
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun scanWarehouseCode(context: Context, format: Int): String? =
    suspendCancellableCoroutine { continuation ->
        val task = try {
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(format).build()
            GmsBarcodeScanning.getClient(context, options).startScan()
        } catch (error: RuntimeException) {
            continuation.resumeWithException(WarehouseScanException(error))
            return@suspendCancellableCoroutine
        }
        task.addOnCompleteListener { scan ->
            when {
                scan.isCanceled -> continuation.resume(null)
                scan.isSuccessful -> continuation.resume(scan.result?.rawValue.orEmpty())
                else -> continuation.resumeWithException(WarehouseScanException(scan.exception))
            }
        }
    }

internal class WarehouseScanException(cause: Throwable?) : Exception(cause)

internal fun readProductBarcode(raw: String): String? =
    raw.takeIf { code -> code.length == 13 && code.all { it in '0'..'9' } }

internal sealed interface PlacementCellCheck {
    data class Match(val address: String) : PlacementCellCheck
    data class DifferentCell(val address: String) : PlacementCellCheck
    data object InvalidQr : PlacementCellCheck
}

internal fun PlacementCellCheck.message(destination: String, spoken: Boolean = false): String {
    fun formatAddress(address: String) = if (spoken) spokenCellAddress(address) else address

    return when (this) {
        is PlacementCellCheck.Match -> "Ячейка ${formatAddress(address)} соответствует заданию."
        is PlacementCellCheck.DifferentCell ->
            "Считана ячейка ${formatAddress(address)}. Отсканируй ячейку ${formatAddress(destination)} из задания."
        PlacementCellCheck.InvalidQr -> "Считай QR-код ячейки ${formatAddress(destination)}."
    }
}

private val locationQrPattern = Regex("[A-Z]-[1-9][0-9]*-[1-9][0-9]*")

internal fun readLocationAddress(raw: String): String? =
    raw.trim().uppercase(Locale.ROOT).takeIf(locationQrPattern::matches)

internal fun checkPlacementCell(raw: String, destination: String): PlacementCellCheck {
    val scanned = readLocationAddress(raw) ?: return PlacementCellCheck.InvalidQr
    return if (scanned == readLocationAddress(destination)) {
        PlacementCellCheck.Match(scanned)
    } else {
        PlacementCellCheck.DifferentCell(scanned)
    }
}
