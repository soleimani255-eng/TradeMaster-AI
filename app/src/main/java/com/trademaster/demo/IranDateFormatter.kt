package com.trademaster.demo

import android.content.Context
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * User-facing date formatting for portfolio and trade records.
 * Epoch milliseconds remain the canonical stored value; only presentation changes.
 */
object IranDateFormatter {
    private const val PREFS = "trademaster_ui_settings"
    private const val KEY_CALENDAR = "date_calendar"
    private val tehran: TimeZone get() = TimeZone.getTimeZone("Asia/Tehran")

    fun isJalali(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CALENDAR, "jalali") != "gregorian"

    fun toggleCalendar(context: Context): Boolean {
        val next = if (isJalali(context)) "gregorian" else "jalali"
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_CALENDAR, next).commit()
    }

    fun calendarLabel(context: Context): String =
        if (isJalali(context)) "هجری شمسی" else "میلادی"

    /** Calendar-aware month key used by monthly performance reports. */
    fun monthKey(context: Context, timestamp: Long): String =
        format(context, timestamp, includeTime = false).substringBeforeLast("/")

    /**
     * Returns the current and preceding display-calendar month keys, newest first.
     * Month arithmetic is calendar-neutral because both supported calendars have
     * twelve months; only the year/month pair differs.
     */
    fun recentMonthKeys(
        context: Context,
        count: Int,
        timestamp: Long = System.currentTimeMillis()
    ): List<String> {
        if (count <= 0 || timestamp <= 0L) return emptyList()
        val calendar = Calendar.getInstance(tehran, Locale.US).apply { time = Date(timestamp) }
        var year = calendar.get(Calendar.YEAR)
        var month = calendar.get(Calendar.MONTH) + 1
        val jalali = isJalali(context)
        if (jalali) {
            val converted = gregorianToJalali(year, month, calendar.get(Calendar.DAY_OF_MONTH))
            year = converted[0]
            month = converted[1]
        }
        return (0 until count).map {
            val key = "%04d/%02d".format(Locale.US, year, month)
            month--
            if (month == 0) {
                month = 12
                year--
            }
            if (jalali) toPersianDigits(key) else key
        }
    }

    /** Parses legacy signal timestamps in Tehran time, independent of device locale/time zone. */
    fun parseLegacySignalTimestamp(value: String): Long? {
        if (value.isBlank()) return null
        val parser = java.text.SimpleDateFormat("yyyy/MM/dd - HH:mm:ss", Locale.US).apply {
            isLenient = false
            timeZone = tehran
        }
        val position = java.text.ParsePosition(0)
        val parsed = parser.parse(value, position) ?: return null
        return parsed.time.takeIf { position.index == value.length && position.errorIndex < 0 }
    }

    fun format(context: Context, timestamp: Long, includeTime: Boolean = true): String {
        if (timestamp <= 0L) return "نامشخص"
        val calendar = Calendar.getInstance(tehran, Locale.US).apply { time = Date(timestamp) }
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val date = if (isJalali(context)) {
            val j = gregorianToJalali(year, month, day)
            "%04d/%02d/%02d".format(Locale.US, j[0], j[1], j[2])
        } else {
            "%04d/%02d/%02d".format(Locale.US, year, month, day)
        }
        val full = if (includeTime) "$date %02d:%02d".format(
            Locale.US, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE)
        ) else date
        return toPersianDigits(full)
    }

    private fun toPersianDigits(value: String): String {
        val digits = charArrayOf('۰','۱','۲','۳','۴','۵','۶','۷','۸','۹')
        return buildString(value.length) {
            value.forEach { ch ->
                if (ch in '0'..'9') append(digits[ch - '0']) else append(ch)
            }
        }
    }

    // Gregorian to Jalali conversion using the 33-year/12053-day cycle.
    private fun gregorianToJalali(gy: Int, gm: Int, gd: Int): IntArray {
        val monthDays = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666L + 365L * gy +
            (gy2 + 3L) / 4L - (gy2 + 99L) / 100L +
            (gy2 + 399L) / 400L + gd + monthDays[gm - 1]
        var jy = -1595L + 33L * (days / 12053L)
        days %= 12053L
        jy += 4L * (days / 1461L)
        days %= 1461L
        if (days > 365L) {
            jy += (days - 1L) / 365L
            days = (days - 1L) % 365L
        }
        val jm: Int
        val jd: Int
        if (days < 186L) {
            jm = 1 + (days / 31L).toInt()
            jd = 1 + (days % 31L).toInt()
        } else {
            jm = 7 + ((days - 186L) / 30L).toInt()
            jd = 1 + ((days - 186L) % 30L).toInt()
        }
        return intArrayOf(jy.toInt(), jm, jd)
    }
}
