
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

    private const val MAX_SCORE = 85.0

    fun analyze(prices: List<Double>): SignalResult {

        require(prices.size >= 30) {
            "حداقل ۳۰ قیمت برای تحلیل لازم است."
        }

        require(prices.all {
            it.isFinite() && it > 0.0
        }) {
            "قیمت‌ها باید مثبت و معتبر باشند."
        }

        val entry = prices.last()

        val rsiValues =
            TechnicalIndicators.calculateRsi(prices, 14)

        val macdData =
            TechnicalIndicators.calculateMacd(prices)

        val rsi = rsiValues.lastOrNull()
            ?: throw IllegalArgumentException("محاسبه RSI ناموفق بود.")

        val macd = macdData.first.lastOrNull()
            ?: throw IllegalArgumentException("محاسبه MACD ناموفق بود.")

        val signal = macdData.second.lastOrNull()
            ?: throw IllegalArgumentException("محاسبه خط سیگنال ناموفق بود.")

        val shortAverage = prices.takeLast(10).average()
        val longAverage = prices.takeLast(30).average()

        val previousPrice = prices[prices.size - 6]

        var buyScore = 0.0
        var sellScore = 0.0

        val buyReasons = mutableListOf<String>()
        val sellReasons = mutableListOf<String>()

        // 1. قدرت روند بازار - وزن 25
        if (entry > longAverage) {
            buyScore += 25.0
            buyReasons.add("قیمت بالاتر از میانگین ۳۰ دوره‌ای است.")
        } else if (entry < longAverage) {
            sellScore += 25.0
            sellReasons.add("قیمت پایین‌تر از میانگین ۳۰ دوره‌ای است.")
        }

        // 2. وضعیت RSI - وزن 20
        when {
            rsi in 50.0..65.0 -> {
                buyScore += 20.0
                buyReasons.add("RSI از قدرت خریداران حمایت می‌کند.")
            }

            rsi in 35.0..50.0 -> {
                sellScore += 20.0
                sellReasons.add("RSI از قدرت فروشندگان حمایت می‌کند.")
            }

            rsi > 70.0 -> {
                sellReasons.add("RSI در محدوده اشباع خرید است.")
            }

            rsi < 30.0 -> {
                buyReasons.add("RSI در محدوده اشباع فروش است.")
            }

            else -> {
                buyReasons.add("RSI هنوز جهت مشخصی تأیید نمی‌کند.")
                sellReasons.add("RSI هنوز جهت مشخصی تأیید نمی‌کند.")
            }
        }

        // 3. وضعیت MACD - وزن 20
        if (macd > signal) {
            buyScore += 20.0
            buyReasons.add("MACD بالاتر از خط سیگنال است.")
        } else if (macd < signal) {
            sellScore += 20.0
            sellReasons.add("MACD پایین‌تر از خط سیگنال است.")
        }

        // 4. قدرت حرکت قیمت - وزن 10
        if (entry > previousPrice) {
            buyScore += 10.0
            buyReasons.add("حرکت قیمت در پنج دوره اخیر مثبت است.")
        } else if (entry < previousPrice) {
            sellScore += 10.0
            sellReasons.add("حرکت قیمت در پنج دوره اخیر منفی است.")
        }

        // 5. هم‌جهتی میانگین‌ها - وزن 10
        if (shortAverage > longAverage) {
            buyScore += 10.0
            buyReasons.add("میانگین کوتاه‌مدت بالاتر از میانگین بلندمدت است.")
        } else if (shortAverage < longAverage) {
            sellScore += 10.0
            sellReasons.add("میانگین کوتاه‌مدت پایین‌تر از میانگین بلندمدت است.")
        }

        val buyPercentage =
            ((buyScore / MAX_SCORE) * 100.0)
                .toInt()
                .coerceIn(0, 100)

        val sellPercentage =
            ((sellScore / MAX_SCORE) * 100.0)
                .toInt()
                .coerceIn(0, 100)

        val type: SignalType
        val score: Int
        val reasons: List<String>

        when {

            buyScore >= 50.0 &&
                buyScore > sellScore -> {

                type = SignalType.BUY
                score = buyPercentage
                reasons = buyReasons
            }

            sellScore >= 50.0 &&
                sellScore > buyScore -> {

                type = SignalType.SELL
                score = sellPercentage
                reasons = sellReasons
            }

            else -> {

                type = SignalType.HOLD
                score = maxOf(
                    buyPercentage,
                    sellPercentage
                )

                reasons = listOf(
                    "شرایط ورود هنوز تأیید کافی ندارد.",
                    "امتیاز خرید: $buyPercentage از ۱۰۰",
                    "امتیاز فروش: $sellPercentage از ۱۰۰"
                )
            }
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
