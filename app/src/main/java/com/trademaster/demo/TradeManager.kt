
package com.trademaster.demo

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class TradeType {
    BUY, SELL
}

enum class TradeStatus {
    OPEN, CLOSED
}

data class Trade(
    val id: Long,
    val symbol: String,
    val type: TradeType,
    val entryPrice: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val quantity: Double,
    val status: TradeStatus,
    val exitPrice: Double,
    val profitLoss: Double,
    val date: String,
    val closedAtMillis: Long = 0L,
    val fees: Double = 0.0
) {
    val netProfitLoss: Double
        get() = profitLoss - fees
}

object TradeManager {

    private const val PREFS = "trademaster_trades"
    private const val KEY = "trade_list"

    private fun now(): String {
        return SimpleDateFormat(
            "yyyy/MM/dd - HH:mm:ss",
            Locale.getDefault()
        ).format(Date())
    }

    fun getTrades(prefs: android.content.SharedPreferences): List<Trade> {
        val array = try {
            JSONArray(prefs.getString(KEY, "[]"))
        } catch (e: Exception) {
            JSONArray()
        }

        val result = mutableListOf<Trade>()

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue

            try {
                result.add(
                    Trade(
                        id = item.getLong("id"),
                        symbol = item.getString("symbol"),
                        type = TradeType.valueOf(item.getString("type")),
                        entryPrice = item.getDouble("entry"),
                        stopLoss = item.getDouble("stop"),
                        takeProfit = item.getDouble("target"),
                        quantity = item.getDouble("quantity"),
                        status = TradeStatus.valueOf(item.getString("status")),
                        exitPrice = item.optDouble("exit", 0.0),
                        profitLoss = item.optDouble("pnl", 0.0),
                        date = item.optString("date", ""),
                        closedAtMillis = item.optLong("closedAtMillis", 0L),
                        fees = item.optDouble("fees", 0.0)
                    )
                )
            } catch (_: Exception) {
                continue
            }
        }

        return result
    }

    fun addTrade(
        prefs: android.content.SharedPreferences,
        symbol: String,
        type: TradeType,
        entry: Double,
        stop: Double,
        target: Double,
        quantity: Double
    ): Boolean {
        if (
            symbol.isBlank() ||
            !entry.isFinite() || entry <= 0.0 ||
            !stop.isFinite() || stop <= 0.0 ||
            !target.isFinite() || target <= 0.0 ||
            !quantity.isFinite() || quantity <= 0.0
        ) return false

        if (type == TradeType.BUY && (stop >= entry || target <= entry)) {
            return false
        }

        if (type == TradeType.SELL && (stop <= entry || target >= entry)) {
            return false
        }

        val trades = getTrades(prefs).toMutableList()

        val trade = Trade(
            id = System.currentTimeMillis(),
            symbol = symbol.trim().uppercase(Locale.ROOT),
            type = type,
            entryPrice = entry,
            stopLoss = stop,
            takeProfit = target,
            quantity = quantity,
            status = TradeStatus.OPEN,
            exitPrice = 0.0,
            profitLoss = 0.0,
            date = now(),
            closedAtMillis = 0L
        )

        trades.add(trade)
        save(prefs, trades)
        return true
    }

    fun closeTrade(
        prefs: android.content.SharedPreferences,
        id: Long,
        exitPrice: Double,
        fees: Double = 0.0
    ): Boolean {
        if (!exitPrice.isFinite() || exitPrice <= 0.0 || !fees.isFinite() || fees < 0.0) return false

        val trades = getTrades(prefs).toMutableList()
        val index = trades.indexOfFirst {
            it.id == id && it.status == TradeStatus.OPEN
        }

        if (index < 0) return false

        val trade = trades[index]

        val pnl = when (trade.type) {
            TradeType.BUY ->
                (exitPrice - trade.entryPrice) * trade.quantity

            TradeType.SELL ->
                (trade.entryPrice - exitPrice) * trade.quantity
        }

        trades[index] = trade.copy(
            status = TradeStatus.CLOSED,
            exitPrice = exitPrice,
            profitLoss = pnl,
            closedAtMillis = System.currentTimeMillis(),
            fees = fees
        )

        save(prefs, trades)
        return true
    }

    fun calculateProfitLoss(trade: Trade, currentPrice: Double): Double {
        if (!currentPrice.isFinite() || currentPrice <= 0.0) return 0.0

        return when (trade.type) {
            TradeType.BUY ->
                (currentPrice - trade.entryPrice) * trade.quantity

            TradeType.SELL ->
                (trade.entryPrice - currentPrice) * trade.quantity
        }
    }

    fun deleteTrade(
        prefs: android.content.SharedPreferences,
        id: Long
    ): Boolean {
        val trades = getTrades(prefs).toMutableList()
        val removed = trades.removeAll { it.id == id }

        if (removed) save(prefs, trades)
        return removed
    }

    private fun save(
        prefs: android.content.SharedPreferences,
        trades: List<Trade>
    ) {
        val array = JSONArray()

        trades.forEach { trade ->
            array.put(
                JSONObject().apply {
                    put("id", trade.id)
                    put("symbol", trade.symbol)
                    put("type", trade.type.name)
                    put("entry", trade.entryPrice)
                    put("stop", trade.stopLoss)
                    put("target", trade.takeProfit)
                    put("quantity", trade.quantity)
                    put("status", trade.status.name)
                    put("exit", trade.exitPrice)
                    put("pnl", trade.profitLoss)
                    put("date", trade.date)
                    put("closedAtMillis", trade.closedAtMillis)
                    put("fees", trade.fees)
                }
            )
        }

        prefs.edit().putString(KEY, array.toString()).apply()
    }
}
