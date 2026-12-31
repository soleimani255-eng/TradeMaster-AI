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
    fun summaryReconciliationAcceptsConsistentLedger() {
        val summary = IranPortfolioSummary(
            cash = 900.0,
            holdingsValue = 200.0,
            totalAssets = 1100.0,
            realizedPnl = 50.0,
            unrealizedPnl = 50.0,
            totalFees = 0.0,
            netContributions = 1000.0,
            totalPnl = 100.0,
            returnPercent = 10.0,
            holdings = emptyList()
        )
        assertTrue(portfolioSummaryReconciles(summary))
    }

    @Test
    fun summaryReconciliationRejectsInconsistentTotals() {
        val summary = IranPortfolioSummary(
            cash = 900.0,
            holdingsValue = 200.0,
            totalAssets = 1200.0,
            realizedPnl = 50.0,
            unrealizedPnl = 50.0,
            totalFees = 0.0,
            netContributions = 1000.0,
            totalPnl = 100.0,
            returnPercent = 10.0,
            holdings = emptyList()
        )
        assertFalse(portfolioSummaryReconciles(summary))
        assertFalse(portfolioSummaryReconciles(summary.copy(totalAssets = 1100.0, totalPnl = 90.0)))
    }

    @Test
    fun summaryReconciliationAllowsSmallFloatingPointNoise() {
        val summary = IranPortfolioSummary(
            cash = 900.0,
            holdingsValue = 200.0,
            totalAssets = 1100.005,
            realizedPnl = 50.0,
            unrealizedPnl = 50.0,
            totalFees = 0.0,
            netContributions = 1000.0,
            totalPnl = 100.0,
            returnPercent = 10.0,
            holdings = emptyList()
        )
        assertTrue(portfolioSummaryReconciles(summary))
    }

    @Test
    fun summaryReconciliationRejectsOverflowedDerivedTotals() {
        val summary = IranPortfolioSummary(
            cash = Double.MAX_VALUE,
            holdingsValue = Double.MAX_VALUE,
            totalAssets = Double.MAX_VALUE,
            realizedPnl = 0.0,
            unrealizedPnl = 0.0,
            totalFees = 0.0,
            netContributions = Double.MAX_VALUE,
            totalPnl = 0.0,
            returnPercent = null,
            holdings = emptyList()
        )
        assertFalse(portfolioSummaryReconciles(summary))
    }

}
