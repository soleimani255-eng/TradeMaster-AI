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

    private fun addText(text: String, size: Float = 14f, bold: Boolean = false, color: Int = TradeMasterTheme.text(activity)) {
        root.addView(TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.RIGHT
            setPadding(dp(7), dp(7), dp(7), dp(7))
        })
    }

    private fun addButton(label: String, action: () -> Unit) {
        root.addView(Button(activity).apply {
            text = label
            isAllCaps = false
            TradeMasterTheme.styleButton(activity, this)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) })
    }

    private fun numberField(label: String, value: String, integer: Boolean = false): EditText {
        addText(label)
        return EditText(activity).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_NUMBER or
                (if (integer) 0 else InputType.TYPE_NUMBER_FLAG_DECIMAL)
            setText(value)
            textSize = 15f
            TradeMasterTheme.styleInput(activity, this)
            root.addView(this)
        }
    }

    fun show() {
        root.removeAllViews()
        val settings = IranPortfolioAutomationStore.load(activity)
        val summary = IranPortfolioManager.summary(activity)
        val holdings = IranPortfolioManager.holdings(activity)
        val imported = MofidPortfolioImport.savedPositions(activity)

        addText("مدیریت هوشمند پرتفوی بورس ایران", 20f, true)
        addText(
            "هدف این بخش پایش سبد، رتبه‌بندی فرصت‌ها، کنترل وزن دارایی‌ها و در آینده اجرای خودکار سفارش‌ها در چارچوب محدودیت‌های شماست.",
            14f
        )
        val status = when {
            settings.emergencyStop -> "قفل ایمنی فعال است"
            else -> "قفل ایمنی غیرفعال است"
        }
        addText(
            "$status\nاجرای سفارش واقعی: غیرفعال\nوضعیت فعلی: آماده‌سازی سیاست ریسک؛ موتور معامله‌گری هنوز فعال نیست",
            15f, true,
            if (settings.emergencyStop) TradeMasterTheme.danger(activity) else TradeMasterTheme.success(activity)
        )

        addText("نمای کلی دارایی‌های ثبت‌شده", 17f, true)
        addText(
            "وجه نقد دفتر معاملات: ${IranStockMarketData.formatRial(summary.cash)} ریال\n" +
                "ارزش سهام و صندوق‌های دفتر: ${IranStockMarketData.formatRial(summary.holdingsValue)} ریال\n" +
                "ارزش کل دفتر: ${IranStockMarketData.formatRial(summary.totalAssets)} ریال\n" +
                "تعداد نمادهای دفتر: ${holdings.size}\n" +
                "دارایی‌های واردشده از فایل مفید: ${imported.size} نماد"
        )
        addButton("مشاهده و تکمیل پرتفوی") { onOpenPortfolio() }
        addButton("مدیریت اتصال کارگزاری") { onOpenBroker() }

        addText("موتور پایش و معاملات آزمایشی بورس ایران", 17f, true)
        addText(
            if (IranStockPaperAutopilot.paperSummary(activity).contains("هنوز ساخته نشده")) {
                "حساب آزمایشی هنوز ساخته نشده است. برای شروع، باید در دفتر پرتفوی سرمایه ثبت شده باشد."
            } else {
                IranStockPaperAutopilot.paperSummary(activity)
            },
            13f
        )
        addButton("فعال‌سازی حساب معاملات آزمایشی") {
            AlertDialog.Builder(activity)
                .setTitle("فعال‌سازی شبیه‌سازی")
                .setMessage(
                    "از این پس برنامه می‌تواند بر اساس نمادهای مجاز و محدودیت‌های ذخیره‌شده، معاملات فرضی را در یک دفتر جداگانه ثبت کند. هیچ سفارشی به کارگزاری ارسال نمی‌شود و دفتر واقعی پرتفوی تغییر نمی‌کند."
                )
                .setNegativeButton("انصراف", null)
                .setPositiveButton("فعال‌سازی") { _, _ ->
                    if (IranStockPaperAutopilot.enablePaper(activity)) {
                        toast("حساب آزمایشی فعال شد.")
                        show()
                    } else {
                        toast("ابتدا تنظیمات را ذخیره و در دفتر پرتفوی موجودی مثبت ثبت کنید.")
                    }
                }
                .show()
        }
        addButton("اجرای چرخه پایش و شبیه‌سازی بازار") {
            toast("در حال دریافت داده‌های بورس و تحلیل نمادهای مجاز...")
            IranStockPaperAutopilot.runCycle(activity) { result, error ->
                val message = result?.report ?: (error ?: "خطای نامشخص")
                AlertDialog.Builder(activity)
                    .setTitle("گزارش پایش بورس ایران")
                    .setMessage(message)
                    .setPositiveButton("باشه") { _, _ -> show() }
                    .show()
            }
        }
        addButton("توقف معاملات آزمایشی") {
            IranStockPaperAutopilot.disablePaper(activity)
            IranPortfolioAutomationStore.stop(activity)
            toast("موتور معاملات آزمایشی متوقف شد.")
            show()
        }

        addText("محدودیت‌های مدیریت خودکار", 17f, true)
        val daily = numberField("حداکثر زیان روزانه (٪؛ ۰٫۱ تا ۳)", settings.dailyLossLimitPercent.toString())
        val perTrade = numberField("ریسک مجاز هر معامله (٪؛ ۰٫۱ تا ۰٫۷۵)", settings.riskPerTradePercent.toString())
        val capital = numberField("حداکثر سرمایه درگیر کل (٪؛ ۱ تا ۸۰)", settings.maxCapitalUsagePercent.toString())
        val single = numberField("حداکثر سرمایه روی یک نماد (٪؛ ۱ تا ۳۰)", settings.maxSingleSymbolPercent.toString())
        val positions = numberField("حداکثر تعداد نمادهای هم‌زمان (۱ تا ۸)", settings.maxConcurrentPositions.toString(), true)
        val trades = numberField("حداکثر معاملات روزانه (۱ تا ۲۰)", settings.maxDailyTrades.toString(), true)
        addText("فهرست نمادهای مجاز؛ خالی باشد، خرید خودکار جدید مجاز نخواهد بود.")
        val symbols = EditText(activity).apply {
            setSingleLine(false)
            minLines = 2
            setText(settings.allowedSymbols)
            hint = "مثال: فولاد، فملی، شپنا"
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            TradeMasterTheme.styleInput(activity, this)
            root.addView(this)
        }

        addButton("ذخیره محدودیت‌های پرتفوی") {
            val d = daily.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val r = perTrade.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val c = capital.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val s = single.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val p = positions.text.toString().trim().toIntOrNull()
            val t = trades.text.toString().trim().toIntOrNull()
            if (d == null || r == null || c == null || s == null || p == null || t == null) {
                toast("همه محدودیت‌ها باید مقدار عددی معتبر داشته باشند.")
                return@addButton
            }
            val error = IranPortfolioAutomationStore.save(
                activity, d, r, c, s, p, t, symbols.text.toString()
            )
            if (error == null) {
                toast("محدودیت‌ها ذخیره شد؛ قفل ایمنی برای بازبینی مجدد فعال ماند.")
                show()
            } else toast(error)
        }

        addButton("توقف اضطراری مدیریت پرتفوی") {
            if (IranPortfolioAutomationStore.stop(activity)) {
                toast("توقف اضطراری فعال شد. هرگونه فعال‌سازی آینده مسدود است.")
                show()
            } else toast("ثبت توقف اضطراری ناموفق بود.")
        }

        addText(
            "مقادیر آغازین پیشنهادی: زیان روزانه ۲٪، ریسک هر معامله ۰٫۵٪، سرمایه درگیر ۲۵٪، سقف هر نماد ۱۰٪، حداکثر ۳ نماد هم‌زمان و ۵ معامله در روز. این محدودیت‌ها ریسک را کنترل می‌کنند اما از زیان یا شکاف قیمت جلوگیری قطعی نمی‌کنند.",
            13f, false, TradeMasterTheme.warningText(activity)
        )
        addText(
            "اتصال فعلی کارگزاری فقط در حد ثبت پروفایل و واردسازی فایل است. برای سفارش واقعی باید API رسمی و مجاز کارگزاری، احراز هویت امن سمت سرور، کنترل سفارش تکراری، بررسی مانده و موقعیت، محدودیت دامنه نوسان و تأییدهای عملیاتی فراهم شود.",
            13f
        )
        addButton("بازگشت") { onBack() }
    }

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
}
