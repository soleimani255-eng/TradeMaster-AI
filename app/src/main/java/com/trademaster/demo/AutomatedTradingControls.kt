package com.trademaster.demo

import android.app.Activity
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

data class AutomatedTradingRiskSettings(
    val dailyLossLimitPercent: Double = 2.0,
    val riskPerTradePercent: Double = 0.5,
    val maxCapitalUsagePercent: Double = 25.0,
    val maxConcurrentPositions: Int = 3,
    val maxDailyTrades: Int = 5,
    val allowedSymbols: String = "BTCUSDT,ETHUSDT",
    val simulationArmed: Boolean = false,
    val emergencyStop: Boolean = true,
    val settingsSaved: Boolean = false
)

object AutomatedTradingSafetyStore {
    private const val PREFS = "trademaster_auto_safety_v1"

    fun load(activity: Activity): AutomatedTradingRiskSettings {
        val p = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        return AutomatedTradingRiskSettings(
            dailyLossLimitPercent = p.getFloat("daily_loss", 2.0f).toDouble(),
            riskPerTradePercent = p.getFloat("risk_per_trade", 0.5f).toDouble(),
            maxCapitalUsagePercent = p.getFloat("capital_usage", 25.0f).toDouble(),
            maxConcurrentPositions = p.getInt("max_positions", 3),
            maxDailyTrades = p.getInt("max_daily_trades", 5),
            allowedSymbols = p.getString("allowed_symbols", "BTCUSDT,ETHUSDT").orEmpty(),
            simulationArmed = p.getBoolean("simulation_armed", false),
            emergencyStop = p.getBoolean("emergency_stop", true),
            settingsSaved = p.getBoolean("settings_saved", false)
        )
    }

    fun validate(
        dailyLoss: Double,
        riskPerTrade: Double,
        capitalUsage: Double,
        maxPositions: Int,
        maxDailyTrades: Int,
        symbolsText: String
    ): String? {
        if (!dailyLoss.isFinite() || dailyLoss !in 0.1..5.0) {
            return "سقف زیان روزانه باید بین ۰٫۱ تا ۵ درصد باشد."
        }
        if (!riskPerTrade.isFinite() || riskPerTrade !in 0.1..1.0 ||
            riskPerTrade > dailyLoss) {
            return "ریسک هر معامله باید بین ۰٫۱ تا ۱ درصد و کمتر یا مساوی سقف زیان روزانه باشد."
        }
        if (!capitalUsage.isFinite() || capitalUsage !in 1.0..100.0) {
            return "حداکثر سرمایه درگیر باید بین ۱ تا ۱۰۰ درصد باشد."
        }
        if (maxPositions !in 1..10) return "تعداد معاملات هم‌زمان باید بین ۱ تا ۱۰ باشد."
        if (maxDailyTrades !in 1..30) return "سقف معاملات روزانه باید بین ۱ تا ۳۰ باشد."

        val symbols = symbolsText.split(',', '،')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
        if (symbols.isEmpty()) return "حداقل یک نماد مجاز وارد کنید."
        if (symbols.size > 30) return "حداکثر ۳۰ نماد مجاز است."
        if (symbols.any { !it.matches(Regex("[\\p{L}\\p{N}._-]{1,24}")) }) {
            return "یکی از نمادها نامعتبر است؛ نمادها را با ویرگول جدا کنید."
        }
        if (symbols.distinct().size != symbols.size) return "نماد تکراری در فهرست وجود دارد."
        return null
    }

    fun save(
        activity: Activity,
        dailyLoss: Double,
        riskPerTrade: Double,
        capitalUsage: Double,
        maxPositions: Int,
        maxDailyTrades: Int,
        symbolsText: String
    ): Boolean {
        val error = validate(
            dailyLoss, riskPerTrade, capitalUsage,
            maxPositions, maxDailyTrades, symbolsText
        )
        if (error != null) return false

        val symbols = symbolsText.split(',', '،')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .joinToString(",")
        val p = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        return p.edit()
            .putFloat("daily_loss", dailyLoss.toFloat())
            .putFloat("risk_per_trade", riskPerTrade.toFloat())
            .putFloat("capital_usage", capitalUsage.toFloat())
            .putInt("max_positions", maxPositions)
            .putInt("max_daily_trades", maxDailyTrades)
            .putString("allowed_symbols", symbols)
            // Any risk-setting change invalidates prior simulation permission.
            // Require an explicit re-arming step after reviewing the new limits.
            .putBoolean("simulation_armed", false)
            .putBoolean("emergency_stop", true)
            .putBoolean("settings_saved", true)
            .commit()
    }

