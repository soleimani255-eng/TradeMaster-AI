package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class IranStockBacktesterTest {
    private val instrument = IranStockInstrument(
        insCode = "1234567890",
        symbol = "TEST",
        name = "Test instrument",
        isin = "TEST000000",
        market = "بورس"
    )

    private fun candles(count: Int, closeAt: (Int) -> Double): List<IranStockCandle> {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran"), Locale.US).apply {
            set(2024, Calendar.JANUARY, 1, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val formatter = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Tehran")
            isLenient = false
        }
        return (0 until count).map { index ->
            val close = closeAt(index)
            val open = close - 1.0
            val candle = IranStockCandle(
                date = formatter.format(calendar.time),
                open = open,
                high = close + 2.0,
                low = open - 2.0,
                close = close,
                volume = 1_000.0
            )
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            candle
        }
    }

    private fun run(data: List<IranStockCandle>) = IranStockBacktester.run(
        instrument = instrument,
        sourceCandles = data,
        initialCapital = 100_000_000.0,
        minimumEntryScore = 70,
        maxHoldingSessions = 20
    )

    @Test
    fun persistentUptrendProducesPaperTrades() {
        val result = run(candles(140) { 1_000.0 + it * 10.0 })

        assertNotNull(result)
        assertTrue("uptrend should produce at least one BUY setup", result!!.totalTrades > 0)
        assertTrue(result.trades.all { it.quantity > 0L && it.netProfit.isFinite() })
        assertTrue(result.finalCapital.isFinite() && result.finalCapital > 0.0)
    }

    @Test
    fun persistentDowntrendDoesNotCreateLongEntries() {
        val result = run(candles(140) { 2_500.0 - it * 10.0 })

        assertNotNull(result)
        assertEquals(0, result!!.totalTrades)
        assertEquals(0.0, result.netProfit, 0.000001)
    }

    @Test
    fun sidewaysMarketDoesNotCreateLongEntries() {
        val result = run(candles(140) { 1_000.0 })

        assertNotNull(result)
        assertEquals(0, result!!.totalTrades)
        assertEquals(100_000_000.0, result.finalCapital, 0.000001)
    }

    @Test
    fun stopLossWinsWhenStopAndTargetAreBothTouchedInOneCandle() {
        val data = candles(120) { 1_000.0 + it * 10.0 }.toMutableList()
        val entryCandle = data[55]
        data[55] = entryCandle.copy(
            high = entryCandle.open * 1.10,
            low = entryCandle.open * 0.90
        )

        val result = run(data)

        assertNotNull(result)
        assertFalse(result!!.trades.isEmpty())
        assertEquals("حد ضرر", result.trades.first().exitReason)
        assertTrue(result.trades.first().netProfit < 0.0)
    }

    @Test
    fun gapBelowStopUsesTheSessionOpenAsRawExit() {
        val data = candles(120) { 1_000.0 + it * 10.0 }.toMutableList()
        val gapIndex = 56
        val original = data[gapIndex]
        val gapOpen = data[55].open * 0.90
        data[gapIndex] = original.copy(
            open = gapOpen,
            high = gapOpen * 1.01,
            low = gapOpen * 0.89,
            close = gapOpen * 0.95
        )

        val result = run(data)

        assertNotNull(result)
        val firstTrade = result!!.trades.firstOrNull()
        assertNotNull(firstTrade)
        assertEquals("حد ضرر", firstTrade!!.exitReason)
        assertEquals(data[gapIndex].date, firstTrade.exitDate)
        assertEquals(gapOpen * (1.0 - 0.0015), firstTrade.exitPrice, 0.000001)
    }

    @Test
    fun intradayLowContributesToMaximumDrawdownEvenWhenSessionClosesHigher() {
        val data = candles(120) { 1_000.0 + it * 10.0 }.toMutableList()
        val entryCandle = data[55]
        val estimatedEntry = entryCandle.open * (1.0 + 0.0015)
        data[55] = entryCandle.copy(low = estimatedEntry * 0.98)

        val result = run(data)

        assertNotNull(result)
        assertTrue(
            "maximum drawdown should include the intraday adverse move after risk-based sizing",
            result!!.maxDrawdownPercent > 0.1
        )
    }

    @Test
    fun duplicateDatesAndMalformedCandlesAreRejected() {
        val valid = candles(120) { 1_000.0 + it * 10.0 }
        assertNull(run(valid + valid[10]))
        assertNull(run(valid.toMutableList().also {
            it[80] = it[80].copy(high = it[80].low - 1.0)
        }))
        assertNull(run(valid.toMutableList().also {
            it[80] = it[80].copy(date = "20240230")
        }))
    }

    @Test
    fun insufficientHistoryAndInvalidCapitalAreRejected() {
        assertNull(run(candles(99) { 1_000.0 + it }))
        assertNull(IranStockBacktester.run(
            instrument = instrument,
            sourceCandles = candles(120) { 1_000.0 + it * 10.0 },
            initialCapital = Double.NaN
        ))
    }
}
