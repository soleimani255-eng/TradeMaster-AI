package com.trademaster.demo

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class BackgroundOpportunityJobService : JobService() {
    private val symbols = listOf("BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT", "ADAUSDT", "DOGEUSDT", "LINKUSDT", "AVAXUSDT", "LTCUSDT")
    private val intervals = listOf("15m", "1h", "4h", "1d", "1w", "1M")

    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try { scanMarket() } finally { jobFinished(params, false) }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    private fun fetch(symbol: String, interval: String): List<MarketCandle>? {
        val latch = CountDownLatch(1)
        var data: List<MarketCandle>? = null
        CryptoMarketData.fetchKlines(symbol, interval, 100) { candles, _ ->
            data = candles
            latch.countDown()
        }
        latch.await(25, TimeUnit.SECONDS)
        return data
    }

    private fun scanMarket() {
        val executor = Executors.newFixedThreadPool(3)
        try {
            val tasks = symbols.map { symbol ->
                Callable {
                    val data = mutableMapOf<String, List<MarketCandle>>()
                    for (interval in intervals) {
                        val candles = fetch(symbol, interval) ?: break
                        data[interval] = candles
                    }
                    if (data.size != intervals.size) return@Callable
                    val multi = MultiTimeframeAnalyzer.analyze(data, TradingStyle.DAY_TRADING) ?: return@Callable
                    val hourly = CryptoSignalAnalyzer.analyze(symbol, data["1h"] ?: emptyList()) ?: return@Callable
                    val confirmed = multi.signalAllowed && when (multi.direction) {
                        TimeframeDirection.BULLISH -> hourly.result.type == SignalType.BUY
                        TimeframeDirection.BEARISH -> hourly.result.type == SignalType.SELL
                        TimeframeDirection.NEUTRAL -> false
                    }
                    if (confirmed) notifyIfNew(symbol, hourly)
                }
            }
            executor.invokeAll(tasks, 7, TimeUnit.MINUTES)
        } catch (_: Exception) {
        } finally {
            executor.shutdownNow()
        }
    }

    private fun notifyIfNew(symbol: String, analysis: LiveCryptoAnalysis) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("background_opportunity_alerts", MODE_PRIVATE)
        val key = "last_" + symbol
        if (analysis.candleCloseTime <= prefs.getLong(key, 0L)) return
        prefs.edit().putLong(key, analysis.candleCloseTime).apply()

        val manager = getSystemService(NotificationManager::class.java)
        val channelId = "confirmed_market_opportunities"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(channelId, "فرصت‌های تأییدشده بازار", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val direction = if (analysis.result.type == SignalType.BUY) "خرید" else "فروش"
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channelId) else Notification.Builder(this)
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("فرصت تأییدشده: " + symbol)
            .setContentText("سیگنال " + direction + " | امتیاز " + analysis.result.score + " از ۱۰۰")
            .setStyle(Notification.BigTextStyle().bigText("نماد: " + symbol + "\nجهت: " + direction + "\nقیمت مرجع: " + analysis.latestPrice + "\nحد ضرر: " + analysis.result.stopLoss + "\nحد سود: " + analysis.result.takeProfit + "\nاین هشدار تحلیلی است؛ معامله‌ای اجرا نشده است."))
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        manager.notify(symbol.hashCode(), notification)
    }
}
