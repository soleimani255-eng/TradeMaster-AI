package com.trademaster.demo

import java.util.Locale
import kotlin.math.abs

enum class BrokerOrderSide { BUY, SELL }

enum class BrokerOrderRiskReason {
    APPROVED,
    INVALID_LIMITS,
    INVALID_ACCOUNT_SNAPSHOT,
    MARKET_CLOSED,
    STALE_OR_INVALID_QUOTE,
    SYMBOL_NOT_ALLOWED,
    INVALID_ORDER,
    ORDER_VALUE_LIMIT,
    DAILY_ORDER_LIMIT,
    DAILY_LOSS_LIMIT,
    PER_TRADE_RISK_LIMIT,
    INSUFFICIENT_SETTLED_CASH,
    CAPITAL_USAGE_LIMIT,
    SYMBOL_EXPOSURE_LIMIT,
    POSITION_COUNT_LIMIT,
    INSUFFICIENT_HOLDINGS
}

data class BrokerPreTradeRiskLimits(
    val dailyLossLimitPercent: Double,
    val riskPerTradePercent: Double,
    val maxCapitalUsagePercent: Double,
    val maxSymbolExposurePercent: Double,
    val maxOrderValueRial: Double,
    val maxConcurrentPositions: Int,
    val maxDailyOrders: Int,
    val allowedSymbols: Set<String>
)

data class BrokerPreTradeSnapshot(
    val accountEquityRial: Double,
    val availableSettledCashRial: Double,
    val investedValueRial: Double,
    val symbolExposureRial: Double,
    val dailyLossRial: Double,
    val dailyOrderCount: Int,
    val openPositionCount: Int,
    val ownedQuantity: Double,
    val quoteTimestampMillis: Long,
    val nowMillis: Long,
    val maxQuoteAgeMillis: Long,
    val marketOpen: Boolean,
    val lowerPriceLimitRial: Double,
    val upperPriceLimitRial: Double
)

data class BrokerOrderIntent(
    val side: BrokerOrderSide,
    val symbol: String,
    val quantity: Double,
    val limitPriceRial: Double,
    val estimatedFeeRial: Double,
    val lotSize: Double,
    val stopLossPriceRial: Double? = null
)

data class BrokerOrderRiskDecision(
    val approved: Boolean,
    val reason: BrokerOrderRiskReason
)

/**
 * Deterministic pre-trade guard for a future broker adapter.
 * It never submits orders and must run independently of AI recommendations.
 */
