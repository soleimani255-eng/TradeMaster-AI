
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

            val prices = candles.map { it.close }
            val volumes = candles.map { it.volume }

            val latestPrice = prices.last()

            // RSI
            val rsiValues =
                TechnicalIndicators.calculateRsi(prices, 14)

            val rsi =
                rsiValues.lastOrNull() ?: return null

            // MACD
            val macdData =
                TechnicalIndicators.calculateMacd(prices)

            val macd =
                macdData.first.lastOrNull() ?: return null

            val signal =
                macdData.second.lastOrNull() ?: return null

            // میانگین متحرک
            fun sma(
                values: List<Double>,
                period: Int
            ): Double {
                return values.takeLast(period).average()
            }

            val sma20 = sma(prices, 20)
            val sma50 = sma(prices, 50)

            val bullishTrend =
                latestPrice > sma20 && sma20 > sma50

            val bearishTrend =
                latestPrice < sma20 && sma20 < sma50

            val trend = when {
                bullishTrend -> "صعودی"
                bearishTrend -> "نزولی"
                else -> "خنثی یا نامشخص"
            }

            // قدرت حرکت قیمت
            val previousPrice = prices[prices.size - 6]

            val bullishMomentum =
                latestPrice > previousPrice

            val bearishMomentum =
                latestPrice < previousPrice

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

            val volumeScore = when {
                volumeRatio >= 1.5 -> 15
                volumeRatio >= 1.2 -> 12
                volumeRatio >= 1.0 -> 10
                volumeRatio >= 0.8 -> 7
                else -> 0
            }

            val volumeConfirmed =
                volumeRatio >= 0.8

            // امتیازدهی تکنیکال
            var buyScore = 0
            var sellScore = 0

            val buyReasons = mutableListOf<String>()
            val sellReasons = mutableListOf<String>()

            // روند - 25 امتیاز
            if (latestPrice > sma50) {
                buyScore += 15
                buyReasons.add("قیمت بالاتر از میانگین ۵۰ دوره‌ای است.")
            }

            if (sma20 > sma50) {
                buyScore += 10
                buyReasons.add("میانگین ۲۰ بالاتر از میانگین ۵۰ است.")
            }

            if (latestPrice < sma50) {
                sellScore += 15
                sellReasons.add("قیمت پایین‌تر از میانگین ۵۰ دوره‌ای است.")
            }

            if (sma20 < sma50) {
                sellScore += 10
                sellReasons.add("میانگین ۲۰ پایین‌تر از میانگین ۵۰ است.")
            }

            // RSI - 20 امتیاز
            when {
                rsi in 50.0..65.0 -> {
                    buyScore += 20
                    buyReasons.add("RSI از قدرت خریداران حمایت می‌کند.")
                }

                rsi in 35.0..50.0 -> {
                    sellScore += 20
                    sellReasons.add("RSI از قدرت فروشندگان حمایت می‌کند.")
                }

                rsi > 70.0 -> {
                    sellReasons.add("RSI در محدوده اشباع خرید است.")
                }

                rsi < 30.0 -> {
                    buyReasons.add("RSI در محدوده اشباع فروش است.")
                }
            }

            // MACD - 20 امتیاز
            if (macd > signal) {
                buyScore += 20
                buyReasons.add("MACD بالاتر از خط سیگنال است.")
            } else if (macd < signal) {
                sellScore += 20
                sellReasons.add("MACD پایین‌تر از خط سیگنال است.")
            }

            // قدرت حرکت قیمت - 10 امتیاز
            if (bullishMomentum) {
                buyScore += 10
                buyReasons.add("حرکت قیمت در پنج دوره اخیر مثبت است.")
            }

            if (bearishMomentum) {
                sellScore += 10
                sellReasons.add("حرکت قیمت در پنج دوره اخیر منفی است.")
            }

            // امتیاز نهایی از ۱۰۰
            val buyTotal =
                (buyScore + volumeScore)
                    .coerceIn(0, 100)

            val sellTotal =
                (sellScore + volumeScore)
                    .coerceIn(0, 100)

            // تعیین سیگنال فقط پس از محاسبه امتیاز
            val finalType = when {

                bullishTrend &&
                    macd > signal &&
                    bullishMomentum &&
                    volumeConfirmed &&
                    buyTotal >= 65 &&
                    buyTotal > sellTotal -> {
                    SignalType.BUY
                }

                bearishTrend &&
                    macd < signal &&
                    bearishMomentum &&
                    volumeConfirmed &&
                    sellTotal >= 65 &&
                    sellTotal > buyTotal -> {
                    SignalType.SELL
                }

                else -> SignalType.HOLD
            }

            val finalScore = when (finalType) {
                SignalType.BUY -> buyTotal
                SignalType.SELL -> sellTotal
                SignalType.HOLD -> minOf(
                    maxOf(buyTotal, sellTotal),
                    64
                )
            }

            val reasons = when (finalType) {
                SignalType.BUY -> buyReasons.toMutableList()
                SignalType.SELL -> sellReasons.toMutableList()
                SignalType.HOLD -> mutableListOf(
                    "شرایط ورود هنوز تأیید کافی ندارد."
                )
            }

            reasons.add("روند بازار: $trend")

            reasons.add(
                "نسبت حجم معاملات به میانگین: " +
                    String.format(
                        java.util.Locale.US,
                        "%.2f",
                        volumeRatio
                    )
            )

            reasons.add(
                "امتیاز حجم: $volumeScore از ۱۵"
            )

            reasons.add(
                "امتیاز نهایی: $finalScore از ۱۰۰"
            )

            reasons.add(
                when {
                    finalScore >= 80 ->
                        "رتبه فرصت: قوی"

                    finalScore >= 65 ->
                        "رتبه فرصت: قابل بررسی"

                    finalScore >= 40 ->
                        "رتبه فرصت: ضعیف"

                    else ->
                        "رتبه فرصت: عدم ورود"
                }
            )

            val stopLoss: Double?
            val takeProfit: Double?

            when (finalType) {

                SignalType.BUY -> {
                    stopLoss = latestPrice * 0.985
                    takeProfit = latestPrice * 1.03
                }

                SignalType.SELL -> {
                    stopLoss = latestPrice * 1.015
                    takeProfit = latestPrice * 0.97
                }

                SignalType.HOLD -> {
                    stopLoss = null
                    takeProfit = null
                }
            }

            val result = SignalResult(
                type = finalType,
                score = finalScore,
                entryPrice = latestPrice,
                stopLoss = stopLoss,
                takeProfit = takeProfit,
                rsi = rsi,
                macd = macd,
                signalLine = signal,
                reasons = reasons
            )

            LiveCryptoAnalysis(
                symbol = symbol,
                analyzedAt = System.currentTimeMillis(),
                latestPrice = latestPrice,
                rsi = rsi,
                macd = macd,
                signalLine = signal,
                result = result,
                trend = trend,
                volumeRatio = volumeRatio,
                candleCloseTime = candles.last().closeTime
            )

        } catch (e: Exception) {
            null
        }
    }
}
