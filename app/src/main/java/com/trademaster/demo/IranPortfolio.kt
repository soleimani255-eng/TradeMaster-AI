package com.trademaster.demo

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class IranAssetType { STOCK, FUND }
enum class IranPortfolioAction { BUY, SELL, DEPOSIT, WITHDRAW }

internal fun portfolioTransactionIsValid(tx: IranPortfolioTransaction): Boolean {
    if (tx.id <= 0L || tx.timestamp <= 0L || !tx.fee.isFinite() || tx.fee < 0.0) return false
    return when (tx.action) {
        IranPortfolioAction.DEPOSIT, IranPortfolioAction.WITHDRAW ->
            tx.price.isFinite() && tx.price > 0.0 && tx.fee.isFinite() && tx.fee < tx.price
        IranPortfolioAction.BUY, IranPortfolioAction.SELL -> {
            val gross = tx.quantity * tx.price
            tx.assetType != null && tx.symbol.trim().isNotEmpty() &&
                tx.quantity.isFinite() && tx.quantity > 0.0 &&
                tx.price.isFinite() && tx.price > 0.0 && gross.isFinite() &&
                (tx.action != IranPortfolioAction.SELL || tx.fee < gross)
        }
    }
}

internal fun portfolioFeeIsValid(action: IranPortfolioAction, amount: Double, fee: Double): Boolean {
    if (!amount.isFinite() || amount <= 0.0 || !fee.isFinite() || fee < 0.0) return false
    return (action != IranPortfolioAction.DEPOSIT && action != IranPortfolioAction.SELL) || fee < amount
}

data class IranPortfolioTransaction(
    val id: Long,
    val action: IranPortfolioAction,
    val assetType: IranAssetType?,
    val symbol: String,
    val quantity: Double,
    val price: Double,
    val fee: Double,
    val timestamp: Long
)

data class IranPortfolioHolding(
    val symbol: String,
    val assetType: IranAssetType,
    val quantity: Double,
    val averageCost: Double,
    val lastPrice: Double,
    val allocationPercent: Double = 0.0,
    val lastPriceUpdatedAt: Long? = null
) {
    val costValue: Double get() = quantity * averageCost
    val marketValue: Double get() = quantity * lastPrice
    val unrealizedPnl: Double get() = marketValue - costValue
}

data class IranPortfolioSummary(
    val cash: Double,
    val holdingsValue: Double,
    val totalAssets: Double,
    val realizedPnl: Double,
    val unrealizedPnl: Double,
    val totalFees: Double,
    val netContributions: Double,
    val totalPnl: Double,
    val returnPercent: Double?,
    val holdings: List<IranPortfolioHolding>
)

