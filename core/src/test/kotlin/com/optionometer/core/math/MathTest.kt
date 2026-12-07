package com.optionometer.core.math

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.exp

class NormalTest {

    // Reference values from Python's math.erfc: 0.5 * erfc(-x / sqrt(2)).
    private val cdfReference = listOf(
        -20.0 to 2.7536241186063314e-89,
        -10.0 to 7.619853024160593e-24,
        -8.0 to 6.220960574271819e-16,
        -6.36 to 1.008768746639295e-10,
        -5.0 to 2.866515718791946e-07,
        -4.0 to 3.1671241833119965e-05,
        -3.0 to 0.0013498980316300957,
        -2.0 to 0.02275013194817922,
        -2.326347874040841 to 0.010000000000000002,
        -1.96 to 0.024997895148220435,
        -1.0 to 0.15865525393145707,
        -0.5 to 0.3085375387259869,
        0.0 to 0.5,
        0.5 to 0.6914624612740131,
        1.0 to 0.8413447460685429,
        1.96 to 0.9750021048517795,
        3.0 to 0.9986501019683699,
        5.0 to 0.9999997133484281,
    )

    @Test
    fun `cdf matches reference values to near double precision`() {
        for ((x, expected) in cdfReference) {
            val actual = Normal.cdf(x)
            assertTrue(abs(actual - expected) <= 1e-13 * expected, "cdf($x) = $actual, expected $expected")
        }
    }

    @Test
    fun `cdf handles extreme inputs`() {
        assertEquals(0.0, Normal.cdf(-40.0))
        assertEquals(1.0, Normal.cdf(40.0))
    }

    // Reference values from Python's statistics.NormalDist().inv_cdf.
    private val inverseReference = listOf(
        1e-10 to -6.361340902404056,
        0.001 to -3.090232306167813,
        0.01 to -2.3263478740408408,
        0.025 to -1.9599639845400538,
        0.05 to -1.6448536269514726,
        0.3 to -0.5244005127080407,
        0.5 to 0.0,
        0.7 to 0.5244005127080407,
        0.95 to 1.6448536269514715,
        0.99 to 2.3263478740408408,
        0.999 to 3.090232306167813,
    )

    @Test
    fun `inverseCdf matches reference values`() {
        for ((p, expected) in inverseReference) {
            assertEquals(expected, Normal.inverseCdf(p), 1e-12, "inverseCdf($p)")
        }
    }

    @Test
    fun `inverseCdf edges`() {
        assertEquals(Double.NEGATIVE_INFINITY, Normal.inverseCdf(0.0))
        assertEquals(Double.POSITIVE_INFINITY, Normal.inverseCdf(1.0))
    }

    @Test
    fun `cdf and inverseCdf round trip`() {
        var p = 0.0005
        while (p < 1.0) {
            assertEquals(p, Normal.cdf(Normal.inverseCdf(p)), 1e-13)
            p += 0.0137
        }
    }
}

class PriceDistributionTest {

    private val distribution = PriceDistribution(spot = 700.0, volatility = 0.18, years = 30.0 / 365.0, rate = 0.05)

    @Test
    fun `quantile inverts cdf`() {
        for (p in listOf(0.01, 0.05, 0.25, 0.5, 0.75, 0.99)) {
            assertEquals(p, distribution.cdf(distribution.quantile(p)), 1e-12)
        }
    }

    @Test
    fun `median follows the risk-neutral drift`() {
        val years = 30.0 / 365.0
        val expectedMedian = 700.0 * exp((0.05 - 0.5 * 0.18 * 0.18) * years)
        assertEquals(expectedMedian, distribution.quantile(0.5), 1e-9)
    }

    @Test
    fun `probabilities cover the whole range`() {
        assertEquals(0.0, distribution.cdf(0.0))
        assertEquals(1.0, distribution.cdf(Double.POSITIVE_INFINITY))
        assertEquals(1.0, distribution.probabilityBetween(0.0, Double.POSITIVE_INFINITY), 1e-15)
        val split = distribution.probabilityBetween(0.0, 690.0) + distribution.probabilityBetween(690.0, Double.POSITIVE_INFINITY)
        assertEquals(1.0, split, 1e-15)
        assertEquals(0.0, distribution.probabilityBetween(700.0, 690.0))
    }

    @Test
    fun `standard deviation matches oomwin's definition`() {
        assertEquals(700.0 * 0.18 * kotlin.math.sqrt(30.0 / 365.0), distribution.standardDeviation, 1e-9)
    }

    @Test
    fun `zero volatility is a point mass at the forward price`() {
        val flat = PriceDistribution(spot = 100.0, volatility = 0.0, years = 1.0, rate = 0.0)
        assertEquals(0.0, flat.cdf(99.99))
        assertEquals(1.0, flat.cdf(100.0))
    }
}

class BlackScholesTest {

    @Test
    fun `textbook values`() {
        // S=100, K=100, T=1, sigma=20%, r=5% (reference computed with Python's math.erfc)
        assertEquals(10.450583572185565, BlackScholes.callPrice(100.0, 100.0, 1.0, 0.2, 0.05), 1e-11)
        assertEquals(5.573526022256971, BlackScholes.putPrice(100.0, 100.0, 1.0, 0.2, 0.05), 1e-11)
    }

    @Test
    fun `put-call parity`() {
        val s = 712.0
        val k = 690.0
        val t = 12.0 / 365.0
        val call = BlackScholes.callPrice(s, k, t, 0.16)
        val put = BlackScholes.putPrice(s, k, t, 0.16)
        assertEquals(s - k * exp(-RISK_FREE_RATE * t), call - put, 1e-9)
    }

    @Test
    fun `expired options are worth intrinsic value`() {
        assertEquals(10.0, BlackScholes.putPrice(90.0, 100.0, 0.0, 0.2))
        assertEquals(0.0, BlackScholes.callPrice(90.0, 100.0, 0.0, 0.2))
    }
}
