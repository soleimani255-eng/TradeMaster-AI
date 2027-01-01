package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrokerPreTradeRiskGateTest {
    private val limits = BrokerPreTradeRiskLimits(
        dailyLossLimitPercent = 2.0,
        riskPerTradePercent = 0.5,
        maxCapitalUsagePercent = 60.0,
        maxSymbolExposurePercent = 30.0,
        maxOrderValueRial = 20_000_000.0,
        maxConcurrentPositions = 4,
        maxDailyOrders = 8,
        allowedSymbols = setOf("فولاد", "فملی")
    )

    private fun snapshot(
        marketOpen: Boolean = true,
        quoteAgeMillis: Long = 1_000L,
        dailyLossRial: Double = 0.0,
        dailyOrderCount: Int = 0,
        openPositionCount: Int = 1,
        ownedQuantity: Double = 0.0,
        investedValueRial: Double = 20_000_000.0,
        symbolExposureRial: Double = 10_000_000.0,
        availableSettledCashRial: Double = 50_000_000.0
    ) = BrokerPreTradeSnapshot(
        accountEquityRial = 100_000_000.0,
        availableSettledCashRial = availableSettledCashRial,
        investedValueRial = investedValueRial,
        symbolExposureRial = symbolExposureRial,
        dailyLossRial = dailyLossRial,
        dailyOrderCount = dailyOrderCount,
        openPositionCount = openPositionCount,
        ownedQuantity = ownedQuantity,
        quoteTimestampMillis = 1_000_000L - quoteAgeMillis,
        nowMillis = 1_000_000L,
        maxQuoteAgeMillis = 60_000L,
        marketOpen = marketOpen,
        lowerPriceLimitRial = 900.0,
        upperPriceLimitRial = 1_100.0
    )

    private fun buy(
        quantity: Double = 1_000.0,
        price: Double = 1_000.0,
        stop: Double? = 950.0
    ) = BrokerOrderIntent(
        side = BrokerOrderSide.BUY,
        symbol = "فولاد",
        quantity = quantity,
        limitPriceRial = price,
        estimatedFeeRial = 10_000.0,
        lotSize = 1.0,
        stopLossPriceRial = stop
    )

    @Test fun validBuyIntentPassesDeterministicRiskChecks() {
        val result = BrokerPreTradeRiskGate.evaluate(buy(), snapshot(), limits)
        assertTrue(result.approved)
        assertEquals(BrokerOrderRiskReason.APPROVED, result.reason)
    }

    @Test fun closedMarketAndStaleQuoteFailClosed() {
        assertEquals(BrokerOrderRiskReason.MARKET_CLOSED,
            BrokerPreTradeRiskGate.evaluate(buy(), snapshot(marketOpen = false), limits).reason)
        assertEquals(BrokerOrderRiskReason.STALE_OR_INVALID_QUOTE,
            BrokerPreTradeRiskGate.evaluate(buy(), snapshot(quoteAgeMillis = 60_001L), limits).reason)
    }

    @Test fun disallowedSymbolsAndInvalidPriceBandsAreRejected() {
        val other = buy().copy(symbol = "خودرو")
        assertEquals(BrokerOrderRiskReason.SYMBOL_NOT_ALLOWED,
            BrokerPreTradeRiskGate.evaluate(other, snapshot(), limits).reason)
        assertEquals(BrokerOrderRiskReason.INVALID_ORDER,
            BrokerPreTradeRiskGate.evaluate(buy(price = 1_101.0), snapshot(), limits).reason)
    }

    @Test fun buyRequiresStopLossAndRespectsPerTradeRisk() {
        assertEquals(BrokerOrderRiskReason.INVALID_ORDER,
            BrokerPreTradeRiskGate.evaluate(buy(stop = null), snapshot(), limits).reason)
        assertEquals(BrokerOrderRiskReason.PER_TRADE_RISK_LIMIT,
            BrokerPreTradeRiskGate.evaluate(buy(quantity = 20_000.0), snapshot(), limits).reason)
    }

    @Test fun buyCannotUseUnsettledOrInsufficientCash() {
        assertEquals(BrokerOrderRiskReason.INSUFFICIENT_SETTLED_CASH,
            BrokerPreTradeRiskGate.evaluate(buy(), snapshot(availableSettledCashRial = 1.0), limits).reason)
    }

    @Test fun capitalAndSingleSymbolExposureCapsAreEnforced() {
        assertEquals(BrokerOrderRiskReason.CAPITAL_USAGE_LIMIT,
            BrokerPreTradeRiskGate.evaluate(
                buy(), snapshot(investedValueRial = 59_500_000.0), limits
            ).reason)
        assertEquals(BrokerOrderRiskReason.SYMBOL_EXPOSURE_LIMIT,
            BrokerPreTradeRiskGate.evaluate(
                buy(), snapshot(symbolExposureRial = 29_500_000.0), limits
            ).reason)
    }

    @Test fun dailyLossAndOrderCountCapsAreEnforced() {
        assertEquals(BrokerOrderRiskReason.DAILY_LOSS_LIMIT,
            BrokerPreTradeRiskGate.evaluate(buy(), snapshot(dailyLossRial = 2_000_000.0), limits).reason)
        assertEquals(BrokerOrderRiskReason.DAILY_ORDER_LIMIT,
            BrokerPreTradeRiskGate.evaluate(buy(), snapshot(dailyOrderCount = 8), limits).reason)
    }

    @Test fun positionCountAndOrderValueCapsAreEnforced() {
        assertEquals(BrokerOrderRiskReason.POSITION_COUNT_LIMIT,
            BrokerPreTradeRiskGate.evaluate(
                buy(), snapshot(openPositionCount = 4, symbolExposureRial = 0.0), limits
            ).reason)
        assertEquals(BrokerOrderRiskReason.ORDER_VALUE_LIMIT,
            BrokerPreTradeRiskGate.evaluate(
                buy(quantity = 25_000.0, stop = 999.0), snapshot(symbolExposureRial = 0.0), limits.copy(maxOrderValueRial = 10_000_000.0)
            ).reason)
    }

    @Test fun sellMayOnlyReduceExistingHoldings() {
        val sell = buy().copy(side = BrokerOrderSide.SELL, stopLossPriceRial = null)
        assertEquals(BrokerOrderRiskReason.INSUFFICIENT_HOLDINGS,
            BrokerPreTradeRiskGate.evaluate(sell, snapshot(ownedQuantity = 999.0), limits).reason)
        assertTrue(BrokerPreTradeRiskGate.evaluate(
            sell, snapshot(ownedQuantity = 1_000.0), limits
        ).approved)
    }

    @Test fun riskReducingSellIsNotBlockedByBuyOnlyCapsOrAllowlist() {
        val sell = buy().copy(side = BrokerOrderSide.SELL, symbol = "نماد قدیمی")
        val constrained = snapshot(
            dailyLossRial = 2_000_000.0,
            dailyOrderCount = 8,
            ownedQuantity = 1_000.0
        )
        assertTrue(BrokerPreTradeRiskGate.evaluate(sell, constrained, limits).approved)
    }

    @Test fun sellOrdersAlsoRespectDailyCountAndOrderValueCaps() {
        val sell = buy().copy(side = BrokerOrderSide.SELL, stopLossPriceRial = null)
        assertEquals(BrokerOrderRiskReason.DAILY_ORDER_LIMIT,
            BrokerPreTradeRiskGate.evaluate(
                sell, snapshot(ownedQuantity = 1_000.0, dailyOrderCount = 8), limits
            ).reason)
        assertEquals(BrokerOrderRiskReason.ORDER_VALUE_LIMIT,
            BrokerPreTradeRiskGate.evaluate(
                sell, snapshot(ownedQuantity = 1_000.0), limits.copy(maxOrderValueRial = 500_000.0)
            ).reason)
    }

    @Test fun sellCannotExceedOwnedQuantityEvenByFractionalTolerance() {
        val sell = buy(quantity = 1_000.000000001).copy(side = BrokerOrderSide.SELL)
        assertEquals(BrokerOrderRiskReason.INSUFFICIENT_HOLDINGS,
            BrokerPreTradeRiskGate.evaluate(
                sell, snapshot(ownedQuantity = 1_000.0), limits
            ).reason)
    }

    @Test fun malformedLimitsAndAccountSnapshotsAreRejected() {
        assertEquals(BrokerOrderRiskReason.INVALID_LIMITS,
            BrokerPreTradeRiskGate.evaluate(buy(), snapshot(), limits.copy(maxSymbolExposurePercent = 70.0)).reason)
        assertEquals(BrokerOrderRiskReason.INVALID_ACCOUNT_SNAPSHOT,
            BrokerPreTradeRiskGate.evaluate(
                buy(), snapshot().copy(accountEquityRial = Double.NaN), limits
            ).reason)
    }

    @Test fun lotSizeAndOverflowAreRejected() {
        assertEquals(BrokerOrderRiskReason.INVALID_ORDER,
            BrokerPreTradeRiskGate.evaluate(
                buy(quantity = 1_000.5).copy(lotSize = 100.0), snapshot(), limits
            ).reason)
        assertEquals(BrokerOrderRiskReason.INVALID_ORDER,
            BrokerPreTradeRiskGate.evaluate(
                buy(quantity = Double.MAX_VALUE, price = Double.MAX_VALUE), snapshot(), limits
            ).reason)
    }
}