internal fun parsePortfolioNumber(raw: String): Double? {
    val normalized = buildString {
        raw.trim().forEach { ch ->
            when (ch) {
                in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
                '٬', ',' -> Unit
                '٫' -> append('.')
                else -> append(ch)
            }
        }
    }.trim()
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal fun portfolioSummaryHasFiniteValues(summary: IranPortfolioSummary): Boolean {
    val totals = listOf(
        summary.cash, summary.holdingsValue, summary.totalAssets,
        summary.realizedPnl, summary.unrealizedPnl, summary.totalFees,
        summary.netContributions, summary.totalPnl
    )
    if (totals.any { !it.isFinite() }) return false
    if (summary.returnPercent?.isFinite() == false) return false
    return summary.holdings.all { holding ->
        listOf(
            holding.quantity, holding.averageCost, holding.lastPrice,
            holding.allocationPercent, holding.costValue, holding.marketValue,
            holding.unrealizedPnl
        ).all { it.isFinite() }
    }
}

object IranPortfolioManager {
    private const val PREFS = "iran_portfolio_v1"
    private const val TRANSACTIONS = "transactions"
    private const val PRICES = "last_prices"
    private const val PRICE_TIMESTAMPS = "price_timestamps"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun parsePortfolioTransaction(item: JSONObject): IranPortfolioTransaction? = try {
        IranPortfolioTransaction(
            id = item.getLong("id"),
            action = IranPortfolioAction.valueOf(item.getString("action")),
            assetType = item.optString("assetType").takeIf { it.isNotBlank() && it != "null" }
                ?.let { IranAssetType.valueOf(it) },
            symbol = item.optString("symbol", ""),
            quantity = item.optDouble("quantity", 0.0),
            price = item.optDouble("price", 0.0),
            fee = item.optDouble("fee", 0.0),
            timestamp = item.optLong("timestamp", 0L)
        ).takeIf(::portfolioTransactionIsValid)
    } catch (_: Exception) { null }

    private fun readTransactionArray(context: Context): JSONArray? = try {
        JSONArray(prefs(context).getString(TRANSACTIONS, "[]"))
    } catch (_: Exception) { null }

    private fun readTransactions(context: Context): MutableList<IranPortfolioTransaction> {
        val array = readTransactionArray(context) ?: return mutableListOf()
        val result = mutableListOf<IranPortfolioTransaction>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            parsePortfolioTransaction(item)?.let(result::add)
        }
        return result.sortedBy { it.timestamp }.toMutableList()
    }

    fun transactionIntegrityIssueCount(context: Context): Int {
        val array = readTransactionArray(context) ?: return 1
        var invalid = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i)
            if (item == null || parsePortfolioTransaction(item) == null) invalid++
        }
        return invalid
    }

    private fun saveTransactions(context: Context, items: List<IranPortfolioTransaction>): Boolean {
        val array = JSONArray()
        items.forEach { tx ->
            array.put(JSONObject().apply {
                put("id", tx.id)
                put("action", tx.action.name)
                put("assetType", tx.assetType?.name ?: JSONObject.NULL)
                put("symbol", tx.symbol)
                put("quantity", tx.quantity)
                put("price", tx.price)
                put("fee", tx.fee)
                put("timestamp", tx.timestamp)
            })
        }
        // Synchronous commit lets the UI report persistence failure instead of claiming success.
        return prefs(context).edit().putString(TRANSACTIONS, array.toString()).commit()
    }

    private fun readPrices(context: Context): JSONObject =
        try { JSONObject(prefs(context).getString(PRICES, "{}")) }
        catch (_: Exception) { JSONObject() }


    fun addTransaction(
        context: Context,
        action: IranPortfolioAction,
        assetType: IranAssetType?,
        symbol: String,
        quantity: Double,
        price: Double,
        fee: Double
    ): String? {
        val cleanSymbol = symbol.trim().uppercase(Locale.ROOT)
        if (action == IranPortfolioAction.DEPOSIT || action == IranPortfolioAction.WITHDRAW) {
            if (price <= 0.0 || !price.isFinite() || fee < 0.0 || !fee.isFinite()) return "مبلغ باید مثبت و کارمزد معتبر باشد."
        } else {
            if (cleanSymbol.length !in 1..24 || assetType == null ||
                quantity <= 0.0 || price <= 0.0 || fee < 0.0 ||
                listOf(quantity, price, fee).any { !it.isFinite() }) {
                return "نماد، تعداد، قیمت و کارمزد را بررسی کنید."
            }
        }

        val existing = readTransactions(context)
        val current = calculate(context, existing)
        if (!portfolioSummaryHasFiniteValues(current)) {
            return "محاسبات فعلی پرتفوی از محدوده عددی معتبر خارج است؛ ابتدا سوابق تراکنش‌ها را بررسی کنید."
        }
        val amount = if (action == IranPortfolioAction.DEPOSIT || action == IranPortfolioAction.WITHDRAW)
            price else quantity * price
        if (!amount.isFinite() || !(amount + fee).isFinite()) return "مبلغ معامله خارج از محدوده معتبر است."
        if (!portfolioFeeIsValid(action, amount, fee)) {
            return "کارمزد باید معتبر باشد و از مبلغ واریز یا ارزش فروش کمتر باشد."
        }
        if (action == IranPortfolioAction.BUY && amount + fee > current.cash + 0.000001) {
            return "موجودی نقدی کافی نیست. ابتدا واریز وجه را ثبت کنید."
        }
        if (action == IranPortfolioAction.SELL) {
            val owned = current.holdings.firstOrNull {
                it.symbol.equals(cleanSymbol, true) && it.assetType == assetType
            }?.quantity ?: 0.0
            if (quantity > owned + 0.000001) return "تعداد فروش از دارایی ثبت‌شده بیشتر است."
        }
        if (action == IranPortfolioAction.WITHDRAW && amount + fee > current.cash + 0.000001) {
            return "موجودی نقدی برای این برداشت کافی نیست."
        }

        val now = System.currentTimeMillis()
        val nextId = maxOf(now, (existing.maxOfOrNull { it.id } ?: 0L) + 1L)
        existing.add(
            IranPortfolioTransaction(
                id = nextId,
                action = action,
                assetType = assetType,
                symbol = cleanSymbol,
                quantity = if (action == IranPortfolioAction.DEPOSIT || action == IranPortfolioAction.WITHDRAW) 0.0 else quantity,
                price = price,
                fee = fee,
                timestamp = now
            )
        )
        if (!portfolioSummaryHasFiniteValues(calculate(context, existing))) {
            return "این تراکنش باعث سرریز محاسبات پرتفوی می‌شود و ذخیره نشد."
        }
        return if (saveTransactions(context, existing)) null
        else "ذخیره تراکنش در حافظه انجام نشد؛ دوباره بررسی کنید."
    }

    fun updateLastPrice(context: Context, symbol: String, assetType: IranAssetType, price: Double): Boolean {
        if (symbol.isBlank() || !price.isFinite() || price <= 0.0) return false
        val key = "${assetType.name}:${symbol.trim().uppercase(Locale.ROOT)}"
        val prices = readPrices(context)
        prices.put(key, price)
        val timestamps = try {
            JSONObject(prefs(context).getString(PRICE_TIMESTAMPS, "{}"))
        } catch (_: Exception) { JSONObject() }
        timestamps.put(key, System.currentTimeMillis())
        // Persist price and its timestamp atomically so the UI never labels an
        // older value as freshly updated after a partial write.
        return prefs(context).edit()
            .putString(PRICES, prices.toString())
            .putString(PRICE_TIMESTAMPS, timestamps.toString())
            .commit()
    }

    fun holdings(context: Context): List<IranPortfolioHolding> =
        calculate(context, readTransactions(context)).holdings

    fun summary(context: Context): IranPortfolioSummary =
        calculate(context, readTransactions(context))

    fun transactionCount(context: Context): Int = readTransactions(context).size

    fun recentTransactions(context: Context, limit: Int = 10): List<IranPortfolioTransaction> =
        readTransactions(context).asReversed().take(limit.coerceIn(1, 100))

    fun hasUpdatedPrice(context: Context, symbol: String, assetType: IranAssetType): Boolean {
        val key = "${assetType.name}:${symbol.trim().uppercase(Locale.ROOT)}"
        return readPrices(context).has(key)
    }

    private fun calculate(
        context: Context,
        transactions: List<IranPortfolioTransaction>
    ): IranPortfolioSummary {
        data class Position(var quantity: Double = 0.0, var cost: Double = 0.0)
        val positions = linkedMapOf<String, Pair<IranAssetType, Position>>()
        var cash = 0.0
        var realized = 0.0
        var totalFees = 0.0
        var netContributions = 0.0
        for (tx in transactions.sortedBy { it.timestamp }) {
            totalFees += tx.fee
            when (tx.action) {
                IranPortfolioAction.DEPOSIT -> {
                    cash += tx.price - tx.fee
                    netContributions += tx.price - tx.fee
                }
                IranPortfolioAction.WITHDRAW -> {
                    cash -= tx.price + tx.fee
                    netContributions -= tx.price + tx.fee
                }
                IranPortfolioAction.BUY -> {
                    val type = tx.assetType ?: continue
                    val key = "${type.name}:${tx.symbol}"
                    val position = positions.getOrPut(key) { type to Position() }.second
                    val totalCost = tx.quantity * tx.price + tx.fee
                    position.quantity += tx.quantity
                    position.cost += totalCost
                    cash -= totalCost
                }
                IranPortfolioAction.SELL -> {
                    val type = tx.assetType ?: continue
                    val key = "${type.name}:${tx.symbol}"
                    val position = positions[key]?.second ?: continue
                    if (position.quantity <= 0.0) continue
                    val sold = tx.quantity.coerceAtMost(position.quantity)
                    val average = position.cost / position.quantity
                    realized += sold * tx.price - tx.fee - sold * average
                    position.quantity -= sold
                    position.cost -= sold * average
                    cash += sold * tx.price - tx.fee
                }
            }
        }
        val prices = readPrices(context)
        val priceTimestamps = try {
            JSONObject(prefs(context).getString(PRICE_TIMESTAMPS, "{}"))
        } catch (_: Exception) { JSONObject() }
        val result = mutableListOf<IranPortfolioHolding>()
        var marketValue = 0.0
        var unrealized = 0.0
        positions.forEach { (key, pair) ->
            val (type, position) = pair
            if (position.quantity <= 0.0000001) return@forEach
            val symbol = key.substringAfter(':')
            val average = if (position.quantity > 0.0) position.cost / position.quantity else 0.0
            val last = prices.optDouble(key, average)
            val updatedAt = priceTimestamps.optLong(key, 0L).takeIf { it > 0L }
            val holding = IranPortfolioHolding(
                symbol, type, position.quantity, average, last,
                lastPriceUpdatedAt = updatedAt
            )
            result.add(holding)
            marketValue += holding.marketValue
            unrealized += holding.unrealizedPnl
        }
        val totalAssets = cash + marketValue
        val totalPnl = realized + unrealized
        val returnPercent = if (netContributions > 0.0 && netContributions.isFinite() && totalPnl.isFinite())
            (totalPnl / netContributions) * 100.0 else null
        val allocatedHoldings = result.map { holding ->
            holding.copy(
                allocationPercent = if (totalAssets > 0.0 && totalAssets.isFinite())
                    holding.marketValue / totalAssets * 100.0 else 0.0
            )
        }
        return IranPortfolioSummary(
            cash = cash,
            holdingsValue = marketValue,
            totalAssets = totalAssets,
            realizedPnl = realized,
            unrealizedPnl = unrealized,
            totalFees = totalFees,
            netContributions = netContributions,
            totalPnl = totalPnl,
            returnPercent = returnPercent,
            holdings = allocatedHoldings
        )
    }
}

