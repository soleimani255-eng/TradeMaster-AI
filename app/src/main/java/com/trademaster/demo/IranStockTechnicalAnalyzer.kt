package com.trademaster.demo

import java.util.Locale

data class IranStockTechnicalAnalysis(
    val direction: String,
    val baseSignal: String,
    val score: Int,
    val latestPrice: Double,
    val sma20: Double,
    val sma50: Double,
    val rsi: Double,
    val macd: Double,
    val macdSignal: Double,
    val volumeRatio: Double,
    val momentumPercent: Double,
    val summary: String,
    val snapshot: AiMarketSnapshot
)

object IranStockTechnicalAnalyzer {
    // Daily stock screening uses closed historical candles and never executes orders.
    fun analyze(
        instrument: IranStockInstrument,
        quote: IranStockQuote,
        candles: List<IranStockCandle>
    ): IranStockTechnicalAnalysis? {
        return try {
            // The quote must belong to the exact instrument selected by the scanner.
            // Reject mismatched or invalid quote payloads before producing a signal.
            if (quote.insCode != instrument.insCode ||
                !quote.lastPrice.isFinite() || quote.lastPrice <= 0.0 ||
                !quote.closingPrice.isFinite() || quote.closingPrice <= 0.0 ||
                !quote.changePercent.isFinite() || quote.volume < 0L ||
                !quote.value.isFinite() || quote.value < 0.0) return null
            val ordered = candles.sortedBy { it.date }
            if (ordered.size < 55) return null
            if (ordered.any {
                    !it.close.isFinite() || !it.open.isFinite() ||
                    !it.high.isFinite() || !it.low.isFinite() ||
                    !it.volume.isFinite() || it.close <= 0.0 ||
                    it.open <= 0.0 || it.low <= 0.0 ||
                    it.high < maxOf(it.open, it.close) ||
                    it.low > minOf(it.open, it.close) || it.volume < 0.0
                }) return null

            val prices = ordered.map { it.close }
            val volumes = ordered.map { it.volume }
            val latest = prices.last()
            val sma20 = prices.takeLast(20).average()
            val sma50 = prices.takeLast(50).average()
            val rsi = TechnicalIndicators.calculateRsi(prices, 14).lastOrNull() ?: return null
            val macdData = TechnicalIndicators.calculateMacd(prices)
            val macd = macdData.first.lastOrNull() ?: return null
            val macdSignal = macdData.second.lastOrNull() ?: return null
            val avgVolume = volumes.dropLast(1).takeLast(20).average()
            val volumeRatio = if (avgVolume > 0.0) volumes.last() / avgVolume else 0.0
            val previous = prices[prices.size - 6]
            val momentum = if (previous > 0.0) ((latest - previous) / previous) * 100.0 else 0.0

            var buy = 0
            var sell = 0
            if (latest > sma50) buy += 20 else if (latest < sma50) sell += 20
            if (sma20 > sma50) buy += 15 else if (sma20 < sma50) sell += 15
            if (rsi in 50.0..68.0) buy += 15
            if (rsi in 32.0..50.0) sell += 15
            if (macd > macdSignal) buy += 20 else if (macd < macdSignal) sell += 20
            if (momentum > 0.0) buy += 15 else if (momentum < 0.0) sell += 15
            if (volumeRatio >= 0.8) {
                if (buy > sell) buy += 15 else if (sell > buy) sell += 15
            }

            val direction = when {
                buy > sell && buy >= 65 -> "bullish"
                sell > buy && sell >= 65 -> "bearish"
                else -> "neutral"
            }
            val baseSignal = when (direction) {
                "bullish" -> "BUY"
                "bearish" -> "SELL"
                else -> "HOLD"
            }
            val score = when (direction) {
                "bullish" -> buy.coerceIn(0, 100)
                "bearish" -> sell.coerceIn(0, 100)
                else -> maxOf(buy, sell).coerceAtMost(64)
            }
            val summary = when (direction) {
                "bullish" -> "روند و شاخص‌های روزانه به نفع خریداران است؛ این نتیجه به‌تنهایی مجوز ورود نیست."
                "bearish" -> "روند و شاخص‌های روزانه به نفع فروشندگان است؛ محدودیت دامنه نوسان و امکان فروش استقراضی باید لحاظ شود."
                else -> "هم‌جهتی کافی برای سیگنال خرید یا فروش وجود ندارد؛ فعلاً وضعیت انتظار است."
            }
            val indicators = linkedMapOf(
                "last_price" to latest,
                "quote_last_price" to quote.lastPrice,
                "quote_close_price" to quote.closingPrice,
                "daily_change_percent" to quote.changePercent,
                "sma20" to sma20,
                "sma50" to sma50,
                "rsi14" to rsi,
                "macd" to macd,
                "macd_signal" to macdSignal,
                "volume_ratio_20d" to volumeRatio,
                "momentum_5d_percent" to momentum,
                "buy_score" to buy.toDouble(),
                "sell_score" to sell.toDouble(),
                "trade_volume" to quote.volume.toDouble(),
                "trade_value_rial" to quote.value,
                "trade_count" to quote.tradeCount.toDouble(),
                "history_days" to ordered.size.toDouble()
            ).filterValues { it.isFinite() }

            val snapshot = AiMarketSnapshot(
                marketType = "iran_stock",
                symbol = instrument.symbol.take(24),
                timeframe = "1d",
                baseSignal = baseSignal,
                baseScore = score,
                indicators = indicators
            )
            IranStockTechnicalAnalysis(
                direction, baseSignal, score, quote.lastPrice, sma20, sma50,
                rsi, macd, macdSignal, volumeRatio, momentum, summary, snapshot
            )
        } catch (_: Exception) {
            null
        }
    }

    fun format(value: Double): String = String.format(Locale.US, "%.2f", value)
}
