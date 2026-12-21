package com.trademaster.demo

import kotlin.math.abs
import kotlin.math.max

data class CryptoBacktestTrade(
    val side: SignalType,
    val signalTime: Long,
    val entryTime: Long,
    val exitTime: Long,
    val entryPrice: Double,
    val exitPrice: Double,
    val quantity: Double,
    val netProfit: Double,
    val riskAmount: Double,
    val exitReason: String
)

data class CryptoBacktestResult(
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
    val averageTradeProfit: Double,
    val averageRMultiple: Double,
    val trades: List<CryptoBacktestTrade>
)

/**
 * Walk-forward simulation. A signal is calculated only from candles already closed;
 * entry is at the following candle open. If SL and TP are both touched in one candle,
 * the stop is assumed to execute first (conservative assumption).
 */
object CryptoBacktester {

    fun run(
        sourceCandles: List<MarketCandle>,
        initialCapital: Double = 10_000.0,
        riskPercent: Double = 1.0,
        feePercent: Double = 0.1,
        slippagePercent: Double = 0.05,
        minimumSignalScore: Int = 65,
        maxHoldingCandles: Int = 48
    ): CryptoBacktestResult? {
        if (!initialCapital.isFinite() || initialCapital <= 0.0 ||
            !riskPercent.isFinite() || riskPercent <= 0.0 || riskPercent > 5.0 ||
            !feePercent.isFinite() || feePercent < 0.0 || feePercent > 2.0 ||
            !slippagePercent.isFinite() || slippagePercent < 0.0 || slippagePercent > 2.0 ||
            minimumSignalScore !in 50..100 || maxHoldingCandles < 1
        ) return null

        val now = System.currentTimeMillis()
        val candles = sourceCandles.filter { it.closeTime < now }.sortedBy { it.openTime }
        if (candles.size < 100) return null
        if (candles.any {
                !it.open.isFinite() || !it.high.isFinite() ||
                    !it.low.isFinite() || !it.close.isFinite() ||
                    !it.volume.isFinite() || it.open <= 0.0 ||
                    it.low <= 0.0 || it.high < maxOf(it.open, it.close) ||
                    it.low > minOf(it.open, it.close) || it.volume < 0.0
            }) return null

        var equity = initialCapital
        var peakEquity = initialCapital
        var maxDrawdown = 0.0
        var index = 60
        val trades = mutableListOf<CryptoBacktestTrade>()
        val slip = slippagePercent / 100.0
        val fee = feePercent / 100.0

        while (index < candles.size - 1) {
            val signalCandle = candles[index]
            if (signalCandle.closeTime >= System.currentTimeMillis()) {
                index++
                continue
            }
            val analysis = CryptoSignalAnalyzer.analyze(
                "BACKTEST",
                candles.subList(0, index + 1),
                requireFreshData = false
            )
            if (analysis == null ||
                analysis.result.score < minimumSignalScore ||
                analysis.result.type == SignalType.HOLD
            ) {
                index++
                continue
            }

            val side = analysis.result.type
            val stop = analysis.result.stopLoss
            val target = analysis.result.takeProfit
            if (stop == null || target == null) {
                index++
                continue
            }
            val next = candles[index + 1]
            val rawEntry = next.open
            val entry = if (side == SignalType.BUY) rawEntry * (1.0 + slip)
                else rawEntry * (1.0 - slip)
            val validLevels = if (side == SignalType.BUY) {
                stop < rawEntry && rawEntry < target && stop < entry && target > entry
            } else {
                target < rawEntry && rawEntry < stop && stop > entry && target < entry
            }
            if (!validLevels) {
                index++
                continue
            }

            val riskPerUnit = abs(entry - stop)
            if (riskPerUnit <= 0.0) {
                index++
                continue
            }
            val riskBudget = equity * riskPercent / 100.0
            val quantity = minOf(riskBudget / riskPerUnit, equity / entry)
            if (!quantity.isFinite() || quantity <= 0.0) {
                index++
                continue
            }
            val riskAmount = riskPerUnit * quantity

            var exitRaw = 0.0
            var exitIndex = -1
            var exitReason = "حداکثر زمان نگهداری"
            val lastIndex = minOf(candles.lastIndex, index + maxHoldingCandles)
            for (futureIndex in (index + 1)..lastIndex) {
                val candle = candles[futureIndex]
                if (side == SignalType.BUY) {
                    if (candle.open <= stop || candle.low <= stop) {
                        exitRaw = if (candle.open <= stop) candle.open else stop
                        exitIndex = futureIndex
                        exitReason = "حد ضرر"
                        break
                    }
                    if (candle.high >= target) {
                        exitRaw = target
                        exitIndex = futureIndex
                        exitReason = "حد سود"
                        break
                    }
                } else {
                    if (candle.open >= stop || candle.high >= stop) {
                        exitRaw = if (candle.open >= stop) candle.open else stop
                        exitIndex = futureIndex
                        exitReason = "حد ضرر"
                        break
                    }
                    if (candle.low <= target) {
                        exitRaw = target
                        exitIndex = futureIndex
                        exitReason = "حد سود"
                        break
                    }
                }
            }
            if (exitIndex < 0) {
                exitIndex = lastIndex
                exitRaw = candles[exitIndex].close
            }

            val exit = if (side == SignalType.BUY) exitRaw * (1.0 - slip)
                else exitRaw * (1.0 + slip)
            val gross = if (side == SignalType.BUY) {
                (exit - entry) * quantity
            } else {
                (entry - exit) * quantity
            }
            val fees = (entry * quantity + exit * quantity) * fee
            val net = gross - fees
            val entryTime = next.openTime
            val exitTime = candles[exitIndex].closeTime

            trades.add(
                CryptoBacktestTrade(
                    side = side,
                    signalTime = signalCandle.closeTime,
                    entryTime = entryTime,
                    exitTime = exitTime,
                    entryPrice = entry,
                    exitPrice = exit,
                    quantity = quantity,
                    netProfit = net,
                    riskAmount = riskAmount,
                    exitReason = exitReason
                )
            )
            equity += net
            peakEquity = max(peakEquity, equity)
            val drawdown = if (peakEquity > 0.0) {
                (peakEquity - equity) / peakEquity * 100.0
            } else 0.0
            maxDrawdown = max(maxDrawdown, drawdown)
            index = exitIndex + 1
        }

        val wins = trades.count { it.netProfit > 0.0 }
        val losses = trades.count { it.netProfit < 0.0 }
        val grossProfit = trades.filter { it.netProfit > 0.0 }.sumOf { it.netProfit }
        val grossLoss = -trades.filter { it.netProfit < 0.0 }.sumOf { it.netProfit }
        val netProfit = equity - initialCapital
        val profitFactor = when {
            grossLoss > 0.0 -> grossProfit / grossLoss
            grossProfit > 0.0 -> null
            else -> null
        }
        val averageR = if (trades.isNotEmpty()) {
            trades.map { if (it.riskAmount > 0.0) it.netProfit / it.riskAmount else 0.0 }.average()
        } else 0.0

        return CryptoBacktestResult(
            initialCapital = initialCapital,
            finalCapital = equity,
            netProfit = netProfit,
            returnPercent = netProfit / initialCapital * 100.0,
            totalTrades = trades.size,
            winningTrades = wins,
            losingTrades = losses,
            winRatePercent = if (trades.isEmpty()) 0.0 else wins * 100.0 / trades.size,
            profitFactor = profitFactor,
            maxDrawdownPercent = maxDrawdown,
            averageTradeProfit = if (trades.isEmpty()) 0.0 else netProfit / trades.size,
            averageRMultiple = averageR,
            trades = trades
        )
    }
}
