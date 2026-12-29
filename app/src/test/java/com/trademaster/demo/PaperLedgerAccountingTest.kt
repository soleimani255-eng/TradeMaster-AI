package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperLedgerAccountingTest {
    @Test
    fun dueSettlementMovesIntoAvailableCash() {
        val result = PaperLedgerAccounting.settle(
            availableCash = 100.0,
            pending = listOf(PaperPendingSettlement(40.0, 1_000L)),
            nowMillis = 1_000L
        )
        assertEquals(140.0, result!!.availableCash, 0.000001)
        assertEquals(40.0, result.settledAmount, 0.000001)
        assertEquals(0.0, result.pendingAmount, 0.000001)
        assertTrue(result.pending.isEmpty())
    }

    @Test
    fun futureSettlementRemainsUnavailable() {
        val result = PaperLedgerAccounting.settle(
            availableCash = 100.0,
            pending = listOf(PaperPendingSettlement(75.0, 2_000L)),
            nowMillis = 1_000L
        )
        assertEquals(100.0, result!!.availableCash, 0.000001)
        assertEquals(75.0, result.pendingAmount, 0.000001)
        assertEquals(0.0, result.settledAmount, 0.000001)
    }

    @Test
    fun settledAndUnsettledAmountsAreSeparated() {
        val result = PaperLedgerAccounting.settle(
            50.0,
            listOf(
                PaperPendingSettlement(20.0, 900L),
                PaperPendingSettlement(30.0, 1_100L)
            ),
            1_000L
        )
        assertEquals(70.0, result!!.availableCash, 0.000001)
        assertEquals(30.0, result.pendingAmount, 0.000001)
        assertEquals(20.0, result.settledAmount, 0.000001)
        assertEquals(1, result.pending.size)
    }

    @Test
    fun realizedPnlIncludesEntryAndExitFeesAndSlippageAdjustedFills() {
        val pnl = PaperLedgerAccounting.netRealizedPnl(
            entryGross = 1_010.0,
            entryFee = 10.1,
            exitGross = 1_080.0,
            exitFee = 10.8
        )
        assertEquals(49.1, pnl!!, 0.000001)
    }

    @Test
    fun losingTradeRemainsNegativeAfterAllCosts() {
        val pnl = PaperLedgerAccounting.netRealizedPnl(1_000.0, 10.0, 900.0, 9.0)
        assertEquals(-119.0, pnl!!, 0.000001)
    }

    @Test
    fun purchaseSaleAndT2SettlementReconcileCashAndNetProfit() {
        val initialCash = 1_000.0
        val cashAfterBuy = PaperLedgerAccounting.cashAfterPurchase(
            availableCash = initialCash,
            grossAmount = 500.0,
            fee = 5.0
        )!!
        assertEquals(495.0, cashAfterBuy, 0.000001)

        val netSale = PaperLedgerAccounting.netSaleProceeds(
            grossAmount = 600.0,
            fee = 6.0
        )!!
        val realizedPnl = PaperLedgerAccounting.netRealizedPnl(
            entryGross = 500.0,
            entryFee = 5.0,
            exitGross = 600.0,
            exitFee = 6.0
        )!!
        assertEquals(89.0, realizedPnl, 0.000001)

        val salePending = listOf(
            PaperPendingSettlement(
                netAmount = netSale,
                settlesAtMillis = 2_000L,
                symbol = "TEST",
                grossAmount = 600.0,
                fee = 6.0
            )
        )
        val beforeT2 = PaperLedgerAccounting.settle(cashAfterBuy, salePending, 1_999L)!!
        assertEquals(495.0, beforeT2.availableCash, 0.000001)
        assertEquals(594.0, beforeT2.pendingAmount, 0.000001)
        assertEquals(initialCash + realizedPnl, beforeT2.availableCash + beforeT2.pendingAmount, 0.000001)

        val afterT2 = PaperLedgerAccounting.settle(
            beforeT2.availableCash,
            beforeT2.pending,
            2_000L
        )!!
        assertEquals(1_089.0, afterT2.availableCash, 0.000001)
        assertEquals(0.0, afterT2.pendingAmount, 0.000001)
        assertEquals(initialCash + realizedPnl, afterT2.availableCash, 0.000001)
    }

    @Test
    fun purchaseAndSaleCashHelpersRejectInvalidOrUnaffordableAmounts() {
        assertNull(PaperLedgerAccounting.cashAfterPurchase(100.0, 100.0, 1.0))
        assertNull(PaperLedgerAccounting.cashAfterPurchase(100.0, Double.NaN, 0.0))
        assertNull(PaperLedgerAccounting.netSaleProceeds(100.0, 101.0))
        assertNull(PaperLedgerAccounting.netSaleProceeds(Double.POSITIVE_INFINITY, 0.0))
    }

    @Test
    fun pendingSettlementMustReconcileGrossFeeAndNetAmounts() {
        val valid = PaperPendingSettlement(
            netAmount = 89.0,
            settlesAtMillis = 2_000L,
            symbol = "TEST",
            grossAmount = 100.0,
            fee = 11.0
        )
        assertEquals(89.0, PaperLedgerAccounting.settle(10.0, listOf(valid), 1_000L)!!.pendingAmount, 0.000001)

        val mismatchedNet = valid.copy(netAmount = 90.0)
        val excessiveFee = valid.copy(fee = 101.0)
        val missingFeeMetadata = valid.copy(fee = null)
        assertNull(PaperLedgerAccounting.settle(10.0, listOf(mismatchedNet), 1_000L))
        assertNull(PaperLedgerAccounting.settle(10.0, listOf(excessiveFee), 1_000L))
        assertNull(PaperLedgerAccounting.settle(10.0, listOf(missingFeeMetadata), 1_000L))
    }

    @Test
    fun malformedSettlementAndFinancialValuesAreRejected() {
        assertNull(PaperLedgerAccounting.settle(-1.0, emptyList(), 100L))
        assertNull(PaperLedgerAccounting.settle(10.0, listOf(PaperPendingSettlement(Double.NaN, 20L)), 100L))
        assertNull(PaperLedgerAccounting.netRealizedPnl(100.0, 1.0, 50.0, 51.0))
        assertNull(PaperLedgerAccounting.netRealizedPnl(Double.POSITIVE_INFINITY, 0.0, 50.0, 0.0))
    }

    @Test
    fun settlementRejectsOverflowAndInvalidDueTimes() {
        assertNull(
            PaperLedgerAccounting.settle(
                Double.MAX_VALUE,
                listOf(PaperPendingSettlement(Double.MAX_VALUE, 1_000L)),
                1_000L
            )
        )
        assertNull(PaperLedgerAccounting.settle(
            10.0,
            listOf(PaperPendingSettlement(1.0, 0L)),
            1_000L
        ))
        assertNull(PaperLedgerAccounting.settle(
            10.0,
            listOf(PaperPendingSettlement(1.0, 2_000L)),
            -1L
        ))
    }

    @Test
    fun pendingAggregateOverflowIsRejectedBeforeReturningSnapshot() {
        val future = 3_000L
        assertNull(
            PaperLedgerAccounting.settle(
                availableCash = 10.0,
                pending = listOf(
                    PaperPendingSettlement(Double.MAX_VALUE, future),
                    PaperPendingSettlement(Double.MAX_VALUE, future + 1L)
                ),
                nowMillis = 1_000L
            )
        )
    }

    @Test
    fun pendingProceedsMoveToCashExactlyOnceAtSettlement() {
        val pending = listOf(
            PaperPendingSettlement(
                netAmount = 94.0,
                settlesAtMillis = 2_000L,
                symbol = "TEST",
                grossAmount = 100.0,
                fee = 6.0
            )
        )
        val beforeDue = PaperLedgerAccounting.settle(25.0, pending, 1_999L)!!
        assertEquals(25.0, beforeDue.availableCash, 0.000001)
        assertEquals(94.0, beforeDue.pendingAmount, 0.000001)

        val due = PaperLedgerAccounting.settle(
            beforeDue.availableCash,
            beforeDue.pending,
            2_000L
        )!!
        assertEquals(119.0, due.availableCash, 0.000001)
        assertEquals(0.0, due.pendingAmount, 0.000001)

        val repeated = PaperLedgerAccounting.settle(
            due.availableCash,
            due.pending,
            3_000L
        )!!
        assertEquals(119.0, repeated.availableCash, 0.000001)
        assertEquals(0.0, repeated.settledAmount, 0.000001)
    }

    @Test
    fun unsettledSaleProceedsCannotFundANewPurchase() {
        val pending = listOf(
            PaperPendingSettlement(
                netAmount = 94.0,
                settlesAtMillis = 2_000L,
                symbol = "TEST",
                grossAmount = 100.0,
                fee = 6.0
            )
        )
        val beforeSettlement = PaperLedgerAccounting.settle(
            availableCash = 25.0,
            pending = pending,
            nowMillis = 1_999L
        )!!

        assertEquals(25.0, beforeSettlement.availableCash, 0.000001)
        assertEquals(94.0, beforeSettlement.pendingAmount, 0.000001)
        assertNull(
            PaperLedgerAccounting.cashAfterPurchase(
                availableCash = beforeSettlement.availableCash,
                grossAmount = 30.0,
                fee = 0.3
            )
        )

        val afterSettlement = PaperLedgerAccounting.settle(
            availableCash = beforeSettlement.availableCash,
            pending = beforeSettlement.pending,
            nowMillis = 2_000L
        )!!
        assertEquals(119.0, afterSettlement.availableCash, 0.000001)
        assertEquals(
            18.0,
            PaperLedgerAccounting.cashAfterPurchase(
                availableCash = afterSettlement.availableCash,
                grossAmount = 100.0,
                fee = 1.0
            )!!,
            0.000001
        )
    }

    @Test
    fun purchaseDebitRejectsArithmeticOverflowAndNeverReturnsNegativeCash() {
        assertNull(
            PaperLedgerAccounting.cashAfterPurchase(
                availableCash = Double.MAX_VALUE,
                grossAmount = Double.MAX_VALUE,
                fee = Double.MAX_VALUE
            )
        )
        assertNull(PaperLedgerAccounting.cashAfterPurchase(10.0, 10.0, 0.01))
        assertEquals(
            0.0,
            PaperLedgerAccounting.cashAfterPurchase(10.0, 9.0, 1.0)!!,
            0.000001
        )
    }

    @Test
    fun multipleProfitableAndLosingTradesReconcileAcrossStaggeredSettlements() {
        val initialCapital = 2_000.0
        val afterTwoPurchases = PaperLedgerAccounting.cashAfterPurchase(
            availableCash = initialCapital,
            grossAmount = 500.0,
            fee = 5.0
        )!!.let { first ->
            PaperLedgerAccounting.cashAfterPurchase(first, 500.0, 5.0)!!
        }
        assertEquals(990.0, afterTwoPurchases, 0.000001)

        val firstPnl = PaperLedgerAccounting.netRealizedPnl(500.0, 5.0, 600.0, 6.0)!!
        val secondPnl = PaperLedgerAccounting.netRealizedPnl(500.0, 5.0, 400.0, 4.0)!!
        assertEquals(89.0, firstPnl, 0.000001)
        assertEquals(-109.0, secondPnl, 0.000001)
        val cumulativeRealizedPnl = firstPnl + secondPnl
        assertEquals(-20.0, cumulativeRealizedPnl, 0.000001)

        val pendingSales = listOf(
            PaperPendingSettlement(594.0, 2_000L, "WIN", 600.0, 6.0),
            PaperPendingSettlement(396.0, 3_000L, "LOSS", 400.0, 4.0)
        )
        val afterFirstSettlement = PaperLedgerAccounting.settle(
            afterTwoPurchases,
            pendingSales,
            2_000L
        )!!
        assertEquals(1_584.0, afterFirstSettlement.availableCash, 0.000001)
        assertEquals(396.0, afterFirstSettlement.pendingAmount, 0.000001)
        assertEquals(
            initialCapital + cumulativeRealizedPnl,
            afterFirstSettlement.availableCash + afterFirstSettlement.pendingAmount,
            0.000001
        )

        val afterSecondSettlement = PaperLedgerAccounting.settle(
            afterFirstSettlement.availableCash,
            afterFirstSettlement.pending,
            3_000L
        )!!
        assertEquals(1_980.0, afterSecondSettlement.availableCash, 0.000001)
        assertEquals(0.0, afterSecondSettlement.pendingAmount, 0.000001)
        assertEquals(
            initialCapital + cumulativeRealizedPnl,
            afterSecondSettlement.availableCash,
            0.000001
        )
    }
}
