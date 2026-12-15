package com.trademaster.demo

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView

class MainActivity : Activity() {
    private val navy = Color.rgb(16, 42, 67)
    private val teal = Color.rgb(8, 126, 139)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 28, 22, 24); setBackgroundColor(Color.rgb(245,248,250)) }
        page.addView(label("TradeMaster AI", 28, navy, true))
        page.addView(label("نسخه آزمایشی ۰٫۱  |  بازار هوشمند شما", 15, Color.DKGRAY, false))
        page.addView(gap())
        page.addView(card("وضعیت سامانه", "آماده نمایش داده‌های آزمایشی", "● آزمایشی", teal))
        page.addView(card("بورس ایران", "شاخص کل: ۲٬۱۸۵٬۴۲۰\nنماد نمونه: فولاد  |  قیمت: ۳٬۲۴۰", "داده نمایشی", navy))
        page.addView(card("بازار فارکس", "EUR/USD: 1.0842\nGBP/USD: 1.2710", "داده نمایشی", navy))
        page.addView(card("سیگنال‌های هوشمند", "نمونه تحلیل: روند خنثی\nپیشنهاد: فقط بررسی؛ بدون سفارش", "غیرقابل معامله", teal))
        page.addView(card("مدیریت ریسک", "حد ریسک پیشنهادی در محیط آزمایشی: ۲٪\nمعاملات واقعی غیرفعال هستند.", "حالت امن", Color.rgb(160,90,20)))
        page.addView(gap())
        page.addView(label("توجه: تمام قیمت‌ها و سیگنال‌ها ساختگی و صرفاً جهت آزمایش رابط کاربری هستند. این برنامه به کارگزاری یا بروکر متصل نیست و هیچ معامله‌ای انجام نمی‌دهد.", 13, Color.DKGRAY, false))
        val scroll = ScrollView(this).apply { addView(page) }
        setContentView(scroll)
    }
    private fun label(text: String, size: Float, color: Int, bold: Boolean): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); gravity = Gravity.RIGHT
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, 5, 0, 5)
    }
    private fun gap() = android.view.View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 16) }
    private fun card(title: String, body: String, tag: String, accent: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(18, 14, 18, 14); setBackgroundColor(Color.WHITE)
        val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = 12; layoutParams = lp
        addView(label(title, 19f, accent, true)); addView(label(body, 15f, Color.DKGRAY, false)); addView(label(tag, 12f, accent, true))
        elevation = 2f
    }
}
