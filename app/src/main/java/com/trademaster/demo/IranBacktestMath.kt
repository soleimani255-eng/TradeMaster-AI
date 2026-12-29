package com.trademaster.demo

import kotlin.math.min

data class IranBacktestPositionSizing(
    val quantity: Long,
    val estimatedLossPerShareAtStop: Double
)

/** Pure financial arithmetic shared by the backtester and deterministic checks. */
object IranBacktestMath {
    fun sizePosition(
        cash: Double,
        riskPercent: Double,
        entryPrice: Double,
        stopPrice: Double,
        buyFeeRate: Double,
        sellFeeRate: Double,
        slippageRatePerSide: Double
    ): IranBacktestPositionSizing? {
        val inputs = listOf(cash, riskPercent, entryPrice, stopPrice,
            buyFeeRate, sellFeeRate, slippageRatePerSide)
        if (inputs.any { !it.isFinite() } || cash <= 0.0 ||
            riskPercent !in 0.1..5.0 || entryPrice <= 0.0 ||
            stopPrice <= 0.0 || stopPrice >= entryPrice ||
            buyFeeRate !in 0.0..0.02 || sellFeeRate !in 0.0..0.03 ||
            slippageRatePerSide !in 0.0..0.02) return null

        val entryCostPerShare = entryPrice * (1.0 + buyFeeRate)
        val stopFillPrice = stopPrice * (1.0 - slippageRatePerSide)
        val stopProceedsPerShare = stopFillPrice * (1.0 - sellFeeRate)
        val riskPerShare = entryCostPerShare - stopProceedsPerShare
        if (!entryCostPerShare.isFinite() || !riskPerShare.isFinite() ||
            entryCostPerShare <= 0.0 || riskPerShare <= 0.0) return null

        val riskBudget = cash * riskPercent / 100.0
        if (!riskBudget.isFinite() || riskBudget <= 0.0) return null
        val riskShares = (riskBudget / riskPerShare).toLong()
        val cashShares = (cash / entryCostPerShare).toLong()
        val quantity = min(riskShares, cashShares)
        if (quantity <= 0L) return null
        return IranBacktestPositionSizing(quantity, riskPerShare)
    }

    fun netProfit(
        quantity: Long,
        entryPrice: Double,
        exitPrice: Double,
        buyFeeRate: Double,
        sellFeeRate: Double
    ): Double? {
        if (quantity <= 0L || listOf(entryPrice, exitPrice, buyFeeRate, sellFeeRate)
                .any { !it.isFinite() } || entryPrice <= 0.0 || exitPrice <= 0.0 ||
            buyFeeRate !in 0.0..0.02 || sellFeeRate !in 0.0..0.03) return null
        val entryGross = entryPrice * quantity
        val exitGross = exitPrice * quantity
        val debit = entryGross * (1.0 + buyFeeRate)
        val proceeds = exitGross * (1.0 - sellFeeRate)
        val result = proceeds - debit
        return result.takeIf { it.isFinite() }
    }

    fun drawdownPercent(peakEquity: Double, equity: Double): Double? {
        if (!peakEquity.isFinite() || !equity.isFinite() ||
            peakEquity <= 0.0 || equity < 0.0) return null
        return ((peakEquity - equity).coerceAtLeast(0.0) / peakEquity * 100.0)
            .takeIf { it.isFinite() }
    }

    /** Caps requested per-trade risk by the remaining aggregate daily loss budget. */
    fun allowedEntryRiskPercent(
        requestedRiskPercent: Double,
        remainingRiskBudget: Double,
        currentEquity: Double
    ): Double? {
        if (listOf(requestedRiskPercent, remainingRiskBudget, currentEquity).any { !it.isFinite() } ||
            requestedRiskPercent !in 0.1..5.0 || remainingRiskBudget < 0.0 || currentEquity <= 0.0) {
            return null
        }
        val budgetPercent = remainingRiskBudget / currentEquity * 100.0
        if (!budgetPercent.isFinite()) return null
        return min(requestedRiskPercent, budgetPercent).takeIf { it.isFinite() }
    }

    /** Loss capacity left for new positions after current drawdown and open stop risk. */
    fun remainingDailyRiskBudget(
        startEquity: Double,
        currentEquity: Double,
        dailyLossLimitPercent: Double,
        openStopRisk: Double
    ): Double? {
        if (listOf(startEquity, currentEquity, dailyLossLimitPercent, openStopRisk).any { !it.isFinite() } ||
            startEquity <= 0.0 || currentEquity < 0.0 ||
            dailyLossLimitPercent !in 0.1..10.0 || openStopRisk < 0.0) return null
        val dailyBudget = startEquity * dailyLossLimitPercent / 100.0
        val drawdownUsed = (startEquity - currentEquity).coerceAtLeast(0.0)
        return (dailyBudget - drawdownUsed - openStopRisk).coerceAtLeast(0.0)
            .takeIf { it.isFinite() }
    }

    /** Conservative incremental loss from current liquidation value down to stop liquidation value. */
    fun positionStopRisk(
        quantity: Double,
        currentPrice: Double,
        stopPrice: Double,
        sellFeeRate: Double,
        slippageRatePerSide: Double
    ): Double? {
        if (listOf(quantity, currentPrice, stopPrice, sellFeeRate, slippageRatePerSide).any { !it.isFinite() } ||
            quantity <= 0.0 || currentPrice <= 0.0 || stopPrice <= 0.0 ||
            sellFeeRate !in 0.0..0.03 || slippageRatePerSide !in 0.0..0.02) return null
        val liquidationFactor = (1.0 - slippageRatePerSide) * (1.0 - sellFeeRate)
        val currentValue = quantity * currentPrice * liquidationFactor
        val stopValue = quantity * stopPrice * liquidationFactor
        return (currentValue - stopValue).coerceAtLeast(0.0).takeIf { it.isFinite() }
    }
}
