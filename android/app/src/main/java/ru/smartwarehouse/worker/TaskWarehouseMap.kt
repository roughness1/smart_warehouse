package ru.smartwarehouse.worker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import java.io.IOException
import org.json.JSONException
import ru.smartwarehouse.worker.ui.theme.WarehouseDot
import ru.smartwarehouse.worker.ui.theme.WarehouseLoading
import ru.smartwarehouse.worker.ui.theme.WarehouseNotice
import ru.smartwarehouse.worker.ui.theme.WarehouseNoticeTone
import ru.smartwarehouse.worker.ui.theme.WarehousePanel
import ru.smartwarehouse.worker.ui.theme.WarehouseSecondaryButton

@Composable
internal fun TaskWarehouseMap(task: WarehouseTask, api: WarehouseApi?) {
    val stops = task.mapStops()
    if (stops.addresses.isEmpty()) return

    var retry by remember(api) { mutableIntStateOf(0) }
    val state by produceState<TaskMapState>(TaskMapState.Loading, api, stops, retry) {
        value = TaskMapState.Loading
        value = loadTaskMap(api, stops)
    }

    WarehousePanel {
        Text("Карта склада", style = MaterialTheme.typography.titleMedium)
        when (val current = state) {
            TaskMapState.Loading -> WarehouseLoading("Загружаем схему ячеек…")
            is TaskMapState.Error -> {
                WarehouseNotice(current.message, WarehouseNoticeTone.Error)
                WarehouseSecondaryButton("Повторить загрузку карты", onClick = { retry++ })
            }
            is TaskMapState.Ready -> {
                val layout = current.layout
                if (layout.areas.isNotEmpty()) {
                    MapLegend(stops)
                    layout.areas.forEach { MapArea(it, stops) }
                }
                if (layout.missingAddresses.isNotEmpty()) {
                    WarehouseNotice("На схеме нет адресов: ${layout.missingAddresses.joinToString()}")
                }
            }
        }
    }
}

private sealed interface TaskMapState {
    data object Loading : TaskMapState
    data class Ready(val layout: TaskMapLayout) : TaskMapState
    data class Error(val message: String) : TaskMapState
}

private suspend fun loadTaskMap(api: WarehouseApi?, stops: TaskMapStops): TaskMapState = try {
    val locations = api?.getWarehouseLocations() ?: demoWarehouseLocations
    TaskMapState.Ready(buildTaskMap(locations, stops))
} catch (_: IOException) {
    TaskMapState.Error("Не удалось загрузить схему ячеек из 1С.")
} catch (_: JSONException) {
    TaskMapState.Error("1С вернула схему ячеек в неожиданном формате.")
}

@Composable
private fun MapLegend(stops: TaskMapStops) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        stops.addresses.forEach { address ->
            val role = stops.roleAt(address) ?: return@forEach
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val colors = MaterialTheme.colorScheme
                WarehouseDot(if (role == TaskMapRole.Source) colors.tertiary else colors.onPrimaryContainer)
                Text("${role.label} · $address", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun MapArea(area: TaskMapArea, stops: TaskMapStops) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Зона ${area.zone} · проход ${area.aisle} · уровень ${area.level}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 260.dp && LocalDensity.current.fontScale <= 1.3f) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                area.sections.chunked(columns).forEach { sections ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        sections.forEach { cells ->
                            Row(
                                modifier = Modifier.weight(1f)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraSmall)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                cells.forEach { cell ->
                                    if (cell == null) {
                                        Spacer(Modifier.weight(1f).heightIn(min = 26.dp))
                                    } else {
                                        MapCell(cell, stops.roleAt(cell.address), Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        if (sections.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MapCell(cell: WarehouseLocation, role: TaskMapRole?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val (background, border, foreground) = when (role) {
        TaskMapRole.Source -> Triple(colors.tertiaryContainer, colors.tertiary, colors.onTertiaryContainer)
        TaskMapRole.Destination -> Triple(colors.primaryContainer, colors.onPrimaryContainer, colors.onPrimaryContainer)
        TaskMapRole.Both -> Triple(colors.primaryContainer, colors.tertiary, colors.onPrimaryContainer)
        null -> Triple(colors.surfaceVariant, Color.Transparent, colors.onSurfaceVariant)
    }
    val label = role?.let { "${it.label}: ${cell.address}" } ?: cell.address
    val shape = MaterialTheme.shapes.extraSmall
    Box(
        modifier = modifier.heightIn(min = 26.dp)
            .background(background, shape)
            .border(1.dp, border, shape)
            .clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(cell.rack.toString(), style = MaterialTheme.typography.labelSmall, color = foreground)
    }
}
