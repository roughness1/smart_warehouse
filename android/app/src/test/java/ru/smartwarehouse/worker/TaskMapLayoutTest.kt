package ru.smartwarehouse.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskMapLayoutTest {
    @Test
    fun highlightsOnlyTheAddressesRequiredByTheOperation() {
        val placement = task("putaway").mapStops()
        assertNull(placement.roleAt("A-1-2"))
        assertEquals(TaskMapRole.Destination, placement.roleAt("B-1-12"))

        val pick = task("pick").mapStops()
        assertEquals(TaskMapRole.Source, pick.roleAt("A-1-2"))
        assertNull(pick.roleAt("B-1-12"))

        val move = task("move").mapStops()
        assertEquals(TaskMapRole.Source, move.roleAt("a-1-2"))
        assertEquals(TaskMapRole.Destination, move.roleAt("B-1-12"))
    }

    @Test
    fun includesBothZonesForAMoveAndOnlyTheDestinationZoneForPlacement() {
        val movement = buildTaskMap(demoWarehouseLocations, task("move").mapStops())
        assertEquals(listOf("A", "B"), movement.areas.map { it.zone })
        assertEquals(emptyList<String>(), movement.missingAddresses)

        val placement = buildTaskMap(demoWarehouseLocations, task("putaway").mapStops())
        val area = placement.areas.single()
        assertEquals("B", area.zone)
        assertEquals(listOf(11, 12, 13, 14, 15), area.sections[2].map { it?.rack })
    }

    @Test
    fun leavesRackGapsAndReportsMissingAddresses() {
        val locations = listOf(
            WarehouseLocation("A-1-4", "A", aisle = 1, rack = 4, level = 1),
            WarehouseLocation("A-1-2", "A", aisle = 1, rack = 2, level = 1),
        )
        val map = buildTaskMap(locations, task("move").mapStops())

        assertEquals(listOf(null, 2, null, 4, null), map.areas.single().sections.single().map { it?.rack })
        assertEquals(listOf("B-1-12"), map.missingAddresses)
    }

    private fun task(type: String) = WarehouseTask(
        id = "T-001",
        type = type,
        status = "open",
        itemId = "P0001",
        itemName = "Вода питьевая",
        quantity = 1,
        unit = "шт.",
        fromCell = "A-1-2",
        toCell = "B-1-12",
    )
}
