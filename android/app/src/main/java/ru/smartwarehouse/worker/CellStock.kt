package ru.smartwarehouse.worker

internal data class StockItem(
    val itemId: String,
    val itemName: String,
    val quantity: Int,
    val unit: String,
)

internal data class CellStock(val address: String, val items: List<StockItem>)

internal fun spokenCellAddress(address: String): String =
    address.replace('-', ' ').replace('A', 'А').replace('B', 'Б')

internal fun spokenStockQuantity(quantity: Long, unit: String?): String {
    val spokenUnit = when (unit) {
        "шт." -> "штук"
        "упак." -> "упаковок"
        "бут." -> "бутылок"
        else -> unit
    }
    return if (spokenUnit.isNullOrBlank()) "Количество — $quantity" else "Количество $spokenUnit — $quantity"
}

internal fun CellStock.spokenSummary(address: String = this.address): String {
    val spokenAddress = spokenCellAddress(address)
    if (items.isEmpty()) return "$spokenAddress. Ячейка пуста."

    val spokenItems = items.joinToString(". ") { item ->
        "${item.itemName}. ${spokenStockQuantity(item.quantity.toLong(), item.unit)}"
    }
    return "Ячейка $spokenAddress. $spokenItems"
}

private val demoCellStock = mapOf(
    "A-1-1" to listOf(StockItem("P0001", "Вода питьевая", 6, "шт.")),
    "A-1-2" to emptyList(),
)

internal fun getCellStock(address: String): CellStock? =
    demoCellStock[address]?.let { items -> CellStock(address, items) }

internal fun getDemoWarehouseStock(): List<CellStock> =
    demoCellStock.map { (address, items) -> CellStock(address, items) }

internal sealed interface CellQuery {
    data class Address(val value: String) : CellQuery
    object MissingAddress : CellQuery
    object InvalidAddress : CellQuery
    object Unrecognized : CellQuery
}

private const val CELL_ZONE = "а|a|бэ|бе|б|b"
private const val ADDRESS_SEPARATOR = """[\s,\p{Pd}]"""
private const val QUERY_SEPARATOR = """[\s,:]+"""
private val cellQueryPrefix = Regex(
    """^(?:(?:остатки|остаток)(?:$QUERY_SEPARATOR(?:в|по))?(?:${QUERY_SEPARATOR}ячейк[аеиу])?""" +
        """|(?:(?:в|по)$QUERY_SEPARATOR)?ячейк[аеиу])(?:$QUERY_SEPARATOR|$)""",
)
private val cellAddressPattern = Regex(
    """($CELL_ZONE)$ADDRESS_SEPARATOR*([а-яё]+|[0-9]+)$ADDRESS_SEPARATOR+([а-яё]+|[0-9]+)""",
)
private val compactCellAddressPattern = Regex("""($CELL_ZONE)$ADDRESS_SEPARATOR*([0-9])([0-9])""")
private val addressLikePattern = Regex(
    """^(?:(?:$CELL_ZONE)(?=$ADDRESS_SEPARATOR|[0-9]|$)|[а-яёa-z]$ADDRESS_SEPARATOR*[0-9]|[0-9]+$)""",
)

private val spokenNumbers = listOf(
    "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять",
)

internal fun parseCellQuery(phrase: String): CellQuery {
    val text = phrase.trim().trimEnd('.', '?', '!').trimEnd().lowercase()
    val prefix = cellQueryPrefix.find(text)
    val addressText = text.drop(prefix?.value?.length ?: 0)
    val address = parseCellAddress(addressText)

    return when {
        address != null -> CellQuery.Address(address)
        prefix != null && addressText.isEmpty() -> CellQuery.MissingAddress
        prefix != null || addressLikePattern.containsMatchIn(addressText) -> CellQuery.InvalidAddress
        else -> CellQuery.Unrecognized
    }
}

private fun parseCellAddress(text: String): String? {
    val match = cellAddressPattern.matchEntire(text)
        ?: compactCellAddressPattern.matchEntire(text)
        ?: return null
    val (letter, first, second) = match.destructured

    val zone = if (letter == "а" || letter == "a") "A" else "B"
    val firstNumber = parseCellNumber(first) ?: return null
    val secondNumber = parseCellNumber(second) ?: return null
    return "$zone-$firstNumber-$secondNumber"
}

private fun parseCellNumber(text: String): Int? {
    val number = text.toIntOrNull() ?: (spokenNumbers.indexOf(text) + 1)
    return number.takeIf { it > 0 }
}
