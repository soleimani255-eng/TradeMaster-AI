package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TechnicalIndicatorsTest {
    @Test
    fun rsiReturnsEmptyForEmptyInput() {
        assertTrue(TechnicalIndicators.calculateRsi(emptyList()).isEmpty())
    }

    @Test
    fun rsiReturnsNeutralValuesWhenHistoryIsTooShort() {
        assertEquals(listOf(50.0, 50.0, 50.0), TechnicalIndicators.calculateRsi(listOf(10.0, 11.0, 12.0), 14))
    }

    @Test
    fun rsiReachesOneHundredForUninterruptedGains() {
        val values = (1..20).map { it.toDouble() }
        val rsi = TechnicalIndicators.calculateRsi(values, 14)
        assertEquals(20, rsi.size)
        assertEquals(100.0, rsi[14], 0.000001)
        assertEquals(100.0, rsi.last(), 0.000001)
    }

    @Test
    fun rsiReachesZeroForUninterruptedLosses() {
        val values = (20 downTo 1).map { it.toDouble() }
        val rsi = TechnicalIndicators.calculateRsi(values, 14)
        assertEquals(0.0, rsi[14], 0.000001)
        assertEquals(0.0, rsi.last(), 0.000001)
    }

    @Test
    fun rsiReturnsFiftyForFlatMarket() {
        val rsi = TechnicalIndicators.calculateRsi(List(20) { 42.0 }, 14)
        assertEquals(50.0, rsi[14], 0.000001)
        assertEquals(50.0, rsi.last(), 0.000001)
    }

    @Test
    fun rsiRemainsWithinZeroAndOneHundredForMixedPrices() {
        val values = listOf(10.0, 11.0, 10.5, 12.0, 11.2, 13.0, 12.4, 12.8, 11.9, 13.5, 14.0, 13.2, 15.0, 14.4, 15.5, 16.0, 15.2)
        val rsi = TechnicalIndicators.calculateRsi(values, 5)
        assertTrue(rsi.all { it.isFinite() && it in 0.0..100.0 })
    }

    @Test
    fun macdReturnsTwoEmptySeriesForEmptyInput() {
        val result = TechnicalIndicators.calculateMacd(emptyList())
        assertTrue(result.first.isEmpty())
        assertTrue(result.second.isEmpty())
    }

    @Test
    fun macdPreservesInputLengthAndIsZeroForFlatPrices() {
        val values = List(40) { 25.0 }
        val result = TechnicalIndicators.calculateMacd(values)
        assertEquals(values.size, result.first.size)
        assertEquals(values.size, result.second.size)
        assertTrue(result.first.all { kotlin.math.abs(it) < 0.000001 })
        assertTrue(result.second.all { kotlin.math.abs(it) < 0.000001 })
    }

    @Test
    fun macdRespondsPositivelyToPersistentUptrend() {
        val values = (1..60).map { it.toDouble() }
        val result = TechnicalIndicators.calculateMacd(values)
        assertTrue(result.first.last() > 0.0)
        assertTrue(result.second.last() > 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun macdRejectsInvalidPeriodOrdering() {
        TechnicalIndicators.calculateMacd(listOf(1.0, 2.0), fastPeriod = 26, slowPeriod = 12)
    }
}
