package com.trademaster.demo

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class AiMarketSnapshot(
    val marketType: String,
    val symbol: String,
    val timeframe: String,
    val baseSignal: String,
    val baseScore: Int,
    val indicators: Map<String, Double>
) {
    fun toJson(): JSONObject {
        require(marketType == "crypto" || marketType == "iran_stock")
        require(symbol.isNotBlank() && symbol.length <= 24)
        require(timeframe.isNotBlank() && timeframe.length <= 12)
        require(baseSignal in setOf("BUY", "SELL", "HOLD"))
        require(baseScore in 0..100)
        require(indicators.size <= 40)
        require(indicators.values.all { it.isFinite() })

        val indicatorJson = JSONObject()
        indicators.forEach { (key, value) ->
            require(key.matches(Regex("[A-Za-z0-9_]{1,40}")))
            indicatorJson.put(key, value)
        }

        return JSONObject()
            .put("market_type", marketType)
            .put("symbol", symbol)
            .put("timeframe", timeframe)
            .put("base_signal", baseSignal)
            .put("base_score", baseScore)
            .put("indicators", indicatorJson)
    }
}

data class AiOpportunityReview(
    val direction: String,
    val strengthScore: Int,
    val priority: String,
    val summary: String,
    val bullishFactors: List<String>,
    val bearishFactors: List<String>,
    val riskFactors: List<String>,
    val invalidationConditions: List<String>
)

fun interface AiAppCheckTokenProvider {
    fun getToken(callback: (token: String?, error: String?) -> Unit)
}

object AiOpportunityService {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun analyze(
        gatewayUrl: String,
        snapshot: AiMarketSnapshot,
        tokenProvider: AiAppCheckTokenProvider,
        callback: (AiOpportunityReview?, String?) -> Unit
    ) {
        if (!gatewayUrl.startsWith("https://") || gatewayUrl.length > 300) {
            callback(null, "نشانی امن سرویس هوش مصنوعی هنوز تنظیم نشده است.")
            return
        }

        val payload = try {
            snapshot.toJson().toString()
        } catch (e: Exception) {
            callback(null, e.message ?: "اطلاعات تحلیل معتبر نیست.")
            return
        }

        tokenProvider.getToken { token, tokenError ->
            if (token.isNullOrBlank()) {
                mainHandler.post {
                    callback(null, tokenError ?: "دریافت مجوز امنیتی برنامه ناموفق بود.")
                }
                return@getToken
            }

            executor.execute {
                var connection: HttpURLConnection? = null
                try {
                    val endpoint = gatewayUrl.trimEnd('/') + "/v1/analyze"
                    connection = URL(endpoint).openConnection() as HttpURLConnection
                    connection.requestMethod = "POST"
                    connection.connectTimeout = 10000
                    connection.readTimeout = 30000
                    connection.doOutput = true
                    connection.useCaches = false
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.setRequestProperty("Accept", "application/json")
                    connection.setRequestProperty("X-Firebase-AppCheck", token)

                    connection.outputStream.use { output ->
                        output.write(payload.toByteArray(Charsets.UTF_8))
                    }

                    val status = connection.responseCode
                    val stream = if (status in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val json = JSONObject(body)

                    if (status !in 200..299) {
                        throw IllegalStateException(
                            json.optString("error").ifBlank {
                                "سرویس هوش مصنوعی پاسخ مناسبی نداد (HTTP $status)."
                            }
                        )
                    }

                    val analysis = json.getJSONObject("analysis")
                    val review = AiOpportunityReview(
                        direction = analysis.getString("direction"),
                        strengthScore = analysis.getInt("strength_score").coerceIn(0, 100),
                        priority = analysis.getString("priority"),
                        summary = analysis.getString("summary"),
                        bullishFactors = analysis.getJSONArray("bullish_factors").toStringList(),
                        bearishFactors = analysis.getJSONArray("bearish_factors").toStringList(),
                        riskFactors = analysis.getJSONArray("risk_factors").toStringList(),
                        invalidationConditions = analysis.getJSONArray("invalidation_conditions").toStringList()
                    )

                    mainHandler.post { callback(review, null) }
                } catch (e: Exception) {
                    val message = when (e) {
                        is java.net.UnknownHostException ->
                            "ارتباط اینترنت با سرور هوش مصنوعی برقرار نیست."
                        is java.net.SocketTimeoutException ->
                            "پاسخ هوش مصنوعی بیش از حد طول کشید."
                        else -> e.message ?: "خطا در دریافت تحلیل هوش مصنوعی."
                    }
                    mainHandler.post { callback(null, message) }
                } finally {
                    connection?.disconnect()
                }
            }
        }
    }

    private fun JSONArray.toStringList(): List<String> {
        return (0 until length()).mapNotNull { index ->
            optString(index).takeIf { it.isNotBlank() }
        }
    }
}
