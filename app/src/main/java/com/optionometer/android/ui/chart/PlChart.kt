package com.optionometer.android.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.common.Formatters
import com.optionometer.android.ui.theme.OomColors
import com.optionometer.core.market.MarketTime
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.model.Trade
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Initial view is ±10% of the price; panning stops at ±30%; zoom spans 2%–60% (oomwin's limits). */
private const val INITIAL_HALF_WIDTH = 0.10
private const val PAN_LIMIT = 0.30
private const val MIN_VIEW_WIDTH = 0.02
private const val MAX_VIEW_WIDTH = 0.60

/** The DTE/2 line is hidden for trades this close to expiration. */
const val MIN_DTE_FOR_HALF_LINE = 3

/**
 * oomwin's P/L chart: P/L at expiration (green/red, shaded), theoretical P/L
 * now (blue) and halfway to expiration (yellow), current price (dashed) and
 * breakevens (dots). Drag one finger to read values, pinch to zoom, drag two
 * fingers to pan, double-tap to reset.
 */
@Composable
fun PlChart(
    trade: Trade,
    contracts: Int,
    ticker: String,
    underlyingPrice: Double,
    /** Distribution used for the probability readout. */
    distribution: PriceDistribution,
    /** Years until expiration when the data was fetched. */
    years: Double,
    dteDays: Int,
    modifier: Modifier = Modifier,
) {
    val multiplier = contracts * 100.0
    var viewLeft by rememberSaveable { mutableDoubleStateOf(underlyingPrice * (1 - INITIAL_HALF_WIDTH)) }
    var viewRight by rememberSaveable { mutableDoubleStateOf(underlyingPrice * (1 + INITIAL_HALF_WIDTH)) }
    var crosshairPrice by rememberSaveable { mutableStateOf<Double?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val showCurrent = years > MarketTime.MIN_YEARS
    val showHalf = dteDays >= MIN_DTE_FOR_HALF_LINE
    val halfYears = years / 2.0
    val halfLabel = "${(years * 365.0 / 2.0).roundToInt()} DTE P/L"

    fun clampView(left: Double, width: Double) {
        val minPrice = underlyingPrice * (1 - PAN_LIMIT)
        val maxPrice = underlyingPrice * (1 + PAN_LIMIT)
        var l = left
        if (l < minPrice) l = minPrice
        if (l + width > maxPrice) l = maxPrice - width
        if (l < minPrice) l = minPrice
        viewLeft = l
        viewRight = l + width
    }

    val gestures = Modifier.pointerInput(underlyingPrice) {
        var lastTapTime = 0L
        var lastTapPosition = Offset.Zero
        awaitEachGesture {
            val margins = chartMargins(this)
            val chartWidth = size.width - margins.left - margins.right
            fun priceAtX(x: Float) = viewLeft + (x - margins.left) / chartWidth * (viewRight - viewLeft)

            val down = awaitFirstDown(requireUnconsumed = false)
            var multiTouch = false
            var moved = false
            crosshairPrice = priceAtX(down.position.x)
            var lastUptime = down.uptimeMillis
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                event.changes.forEach { lastUptime = max(lastUptime, it.uptimeMillis) }
                if (pressed.isEmpty()) break
                if (pressed.size >= 2) {
                    multiTouch = true
                    crosshairPrice = null
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    val centroid = event.calculateCentroid(useCurrent = true)
                    val width = viewRight - viewLeft
                    val newWidth = (width / zoom).coerceIn(underlyingPrice * MIN_VIEW_WIDTH, underlyingPrice * MAX_VIEW_WIDTH)
                    val ratio = ((centroid.x - margins.left) / chartWidth).toDouble().coerceIn(0.0, 1.0)
                    val anchor = viewLeft + ratio * width
                    val left = anchor - ratio * newWidth - pan.x / chartWidth * newWidth
                    clampView(left, newWidth)
                    event.changes.forEach { it.consume() }
                } else if (!multiTouch) {
                    val change = pressed.first()
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    crosshairPrice = priceAtX(change.position.x)
                    change.consume()
                }
            }
            if (!multiTouch && !moved) {
                val isDoubleTap = down.uptimeMillis - lastTapTime < viewConfiguration.doubleTapTimeoutMillis &&
                    (down.position - lastTapPosition).getDistance() < 48.dp.toPx()
                if (isDoubleTap) {
                    clampView(underlyingPrice * (1 - INITIAL_HALF_WIDTH), underlyingPrice * 2 * INITIAL_HALF_WIDTH)
                    crosshairPrice = null
                    lastTapTime = 0L
                } else {
                    lastTapTime = lastUptime
                    lastTapPosition = down.position
                }
            }
        }
    }

    Canvas(modifier.then(gestures)) {
        drawRect(OomColors.ChartBackground)
        val margins = chartMargins(this)
        val left = margins.left
        val top = margins.top
        val width = size.width - margins.left - margins.right
        val height = size.height - margins.top - margins.bottom
        if (width <= 0f || height <= 0f || viewRight <= viewLeft) return@Canvas

        fun priceAt(x: Float) = viewLeft + (x - left) / width * (viewRight - viewLeft)
        fun xAt(price: Double) = (left + (price - viewLeft) / (viewRight - viewLeft) * width).toFloat()

        // Sample every line across the visible range (one point per pixel).
        val count = max(width.toInt(), 100)
        val xs = FloatArray(count + 1) { i -> left + width * i / count }
        val expiration = DoubleArray(count + 1) { trade.profitLossAtExpiration(priceAt(xs[it])) * multiplier }
        val current = if (showCurrent) DoubleArray(count + 1) { trade.theoreticalProfitLoss(priceAt(xs[it]), years) * multiplier } else null
        val half = if (showHalf) DoubleArray(count + 1) { trade.theoreticalProfitLoss(priceAt(xs[it]), halfYears) * multiplier } else null

        var yMin = 0.0
        var yMax = 0.0
        for (series in listOfNotNull(expiration, current, half)) {
            for (v in series) {
                if (v < yMin) yMin = v
                if (v > yMax) yMax = v
            }
        }
        var yRange = yMax - yMin
        if (yRange < 0.01) yRange = 1.0
        yMin -= yRange * 0.1
        yMax += yRange * 0.1
        fun yAt(pl: Double) = (top + (yMax - pl) / (yMax - yMin) * height).toFloat()
        val zeroY = yAt(0.0)

        val xGrid = gridValues(viewLeft, viewRight, (width / 80.dp.toPx()).toInt().coerceIn(3, 8))
        val yGrid = gridValues(yMin, yMax, 6)

        clipRect(left, top, left + width, top + height) {
            for (price in xGrid) {
                val x = xAt(price)
                drawLine(OomColors.ChartGrid, Offset(x, top), Offset(x, top + height), 1f)
            }
            for (pl in yGrid) {
                val y = yAt(pl)
                if (pl == 0.0) {
                    drawLine(OomColors.ChartZeroLine, Offset(left, y), Offset(left + width, y), 2.dp.toPx())
                } else {
                    drawLine(OomColors.ChartGrid, Offset(left, y), Offset(left + width, y), 1f)
                }
            }

            drawShading(xs, expiration, ::yAt, zeroY)

            val priceX = xAt(underlyingPrice)
            drawLine(
                OomColors.ChartPriceLine, Offset(priceX, top), Offset(priceX, top + height), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )

            current?.let { drawSeries(xs, it, ::yAt, OomColors.ChartCurrentPl.copy(alpha = 0.5f), 2.dp.toPx()) }
            half?.let { drawSeries(xs, it, ::yAt, OomColors.ChartDteHalfPl.copy(alpha = 0.3f), 2.dp.toPx()) }
            drawExpirationLine(xs, expiration, ::yAt, zeroY)

            // Breakeven dots where the expiration P/L crosses zero.
            for (i in 1..count) {
                val a = expiration[i - 1]
                val b = expiration[i]
                if ((a >= 0) != (b >= 0) && a != b) {
                    val t = (a / (a - b)).toFloat()
                    drawCircle(OomColors.ChartBreakeven, 5.dp.toPx(), Offset(xs[i - 1] + t * (xs[i] - xs[i - 1]), zeroY))
                }
            }

            crosshairPrice?.let { price ->
                val x = xAt(price)
                drawLine(Color.White.copy(alpha = 0.5f), Offset(x, top), Offset(x, top + height), 1.dp.toPx())
            }
        }

        // Axis labels
        val labelStyle = TextStyle(color = OomColors.ChartLabel, fontSize = 11.sp)
        for (price in xGrid) {
            val label = if (price >= 100.0) String.format(Locale.US, "%,.0f", price) else String.format(Locale.US, "%.2f", price)
            val layout = textMeasurer.measure(label, labelStyle)
            val x = xAt(price) - layout.size.width / 2f
            if (x >= 0 && x + layout.size.width <= size.width) {
                drawText(layout, topLeft = Offset(x, top + height + 4.dp.toPx()))
            }
        }
        for (pl in yGrid) {
            val color = when {
                pl > 0.01 -> OomColors.ChartPositive
                pl < -0.01 -> OomColors.ChartNegative
                else -> OomColors.ChartLabel
            }
            val layout = textMeasurer.measure(Formatters.chartNumber(pl), labelStyle.copy(color = color))
            val y = yAt(pl) - layout.size.height / 2f
            if (y >= 0 && y + layout.size.height <= size.height) {
                drawText(layout, topLeft = Offset(left - 6.dp.toPx() - layout.size.width, y))
            }
        }

        crosshairPrice?.takeIf { it in viewLeft..viewRight }?.let { price ->
            val expirationPl = trade.profitLossAtExpiration(price) * multiplier
            val probabilityBelow = distribution.cdf(price) * 100.0
            val lines = buildList {
                add(ReadoutLine("$ticker: ${String.format(Locale.US, "%,.2f", price)}"))
                add(
                    ReadoutLine(
                        "Exp P/L: ${Formatters.wholeNumber(expirationPl.roundToInt())}",
                        dot = if (expirationPl >= 0) OomColors.ChartPositive else OomColors.ChartNegative,
                        bold = true,
                    ),
                )
                if (showHalf) {
                    val pl = trade.theoreticalProfitLoss(price, halfYears) * multiplier
                    add(ReadoutLine("$halfLabel: ${Formatters.wholeNumber(pl.roundToInt())}", dot = OomColors.ChartDteHalfPl))
                }
                if (showCurrent) {
                    val pl = trade.theoreticalProfitLoss(price, years) * multiplier
                    add(ReadoutLine("Cur P/L: ${Formatters.wholeNumber(pl.roundToInt())}", dot = OomColors.ChartCurrentPl))
                }
                add(
                    ReadoutLine(
                        "← ${String.format(Locale.US, "%.1f", probabilityBelow)}%  ·  " +
                            "${String.format(Locale.US, "%.1f", 100.0 - probabilityBelow)}% →",
                    ),
                )
            }
            drawReadout(textMeasurer, lines, xAt(price), top + 8.dp.toPx(), left, left + width)
        }
    }
}

private data class ChartMargins(val left: Float, val top: Float, val right: Float, val bottom: Float)

private fun chartMargins(density: androidx.compose.ui.unit.Density) = with(density) {
    ChartMargins(left = 60.dp.toPx(), top = 10.dp.toPx(), right = 12.dp.toPx(), bottom = 24.dp.toPx())
}

private fun DrawScope.drawSeries(xs: FloatArray, values: DoubleArray, yAt: (Double) -> Float, color: Color, strokeWidth: Float) {
    val path = Path()
    path.moveTo(xs[0], yAt(values[0]))
    for (i in 1 until xs.size) path.lineTo(xs[i], yAt(values[i]))
    drawPath(path, color, style = Stroke(width = strokeWidth, join = StrokeJoin.Round))
}

/** Expiration P/L: green above zero, red below, split exactly at the zero crossings. */
private fun DrawScope.drawExpirationLine(xs: FloatArray, values: DoubleArray, yAt: (Double) -> Float, zeroY: Float) {
    val positive = Path()
    val negative = Path()
    var currentPositive = values[0] >= 0
    (if (currentPositive) positive else negative).moveTo(xs[0], yAt(values[0]))
    for (i in 1 until xs.size) {
        val a = values[i - 1]
        val b = values[i]
        val isPositive = b >= 0
        if (isPositive != currentPositive && a != b) {
            val t = (a / (a - b)).toFloat()
            val crossX = xs[i - 1] + t * (xs[i] - xs[i - 1])
            (if (currentPositive) positive else negative).lineTo(crossX, zeroY)
            currentPositive = isPositive
            (if (currentPositive) positive else negative).moveTo(crossX, zeroY)
        }
        (if (currentPositive) positive else negative).lineTo(xs[i], yAt(b))
    }
    val stroke = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
    drawPath(positive, OomColors.ChartPositive, style = stroke)
    drawPath(negative, OomColors.ChartNegative, style = stroke)
}

/** Translucent fill between the expiration P/L and zero (green above, red below). */
private fun DrawScope.drawShading(xs: FloatArray, values: DoubleArray, yAt: (Double) -> Float, zeroY: Float) {
    val positive = Path()
    val negative = Path()
    var state = 0 // 1 = in positive region, -1 = in negative region
    for (i in xs.indices) {
        val x = xs[i]
        val v = values[i]
        val y = yAt(v)
        if (v >= 0) {
            if (state != 1) {
                if (state == -1) negative.lineTo(x, zeroY)
                positive.moveTo(x, zeroY)
                state = 1
            }
            positive.lineTo(x, y)
        } else {
            if (state != -1) {
                if (state == 1) positive.lineTo(x, zeroY)
                negative.moveTo(x, zeroY)
                state = -1
            }
            negative.lineTo(x, y)
        }
    }
    if (state == 1) positive.lineTo(xs.last(), zeroY)
    if (state == -1) negative.lineTo(xs.last(), zeroY)
    drawPath(positive, OomColors.ChartPositive.copy(alpha = 30f / 255f))
    drawPath(negative, OomColors.ChartNegative.copy(alpha = 30f / 255f))
}
