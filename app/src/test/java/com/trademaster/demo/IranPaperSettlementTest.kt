package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class IranPaperSettlementTest {
    private val zone = TimeZone.getTimeZone("Asia/Tehran")

    private fun localDate(year: Int, month: Int, day: Int, hour: Int = 12): Calendar =
        Calendar.getInstance(zone, Locale.US).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

    private fun assertSettlementDate(
        from: Calendar,
        expectedYear: Int,
        expectedMonth: Int,
        expectedDay: Int
    ) {
        val due = Calendar.getInstance(zone, Locale.US).apply {
            timeInMillis = IranPaperExecutionModel.settlementDueAt(from.timeInMillis)
        }
        assertEquals(expectedYear, due.get(Calendar.YEAR))
        assertEquals(expectedMonth, due.get(Calendar.MONTH) + 1)
        assertEquals(expectedDay, due.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, due.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun wednesdaySaleSkipsThursdayAndFriday() {
        // 30 Dec 2026 is Wednesday; the next two workdays are Saturday and Sunday.
        assertSettlementDate(localDate(2026, 12, 30), 2027, 1, 3)
    }

    @Test
    fun thursdayAndFridaySalesStartCountingOnSaturday() {
        assertSettlementDate(localDate(2026, 12, 31), 2027, 1, 3)
        assertSettlementDate(localDate(2027, 1, 1), 2027, 1, 3)
    }

    @Test
    fun saturdaySaleSettlesAfterSundayAndMonday() {
        assertSettlementDate(localDate(2027, 1, 2), 2027, 1, 4)
    }

    @Test
    fun settlementTimeIsNormalizedToTehranMidnight() {
        assertSettlementDate(localDate(2026, 12, 30, 23), 2027, 1, 3)
    }
}
