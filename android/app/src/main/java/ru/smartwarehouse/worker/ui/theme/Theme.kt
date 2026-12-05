package ru.smartwarehouse.worker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val WarehouseLightColors = lightColorScheme(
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

private val WarehouseDarkColors = darkColorScheme(
    primary = Color(0xFFBAB9FF),
    onPrimary = Color(0xFF262548),
    primaryContainer = Color(0xFF37345F),
    onPrimaryContainer = Color(0xFFDCD9FF),
    secondary = WarehouseYellow,
    onSecondary = Color(0xFF392D0F),
    secondaryContainer = Color(0xFF473A22),
    onSecondaryContainer = Color(0xFFFFE8A9),
    tertiary = Color(0xFF8DDEAC),
    onTertiary = Color(0xFF183B2B),
    tertiaryContainer = Color(0xFF234633),
    onTertiaryContainer = Color(0xFFACE8BF),
    background = Color(0xFF171824),
    onBackground = Color(0xFFF3F4FC),
    surface = Color(0xFF222437),
    onSurface = Color(0xFFF3F4FC),
    surfaceVariant = Color(0xFF2D3046),
    onSurfaceVariant = Color(0xFFC2C5DB),
    surfaceContainerLowest = Color(0xFF131420),
    surfaceContainerLow = Color(0xFF1E2030),
    surfaceContainer = Color(0xFF25273B),
    surfaceContainerHigh = Color(0xFF2D3046),
    surfaceContainerHighest = Color(0xFF383B54),
    surfaceDim = Color(0xFF171824),
    surfaceBright = Color(0xFF383B54),
    surfaceTint = Color.Transparent,
    inverseSurface = WarehouseSoft,
    inverseOnSurface = WarehouseInk,
    inversePrimary = WarehouseViolet,
    outline = Color(0xFF9296B5),
    outlineVariant = Color(0xFF464A63),
    error = Color(0xFFFFBCC7),
    onError = Color(0xFF551322),
    errorContainer = Color(0xFF502434),
    onErrorContainer = Color(0xFFFFD9E2),
    scrim = Color.Black,
)

private val WarehouseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun SmartWarehouseTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = warehouseColors(darkTheme),
        typography = WarehouseTypography,
        shapes = WarehouseShapes,
        content = content,
    )
}

internal fun warehouseColors(darkTheme: Boolean) =
    if (darkTheme) WarehouseDarkColors else WarehouseLightColors
