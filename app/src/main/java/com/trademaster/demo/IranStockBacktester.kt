package com.trademaster.demo

import kotlin.math.max
import kotlin.math.min
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class IranStockBacktestTrade(
    val symbol: String,
    val signalDate: String,
    val entryDate: String,
    val exitDate: String,
    val entryPrice: Double,
    val exitPrice: Double,
    val quantity: Long,
    val entryFee: Double,
    val exitFee: Double,
    val netProfit: Double,
    val exitReason: String
)

data class IranStockBacktestResult(
    val initialCapital: Double,
    val finalCapital: Double,
    val netProfit: Double,
    val returnPercent: Double,
    val totalTrades: Int,
    val winningTrades: Int,
    val losingTrades: Int,
    val winRatePercent: Double,
    val profitFactor: Double?,
    val maxDrawdownPercent: Double,
    val trades: List<IranStockBacktestTrade>,
    val assumptions: List<String>
)

/**
 * Conservative, long-only walk-forward backtest for Iranian daily stock candles.
 *
 * A signal is computed using candles through the signal date only. Entry is at the
 * next session open. Exit checks use subsequent candles only. If stop and target are
 * both touched in one candle, stop is applied first. It does not model exchange queue
 * priority, price limits, board lots, market holidays, or T+2 cash availability.
 */
object IranStockBacktester {
    fun run(
        instrument: IranStockInstrument,
        sourceCandles: List<IranStockCandle>,
        initialCapital: Double,
        riskPercent: Double = 1.0,
        buyFeePercent: Double = 0.3712,
        sellFeePercent: Double = 0.88,
        slippagePercentPerSide: Double = 0.15,
        minimumEntryScore: Int = 70,
        stopLossPercent: Double = 3.5,
        takeProfitPercent: Double = 7.0,
        maxHoldingSessions: Int = 20
    ): IranStockBacktestResult? {
        if (!initialCapital.isFinite() || initialCapital <= 0.0 ||
            !riskPercent.isFinite() || riskPercent !in 0.1..5.0 ||
            !buyFeePercent.isFinite() || buyFeePercent !in 0.0..2.0 ||
            !sellFeePercent.isFinite() || sellFeePercent !in 0.0..3.0 ||
            !slippagePercentPerSide.isFinite() || slippagePercentPerSide !in 0.0..2.0 ||
            minimumEntryScore !in 50..95 ||
            !stopLossPercent.isFinite() || stopLossPercent !in 0.5..20.0 ||
            !takeProfitPercent.isFinite() || takeProfitPercent !in 0.5..50.0 ||
            maxHoldingSessions !in 1..120
        ) return null

        // Reject duplicate sessions and impossible calendar dates before sorting.
        if (sourceCandles.map { it.date }.toSet().size != sourceCandles.size) return null
        val dateParser = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("Asia/Tehran")
        }
        fun validSessionDate(value: String): Boolean {
            if (!value.matches(Regex("[0-9]{8}"))) return false
            val position = ParsePosition(0)
            val parsed = dateParser.parse(value, position) ?: return false
            return position.index == value.length &&
                SimpleDateFormat("yyyyMMdd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("Asia/Tehran")
                }.format(parsed) == value
        }
        val candles = sourceCandles.sortedBy { it.date }
        if (candles.size < 100 || candles.any {
                !validSessionDate(it.date) ||
                    listOf(it.open, it.high, it.low, it.close, it.volume).any { v -> !v.isFinite() } ||
                    it.open <= 0.0 || it.high < max(it.open, it.close) ||
                    it.low > min(it.open, it.close) || it.low <= 0.0 || it.volume < 0.0
            }) return null

        val buyFeeRate = buyFeePercent / 100.0
        val sellFeeRate = sellFeePercent / 100.0
        val slip = slippagePercentPerSide / 100.0
        var cash = initialCapital
        var peakEquity = initialCapital
        var maxDrawdown = 0.0
        val trades = mutableListOf<IranStockBacktestTrade>()
        var index = 54

