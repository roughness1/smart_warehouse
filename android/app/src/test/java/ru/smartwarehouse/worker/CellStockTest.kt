package ru.smartwarehouse.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellStockTest {
    @Test
    fun normalizesRecognizedAddressToLatin() {
        assertEquals("A-1-1", parseCellAddress("Остатки в ячейке А один один"))
        assertEquals("A-1-1", parseCellAddress("А 1 1"))
        assertEquals("A-1-1", parseCellAddress("A-1-1"))
        assertEquals("B-2-3", parseCellAddress("Остатки в ячейке Бэ, два три."))
        assertEquals("A-12-3", parseCellAddress("A-12-3"))
    }

    @Test
    fun normalizesCompactAddressesFromSpeechRecognition() {
        assertEquals("A-1-1", parseCellAddress("остатки в ячейке а11"))
        assertEquals("A-1-1", parseCellAddress("остатки в ячейке a11"))
        assertEquals("A-1-2", parseCellAddress("А 12"))
        assertEquals("B-2-3", parseCellAddress("B23"))
    }

    @Test
    fun rejectsUnrecognizedCommands() {
        assertNull(parseCellAddress("Какая сегодня погода?"))
        assertNull(parseCellAddress("Остатки в ячейке А один"))
        assertNull(parseCellAddress("A-0-1"))
        assertNull(parseCellAddress("A01"))
        assertNull(parseCellAddress("A123"))
    }

    @Test
    fun distinguishesStockEmptyCellAndUnknownAddress() {
        val item = getCellStock("A-1-1")?.items?.single()
        assertEquals(StockItem("P0001", "Вода питьевая", 6, "шт."), item)
        assertEquals(CellStock("A-1-2", emptyList()), getCellStock("A-1-2"))
        assertNull(getCellStock("A-9-9"))
    }
}
