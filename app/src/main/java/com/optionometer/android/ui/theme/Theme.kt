package com.optionometer.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** oomwin's color scheme (DarkTheme.cpp, ResultsTableModel.cpp and PlChartWidget.cpp). */
object OomColors {
    // Window / widget palette
    val Window = Color(0xFF1E1E1E)
    val Base = Color(0xFF252526)
    val AlternateBase = Color(0xFF2D2D30)
    val Text = Color(0xFFD4D4D4)
    val DisabledText = Color(0xFF808080)
    val Border = Color(0xFF3F3F46)
    val Hover = Color(0xFF3E3E42)
    val Accent = Color(0xFF007ACC)
    val Highlight = Color(0xFF003CCC)
    val Link = Color(0xFF2A82DA)

    // Results table value colors
    val ValuePositive = Color(0xFF4CAF50)
    val ValueNegative = Color(0xFFF44336)
    val ValueNeutral = Color(0xFFFFEB3B)

    // Charts
    val ChartBackground = Color(0xFF141414)
    val ChartGrid = Color(0xFF3C3C3C)
    val ChartZeroLine = Color(0xFF787878)
    val ChartPriceLine = Color(0xFF8C8C8C)
    val ChartLabel = Color(0xFFB4B4B4)
    val ChartPositive = Color(0xFF00FF98)
    val ChartNegative = Color(0xFFC41E3A)
    val ChartCurrentPl = Color(0xFF003CCC)
    val ChartDteHalfPl = Color(0xFFFFF468)
    val ChartBreakeven = Color(0xFFA0A0A0)
    val ChartTooltip = Color(0xDC3C3C3C)
    val ChartTooltipText = Color(0xFFDCDCDC)

    /** oomwin's green / red / yellow for positive, negative and ~zero values. */
    fun forValue(value: Double): Color = when {
        value > 0.01 -> ValuePositive
        value < -0.01 -> ValueNegative
        else -> ValueNeutral
    }
}

private val OomColorScheme = darkColorScheme(
    primary = OomColors.Accent,
    onPrimary = Color.White,
    primaryContainer = OomColors.Highlight,
    onPrimaryContainer = Color.White,
    secondary = OomColors.Link,
    onSecondary = Color.White,
    secondaryContainer = OomColors.Hover,
    onSecondaryContainer = OomColors.Text,
    tertiary = OomColors.ValueNeutral,
    background = OomColors.Window,
    onBackground = OomColors.Text,
    surface = OomColors.Window,
    onSurface = OomColors.Text,
    surfaceVariant = OomColors.AlternateBase,
    onSurfaceVariant = OomColors.Text,
    surfaceContainerLowest = OomColors.Window,
    surfaceContainerLow = OomColors.Base,
    surfaceContainer = OomColors.Base,
    surfaceContainerHigh = OomColors.AlternateBase,
    surfaceContainerHighest = OomColors.Hover,
    outline = OomColors.Border,
    outlineVariant = OomColors.Border,
    error = OomColors.ValueNegative,
    onError = Color.White,
)

@Composable
fun OptionometerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OomColorScheme, content = content)
}
