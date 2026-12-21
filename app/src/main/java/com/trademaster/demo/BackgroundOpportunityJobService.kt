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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class BackgroundOpportunityJobService : JobService() {
    private val symbols = listOf(
        "BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT",
        "ADAUSDT", "DOGEUSDT", "LINKUSDT", "AVAXUSDT", "LTCUSDT"
    )
    private val intervals = listOf("15m", "1h", "4h", "1d", "1w", "1M")
    private val cancelledJobs = ConcurrentHashMap.newKeySet<Int>()
    private val runningJobs = ConcurrentHashMap<Int, Thread>()

    override fun onStartJob(params: JobParameters): Boolean {
        val jobId = params.jobId
        cancelledJobs.remove(jobId)
        val worker = Thread({
            try {
                scanMarket(jobId)
            } finally {
                runningJobs.remove(jobId)
                if (!cancelledJobs.contains(jobId)) {
                    jobFinished(params, false)
                }
            }
        }, "TradeMaster-BackgroundScan-$jobId")
        runningJobs[jobId] = worker
        worker.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val jobId = params.jobId
        cancelledJobs.add(jobId)
        runningJobs[jobId]?.interrupt()
        return true
    }

    private fun isCancelled(jobId: Int): Boolean =
        cancelledJobs.contains(jobId) || Thread.currentThread().isInterrupted

    private fun fetch(
        jobId: Int,
        symbol: String,
        interval: String
    ): List<MarketCandle>? {
        if (isCancelled(jobId)) return null
        val latch = CountDownLatch(1)
        var data: List<MarketCandle>? = null
        CryptoMarketData.fetchKlines(symbol, interval, 100) { candles, _ ->
            data = candles
            latch.countDown()
        }
        return try {
            if (latch.await(33, TimeUnit.SECONDS)) data else null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }
    }

    private fun scanMarket(jobId: Int) {
        val executor = Executors.newFixedThreadPool(6)
        try {
            val tasks = symbols.map { symbol ->
                Callable {
                    if (isCancelled(jobId)) return@Callable
                    val data = mutableMapOf<String, List<MarketCandle>>()
                    for (interval in intervals) {
                        if (isCancelled(jobId)) return@Callable
                        val candles = fetch(jobId, symbol, interval)
                        if (candles != null) data[interval] = candles
                    }
                    val multi = MultiTimeframeAnalyzer.analyze(
                        data, TradingStyle.DAY_TRADING
                    ) ?: return@Callable
                    val hourly = CryptoSignalAnalyzer.analyze(
                        symbol, data["1h"] ?: emptyList()
                    ) ?: return@Callable
                    val confirmed = multi.signalAllowed && when (multi.direction) {
                        TimeframeDirection.BULLISH -> hourly.result.type == SignalType.BUY
                        TimeframeDirection.BEARISH -> hourly.result.type == SignalType.SELL
                        TimeframeDirection.NEUTRAL -> false
                    }
                    if (confirmed && !isCancelled(jobId)) {
                        notifyIfNew(jobId, symbol, hourly)
                    }
                }
            }
            executor.invokeAll(tasks, 7, TimeUnit.MINUTES)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: Exception) {
            // One failed asset must not stop monitoring the remaining market.
        } finally {
            executor.shutdownNow()
        }
    }

    private fun notifyIfNew(
        jobId: Int,
        symbol: String,
        analysis: LiveCryptoAnalysis
    ) {
        if (isCancelled(jobId)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val prefs = getSharedPreferences("background_opportunity_alerts", MODE_PRIVATE)
        val key = "last_" + symbol
        if (analysis.candleCloseTime <= prefs.getLong(key, 0L)) return

        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channelId = "confirmed_market_opportunities"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "فرصت‌های تأییدشده بازار",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }

        val direction = if (analysis.result.type == SignalType.BUY) "خرید" else "فروش"
        val openApp = PendingIntent.getActivity(
            this, symbol.hashCode(),
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
        } else {
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("فرصت تأییدشده: $symbol")
            .setContentText("سیگنال $direction | امتیاز ${analysis.result.score} از ۱۰۰")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "نماد: $symbol\nجهت: $direction\nقیمت مرجع: ${analysis.latestPrice}" +
                        "\nحد ضرر: ${analysis.result.stopLoss}" +
                        "\nحد سود: ${analysis.result.takeProfit}" +
                        "\nاین هشدار تحلیلی است؛ معامله‌ای اجرا نشده است."
                )
            )
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()

        manager.notify(symbol.hashCode(), notification)
        prefs.edit().putLong(key, analysis.candleCloseTime).apply()
    }
}
