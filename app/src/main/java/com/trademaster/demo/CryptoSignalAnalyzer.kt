
package com.trademaster.demo

data class LiveCryptoAnalysis(
    val symbol: String,
    val analyzedAt: Long,
    val latestPrice: Double,
    val rsi: Double,
    val macd: Double,
    val signalLine: Double,
    val result: SignalResult
)

object CryptoSignalAnalyzer {

    fun analyze(
        symbol: String,
        closePrices: List<Double>
    ): LiveCryptoAnalysis? {

        if (closePrices.size < 35) return null

        if (closePrices.any {
                !it.isFinite() || it <= 0.0
            }) {
            return null
        }

        return try {

            val rsiValues =
                TechnicalIndicators.calculateRsi(closePrices, 14)

            val macdData =
                TechnicalIndicators.calculateMacd(closePrices)

            val latestRsi =
                rsiValues.lastOrNull() ?: return null

            val latestMacd =
                macdData.first.lastOrNull() ?: return null

            val latestSignal =
                macdData.second.lastOrNull() ?: return null

            val signalResult =
                SignalEngine.analyze(closePrices)

            LiveCryptoAnalysis(
                symbol = symbol,
                analyzedAt = System.currentTimeMillis(),
                latestPrice = closePrices.last(),
                rsi = latestRsi,
                macd = latestMacd,
                signalLine = latestSignal,
                result = signalResult
            )

        } catch (e: Exception) {
            null
        }
    }
}
