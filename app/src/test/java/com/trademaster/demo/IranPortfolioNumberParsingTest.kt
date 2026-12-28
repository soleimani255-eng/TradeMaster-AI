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
}
