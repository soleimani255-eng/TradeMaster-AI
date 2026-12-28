package com.trademaster.demo

import android.app.Activity
import android.content.Context
import android.app.AlertDialog
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Iranian-stock portfolio automation foundation.
 * This module only stores risk policy and displays portfolio state.
 * It deliberately has no broker order-submission capability.
 */
internal fun parsePortfolioAutomationDecimal(raw: String): Double? {
    val digitsNormalized = buildString {
        raw.trim().forEach { ch ->
            when (ch) {
                in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
                else -> append(ch)
            }
        }
    }
    val commaIsGrouping = !digitsNormalized.contains('.') &&
        !digitsNormalized.contains('٫') &&
        Regex("[+-]?[0-9]{1,3},[0-9]{3}").matches(digitsNormalized)
    val normalized = buildString {
        digitsNormalized.forEach { ch ->
            when (ch) {
                '٬' -> Unit
                ',' -> if (!commaIsGrouping) append('.')
                '٫' -> append('.')
                else -> append(ch)
            }
        }
    }.trim()
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal fun parsePortfolioAutomationInteger(raw: String): Int? {
    val value = parsePortfolioAutomationDecimal(raw) ?: return null
    if (value % 1.0 != 0.0 || value < Int.MIN_VALUE.toDouble() || value > Int.MAX_VALUE.toDouble()) return null
    return value.toInt()
}

data class IranPortfolioAutomationSettings(
    val dailyLossLimitPercent: Double = 2.0,
    val riskPerTradePercent: Double = 0.5,
    val maxCapitalUsagePercent: Double = 25.0,
    val maxSingleSymbolPercent: Double = 10.0,
    val maxConcurrentPositions: Int = 3,
    val maxDailyTrades: Int = 5,
    val allowedSymbols: String = "",
    val emergencyStop: Boolean = true,
    val settingsSaved: Boolean = false
)

object IranPortfolioAutomationStore {
    private const val PREFS = "iran_portfolio_autopilot_v1"

    fun load(context: Context): IranPortfolioAutomationSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return IranPortfolioAutomationSettings(
            dailyLossLimitPercent = p.getFloat("daily_loss", 2f).toDouble(),
            riskPerTradePercent = p.getFloat("risk_per_trade", 0.5f).toDouble(),
            maxCapitalUsagePercent = p.getFloat("capital_usage", 25f).toDouble(),
            maxSingleSymbolPercent = p.getFloat("single_symbol", 10f).toDouble(),
            maxConcurrentPositions = p.getInt("max_positions", 3),
            maxDailyTrades = p.getInt("max_daily_trades", 5),
            allowedSymbols = p.getString("allowed_symbols", "").orEmpty(),
            emergencyStop = p.getBoolean("emergency_stop", true),
            settingsSaved = p.getBoolean("settings_saved", false)
        )
    }

    fun validate(
        dailyLoss: Double,
        riskPerTrade: Double,
        capitalUsage: Double,
        singleSymbol: Double,
        maxPositions: Int,
        maxDailyTrades: Int,
        symbolsText: String
    ): String? {
        if (!dailyLoss.isFinite() || dailyLoss !in 0.1..3.0)
            return "سقف زیان روزانه باید بین ۰٫۱ تا ۳ درصد باشد."
        if (!riskPerTrade.isFinite() || riskPerTrade !in 0.1..0.75 || riskPerTrade > dailyLoss)
            return "ریسک هر معامله باید بین ۰٫۱ تا ۰٫۷۵ درصد و کمتر از سقف زیان روزانه باشد."
        if (!capitalUsage.isFinite() || capitalUsage !in 1.0..80.0)
            return "حداکثر سرمایه درگیر باید بین ۱ تا ۸۰ درصد باشد."
        if (!singleSymbol.isFinite() || singleSymbol !in 1.0..30.0 || singleSymbol > capitalUsage)
            return "سقف سرمایه هر نماد باید بین ۱ تا ۳۰ درصد و کمتر از سرمایه کل درگیر باشد."
        if (maxPositions !in 1..8) return "تعداد موقعیت‌های هم‌زمان باید بین ۱ تا ۸ باشد."
        if (maxDailyTrades !in 1..20) return "سقف معاملات روزانه باید بین ۱ تا ۲۰ باشد."

        val symbols = symbolsText.split(',', '،')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
        if (symbols.size > 50) return "حداکثر ۵۰ نماد مجاز است."
        if (symbols.any { !it.matches(Regex("[\\p{L}\\p{N}._-]{1,24}")) })
            return "یکی از نمادها نامعتبر است؛ نمادها را با ویرگول جدا کنید."
        if (symbols.distinct().size != symbols.size) return "نماد تکراری در فهرست وجود دارد."
        // An empty allowlist is valid but means the future engine must not open new positions.
        return null
    }

    fun save(
        activity: Activity,
        dailyLoss: Double,
        riskPerTrade: Double,
        capitalUsage: Double,
        singleSymbol: Double,
        maxPositions: Int,
        maxDailyTrades: Int,
        symbolsText: String
    ): String? {
        val error = validate(
            dailyLoss, riskPerTrade, capitalUsage, singleSymbol,
            maxPositions, maxDailyTrades, symbolsText
        )
        if (error != null) return error
        val symbols = symbolsText.split(',', '،')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(",")
        val saved = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
            .putFloat("daily_loss", dailyLoss.toFloat())
            .putFloat("risk_per_trade", riskPerTrade.toFloat())
            .putFloat("capital_usage", capitalUsage.toFloat())
            .putFloat("single_symbol", singleSymbol.toFloat())
            .putInt("max_positions", maxPositions)
            .putInt("max_daily_trades", maxDailyTrades)
            .putString("allowed_symbols", symbols)
            // Saving a changed policy always re-locks the automation.
            .putBoolean("emergency_stop", true)
            .putBoolean("settings_saved", true)
            .commit()
        return if (saved) {
            IranStockPaperAutopilot.disablePaper(activity)
            null
        } else "ذخیره تنظیمات انجام نشد."
    }

    fun stop(activity: Activity): Boolean {
        IranStockPaperAutopilot.disablePaper(activity)
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .edit().putBoolean("emergency_stop", true).commit()
    }
}

