
package com.trademaster.demo

enum class TradingStyle {
    SCALPING,
    DAY_TRADING,
    SWING
}

enum class TimeframeDirection {
    BULLISH,
    BEARISH,
    NEUTRAL
}

data class TimeframeResult(
    val interval: String,
    val direction: TimeframeDirection,
    val score: Int,
    val latestPrice: Double,
    val sma20: Double,
    val sma50: Double,
    val rsi: Double,
    val macd: Double,
    val signalLine: Double,
    val candleCloseTime: Long,
    val adx: Double = 0.0,
    val plusDi: Double = 0.0,
    val minusDi: Double = 0.0,
    val atrPercent: Double = 0.0,
    val ema20: Double = 0.0,
    val ema50: Double = 0.0,
    val bollingerUpper: Double = 0.0,
    val bollingerLower: Double = 0.0,
    val support: Double = 0.0,
    val resistance: Double = 0.0
)

data class MultiTimeframeResult(
    val style: TradingStyle,
    val direction: TimeframeDirection,
    val score: Int,
    val agreement: Int,
    val buyScore: Int,
    val sellScore: Int,
    val signalAllowed: Boolean,
    val timeframeResults: List<TimeframeResult>,
    val reasons: List<String>
)

object MultiTimeframeAnalyzer {

    private val intervals = listOf(
        "15m", "1h", "4h", "1d", "1w", "1M"
    )

    private fun weights(style: TradingStyle): Map<String, Int> {
        return when (style) {
            TradingStyle.SCALPING -> mapOf(
                "15m" to 35, "1h" to 25, "4h" to 20,
                "1d" to 10, "1w" to 5, "1M" to 5
            )
            TradingStyle.DAY_TRADING -> mapOf(
                "15m" to 10, "1h" to 25, "4h" to 25,
                "1d" to 20, "1w" to 10, "1M" to 10
            )
            TradingStyle.SWING -> mapOf(
                "15m" to 5, "1h" to 10, "4h" to 20,
                "1d" to 25, "1w" to 25, "1M" to 15
            )
        }
    }

    private fun analyzeTimeframe(
        interval: String,
        allCandles: List<MarketCandle>
    ): TimeframeResult? {

        val now = System.currentTimeMillis()

        val candles = allCandles
            .filter { it.closeTime < now }
            .sortedBy { it.openTime }

        if (candles.size < 55) return null
        val intervalDuration = when (interval) {
            "15m" -> 15 * 60 * 1000L
            "1h" -> 60 * 60 * 1000L
            "4h" -> 4 * 60 * 60 * 1000L
            "1d" -> 24 * 60 * 60 * 1000L
            "1w" -> 7 * 24 * 60 * 60 * 1000L
            "1M" -> 30 * 24 * 60 * 60 * 1000L
            else -> return null
        }
        if (System.currentTimeMillis() - candles.last().closeTime >
            intervalDuration * 2 + 2 * 60 * 1000L
        ) return null

        if (candles.any {
            !it.close.isFinite() || it.close <= 0.0 ||
            !it.volume.isFinite() || it.volume < 0.0
        }) return null

        val prices = candles.map { it.close }

        val rsiValues =
            TechnicalIndicators.calculateRsi(prices, 14)

        val macdData =
            TechnicalIndicators.calculateMacd(prices)

        val sma20 = prices.takeLast(20).average()
        val sma50 = prices.takeLast(50).average()
        val latestPrice = prices.last()

        val rsi = rsiValues.lastOrNull() ?: return null
        val macd = macdData.first.lastOrNull() ?: return null
        val signalLine = macdData.second.lastOrNull() ?: return null
        val technical = CryptoTechnicalIndicators.analyze(candles) ?: return null

        if (!rsi.isFinite() ||
            !macd.isFinite() ||
            !signalLine.isFinite()
        ) return null

        val bullish =
            latestPrice > sma20 &&
            sma20 > sma50 &&
            macd > signalLine &&
            rsi > 50.0 &&
            technical.directionalBias == TimeframeDirection.BULLISH

        val bearish =
            latestPrice < sma20 &&
            sma20 < sma50 &&
            macd < signalLine &&
            rsi < 50.0 &&
            technical.directionalBias == TimeframeDirection.BEARISH

        val direction = when {
            bullish -> TimeframeDirection.BULLISH
            bearish -> TimeframeDirection.BEARISH
            else -> TimeframeDirection.NEUTRAL
        }

        val score = when (direction) {
            TimeframeDirection.BULLISH -> {
                50 +
                (if (rsi > 55) 15 else 5) +
                (if (macd > signalLine) 20 else 0) +
                (if (latestPrice > sma20) 15 else 0) +
                (if (technical.adx >= 25.0) 10 else 0) +
                (if (technical.ema20 > technical.ema50) 5 else 0)
            }
            TimeframeDirection.BEARISH -> {
                50 +
                (if (rsi < 45) 15 else 5) +
                (if (macd < signalLine) 20 else 0) +
                (if (latestPrice < sma20) 15 else 0) +
                (if (technical.adx >= 25.0) 10 else 0) +
                (if (technical.ema20 < technical.ema50) 5 else 0)
            }
            TimeframeDirection.NEUTRAL -> 50
        }.coerceIn(0, 100)

        return TimeframeResult(
            interval = interval,
            direction = direction,
            score = score,
            latestPrice = latestPrice,
            sma20 = sma20,
            sma50 = sma50,
            rsi = rsi,
            macd = macd,
            signalLine = signalLine,
            candleCloseTime = candles.last().closeTime,
            adx = technical.adx,
            plusDi = technical.plusDi,
            minusDi = technical.minusDi,
            atrPercent = technical.atrPercent,
            ema20 = technical.ema20,
            ema50 = technical.ema50,
            bollingerUpper = technical.bollingerUpper,
            bollingerLower = technical.bollingerLower,
            support = technical.support,
            resistance = technical.resistance
        )
    }

