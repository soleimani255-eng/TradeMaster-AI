package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IranPortfolioAutomationInputTest {
    @Test
    fun parsesPersianAndArabicDecimalDigits() {
        assertEquals(0.5, parsePortfolioAutomationDecimal("۰٫۵")!!, 0.000001)
        assertEquals(0.5, parsePortfolioAutomationDecimal("٠٫٥")!!, 0.000001)
    }

    @Test
    fun preservesWesternDecimalCommaCompatibility() {
        assertEquals(0.5, parsePortfolioAutomationDecimal("0,5")!!, 0.000001)
        assertEquals(12.5, parsePortfolioAutomationDecimal("۱۲,۵")!!, 0.000001)
    }

    @Test
    fun treatsThreeDigitCommaGroupsAsThousands() {
        assertEquals(1000.0, parsePortfolioAutomationDecimal("۱,۰۰۰")!!, 0.000001)
        assertEquals(1000, parsePortfolioAutomationInteger("۱,۰۰۰"))
    }

    @Test
    fun parsesLocalizedIntegerFields() {
        assertEquals(3, parsePortfolioAutomationInteger("۳"))
        assertEquals(12, parsePortfolioAutomationInteger("١٢"))
    }

    @Test
    fun rejectsFractionalAndOutOfRangeIntegerValues() {
        assertNull(parsePortfolioAutomationInteger("۲٫۵"))
        assertNull(parsePortfolioAutomationInteger("2147483648"))
    }

    @Test
    fun rejectsMalformedAndNonFiniteDecimalValues() {
        assertNull(parsePortfolioAutomationDecimal(""))
        assertNull(parsePortfolioAutomationDecimal("۱٫۲٫۳"))
        assertNull(parsePortfolioAutomationDecimal("NaN"))
        assertNull(parsePortfolioAutomationDecimal("Infinity"))
    }
}