class IranPortfolioAutomationScreen(
    private val activity: Activity,
    private val root: LinearLayout,
    private val onOpenPortfolio: () -> Unit,
    private val onOpenBroker: () -> Unit,
    private val onBack: () -> Unit
) {
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun addText(text: String, size: Float = 14f, bold: Boolean = false, color: Int = TradeMasterTheme.text(activity), parent: LinearLayout = root) {
        parent.addView(TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.RIGHT
            setPadding(dp(7), dp(7), dp(7), dp(7))
        })
    }

    private fun addButton(label: String, parent: LinearLayout = root, action: () -> Unit) {
        parent.addView(Button(activity).apply {
            text = label
            isAllCaps = false
            TradeMasterTheme.styleButton(activity, this)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) })
    }

    private fun numberField(label: String, value: String, integer: Boolean = false, parent: LinearLayout = root): EditText {
        addText(label, parent = parent)
        return EditText(activity).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_NUMBER or
                (if (integer) 0 else InputType.TYPE_NUMBER_FLAG_DECIMAL)
            setText(value)
            textSize = 15f
            TradeMasterTheme.styleInput(activity, this)
            parent.addView(this)
        }
    }

    fun show() {
        root.removeAllViews()
        val settings = IranPortfolioAutomationStore.load(activity)
        val summary = IranPortfolioManager.summary(activity)
        val holdings = IranPortfolioManager.holdings(activity)
        val imported = MofidPortfolioImport.savedPositions(activity)
        val paperEnabled = activity.getSharedPreferences("iran_stock_paper_autopilot_v1", Activity.MODE_PRIVATE)
            .getBoolean("enabled", false)

        addText("مدیریت هوشمند پرتفوی", 20f, true)
        addText(
            "موتور: ${if (paperEnabled) "شبیه‌سازی فعال" else "متوقف"}  |  توقف ایمنی: ${if (settings.emergencyStop) "فعال" else "غیرفعال"}",
            14f, true,
            if (settings.emergencyStop) TradeMasterTheme.danger(activity) else TradeMasterTheme.success(activity)
        )
        addText("سفارش واقعی کارگزاری: غیرفعال", 12f, false, TradeMasterTheme.warningText(activity))

        val cashAllocation = if (summary.totalAssets > 0.0 && summary.totalAssets.isFinite())
            summary.cash / summary.totalAssets * 100.0 else 0.0
        val returnText = summary.returnPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—"
        addText(
            "ارزش پرتفوی: ${IranStockMarketData.formatRial(summary.totalAssets)} ریال\n" +
                "سود/زیان کل: ${IranStockMarketData.formatRial(summary.totalPnl)} ریال | بازده ساده: $returnText\n" +
                "نقد: ${IranStockMarketData.formatRial(summary.cash)} (${String.format(Locale.US, "%.1f", cashAllocation)}٪)  |  " +
                "نمادها: ${holdings.size}  |  واردشده از مفید: ${imported.size}",
            13f
        )
        addButton("مشاهده پرتفوی") { onOpenPortfolio() }
        addButton("اتصال کارگزاری") { onOpenBroker() }

        addText("معاملات آزمایشی", 16f, true)
        val paperSummary = IranStockPaperAutopilot.paperSummary(activity)
        addText(
            if (paperSummary.contains("هنوز ساخته نشده")) "حساب آزمایشی ایجاد نشده است."
            else paperSummary.lines().drop(1).take(4).joinToString("\n"),
            12f
        )
        addButton(if (paperEnabled) "شبیه‌سازی فعال است" else "فعال‌سازی شبیه‌سازی") {
            if (paperEnabled) {
                toast("حساب شبیه‌سازی در حال اجراست.")
            } else {
                AlertDialog.Builder(activity)
                    .setTitle("فعال‌سازی شبیه‌سازی")
                    .setMessage("معاملات فرضی در دفتر جداگانه ثبت می‌شوند؛ هیچ سفارشی به کارگزاری ارسال نمی‌شود.")
                    .setNegativeButton("انصراف", null)
                    .setPositiveButton("فعال‌سازی") { _, _ ->
                        if (IranStockPaperAutopilot.enablePaper(activity)) {
                            toast("شبیه‌سازی فعال شد.")
                            show()
                        } else {
                            toast("تنظیمات را ذخیره و موجودی مثبت در پرتفوی ثبت کنید.")
                        }
                    }
                    .show()
            }
        }
        addButton("اجرای پایش و مشاهده گزارش") {
            toast("در حال پایش نمادهای مجاز...")
            IranStockPaperAutopilot.runCycle(activity) { result, error ->
                AlertDialog.Builder(activity)
                    .setTitle("گزارش پایش")
                    .setMessage(result?.report ?: (error ?: "خطای نامشخص"))
                    .setPositiveButton("باشه") { _, _ -> show() }
                    .show()
            }
        }
        addButton("توقف اضطراری") {
            if (IranPortfolioAutomationStore.stop(activity)) {
                toast("توقف اضطراری فعال شد.")
                show()
            } else toast("ثبت توقف اضطراری ناموفق بود.")
        }

        val riskPanel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        var riskExpanded = false
        addButton("نمایش تنظیمات ریسک") {
            riskExpanded = !riskExpanded
            riskPanel.visibility = if (riskExpanded) android.view.View.VISIBLE else android.view.View.GONE
        }

        addText("محدودیت‌های ریسک", 15f, true, parent = riskPanel)
        val daily = numberField("حداکثر زیان روزانه (%)", settings.dailyLossLimitPercent.toString(), parent = riskPanel)
        val perTrade = numberField("ریسک هر معامله (%)", settings.riskPerTradePercent.toString(), parent = riskPanel)
        val capital = numberField("حداکثر سرمایه درگیر کل (%)", settings.maxCapitalUsagePercent.toString(), parent = riskPanel)
        val single = numberField("حداکثر سرمایه روی یک نماد (%)", settings.maxSingleSymbolPercent.toString(), parent = riskPanel)
        val positions = numberField("حداکثر موقعیت هم‌زمان", settings.maxConcurrentPositions.toString(), true, riskPanel)
        val trades = numberField("حداکثر معاملات روزانه", settings.maxDailyTrades.toString(), true, riskPanel)
        addText("نمادهای مجاز", 13f, true, parent = riskPanel)
        val symbols = EditText(activity).apply {
            setSingleLine(false)
            minLines = 2
            setText(settings.allowedSymbols)
            hint = "مثال: فولاد، فملی، شپنا"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            TradeMasterTheme.styleInput(activity, this)
            riskPanel.addView(this)
        }

        addButton("ذخیره تنظیمات ریسک", riskPanel) {
            val d = parsePortfolioAutomationDecimal(daily.text.toString())
            val r = parsePortfolioAutomationDecimal(perTrade.text.toString())
            val c = parsePortfolioAutomationDecimal(capital.text.toString())
            val s = parsePortfolioAutomationDecimal(single.text.toString())
            val p = parsePortfolioAutomationInteger(positions.text.toString())
            val t = parsePortfolioAutomationInteger(trades.text.toString())
            if (d == null || r == null || c == null || s == null || p == null || t == null) {
                toast("مقادیر ریسک معتبر نیستند.")
                return@addButton
            }
            val error = IranPortfolioAutomationStore.save(
                activity, d, r, c, s, p, t, symbols.text.toString()
            )
            if (error == null) {
                toast("تنظیمات ذخیره شد؛ قفل ایمنی فعال ماند.")
                show()
            } else toast(error)
        }
        addText(
            "پیش‌فرض‌ها: زیان روزانه ۲٪، ریسک هر معامله ۰٫۵٪، سرمایه درگیر ۲۵٪، هر نماد ۱۰٪.",
            11f, false, TradeMasterTheme.warningText(activity), riskPanel
        )
        root.addView(riskPanel)

        addButton("بازگشت") { onBack() }
    }

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
}
