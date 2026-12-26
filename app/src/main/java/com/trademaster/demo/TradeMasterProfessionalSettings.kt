package com.trademaster.demo
import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

data class TradeMasterProfessionalPreferences(
    val buyFeePercent: Double = 0.3712,
    val sellFeePercent: Double = 0.88,
    val slippagePercent: Double = 0.15,
    val minimumEntryScore: Int = 70
)

object TradeMasterProfessionalSettings {
    private const val PREFS = "trademaster_professional_settings"
    fun load(activity: Context): TradeMasterProfessionalPreferences {
        val p = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return TradeMasterProfessionalPreferences(
            p.getFloat("buy_fee_percent", 0.3712f).toDouble(),
            p.getFloat("sell_fee_percent", 0.88f).toDouble(),
            p.getFloat("slippage_percent", 0.15f).toDouble(),
            p.getInt("minimum_entry_score", 70)
        )
    }
    fun save(activity: Context, buyFeePercent: Double, sellFeePercent: Double,
             slippagePercent: Double, minimumEntryScore: Int): String? {
        if (!buyFeePercent.isFinite() || buyFeePercent !in 0.0..2.0) return "کارمزد خرید باید بین صفر تا ۲ درصد باشد."
        if (!sellFeePercent.isFinite() || sellFeePercent !in 0.0..3.0) return "کارمزد فروش باید بین صفر تا ۳ درصد باشد."
        if (!slippagePercent.isFinite() || slippagePercent !in 0.0..2.0) return "لغزش قیمت باید بین صفر تا ۲ درصد باشد."
        if (minimumEntryScore !in 50..95) return "حداقل امتیاز ورود باید بین ۵۰ تا ۹۵ باشد."
        val saved = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("buy_fee_percent", buyFeePercent.toFloat())
            .putFloat("sell_fee_percent", sellFeePercent.toFloat())
            .putFloat("slippage_percent", slippagePercent.toFloat())
            .putInt("minimum_entry_score", minimumEntryScore).commit()
        return if (saved) null else "ذخیره تنظیمات حرفه‌ای انجام نشد."
    }
    fun reset(activity: Context): Boolean =
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    fun buyFeeRate(activity: Context) = load(activity).buyFeePercent / 100.0
    fun sellFeeRate(activity: Context) = load(activity).sellFeePercent / 100.0
    fun slippageRate(activity: Context) = load(activity).slippagePercent / 100.0
}

class TradeMasterProfessionalSettingsScreen(
    private val activity: Activity,
    private val root: LinearLayout,
    private val onRefresh: () -> Unit,
    private val onOpenRisk: () -> Unit,
    private val onOpenAi: () -> Unit,
    private val onOpenNotifications: () -> Unit,
    private val onOpenAppearance: () -> Unit
) {
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
    private fun addText(text: String, size: Float = 14f, bold: Boolean = false) {
        root.addView(TextView(activity).apply {
            this.text = text; textSize = size; setTextColor(TradeMasterTheme.text(activity))
            if (bold) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.RIGHT; setPadding(dp(6), dp(8), dp(6), dp(8))
        })
    }
    private fun field(label: String, value: String, decimal: Boolean = true): EditText {
        addText(label)
        return EditText(activity).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
            setText(value); textSize = 15f; TradeMasterTheme.styleInput(activity, this)
        }.also { root.addView(it) }
    }
    private fun button(label: String, action: () -> Unit) {
        root.addView(Button(activity).apply {
            text = label; isAllCaps = false; TradeMasterTheme.styleButton(activity, this)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(8) })
    }
    fun show() {
        root.removeAllViews()
        val current = TradeMasterProfessionalSettings.load(activity)
        addText("تنظیمات حرفه‌ای معاملات", 19f, true)
        addText("این مقادیر مستقیماً در موتور معاملات آزمایشی بورس ایران استفاده می‌شوند. تغییرات فقط روی شبیه‌سازی اثر دارد و هیچ سفارش واقعی به کارگزاری ارسال نمی‌شود.")
        addText("هزینه‌های اجرای فرضی", 16f, true)
        val buyFee = field("کارمزد خرید (درصد)", String.format(Locale.US, "%.4f", current.buyFeePercent))
        val sellFee = field("کارمزد فروش (درصد)", String.format(Locale.US, "%.4f", current.sellFeePercent))
        val slippage = field("لغزش قیمت هر سمت (درصد)", String.format(Locale.US, "%.4f", current.slippagePercent))
        addText("حداکثر مجاز: کارمزد خرید ۲٪، فروش ۳٪ و لغزش هر سمت ۲٪. این مقادیر فرض‌های شبیه‌سازی هستند، نه اعلام تعرفه رسمی بورس.")
        addText("حساسیت ورود به معامله", 16f, true)
        val score = field("حداقل امتیاز سیگنال برای ورود (۵۰ تا ۹۵)", current.minimumEntryScore.toString(), false)
        addText("تقویم نمایش تاریخ", 16f, true)
        addText("وضعیت فعلی: " + IranDateFormatter.calendarLabel(activity))
        button("تغییر تقویم شمسی / میلادی") {
            if (IranDateFormatter.toggleCalendar(activity)) onRefresh()
            else Toast.makeText(activity, "تغییر تقویم ذخیره نشد.", Toast.LENGTH_LONG).show()
        }
        button("ذخیره تنظیمات حرفه‌ای") {
            val result = TradeMasterProfessionalSettings.save(
                activity,
                buyFee.text.toString().trim().replace(',', '.').toDoubleOrNull() ?: Double.NaN,
                sellFee.text.toString().trim().replace(',', '.').toDoubleOrNull() ?: Double.NaN,
                slippage.text.toString().trim().replace(',', '.').toDoubleOrNull() ?: Double.NaN,
                score.text.toString().trim().toIntOrNull() ?: -1
            )
            if (result == null) {
                Toast.makeText(activity, "تنظیمات ذخیره شد؛ در چرخه بعدی معاملات آزمایشی اعمال می‌شود.", Toast.LENGTH_LONG).show()
                onRefresh()
            } else Toast.makeText(activity, result, Toast.LENGTH_LONG).show()
        }
        addText("دسترسی سریع به سایر تنظیمات", 16f, true)
        button("مدیریت ریسک و محدودیت سرمایه", onOpenRisk)
        button("تنظیمات هوش مصنوعی و سرور", onOpenAi)
        button("پایش پس‌زمینه و اعلان‌ها", onOpenNotifications)
        button("ظاهر برنامه و تم", onOpenAppearance)
        button("بازگردانی مقادیر پیش‌فرض") {
            if (TradeMasterProfessionalSettings.reset(activity)) onRefresh()
            else Toast.makeText(activity, "بازگردانی تنظیمات ناموفق بود.", Toast.LENGTH_LONG).show()
        }
        addText("تحلیل فعلی بورس ایران در بازه روزانه اجرا می‌شود؛ انتخاب تایم‌فریم‌های دیگر تا زمان پیاده‌سازی و آزمون داده‌های مربوطه ارائه نشده است. تنظیمات ریسک و سقف سرمایه همچنان از بخش «مدیریت ریسک» کنترل می‌شوند.")
    }
}
