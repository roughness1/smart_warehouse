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

    @Test
    fun recommendsAnOpenTaskNearTheCompletedDestination() {
        val completed = task("move")
        val nearby = task("pick").copy(id = "nearby", fromCell = "B-1-13", toCell = null)
        val placement = task("putaway").copy(id = "placement", toCell = "B-1-15")
        val closed = nearby.copy(id = "closed", status = "completed", fromCell = "B-1-12")
        val otherZone = nearby.copy(id = "other", fromCell = "A-1-2")

        val suggestion = findNearbyTask(completed, listOf(completed, closed, otherZone, placement, nearby), demoWarehouseLocations)

        assertEquals(nearby, suggestion?.task)
        assertEquals("B-1-13", suggestion?.address)
        assertNull(findNearbyTask(completed, listOf(closed, otherZone), demoWarehouseLocations))
    }

    @Test
    fun ranksTheStartingAddressAndPrefersTheSameAisle() {
        val completed = task("pick").copy(fromCell = "A-1-5")
        val adjacentAisle = task("pick").copy(id = "aisle", fromCell = "A-2-5")
        val sameAisle = task("move").copy(id = "nearby", fromCell = "a-1-7", toCell = "B-1-10")
        val startsFarther = task("move").copy(id = "far", fromCell = "A-1-11", toCell = "A-1-5")
        val locations = demoWarehouseLocations + WarehouseLocation("A-2-5", "A", aisle = 2, rack = 5, level = 1)

        val suggestion = findNearbyTask(completed, listOf(adjacentAisle, startsFarther, sameAisle), locations)

        assertEquals(sameAisle, suggestion?.task)
        assertEquals("A-1-7", suggestion?.address)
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
