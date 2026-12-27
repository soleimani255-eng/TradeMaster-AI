package com.trademaster.demo

/**
 * Pure domain validation and arithmetic shared by production code and JVM regression tests.
 * No Android services, network calls, or order submission are performed here.
 */
object TradeMath {
    fun profitLoss(type: TradeType, entryPrice: Double, exitPrice: Double, quantity: Double): Double? {
        if (!entryPrice.isFinite() || entryPrice <= 0.0 ||
            !exitPrice.isFinite() || exitPrice <= 0.0 ||
            !quantity.isFinite() || quantity <= 0.0) return null
        val result = when (type) {
            TradeType.BUY -> (exitPrice - entryPrice) * quantity
            TradeType.SELL -> (entryPrice - exitPrice) * quantity
        }
        return result.takeIf { it.isFinite() }
    }
}

object OrderDraftValidator {
    fun validate(symbol: String, quantity: Double, limitPrice: Double): String? {
        val cleanSymbol = symbol.trim()
        if (!cleanSymbol.matches(Regex("[\\p{L}\\p{N}._-]{1,24}"))) {
            return "نماد معتبر نیست؛ حروف فارسی یا لاتین، عدد و . _ - مجاز است."
        }
        if (!quantity.isFinite() || quantity <= 0.0 ||
            !limitPrice.isFinite() || limitPrice <= 0.0) {
            return "تعداد و قیمت باید عددی مثبت و معتبر باشند."
        }
        val notional = quantity * limitPrice
        if (!notional.isFinite() || notional <= 0.0) {
            return "ارزش سفارش خارج از محدوده معتبر است."
        }
        return null
    }
}

object MarketCandleRules {
    fun isValid(candle: MarketCandle): Boolean {
        val values = listOf(candle.open, candle.high, candle.low, candle.close, candle.volume)
        return values.all { it.isFinite() } &&
            candle.open > 0.0 && candle.low > 0.0 && candle.close > 0.0 &&
            candle.high >= candle.low &&
            candle.high >= maxOf(candle.open, candle.close) &&
            candle.low <= minOf(candle.open, candle.close) &&
            candle.volume >= 0.0 &&
            candle.openTime >= 0L && candle.closeTime >= candle.openTime
    }

    fun isChronological(candles: List<MarketCandle>): Boolean =
        candles.zipWithNext().none { (a, b) ->
            b.openTime <= a.openTime || b.closeTime <= a.closeTime
        }
}
