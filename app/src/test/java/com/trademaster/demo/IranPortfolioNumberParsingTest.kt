package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IranPortfolioNumberParsingTest {
    @Test
    fun parsesPersianDigitsAndSeparators() {
        assertEquals(123456.78, parsePortfolioNumber("۱۲۳٬۴۵۶٫۷۸")!!, 0.000001)
    }

    @Test
    fun parsesArabicDigitsAndWesternSeparators() {
        assertEquals(123456.78, parsePortfolioNumber("١٢٣,٤٥٦.٧٨")!!, 0.000001)
    }

    @Test
    fun parsesPlainIntegerAndDecimal() {
        assertEquals(2500.0, parsePortfolioNumber("2,500")!!, 0.000001)
        assertEquals(12.5, parsePortfolioNumber("12.5")!!, 0.000001)
    }

    @Test
    fun rejectsBlankMalformedAndNonFiniteValues() {
        assertNull(parsePortfolioNumber(""))
        assertNull(parsePortfolioNumber("۱۲۳abc"))
        assertNull(parsePortfolioNumber("NaN"))
        assertNull(parsePortfolioNumber("Infinity"))
    }


    @Test
    fun priceFreshnessAcceptsRecentTimestampWithinThreeDays() {
        val now = 1_800_000_000_000L
        assertEquals(true, portfolioPriceIsFresh(now - 72L * 60L * 60L * 1000L, now))
        assertEquals(true, portfolioPriceIsFresh(now - 60L * 60L * 1000L, now))
    }

    @Test
    fun priceFreshnessRejectsMissingOldFutureAndInvalidTimestamps() {
        val now = 1_800_000_000_000L
        assertEquals(false, portfolioPriceIsFresh(null, now))
        assertEquals(false, portfolioPriceIsFresh(0L, now))
        assertEquals(false, portfolioPriceIsFresh(now - 72L * 60L * 60L * 1000L - 1L, now))
        assertEquals(false, portfolioPriceIsFresh(now + 1L, now))
        assertEquals(false, portfolioPriceIsFresh(now - 1L, now, 0L))
    }
}
