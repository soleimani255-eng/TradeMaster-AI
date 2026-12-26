package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskManagerTest {
    @Test
    fun buyCalculationUsesCorrectRiskAndReward() {
        val result = RiskManager.calculate(10_000.0, 1.0, 100.0, 95.0, 110.0)
        assertNotNull(result)
        result!!
        assertEquals(TradeType.BUY, result.type)
        assertEquals(100.0, result.riskAmount, 0.000001)
        assertEquals(5.0, result.riskPerUnit, 0.000001)
        assertEquals(20.0, result.quantity, 0.000001)
        assertEquals(2_000.0, result.positionValue, 0.000001)
        assertEquals(200.0, result.potentialProfit, 0.000001)
        assertEquals(2.0, result.rewardRiskRatio, 0.000001)
    }

    @Test
    fun sellCalculationRecognizesInverseStopAndTarget() {
        val result = RiskManager.calculate(10_000.0, 1.0, 100.0, 105.0, 90.0)
        assertNotNull(result)
        assertEquals(TradeType.SELL, result!!.type)
        assertEquals(2.0, result.rewardRiskRatio, 0.000001)
    }

    @Test
    fun rejectsStopAndTargetOnWrongSidesForBuy() {
        assertNull(RiskManager.calculate(10_000.0, 1.0, 100.0, 105.0, 110.0))
        assertNull(RiskManager.calculate(10_000.0, 1.0, 100.0, 95.0, 90.0))
    }

    @Test
    fun rejectsEqualEntryStopOrTarget() {
        assertNull(RiskManager.calculate(10_000.0, 1.0, 100.0, 100.0, 110.0))
        assertNull(RiskManager.calculate(10_000.0, 1.0, 100.0, 95.0, 100.0))
    }

    @Test
    fun rejectsNonPositiveCapitalAndPrices() {
        assertNull(RiskManager.calculate(0.0, 1.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(10_000.0, 1.0, 0.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(10_000.0, 1.0, 100.0, 0.0, 110.0))
    }

    @Test
    fun rejectsRiskOutsideSupportedRange() {
        assertNull(RiskManager.calculate(10_000.0, 0.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(10_000.0, 100.01, 100.0, 95.0, 110.0))
    }

    @Test
    fun rejectsNanAndInfiniteInputs() {
        assertNull(RiskManager.calculate(Double.NaN, 1.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(10_000.0, Double.POSITIVE_INFINITY, 100.0, 95.0, 110.0))
    }

    @Test
    fun rejectsOverflowingDerivedValues() {
        assertNull(RiskManager.calculate(Double.MAX_VALUE, 100.0, 100.0, 99.999999999, 110.0))
    }
}
