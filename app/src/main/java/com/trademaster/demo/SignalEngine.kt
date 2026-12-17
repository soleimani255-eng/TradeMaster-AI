
package com.trademaster.demo

enum class SignalType {
    BUY,
    SELL,
    HOLD
}

data class SignalResult(
    val type: SignalType,
    val score: Int,
    val entryPrice: Double,
    val stopLoss: Double?,
    val takeProfit: Double?,
    val rsi: Double,
    val macd: Double,
    val signalLine: Double,
    val reasons: List<String>
)

object SignalEngine {

    fun analyze(prices: List<Double>): SignalResult {

        require(prices.size >= 30) {
            "حداقل ۳۰ قیمت برای تحلیل لازم است."
        }

        require(prices.all { it > 0.0 }) {
            "قیمت‌ها باید مثبت باشند."
        }

        val entry = prices.last()

        val rsiValues =
            TechnicalIndicators.calculateRsi(prices, 14)

        val macdData =
            TechnicalIndicators.calculateMacd(prices)

        val rsi = rsiValues.last()
        val macd = macdData.first.last()
        val signal = macdData.second.last()

        val shortAverage = prices.takeLast(10).average()
        val longAverage = prices.takeLast(30).average()

        var buyScore = 0
        var sellScore = 0

        val buyReasons = mutableListOf<String>()
        val sellReasons = mutableListOf<String>()

        // بررسی روند قیمت
        if (shortAverage > longAverage) {
            buyScore += 40
            buyReasons.add("روند کوتاه‌مدت صعودی است.")
        } else if (shortAverage < longAverage) {
            sellScore += 40
            sellReasons.add("روند کوتاه‌مدت نزولی است.")
        }

        // بررسی RSI
        if (rsi in 50.0..70.0) {
            buyScore += 25
            buyReasons.add("RSI از قدرت خریداران حمایت می‌کند.")
        } else if (rsi in 30.0..50.0) {
            sellScore += 25
            sellReasons.add("RSI از قدرت فروشندگان حمایت می‌کند.")
        } else if (rsi > 70.0) {
            sellReasons.add("RSI در محدوده اشباع خرید است.")
        } else {
            buyReasons.add("RSI در محدوده اشباع فروش است.")
        }

        // بررسی MACD
        if (macd > signal) {
            buyScore += 35
            buyReasons.add("MACD بالاتر از خط سیگنال است.")
        } else if (macd < signal) {
            sellScore += 35
            sellReasons.add("MACD پایین‌تر از خط سیگنال است.")
        }

        val type: SignalType
        val score: Int
        val reasons: List<String>

        if (buyScore >= 65 && buyScore > sellScore) {
            type = SignalType.BUY
            score = buyScore
            reasons = buyReasons
        } else if (sellScore >= 65 && sellScore > buyScore) {
            type = SignalType.SELL
            score = sellScore
            reasons = sellReasons
        } else {
            type = SignalType.HOLD
            score = maxOf(buyScore, sellScore)
            reasons = listOf(
                "شرایط ورود به معامله هنوز به اندازه کافی تأیید نشده است."
            )
        }

        val stopLoss: Double?
        val takeProfit: Double?

        when (type) {
            SignalType.BUY -> {
                stopLoss = entry * 0.985
                takeProfit = entry * 1.03
            }

            SignalType.SELL -> {
                stopLoss = entry * 1.015
                takeProfit = entry * 0.97
            }

            SignalType.HOLD -> {
                stopLoss = null
                takeProfit = null
            }
        }

        return SignalResult(
            type = type,
            score = score,
            entryPrice = entry,
            stopLoss = stopLoss,
            takeProfit = takeProfit,
            rsi = rsi,
            macd = macd,
            signalLine = signal,
            reasons = reasons
        )
    }
}
