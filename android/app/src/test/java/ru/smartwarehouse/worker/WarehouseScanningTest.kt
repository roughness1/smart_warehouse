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
