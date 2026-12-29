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
    fun malformedSettlementAndFinancialValuesAreRejected() {
        assertNull(PaperLedgerAccounting.settle(-1.0, emptyList(), 100L))
        assertNull(PaperLedgerAccounting.settle(10.0, listOf(PaperPendingSettlement(Double.NaN, 20L)), 100L))
        assertNull(PaperLedgerAccounting.netRealizedPnl(100.0, 1.0, 50.0, 51.0))
        assertNull(PaperLedgerAccounting.netRealizedPnl(Double.POSITIVE_INFINITY, 0.0, 50.0, 0.0))
    }
}
