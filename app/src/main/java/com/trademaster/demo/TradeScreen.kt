
package com.trademaster.demo

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.app.AlertDialog
import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

class TradeScreen(
    private val activity: Activity,
    private val container: LinearLayout
) {

    private val prefs = activity.getSharedPreferences(
        "trademaster_trades",
        Activity.MODE_PRIVATE
    )

    private var symbolFilter: String = ""
    private var statusFilter: TradeStatus? = null

    private fun dp(value: Int): Int {
        return (value * activity.resources.displayMetrics.density).toInt()
    }

    fun show() {
        container.removeAllViews()

        addButton("پیش‌نویس سفارش و تأیید کاربر") {
            OrderApprovalScreen(activity, container) { show() }.show()
        }

        addButton("ثبت معامله جدید") {
            showAddTradeDialog()
        }

        val trades = TradeManager.getTrades(prefs)

        val openTrades = trades.filter {
            it.status == TradeStatus.OPEN
        }

        val closedTrades = trades.filter {
            it.status == TradeStatus.CLOSED
        }

        val visibleTrades = trades.filter { matchesTradeFilter(it) }
        val visibleOpenTrades = visibleTrades.filter { it.status == TradeStatus.OPEN }
        val visibleClosedTrades = visibleTrades.filter { it.status == TradeStatus.CLOSED }

        val totalProfitLoss = closedTrades.sumOf {
            it.netProfitLoss
        }
        val openPlannedRisk = openTrades.sumOf {
            abs(it.entryPrice - it.stopLoss) * it.quantity
        }
        val openExposure = openTrades.sumOf {
            it.entryPrice * it.quantity
        }

        addCard(
            "خلاصه معاملات",
            "کل معاملات: ${trades.size}\n" +
                "معاملات باز: ${openTrades.size}\n" +
                "معاملات بسته‌شده: ${closedTrades.size}\n" +
                "سود و زیان خالص ثبت‌شده: ${formatMoney(totalProfitLoss)}\n" +
                "ارزش اسمی معاملات باز: ${formatMoney(openExposure)}\n" +
                "ریسک برنامه‌ریزی‌شده معاملات باز: ${formatMoney(openPlannedRisk)}"
        )

        showPerformanceSummary(closedTrades)
        showSymbolPerformance(closedTrades)
        showRecentPerformance(closedTrades)
        showMonthlyPerformance(closedTrades)

        addTitle("فیلتر تاریخچه معاملات")
        addButton("تنظیم فیلتر نماد و وضعیت") {
            showTradeFilterDialog()
        }
        addButton("پاک کردن فیلترها") {
            symbolFilter = ""
            statusFilter = null
            show()
        }
        val filterDescription = buildString {
            append("تعداد معاملات مطابق فیلتر: ${visibleTrades.size}")
            if (symbolFilter.isNotBlank()) append("\nنماد: $symbolFilter")
            append("\nوضعیت: " + when (statusFilter) {
                TradeStatus.OPEN -> "باز"
                TradeStatus.CLOSED -> "بسته‌شده"
                null -> "همه"
            })
        }
        addCard("فیلتر فعال", filterDescription)
        addButton("کپی خروجی همه معاملات به‌صورت CSV") {
            copyTradesCsv(trades)
        }

        addTitle("معاملات باز")

        if (visibleOpenTrades.isEmpty()) {
            addCard(
                "معامله‌ای وجود ندارد",
                "هنوز معامله بازی ثبت نشده است."
            )
        } else {
            visibleOpenTrades.reversed().forEach { trade ->
                showTradeCard(trade)
            }
        }

        addTitle("معاملات بسته‌شده")

        if (visibleClosedTrades.isEmpty()) {
            addCard(
                "تاریخچه خالی است",
                "هنوز معامله بسته‌شده‌ای وجود ندارد."
            )
        } else {
            visibleClosedTrades.reversed().forEach { trade ->
                showTradeCard(trade)
            }
        }

        addButton("به‌روزرسانی فهرست معاملات") {
            show()
        }

        addWarning(
            "تمام معاملات این بخش آزمایشی هستند. " +
                "قیمت‌ها دستی وارد می‌شوند و سفارش واقعی ارسال نمی‌شود. " +
                "کارمزد معاملات جدید فقط در صورت ورود دستی محاسبه می‌شود؛ لغزش قیمت و هزینه تأمین مالی لحاظ نشده‌اند. برای معاملات قدیمی که کارمزدشان ثبت نشده، مقدار کارمزد صفر فرض می‌شود."
        )

        // دکمه بازگشت عمداً در انتهای صفحه قرار گرفته است.
        addButton("بازگشت به صفحه اصلی") {
            (activity as? MainActivity)?.showHome()
        }
    }

    private fun showPerformanceSummary(
        closedTrades: List<Trade>
    ) {
        if (closedTrades.isEmpty()) return

        val winningTrades = closedTrades.filter {
            it.netProfitLoss > 0.0
        }

        val losingTrades = closedTrades.filter {
            it.netProfitLoss < 0.0
        }

        val breakEvenTrades = closedTrades.size -
            winningTrades.size - losingTrades.size

        val winRate = winningTrades.size * 100.0 /
            closedTrades.size

        val averageProfitLoss = closedTrades.sumOf {
            it.netProfitLoss
        } / closedTrades.size
        val grossProfit = winningTrades.sumOf { it.netProfitLoss }
        val grossLoss = -losingTrades.sumOf { it.netProfitLoss }
        val profitFactor = when {
            grossLoss > 0.0 -> String.format(Locale.US, "%.2f", grossProfit / grossLoss)
            grossProfit > 0.0 -> "∞"
            else -> "—"
        }
        val averageWin = if (winningTrades.isEmpty()) 0.0 else {
            grossProfit / winningTrades.size
        }
        val averageLoss = if (losingTrades.isEmpty()) 0.0 else {
            grossLoss / losingTrades.size
        }

        val bestTrade = closedTrades.maxOf {
            it.netProfitLoss
        }

        val worstTrade = closedTrades.minOf {
            it.netProfitLoss
        }
        val totalFees = closedTrades.sumOf { it.fees }

        val message =
            "معاملات سودده: ${winningTrades.size}\n" +
            "معاملات زیان‌ده: ${losingTrades.size}\n" +
            "معاملات سربه‌سر: $breakEvenTrades\n" +
            "درصد معاملات سودده: ${formatMoney(winRate)}٪\n" +
            "میانگین سود و زیان: ${formatMoney(averageProfitLoss)}\n" +
            "میانگین معامله سودده: ${formatMoney(averageWin)}\n" +
            "میانگین معامله زیان‌ده: ${formatMoney(averageLoss)}\n" +
                        "Profit Factor: $profitFactor\n" +
            "مجموع کارمزدهای ثبت‌شده: ${formatMoney(totalFees)}\n" +
            "بهترین معامله خالص: ${formatMoney(bestTrade)}\n" +
            "بدترین معامله خالص: ${formatMoney(worstTrade)}"

        addCard("عملکرد معاملاتی", message)
    }


    private fun showSymbolPerformance(closedTrades: List<Trade>) {
        if (closedTrades.isEmpty()) return
        addTitle("عملکرد به تفکیک نماد")
        closedTrades.groupBy { it.symbol }
            .mapValues { (_, items) -> items.sumOf { it.netProfitLoss } to items }
            .toList()
            .sortedByDescending { it.second.first }
            .forEach { (symbol, result) ->
                val (netPnl, items) = result
                val wins = items.count { it.netProfitLoss > 0.0 }
                val winRate = wins * 100.0 / items.size
                val average = netPnl / items.size
                addCard(
                    symbol,
                    "تعداد معاملات بسته‌شده: ${items.size}\n" +
                        "سودده: $wins | درصد برد: ${formatMoney(winRate)}٪\n" +
                        "سود و زیان خالص (پس از کارمزد واردشده): ${formatMoney(netPnl)}\n" +
                        "میانگین هر معامله: ${formatMoney(average)}"
                )
            }
    }

    private fun showRecentPerformance(closedTrades: List<Trade>) {
        val knownCloseTimes = closedTrades.filter { it.closedAtMillis > 0L }
        if (knownCloseTimes.isEmpty()) return

        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val dateFormat = SimpleDateFormat("MM/dd", Locale.getDefault())
        val lines = (6 downTo 0).map { offset ->
            val day = (calendar.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -offset)
            }
            val start = day.timeInMillis
            val end = (day.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis
            val dailyTrades = knownCloseTimes.filter {
                it.closedAtMillis >= start && it.closedAtMillis < end
            }
            val pnl = dailyTrades.sumOf { it.netProfitLoss }
            "${dateFormat.format(Date(start))}: ${formatMoney(pnl)} | ${dailyTrades.size} معامله"
        }
        addCard("عملکرد ۷ روز اخیر", lines.joinToString("\n"))
    }


    private fun showMonthlyPerformance(closedTrades: List<Trade>) {
        val knownCloseTimes = closedTrades.filter { it.closedAtMillis > 0L }
        if (knownCloseTimes.isEmpty()) return

        val monthFormat = SimpleDateFormat("yyyy/MM", Locale.US)
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)

        val lines = (5 downTo 0).map { offset ->
            val month = (calendar.clone() as Calendar).apply {
                add(Calendar.MONTH, -offset)
            }
            val start = month.timeInMillis
            val end = (month.clone() as Calendar).apply {
                add(Calendar.MONTH, 1)
            }.timeInMillis
            val monthTrades = knownCloseTimes.filter {
                it.closedAtMillis >= start && it.closedAtMillis < end
            }
            val net = monthTrades.sumOf { it.netProfitLoss }
            val wins = monthTrades.count { it.netProfitLoss > 0.0 }
            val losses = monthTrades.count { it.netProfitLoss < 0.0 }
            "${monthFormat.format(Date(start))}: ${formatMoney(net)} | " +
                "${monthTrades.size} معامله | سودده: $wins | زیان‌ده: $losses"
        }

        val legacyCount = closedTrades.count { it.closedAtMillis <= 0L }
        val note = if (legacyCount > 0) {
            "\n$legacyCount معامله قدیمی به دلیل نداشتن زمان خروج در گزارش ماهانه لحاظ نشده است."
        } else {
            ""
        }
        addCard("عملکرد ماهانه (۶ ماه اخیر)", lines.joinToString("\n") + note)
    }

    private fun copyTradesCsv(trades: List<Trade>) {
        if (trades.isEmpty()) {
            Toast.makeText(activity, "معامله‌ای برای خروجی گرفتن وجود ندارد.", Toast.LENGTH_SHORT).show()
            return
        }

        fun csv(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
        val header = listOf(
            "id", "symbol", "side", "status", "entry_price", "stop_loss",
            "take_profit", "quantity", "exit_price", "gross_pnl", "fees",
            "net_pnl", "opened_at", "closed_at"
        ).joinToString(",")

        val rows = trades.sortedBy { it.id }.map { trade ->
            listOf(
                trade.id.toString(),
                csv(trade.symbol),
                trade.type.name,
                trade.status.name,
                trade.entryPrice.toString(),
                trade.stopLoss.toString(),
                trade.takeProfit.toString(),
                trade.quantity.toString(),
                trade.exitPrice.toString(),
                trade.profitLoss.toString(),
                trade.fees.toString(),
                trade.netProfitLoss.toString(),
                csv(trade.date),
                if (trade.closedAtMillis > 0L) trade.closedAtMillis.toString() else ""
            ).joinToString(",")
        }

        val csvText = (listOf(header) + rows).joinToString("\n")
        val clipboard = activity.getSystemService(Activity.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("TradeMaster AI CSV", csvText))
        Toast.makeText(
            activity,
            "خروجی CSV کپی شد؛ آن را در Excel یا صفحه‌گسترده جای‌گذاری کن.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun matchesTradeFilter(trade: Trade): Boolean {
        val symbolMatches = symbolFilter.isBlank() ||
            trade.symbol.contains(symbolFilter.trim(), ignoreCase = true)
        val statusMatches = statusFilter == null || trade.status == statusFilter
        return symbolMatches && statusMatches
    }

    private fun showTradeFilterDialog() {
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }

        val symbolInput = EditText(activity).apply {
            hint = "نماد یا بخشی از نماد"
            setSingleLine(true)
            setText(symbolFilter)
            textSize = 15f
            TradeMasterTheme.styleInput(activity, this)
        }
        layout.addView(
            symbolInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
            )
        )

        val statusGroup = android.widget.RadioGroup(activity).apply {
            orientation = android.widget.RadioGroup.VERTICAL
        }
        val all = android.widget.RadioButton(activity).apply {
            id = View.generateViewId()
            text = "همه معاملات"
            setTextColor(TradeMasterTheme.text(activity))
            isChecked = statusFilter == null
        }
        val open = android.widget.RadioButton(activity).apply {
            id = View.generateViewId()
            text = "فقط معاملات باز"
            setTextColor(TradeMasterTheme.text(activity))
            isChecked = statusFilter == TradeStatus.OPEN
        }
        val closed = android.widget.RadioButton(activity).apply {
            id = View.generateViewId()
            text = "فقط معاملات بسته‌شده"
            setTextColor(TradeMasterTheme.text(activity))
            isChecked = statusFilter == TradeStatus.CLOSED
        }
        statusGroup.addView(all)
        statusGroup.addView(open)
        statusGroup.addView(closed)
        layout.addView(statusGroup)

        AlertDialog.Builder(activity)
            .setTitle("فیلتر تاریخچه")
            .setView(layout)
            .setPositiveButton("اعمال فیلتر") { _, _ ->
                symbolFilter = symbolInput.text.toString().trim().uppercase(Locale.ROOT)
                statusFilter = when (statusGroup.checkedRadioButtonId) {
                    open.id -> TradeStatus.OPEN
                    closed.id -> TradeStatus.CLOSED
                    else -> null
                }
                show()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showAddTradeDialog() {
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }

        val symbol = EditText(activity).apply {
            hint = "نماد، مانند BTCUSDT"
            textSize = 15f
            inputType =
                InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            isLongClickable = true
            setTextIsSelectable(false)
            TradeMasterTheme.styleInput(activity, this)
        }

        layout.addView(
            symbol,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
            )
        )

        val entry = addInput(layout, "قیمت ورود")
        val stop = addInput(layout, "حد ضرر")
        val target = addInput(layout, "حد سود")
        val quantity = addInput(layout, "حجم معامله")

        val direction = android.widget.RadioGroup(activity).apply {
            orientation = android.widget.RadioGroup.HORIZONTAL
        }

        val buy = android.widget.RadioButton(activity).apply {
            text = "خرید"
            setTextColor(TradeMasterTheme.text(activity))
            id = View.generateViewId()
            isChecked = true
        }

        val sell = android.widget.RadioButton(activity).apply {
            text = "فروش"
            setTextColor(TradeMasterTheme.text(activity))
            id = View.generateViewId()
        }

        direction.addView(buy)
        direction.addView(sell)
        layout.addView(direction)

        val scroll = android.widget.ScrollView(activity).apply {
            addView(layout)
        }

        AlertDialog.Builder(activity)
            .setTitle("ثبت معامله آزمایشی")
            .setView(scroll)
            .setPositiveButton("ثبت معامله", null)
            .setNegativeButton("انصراف", null)
            .create()
            .also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        .setOnClickListener {

                            val symbolText = symbol.text.toString()
                                .trim()
                                .uppercase(Locale.US)

                            val e = entry.text.toString().toDoubleOrNull()
                            val s = stop.text.toString().toDoubleOrNull()
                            val t = target.text.toString().toDoubleOrNull()
                            val q = quantity.text.toString().toDoubleOrNull()

                            if (
                                symbolText.isBlank() ||
                                e == null || s == null ||
                                t == null || q == null ||
                                !e.isFinite() || !s.isFinite() ||
                                !t.isFinite() || !q.isFinite() ||
                                e <= 0.0 || s <= 0.0 ||
                                t <= 0.0 || q <= 0.0
                            ) {
                                Toast.makeText(
                                    activity,
                                    "تمام اطلاعات را به‌درستی وارد کن.",
                                    Toast.LENGTH_LONG
                                ).show()
                                return@setOnClickListener
                            }

                            val type = if (buy.isChecked) {
                                TradeType.BUY
                            } else {
                                TradeType.SELL
                            }

                            val success = TradeManager.addTrade(
                                prefs,
                                symbolText,
                                type,
                                e,
                                s,
                                t,
                                q
                            )

                            if (success) {
                                dialog.dismiss()
                                show()
                                Toast.makeText(
                                    activity,
                                    "معامله ثبت شد.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                Toast.makeText(
                                    activity,
                                    "اطلاعات معامله یا ترتیب حد ضرر و حد سود نامعتبر است.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                }
                dialog.show()
            }
    }
    
    private fun addInput(
        parent: LinearLayout,
        hint: String
    ): EditText {
        val input = EditText(activity).apply {
            this.hint = hint
            textSize = 15f
            inputType =
                InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
            TradeMasterTheme.styleInput(activity, this)
        }

        parent.addView(
            input,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
            )
        )

        return input
    }

    private fun showTradeCard(trade: Trade) {
        val direction = if (trade.type == TradeType.BUY) {
            "خرید"
        } else {
            "فروش"
        }

        val status = if (trade.status == TradeStatus.OPEN) {
            "باز"
        } else {
            "بسته‌شده"
        }

        val message = buildString {
            append("نوع: $direction\n")
            append("وضعیت: $status\n")
            append("قیمت ورود: ${formatMoney(trade.entryPrice)}\n")
            append("حد ضرر: ${formatMoney(trade.stopLoss)}\n")
            append("حد سود: ${formatMoney(trade.takeProfit)}\n")
            append("حجم: ${formatMoney(trade.quantity)}\n")

            if (trade.status == TradeStatus.CLOSED) {
                append("قیمت خروج: ${formatMoney(trade.exitPrice)}\n")
                append("سود و زیان قبل از کارمزد: ${formatMoney(trade.profitLoss)}\n")
                append("کارمزد ثبت‌شده: ${formatMoney(trade.fees)}\n")
                append("سود و زیان خالص: ${formatMoney(trade.netProfitLoss)}\n")
                if (trade.closedAtMillis > 0L) {
                    val closeDate = SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale.getDefault()).format(Date(trade.closedAtMillis))
                    val holdingHours = ((trade.closedAtMillis - trade.id).coerceAtLeast(0L)) / 3_600_000L
                    append("زمان خروج: $closeDate\n")
                    append("مدت نگهداری: $holdingHours ساعت\n")
                }
            }

            append("زمان ثبت: ${trade.date}")
        }

        addCard(trade.symbol, message)

        if (trade.status == TradeStatus.OPEN) {
            addButton("بستن معامله ${trade.symbol}") {
                showCloseDialog(trade)
            }
        }
        addButton("حذف معامله ${trade.symbol}") {
            confirmDeleteTrade(trade)
        }
    }

    private fun confirmDeleteTrade(trade: Trade) {
        AlertDialog.Builder(activity)
            .setTitle("حذف معامله")
            .setMessage("آیا از حذف این معامله ${trade.symbol} مطمئن هستی؟ این کار سابقه و اثر آن در گزارش عملکرد را حذف می‌کند.")
            .setPositiveButton("حذف") { _, _ ->
                if (TradeManager.deleteTrade(prefs, trade.id)) {
                    show()
                    Toast.makeText(activity, "معامله حذف شد.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(activity, "حذف معامله انجام نشد.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showCloseDialog(trade: Trade) {
        val fields = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val exitInput = addInput(fields, "قیمت خروج")
        val feesInput = addInput(fields, "مجموع کارمزد ورود و خروج")
        feesInput.setText("0")

        val dialog = AlertDialog.Builder(activity)
            .setTitle("بستن معامله ${trade.symbol}")
            .setMessage("کارمزد را به همان واحد ارزش معامله وارد کن؛ اگر نمی‌دانی صفر بگذار.")
            .setView(fields)
            .setPositiveButton("ثبت خروج", null)
            .setNegativeButton("انصراف", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val exit = exitInput.text.toString().toDoubleOrNull()
                val fees = feesInput.text.toString().toDoubleOrNull()
                if (exit == null || !exit.isFinite() || exit <= 0.0 ||
                    fees == null || !fees.isFinite() || fees < 0.0) {
                    Toast.makeText(activity, "قیمت خروج یا کارمزد معتبر نیست.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val success = TradeManager.closeTrade(prefs, trade.id, exit, fees)
                if (success) {
                    dialog.dismiss()
                    show()
                    Toast.makeText(activity, "معامله بسته شد.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(activity, "ثبت خروج انجام نشد.", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }
    private fun addTitle(text: String) {
        val view = TextView(activity).apply {
            this.text = text
            textSize = 19f
            setTextColor(TradeMasterTheme.text(activity))
            setPadding(0, dp(18), 0, dp(10))
        }

        container.addView(view)
    }

    private fun addCard(title: String, message: String) {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = TradeMasterTheme.card(activity)
        }

        val heading = TextView(activity).apply {
            text = title
            textSize = 17f
            setTextColor(TradeMasterTheme.accent(activity))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        val body = TextView(activity).apply {
            text = message
            textSize = 14f
            setTextColor(TradeMasterTheme.secondary(activity))
            setPadding(0, dp(8), 0, 0)
        }

        card.addView(heading)
        card.addView(body)
        ReportCopy.addCopyButton(activity, card, { "$title\n$message" })

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 0, 0, dp(10))
        container.addView(card, params)
    }

    private fun addButton(
        text: String,
        action: () -> Unit
    ) {
        val button = Button(activity).apply {
            this.text = text
            isAllCaps = false
            setTextColor(TradeMasterTheme.text(activity))
            backgroundTintList = android.content.res.ColorStateList.valueOf(TradeMasterTheme.surface(activity))
            setOnClickListener { action() }
        }

        container.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun addWarning(message: String) {
        val warning = TextView(activity).apply {
            text = message
            textSize = 13f
            setTextColor(TradeMasterTheme.warningText(activity))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = TradeMasterTheme.card(activity).apply {
                setColor(TradeMasterTheme.warningSurface(activity))
            }
        }

        container.addView(warning)
    }

    private fun formatMoney(value: Double): String {
        return String.format(Locale.US, "%.4f", value)
    }
}
