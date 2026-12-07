package com.optionometer.core.probability

import com.optionometer.core.call
import com.optionometer.core.math.PriceDistribution
import com.optionometer.core.put
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProbabilityCurveTest {

    private val spot = 700.0
    private val years = 30.0 / 365.0
    private val flat = PriceDistribution(spot, 0.2, years)

    private fun strikes(from: Int, to: Int, step: Int) = (from..to step step).map { it.toDouble() }

    private fun flatChain(putStrikes: List<Double>, callStrikes: List<Double>) =
        putStrikes.map { put(it, iv = 0.2) } + callStrikes.map { call(it, iv = 0.2) }

    @Test
    fun `non-decreasing fit pools violators`() {
        fun check(expected: List<Double>, input: List<Double>) =
            assertArrayEquals(expected.toDoubleArray(), ProbabilityCurve.nonDecreasing(input).toDoubleArray(), 1e-15)
        check(listOf(0.1, 0.25, 0.25, 0.4), listOf(0.1, 0.3, 0.2, 0.4))
        check(listOf(0.4, 0.4, 0.4), listOf(0.5, 0.4, 0.3))
        check(listOf(0.1, 0.2, 0.3), listOf(0.1, 0.2, 0.3))
    }

    @Test
    fun `uses OTM puts below the price and OTM calls above it`() {
        val options = listOf(
            put(690.0, iv = 0.21), put(710.0, iv = 0.99), // ITM put ignored
            call(690.0, iv = 0.99), call(710.0, iv = 0.19), // ITM call ignored
        )
        val points = ProbabilityCurve.strikeProbabilities(options, spot, years)
        assertEquals(listOf(690.0, 710.0), points.map { it.strike })
        assertEquals(0.21, points[0].impliedVolatility)
        assertEquals(0.19, points[1].impliedVolatility)
        assertEquals(PriceDistribution(spot, 0.21, years).cdf(690.0), points[0].probabilityBelow, 1e-15)
    }

    @Test
    fun `edges are at 1 percent and mirrored around the price`() {
        val curve = ProbabilityCurve.build(flatChain(strikes(550, 695, 5), strikes(705, 850, 5)), spot, years)!!
        assertFalse(curve.usesLowExtrapolation)
        assertFalse(curve.usesHighExtrapolation)
        // Linear interpolation between $5 strikes lands within a few cents of the exact 1% price.
        assertEquals(flat.quantile(0.01), curve.lowEdge, 0.5)
        assertEquals(0.01, curve.probabilityBelow(curve.lowEdge), 1e-12)
        assertEquals(2 * spot - curve.lowEdge, curve.highEdge, 1e-9)
        assertEquals(curve.probabilityBelow(curve.highEdge), curve.maxProbability, 1e-15)
        assertTrue(curve.maxProbability in 0.95..1.0)
    }

    @Test
    fun `values are exact at strikes and linear between them`() {
        val curve = ProbabilityCurve.build(flatChain(strikes(550, 695, 5), strikes(705, 850, 5)), spot, years)!!
        assertEquals(flat.cdf(680.0), curve.probabilityBelow(680.0), 1e-15)
        val midpoint = (flat.cdf(680.0) + flat.cdf(685.0)) / 2
        assertEquals(midpoint, curve.probabilityBelow(682.5), 1e-15)
    }

    @Test
    fun `taps snap to the nearest strike`() {
        val curve = ProbabilityCurve.build(flatChain(strikes(550, 695, 5), strikes(705, 850, 5)), spot, years)!!
        val readout = curve.readout(693.0)
        assertEquals(695.0, readout.price)
        assertEquals(flat.cdf(695.0), readout.probabilityBelow, 1e-15)
        assertFalse(readout.isEstimate)
    }

    @Test
    fun `extends with the outermost IV when strikes don't reach the edges`() {
        val curve = ProbabilityCurve.build(flatChain(strikes(680, 695, 5), strikes(705, 720, 5)), spot, years)!!
        assertTrue(curve.usesLowExtrapolation)
        assertTrue(curve.usesHighExtrapolation)
        assertEquals(flat.quantile(0.01), curve.lowEdge, 1e-6)
        assertTrue(curve.isEstimate(curve.lowEdge + 1.0))
        assertTrue(curve.readout(curve.lowEdge + 1.0).isEstimate)
        // The extension joins the curve at the outermost strikes.
        assertEquals(curve.probabilityBelow(680.0), curve.probabilityBelow(679.9999), 1e-6)
        assertEquals(curve.probabilityBelow(720.0), curve.probabilityBelow(720.0001), 1e-6)
    }

    @Test
    fun `noisy IVs are smoothed so the curve never decreases`() {
        val options = listOf(put(660.0, iv = 0.30), put(665.0, iv = 0.20), put(670.0, iv = 0.35), put(690.0, iv = 0.2), call(710.0))
        val curve = ProbabilityCurve.build(options, spot, years)!!
        val values = curve.points.map { it.probabilityBelow }
        assertEquals(values.sorted(), values)
    }

    @Test
    fun `needs at least two strikes`() {
        assertNull(ProbabilityCurve.build(listOf(put(690.0)), spot, years))
    }
}
