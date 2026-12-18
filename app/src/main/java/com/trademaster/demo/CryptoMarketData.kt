
package com.trademaster.demo

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class MarketCandle(
    val openTime: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val closeTime: Long
)

object CryptoMarketData {

    private const val BASE_URL =
        "https://data-api.binance.vision/api/v3/klines"

    fun fetchKlines(
        symbol: String,
        interval: String = "1h",
        limit: Int = 100,
        callback: (List<MarketCandle>?, String?) -> Unit
    ) {
        Thread {
            var connection: HttpURLConnection? = null

            try {
                val safeSymbol = symbol.uppercase()
                val safeInterval = interval
                val safeLimit = limit.coerceIn(2, 1000)

                val requestUrl =
                    "$BASE_URL?symbol=$safeSymbol" +
                    "&interval=$safeInterval&limit=$safeLimit"

                connection =
                    URL(requestUrl).openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty(
                    "Accept",
                    "application/json"
                )

                val responseCode = connection.responseCode

                if (responseCode != 200) {
                    throw Exception("خطای دریافت اطلاعات: HTTP $responseCode")
                }

                val response = connection.inputStream
                    .bufferedReader()
                    .use { it.readText() }

                val json = JSONArray(response)
                val candles = mutableListOf<MarketCandle>()

                for (i in 0 until json.length()) {
                    val item = json.getJSONArray(i)

                    candles.add(
                        MarketCandle(
                            openTime = item.getLong(0),
                            open = item.getString(1).toDouble(),
                            high = item.getString(2).toDouble(),
                            low = item.getString(3).toDouble(),
                            close = item.getString(4).toDouble(),
                            volume = item.getString(5).toDouble(),
                            closeTime = item.getLong(6)
                        )
                    )
                }

                Handler(Looper.getMainLooper()).post {
                    callback(candles, null)
                }

            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post {
                    callback(null, e.message ?: "خطای نامشخص")
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }
}
