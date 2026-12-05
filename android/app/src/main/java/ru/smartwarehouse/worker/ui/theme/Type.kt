package ru.smartwarehouse.worker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.smartwarehouse.worker.R

@OptIn(ExperimentalTextApi::class)
private val Manrope = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            resId = R.font.manrope,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
        )
    },
)

internal val WarehouseTypography = Typography(
    headlineLarge = warehouseText(32, 38, FontWeight.Bold, -0.5),
    headlineMedium = warehouseText(28, 35, FontWeight.Bold, -0.5),
    headlineSmall = warehouseText(24, 31, FontWeight.Bold, -0.35),
    titleLarge = warehouseText(21, 28, FontWeight.Bold, -0.25),
    titleMedium = warehouseText(17, 24, FontWeight.Bold),
    titleSmall = warehouseText(14, 20, FontWeight.SemiBold),
    bodyLarge = warehouseText(16, 23, FontWeight.Normal),
    bodyMedium = warehouseText(14, 21, FontWeight.Normal),
    bodySmall = warehouseText(12, 18, FontWeight.Medium),
    labelLarge = warehouseText(14, 20, FontWeight.SemiBold),
    labelMedium = warehouseText(12, 17, FontWeight.SemiBold),
    labelSmall = warehouseText(11, 16, FontWeight.Bold, 0.1),
)

private fun warehouseText(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
    tracking: Double = 0.0,
): TextStyle = TextStyle(
    fontFamily = Manrope,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp,
)
