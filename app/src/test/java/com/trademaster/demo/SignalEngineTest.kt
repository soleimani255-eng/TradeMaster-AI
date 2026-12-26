package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalEngineTest {
    @Test(expected = IllegalArgumentException::class)
    fun rejectsInsufficientPriceHistory() {
        SignalEngine.analyze(List(29) { 100.0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroOrNegativePrices() {
        SignalEngine.analyze((1..29).map { it.toDouble() } + 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonFinitePrices() {
        SignalEngine.analyze(List(29) { 100.0 } + Double.NaN)
    }

    @Test
    fun persistentUptrendProducesBuyWithOrderedRiskLevels() {
        val result = SignalEngine.analyze((1..60).map { it.toDouble() })

        assertEquals(SignalType.BUY, result.type)
        assertTrue(result.score in 1..100)
        assertEquals(60.0, result.entryPrice, 0.000001)
        assertEquals(59.1, result.stopLoss!!, 0.000001)
        assertEquals(61.8, result.takeProfit!!, 0.000001)
        assertTrue(result.stopLoss!! < result.entryPrice)
        assertTrue(result.takeProfit!! > result.entryPrice)
        assertTrue(result.reasons.isNotEmpty())
    }

    @Test
    fun persistentDowntrendProducesSellWithInverseRiskLevels() {
        val result = SignalEngine.analyze((60 downTo 1).map { it.toDouble() })

        assertEquals(SignalType.SELL, result.type)
        assertTrue(result.score in 1..100)
        assertEquals(1.0, result.entryPrice, 0.000001)
        assertEquals(1.015, result.stopLoss!!, 0.000001)
        assertEquals(0.97, result.takeProfit!!, 0.000001)
        assertTrue(result.stopLoss!! > result.entryPrice)
        assertTrue(result.takeProfit!! < result.entryPrice)
    }

    @Test
    fun flatMarketDoesNotCreateAnEntrySignal() {
        val result = SignalEngine.analyze(List(60) { 42.0 })

        assertEquals(SignalType.HOLD, result.type)
        assertNull(result.stopLoss)
        assertNull(result.takeProfit)
        assertEquals(42.0, result.entryPrice, 0.000001)
        assertTrue(result.reasons.isNotEmpty())
    }

    @Test
    fun scoreIsAlwaysBoundedToZeroThroughOneHundred() {
        val scenarios = listOf(
            (1..60).map { it.toDouble() },
            (60 downTo 1).map { it.toDouble() },
            List(60) { 42.0 },
            (1..60).map { 100.0 + kotlin.math.sin(it.toDouble()) }
        )

        scenarios.forEach { prices ->
            val result = SignalEngine.analyze(prices)
            assertTrue(result.score in 0..100)
        }
    }

    @Test
    fun indicatorValuesRemainFiniteForValidHistory() {
        val result = SignalEngine.analyze((1..60).map { (it * it).toDouble() })

        assertTrue(result.rsi.isFinite())
        assertTrue(result.macd.isFinite())
        assertTrue(result.signalLine.isFinite())
    }

    @Test
    fun returnedReasonsAreNotBlank() {
        val result = SignalEngine.analyze((1..60).map { it.toDouble() })

        assertFalse(result.reasons.isEmpty())
        assertTrue(result.reasons.all { it.isNotBlank() })
    }

    @Test
    fun signalUsesLatestPriceAsEntryPrice() {
        val prices = (1..60).map { it.toDouble() }
        val result = SignalEngine.analyze(prices)

        assertEquals(prices.last(), result.entryPrice, 0.000001)
    }
}
