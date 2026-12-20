package com.trademaster.demo

/**
 * محاسبات مستقل مدیریت ریسک؛ این کلاس هیچ سفارشی ثبت یا اجرا نمی‌کند.
 */
data class RiskCalculationResult(
    val type: TradeType,
    val riskAmount: Double,
    val riskPerUnit: Double,
    val quantity: Double,
    val positionValue: Double,
    val capitalUsagePercent: Double,
    val potentialProfit: Double,
    val rewardRiskRatio: Double
)

object RiskManager {

    /**
     * جهت معامله از جایگاه حد ضرر نسبت به قیمت ورود تشخیص داده می‌شود.
     * برای خرید: stop < entry < target
     * برای فروش: target < entry < stop
     */
    fun calculate(
        capital: Double,
        riskPercent: Double,
        entryPrice: Double,
        stopLoss: Double,
        takeProfit: Double
    ): RiskCalculationResult? {
        if (!capital.isFinite() || capital <= 0.0) return null
        if (!riskPercent.isFinite() || riskPercent <= 0.0 || riskPercent > 100.0) return null
        if (!entryPrice.isFinite() || entryPrice <= 0.0) return null
        if (!stopLoss.isFinite() || stopLoss <= 0.0) return null
        if (!takeProfit.isFinite() || takeProfit <= 0.0) return null

        val type = when {
            stopLoss < entryPrice && takeProfit > entryPrice -> TradeType.BUY
            stopLoss > entryPrice && takeProfit < entryPrice -> TradeType.SELL
            else -> return null
        }

        val riskPerUnit = kotlin.math.abs(entryPrice - stopLoss)
        val rewardPerUnit = kotlin.math.abs(takeProfit - entryPrice)
        if (riskPerUnit <= 0.0 || rewardPerUnit <= 0.0) return null

        val riskAmount = capital * riskPercent / 100.0
        val quantity = riskAmount / riskPerUnit
        val positionValue = quantity * entryPrice
        val potentialProfit = quantity * rewardPerUnit
        val rewardRiskRatio = rewardPerUnit / riskPerUnit
        val capitalUsagePercent = positionValue / capital * 100.0

        val values = listOf(
            riskAmount, quantity, positionValue,
            potentialProfit, rewardRiskRatio, capitalUsagePercent
        )
        if (values.any { !it.isFinite() || it < 0.0 }) return null

        return RiskCalculationResult(
            type = type,
            riskAmount = riskAmount,
            riskPerUnit = riskPerUnit,
            quantity = quantity,
            positionValue = positionValue,
            capitalUsagePercent = capitalUsagePercent,
            potentialProfit = potentialProfit,
            rewardRiskRatio = rewardRiskRatio
        )
    }
}
