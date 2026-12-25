package com.trademaster.demo

import android.content.Context
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Explicitly estimated paper-execution costs. These are simulation assumptions,
 * not a statement of the exchange's current official tariff.
 */
object IranPaperExecutionModel {
    private const val SETTLEMENT_BUSINESS_DAYS = 2
    private val iranZone: TimeZone get() = TimeZone.getTimeZone("Asia/Tehran")

    fun buyFeeRate(context: Context): Double = TradeMasterProfessionalSettings.buyFeeRate(context as android.app.Activity)
    fun sellFeeRate(context: Context): Double = TradeMasterProfessionalSettings.sellFeeRate(context as android.app.Activity)
    fun slippageRate(context: Context): Double = TradeMasterProfessionalSettings.slippageRate(context as android.app.Activity)

    fun buyFill(context: Context, referencePrice: Double): Double =
        referencePrice * (1.0 + slippageRate(context))

    fun sellFill(context: Context, referencePrice: Double): Double =
        referencePrice * (1.0 - slippageRate(context))

    fun fee(grossValue: Double, rate: Double): Double =
        if (grossValue.isFinite() && grossValue > 0.0 && rate.isFinite() && rate >= 0.0)
            grossValue * rate else 0.0

    /**
     * Tehran exchange workweek is treated as Saturday through Wednesday.
     * Official market holidays are not included; this limitation is disclosed
     * in the paper ledger and reports.
     */
    fun settlementDueAt(fromMillis: Long): Long {
        val calendar = Calendar.getInstance(iranZone).apply {
            time = Date(fromMillis)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var counted = 0
        while (counted < SETTLEMENT_BUSINESS_DAYS) {
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            val day = calendar.get(Calendar.DAY_OF_WEEK)
            if (day != Calendar.THURSDAY && day != Calendar.FRIDAY) counted++
        }
        return calendar.timeInMillis
    }
}
