package ru.smartwarehouse.worker

import kotlin.math.abs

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

internal data class NearbyTask(val task: WarehouseTask, val address: String, val reason: String)

internal fun findNearbyTask(
    completed: WarehouseTask,
    tasks: List<WarehouseTask>,
    locations: List<WarehouseLocation>,
): NearbyTask? {
    val byAddress = locations.associateBy { it.address.trim().uppercase() }
    val stops = completed.mapStops()
    val completedAddress = stops.destination ?: stops.source ?: return null
    val origin = byAddress[completedAddress.uppercase()] ?: return null

    val (task, start) = tasks.asSequence()
        .filter { it.status == "open" && it.id != completed.id }
        .mapNotNull { task ->
            val nextStops = task.mapStops()
            val address = nextStops.source ?: nextStops.destination ?: return@mapNotNull null
            byAddress[address.uppercase()]?.takeIf { it.zone == origin.zone }?.let { task to it }
        }
        .minWithOrNull(compareBy(
            { (_, cell) -> abs(cell.aisle - origin.aisle) },
            { (_, cell) -> abs(cell.rack - origin.rack) },
            { (_, cell) -> abs(cell.level - origin.level) },
        )) ?: return null

    val reason = when {
        start.address == origin.address -> "В этой же ячейке"
        start.aisle == origin.aisle && abs(start.rack - origin.rack) == 1 -> "Тот же проход, соседний стеллаж"
        start.aisle == origin.aisle -> "Тот же проход"
        abs(start.aisle - origin.aisle) == 1 -> "Соседний проход"
        else -> "В той же зоне"
    }
    return NearbyTask(task, start.address, reason)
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
