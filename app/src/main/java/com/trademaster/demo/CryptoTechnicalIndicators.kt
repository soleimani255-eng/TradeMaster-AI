package com.trademaster.demo

import kotlin.math.abs
import kotlin.math.sqrt

data class CryptoTechnicalSnapshot(
    val ema20: Double,
    val ema50: Double,
    val atr: Double,
    val atrPercent: Double,
    val adx: Double,
    val plusDi: Double,
    val minusDi: Double,
    val bollingerMiddle: Double,
    val bollingerUpper: Double,
    val bollingerLower: Double,
    val support: Double,
    val resistance: Double
) {
    val directionalBias: TimeframeDirection
        get() = when {
            adx >= 18.0 && plusDi > minusDi -> TimeframeDirection.BULLISH
            adx >= 18.0 && minusDi > plusDi -> TimeframeDirection.BEARISH
            else -> TimeframeDirection.NEUTRAL
        }
}

/**
 * Additional volatility, trend-strength and price-structure indicators.
 * All calculations use completed OHLC candles supplied by the caller.
 */
object CryptoTechnicalIndicators {

    fun analyze(candles: List<MarketCandle>, period: Int = 14): CryptoTechnicalSnapshot? {
        if (period < 2 || candles.size < maxOf(55, period * 3 + 1)) return null
        if (candles.any {
                !it.open.isFinite() || !it.high.isFinite() ||
                    !it.low.isFinite() || !it.close.isFinite() ||
                    !it.volume.isFinite() || it.open <= 0.0 ||
                    it.close <= 0.0 || it.low <= 0.0 ||
                    it.high < maxOf(it.open, it.close) ||
                    it.low > minOf(it.open, it.close) ||
                    it.volume < 0.0
            }) return null

        val ordered = candles.sortedBy { it.openTime }
        val closes = ordered.map { it.close }
        val ema20 = ema(closes, 20).last()
        val ema50 = ema(closes, 50).last()
        val atrSeries = calculateAtr(ordered, period)
        val atr = atrSeries.lastOrNull() ?: return null
        val lastPrice = closes.last()
        if (!atr.isFinite() || atr <= 0.0 || lastPrice <= 0.0) return null

        val adxData = calculateAdx(ordered, period) ?: return null
        val window = closes.takeLast(period)
        val middle = window.average()
        val variance = window.map { (it - middle) * (it - middle) }.average()
        val deviation = sqrt(variance.coerceAtLeast(0.0))
        val support = ordered.takeLast(30).minOf { it.low }
        val resistance = ordered.takeLast(30).maxOf { it.high }

        val snapshot = CryptoTechnicalSnapshot(
            ema20 = ema20,
            ema50 = ema50,
            atr = atr,
            atrPercent = atr / lastPrice * 100.0,
            adx = adxData.first,
            plusDi = adxData.second,
            minusDi = adxData.third,
            bollingerMiddle = middle,
            bollingerUpper = middle + 2.0 * deviation,
            bollingerLower = middle - 2.0 * deviation,
            support = support,
            resistance = resistance
        )
        val values = listOf(
            snapshot.ema20, snapshot.ema50, snapshot.atrPercent,
            snapshot.adx, snapshot.plusDi, snapshot.minusDi,
            snapshot.bollingerMiddle, snapshot.bollingerUpper,
            snapshot.bollingerLower, snapshot.support, snapshot.resistance
        )
        return snapshot.takeIf { values.all { value -> value.isFinite() } }
    }

    private fun ema(values: List<Double>, period: Int): List<Double> {
        val alpha = 2.0 / (period + 1.0)
        val result = MutableList(values.size) { values.first() }
        for (i in 1 until values.size) {
            result[i] = alpha * values[i] + (1.0 - alpha) * result[i - 1]
        }
        return result
    }

    private fun calculateAtr(candles: List<MarketCandle>, period: Int): List<Double> {
        val trueRanges = candles.mapIndexed { index, candle ->
            if (index == 0) candle.high - candle.low
            else {
                val previousClose = candles[index - 1].close
                maxOf(
                    candle.high - candle.low,
                    abs(candle.high - previousClose),
                    abs(candle.low - previousClose)
                )
            }
        }
        if (trueRanges.size < period) return emptyList()
        var current = trueRanges.take(period).average()
        val result = MutableList(trueRanges.size) { 0.0 }
        result[period - 1] = current
        for (i in period until trueRanges.size) {
            current = (current * (period - 1) + trueRanges[i]) / period
            result[i] = current
        }
        return result
    }

    private fun calculateAdx(
        candles: List<MarketCandle>,
        period: Int
    ): Triple<Double, Double, Double>? {
        if (candles.size <= period * 2) return null
        val plusDm = mutableListOf<Double>()
        val minusDm = mutableListOf<Double>()
        val tr = mutableListOf<Double>()

        for (i in 1 until candles.size) {
            val current = candles[i]
            val previous = candles[i - 1]
            val upMove = current.high - previous.high
            val downMove = previous.low - current.low
            plusDm.add(if (upMove > downMove && upMove > 0.0) upMove else 0.0)
            minusDm.add(if (downMove > upMove && downMove > 0.0) downMove else 0.0)
            tr.add(
                maxOf(
                    current.high - current.low,
                    abs(current.high - previous.close),
                    abs(current.low - previous.close)
                )
            )
        }

        var smoothedTr = tr.take(period).sum()
        var smoothedPlus = plusDm.take(period).sum()
        var smoothedMinus = minusDm.take(period).sum()
        val dx = mutableListOf<Double>()
        var lastPlusDi = 0.0
        var lastMinusDi = 0.0

        for (i in period until tr.size) {
            if (i > period) {
                smoothedTr = smoothedTr - smoothedTr / period + tr[i]
                smoothedPlus = smoothedPlus - smoothedPlus / period + plusDm[i]
                smoothedMinus = smoothedMinus - smoothedMinus / period + minusDm[i]
            }
            if (smoothedTr <= 0.0) continue
            lastPlusDi = 100.0 * smoothedPlus / smoothedTr
            lastMinusDi = 100.0 * smoothedMinus / smoothedTr
            val denominator = lastPlusDi + lastMinusDi
            dx.add(if (denominator == 0.0) 0.0 else
                100.0 * abs(lastPlusDi - lastMinusDi) / denominator
            )
        }
        if (dx.isEmpty()) return null
        var adx = dx.take(period).average()
        for (i in period until dx.size) {
            adx = (adx * (period - 1) + dx[i]) / period
        }
        return Triple(adx, lastPlusDi, lastMinusDi)
    }
}