object BrokerPreTradeRiskGate {
    fun evaluate(
        intent: BrokerOrderIntent,
        snapshot: BrokerPreTradeSnapshot,
        limits: BrokerPreTradeRiskLimits
    ): BrokerOrderRiskDecision {
        fun reject(reason: BrokerOrderRiskReason) = BrokerOrderRiskDecision(false, reason)
        fun approve() = BrokerOrderRiskDecision(true, BrokerOrderRiskReason.APPROVED)

        if (!limits.dailyLossLimitPercent.isFinite() ||
            limits.dailyLossLimitPercent !in 0.1..5.0 ||
            !limits.riskPerTradePercent.isFinite() ||
            limits.riskPerTradePercent !in 0.1..1.0 ||
            limits.riskPerTradePercent > limits.dailyLossLimitPercent ||
            !limits.maxCapitalUsagePercent.isFinite() ||
            limits.maxCapitalUsagePercent !in 1.0..100.0 ||
            !limits.maxSymbolExposurePercent.isFinite() ||
            limits.maxSymbolExposurePercent !in 1.0..100.0 ||
            limits.maxSymbolExposurePercent > limits.maxCapitalUsagePercent ||
            !limits.maxOrderValueRial.isFinite() || limits.maxOrderValueRial <= 0.0 ||
            limits.maxConcurrentPositions !in 1..20 ||
            limits.maxDailyOrders !in 1..100 ||
            limits.allowedSymbols.isEmpty()
        ) return reject(BrokerOrderRiskReason.INVALID_LIMITS)

        val accountValues = listOf(
            snapshot.accountEquityRial,
            snapshot.availableSettledCashRial,
            snapshot.investedValueRial,
            snapshot.symbolExposureRial,
            snapshot.dailyLossRial,
            snapshot.ownedQuantity,
            snapshot.lowerPriceLimitRial,
            snapshot.upperPriceLimitRial
        )
        if (accountValues.any { !it.isFinite() || it < 0.0 } ||
            snapshot.accountEquityRial <= 0.0 ||
            snapshot.lowerPriceLimitRial <= 0.0 ||
            snapshot.upperPriceLimitRial < snapshot.lowerPriceLimitRial ||
            snapshot.dailyOrderCount < 0 || snapshot.openPositionCount < 0
        ) return reject(BrokerOrderRiskReason.INVALID_ACCOUNT_SNAPSHOT)

        if (!snapshot.marketOpen) return reject(BrokerOrderRiskReason.MARKET_CLOSED)
        if (snapshot.quoteTimestampMillis <= 0L ||
            snapshot.nowMillis <= 0L ||
            snapshot.maxQuoteAgeMillis <= 0L ||
            snapshot.quoteTimestampMillis > snapshot.nowMillis ||
            snapshot.nowMillis - snapshot.quoteTimestampMillis > snapshot.maxQuoteAgeMillis
        ) return reject(BrokerOrderRiskReason.STALE_OR_INVALID_QUOTE)

        val symbol = intent.symbol.trim().uppercase(Locale.ROOT)
        if (symbol.isEmpty()) return reject(BrokerOrderRiskReason.INVALID_ORDER)

        if (!intent.quantity.isFinite() || intent.quantity <= 0.0 ||
            !intent.limitPriceRial.isFinite() || intent.limitPriceRial <= 0.0 ||
            !intent.estimatedFeeRial.isFinite() || intent.estimatedFeeRial < 0.0 ||
            !intent.lotSize.isFinite() || intent.lotSize <= 0.0 ||
            !intent.limitPriceRial.let {
                it >= snapshot.lowerPriceLimitRial && it <= snapshot.upperPriceLimitRial
            }
        ) return reject(BrokerOrderRiskReason.INVALID_ORDER)

        val lotUnits = intent.quantity / intent.lotSize
        if (!lotUnits.isFinite() || abs(lotUnits - kotlin.math.round(lotUnits)) > 1e-8) {
            return reject(BrokerOrderRiskReason.INVALID_ORDER)
        }

        val gross = intent.quantity * intent.limitPriceRial
        val totalDebit = gross + intent.estimatedFeeRial
        if (!gross.isFinite() || gross <= 0.0 || !totalDebit.isFinite() ||
            intent.estimatedFeeRial >= gross
        ) return reject(BrokerOrderRiskReason.INVALID_ORDER)

        // These operational limits apply to every order, including risk-reducing sells.
        if (snapshot.dailyOrderCount >= limits.maxDailyOrders) {
            return reject(BrokerOrderRiskReason.DAILY_ORDER_LIMIT)
        }
        if (gross > limits.maxOrderValueRial) {
            return reject(BrokerOrderRiskReason.ORDER_VALUE_LIMIT)
        }

        if (intent.side == BrokerOrderSide.SELL) {
            return if (intent.quantity <= snapshot.ownedQuantity) approve()
            else reject(BrokerOrderRiskReason.INSUFFICIENT_HOLDINGS)
        }

        if (limits.allowedSymbols.none {
                it.trim().uppercase(Locale.ROOT) == symbol
            }) return reject(BrokerOrderRiskReason.SYMBOL_NOT_ALLOWED)

        val dailyLossPercent = snapshot.dailyLossRial / snapshot.accountEquityRial * 100.0
        if (!dailyLossPercent.isFinite() || dailyLossPercent >= limits.dailyLossLimitPercent) {
            return reject(BrokerOrderRiskReason.DAILY_LOSS_LIMIT)
        }

        val stopLoss = intent.stopLossPriceRial
        if (stopLoss == null || !stopLoss.isFinite() ||
            stopLoss <= 0.0 || stopLoss >= intent.limitPriceRial
        ) return reject(BrokerOrderRiskReason.INVALID_ORDER)

        val riskAmount = intent.quantity * (intent.limitPriceRial - stopLoss) +
            intent.estimatedFeeRial
        val allowedTradeRisk = snapshot.accountEquityRial *
            limits.riskPerTradePercent / 100.0
        val remainingDailyLoss = snapshot.accountEquityRial *
            limits.dailyLossLimitPercent / 100.0 - snapshot.dailyLossRial
        if (!riskAmount.isFinite() || riskAmount > allowedTradeRisk ||
            riskAmount > remainingDailyLoss
        ) return reject(BrokerOrderRiskReason.PER_TRADE_RISK_LIMIT)

        if (totalDebit > snapshot.availableSettledCashRial) {
            return reject(BrokerOrderRiskReason.INSUFFICIENT_SETTLED_CASH)
        }

        val projectedInvested = snapshot.investedValueRial + gross
        val projectedSymbolExposure = snapshot.symbolExposureRial + gross
        if (!projectedInvested.isFinite() ||
            projectedInvested > snapshot.accountEquityRial *
            limits.maxCapitalUsagePercent / 100.0
        ) return reject(BrokerOrderRiskReason.CAPITAL_USAGE_LIMIT)

        if (!projectedSymbolExposure.isFinite() ||
            projectedSymbolExposure > snapshot.accountEquityRial *
            limits.maxSymbolExposurePercent / 100.0
        ) return reject(BrokerOrderRiskReason.SYMBOL_EXPOSURE_LIMIT)

        if (snapshot.symbolExposureRial <= 0.0 &&
            snapshot.openPositionCount >= limits.maxConcurrentPositions
        ) return reject(BrokerOrderRiskReason.POSITION_COUNT_LIMIT)

        return approve()
    }
}
