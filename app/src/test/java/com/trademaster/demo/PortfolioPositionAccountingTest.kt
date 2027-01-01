package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PortfolioPositionAccountingTest {
    private fun close(expected: Double, actual: Double, tolerance: Double = 1e-7) {
        assertEquals(expected, actual, tolerance)
    }

    @Test
    fun multipleBuysCalculateWeightedAverageIncludingAcquisitionFees() {
        val first = PortfolioPositionAccounting.buy(
            PortfolioPositionBalance(), quantity = 10.0, price = 100.0, fee = 10.0
        )!!
        val second = PortfolioPositionAccounting.buy(
            first.balance, quantity = 20.0, price = 130.0, fee = 20.0
        )!!
        close(30.0, second.balance.quantity)
        close(3_630.0, second.balance.costBasis)
        close(121.0, second.balance.averageCost)
        close(0.0, second.realizedPnl)
    }

    @Test
    fun partialSaleAllocatesWeightedCostAndSaleFeeToRealizedPnl() {
        val bought = PortfolioPositionAccounting.buy(
            PortfolioPositionBalance(), 10.0, 100.0, 10.0
        )!!
        val sold = PortfolioPositionAccounting.sell(
            bought.balance, quantity = 4.0, price = 130.0, fee = 5.0
        )!!
        close(6.0, sold.balance.quantity)
        close(606.0, sold.balance.costBasis)
        close(101.0, sold.balance.averageCost)
        close(111.0, sold.realizedPnl)
    }

    @Test
    fun multiplePartialSalesAndFinalSaleReconcileToNetRealizedPnl() {
        val firstBuy = PortfolioPositionAccounting.buy(
            PortfolioPositionBalance(), 10.0, 100.0, 10.0
        )!!
        val secondBuy = PortfolioPositionAccounting.buy(
            firstBuy.balance, 10.0, 120.0, 10.0
        )!!
        val firstSell = PortfolioPositionAccounting.sell(
            secondBuy.balance, 5.0, 130.0, 5.0
        )!!
        val secondSell = PortfolioPositionAccounting.sell(
            firstSell.balance, 7.0, 110.0, 7.0
        )!!
        val finalSell = PortfolioPositionAccounting.sell(
            secondSell.balance, 8.0, 140.0, 8.0
        )!!

        close(0.0, finalSell.balance.quantity)
        close(0.0, finalSell.balance.costBasis)
        close(5.0 * 130.0 - 5.0 - 5.0 * 111.0, firstSell.realizedPnl)
        close(7.0 * 110.0 - 7.0 - 7.0 * 111.0, secondSell.realizedPnl)
        close(8.0 * 140.0 - 8.0 - 8.0 * 111.0, finalSell.realizedPnl)
        close(5.0 * 130.0 - 5.0 + 7.0 * 110.0 - 7.0 + 8.0 * 140.0 - 8.0 - 2_220.0,
            firstSell.realizedPnl + secondSell.realizedPnl + finalSell.realizedPnl)
    }

    @Test
    fun sellingAllSharesRemovesResidualFloatingPointCost() {
        val bought = PortfolioPositionAccounting.buy(
            PortfolioPositionBalance(), 3.0, 100.0, 1.0
        )!!
        val sold = PortfolioPositionAccounting.sell(bought.balance, 3.0, 110.0, 1.0)!!
        close(0.0, sold.balance.quantity)
        close(0.0, sold.balance.costBasis)
        close(27.0, sold.realizedPnl)
    }

    @Test
    fun invalidQuantityFeeAndInsufficientHoldingsAreRejected() {
        assertNull(PortfolioPositionAccounting.buy(PortfolioPositionBalance(), 0.0, 100.0, 0.0))
        assertNull(PortfolioPositionAccounting.buy(PortfolioPositionBalance(), 1.0, 100.0, Double.NaN))
        val bought = PortfolioPositionAccounting.buy(PortfolioPositionBalance(), 2.0, 100.0, 1.0)!!
        assertNull(PortfolioPositionAccounting.sell(bought.balance, 3.0, 120.0, 1.0))
        assertNull(PortfolioPositionAccounting.sell(bought.balance, 2.0 + 1e-9, 120.0, 1.0))
        assertNull(PortfolioPositionAccounting.sell(bought.balance, 1.0, 120.0, 120.0))
    }

    @Test
    fun arithmeticOverflowIsRejectedWithoutMutatingPriorBalance() {
        val original = PortfolioPositionBalance(1.0, 100.0)
        assertNull(PortfolioPositionAccounting.buy(original, Double.MAX_VALUE, 2.0, 0.0))
        assertNull(PortfolioPositionAccounting.buy(
            PortfolioPositionBalance(), Double.MAX_VALUE, Double.MAX_VALUE, 0.0
        ))
        close(1.0, original.quantity)
        close(100.0, original.costBasis)
    }

    @Test
    fun saleResultIsNotNullForValidPartialSale() {
        val bought = PortfolioPositionAccounting.buy(PortfolioPositionBalance(), 5.0, 100.0, 5.0)
        assertNotNull(bought)
        assertNotNull(PortfolioPositionAccounting.sell(bought!!.balance, 2.0, 120.0, 2.0))
    }
}
