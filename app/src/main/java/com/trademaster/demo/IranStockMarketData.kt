package com.trademaster.demo

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class IranStockInstrument(
    val insCode: String,
    val symbol: String,
    val name: String,
    val isin: String,
    val market: String
)

data class IranStockQuote(
    val insCode: String,
    val lastPrice: Double,
    val closingPrice: Double,
    val priceChange: Double,
    val changePercent: Double,
    val volume: Long,
    val value: Double,
    val tradeCount: Long,
    val state: String
)

data class IranStockCandle(
    val date: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

internal fun isValidIranStockQuote(quote: IranStockQuote): Boolean {
    if (!quote.insCode.matches(Regex("[0-9]{8,20}"))) return false
    if (listOf(
        quote.lastPrice, quote.closingPrice, quote.priceChange,
        quote.changePercent, quote.value
    ).any { !it.isFinite() }) return false
    return quote.lastPrice > 0.0 &&
        quote.closingPrice > 0.0 &&
        quote.volume >= 0L &&
        quote.tradeCount >= 0L &&
        quote.value >= 0.0
}

object IranStockMarketData {
    private const val BASE = "https://cdn.tsetmc.com/api"
    private val mainHandler = Handler(Looper.getMainLooper())
    private const val MAX_HISTORY_AGE_DAYS = 21L

    private fun parseTsetmcDate(value: String): Date? {
        if (!value.matches(Regex("[0-9]{8}"))) return null
        val format = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            isLenient = false
            timeZone = java.util.TimeZone.getTimeZone("Asia/Tehran")
        }
        val position = ParsePosition(0)
        val parsed = format.parse(value, position) ?: return null
        return parsed.takeIf { position.index == value.length }
    }

    private fun request(path: String): String {
        var lastError: Exception? = null
        // Keep each request bounded so a canceled paper scan does not leave
        // background network workers blocked through repeated long retries.
        for (attempt in 0..1) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$BASE$path").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 10000
                    useCaches = false
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/json,text/plain,*/*")
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                    setRequestProperty("Referer", "https://www.tsetmc.com/")
                    setRequestProperty("Origin", "https://www.tsetmc.com")
                }
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    val body = try {
                        connection.errorStream?.bufferedReader()?.use { it.readText() }
                    } catch (_: Exception) { null }
                    throw IllegalStateException(body?.take(160)?.takeIf { it.isNotBlank() }
                        ?: "پاسخ سرور بورس: HTTP $code")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                if (body.isBlank() || body.trimStart().startsWith("<")) {
                    throw IllegalStateException("سرور بورس به‌جای داده، پاسخ خالی یا صفحه وب فرستاد.")
                }
                return body
            } catch (e: Exception) {
                lastError = e
                if (attempt < 1) {
                    try { Thread.sleep(600L * (1 shl attempt)) }
                    catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            } finally {
                connection?.disconnect()
            }
        }
        throw lastError ?: IllegalStateException("ارتباط با سرور بورس برقرار نشد.")
    }

    private fun JSONObject.number(vararg keys: String): Double? {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = try {
                when (val raw = get(key)) {
                    is Number -> raw.toDouble()
                    else -> raw.toString().replace(",", "").toDoubleOrNull()
                }
            } catch (_: Exception) { null }
            if (value != null && value.isFinite()) return value
        }
        return null
    }

    private fun JSONObject.string(vararg keys: String): String {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optString(key, "").trim()
                if (value.isNotEmpty() && value != "null") return value
            }
        }
        return ""
    }

    private fun JSONObject.array(key: String): JSONArray {
        val value = optJSONArray(key)
        return value ?: JSONArray()
    }

    fun searchSymbols(query: String, callback: (List<IranStockInstrument>?, String?) -> Unit) {
        Thread({
            try {
                val clean = query.trim()
                require(clean.length in 2..40) { "برای جستجو حداقل دو نویسه وارد کنید." }
                val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
                val root = JSONObject(request("/Instrument/GetInstrumentSearch/$encoded"))
                val items = root.array("instrumentSearch")
                val results = ArrayList<IranStockInstrument>()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val code = item.string("insCode")
                    val symbol = item.string("lVal18AFC", "symbol")
                    if (code.isBlank() || symbol.isBlank()) continue
                    results.add(
                        IranStockInstrument(
                            insCode = code,
                            symbol = symbol,
                            name = item.string("lVal30", "name").ifBlank { symbol },
                            isin = item.string("cIsin"),
                            market = item.string("flowTitle").ifBlank { "بازار سرمایه" }
                        )
                    )
                }
                mainHandler.post { callback(results.distinctBy { it.insCode }, null) }
            } catch (e: Exception) {
                mainHandler.post {
                    callback(null, e.message ?: "خطا در جستجوی نمادها")
                }
            }
        }, "IranStock-Search").start()
    }

    fun fetchQuote(insCode: String, callback: (IranStockQuote?, String?) -> Unit) {
        Thread({
            try {
                require(insCode.matches(Regex("[0-9]{8,20}"))) { "شناسه نماد نامعتبر است." }
                val root = JSONObject(request("/ClosingPrice/GetClosingPriceInfo/$insCode"))
                val item = root.optJSONObject("closingPriceInfo")
                    ?: throw IllegalStateException("اطلاعات قیمت نماد در پاسخ سرور وجود ندارد.")
                val close = item.number("pClosing", "closingPrice")
                    ?: throw IllegalStateException("قیمت پایانی دریافت نشد.")
                val last = item.number("pDrCotVal", "lastPrice") ?: close
                val yesterday = item.number("priceYesterday")
                    ?: throw IllegalStateException("قیمت روز قبل دریافت نشد؛ درصد تغییر قابل محاسبه نیست.")
                val change = item.number("priceChange") ?: (close - yesterday)
                val percent = item.number("priceChangePercent")
                    ?: item.number("priceChangePercentValue")
                    ?: if (yesterday > 0.0) ((close - yesterday) / yesterday) * 100.0 else 0.0
                val quote = IranStockQuote(
                    insCode = insCode,
                    lastPrice = last,
                    closingPrice = close,
                    priceChange = change,
                    changePercent = percent,
                    volume = (item.number("qTotTran5J", "tradeVolume") ?: 0.0).toLong(),
                    value = item.number("qTotCap", "tradeValue") ?: 0.0,
                    tradeCount = (item.number("zTotTran", "tradeCount") ?: 0.0).toLong(),
                    state = item.optJSONObject("instrumentState")?.optString("cEtavalTitle", "")
                        ?.trim().orEmpty().ifBlank { "نامشخص" }
                )
                if (!isValidIranStockQuote(quote)) {
                    throw IllegalStateException("مقادیر قیمت دریافتی معتبر نیستند.")
                }
                mainHandler.post { callback(quote, null) }
            } catch (e: Exception) {
                mainHandler.post { callback(null, e.message ?: "خطا در دریافت قیمت نماد") }
            }
        }, "IranStock-Quote").start()
    }

    fun fetchDailyHistory(
        insCode: String,
        limit: Int = 250,
        callback: (List<IranStockCandle>?, String?) -> Unit
    ) {
        Thread({
            try {
                require(insCode.matches(Regex("[0-9]{8,20}"))) { "شناسه نماد نامعتبر است." }
                require(limit in 55..1000) { "تعداد داده تاریخی نامعتبر است." }
                val root = JSONObject(request("/ClosingPrice/GetClosingPriceDailyList/$insCode/$limit"))
                val items = root.array("closingPriceDaily")
                if (items.length() < 55) {
                    throw IllegalStateException("برای تحلیل تکنیکال حداقل ۵۵ روز معاملاتی معتبر لازم است.")
                }
                val candles = ArrayList<IranStockCandle>()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val close = item.number("pClosing", "closingPrice") ?: continue
                    val open = item.number("priceFirst", "firstPrice", "pFirst") ?: close
                    val high = item.number("priceMax", "maxPrice", "highPrice") ?: maxOf(open, close)
                    val low = item.number("priceMin", "minPrice", "lowPrice") ?: minOf(open, close)
                    val volume = item.number("qTotTran5J", "tradeVolume", "volume") ?: 0.0
                    val date = item.string("dEven", "date", "deven")
                    if (parseTsetmcDate(date) == null) continue
                    if (listOf(open, high, low, close, volume).any { !it.isFinite() } ||
                        open <= 0.0 || close <= 0.0 || low <= 0.0 ||
                        high < maxOf(open, close) || low > minOf(open, close) || volume < 0.0) continue
                    candles.add(IranStockCandle(date, open, high, low, close, volume))
                }
                val ordered = candles.distinctBy { it.date }.sortedBy { it.date }.takeLast(limit)
                if (ordered.size < 55) {
                    throw IllegalStateException("ساختار تاریخچه دریافتی برای تحلیل کافی یا معتبر نیست.")
                }
                val latestDate = parseTsetmcDate(ordered.last().date)
                    ?: throw IllegalStateException("تاریخ آخرین کندل معتبر نیست.")
                val ageDays = TimeUnit.MILLISECONDS.toDays(Date().time - latestDate.time)
                if (ageDays < -1L) {
                    throw IllegalStateException("تاریخچه بورس شامل تاریخ آینده است؛ داده برای تحلیل پذیرفته نشد.")
                }
                if (ageDays > MAX_HISTORY_AGE_DAYS) {
                    throw IllegalStateException("آخرین داده تاریخچه بورس قدیمی است؛ تاریخچه تازه‌تری دریافت کنید.")
                }
                mainHandler.post { callback(ordered, null) }
            } catch (e: Exception) {
                mainHandler.post { callback(null, e.message ?: "خطا در دریافت تاریخچه نماد") }
            }
        }, "IranStock-History").start()
    }

    fun formatRial(value: Double): String {
        return String.format(Locale.US, "%,.0f", value)
    }
}
