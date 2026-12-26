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
}
