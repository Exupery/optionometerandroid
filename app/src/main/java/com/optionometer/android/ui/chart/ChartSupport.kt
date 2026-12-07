package com.optionometer.android.ui.chart

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.theme.OomColors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** oomwin's "nice" grid spacing: 1, 2, 5 or 10 × a power of ten, giving roughly [targetTicks] lines. */
fun niceInterval(range: Double, targetTicks: Int): Double {
    if (range <= 0.0 || targetTicks <= 0) return 1.0
    val rough = range / targetTicks
    val magnitude = 10.0.pow(floor(log10(rough)))
    val residual = rough / magnitude
    val nice = when {
        residual <= 1.5 -> 1.0
        residual <= 3.0 -> 2.0
        residual <= 7.0 -> 5.0
        else -> 10.0
    }
    return nice * magnitude
}

/** Grid values from [min] to [max] at a nice spacing. */
fun gridValues(min: Double, max: Double, targetTicks: Int): List<Double> {
    val interval = niceInterval(max - min, targetTicks)
    val start = ceil(min / interval) * interval
    val values = mutableListOf<Double>()
    var value = start
    while (value <= max + interval * 1e-9 && values.size < 200) {
        values += if (kotlin.math.abs(value) < interval * 1e-9) 0.0 else value
        value += interval
    }
    return values
}

/** One line of a chart readout box, with an optional colored dot. */
data class ReadoutLine(val text: String, val dot: Color? = null, val bold: Boolean = false)

/**
 * Draws oomwin's tooltip box (dark rounded box, light text, colored dots)
 * beside [anchorX], kept inside [bounds].
 */
fun DrawScope.drawReadout(
    textMeasurer: TextMeasurer,
    lines: List<ReadoutLine>,
    anchorX: Float,
    top: Float,
    boundsLeft: Float,
    boundsRight: Float,
    fontSize: TextUnit = 13.sp,
) {
    val padding = 8.dp.toPx()
    val dotRadius = 4.dp.toPx()
    val dotSpace = dotRadius * 2 + 6.dp.toPx()
    val layouts = lines.map { line ->
        textMeasurer.measure(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = if (line.bold) FontWeight.Bold else FontWeight.Normal)) { append(line.text) }
            },
            style = TextStyle(color = OomColors.ChartTooltipText, fontSize = fontSize),
        )
    }
    val lineHeight = layouts.maxOf { it.size.height }.toFloat() + 2.dp.toPx()
    val width = lines.indices.maxOf { i -> layouts[i].size.width + if (lines[i].dot != null) dotSpace else 0f } + padding * 2
    val height = lineHeight * lines.size + padding * 2 - 2.dp.toPx()
    val gap = 16.dp.toPx()
    var left = anchorX + gap
    if (left + width > boundsRight) left = anchorX - gap - width
    left = left.coerceIn(boundsLeft, (boundsRight - width).coerceAtLeast(boundsLeft))

    drawRoundRect(OomColors.ChartTooltip, Offset(left, top), Size(width, height), CornerRadius(4.dp.toPx()))
    lines.forEachIndexed { i, line ->
        var x = left + padding
        val y = top + padding + i * lineHeight
        if (line.dot != null) {
            drawCircle(line.dot, dotRadius, Offset(x + dotRadius, y + layouts[i].size.height / 2f))
            x += dotSpace
        }
        drawText(layouts[i], topLeft = Offset(x, y))
    }
}

/** oomwin's chart window title bar: ticker and price on the left, trade on the right. */
@Composable
fun ChartTitleBar(left: String, right: String, onBack: () -> Unit, stacked: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = OomColors.Text)
        }
        if (stacked) {
            Column(Modifier.weight(1f)) {
                Text(left, color = OomColors.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                Text(right, color = OomColors.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text(left, color = OomColors.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(right, color = OomColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
