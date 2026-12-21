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
    val candleCloseTime: Long,
    val technical: CryptoTechnicalSnapshot
)

object CryptoSignalAnalyzer {

    fun analyze(
        symbol: String,
        allCandles: List<MarketCandle>,
        requireFreshData: Boolean = true
    ): LiveCryptoAnalysis? {
        return try {
            val now = System.currentTimeMillis()
            val candles = allCandles
                .filter { it.closeTime < now }
                .sortedBy { it.openTime }

            if (candles.size < 55) return null
            if (requireFreshData &&
                System.currentTimeMillis() - candles.last().closeTime > 2 * 60 * 60 * 1000L
            ) return null
            if (candles.any {
                    !it.open.isFinite() || !it.high.isFinite() ||
                    !it.low.isFinite() || !it.close.isFinite() ||
                    !it.volume.isFinite() || it.close <= 0.0 ||
                    it.high < maxOf(it.open, it.close) ||
                    it.low > minOf(it.open, it.close) ||
                    it.low <= 0.0 || it.volume < 0.0
                }) return null

            val technical = CryptoTechnicalIndicators.analyze(candles) ?: return null
            val prices = candles.map { it.close }
            val volumes = candles.map { it.volume }
            val latestPrice = prices.last()

            val rsi = TechnicalIndicators.calculateRsi(prices, 14).lastOrNull()
                ?: return null
            val macdData = TechnicalIndicators.calculateMacd(prices)
            val macd = macdData.first.lastOrNull() ?: return null
            val signal = macdData.second.lastOrNull() ?: return null

            val sma20 = prices.takeLast(20).average()
            val sma50 = prices.takeLast(50).average()
            val bullishTrend = latestPrice > sma20 && sma20 > sma50
            val bearishTrend = latestPrice < sma20 && sma20 < sma50
            val trend = when {
                bullishTrend -> "صعودی"
                bearishTrend -> "نزولی"
                else -> "خنثی یا نامشخص"
            }

            val previousPrice = prices[prices.size - 6]
            val bullishMomentum = latestPrice > previousPrice
            val bearishMomentum = latestPrice < previousPrice

            val averageVolume = volumes.dropLast(1).takeLast(20).average()
            val volumeRatio = if (averageVolume > 0.0) {
                volumes.last() / averageVolume
            } else 0.0

            val volumeScore = when {
                volumeRatio >= 1.5 -> 15
                volumeRatio >= 1.2 -> 12
                volumeRatio >= 1.0 -> 10
                volumeRatio >= 0.8 -> 7
                else -> 0
            }
            val volumeConfirmed = volumeRatio >= 0.8

            var buyScore = 0
            var sellScore = 0
            val buyReasons = mutableListOf<String>()
            val sellReasons = mutableListOf<String>()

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

            when {
                rsi in 50.0..65.0 -> {
                    buyScore += 20
                    buyReasons.add("RSI از قدرت خریداران حمایت می‌کند.")
                }
                rsi in 35.0..50.0 -> {
                    sellScore += 20
                    sellReasons.add("RSI از قدرت فروشندگان حمایت می‌کند.")
                }
                rsi > 70.0 -> sellReasons.add("RSI در محدوده اشباع خرید است.")
                rsi < 30.0 -> buyReasons.add("RSI در محدوده اشباع فروش است.")
            }

            if (macd > signal) {
                buyScore += 20
                buyReasons.add("MACD بالاتر از خط سیگنال است.")
            } else if (macd < signal) {
                sellScore += 20
                sellReasons.add("MACD پایین‌تر از خط سیگنال است.")
            }

            if (bullishMomentum) {
                buyScore += 10
                buyReasons.add("حرکت قیمت در پنج دوره اخیر مثبت است.")
            }
            if (bearishMomentum) {
                sellScore += 10
                sellReasons.add("حرکت قیمت در پنج دوره اخیر منفی است.")
            }

            if (technical.directionalBias == TimeframeDirection.BULLISH) {
                buyScore += 10
                buyReasons.add("ADX و DI برتری روند صعودی را تأیید می‌کنند.")
            } else if (technical.directionalBias == TimeframeDirection.BEARISH) {
                sellScore += 10
                sellReasons.add("ADX و DI برتری روند نزولی را تأیید می‌کنند.")
            }

            val bullishEma = technical.ema20 > technical.ema50 &&
                latestPrice > technical.ema20
            val bearishEma = technical.ema20 < technical.ema50 &&
                latestPrice < technical.ema20
            if (bullishEma) {
                buyScore += 5
                buyReasons.add("EMA20 بالاتر از EMA50 است و قیمت بالای EMA20 قرار دارد.")
            }
            if (bearishEma) {
                sellScore += 5
                sellReasons.add("EMA20 پایین‌تر از EMA50 است و قیمت زیر EMA20 قرار دارد.")
            }

            val buyTotal = (buyScore + volumeScore).coerceIn(0, 100)
            val sellTotal = (sellScore + volumeScore).coerceIn(0, 100)

            val finalType = when {
                bullishTrend &&
                    technical.directionalBias == TimeframeDirection.BULLISH &&
                    macd > signal && bullishMomentum && volumeConfirmed &&
                    buyTotal >= 65 && buyTotal > sellTotal -> SignalType.BUY

                bearishTrend &&
                    technical.directionalBias == TimeframeDirection.BEARISH &&
                    macd < signal && bearishMomentum && volumeConfirmed &&
                    sellTotal >= 65 && sellTotal > buyTotal -> SignalType.SELL

                else -> SignalType.HOLD
            }

            val finalScore = when (finalType) {
                SignalType.BUY -> buyTotal
                SignalType.SELL -> sellTotal
                SignalType.HOLD -> minOf(maxOf(buyTotal, sellTotal), 64)
            }

            val reasons = when (finalType) {
                SignalType.BUY -> buyReasons.toMutableList()
                SignalType.SELL -> sellReasons.toMutableList()
                SignalType.HOLD -> mutableListOf("شرایط ورود هنوز تأیید کافی ندارد.")
            }
            val locale = java.util.Locale.US
            fun number(value: Double) = String.format(locale, "%.2f", value)

            reasons.add("روند بازار: $trend")
            reasons.add("EMA20 / EMA50: ${number(technical.ema20)} / ${number(technical.ema50)}")
            reasons.add("نسبت حجم به میانگین: ${number(volumeRatio)}")
            reasons.add("قدرت روند ADX: ${number(technical.adx)}")
            reasons.add("DI مثبت: ${number(technical.plusDi)} | DI منفی: ${number(technical.minusDi)}")
            reasons.add("نوسان ATR: ${number(technical.atrPercent)} درصد قیمت")
            reasons.add("باند بولینگر بالا/پایین: ${number(technical.bollingerUpper)} / ${number(technical.bollingerLower)}")
            reasons.add("حمایت تقریبی: ${number(technical.support)} | مقاومت تقریبی: ${number(technical.resistance)}")
            reasons.add("امتیاز حجم: $volumeScore از ۱۵")
            reasons.add("امتیاز نهایی: $finalScore از ۱۰۰")
            reasons.add(
                when {
                    finalScore >= 80 -> "رتبه فرصت: قوی"
                    finalScore >= 65 -> "رتبه فرصت: قابل بررسی"
                    finalScore >= 40 -> "رتبه فرصت: ضعیف"
                    else -> "رتبه فرصت: عدم ورود"
                }
            )

            val stopLoss: Double?
            val takeProfit: Double?
            when (finalType) {
                SignalType.BUY -> {
                    stopLoss = maxOf(latestPrice - 1.5 * technical.atr, latestPrice * 0.01)
                    takeProfit = latestPrice + 3.0 * technical.atr
                }
                SignalType.SELL -> {
                    stopLoss = latestPrice + 1.5 * technical.atr
                    takeProfit = maxOf(latestPrice - 3.0 * technical.atr, latestPrice * 0.01)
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
                candleCloseTime = candles.last().closeTime,
                technical = technical
            )
        } catch (_: Exception) {
            null
        }
    }
}
