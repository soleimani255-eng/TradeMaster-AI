package com.trademaster.demo

import kotlin.math.abs

data class PaperPendingSettlement(
    val netAmount: Double,
    val settlesAtMillis: Long,
    val symbol: String = "",
    val grossAmount: Double? = null,
    val fee: Double? = null
)

data class PaperSettlementSnapshot(
    val availableCash: Double,
    val pendingAmount: Double,
    val settledAmount: Double,
    val pending: List<PaperPendingSettlement>
)

/** Pure accounting rules for paper-sale settlement and net realized P&L. */
internal object PaperLedgerAccounting {
    fun cashAfterPurchase(availableCash: Double, grossAmount: Double, fee: Double): Double? {
        if (!availableCash.isFinite() || availableCash < 0.0 ||
            !grossAmount.isFinite() || grossAmount <= 0.0 ||
            !fee.isFinite() || fee < 0.0
        ) return null
        val debit = grossAmount + fee
        if (!debit.isFinite() || debit > availableCash) return null
        return (availableCash - debit).takeIf { it.isFinite() && it >= 0.0 }
    }

    fun netSaleProceeds(grossAmount: Double, fee: Double): Double? {
        if (!grossAmount.isFinite() || grossAmount < 0.0 ||
            !fee.isFinite() || fee < 0.0 || fee > grossAmount
        ) return null
        return (grossAmount - fee).takeIf { it.isFinite() && it >= 0.0 }
    }

    fun settle(
        availableCash: Double,
        pending: List<PaperPendingSettlement>,
        nowMillis: Long
    ): PaperSettlementSnapshot? {
        if (!availableCash.isFinite() || availableCash < 0.0 || nowMillis < 0L) return null
        if (pending.any {
            val gross = it.grossAmount
            val fee = it.fee
            val incompleteMetadata = (gross == null) != (fee == null)
            val inconsistentNet = if (gross != null && fee != null) {
                val expectedNet = gross - fee
                val tolerance = maxOf(0.01, abs(expectedNet) * 1e-9)
                fee > gross || abs(it.netAmount - expectedNet) > tolerance
            } else false
            !it.netAmount.isFinite() || it.netAmount < 0.0 || it.settlesAtMillis <= 0L ||
                gross?.let { amount -> !amount.isFinite() || amount < 0.0 } == true ||
                fee?.let { amount -> !amount.isFinite() || amount < 0.0 } == true ||
                incompleteMetadata || inconsistentNet
        }) return null

        var cash = availableCash
        var settled = 0.0
        val stillPending = mutableListOf<PaperPendingSettlement>()
        pending.forEach { item ->
            if (item.settlesAtMillis <= nowMillis) {
                cash += item.netAmount
                settled += item.netAmount
            } else {
                stillPending += item
            }
        }
        if (!cash.isFinite() || !settled.isFinite()) return null
        val pendingAmount = stillPending.sumOf { it.netAmount }
        if (!pendingAmount.isFinite()) return null
        return PaperSettlementSnapshot(cash, pendingAmount, settled, stillPending)
    }

    fun netRealizedPnl(
        entryGross: Double,
        entryFee: Double,
        exitGross: Double,
        exitFee: Double
    ): Double? {
        val values = listOf(entryGross, entryFee, exitGross, exitFee)
        if (values.any { !it.isFinite() } ||
            entryGross <= 0.0 || entryFee < 0.0 ||
            exitGross < 0.0 || exitFee < 0.0 || exitFee > exitGross
        ) return null
        val result = (exitGross - exitFee) - (entryGross + entryFee)
        return result.takeIf { it.isFinite() }
    }
}
