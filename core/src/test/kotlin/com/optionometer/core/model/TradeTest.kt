package com.optionometer.core.model

import com.optionometer.core.call
import com.optionometer.core.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TradeTest {

    // Bull put: buy 690 put at 1.10, sell 700 put at 2.00, $0.50/contract commission.
    private val bullPut = Trade(
        buys = listOf(put(690.0, bid = 1.05, ask = 1.10)),
        sells = listOf(put(700.0, bid = 2.00, ask = 2.05)),
        commissionPerShare = 0.005,
    )

    @Test
    fun `bull put P&L at expiration`() {
        // Above the short strike: keep the credit minus commission.
        assertEquals(0.90 - 0.01, bullPut.profitLossAtExpiration(720.0), 1e-12)
        assertEquals(0.89, bullPut.profitLossAtExpiration(700.0), 1e-12)
        // Between strikes: lose dollar for dollar.
        assertEquals(0.89 - 5.0, bullPut.profitLossAtExpiration(695.0), 1e-12)
        // Below the long strike: max loss = width - credit + commission.
        assertEquals(-(10.0 - 0.90 + 0.01), bullPut.profitLossAtExpiration(600.0), 1e-12)
    }

    @Test
    fun `matches oomwin's per-leg P&L formulas`() {
        // oomwin: putBuyPl = (strike < target) ? -cost : strike - target - cost, etc.
        val c = 0.005
        for (target in listOf(650.0, 690.0, 693.3, 700.0, 710.0)) {
            val buy = if (690.0 < target) -(1.10 + c) else 690.0 - target - (1.10 + c)
            val sell = if (700.0 < target) (2.00 - c) else -(700.0 - target) + (2.00 - c)
            assertEquals(buy + sell, bullPut.profitLossAtExpiration(target), 1e-12)
        }
    }

    @Test
    fun `calls are supported for future strategies`() {
        val longCall = Trade(listOf(call(700.0, bid = 5.0, ask = 5.2)), emptyList(), 0.0)
        assertEquals(-5.2, longCall.profitLossAtExpiration(690.0), 1e-12)
        assertEquals(4.8, longCall.profitLossAtExpiration(710.0), 1e-12)
    }

    @Test
    fun `theoretical P&L converges to expiration P&L as time runs out`() {
        for (price in listOf(650.0, 695.0, 720.0)) {
            assertEquals(bullPut.profitLossAtExpiration(price), bullPut.theoreticalProfitLoss(price, 1e-9), 1e-6)
        }
    }

    @Test
    fun `labels`() {
        assertEquals("BUY [PUT 690] - SELL [PUT 700]", bullPut.description())
        assertEquals("690/700", bullPut.strikesLabel())
        val naked = Trade(emptyList(), listOf(put(682.5)), 0.005)
        assertEquals("SELL [PUT 682.5]", naked.description())
        assertEquals("682.5", naked.strikesLabel())
        assertEquals("698", Trade.formatStrike(698.0))
        assertEquals("2.55", Trade.formatStrike(2.55))
    }

    @Test
    fun `net premium and commission`() {
        assertEquals(0.90, bullPut.netPremium, 1e-12)
        assertEquals(0.01, bullPut.totalCommission, 1e-12)
        assertEquals(listOf(690.0, 700.0), bullPut.strikes)
    }
}
