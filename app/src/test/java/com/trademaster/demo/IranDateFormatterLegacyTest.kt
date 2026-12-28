package com.trademaster.demo

import org.junit.Assert.*
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class IranDateFormatterLegacyTest {
    @Test fun legacySignalTimestampUsesTehranTimezone() {
        val parsed = IranDateFormatter.parseLegacySignalTimestamp("2026/12/28 - 12:00:00")
        assertNotNull(parsed)
        val utc = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(parsed!!))
        assertEquals("2026-12-28 08:30:00", utc)
    }

    @Test fun legacySignalTimestampRejectsInvalidOrPartialDates() {
        assertNull(IranDateFormatter.parseLegacySignalTimestamp(""))
        assertNull(IranDateFormatter.parseLegacySignalTimestamp("2026/02/30 - 12:00:00"))
        assertNull(IranDateFormatter.parseLegacySignalTimestamp("2026/12/28 - 12:00:00 trailing"))
        assertNull(IranDateFormatter.parseLegacySignalTimestamp("not-a-date"))
    }
}
