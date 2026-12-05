package ru.smartwarehouse.worker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val WarehouseColors = lightColorScheme(
    primary = WarehouseLavender,
    onPrimary = WarehouseInk,
    primaryContainer = WarehouseLavenderLight,
    onPrimaryContainer = WarehouseViolet,
    secondary = WarehouseYellow,
    onSecondary = WarehouseInk,
    secondaryContainer = WarehouseYellowLight,
    onSecondaryContainer = WarehouseInk,
    tertiary = WarehouseGreenInk,
    onTertiary = Color.White,
    tertiaryContainer = WarehouseGreenLight,
    onTertiaryContainer = WarehouseGreenInk,
    background = WarehouseBackground,
    onBackground = WarehouseInk,
    surface = Color.White,
    onSurface = WarehouseInk,
    surfaceVariant = WarehouseSoft,
    onSurfaceVariant = WarehouseMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = WarehouseBackground,
    surfaceContainer = WarehouseSoft,
    surfaceContainerHigh = WarehouseSoft,
    surfaceContainerHighest = WarehouseBorder,
    surfaceTint = Color.Transparent,
    outline = Color(0xFF999DB5),
    outlineVariant = WarehouseBorder,
    error = WarehouseRedInk,
    onError = Color.White,
    errorContainer = WarehouseRedLight,
    onErrorContainer = WarehouseRedInk,
    scrim = WarehouseInk,
)

private val WarehouseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun SmartWarehouseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WarehouseColors,
        typography = WarehouseTypography,
        shapes = WarehouseShapes,
        content = content,
    )
}
