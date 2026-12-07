package com.optionometer.core.margin

import com.optionometer.core.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MarginRulesTest {

    @Test
    fun `SPY naked put uses the 15 percent broad-based rate`() {
        // SPY at 721, 700 put bid 1.4315: 1.4315 + (0.15 * 721 - 21) = 88.5815 -> $8,858.15,
        // which is the requirement E*TRADE showed for one naked SPY put.
        val margin = MarginRules.nakedPutMarginPerContract(put(700.0, bid = 1.4315), underlyingPrice = 721.0)
        assertEquals(8858.15, margin, 1e-6)
    }

    @Test
    fun `stocks use the 20 percent rate`() {
        // 0.20 * 200 - 10 = 30, plus 2.00 premium -> $3,200
        val margin = MarginRules.nakedPutMarginPerContract(put(190.0, bid = 2.0, underlying = "AAPL"), 200.0)
        assertEquals(3200.0, margin, 1e-9)
    }

    @Test
    fun `far out-of-the-money puts fall back to 10 percent of the strike`() {
        // 0.15 * 700 - 100 = 5 < 0.10 * 600 = 60 -> (0.30 + 60) * 100
        val margin = MarginRules.nakedPutMarginPerContract(put(600.0, bid = 0.30), 700.0)
        assertEquals(6030.0, margin, 1e-9)
    }

    @Test
    fun `in-the-money puts have no out-of-the-money reduction`() {
        // 0.15 * 700 = 105 (OTM amount is 0) + 12 premium
        val margin = MarginRules.nakedPutMarginPerContract(put(710.0, bid = 12.0), 700.0)
        assertEquals(11700.0, margin, 1e-9)
    }

    @Test
    fun `symbol matching is case-insensitive`() {
        assertEquals(MarginRules.BROAD_BASED_INDEX_RATE, MarginRules.uncoveredRate("qqq"))
        assertEquals(MarginRules.EQUITY_RATE, MarginRules.uncoveredRate("TSLA"))
    }

    @Test
    fun `credit spread margin is width minus credit`() {
        // 698/699 spread for a 0.20 credit needs $80
        assertEquals(80.0, MarginRules.creditSpreadMarginPerContract(1.0, 0.20), 1e-9)
    }
}
