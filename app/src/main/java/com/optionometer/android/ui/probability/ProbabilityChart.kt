package com.optionometer.android.ui.probability

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.chart.ReadoutLine
import com.optionometer.android.ui.chart.drawReadout
import com.optionometer.android.ui.chart.gridValues
import com.optionometer.android.ui.chart.niceInterval
import com.optionometer.android.ui.theme.OomColors
import com.optionometer.core.probability.ProbabilityCurve
import java.util.Locale
import kotlin.math.max

private val CurveColor = OomColors.Link

private data class Margins(val left: Float, val top: Float, val right: Float, val bottom: Float)

private fun margins(density: Density) = with(density) {
    Margins(left = 48.dp.toPx(), top = 10.dp.toPx(), right = 16.dp.toPx(), bottom = 24.dp.toPx())
}

/**
 * Probability (Y, %) that the underlying finishes below each price (X).
 * The current price is centered (dashed line). Tap or drag anywhere to
 * read the value at the nearest strike.
 */
@Composable
fun ProbabilityChart(curve: ProbabilityCurve, ticker: String, modifier: Modifier = Modifier) {
    var selectedPrice by rememberSaveable { mutableStateOf<Double?>(null) }
    val textMeasurer = rememberTextMeasurer()
    val xMin = curve.lowEdge
    val xMax = curve.highEdge
    val yMin = ProbabilityCurve.EDGE_PROBABILITY * 100.0
    val yMax = max(curve.maxProbability * 100.0, yMin + 1.0)

    val gestures = Modifier.pointerInput(curve) {
        awaitEachGesture {
            val m = margins(this)
            val width = size.width - m.left - m.right
            fun priceAt(x: Float) = (xMin + (x - m.left) / width * (xMax - xMin)).coerceIn(xMin, xMax)
            val down = awaitFirstDown(requireUnconsumed = false)
            selectedPrice = priceAt(down.position.x)
            down.consume()
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.pressed } ?: break
                selectedPrice = priceAt(change.position.x)
                change.consume()
            }
        }
    }

    Canvas(modifier.then(gestures)) {
        drawRect(OomColors.ChartBackground)
        val m = margins(this)
        val left = m.left
        val top = m.top
        val width = size.width - m.left - m.right
        val height = size.height - m.top - m.bottom
        if (width <= 0f || height <= 0f || xMax <= xMin) return@Canvas

        fun xAt(price: Double) = (left + (price - xMin) / (xMax - xMin) * width).toFloat()
        fun priceAt(x: Float) = xMin + (x - left) / width * (xMax - xMin)
        fun yAt(percent: Double) = (top + (yMax - percent) / (yMax - yMin) * height).toFloat()

        val xGrid = gridValues(xMin, xMax, (width / 80.dp.toPx()).toInt().coerceIn(3, 8))
        val yGrid = gridValues(yMin, yMax, 6)

        clipRect(left, top, left + width, top + height) {
            xGrid.forEach { drawLine(OomColors.ChartGrid, Offset(xAt(it), top), Offset(xAt(it), top + height), 1f) }
            yGrid.forEach { drawLine(OomColors.ChartGrid, Offset(left, yAt(it)), Offset(left + width, yAt(it)), 1f) }

            val spotX = xAt(curve.underlyingPrice)
            drawLine(
                OomColors.ChartPriceLine, Offset(spotX, top), Offset(spotX, top + height), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )

            // The curve: solid where it comes from fetched strikes, dashed where estimated.
            val solid = Path()
            val dashed = Path()
            val count = max(width.toInt(), 100)
            var previous: Offset? = null
            var previousEstimate = false
            for (i in 0..count) {
                val x = left + width * i / count
                val price = priceAt(x)
                val point = Offset(x, yAt(curve.probabilityBelow(price) * 100.0))
                val estimate = curve.isEstimate(price)
                val path = if (estimate) dashed else solid
                if (previous == null || estimate != previousEstimate) {
                    path.moveTo(previous?.x ?: point.x, previous?.y ?: point.y)
                }
                path.lineTo(point.x, point.y)
                previous = point
                previousEstimate = estimate
            }
            drawPath(solid, CurveColor, style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round))
            drawPath(
                dashed, CurveColor,
                style = Stroke(
                    width = 3.dp.toPx(), join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
                ),
            )

            selectedPrice?.let { price ->
                val readout = curve.readout(price)
                val x = xAt(readout.price)
                val y = yAt(readout.probabilityBelow * 100.0)
                drawLine(Color.White.copy(alpha = 0.6f), Offset(x, top), Offset(x, top + height), 1.dp.toPx())
                drawLine(
                    Color.White.copy(alpha = 0.35f), Offset(left, y), Offset(x, y), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                )
                drawCircle(Color.White, 6.dp.toPx(), Offset(x, y))
                drawCircle(CurveColor, 4.dp.toPx(), Offset(x, y))
            }
        }

        // Axis labels
        val labelStyle = TextStyle(color = OomColors.ChartLabel, fontSize = 11.sp)
        xGrid.forEach { price ->
            val label = if (price >= 100.0) String.format(Locale.US, "%,.0f", price) else String.format(Locale.US, "%.2f", price)
            val layout = textMeasurer.measure(label, labelStyle)
            val x = xAt(price) - layout.size.width / 2f
            if (x >= 0 && x + layout.size.width <= size.width) drawText(layout, topLeft = Offset(x, top + height + 4.dp.toPx()))
        }
        val yDecimals = if (niceInterval(yMax - yMin, 6) < 1.0) 1 else 0
        yGrid.forEach { percent ->
            val layout = textMeasurer.measure(String.format(Locale.US, "%.${yDecimals}f%%", percent), labelStyle)
            val y = yAt(percent) - layout.size.height / 2f
            if (y >= 0 && y + layout.size.height <= size.height) {
                drawText(layout, topLeft = Offset(left - 6.dp.toPx() - layout.size.width, y))
            }
        }

        val selected = selectedPrice
        if (selected == null) {
            val hint = textMeasurer.measure(
                "Tap or drag to read a price's probability",
                TextStyle(color = OomColors.DisabledText, fontSize = 12.sp),
            )
            drawText(hint, topLeft = Offset(left + 8.dp.toPx(), top + 6.dp.toPx()))
        } else {
            val readout = curve.readout(selected)
            val below = readout.probabilityBelow * 100.0
            val priceText = String.format(Locale.US, "%,.2f", readout.price)
            val lines = buildList {
                add(ReadoutLine("$ticker below $priceText: ${String.format(Locale.US, "%.2f", below)}%", bold = true))
                add(ReadoutLine("Above: ${String.format(Locale.US, "%.2f", 100.0 - below)}%"))
                if (readout.isEstimate) add(ReadoutLine("(estimated beyond the last strike)"))
            }
            drawReadout(textMeasurer, lines, xAt(readout.price), top + 8.dp.toPx(), left, left + width, fontSize = 15.sp)
        }
    }
}
