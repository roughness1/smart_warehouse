package ru.smartwarehouse.worker

internal data class StockItem(
    val itemId: String,
    val itemName: String,
    val quantity: Int,
    val unit: String,
)

internal data class CellStock(val address: String, val items: List<StockItem>)

private val demoCellStock = mapOf(
    "A-1-1" to listOf(StockItem("P0001", "Вода питьевая", 6, "шт.")),
    "A-1-2" to emptyList(),
)

internal fun getCellStock(address: String): CellStock? =
    demoCellStock[address]?.let { items -> CellStock(address, items) }

private const val CELL_ADDRESS_START = """(?:остатки\s+в\s+ячейке\s+)?(а|a|бэ|бе|б|b)[\s,\p{Pd}]*"""
private val cellAddressPattern = Regex(
    """$CELL_ADDRESS_START([а-яё]+|[0-9]+)[\s,\p{Pd}]+([а-яё]+|[0-9]+)""",
)
private val compactCellAddressPattern = Regex("""$CELL_ADDRESS_START([0-9])([0-9])""")

private val spokenNumbers = listOf(
    "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять",
)

internal fun parseCellAddress(phrase: String): String? {
    val text = phrase.trim().trimEnd('.', '?', '!').trimEnd().lowercase()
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