    fun armSimulation(activity: Activity): Boolean {
        val current = load(activity)
        if (!current.settingsSaved || current.emergencyStop) return false
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .edit().putBoolean("simulation_armed", true).commit()
    }

    fun emergencyStop(activity: Activity): Boolean =
        activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .edit()
            .putBoolean("simulation_armed", false)
            .putBoolean("emergency_stop", true)
            .commit()

    fun prepareSimulation(activity: Activity): Boolean {
        val current = load(activity)
        if (!current.settingsSaved) return false
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .edit()
            .putBoolean("emergency_stop", false)
            .putBoolean("simulation_armed", true)
            .commit()
    }
}

/**
 * Configuration and safety controls only. This screen does not create simulated
 * positions or connect to a broker. Live order execution is intentionally absent.
 */
class AutomatedTradingControlScreen(
    private val activity: Activity,
    private val container: LinearLayout,
    private val onBack: () -> Unit
) {
    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun addText(text: String, size: Float = 14f, bold: Boolean = false, color: Int = TradeMasterTheme.text(activity)) {
        container.addView(TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.RIGHT
            setPadding(dp(6), dp(7), dp(6), dp(7))
        })
    }

    private fun addButton(label: String, action: () -> Unit) {
        container.addView(Button(activity).apply {
            text = label
            isAllCaps = false
            setTextColor(TradeMasterTheme.text(activity))
            backgroundTintList = android.content.res.ColorStateList.valueOf(TradeMasterTheme.surface(activity))
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) })
    }

    private fun numberInput(label: String, value: String, decimal: Boolean = true): EditText {
        addText(label)
        return EditText(activity).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_NUMBER or
                (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
            setText(value)
            textSize = 15f
            TradeMasterTheme.styleInput(activity, this)
            container.addView(this)
        }
    }

    fun show() {
        container.removeAllViews()
        val settings = AutomatedTradingSafetyStore.load(activity)
        addText("مرکز کنترل ریسک معامله‌گری خودکار", 19f, true)
        addText(
            "این مرحله فقط تنظیمات و قفل‌های ایمنی را آماده می‌کند. هنوز هیچ موتور شبیه‌سازی یا ارسال سفارش به کارگزاری به این صفحه متصل نیست؛ معامله واقعی در این نسخه غیرفعال است.",
            14f
        )
        addStatus(settings)

        val dailyLoss = numberInput("حداکثر زیان روزانه (٪؛ ۰٫۱ تا ۵)", settings.dailyLossLimitPercent.toString())
        val risk = numberInput("ریسک هر معامله (٪؛ ۰٫۱ تا ۱)", settings.riskPerTradePercent.toString())
        val capital = numberInput("حداکثر سرمایه درگیر (٪)", settings.maxCapitalUsagePercent.toString())
        val positions = numberInput("حداکثر معاملات هم‌زمان (۱ تا ۱۰)", settings.maxConcurrentPositions.toString(), false)
        val dailyTrades = numberInput("حداکثر معاملات در روز (۱ تا ۳۰)", settings.maxDailyTrades.toString(), false)
        addText("نمادهای مجاز (با ویرگول جدا شوند)")
        val symbols = EditText(activity).apply {
            setText(settings.allowedSymbols)
            hint = "BTCUSDT, ETHUSDT, فولاد"
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            TradeMasterTheme.styleInput(activity, this)
            container.addView(this)
        }

        addButton("ذخیره محدودیت‌های ریسک") {
            val daily = dailyLoss.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val perTrade = risk.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val allocation = capital.text.toString().trim().replace(',', '.').toDoubleOrNull()
            val maxOpen = positions.text.toString().trim().toIntOrNull()
            val maxPerDay = dailyTrades.text.toString().trim().toIntOrNull()
            if (daily == null || perTrade == null || allocation == null ||
                maxOpen == null || maxPerDay == null) {
                toast("همه محدودیت‌ها باید با مقدار عددی معتبر تکمیل شوند.")
                return@addButton
            }
            val validation = AutomatedTradingSafetyStore.validate(
                daily, perTrade, allocation, maxOpen, maxPerDay, symbols.text.toString()
            )
            if (validation != null) {
                toast(validation)
                return@addButton
            }
            if (AutomatedTradingSafetyStore.save(
                    activity, daily, perTrade, allocation, maxOpen, maxPerDay, symbols.text.toString()
                )) {
                toast("محدودیت‌های ریسک ذخیره شد.")
                show()
            } else {
                toast("ذخیره تنظیمات ناموفق بود.")
            }
        }

        addButton("آماده‌سازی مجوز شبیه‌سازی (بدون اجرای معامله)") {
            val current = AutomatedTradingSafetyStore.load(activity)
            if (!current.settingsSaved) {
                toast("ابتدا محدودیت‌های ریسک را ذخیره کنید.")
                return@addButton
            }
            AlertDialog.Builder(activity)
                .setTitle("آماده‌سازی حالت آزمایشی")
                .setMessage(
                    "این کار فقط قفل اضطراری را برای مرحله شبیه‌سازی آینده بازنشانی می‌کند. در نسخه فعلی هیچ معامله‌ای آغاز نمی‌شود و هیچ سفارشی به کارگزاری ارسال نمی‌شود."
                )
                .setNegativeButton("انصراف", null)
                .setPositiveButton("تأیید") { _, _ ->
                    if (AutomatedTradingSafetyStore.prepareSimulation(activity)) {
                        toast("مجوز شبیه‌سازی آماده شد؛ موتور هنوز اجرا نمی‌شود.")
                    } else toast("بازنشانی قفل انجام نشد.")
                    show()
                }
                .show()
        }

        addButton("توقف اضطراری") {
            if (AutomatedTradingSafetyStore.emergencyStop(activity)) {
                toast("توقف اضطراری فعال شد؛ مجوز شبیه‌سازی لغو شد.")
            } else toast("ثبت توقف اضطراری ناموفق بود.")
            show()
        }

        addWarning(
            "قواعد پیش‌فرض محافظه‌کارانه‌اند: زیان روزانه ۲٪، ریسک هر معامله ۰٫۵٪، سرمایه درگیر ۲۵٪، حداکثر ۳ موقعیت هم‌زمان و ۵ معامله در روز. این اعداد فقط محدودیت‌های اولیه‌اند و تضمین‌کننده جلوگیری از زیان نیستند."
        )
        addButton("بازگشت") { onBack() }
    }

    private fun addStatus(settings: AutomatedTradingRiskSettings) {
        val status = when {
            settings.emergencyStop -> "توقف اضطراری: فعال"
            settings.simulationArmed -> "مجوز شبیه‌سازی: آماده؛ موتور هنوز اجرا نمی‌شود"
            else -> "مجوز شبیه‌سازی: غیرفعال"
        }
        val saved = if (settings.settingsSaved) "محدودیت‌های ریسک ذخیره شده‌اند." else "محدودیت‌های ریسک هنوز ذخیره نشده‌اند."
        addText("$status\n$saved\nاجرای سفارش واقعی: غیرفعال", 14f, true,
            if (settings.emergencyStop) Color.rgb(235, 105, 96) else Color.rgb(65, 190, 145))
    }

    private fun addWarning(message: String) {
        container.addView(TextView(activity).apply {
            text = message
            textSize = 13f
            setTextColor(TradeMasterTheme.warningText(activity))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = TradeMasterTheme.card(activity).apply {
                setColor(TradeMasterTheme.warningSurface(activity))
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
    }

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
}
