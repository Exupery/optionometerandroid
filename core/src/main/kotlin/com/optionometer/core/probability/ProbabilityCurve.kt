package com.optionometer.core.probability

import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.math.RISK_FREE_RATE
import com.optionometer.core.model.OptionContract
import com.optionometer.core.model.Side
import kotlin.math.abs

/** Probability (0..1) that the underlying finishes below [strike], from that strike's IV. */
data class StrikeProbability(
    val strike: Double,
    val probabilityBelow: Double,
    val impliedVolatility: Double,
    val side: Side,
)

/** What the chart shows for a tapped price. */
data class CurveReadout(
    val price: Double,
    val probabilityBelow: Double,
    /** True when the value comes from extrapolation beyond the outermost fetched strike. */
    val isEstimate: Boolean,
)

/**
 * Probability that the underlying finishes below each price on the
 * expiration date. Values are known at strikes and linearly interpolated
 * between them. If the strikes don't reach the chart's edges, the curve is
 * extended using the outermost strike's IV (an estimate).
 */
class ProbabilityCurve internal constructor(
    val underlyingPrice: Double,
    /** Strike points, ascending, adjusted so the probability never decreases. */
    val points: List<StrikeProbability>,
    /** Left edge of the chart: where the probability is [EDGE_PROBABILITY]. */
    val lowEdge: Double,
    /** Right edge: mirrors [lowEdge] around the underlying price. */
    val highEdge: Double,
    private val lowTail: Tail?,
    private val highTail: Tail?,
) {
    val firstStrike: Double get() = points.first().strike
    val lastStrike: Double get() = points.last().strike

    /** True if the strikes didn't reach below the left edge (more puts would help). */
    val usesLowExtrapolation: Boolean get() = lowTail != null && lowEdge < firstStrike

    /** True if the strikes didn't reach the right edge (more calls would help). */
    val usesHighExtrapolation: Boolean get() = highTail != null && highEdge > lastStrike

    /** Top of the chart's Y axis: the probability at the right edge, at most 100%. */
    val maxProbability: Double get() = probabilityBelow(highEdge).coerceAtMost(1.0)

    fun isEstimate(price: Double): Boolean =
        (price < firstStrike && lowTail != null) || (price > lastStrike && highTail != null)

    fun probabilityBelow(price: Double): Double {
        if (price <= firstStrike) {
            return lowTail?.probabilityBelow(price) ?: points.first().probabilityBelow
        }
        if (price >= lastStrike) {
            return highTail?.probabilityBelow(price) ?: points.last().probabilityBelow
        }
        var hi = points.indexOfFirst { it.strike >= price }
        if (hi <= 0) hi = 1
        val a = points[hi - 1]
        val b = points[hi]
        val t = (price - a.strike) / (b.strike - a.strike)
        return a.probabilityBelow + t * (b.probabilityBelow - a.probabilityBelow)
    }

    /**
     * The value to show for a tap at [price]: the nearest strike's value, or
     * an estimate at [price] itself when it lies in an extrapolated region.
     */
    fun readout(price: Double): CurveReadout {
        val clamped = price.coerceIn(lowEdge, highEdge)
        if (isEstimate(clamped)) return CurveReadout(clamped, probabilityBelow(clamped), isEstimate = true)
        val nearest = points
            .filter { it.strike in lowEdge..highEdge }
            .minByOrNull { abs(it.strike - clamped) }
            ?: points.minBy { abs(it.strike - clamped) }
        return CurveReadout(nearest.strike, nearest.probabilityBelow, isEstimate = false)
    }

    /** Extrapolation beyond the outermost strike: lognormal CDF at that strike's IV, shifted to join the curve. */
    internal class Tail(private val distribution: PriceDistribution, private val offset: Double) {
        fun probabilityBelow(price: Double): Double = (distribution.cdf(price) + offset).coerceIn(0.0, 1.0)

        /** Price where this tail reaches [p]. */
        fun priceAt(p: Double): Double = distribution.quantile((p - offset).coerceIn(1e-9, 1.0 - 1e-9))
    }

    companion object {
        /** The chart's left edge is where the probability drops to 1%. */
        const val EDGE_PROBABILITY = 0.01

        /**
         * Builds the curve from out-of-the-money options: puts below the
         * underlying price and calls above it (their quotes, and so their IVs,
         * are more reliable than in-the-money options). Returns null if there
         * aren't at least two usable strikes.
         */
        fun build(
            options: List<OptionContract>,
            underlyingPrice: Double,
            years: Double,
            rate: Double = RISK_FREE_RATE,
        ): ProbabilityCurve? {
            val raw = strikeProbabilities(options, underlyingPrice, years, rate)
            if (raw.size < 2) return null
            val adjusted = nonDecreasing(raw.map { it.probabilityBelow })
            val points = raw.mapIndexed { i, point -> point.copy(probabilityBelow = adjusted[i]) }

            fun tailFor(point: StrikeProbability, rawPoint: StrikeProbability): Tail {
                val distribution = PriceDistribution(underlyingPrice, point.impliedVolatility, years, rate)
                return Tail(distribution, offset = point.probabilityBelow - rawPoint.probabilityBelow)
            }

            val first = points.first()
            val lowTail: Tail?
            val lowEdge: Double
            if (first.probabilityBelow <= EDGE_PROBABILITY) {
                lowTail = null
                val i = points.indexOfFirst { it.probabilityBelow >= EDGE_PROBABILITY }
                lowEdge = when {
                    i < 0 -> first.strike
                    i == 0 -> first.strike
                    else -> {
                        val a = points[i - 1]
                        val b = points[i]
                        a.strike + (EDGE_PROBABILITY - a.probabilityBelow) *
                            (b.strike - a.strike) / (b.probabilityBelow - a.probabilityBelow)
                    }
                }
            } else {
                lowTail = tailFor(first, raw.first())
                lowEdge = lowTail.priceAt(EDGE_PROBABILITY).coerceAtMost(first.strike)
            }

            val highEdge = 2.0 * underlyingPrice - lowEdge
            val highTail = if (highEdge > points.last().strike) tailFor(points.last(), raw.last()) else null
            return ProbabilityCurve(underlyingPrice, points, lowEdge, highEdge, lowTail, highTail)
        }

        /** Raw per-strike probabilities from OTM puts (below the price) and OTM calls (above it). */
        fun strikeProbabilities(
            options: List<OptionContract>,
            underlyingPrice: Double,
            years: Double,
            rate: Double = RISK_FREE_RATE,
        ): List<StrikeProbability> = options
            .asSequence()
            .filter { it.impliedVolatility > 0.0 && it.strike > 0.0 }
            .filter {
                (it.side == Side.PUT && it.strike < underlyingPrice) ||
                    (it.side == Side.CALL && it.strike > underlyingPrice)
            }
            .distinctBy { it.strike }
            .sortedBy { it.strike }
            .map {
                val distribution = PriceDistribution(underlyingPrice, it.impliedVolatility, years, rate)
                StrikeProbability(it.strike, distribution.cdf(it.strike), it.impliedVolatility, it.side)
            }
            .toList()

        /**
         * Least-squares non-decreasing fit (pool adjacent violators). A
         * probability of finishing below a price can't fall as the price rises,
         * so noisy IVs that break that are smoothed out.
         */
        fun nonDecreasing(values: List<Double>): List<Double> {
            val means = ArrayList<Double>(values.size)
            val counts = ArrayList<Int>(values.size)
            for (value in values) {
                means += value
                counts += 1
                while (means.size > 1 && means[means.size - 2] > means[means.size - 1]) {
                    val count = counts[counts.size - 2] + counts[counts.size - 1]
                    val mean = (means[means.size - 2] * counts[counts.size - 2] +
                        means[means.size - 1] * counts[counts.size - 1]) / count
                    means.removeAt(means.size - 1)
                    counts.removeAt(counts.size - 1)
                    means[means.size - 1] = mean
                    counts[counts.size - 1] = count
                }
            }
            return means.indices.flatMap { i -> List(counts[i]) { means[i] } }
        }
    }
}