class IranPortfolioScreen(
    private val context: Context,
    private val root: LinearLayout,
    private val onBack: () -> Unit
) {
    private fun addText(text: String, size: Float = 15f, bold: Boolean = false) {
        root.addView(TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(TradeMasterTheme.text(context))
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(12, 12, 12, 12)
        })
    }

    private fun button(label: String, action: () -> Unit) {
        root.addView(Button(context).apply {
            text = label
            isAllCaps = false
            TradeMasterTheme.styleButton(context, this)
            setOnClickListener { action() }
        })
    }

    fun show() {
        root.removeAllViews()
        val summary = IranPortfolioManager.summary(context)
        addText("خلاصه پرتفوی", 19f, true)
        addText("تقویم نمایش تاریخ‌ها: ${IranDateFormatter.calendarLabel(context)}", 12f)
        button("تغییر تقویم شمسی / میلادی") {
            if (IranDateFormatter.toggleCalendar(context)) show()
            else AlertDialog.Builder(context).setMessage("ذخیره تنظیم تقویم انجام نشد.").setPositiveButton("باشه", null).show()
        }
        val returnText = summary.returnPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "قابل محاسبه نیست"
        val cashAllocation = if (summary.totalAssets > 0.0 && summary.totalAssets.isFinite())
            summary.cash / summary.totalAssets * 100.0 else 0.0
        val performanceText = "وجه نقد: ${IranStockMarketData.formatRial(summary.cash)} ریال (${String.format(Locale.US, "%.1f", cashAllocation)}٪)\nارزش روز دارایی‌ها: ${IranStockMarketData.formatRial(summary.holdingsValue)} ریال\nارزش کل پرتفوی: ${IranStockMarketData.formatRial(summary.totalAssets)} ریال\nسود/زیان تحقق‌یافته: ${IranStockMarketData.formatRial(summary.realizedPnl)} ریال\nسود/زیان تحقق‌نیافته: ${IranStockMarketData.formatRial(summary.unrealizedPnl)} ریال\nسود/زیان کل: ${IranStockMarketData.formatRial(summary.totalPnl)} ریال\nمجموع کارمزدهای ثبت‌شده: ${IranStockMarketData.formatRial(summary.totalFees)} ریال\nخالص سرمایه واردشده: ${IranStockMarketData.formatRial(summary.netContributions)} ریال\nبازده تقریبی نسبت به خالص سرمایه واردشده: $returnText"
        addText(performanceText)
        addText("بازده بالا یک شاخص ساده بر پایه خالص واریزی‌هاست؛ بازده زمان‌وزن یا محاسبه رسمی عملکرد سرمایه‌گذاری نیست.", 11f)
        ReportCopy.addCopyButton(context, root, { "خلاصه پرتفوی\n$performanceText" })
        addText("دارایی‌ها", 18f, true)
        val imported = (context as? android.app.Activity)?.let { MofidPortfolioImport.savedPositions(it) }.orEmpty()
        if (imported.isNotEmpty()) {
            val importedAt = (context as? android.app.Activity)?.let { MofidPortfolioImport.importedAt(it) } ?: 0L
            val dateText = IranDateFormatter.format(context, importedAt)
            addText("تصویر واردشده از مفید | آخرین ورود: $dateText", 16f, true)
            addText("ارزش فعلی واردشده: ${IranStockMarketData.formatRial(imported.sumOf { it.marketValue })} ریال\nسود/زیان فعلی فایل: ${IranStockMarketData.formatRial(imported.sumOf { it.currentPnl })} ریال")
            imported.forEach { item ->
                val typeName = if (item.assetType == IranAssetType.FUND) "صندوق" else "سهام"
                addText("${item.symbol} | $typeName\nتعداد: ${item.quantity} | آخرین قیمت: ${IranStockMarketData.formatRial(item.lastPrice)} ریال\nارزش فایل: ${IranStockMarketData.formatRial(item.marketValue)} ریال | سود/زیان فایل: ${IranStockMarketData.formatRial(item.currentPnl)} ریال")
            }
            addText("این تصویر مستقل از دفتر تراکنش‌هاست و در محاسبه وجه نقد یا ثبت خرید و فروش فعلی دخالت داده نشده است.", 12f)
        }
        button("واردسازی فایل اکسل پرتفوی مفید") {
            val activity = context as? android.app.Activity
            if (activity != null) MofidPortfolioImport.openPicker(activity)
            else AlertDialog.Builder(context).setMessage("امکان انتخاب فایل در این صفحه وجود ندارد.").setPositiveButton("باشه", null).show()
        }
        val holdings = IranPortfolioManager.holdings(context)
        if (holdings.isEmpty()) addText("هنوز دارایی یا معامله‌ای ثبت نشده است.")
        holdings.forEach { item ->
            val type = if (item.assetType == IranAssetType.STOCK) "سهام" else "صندوق"
            val priceLabel = if (IranPortfolioManager.hasUpdatedPrice(context, item.symbol, item.assetType)) "آخرین قیمت ثبت‌شده" else "قیمت مبنا (هنوز قیمت بازار ثبت نشده)"
            val priceTime = item.lastPriceUpdatedAt?.let {
                "زمان ثبت قیمت: ${IranDateFormatter.format(context, it)}"
            } ?: "زمان ثبت قیمت: نامشخص"
            addText("${item.symbol} | $type\nتعداد: ${item.quantity}\nمیانگین بهای تمام‌شده: ${IranStockMarketData.formatRial(item.averageCost)} ریال\n$priceLabel: ${IranStockMarketData.formatRial(item.lastPrice)} ریال\n$priceTime\nارزش محاسباتی: ${IranStockMarketData.formatRial(item.marketValue)} ریال | سهم از پرتفوی: ${String.format(Locale.US, "%.1f", item.allocationPercent)}٪\nسود/زیان محاسباتی: ${IranStockMarketData.formatRial(item.unrealizedPnl)} ریال")
        }
        val integrityIssues = IranPortfolioManager.transactionIntegrityIssueCount(context)\n        if (integrityIssues > 0) {\n            addText("هشدار یکپارچگی سوابق: $integrityIssues ردیف تراکنش نامعتبر یا ناخوانا شناسایی شد. این ردیف‌ها در محاسبات لحاظ نشده‌اند؛ داده اصلی حذف یا بازنویسی نشده است. پیش از اتکا به سود و زیان، سوابق را بررسی و از داده‌ها نسخه پشتیبان تهیه کنید.", 13f, true)\n        }\n        addText("تاریخچه تراکنش‌ها", 18f, true)
        val recent = IranPortfolioManager.recentTransactions(context, 10)
        if (recent.isEmpty()) {
            addText("هنوز تراکنشی برای نمایش وجود ندارد.", 12f)
        } else {
            recent.forEach { tx ->
                val actionLabel = when (tx.action) {
                    IranPortfolioAction.BUY -> "خرید"
                    IranPortfolioAction.SELL -> "فروش"
                    IranPortfolioAction.DEPOSIT -> "واریز"
                    IranPortfolioAction.WITHDRAW -> "برداشت"
                }
                val assetLabel = when (tx.assetType) {
                    IranAssetType.STOCK -> "سهام"
                    IranAssetType.FUND -> "صندوق"
                    null -> "وجه نقد"
                }
                val amountLabel = if (tx.action == IranPortfolioAction.DEPOSIT || tx.action == IranPortfolioAction.WITHDRAW) {
                    IranStockMarketData.formatRial(tx.price)
                } else {
                    "${tx.quantity} × ${IranStockMarketData.formatRial(tx.price)}"
                }
                addText(
                    "${IranDateFormatter.format(context, tx.timestamp)} | $actionLabel $assetLabel ${tx.symbol}\n" +
                        "$amountLabel ریال | کارمزد: ${IranStockMarketData.formatRial(tx.fee)} ریال",
                    12f
                )
            }
        }
        addText("ثبت رویدادهای پرتفوی", 18f, true)
        button("ثبت واریز وجه") { showCashDialog(IranPortfolioAction.DEPOSIT) }
        button("ثبت برداشت وجه") { showCashDialog(IranPortfolioAction.WITHDRAW) }
        button("ثبت خرید سهام") { showTradeDialog(IranPortfolioAction.BUY, IranAssetType.STOCK) }
        button("ثبت فروش سهام") { showTradeDialog(IranPortfolioAction.SELL, IranAssetType.STOCK) }
        button("ثبت خرید صندوق") { showTradeDialog(IranPortfolioAction.BUY, IranAssetType.FUND) }
        button("ثبت فروش صندوق") { showTradeDialog(IranPortfolioAction.SELL, IranAssetType.FUND) }
        button("به‌روزرسانی خودکار قیمت همه دارایی‌ها") { refreshAllMarketPrices() }
        button("به‌روزرسانی قیمت یک دارایی") { showPriceDialog() }
        button("بازگشت به بورس ایران") { onBack() }
        addText("قیمت‌ها تا زمان به‌روزرسانی دستی، آخرین قیمت ثبت‌شده یا میانگین بهای خرید هستند. سود و زیان این صفحه بر اساس تراکنش‌های واردشده محاسبه می‌شود و هنوز به حساب مفید متصل نیست.", 12f)
    }

    private fun refreshAllMarketPrices() {
        val holdings = IranPortfolioManager.holdings(context)
        if (holdings.isEmpty()) {
            AlertDialog.Builder(context).setMessage("برای به‌روزرسانی، ابتدا دارایی ثبت کنید.")
                .setPositiveButton("باشه", null).show()
            return
        }
        val progress = AlertDialog.Builder(context)
            .setTitle("دریافت قیمت‌های بازار")
            .setMessage("در حال دریافت قیمت نمادها از TSETMC...")
            .setCancelable(false)
            .create()
        progress.show()
        refreshPriceAt(holdings, 0, 0, 0, progress)
    }

    private fun refreshPriceAt(
        holdings: List<IranPortfolioHolding>,
        index: Int,
        updated: Int,
        failed: Int,
        progress: AlertDialog
    ) {
        if (index >= holdings.size) {
            progress.dismiss()
            show()
            AlertDialog.Builder(context)
                .setTitle("نتیجه به‌روزرسانی قیمت‌ها")
                .setMessage("قیمت به‌روز شده: $updated نماد\nناموفق: $failed نماد\nمنبع: TSETMC")
                .setPositiveButton("باشه", null).show()
            return
        }
        val holding = holdings[index]
        IranStockMarketData.searchSymbols(holding.symbol) { matches, _ ->
            // Never map a holding to a merely similar search result.
            val instrument = matches?.firstOrNull {
                it.symbol.equals(holding.symbol, ignoreCase = true)
            }
            if (instrument == null) {
                refreshPriceAt(holdings, index + 1, updated, failed + 1, progress)
            } else {
                IranStockMarketData.fetchQuote(instrument.insCode) { quote, _ ->
                    val saved = quote?.let {
                        IranPortfolioManager.updateLastPrice(context, holding.symbol, holding.assetType, it.lastPrice)
                    } == true
                    refreshPriceAt(
                        holdings, index + 1,
                        if (saved) updated + 1 else updated,
                        if (saved) failed else failed + 1,
                        progress
                    )
                }
            }
        }
    }

    private fun field(hintText: String, numeric: Boolean = true): EditText =
        EditText(context).apply {
            hint = hintText
            setSingleLine(true)
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                else InputType.TYPE_CLASS_TEXT
            TradeMasterTheme.styleInput(context, this)
        }

    private fun showCashDialog(action: IranPortfolioAction) {
        val amount = field("مبلغ به ریال")
        val fee = field("کارمزد یا هزینه (ریال)")
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 8, 28, 0)
            addView(amount); addView(fee)
        }
        AlertDialog.Builder(context)
            .setTitle(if (action == IranPortfolioAction.DEPOSIT) "واریز وجه" else "برداشت وجه")
            .setView(layout)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ثبت") { _, _ ->
                val error = IranPortfolioManager.addTransaction(
                    context, action, null, "", 0.0,
                    parsePortfolioNumber(amount.text.toString()) ?: 0.0,
                    parsePortfolioNumber(fee.text.toString()) ?: 0.0
                )
                showResult(error)
            }.show()
    }

    private fun showTradeDialog(action: IranPortfolioAction, type: IranAssetType) {
        val symbol = field("نماد؛ مثال فولاد", false)
        val quantity = field("تعداد")
        val price = field("قیمت هر واحد به ریال")
        val fee = field("کارمزد کل به ریال")
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 8, 28, 0)
            addView(symbol); addView(quantity); addView(price); addView(fee)
        }
        AlertDialog.Builder(context)
            .setTitle(if (action == IranPortfolioAction.BUY) "ثبت خرید" else "ثبت فروش")
            .setView(layout)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ثبت") { _, _ ->
                val error = IranPortfolioManager.addTransaction(
                    context, action, type, symbol.text.toString(),
                    parsePortfolioNumber(quantity.text.toString()) ?: 0.0,
                    parsePortfolioNumber(price.text.toString()) ?: 0.0,
                    parsePortfolioNumber(fee.text.toString()) ?: 0.0
                )
                showResult(error)
            }.show()
    }

    private fun showPriceDialog() {
        val symbol = field("نماد", false)
        val price = field("قیمت فعلی به ریال")
        val type = android.widget.Spinner(context).apply {
            adapter = android.widget.ArrayAdapter(
                context, android.R.layout.simple_spinner_dropdown_item,
                listOf("سهام", "صندوق")
            )
        }
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 8, 28, 0)
            addView(type); addView(symbol); addView(price)
        }
        AlertDialog.Builder(context)
            .setTitle("ثبت قیمت دارایی")
            .setView(layout)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ذخیره") { _, _ ->
                val assetType = if (type.selectedItemPosition == 1) IranAssetType.FUND else IranAssetType.STOCK
                val ok = IranPortfolioManager.updateLastPrice(
                    context, symbol.text.toString(), assetType,
                    parsePortfolioNumber(price.text.toString()) ?: 0.0
                )
                showResult(if (ok) null else "نماد یا قیمت معتبر نیست.")
            }.show()
    }

    private fun showResult(error: String?) {
        AlertDialog.Builder(context)
            .setMessage(error ?: "اطلاعات ثبت شد. برای مشاهده محاسبات، صفحه پرتفوی را دوباره باز کنید.")
            .setPositiveButton("باشه") { _, _ -> if (error == null) show() }
            .show()
    }
}
