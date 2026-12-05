package ru.smartwarehouse.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WarehouseScanningTest {
    @Test
    fun verifiesPlacementQrAgainstTheDestination() {
        assertEquals(PlacementCellCheck.Match("A-1-20"), checkPlacementCell("A-1-20", "A-1-20"))
        assertEquals(PlacementCellCheck.Match("B-1-1"), checkPlacementCell(" b-1-1 ", "B-1-1"))
        assertEquals(PlacementCellCheck.DifferentCell("B-1-1"), checkPlacementCell("B-1-1", "A-1-1"))
        assertEquals(PlacementCellCheck.InvalidQr, checkPlacementCell("https://example.com/A-1-1", "A-1-1"))
        assertEquals(PlacementCellCheck.InvalidQr, checkPlacementCell("2000000000015", "A-1-1"))
    }

    @Test
    fun speaksScannedAndExpectedAddressesInTaskFeedback() {
        val destination = "A-1-12"
        val matching = checkPlacementCell("A-1-12", destination)
        val different = checkPlacementCell("B-2-3", destination)
        val invalid = checkPlacementCell("2000000000015", destination)

        assertEquals("Ячейка А 1 12 соответствует заданию.", matching.message(destination, spoken = true))
        assertEquals(
            "Считана ячейка Б 2 3. Отсканируй ячейку А 1 12 из задания.",
            different.message(destination, spoken = true),
        )
        assertEquals("Считай QR-код ячейки А 1 12.", invalid.message(destination, spoken = true))
    }

    @Test
    fun keepsProductBarcodesAsThirteenDigitStrings() {
        assertEquals("0123456789012", readProductBarcode("0123456789012"))
        assertNull(readProductBarcode("012345678901"))
        assertNull(readProductBarcode("A-1-1"))
    }

    @Test
    fun totalsOnlyTheScannedProductAcrossCells() {
        val name = "Орехи кешью 1 л"
        val cells = listOf(
            CellStock("A-1-1", listOf(StockItem("P0020", name, 4, "упак."))),
            CellStock("A-1-2", listOf(StockItem("P0020", name, 7, "упак."))),
            CellStock("B-1-1", listOf(StockItem("P0060", name, 9, "бут."))),
        )

        assertEquals(ProductStock(11L, "упак."), summarizeProductStock(cells, "P0020"))
        assertEquals(ProductStock(0L, null), summarizeProductStock(cells, "P0100"))
    }

    @Test
    fun findsTasksByProductIdAndShowsOpenTasksFirst() {
        val completed = cashewTask("T-001", "P0020", "completed")
        val otherProduct = cashewTask("T-002", "P0060", "open")
        val open = cashewTask("T-003", "P0020", "open")

        assertEquals(listOf(open, completed), matchingProductTasks(listOf(completed, otherProduct, open), "P0020"))
    }

    @Test
    fun speaksProductQuantityAndDistinguishesZeroFromAnUnavailableTotal() {
        val product = WarehouseItem("P0001", "Вода питьевая")
        val available = ProductLookupResult("2000000000015", product, ProductStock(6, "бут."), emptyList())
        val empty = available.copy(stock = ProductStock(0, null))
        val unavailable = available.copy(stock = null, tasks = null)

        assertEquals(
            "Вода питьевая. Всего на складе — 6 бутылок. Заданий по этому товару нет.",
            available.spokenSummary(demoMode = false),
        )
        assertEquals(
            "Вода питьевая. Тестовый остаток — 0. Заданий по этому товару нет.",
            empty.spokenSummary(demoMode = true),
        )
        assertEquals(
            "Вода питьевая. Остаток недоступен. Не удалось проверить задания.",
            unavailable.spokenSummary(demoMode = false),
        )
    }

    @Test
    fun usesRussianUnitFormsAfterTheNumber() {
        val product = WarehouseItem("P0001", "Вода питьевая")
        for ((quantity, amount) in listOf(1L to "1 штука", 22L to "22 штуки", 14L to "14 штук")) {
            val result = ProductLookupResult("2000000000015", product, ProductStock(quantity, "шт."), emptyList())
            assertEquals(
                "Вода питьевая. Всего на складе — $amount. Заданий по этому товару нет.",
                result.spokenSummary(demoMode = false),
            )
        }
    }

    @Test
    fun speaksCellAddressAndAllStockItems() {
        val items = listOf(StockItem("P0001", "Вода питьевая", 6, "шт."), StockItem("P0002", "Рис", 2, "упак."))
        assertEquals(
            "Ячейка Б 1 12. Вода питьевая. Количество штук — 6. Рис. Количество упаковок — 2",
            CellStock("B-1-12", items).spokenSummary(),
        )
        assertEquals("А 1 2. Ячейка пуста.", CellStock("A-1-2", emptyList()).spokenSummary())
    }

    private fun cashewTask(id: String, itemId: String, status: String) = WarehouseTask(
        id = id,
        type = "putaway",
        status = status,
        itemId = itemId,
        itemName = "Орехи кешью 1 л",
        quantity = 1,
        unit = "упак.",
        fromCell = null,
        toCell = "A-1-1",
    )
}
