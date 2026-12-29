package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IranBacktestMathTest {
    @Test
    fun positionSizingKeepsModeledStopLossWithinRiskBudget() {
        val cash = 100_000_000.0
        val riskPercent = 1.0
        val result = IranBacktestMath.sizePosition(
            cash = cash,
            riskPercent = riskPercent,
            entryPrice = 1_000.0,
            stopPrice = 965.0,
            buyFeeRate = 0.003712,
            sellFeeRate = 0.0088,
            slippageRatePerSide = 0.0015
        )
        assertNotNull(result)
        val sizing = result!!
        val modeledLoss = sizing.quantity * sizing.estimatedLossPerShareAtStop
        assertTrue("modeled loss must not exceed the risk budget", modeledLoss <= cash * riskPercent / 100.0)
        assertTrue(sizing.quantity > 0L)
    }

    @Test
    fun positionSizingNeverExceedsCashIncludingEntryFee() {
        val cash = 10_000.0
        val result = IranBacktestMath.sizePosition(
            cash = cash,
            riskPercent = 5.0,
            entryPrice = 9_000.0,
            stopPrice = 8_900.0,
            buyFeeRate = 0.01,
            sellFeeRate = 0.01,
            slippageRatePerSide = 0.0
        )
        assertNotNull(result)
        assertTrue(result!!.quantity * 9_000.0 * 1.01 <= cash)
    }

    @Test
    fun netProfitIncludesBothSidesFees() {
        val result = IranBacktestMath.netProfit(
            quantity = 100L,
            entryPrice = 100.0,
            exitPrice = 110.0,
            buyFeeRate = 0.01,
            sellFeeRate = 0.02
        )
        assertNotNull(result)
        assertEquals(680.0, result!!, 0.000001)
    }

    @Test
    fun losingTradeProducesNegativeNetProfit() {
        val result = IranBacktestMath.netProfit(
            quantity = 10L,
            entryPrice = 100.0,
            exitPrice = 90.0,
            buyFeeRate = 0.0,
            sellFeeRate = 0.0
        )
        assertNotNull(result)
        assertTrue(result!! < 0.0)
    }

    @Test
    fun drawdownIsMeasuredFromPeakEquity() {
        assertEquals(20.0, IranBacktestMath.drawdownPercent(100.0, 80.0)!!, 0.000001)
        assertEquals(0.0, IranBacktestMath.drawdownPercent(100.0, 110.0)!!, 0.000001)
    }

    @Test
    fun dailyRiskBudgetSubtractsDrawdownAndOpenStopRisk() {
        val remaining = IranBacktestMath.remainingDailyRiskBudget(
            startEquity = 1_000_000.0,
            currentEquity = 990_000.0,
            dailyLossLimitPercent = 2.0,
            openStopRisk = 5_000.0
        )
        assertEquals(5_000.0, remaining!!, 0.000001)
        assertEquals(0.0, IranBacktestMath.remainingDailyRiskBudget(
            1_000_000.0, 980_000.0, 2.0, 1.0
        )!!, 0.000001)
    }

    @Test
    fun openPositionStopRiskIncludesAdverseExecutionCosts() {
        val risk = IranBacktestMath.positionStopRisk(
            quantity = 100.0,
            currentPrice = 100.0,
            stopPrice = 95.0,
            sellFeeRate = 0.01,
            slippageRatePerSide = 0.01
        )
        assertNotNull(risk)
        assertEquals(490.05, risk!!, 0.000001)
        assertTrue(risk > 490.0)
    }

    @Test
    fun dailyRiskBudgetRejectsInvalidInputs() {
        assertNull(IranBacktestMath.remainingDailyRiskBudget(0.0, 100.0, 2.0, 0.0))
        assertNull(IranBacktestMath.remainingDailyRiskBudget(100.0, 100.0, 2.0, -1.0))
        assertNull(IranBacktestMath.positionStopRisk(1.0, 100.0, 95.0, Double.NaN, 0.0))
    }

    @Test
    fun aggregateDailyBudgetCapsRequestedEntryRisk() {
        assertEquals(
            0.5,
            IranBacktestMath.allowedEntryRiskPercent(1.0, 5_000.0, 1_000_000.0)!!,
            0.000001
        )
        assertEquals(
            1.0,
            IranBacktestMath.allowedEntryRiskPercent(1.0, 20_000.0, 1_000_000.0)!!,
            0.000001
        )
    }

    @Test
    fun exhaustedDailyBudgetPreventsAnyNewEntryRisk() {
        assertEquals(
            0.0,
            IranBacktestMath.allowedEntryRiskPercent(1.0, 0.0, 1_000_000.0)!!,
            0.000001
        )
        val belowMinimum = IranBacktestMath.allowedEntryRiskPercent(
            1.0, 500.0, 1_000_000.0
        )!!
        assertEquals(0.05, belowMinimum, 0.000001)
        assertNull(IranBacktestMath.sizePosition(
            cash = 1_000_000.0,
            riskPercent = belowMinimum,
            entryPrice = 1_000.0,
            stopPrice = 965.0,
            buyFeeRate = 0.003712,
            sellFeeRate = 0.0088,
            slippageRatePerSide = 0.0015
        ))
    }

    @Test
    fun entryRiskBudgetRejectsInvalidInputs() {
        assertNull(IranBacktestMath.allowedEntryRiskPercent(0.0, 1_000.0, 100_000.0))
        assertNull(IranBacktestMath.allowedEntryRiskPercent(1.0, -1.0, 100_000.0))
        assertNull(IranBacktestMath.allowedEntryRiskPercent(1.0, 1_000.0, 0.0))
        assertNull(IranBacktestMath.allowedEntryRiskPercent(Double.NaN, 1_000.0, 100_000.0))
    }

    @Test
    fun integratedDailyBudgetAndPositionSizingStayWithinRemainingLossCapacity() {
        val remaining = IranBacktestMath.remainingDailyRiskBudget(
            startEquity = 10_000_000.0,
            currentEquity = 9_940_000.0,
            dailyLossLimitPercent = 1.0,
            openStopRisk = 15_000.0
        )!!
        assertEquals(25_000.0, remaining, 0.000001)

        val allowedPercent = IranBacktestMath.allowedEntryRiskPercent(
            requestedRiskPercent = 0.8,
            remainingRiskBudget = remaining,
            currentEquity = 9_940_000.0
        )!!
        val sizing = IranBacktestMath.sizePosition(
            cash = 9_940_000.0,
            riskPercent = allowedPercent,
            entryPrice = 2_500.0,
            stopPrice = 2_400.0,
            buyFeeRate = 0.003712,
            sellFeeRate = 0.0088,
            slippageRatePerSide = 0.0015
        )
        assertNotNull(sizing)
        val modeledStopLoss = sizing!!.quantity * sizing.estimatedLossPerShareAtStop
        assertTrue("new position risk must fit remaining daily capacity", modeledStopLoss <= remaining)
    }

    @Test
    fun noPositionCanBeSizedWhenDrawdownAndOpenRiskExhaustDailyBudget() {
        val remaining = IranBacktestMath.remainingDailyRiskBudget(
            startEquity = 10_000_000.0,
            currentEquity = 9_900_000.0,
            dailyLossLimitPercent = 1.0,
            openStopRisk = 1.0
        )!!
        assertEquals(0.0, remaining, 0.000001)
        val allowedPercent = IranBacktestMath.allowedEntryRiskPercent(
            requestedRiskPercent = 1.0,
            remainingRiskBudget = remaining,
            currentEquity = 9_900_000.0
        )!!
        assertEquals(0.0, allowedPercent, 0.000001)
        assertNull(IranBacktestMath.sizePosition(
            cash = 9_900_000.0,
            riskPercent = allowedPercent,
            entryPrice = 2_500.0,
            stopPrice = 2_400.0,
            buyFeeRate = 0.003712,
            sellFeeRate = 0.0088,
            slippageRatePerSide = 0.0015
        ))
    }

    @Test
    fun invalidFinancialInputsAreRejected() {
        assertNull(IranBacktestMath.sizePosition(
            cash = 100.0,
            riskPercent = 1.0,
            entryPrice = 100.0,
            stopPrice = 101.0,
            buyFeeRate = 0.0,
            sellFeeRate = 0.0,
            slippageRatePerSide = 0.0
        ))
        assertNull(IranBacktestMath.netProfit(0L, 100.0, 110.0, 0.0, 0.0))
        assertNull(IranBacktestMath.drawdownPercent(0.0, 10.0))
    }
}
