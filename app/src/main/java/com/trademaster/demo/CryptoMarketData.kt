package com.trademaster.demo

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class MarketCandle(
    val openTime: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val closeTime: Long
)

data class MarketTicker24h(
    val symbol: String,
    val lastPrice: Double,
    val priceChange: Double,
    val priceChangePercent: Double,
    val highPrice: Double,
    val lowPrice: Double,
    val baseVolume: Double,
    val quoteVolume: Double
)

object CryptoMarketData {

    private const val BASE_URL = "https://data-api.binance.vision/api/v3/klines"
    private val supportedIntervals = setOf(
        "1m", "3m", "5m", "15m", "30m", "1h", "2h", "4h",
        "6h", "8h", "12h", "1d", "3d", "1w", "1M"
    )

    fun fetch24hTicker(
        symbol: String,
        callback: (MarketTicker24h?, String?) -> Unit
    ) {
        Thread({
            var connection: HttpURLConnection? = null
            try {
                val safeSymbol = symbol.trim().uppercase(Locale.ROOT)
                require(safeSymbol.matches(Regex("[A-Z0-9]{5,20}"))) {
                    "نماد رمزارز معتبر نیست."
                }
                val requestUrl =
                    "https://data-api.binance.vision/api/v3/ticker/24hr?symbol=$safeSymbol"
                connection = URL(requestUrl).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 10000
                connection.readTimeout = 12000
                connection.useCaches = false
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "TradeMasterAI/1.0")
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("خطای دریافت آمار ۲۴ ساعته: HTTP $code")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val ticker = MarketTicker24h(
                    symbol = json.getString("symbol"),
                    lastPrice = json.getString("lastPrice").toDouble(),
                    priceChange = json.getString("priceChange").toDouble(),
                    priceChangePercent = json.getString("priceChangePercent").toDouble(),
                    highPrice = json.getString("highPrice").toDouble(),
                    lowPrice = json.getString("lowPrice").toDouble(),
                    baseVolume = json.getString("volume").toDouble(),
                    quoteVolume = json.getString("quoteVolume").toDouble()
                )
                val values = listOf(
                    ticker.lastPrice, ticker.priceChange,
                    ticker.priceChangePercent, ticker.highPrice,
                    ticker.lowPrice, ticker.baseVolume, ticker.quoteVolume
                )
                if (values.any { !it.isFinite() } ||
                    ticker.lastPrice <= 0.0 || ticker.highPrice < ticker.lowPrice ||
                    ticker.lowPrice <= 0.0 || ticker.baseVolume < 0.0 ||
                    ticker.quoteVolume < 0.0
                ) throw IllegalStateException("آمار ۲۴ ساعته نامعتبر است.")
                Handler(Looper.getMainLooper()).post { callback(ticker, null) }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post {
                    callback(null, e.message ?: "خطا در دریافت آمار بازار")
                }
            } finally {
                connection?.disconnect()
            }
        }, "TradeMaster-Ticker24h").start()
    }

    fun fetchKlines(
        symbol: String,
        interval: String = "1h",
        limit: Int = 100,
        callback: (List<MarketCandle>?, String?) -> Unit
    ) {
        Thread({
            val safeSymbol: String
            try {
                safeSymbol = symbol.trim().uppercase(Locale.ROOT)
                require(safeSymbol.matches(Regex("[A-Z0-9]{5,20}"))) {
                    "نماد رمزارز معتبر نیست."
                }
                require(interval in supportedIntervals) {
                    "بازه زمانی پشتیبانی نمی‌شود."
                }
                require(limit in 2..1000) {
                    "تعداد کندل باید بین ۲ تا ۱۰۰۰ باشد."
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post {
                    callback(null, e.message ?: "پارامترهای درخواست معتبر نیستند.")
                }
                return@Thread
            }

            var lastError: Exception? = null
            for (attempt in 0..2) {
                var connection: HttpURLConnection? = null
                try {
                    val requestUrl = "$BASE_URL?symbol=$safeSymbol&interval=$interval&limit=$limit"
                    connection = URL(requestUrl).openConnection() as HttpURLConnection
                    connection.requestMethod = "GET"
                    connection.connectTimeout = 12000
                    connection.readTimeout = 15000
                    connection.useCaches = false
                    connection.instanceFollowRedirects = true
                    connection.setRequestProperty("Accept", "application/json")
                    connection.setRequestProperty("User-Agent", "TradeMasterAI/1.0")

                    val responseCode = connection.responseCode
                    if (responseCode != HttpURLConnection.HTTP_OK) {
                        val errorBody = try {
                            connection.errorStream?.bufferedReader()?.use { it.readText() }
                        } catch (_: Exception) {
                            null
                        }
                        val detail = errorBody?.take(180)?.takeIf { it.isNotBlank() }
                        throw IllegalStateException(
                            detail ?: "خطای دریافت اطلاعات بازار: HTTP $responseCode"
                        )
                    }

                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONArray(response)
                    if (json.length() == 0) {
                        throw IllegalStateException("داده‌ای برای این نماد دریافت نشد.")
                    }

                    val candles = ArrayList<MarketCandle>(json.length())
                    for (i in 0 until json.length()) {
                        val item = json.getJSONArray(i)
                        if (item.length() < 7) {
                            throw IllegalStateException("ساختار اطلاعات کندل نامعتبر است.")
                        }
                        val candle = MarketCandle(
                            openTime = item.getLong(0),
                            open = item.getString(1).toDouble(),
                            high = item.getString(2).toDouble(),
                            low = item.getString(3).toDouble(),
                            close = item.getString(4).toDouble(),
                            volume = item.getString(5).toDouble(),
                            closeTime = item.getLong(6)
                        )
                        val validNumbers = listOf(
                            candle.open, candle.high, candle.low,
                            candle.close, candle.volume
                        ).all { it.isFinite() }
                        if (!validNumbers || candle.open <= 0.0 ||
                            candle.low <= 0.0 || candle.close <= 0.0 ||
                            candle.high < candle.low ||
                            candle.high < maxOf(candle.open, candle.close) ||
                            candle.low > minOf(candle.open, candle.close) ||
                            candle.volume < 0.0 ||
                            candle.closeTime < candle.openTime
                        ) {
                            throw IllegalStateException("داده نامعتبر در کندل شماره ${i + 1}.")
                        }
                        candles.add(candle)
                    }

                    val ordered = candles.sortedBy { it.openTime }
                    if (ordered.zipWithNext().any { (a, b) ->
                        b.openTime <= a.openTime || b.closeTime <= a.closeTime
                    }) {
                        throw IllegalStateException("ترتیب زمانی کندل‌های دریافتی نامعتبر است.")
                    }

                    Handler(Looper.getMainLooper()).post {
                        callback(ordered, null)
                    }
                    return@Thread
                } catch (e: Exception) {
                    lastError = e
                    if (attempt < 2) {
                        try {
                            Thread.sleep(600L * (attempt + 1))
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            lastError = e
                            break
                        }
                    }
                } finally {
                    connection?.disconnect()
                }
            }

            val error = lastError
            val message = when (error) {
                is java.net.UnknownHostException ->
                    "اتصال اینترنت یا دسترسی به سرور بازار برقرار نیست."
                is java.net.SocketTimeoutException ->
                    "پاسخ سرور بازار پس از سه تلاش بیش از حد طول کشید؛ دوباره تلاش کنید."
                else -> error?.message ?: "خطای نامشخص در دریافت اطلاعات بازار."
            }
            Handler(Looper.getMainLooper()).post {
                callback(null, message)
            }
        }, "TradeMaster-MarketData").start()
    }
}
