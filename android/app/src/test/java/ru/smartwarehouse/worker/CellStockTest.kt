package ru.smartwarehouse.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellStockTest {
    @Test
    fun normalizesRecognizedAddressToLatin() {
        assertAddress("A-1-1", "Остатки в ячейке А один один")
        assertAddress("A-1-1", "А 1 1")
        assertAddress("A-1-1", "A-1-1")
        assertAddress("B-2-3", "Остатки в ячейке Бэ, два три.")
        assertAddress("A-12-3", "A-12-3")
    }

    @Test
    fun normalizesCompactAddressesFromSpeechRecognition() {
        assertAddress("A-1-1", "остатки в ячейке а11")
        assertAddress("A-1-1", "остатки в ячейке a11")
        assertAddress("A-1-2", "А 12")
        assertAddress("B-2-3", "B23")
    }

    @Test
    fun acceptsQueriesWithMissingWords() {
        assertAddress("A-1-1", "остатки ячейки а11")
        assertAddress("A-1-1", "остатки а11")
        assertAddress("A-1-1", "в ячейке а11")
        assertAddress("A-1-1", "ячейка А один один")
        assertAddress("A-1-1", "а11")
    }

    @Test
    fun distinguishesMissingAndInvalidAddresses() {
        assertEquals(CellQuery.MissingAddress, parseCellQuery("Остатки в ячейке"))
        assertEquals(CellQuery.MissingAddress, parseCellQuery("Остатки"))
        assertEquals(CellQuery.InvalidAddress, parseCellQuery("Остатки в ячейке А один"))
        assertEquals(CellQuery.InvalidAddress, parseCellQuery("остатки ячейки а00"))
        assertEquals(CellQuery.InvalidAddress, parseCellQuery("A-0-1"))
        assertEquals(CellQuery.InvalidAddress, parseCellQuery("A01"))
        assertEquals(CellQuery.InvalidAddress, parseCellQuery("A123"))
        assertEquals(CellQuery.InvalidAddress, parseCellQuery("C11"))
    }

    @Test
    fun rejectsUnrecognizedCommands() {
        assertEquals(CellQuery.Unrecognized, parseCellQuery("Какая сегодня погода?"))
    }

    @Test
    fun distinguishesStockEmptyCellAndUnknownAddress() {
        val item = getCellStock("A-1-1")?.items?.single()
        assertEquals(StockItem("P0001", "Вода питьевая", 6, "шт."), item)
        assertEquals(CellStock("A-1-2", emptyList()), getCellStock("A-1-2"))
        assertAddress("A-9-9", "остатки ячейки а99")
        assertNull(getCellStock("A-9-9"))
    }

    private fun assertAddress(address: String, phrase: String) {
        assertEquals(phrase, CellQuery.Address(address), parseCellQuery(phrase))
    }
}
