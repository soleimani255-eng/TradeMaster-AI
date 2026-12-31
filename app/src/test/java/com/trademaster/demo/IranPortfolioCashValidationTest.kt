package com.trademaster.demo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IranPortfolioCashValidationTest {
    @Test
    fun depositFeeMustBeLessThanDepositAmount() {
        assertTrue(portfolioFeeIsValid(IranPortfolioAction.DEPOSIT, 1000.0, 10.0))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.DEPOSIT, 1000.0, 1000.0))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.DEPOSIT, 1000.0, 1001.0))
    }

    @Test
    fun saleFeeMustBeLessThanSaleProceeds() {
        assertTrue(portfolioFeeIsValid(IranPortfolioAction.SELL, 1000.0, 10.0))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.SELL, 1000.0, 1000.0))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.SELL, 1000.0, 1001.0))
    }

    @Test
    fun zeroFeeIsAllowedForPositiveBuyAndWithdrawalAmounts() {
        assertTrue(portfolioFeeIsValid(IranPortfolioAction.BUY, 1000.0, 0.0))
        assertTrue(portfolioFeeIsValid(IranPortfolioAction.WITHDRAW, 1000.0, 0.0))
    }

    @Test
    fun nonFiniteOrInvalidAmountsAndFeesAreRejected() {
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.DEPOSIT, 0.0, 0.0))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.DEPOSIT, Double.NaN, 0.0))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.BUY, 1000.0, Double.POSITIVE_INFINITY))
        assertFalse(portfolioFeeIsValid(IranPortfolioAction.BUY, 1000.0, -1.0))
    }

    @Test
    fun summaryRejectsOverflowedPortfolioTotals() {
        val summary = IranPortfolioSummary(
            cash = Double.POSITIVE_INFINITY,
            holdingsValue = 0.0,
            totalAssets = Double.POSITIVE_INFINITY,
            realizedPnl = 0.0,
            unrealizedPnl = 0.0,
            totalFees = 0.0,
            netContributions = 0.0,
            totalPnl = 0.0,
            returnPercent = null,
            holdings = emptyList()
        )
        assertFalse(portfolioSummaryHasFiniteValues(summary))
    }

    @Test
    fun summaryAcceptsFiniteValuesAndNegativePnl() {
        val summary = IranPortfolioSummary(
            cash = 100.0,
            holdingsValue = 200.0,
            totalAssets = 300.0,
            realizedPnl = -10.0,
            unrealizedPnl = -5.0,
            totalFees = 2.0,
            netContributions = 315.0,
            totalPnl = -15.0,
            returnPercent = -4.7619,
            holdings = listOf(
                IranPortfolioHolding("TEST", IranAssetType.STOCK, 2.0, 100.0, 97.5, 66.6667)
            )
        )
        assertTrue(portfolioSummaryHasFiniteValues(summary))
    }

    @Test
    fun summaryRejectsNonFiniteHoldingValuation() {
        val summary = IranPortfolioSummary(
            cash = 100.0,
            holdingsValue = 0.0,
            totalAssets = 100.0,
            realizedPnl = 0.0,
            unrealizedPnl = 0.0,
            totalFees = 0.0,
            netContributions = 100.0,
            totalPnl = 0.0,
            returnPercent = 0.0,
            holdings = listOf(
                IranPortfolioHolding("TEST", IranAssetType.STOCK, Double.MAX_VALUE, 2.0, 2.0)
            )
        )
        assertFalse(portfolioSummaryHasFiniteValues(summary))
    }
    @Test
    fun transactionIntegrityRejectsMalformedFinancialRecords() {
        val validBuy = IranPortfolioTransaction(1L, IranPortfolioAction.BUY, IranAssetType.STOCK, "فولاد", 10.0, 100.0, 0.0, 1000L)
        assertTrue(portfolioTransactionIsValid(validBuy))
        assertFalse(portfolioTransactionIsValid(validBuy.copy(id = 0L)))
        assertFalse(portfolioTransactionIsValid(validBuy.copy(timestamp = 0L)))
        assertFalse(portfolioTransactionIsValid(validBuy.copy(quantity = Double.NaN)))
        assertFalse(portfolioTransactionIsValid(validBuy.copy(price = Double.POSITIVE_INFINITY)))
        assertFalse(portfolioTransactionIsValid(validBuy.copy(assetType = null)))
        assertFalse(portfolioTransactionIsValid(validBuy.copy(symbol = " ")))
    }

    @Test
    fun transactionIntegrityRejectsInvalidCashAndSaleFees() {
        val deposit = IranPortfolioTransaction(2L, IranPortfolioAction.DEPOSIT, null, "", 0.0, 100.0, 100.0, 1000L)
        val sale = IranPortfolioTransaction(3L, IranPortfolioAction.SELL, IranAssetType.STOCK, "فولاد", 1.0, 100.0, 101.0, 1000L)
        assertFalse(portfolioTransactionIsValid(deposit))
        assertFalse(portfolioTransactionIsValid(sale))
        assertTrue(portfolioTransactionIsValid(deposit.copy(fee = 1.0)))
    }

}
