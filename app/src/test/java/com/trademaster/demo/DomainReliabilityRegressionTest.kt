package com.trademaster.demo

import org.junit.Assert.*
import org.junit.Test

class DomainReliabilityRegressionTest {

    @Test fun riskManagerCalculatesLongAndShortPositions() {
        val long = RiskManager.calculate(10_000.0, 1.0, 100.0, 95.0, 110.0)
        assertNotNull(long)
        assertEquals(TradeType.BUY, long!!.type)
        assertEquals(100.0, long.riskAmount, 1e-9)
        assertEquals(20.0, long.quantity, 1e-9)
        assertEquals(200.0, long.potentialProfit, 1e-9)
        assertEquals(2.0, long.rewardRiskRatio, 1e-9)

        val short = RiskManager.calculate(10_000.0, 1.0, 100.0, 105.0, 90.0)
        assertNotNull(short)
        assertEquals(TradeType.SELL, short!!.type)
        assertEquals(2.0, short.rewardRiskRatio, 1e-9)
    }

    @Test fun riskManagerRejectsInvalidAndAmbiguousInputs() {
        assertNull(RiskManager.calculate(0.0, 1.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(1000.0, 0.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(1000.0, 101.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(1000.0, 1.0, 100.0, 100.0, 110.0))
        assertNull(RiskManager.calculate(1000.0, 1.0, 100.0, 95.0, 90.0))
        assertNull(RiskManager.calculate(Double.NaN, 1.0, 100.0, 95.0, 110.0))
        assertNull(RiskManager.calculate(Double.POSITIVE_INFINITY, 1.0, 100.0, 95.0, 110.0))
    }

    @Test fun tradeMathHandlesLongAndShortProfitAndLoss() {
        assertEquals(25.0, TradeMath.profitLoss(TradeType.BUY, 100.0, 105.0, 5.0)!!, 1e-9)
        assertEquals(-25.0, TradeMath.profitLoss(TradeType.BUY, 100.0, 95.0, 5.0)!!, 1e-9)
        assertEquals(25.0, TradeMath.profitLoss(TradeType.SELL, 100.0, 95.0, 5.0)!!, 1e-9)
        assertEquals(-25.0, TradeMath.profitLoss(TradeType.SELL, 100.0, 105.0, 5.0)!!, 1e-9)
    }

    @Test fun tradeMathRejectsInvalidAndOverflowingValues() {
        assertNull(TradeMath.profitLoss(TradeType.BUY, 0.0, 100.0, 1.0))
        assertNull(TradeMath.profitLoss(TradeType.BUY, 100.0, Double.NaN, 1.0))
        assertNull(TradeMath.profitLoss(TradeType.BUY, 100.0, 110.0, Double.POSITIVE_INFINITY))
        assertNull(TradeMath.profitLoss(TradeType.BUY, 1.0, Double.MAX_VALUE, Double.MAX_VALUE))
    }

    @Test fun orderDraftValidatorAcceptsSupportedSymbols() {
        assertNull(OrderDraftValidator.validate("BTCUSDT", 0.01, 65000.0))
        assertNull(OrderDraftValidator.validate("فولاد", 100.0, 2500.0))
        assertNull(OrderDraftValidator.validate("ETH-USDT_1", 1.0, 2000.0))
    }

    @Test fun orderDraftValidatorRejectsUnsafeInputs() {
        assertNotNull(OrderDraftValidator.validate("", 1.0, 10.0))
        assertNotNull(OrderDraftValidator.validate("BTC/USDT", 1.0, 10.0))
        assertNotNull(OrderDraftValidator.validate("A".repeat(25), 1.0, 10.0))
        assertNotNull(OrderDraftValidator.validate("BTCUSDT", 0.0, 10.0))
        assertNotNull(OrderDraftValidator.validate("BTCUSDT", 1.0, -10.0))
        assertNotNull(OrderDraftValidator.validate("BTCUSDT", Double.NaN, 10.0))
        assertNotNull(OrderDraftValidator.validate("BTCUSDT", Double.MAX_VALUE, Double.MAX_VALUE))
    }

    private fun candle(
        openTime: Long = 1_000L,
        open: Double = 10.0,
        high: Double = 12.0,
        low: Double = 9.0,
        close: Double = 11.0,
        volume: Double = 100.0,
        closeTime: Long = 1_999L
    ) = MarketCandle(openTime, open, high, low, close, volume, closeTime)

    @Test fun candleRulesAcceptValidAndRejectMalformedMarketData() {
        assertTrue(MarketCandleRules.isValid(candle()))
        assertTrue(MarketCandleRules.isValid(candle(volume = 0.0)))
        assertFalse(MarketCandleRules.isValid(candle(open = Double.NaN)))
        assertFalse(MarketCandleRules.isValid(candle(high = 8.0)))
        assertFalse(MarketCandleRules.isValid(candle(low = 11.5)))
        assertFalse(MarketCandleRules.isValid(candle(volume = -1.0)))
        assertFalse(MarketCandleRules.isValid(candle(closeTime = 999L)))
        assertFalse(MarketCandleRules.isValid(candle(openTime = -1L)))
    }

    @Test fun candleRulesRequireStrictlyIncreasingTimes() {
        val first = candle(openTime = 1_000L, closeTime = 1_999L)
        val second = candle(openTime = 2_000L, closeTime = 2_999L)
        assertTrue(MarketCandleRules.isChronological(listOf(first, second)))
        assertFalse(MarketCandleRules.isChronological(listOf(second, first)))
        assertFalse(MarketCandleRules.isChronological(listOf(first, first)))
    }


    private fun iranQuote(
        insCode: String = "1234567890",
        lastPrice: Double = 101.0,
        closingPrice: Double = 100.0,
        priceChange: Double = 1.0,
        changePercent: Double = 1.0,
        volume: Long = 1_000L,
        value: Double = 100_000.0,
        tradeCount: Long = 20L
    ) = IranStockQuote(
        insCode, lastPrice, closingPrice, priceChange,
        changePercent, volume, value, tradeCount, "مجاز"
    )

    @Test fun iranStockQuoteAcceptsValidMarketValues() {
        assertTrue(isValidIranStockQuote(iranQuote()))
        assertTrue(isValidIranStockQuote(iranQuote(volume = 0L, tradeCount = 0L)))
        assertTrue(isValidIranStockQuote(iranQuote(priceChange = -2.0, changePercent = -1.5)))
    }

    @Test fun iranStockQuoteRejectsInvalidPricesAndIdentifiers() {
        assertFalse(isValidIranStockQuote(iranQuote(insCode = "ABC")))
        assertFalse(isValidIranStockQuote(iranQuote(insCode = "123")))
        assertFalse(isValidIranStockQuote(iranQuote(lastPrice = 0.0)))
        assertFalse(isValidIranStockQuote(iranQuote(closingPrice = -1.0)))
        assertFalse(isValidIranStockQuote(iranQuote(lastPrice = Double.NaN)))
        assertFalse(isValidIranStockQuote(iranQuote(priceChange = Double.POSITIVE_INFINITY)))
        assertFalse(isValidIranStockQuote(iranQuote(changePercent = Double.NaN)))
    }

    @Test fun iranStockQuoteRejectsNegativeVolumeValueAndTradeCount() {
        assertFalse(isValidIranStockQuote(iranQuote(volume = -1L)))
        assertFalse(isValidIranStockQuote(iranQuote(value = -0.01)))
        assertFalse(isValidIranStockQuote(iranQuote(value = Double.NaN)))
        assertFalse(isValidIranStockQuote(iranQuote(tradeCount = -1L)))
    }
}
