package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MofidImportMathTest {
    @Test
    fun sumsFinitePortfolioValues() {
        assertEquals(300.0, sumMofidValues(listOf(100.0, 200.0))!!, 0.000001)
    }

    @Test
    fun rejectsNonFiniteIndividualValues() {
        assertNull(sumMofidValues(listOf(100.0, Double.NaN)))
        assertNull(sumMofidValues(listOf(Double.POSITIVE_INFINITY)))
    }

    @Test
    fun rejectsAggregateOverflow() {
        assertNull(sumMofidValues(listOf(Double.MAX_VALUE, Double.MAX_VALUE)))
    }

    @Test
    fun acceptsNegativePnlWhenAggregateIsFinite() {
        assertEquals(-25.0, sumMofidValues(listOf(-10.0, -15.0))!!, 0.000001)
    }
}