        while (index < candles.lastIndex) {
            val signalCandle = candles[index]
            val history = candles.subList(0, index + 1)
            val quote = IranStockQuote(
                insCode = instrument.insCode,
                lastPrice = signalCandle.close,
                closingPrice = signalCandle.close,
                priceChange = 0.0,
                changePercent = 0.0,
                volume = signalCandle.volume.toLong().coerceAtLeast(0L),
                value = signalCandle.close * signalCandle.volume,
                tradeCount = 0L,
                state = "historical"
            )
            val analysis = IranStockTechnicalAnalyzer.analyze(instrument, quote, history)
            if (analysis == null || analysis.baseSignal != "BUY" ||
                analysis.score < minimumEntryScore) {
                index++
                continue
            }

            val entryCandle = candles[index + 1]
            val entryPrice = entryCandle.open * (1.0 + slip)
            val stopPrice = entryPrice * (1.0 - stopLossPercent / 100.0)
            val targetPrice = entryPrice * (1.0 + takeProfitPercent / 100.0)
            val sizing = IranBacktestMath.sizePosition(
                cash = cash,
                riskPercent = riskPercent,
                entryPrice = entryPrice,
                stopPrice = stopPrice,
                buyFeeRate = buyFeeRate,
                sellFeeRate = sellFeeRate,
                slippageRatePerSide = slip
            )
            if (sizing == null) {
                index++
                continue
            }
            val quantity = sizing.quantity
            val entryGross = entryPrice * quantity
            val entryFee = entryGross * buyFeeRate
            val debit = entryGross + entryFee
            if (!debit.isFinite() || debit > cash) {
                index++
                continue
            }

            var exitIndex = -1
            var rawExit = 0.0
            var reason = "پایان دوره نگهداری"
            val lastExitIndex = min(candles.lastIndex, index + maxHoldingSessions)
            for (futureIndex in (index + 1)..lastExitIndex) {
                val candle = candles[futureIndex]

                // Measure peak-to-trough equity using the adverse intraday mark.
                // If a stop triggers, use its executable fill (open on a gap, otherwise
                // the stop price); otherwise use the session low. This captures the
                // exit session without pretending a gapped stop remained open all day.
                val adverseRawMark = when {
                    candle.open <= stopPrice -> candle.open
                    candle.low <= stopPrice -> stopPrice
                    else -> candle.low
                }
                val adverseMark = adverseRawMark * (1.0 - slip)
                val markedNetProfit = IranBacktestMath.netProfit(
                    quantity, entryPrice, adverseMark, buyFeeRate, sellFeeRate
                ) ?: return null
                val markedEquity = cash + markedNetProfit
                peakEquity = max(peakEquity, markedEquity)
                val markedDrawdown = IranBacktestMath.drawdownPercent(peakEquity, markedEquity)
                    ?: return null
                maxDrawdown = max(maxDrawdown, markedDrawdown)

                // Conservative gap handling and stop-first ordering.
                if (candle.open <= stopPrice || candle.low <= stopPrice) {
                    rawExit = if (candle.open <= stopPrice) candle.open else stopPrice
                    exitIndex = futureIndex
                    reason = "حد ضرر"
                    break
                }
                if (candle.high >= targetPrice) {
                    rawExit = targetPrice
                    exitIndex = futureIndex
                    reason = "حد سود"
                    break
                }
                val futureQuote = IranStockQuote(
                    insCode = instrument.insCode,
                    lastPrice = candle.close,
                    closingPrice = candle.close,
                    priceChange = 0.0,
                    changePercent = 0.0,
                    volume = candle.volume.toLong().coerceAtLeast(0L),
                    value = candle.close * candle.volume,
                    tradeCount = 0L,
                    state = "historical"
                )
                val futureAnalysis = IranStockTechnicalAnalyzer.analyze(
                    instrument, futureQuote, candles.subList(0, futureIndex + 1)
                )
                if (futureAnalysis?.baseSignal == "SELL" && futureAnalysis.score >= 65) {
                    rawExit = candle.close
                    exitIndex = futureIndex
                    reason = "تغییر سیگنال"
                    break
                }
            }
            if (exitIndex < 0) {
                exitIndex = lastExitIndex
                rawExit = candles[exitIndex].close
            }

            val exitPrice = rawExit * (1.0 - slip)
            val exitGross = exitPrice * quantity
            val exitFee = exitGross * sellFeeRate
            val proceeds = exitGross - exitFee
            val netProfit = IranBacktestMath.netProfit(
                quantity, entryPrice, exitPrice, buyFeeRate, sellFeeRate
            ) ?: return null
            if (!listOf(entryPrice, exitPrice, entryFee, exitFee, netProfit).all { it.isFinite() }) return null
            cash += netProfit
            if (cash < 0.0) cash = 0.0
            val equity = cash
            peakEquity = max(peakEquity, equity)
            val drawdown = if (peakEquity > 0.0) (peakEquity - equity) / peakEquity * 100.0 else 0.0
            maxDrawdown = max(maxDrawdown, drawdown)

            trades.add(
                IranStockBacktestTrade(
                    symbol = instrument.symbol,
                    signalDate = signalCandle.date,
                    entryDate = entryCandle.date,
                    exitDate = candles[exitIndex].date,
                    entryPrice = entryPrice,
                    exitPrice = exitPrice,
                    quantity = quantity,
                    entryFee = entryFee,
                    exitFee = exitFee,
                    netProfit = netProfit,
                    exitReason = reason
                )
            )
            index = exitIndex + 1
        }

        val wins = trades.count { it.netProfit > 0.0 }
        val losses = trades.count { it.netProfit < 0.0 }
        val grossWins = trades.filter { it.netProfit > 0.0 }.sumOf { it.netProfit }
        val grossLosses = -trades.filter { it.netProfit < 0.0 }.sumOf { it.netProfit }
        val net = cash - initialCapital
        return IranStockBacktestResult(
            initialCapital = initialCapital,
            finalCapital = cash,
            netProfit = net,
            returnPercent = net / initialCapital * 100.0,
            totalTrades = trades.size,
            winningTrades = wins,
            losingTrades = losses,
            winRatePercent = if (trades.isEmpty()) 0.0 else wins * 100.0 / trades.size,
            profitFactor = if (grossLosses > 0.0) grossWins / grossLosses else null,
            maxDrawdownPercent = maxDrawdown,
            trades = trades,
            assumptions = listOf(
                "فقط موقعیت خرید؛ فروش استقراضی شبیه‌سازی نمی‌شود.",
                "سیگنال در پایان روز و ورود در بازشدن جلسه بعد محاسبه می‌شود.",
                "اگر حد ضرر و سود در یک کندل لمس شوند، حد ضرر مقدم است.",
                "کارمزد و لغزش قیمت فرضی و قابل تنظیم هستند.",
                "صف سفارش، دامنه نوسان، حجم مبنا، اندازه سفارش و تعطیلات رسمی مدل نشده‌اند.",
                "تسویه T+2 و محدودیت نقدینگی بین فروش و خرید بعدی در این نسخه مدل نشده است."
            )
        )
    }
}
