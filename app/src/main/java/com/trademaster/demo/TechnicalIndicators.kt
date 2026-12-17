
package com.trademaster.demo

import kotlin.math.max

object TechnicalIndicators {

    fun calculateRsi(
        values: List<Double>,
        period: Int = 14
    ): List<Double> {
        if (values.isEmpty()) return emptyList()
        if (period <= 0) return values.map { 50.0 }

        val result = MutableList(values.size) { 50.0 }

        if (values.size <= period) return result

        var gain = 0.0
        var loss = 0.0

        for (i in 1..period) {
            val change = values[i] - values[i - 1]
            gain += max(change, 0.0)
            loss += max(-change, 0.0)
        }

        var avgGain = gain / period
        var avgLoss = loss / period

        fun rsi(): Double {
            if (avgGain == 0.0 && avgLoss == 0.0) return 50.0
            if (avgLoss == 0.0) return 100.0
            if (avgGain == 0.0) return 0.0

            val rs = avgGain / avgLoss
            return 100.0 - (100.0 / (1.0 + rs))
        }

        result[period] = rsi()

        for (i in (period + 1) until values.size) {
            val change = values[i] - values[i - 1]

            avgGain = (
                avgGain * (period - 1) +
                max(change, 0.0)
            ) / period

            avgLoss = (
                avgLoss * (period - 1) +
                max(-change, 0.0)
            ) / period

            result[i] = rsi()
        }

        return result
    }

    fun calculateMacd(
        values: List<Double>,
        fastPeriod: Int = 12,
        slowPeriod: Int = 26,
        signalPeriod: Int = 9
    ): Pair<List<Double>, List<Double>> {

        if (values.isEmpty()) {
            return Pair(emptyList(), emptyList())
        }

        require(fastPeriod > 0 && slowPeriod > fastPeriod && signalPeriod > 0)

        val fast = ema(values, fastPeriod)
        val slow = ema(values, slowPeriod)

        val macdLine = values.indices.map {
            fast[it] - slow[it]
        }

        val signalLine = ema(macdLine, signalPeriod)

        return Pair(macdLine, signalLine)
    }

    private fun ema(
        values: List<Double>,
        period: Int
    ): List<Double> {
        if (values.isEmpty()) return emptyList()

        val alpha = 2.0 / (period + 1.0)
        val result = MutableList(values.size) { values[0] }

        for (i in 1 until values.size) {
            result[i] =
                values[i] * alpha +
                result[i - 1] * (1.0 - alpha)
        }

        return result
    }
}