    fun analyze(
        marketData: Map<String, List<MarketCandle>>,
        style: TradingStyle
    ): MultiTimeframeResult? {

        return try {

            val results = mutableListOf<TimeframeResult>()

            for (interval in intervals) {
                val candles = marketData[interval] ?: continue
                val result = analyzeTimeframe(interval, candles) ?: continue
                results.add(result)
            }

            // Require at least four valid timeframes; never create a signal from sparse data.
            if (results.size < 4) return null

            val weightMap = weights(style)
            val availableWeight = results.sumOf { weightMap[it.interval] ?: 0 }
            if (availableWeight <= 0) return null

            var buyScore = 0.0
            var sellScore = 0.0

            for (result in results) {
                val weight = weightMap[result.interval] ?: 0
                val normalizedWeight = weight.toDouble() * 100.0 / availableWeight

                when (result.direction) {
                    TimeframeDirection.BULLISH ->
                        buyScore += normalizedWeight * result.score / 100.0

                    TimeframeDirection.BEARISH ->
                        sellScore += normalizedWeight * result.score / 100.0

                    TimeframeDirection.NEUTRAL -> Unit
                }
            }

            val finalBuy = buyScore.toInt().coerceIn(0, 100)
            val finalSell = sellScore.toInt().coerceIn(0, 100)

            val bullishCount = results.count {
                it.direction == TimeframeDirection.BULLISH
            }

            val bearishCount = results.count {
                it.direction == TimeframeDirection.BEARISH
            }

            val direction = when {
                finalBuy >= 65 && finalBuy > finalSell ->
                    TimeframeDirection.BULLISH

                finalSell >= 65 && finalSell > finalBuy ->
                    TimeframeDirection.BEARISH

                else -> TimeframeDirection.NEUTRAL
            }

            val dominantCount = when (direction) {
                TimeframeDirection.BULLISH -> bullishCount
                TimeframeDirection.BEARISH -> bearishCount
                TimeframeDirection.NEUTRAL -> 0
            }

            val availableCount = results.size
            val agreement = dominantCount * 100 / availableCount
            val requiredAgreementCount = kotlin.math.ceil(availableCount * 2.0 / 3.0).toInt()

            val signalAllowed =
                direction != TimeframeDirection.NEUTRAL &&
                dominantCount >= requiredAgreementCount &&
                agreement >= 66

            val finalScore = when (direction) {
                TimeframeDirection.BULLISH -> finalBuy
                TimeframeDirection.BEARISH -> finalSell
                TimeframeDirection.NEUTRAL ->
                    maxOf(finalBuy, finalSell)
            }

            val reasons = mutableListOf<String>()

            reasons.add("سبک معاملاتی: ${style.name}")
            reasons.add("پوشش داده: $availableCount از ۶ تایم‌فریم معتبر")
            reasons.add("توافق تایم‌فریم‌های معتبر: $agreement درصد")
            reasons.add("تایم‌فریم‌های صعودی: $bullishCount از $availableCount")
            reasons.add("تایم‌فریم‌های نزولی: $bearishCount از $availableCount")

            if (availableCount < intervals.size) {
                reasons.add("برخی تایم‌فریم‌ها در دسترس نبودند؛ امتیازها با وزن تایم‌فریم‌های معتبر محاسبه شده‌اند.")
            }
            if (!signalAllowed) {
                reasons.add(
                    "هم‌جهتی کافی وجود ندارد؛ فعلاً ورود تأیید نمی‌شود."
                )
            }

            MultiTimeframeResult(
                style = style,
                direction = direction,
                score = finalScore,
                agreement = agreement,
                buyScore = finalBuy,
                sellScore = finalSell,
                signalAllowed = signalAllowed,
                timeframeResults = results,
                reasons = reasons
            )

        } catch (e: Exception) {
            null
        }
    }
}
