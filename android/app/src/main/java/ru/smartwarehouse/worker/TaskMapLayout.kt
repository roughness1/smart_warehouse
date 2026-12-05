package ru.smartwarehouse.worker

internal data class WarehouseLocation(
    val address: String,
    val zone: String,
    val aisle: Int,
    val rack: Int,
    val level: Int,
)

internal enum class TaskMapRole(val label: String) {
    Source("Откуда"), Destination("Куда"), Both("Откуда и куда"),
}

internal data class TaskMapStops(val source: String?, val destination: String?) {
    val addresses: List<String>
        get() = listOfNotNull(source, destination).distinct()

    fun roleAt(address: String): TaskMapRole? {
        val from = source.equals(address.trim(), ignoreCase = true)
        val to = destination.equals(address.trim(), ignoreCase = true)
        return when {
            from && to -> TaskMapRole.Both
            from -> TaskMapRole.Source
            to -> TaskMapRole.Destination
            else -> null
        }
    }
}

internal fun WarehouseTask.mapStops(): TaskMapStops {
    val source = fromCell?.trim()?.takeIf(String::isNotEmpty)
    val destination = toCell?.trim()?.takeIf(String::isNotEmpty)
    return when (type) {
        "putaway" -> TaskMapStops(source = null, destination = destination)
        "pick" -> TaskMapStops(source = source, destination = null)
        "move" -> TaskMapStops(source = source, destination = destination)
        else -> TaskMapStops(source = null, destination = null)
    }
}

internal data class TaskMapArea(
    val zone: String,
    val aisle: Int,
    val level: Int,
    val sections: List<List<WarehouseLocation?>>,
)

internal data class TaskMapLayout(val areas: List<TaskMapArea>, val missingAddresses: List<String>)

internal fun buildTaskMap(locations: List<WarehouseLocation>, stops: TaskMapStops): TaskMapLayout {
    val areas = locations.groupBy { Triple(it.zone, it.aisle, it.level) }
        .filterValues { cells -> cells.any { stops.roleAt(it.address) != null } }
        .map { (area, cells) ->
            val sections = cells.groupBy { (it.rack - 1) / 5 }.toSortedMap().map { (band, racks) ->
                val byRack = racks.associateBy { it.rack }
                List(5) { offset -> byRack[band * 5 + offset + 1] }
            }
            TaskMapArea(area.first, area.second, area.third, sections)
        }
        .sortedWith(compareBy(TaskMapArea::zone, TaskMapArea::aisle, TaskMapArea::level))
    val missing = stops.addresses.filter { address ->
        locations.none { it.address.trim().equals(address, ignoreCase = true) }
    }
    return TaskMapLayout(areas, missing)
}

internal val demoWarehouseLocations: List<WarehouseLocation> =
    listOf("A", "B").flatMap { zone ->
        (1..20).map { rack -> WarehouseLocation("$zone-1-$rack", zone, aisle = 1, rack = rack, level = 1) }
    }
