
package com.trademaster.demo

data class LiveCryptoAnalysis(
    val symbol: String,
    val analyzedAt: Long,
    val latestPrice: Double,
    val rsi: Double,
    val macd: Double,
    val signalLine: Double,
    val result: SignalResult,
    val trend: String,
    val volumeRatio: Double,
    val candleCloseTime: Long
)

object CryptoSignalAnalyzer {

    fun analyze(
        symbol: String,
        allCandles: List<MarketCandle>
    ): LiveCryptoAnalysis? {

        return try {

            val now = System.currentTimeMillis()

            val candles = allCandles.filter {
                it.closeTime < now
            }

            if (candles.size < 55) return null

            if (candles.any {
                    !it.close.isFinite() ||
                    !it.volume.isFinite() ||
                    it.close <= 0.0 ||
                    it.volume < 0.0
                }) {
                return null
            }

            val closePrices = candles.map { it.close }
            val volumes = candles.map { it.volume }

            val latestPrice = closePrices.last()

            // RSI
            val rsiValues =
                TechnicalIndicators.calculateRsi(
                    closePrices,
                    14
                )

            val latestRsi =
                rsiValues.lastOrNull() ?: return null

            // MACD
            val macdData =
                TechnicalIndicators.calculateMacd(
                    closePrices
                )

            val latestMacd =
                macdData.first.lastOrNull() ?: return null

            val latestSignal =
                macdData.second.lastOrNull() ?: return null

            // میانگین متحرک
            fun sma(
                values: List<Double>,
                period: Int
            ): Double {

                if (values.size < period) return 0.0

                return values.takeLast(period).average()
            }

            val sma20 = sma(closePrices, 20)
            val sma50 = sma(closePrices, 50)

            val bullishTrend =
                latestPrice > sma20 && sma20 > sma50

            val bearishTrend =
                latestPrice < sma20 && sma20 < sma50

            val trendText = when {
                bullishTrend -> "صعودی"
                bearishTrend -> "نزولی"
                else -> "خنثی یا نامشخص"
            }

            // بررسی حجم معاملات
            val previousVolumes =
                volumes.dropLast(1).takeLast(20)

            val averageVolume =
                previousVolumes.average()

            val latestVolume = volumes.last()

            val volumeRatio =
                if (averageVolume > 0.0) {
                    latestVolume / averageVolume
                } else {
                    0.0
                }

            // امتیاز حجم از ۱۵
            val volumeScore = when {
                volumeRatio >= 1.5 -> 15
                volumeRatio >= 1.2 -> 12
                volumeRatio >= 1.0 -> 10
                volumeRatio >= 0.8 -> 7
                else -> 0
            }

            val volumeConfirmed =
                volumeRatio >= 0.8

            // تحلیل موتور اصلی
            val originalResult =
                SignalEngine.analyze(closePrices)

            val reasons =
                originalResult.reasons.toMutableList()

            reasons.add("روند بازار: $trendText")

            reasons.add(
                "نسبت حجم معاملات به میانگین: " +
                    String.format(
                        java.util.Locale.US,
                        "%.2f",
                        volumeRatio
                    )
            )

            reasons.add(
                "امتیاز حجم معاملات: $volumeScore از ۱۵"
            )

            if (volumeConfirmed) {
                reasons.add("حجم معاملات تأیید اولیه شده است.")
            } else {
                reasons.add(
                    "حجم معاملات برای تأیید سیگنال کافی نیست."
                )
            }

            val macdBullish =
                latestMacd > latestSignal

            val macdBearish =
                latestMacd < latestSignal

            // تعیین سیگنال نهایی
            val finalType = when {

                originalResult.type == SignalType.BUY &&
                    bullishTrend &&
                    macdBullish &&
                    volumeConfirmed -> {
                    SignalType.BUY
                }

                originalResult.type == SignalType.SELL &&
                    bearishTrend &&
                    macdBearish &&
                    volumeConfirmed -> {
                    SignalType.SELL
                }

                else -> {
                    reasons.add(
                        "شرایط تأیید هم‌زمان برای ورود کامل نیست."
                    )
                    SignalType.HOLD
                }
            }

            // ترکیب امتیاز ۸۵ درصد تحلیل و ۱۵ درصد حجم
            val combinedScore =
                (
                    originalResult.score * 0.85 +
                        volumeScore
                    ).toInt().coerceIn(0, 100)

            // محدودکردن امتیاز فرصت‌های تأییدنشده
            val finalScore = if (
                finalType == SignalType.HOLD
            ) {
                minOf(combinedScore, 64)
            } else {
                combinedScore
            }

            reasons.add(
                "امتیاز نهایی تحلیل: $finalScore از ۱۰۰"
            )

            val finalResult = originalResult.copy(
                type = finalType,
                score = finalScore,
                reasons = reasons
            )

            LiveCryptoAnalysis(
                symbol = symbol,
                analyzedAt = System.currentTimeMillis(),
                latestPrice = latestPrice,
                rsi = latestRsi,
                macd = latestMacd,
                signalLine = latestSignal,
                result = finalResult,
                trend = trendText,
                volumeRatio = volumeRatio,
                candleCloseTime = candles.last().closeTime
            )

        } catch (e: Exception) {
            null
        }
    }
}
