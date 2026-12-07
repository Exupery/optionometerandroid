package com.optionometer.core.math

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Standard normal distribution functions, accurate to near double precision. */
object Normal {

    private const val SQRT_2PI = 2.5066282746310002

    fun pdf(x: Double): Double = exp(-0.5 * x * x) / SQRT_2PI

    /**
     * Cumulative distribution function, accurate to about 1e-14 relative
     * error everywhere (including far into the tails). Uses Hart's
     * double-precision rational approximation (as published by Graeme West,
     * "Better approximations to cumulative normal functions", 2005) for
     * |x| < 3, and the continued fraction for the Mills ratio beyond that,
     * where Hart's approximation loses relative accuracy.
     */
    fun cdf(x: Double): Double {
        val xAbs = abs(x)
        val tail: Double = when {
            xAbs > 38.0 -> 0.0
            xAbs < 3.0 -> {
                var num = 3.52624965998911E-02 * xAbs + 0.700383064443688
                num = num * xAbs + 6.37396220353165
                num = num * xAbs + 33.912866078383
                num = num * xAbs + 112.079291497871
                num = num * xAbs + 221.213596169931
                num = num * xAbs + 220.206867912376
                var den = 8.83883476483184E-02 * xAbs + 1.75566716318264
                den = den * xAbs + 16.064177579207
                den = den * xAbs + 86.7807322029461
                den = den * xAbs + 296.564248779674
                den = den * xAbs + 637.333633378831
                den = den * xAbs + 793.826512519948
                den = den * xAbs + 440.413735824752
                exp(-xAbs * xAbs / 2.0) * num / den
            }
            else -> {
                // Q(x) = pdf(x) / (x + 1/(x + 2/(x + 3/(x + ...)))), evaluated backwards.
                var fraction = xAbs
                for (k in CONTINUED_FRACTION_TERMS downTo 1) fraction = xAbs + k / fraction
                pdf(xAbs) / fraction
            }
        }
        return if (x > 0.0) 1.0 - tail else tail
    }

    private const val CONTINUED_FRACTION_TERMS = 80

    /**
     * Inverse CDF (quantile). Acklam's rational approximation followed by one
     * Halley refinement step, which brings it to near double precision.
     */
    fun inverseCdf(p: Double): Double {
        require(!p.isNaN()) { "p must not be NaN" }
        if (p <= 0.0) return Double.NEGATIVE_INFINITY
        if (p >= 1.0) return Double.POSITIVE_INFINITY

        val x = if (p < P_LOW) {
            val q = sqrt(-2.0 * ln(p))
            (((((C[0] * q + C[1]) * q + C[2]) * q + C[3]) * q + C[4]) * q + C[5]) /
                ((((D[0] * q + D[1]) * q + D[2]) * q + D[3]) * q + 1.0)
        } else if (p <= 1.0 - P_LOW) {
            val q = p - 0.5
            val r = q * q
            (((((A[0] * r + A[1]) * r + A[2]) * r + A[3]) * r + A[4]) * r + A[5]) * q /
                (((((B[0] * r + B[1]) * r + B[2]) * r + B[3]) * r + B[4]) * r + 1.0)
        } else {
            val q = sqrt(-2.0 * ln(1.0 - p))
            -(((((C[0] * q + C[1]) * q + C[2]) * q + C[3]) * q + C[4]) * q + C[5]) /
                ((((D[0] * q + D[1]) * q + D[2]) * q + D[3]) * q + 1.0)
        }

        // Halley step
        val e = cdf(x) - p
        val u = e * SQRT_2PI * exp(x * x / 2.0)
        return x - u / (1.0 + x * u / 2.0)
    }

    private const val P_LOW = 0.02425
    private val A = doubleArrayOf(
        -3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02,
        1.383577518672690e+02, -3.066479806614716e+01, 2.506628277459239e+00,
    )
    private val B = doubleArrayOf(
        -5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02,
        6.680131188771972e+01, -1.328068155288572e+01,
    )
    private val C = doubleArrayOf(
        -7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00,
        -2.549732539343734e+00, 4.374664141464968e+00, 2.938163982698783e+00,
    )
    private val D = doubleArrayOf(
        7.784695709041462e-03, 3.224671290700398e-01, 2.445134137142996e+00,
        3.754408661907416e+00,
    )
}
