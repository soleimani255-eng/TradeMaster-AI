package com.trademaster.demo

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.app.AlertDialog
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class MainActivity : Activity() {

    private val appVersion = "2.1"

    private val prefsName = "trademaster_history"
    private val historyKey = "signals"
    private val aiPrefsName = "trademaster_ai_settings"
    private val aiGatewayUrlKey = "gateway_url"
    private val uiPrefsName = "trademaster_ui_settings"
    private val uiThemeKey = "theme_mode"

    private lateinit var content: LinearLayout

    // Back navigation keeps the previous screen view and its current UI state.
    private data class ScreenSnapshot(val title: String, val root: View, val content: LinearLayout)
    private val screenBackStack = mutableListOf<ScreenSnapshot>()
    private var currentScreenTitle: String? = null
    private var lastBackPressedAt = 0L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var opportunityScanId = 0
    private var autoMonitorEnabled = false
    private var autoMonitorStatusView: TextView? = null
    private val autoMonitorIntervalMs = 5 * 60 * 1000L
    private val autoMonitorRunnable = Runnable {
        if (autoMonitorEnabled) showOpportunities(automatic = true)
    }

    private val prices = listOf(
        42000.0, 42150.0, 41980.0, 42300.0,
        42500.0, 42400.0, 42700.0, 42900.0,
        42800.0, 43100.0, 43300.0, 43200.0,
        43500.0, 43800.0, 43600.0, 43900.0,
        44100.0, 44000.0, 44300.0, 44500.0,
        44400.0, 44700.0, 44900.0, 44800.0,
        45100.0, 45300.0, 45200.0, 45500.0,
        45700.0, 45600.0, 45900.0, 46100.0,
        46000.0, 46300.0, 46500.0, 46400.0,
        46700.0, 46900.0, 46800.0, 47100.0
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Install Play Integrity before any feature requests an App Check token.
        TradeMasterFirebase.initialize(this)
        showHome()
    }

    override fun onBackPressed() {
        if (screenBackStack.isNotEmpty()) {
            mainHandler.removeCallbacks(autoMonitorRunnable)
            autoMonitorEnabled = false
            autoMonitorStatusView = null

            val previous = screenBackStack.removeAt(screenBackStack.lastIndex)
            currentScreenTitle = previous.title
            content = previous.content
            setContentView(previous.root)
            previous.root.requestApplyInsets()
            return
        }

        if (currentScreenTitle != "داشبورد") {
            showHome()
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastBackPressedAt <= 2000L) {
            finish()
        } else {
            lastBackPressedAt = now
            android.widget.Toast.makeText(
                this,
                "برای خروج، دوباره دکمه بازگشت را بزنید.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    @Deprecated("Deprecated in Android API; retained for document picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        MofidPortfolioImport.handleActivityResult(this, requestCode, resultCode, data)
    }

    override fun onPause() {
        super.onPause()
        if (autoMonitorEnabled) {
            autoMonitorEnabled = false
            mainHandler.removeCallbacks(autoMonitorRunnable)
            autoMonitorStatusView?.append("\n\nپایش خودکار با خروج از برنامه متوقف شد.")
        }
    }

    private fun Int.dp(): Int {
        return (this * resources.displayMetrics.density).toInt()
    }

    private fun isDarkTheme(): Boolean =
        getSharedPreferences(uiPrefsName, MODE_PRIVATE).getString(uiThemeKey, "dark") != "light"

    private fun screenBackgroundColor(): Int =
        if (isDarkTheme()) Color.rgb(12, 19, 32) else Color.rgb(244, 247, 251)

    private fun surfaceColor(): Int =
        if (isDarkTheme()) Color.rgb(25, 36, 54) else Color.WHITE

    private fun primaryTextColor(): Int =
        if (isDarkTheme()) Color.rgb(239, 245, 252) else Color.rgb(20, 42, 75)

    private fun secondaryTextColor(): Int =
        if (isDarkTheme()) Color.rgb(174, 190, 208) else Color.rgb(95, 105, 118)

    private fun accentColor(): Int = Color.rgb(38, 190, 176)

    private fun roundedSurface(fill: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = 18.dp().toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(1.dp(), stroke)
        }

    private fun setupScreen(title: String) {
        val oldTitle = currentScreenTitle
        if (oldTitle != null && oldTitle != title) {
            val contentRoot = findViewById<android.view.ViewGroup>(android.R.id.content)
            val previousView = contentRoot?.getChildAt(0)
            if (previousView != null && ::content.isInitialized) {
                screenBackStack.add(ScreenSnapshot(oldTitle, previousView, content))
                if (screenBackStack.size > 20) screenBackStack.removeAt(0)
            }
        }
        currentScreenTitle = title
        lastBackPressedAt = 0L
        // با جابه‌جایی به صفحه‌ای دیگر، پایش دوره‌ای متوقف می‌شود.
        mainHandler.removeCallbacks(autoMonitorRunnable)
        autoMonitorEnabled = false
        autoMonitorStatusView = null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(screenBackgroundColor())
        }

        root.setOnApplyWindowInsetsListener { view, insets ->

            val bottomInset =
                if (Build.VERSION.SDK_INT >= 30) {
                    insets.getInsets(
                        WindowInsets.Type.navigationBars() or
                            WindowInsets.Type.displayCutout()
                    ).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }

            view.setPadding(0, 0, 0, bottomInset)
            insets
        }

        val header = TextView(this).apply {
            text = "TradeMaster AI | $title"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(16.dp(), 20.dp(), 16.dp(), 20.dp())
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(12, 27, 49), Color.rgb(24, 67, 91))
            ).apply { cornerRadius = 0f }
        }

        root.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val scrollView = ScrollView(this).apply {
            clipToPadding = false
            isFillViewport = true
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14.dp(), 14.dp(), 14.dp(), 24.dp())
        }

        scrollView.addView(content)

        root.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(if (isDarkTheme()) Color.rgb(18, 29, 46) else Color.WHITE)
            gravity = Gravity.CENTER
            elevation = 8.dp().toFloat()
        }

        addNavButton(navigation, "خانه") { showHome() }
        addNavButton(navigation, "سیگنال") { showSignals() }
        addNavButton(navigation, "تاریخچه") { showHistory() }
        addNavButton(navigation, "ریسک") { showRisk() }
        addNavButton(navigation, "معاملات") { showTrades() }

        root.addView(
            navigation,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        setContentView(root)
        root.requestApplyInsets()
    }

    private fun addNavButton(
        parent: LinearLayout,
        title: String,
        action: () -> Unit
    ) {

        val navIcon = when (title) {
            "خانه" -> "⌂"
            "سیگنال" -> "↗"
            "تاریخچه" -> "◷"
            "ریسک" -> "◇"
            "معاملات" -> "▤"
            else -> "•"
        }
        val navColor = if (isDarkTheme()) {
            Color.rgb(120, 224, 211)
        } else {
            Color.rgb(28, 91, 112)
        }
        val button = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = 64.dp()
            setPadding(2.dp(), 5.dp(), 2.dp(), 5.dp())
            isClickable = true
            isFocusable = true
            contentDescription = title
            val rippleBackground = android.util.TypedValue()
            theme.resolveAttribute(
                android.R.attr.selectableItemBackground,
                rippleBackground,
                true
            )
            if (rippleBackground.resourceId != 0) {
                setBackgroundResource(rippleBackground.resourceId)
            } else {
                setBackgroundColor(Color.TRANSPARENT)
            }
            setOnClickListener { action() }

            addView(TextView(this@MainActivity).apply {
                text = navIcon
                textSize = 24f
                gravity = Gravity.CENTER
                setTextColor(navColor)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                28.dp()
            ))

            addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(navColor)
                includeFontPadding = false
                maxLines = 1
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, 64.dp(), 1f)
        )
    }

    // این تابع عمومی است تا TradeScreen بتواند آن را فراخوانی کند.
    fun showHome() {

        // Explicit navigation to the dashboard starts a fresh back stack.
        screenBackStack.clear()
        currentScreenTitle = null
        setupScreen("داشبورد")

        addCard(
            "به TradeMaster AI خوش آمدید",
            "دستیار هوشمند تحلیل بازار و مدیریت معاملات"
        )

        val rowOne = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        addHomeCategoryCard(
            rowOne, "📈", "بازارها",
            "رمزارزها و بورس ایران"
        ) { showCategoryMenu(
            "بازارها",
            "بازار موردنظر را برای مشاهده اطلاعات و تحلیل انتخاب کنید.",
            listOf(
                "بازار رمزارزها" to { showCryptoMarket() },
                "بورس ایران" to { showIranStockMarket() }
            )
        ) }
        addHomeCategoryCard(
            rowOne, "🧠", "تحلیل و فرصت‌ها",
            "سیگنال، اندیکاتور و بک‌تست"
        ) { showCategoryMenu(
            "تحلیل و فرصت‌ها",
            "ابزارهای بررسی بازار و شناسایی فرصت‌های معاملاتی.",
            listOf(
                "فرصت‌های معاملاتی" to { showOpportunities() },
                "تحلیل و دریافت سیگنال" to { showSignals() },
                "اندیکاتورهای تکنیکال" to { showTechnical() },
                "آزمایش استراتژی و بک‌تست" to { showBacktest() },
                "تاریخچه سیگنال‌ها" to { showHistory() }
            )
        ) }
        content.addView(rowOne)

        val rowTwo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        addHomeCategoryCard(
            rowTwo, "💼", "پرتفوی و معاملات",
            "دارایی‌ها، معاملات و گزارش‌ها"
        ) { showCategoryMenu(
            "پرتفوی و معاملات",
            "مدیریت دارایی‌ها، ثبت معاملات و مشاهده عملکرد.",
            listOf(
                "مدیریت پرتفوی بورس ایران" to {
                    setupScreen("مدیریت پرتفوی بورس ایران")
                    IranPortfolioScreen(this, content) { showIranStockMarket() }.show()
                },
                "مدیریت هوشمند و خودکار پرتفوی" to {
                    setupScreen("مدیریت هوشمند پرتفوی بورس ایران")
                    IranPortfolioAutomationScreen(
                        this, content,
                        onOpenPortfolio = {
                            setupScreen("مدیریت پرتفوی بورس ایران")
                            IranPortfolioScreen(this, content) { showIranStockMarket() }.show()
                        },
                        onOpenBroker = {
                            setupScreen("مدیریت کارگزاری‌ها")
                            BrokerIntegrationScreen(this, content) { showHome() }.show()
                        },
                        onBack = { showHome() }
                    ).show()
                },
                "مدیریت معاملات و گزارش‌ها" to { showTrades() }
            )
        ) }
        addHomeCategoryCard(
            rowTwo, "🛡️", "ریسک و خودکار",
            "مدیریت ریسک و کنترل‌های ایمنی"
        ) { showCategoryMenu(
            "ریسک و معامله‌گری خودکار",
            "ابزارهای مدیریت ریسک و تنظیم محدودیت‌های معامله‌گری خودکار.",
            listOf(
                "مدیریت ریسک" to { showRisk() },
                "کنترل‌های معامله‌گری خودکار" to {
                    setupScreen("کنترل‌های معامله‌گری خودکار")
                    AutomatedTradingControlScreen(this, content) { showHome() }.show()
                }
            )
        ) }
        content.addView(rowTwo)

        val rowThree = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        addHomeCategoryCard(
            rowThree, "🔗", "کارگزاری‌ها",
            "اتصال و مدیریت حساب‌ها"
        ) { showCategoryMenu(
            "کارگزاری‌ها و اتصالات",
            "مدیریت اتصال به کارگزاری‌های پشتیبانی‌شده.",
            listOf(
                "اتصال و مدیریت کارگزاری‌ها" to {
                    setupScreen("مدیریت کارگزاری‌ها")
                    BrokerIntegrationScreen(this, content) { showHome() }.show()
                }
            )
        ) }
        addHomeCategoryCard(
            rowThree, "⚙️", "تنظیمات و پایش",
            "هوش مصنوعی و اعلان‌ها"
        ) { showCategoryMenu(
            "تنظیمات و پایش",
            "تنظیم ظاهر برنامه، سرویس هوش مصنوعی و پایش بازار.",
            listOf(
                "ظاهر برنامه و تم روشن/تیره" to { showAppearanceSettings() },
                "تنظیمات حرفه‌ای معاملات" to { showProfessionalSettings() },
                "تنظیمات هوش مصنوعی" to { showAiSettings() },
                "پایش پس‌زمینه و اعلان‌ها" to { showBackgroundMonitoring() }
            )
        ) }
        content.addView(rowThree)

        TradeMasterHelp.add(
            this,
            content,
            "تحلیل‌ها و سیگنال‌ها ابزار کمکی تصمیم‌گیری هستند. پیش از هر معامله، داده‌ها و محدودیت‌های ریسک را بررسی کنید.",
            "نکته ایمنی معاملات"
        )
    }

    private fun addHomeCategoryCard(
        parent: LinearLayout,
        icon: String,
        title: String,
        subtitle: String,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
            background = roundedSurface(
                surfaceColor(),
                if (isDarkTheme()) Color.rgb(54, 75, 96) else Color.rgb(225, 233, 241)
            )
            elevation = 3.dp().toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = title + ". " + subtitle
            setOnClickListener { action() }
        }

        val iconView = TextView(this).apply {
            text = icon
            textSize = 29f
            setTextColor(accentColor())
            setPadding(0, 0, 0, 7.dp())
        }
        val titleView = TextView(this).apply {
            text = title
            textSize = 15.5f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(primaryTextColor())
        }
        val subtitleView = TextView(this).apply {
            text = subtitle
            textSize = 11.5f
            setTextColor(secondaryTextColor())
            setPadding(0, 4.dp(), 0, 0)
        }

        card.addView(iconView)
        card.addView(titleView)
        card.addView(subtitleView)

        val params = LinearLayout.LayoutParams(0, 128.dp(), 1f).apply {
            setMargins(4.dp(), 5.dp(), 4.dp(), 5.dp())
        }
        parent.addView(card, params)
    }

    private fun showCategoryMenu(
        title: String,
        description: String,
        options: List<Pair<String, () -> Unit>>
    ) {
        setupScreen(title)
        TradeMasterHelp.add(this, content, description, "راهنمای $title")
        options.forEach { option ->
            addActionButton(option.first, option.second)
        }
    }

    fun showIranStockMarket() {
        setupScreen("بورس ایران")
        IranStockScreen(this, content) { showHome() }.show()
    }

    private fun showAppearanceSettings() {
        setupScreen("ظاهر برنامه")
        val current = getSharedPreferences(uiPrefsName, MODE_PRIVATE)
            .getString(uiThemeKey, "dark") ?: "dark"
        TradeMasterHelp.add(
            this, content,
            "تم دلخواه را انتخاب کنید. انتخاب شما ذخیره می‌شود و در همه بخش‌هایی که به پوسته عمومی برنامه متصل شده‌اند اعمال خواهد شد.",
            "راهنمای تنظیم ظاهر"
        )
        addCard(
            "وضعیت فعلی",
            if (current == "light") "تم روشن فعال است." else "تم تیره فعال است."
        )
        addActionButton("☀️  فعال‌سازی تم روشن") {
            getSharedPreferences(uiPrefsName, MODE_PRIVATE).edit()
                .putString(uiThemeKey, "light").apply()
            recreate()
        }
        addActionButton("🌙  فعال‌سازی تم تیره") {
            getSharedPreferences(uiPrefsName, MODE_PRIVATE).edit()
                .putString(uiThemeKey, "dark").apply()
            recreate()
        }
    }

    private fun showProfessionalSettings() {
        setupScreen("تنظیمات حرفه‌ای")
        TradeMasterProfessionalSettingsScreen(
            this, content,
            onRefresh = { showProfessionalSettings() },
            onOpenRisk = { showRisk() },
            onOpenAi = { showAiSettings() },
            onOpenNotifications = { showBackgroundMonitoring() },
            onOpenAppearance = { showAppearanceSettings() }
        ).show()
    }

    private fun showAiSettings() {
        setupScreen("تنظیمات هوش مصنوعی")
        val prefs = getSharedPreferences(aiPrefsName, MODE_PRIVATE)
        val currentUrl = prefs.getString(aiGatewayUrlKey, "").orEmpty()

        TradeMasterHelp.add(
            this, content,
            "حالت رایگان: تحلیل الگوریتمی همیشه فعال است. امکان اتصال به سرویس ابری رایگان Groq نیز در معماری پیش‌بینی شده است؛ فعال‌سازی آن پس از آماده‌سازی حساب و کلید امن سرور انجام می‌شود. در آینده OpenAI به‌عنوان گزینه پولی قابل فعال‌سازی است؛ برنامه هرگز خودکار به سرویس پولی منتقل نمی‌شود.\n\nکلیدهای سرویس AI داخل گوشی یا فایل APK ذخیره نمی‌شوند. ارتباط فقط از طریق HTTPS و با اعتبارسنجی Firebase App Check انجام می‌شود.\n\nتا زمانی که نشانی سرور تنظیم و سرویس فعال نشده باشد، هیچ درخواست ابری ارسال نمی‌شود. در صورت اتمام سهمیه Groq، برنامه به تحلیل الگوریتمی ادامه می‌دهد و به سرویس پولی سوئیچ نمی‌کند.",
            "راهنمای هوش مصنوعی و حریم خصوصی"
        )

        val urlInput = EditText(this).apply {
            hint = "نشانی HTTPS سرور هوش مصنوعی"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(currentUrl)
            textSize = 14f
        }
        content.addView(urlInput)

        addActionButton("ذخیره نشانی سرور") {
            try {
                val value = urlInput.text?.toString()?.trim()?.trimEnd('/').orEmpty()
                if (value.isNotEmpty() &&
                    (!value.startsWith("https://", ignoreCase = true) ||
                        value.length > 300 ||
                        value.substringAfter("https://", "").isBlank() ||
                        value.substringAfter("https://", "").contains(" "))
                ) {
                    android.widget.Toast.makeText(
                        this,
                        "نشانی نامعتبر است؛ آدرس کامل HTTPS را وارد کن.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@addActionButton
                }

                val saved = prefs.edit()
                    .putString(aiGatewayUrlKey, value)
                    .commit()

                if (!saved) {
                    android.widget.Toast.makeText(
                        this,
                        "ذخیره‌سازی انجام نشد؛ دوباره تلاش کن.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@addActionButton
                }

                android.widget.Toast.makeText(
                    this,
                    if (value.isBlank()) "نشانی سرور پاک شد." else "نشانی سرور با موفقیت ذخیره شد.",
                    android.widget.Toast.LENGTH_LONG
                ).show()

                android.app.AlertDialog.Builder(this)
                    .setTitle("ذخیره تنظیمات")
                    .setMessage(
                        if (value.isBlank()) {
                            "اتصال ابری غیرفعال است؛ تحلیل الگوریتمی همچنان فعال می‌ماند."
                        } else {
                            "نشانی سرور ذخیره شد. برای استفاده از Groq، اسکن دستی فرصت‌های معاملاتی را اجرا کن."
                        }
                    )
                    .setPositiveButton("متوجه شدم", null)
                    .show()
            } catch (error: Exception) {
                android.widget.Toast.makeText(
                    this,
                    "خطا هنگام ذخیره نشانی: ${error.localizedMessage ?: "نامشخص"}",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }

        val aiTestStatus = TextView(this).apply {
            text = "وضعیت آزمایش اتصال هنوز بررسی نشده است."
            textSize = 14f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
            setPadding(12.dp(), 12.dp(), 12.dp(), 12.dp())
            setBackgroundColor(TradeMasterTheme.surface(this@MainActivity))
        }
        content.addView(aiTestStatus)

        val aiTestButton = Button(this).apply {
            text = "آزمایش اتصال هوش مصنوعی"
            setOnClickListener {
                val testUrl = urlInput.text?.toString()?.trim()?.trimEnd('/').orEmpty()
                if (!testUrl.startsWith("https://", ignoreCase = true) ||
                    testUrl.length > 300 ||
                    testUrl.substringAfter("https://", "").isBlank() ||
                    testUrl.substringAfter("https://", "").contains(" ")
                ) {
                    aiTestStatus.text = "ابتدا نشانی معتبر HTTPS سرور را وارد کنید."
                    return@setOnClickListener
                }

                isEnabled = false
                aiTestStatus.text = "در حال بررسی Firebase App Check، درگاه سرور و پاسخ Groq..."
                val testSnapshot = AiMarketSnapshot(
                    marketType = "crypto",
                    symbol = "TEST",
                    timeframe = "1h",
                    baseSignal = "HOLD",
                    baseScore = 20,
                    indicators = emptyMap()
                )
                AiOpportunityService.analyze(
                    testUrl,
                    testSnapshot,
                    TradeMasterFirebase.tokenProvider
                ) { review, error ->
                    isEnabled = true
                    aiTestStatus.text = if (review != null) {
                        "اتصال موفق است.\n" +
                            "Firebase App Check، سرور و سرویس هوش مصنوعی پاسخ داده‌اند.\n" +
                            "نتیجه آزمایشی: ${review.direction} | اولویت: ${review.priority} | امتیاز: ${review.strengthScore}\n" +
                            review.summary
                    } else {
                        "آزمایش ناموفق بود:\n${error ?: "خطای نامشخص"}\n" +
                            "این پیام برای تشخیص مسیر خطاست؛ تحلیل الگوریتمی برنامه همچنان مستقل است."
                    }
                }
            }
        }
        val aiTestParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 4.dp(), 0, 8.dp()) }
        content.addView(aiTestButton, aiTestParams)

    }

    private fun showBackgroundMonitoring() {
        setupScreen("پایش پس‌زمینه")
        val enabled = BackgroundOpportunityScheduler.isScheduled(this)
        addCard(
            "وضعیت پایش",
            if (enabled) "فعال؛ زمان اجرا را اندروید مدیریت می‌کند." else "غیرفعال"
        )
        TradeMasterHelp.add(
            this, content,
            "پایش بازار در پس‌زمینه با اتصال اینترنت انجام می‌شود. حداقل فاصله دوره‌ای ۱۵ دقیقه است، اما زمان دقیق اجرا تضمین نمی‌شود. اعلان فقط برای سیگنال‌هایی ارسال می‌شود که تحلیل چندتایم‌فریمی و تحلیل مستقل یک‌ساعته هر دو آن‌ها را تأیید کنند. این قابلیت هیچ سفارشی ثبت یا اجرا نمی‌کند.",
            "محدودیت‌های پایش پس‌زمینه"
        )
        if (enabled) {
            addActionButton("توقف پایش پس‌زمینه") {
                BackgroundOpportunityScheduler.cancel(this)
                showBackgroundMonitoring()
            }
        } else {
            addActionButton("فعال‌سازی پایش و اعلان‌ها") {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        4101
                    )
                } else {
                    BackgroundOpportunityScheduler.schedule(this)
                    showBackgroundMonitoring()
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 4101) {
            if (grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {
                BackgroundOpportunityScheduler.schedule(this)
            }
            showBackgroundMonitoring()
        }
    }

    private fun showBacktest() {
        setupScreen("آزمایش استراتژی رمزارزها")
        TradeMasterHelp.add(
            this, content,
            "استراتژی روی کندل‌های گذشته و بدون استفاده از اطلاعات آینده شبیه‌سازی می‌شود. کارمزد هر سمت ۰٫۱٪ و لغزش هر سمت ۰٫۰۵٪ در نظر گرفته می‌شود؛ حداقل امتیاز سیگنال ۶۵ و حداکثر نگهداری ۴۸ کندل است. نتیجه بک‌تست عملکرد آینده را تضمین نمی‌کند. اگر حد ضرر و حد سود در یک کندل لمس شوند، خروج در حد ضرر فرض می‌شود. فروش به‌صورت فروش استقراضی شبیه‌سازی می‌شود و کارمزد تأمین مالی و قواعد لیکوییدیشن در مدل نیست.",
            "راهنمای بک‌تست و محدودیت‌ها"
        )
        val capitalInput = EditText(this).apply {
            hint = "سرمایه اولیه به USDT"
            setText("10000")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 15f
            TradeMasterTheme.styleInput(this@MainActivity, this)
        }
        val riskInput = EditText(this).apply {
            hint = "ریسک هر معامله (درصد)"
            setText("1")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 15f
            TradeMasterTheme.styleInput(this@MainActivity, this)
        }
        content.addView(capitalInput)
        content.addView(riskInput)

        val status = TextView(this).apply {
            text = "نتیجه بک‌تست پس از اجرا نمایش داده می‌شود."
            textSize = 15f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
            setPadding(16.dp(), 18.dp(), 16.dp(), 18.dp())
            setBackgroundColor(TradeMasterTheme.surface(this@MainActivity))
        }
        content.addView(status)

        val symbols = listOf(
            "بیت‌کوین (BTC)" to "BTCUSDT",
            "اتریوم (ETH)" to "ETHUSDT",
            "بایننس‌کوین (BNB)" to "BNBUSDT",
            "سولانا (SOL)" to "SOLUSDT",
            "ریپل (XRP)" to "XRPUSDT",
            "کاردانو (ADA)" to "ADAUSDT",
            "دوج‌کوین (DOGE)" to "DOGEUSDT",
            "چین‌لینک (LINK)" to "LINKUSDT",
            "آوالانچ (AVAX)" to "AVAXUSDT",
            "لایت‌کوین (LTC)" to "LTCUSDT"
        )
        val intervals = arrayOf("15m", "1h", "4h", "1d")

        addActionButton("انتخاب رمزارز و اجرای بک‌تست") {
            AlertDialog.Builder(this)
                .setTitle("رمزارز موردنظر را انتخاب کنید")
                .setItems(symbols.map { it.first }.toTypedArray()) { _, symbolIndex ->
                    AlertDialog.Builder(this)
                        .setTitle("بازه زمانی را انتخاب کنید")
                        .setItems(intervals) { _, intervalIndex ->
                            val selected = symbols[symbolIndex]
                            val interval = intervals[intervalIndex]
                            val initialCapital = capitalInput.text.toString().toDoubleOrNull()
                            val riskPercent = riskInput.text.toString().toDoubleOrNull()
                            if (initialCapital == null || initialCapital <= 0.0 ||
                                riskPercent == null || riskPercent <= 0.0 || riskPercent > 5.0
                            ) {
                                status.text = "سرمایه باید مثبت باشد و ریسک هر معامله بین صفر تا ۵ درصد قرار گیرد."
                                return@setItems
                            }
                            status.text = "${selected.first}\nدریافت ۵۰۰ کندل بازه $interval..."
                            fetchMarketData(selected.second, interval, 500) { candles, error ->
                                if (error != null || candles == null) {
                                    status.text = "دریافت داده ناموفق بود.\n${error ?: "خطای نامشخص"}"
                                    return@fetchMarketData
                                }
                                status.text = "داده دریافت شد؛ در حال اجرای بک‌تست..."
                                Thread({
                                    val result = CryptoBacktester.run(
                                        candles,
                                        initialCapital = initialCapital,
                                        riskPercent = riskPercent
                                    )
                                    mainHandler.post {
                                        if (result == null) {
                                            status.text = "داده کافی یا معتبر برای بک‌تست وجود ندارد."
                                            return@post
                                        }
                                        val pf = result.profitFactor?.let {
                                            String.format(Locale.US, "%.2f", it)
                                        } ?: if (result.netProfit > 0.0) "بدون زیان ثبت‌شده" else "—"
                                        status.text = buildString {
                                            append("نتیجه بک‌تست ${selected.first} | $interval\n\n")
                                            append("سرمایه اولیه: ${formatPrice(result.initialCapital)}\n")
                                            append("سرمایه نهایی: ${formatPrice(result.finalCapital)}\n")
                                            append("سود/زیان خالص: ${formatPrice(result.netProfit)}\n")
                                            append("بازده: ${String.format(Locale.US, "%.2f", result.returnPercent)}٪\n")
                                            append("تعداد معاملات: ${result.totalTrades}\n")
                                            append("معاملات سودده: ${result.winningTrades}\n")
                                            append("معاملات زیان‌ده: ${result.losingTrades}\n")
                                            append("درصد موفقیت: ${String.format(Locale.US, "%.2f", result.winRatePercent)}٪\n")
                                            append("Profit Factor: $pf\n")
                                            append("حداکثر افت سرمایه: ${String.format(Locale.US, "%.2f", result.maxDrawdownPercent)}٪\n")
                                            append("میانگین سود/زیان هر معامله: ${formatPrice(result.averageTradeProfit)}\n")
                                            append("میانگین R: ${String.format(Locale.US, "%.2f", result.averageRMultiple)}")
                                            append("\n\nآخرین معاملات:\n")
                                            result.trades.takeLast(5).forEach { trade ->
                                                val sideName = if (trade.side == SignalType.BUY) "خرید" else "فروش"
                                                append("$sideName | ورود: ${formatPrice(trade.entryPrice)} | خروج: ${formatPrice(trade.exitPrice)}")
                                                append(" | سود/زیان: ${formatPrice(trade.netProfit)} | ${trade.exitReason}\n")
                                            }
                                        }
                                    }
                                }, "TradeMaster-Backtest").start()
                            }
                        }
                        .setNegativeButton("انصراف", null)
                        .show()
                }
                .setNegativeButton("انصراف", null)
                .show()
        }
    }

    private fun showTrades() {
        setupScreen("مدیریت معاملات")
        TradeScreen(this, content).show()
    }

    private fun showSignals() {

        setupScreen("سیگنال‌های زنده بازار")

        val symbols = listOf(
            "بیت‌کوین (BTC)" to "BTCUSDT",
            "اتریوم (ETH)" to "ETHUSDT",
            "بایننس‌کوین (BNB)" to "BNBUSDT",
            "سولانا (SOL)" to "SOLUSDT",
            "ریپل (XRP)" to "XRPUSDT",
            "کاردانو (ADA)" to "ADAUSDT",
            "دوج‌کوین (DOGE)" to "DOGEUSDT",
            "چین‌لینک (LINK)" to "LINKUSDT",
            "آوالانچ (AVAX)" to "AVAXUSDT",
            "لایت‌کوین (LTC)" to "LTCUSDT"
        )

        var selectedSymbolIndex = 0
        var requestId = 0

        val statusView = TextView(this).apply {
            text = "در حال آماده‌سازی تحلیل زنده..."
            textSize = 15f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
            setPadding(16.dp(), 18.dp(), 16.dp(), 18.dp())
            setBackgroundColor(TradeMasterTheme.surface(this@MainActivity))
        }
        content.addView(statusView)

        fun loadLiveSignal() {
            requestId++
            val thisRequest = requestId
            val selected = symbols[selectedSymbolIndex]

            statusView.text =
                "${selected.first}\nدر حال دریافت ۲۰۰ کندل یک‌ساعته از بازار..."

            fetchMarketData(selected.second, "1h", 200) { candles, error ->
                if (thisRequest != requestId) return@fetchMarketData

                if (error != null || candles == null) {
                    statusView.text =
                        "${selected.first}\n\nدریافت اطلاعات بازار ناموفق بود.\n" +
                        (error ?: "خطای نامشخص")
                    return@fetchMarketData
                }

                val analysis = CryptoSignalAnalyzer.analyze(
                    selected.second,
                    candles
                )

                if (analysis == null) {
                    statusView.text =
                        "${selected.first}\n\nداده کافی یا معتبر برای تحلیل وجود ندارد. " +
                        "لطفاً دوباره تلاش کنید."
                    return@fetchMarketData
                }

                val result = analysis.result
                val signalName = when (result.type) {
                    SignalType.BUY -> "خرید؛ نیازمند بررسی و تأیید شما"
                    SignalType.SELL -> "فروش؛ نیازمند بررسی و تأیید شما"
                    SignalType.HOLD -> "انتظار؛ فعلاً ورود نکنید"
                }

                val candleTime = IranDateFormatter.format(
                    this@MainActivity,
                    analysis.candleCloseTime
                )

                statusView.text =
                    "${selected.first}\n\n" +
                    "نتیجه تحلیل یک‌ساعته: $signalName\n" +
                    "امتیاز سیگنال: ${result.score} از ۱۰۰\n" +
                    "قیمت آخرین کندل بسته‌شده: ${formatPrice(analysis.latestPrice)} USDT\n" +
                    "زمان بسته‌شدن کندل: $candleTime\n\n" +
                    "روند بازار: ${analysis.trend}\n" +
                    "RSI: ${formatPrice(analysis.rsi)}\n" +
                    "MACD: ${String.format(Locale.US, "%.6f", analysis.macd)}\n" +
                    "خط سیگنال: ${String.format(Locale.US, "%.6f", analysis.signalLine)}\n" +
                    "نسبت حجم به میانگین: ${String.format(Locale.US, "%.2f", analysis.volumeRatio)}\n\n" +
                    "قیمت ورود مرجع: ${formatPrice(result.entryPrice)} USDT\n" +
                    "حد ضرر محاسباتی: ${formatPrice(result.stopLoss)} USDT\n" +
                    "حد سود محاسباتی: ${formatPrice(result.takeProfit)} USDT\n\n" +
                    "دلایل تحلیل:\n" +
                    result.reasons.joinToString("\n") { "• $it" } +
                    "\n\nتوجه: این تحلیل بر پایه داده‌های عمومی بازار است؛ " +
                    "تضمینی برای سود نیست و هیچ سفارش واقعی ثبت نمی‌شود."

                saveSignal(result)
            }
        }

        addActionButton("انتخاب رمزارز") {
            val names = symbols.map { it.first }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("رمزارز موردنظر را انتخاب کنید")
                .setSingleChoiceItems(names, selectedSymbolIndex) { dialog, which ->
                    selectedSymbolIndex = which
                    dialog.dismiss()
                    loadLiveSignal()
                }
                .setNegativeButton("انصراف", null)
                .show()
        }

        addActionButton("به‌روزرسانی تحلیل زنده") {
            loadLiveSignal()
        }

        addActionButton("تحلیل پیشرفته شش تایم‌فریمی") {
            showCryptoMarket()
        }

        addWarning(
            "تحلیل فقط پس از بسته‌شدن کندل یک‌ساعته انجام می‌شود تا " +
            "سیگنال بر اساس کندل ناتمام صادر نشود. قبل از هر تصمیم، " +
            "حد ضرر و اندازه موقعیت را بررسی کنید."
        )

        loadLiveSignal()
    }

    private fun saveSignal(result: SignalResult) {

        val prefs = getSharedPreferences(
            prefsName,
            MODE_PRIVATE
        )

        val history = JSONArray(getHistory())

        val item = JSONObject().apply {
            put("type", result.type.name)
            put("score", result.score)
            put("entry", result.entryPrice)
            put("stop", result.stopLoss)
            put("target", result.takeProfit)

            put("timestamp", System.currentTimeMillis())
        }

        history.put(item)

        prefs.edit()
            .putString(historyKey, history.toString())
            .apply()
    }

    private fun getHistory(): String {
        return getSharedPreferences(
            prefsName,
            MODE_PRIVATE
        ).getString(historyKey, "[]") ?: "[]"
    }    private fun showHistory() {

        setupScreen("تاریخچه سیگنال‌ها")

        val history = JSONArray(getHistory())

        if (history.length() == 0) {

            addCard(
                "تاریخچه",
                "هنوز سیگنالی ثبت نشده است."
            )

        } else {

            for (i in history.length() - 1 downTo 0) {

                val item = history.getJSONObject(i)

                val type = when (item.optString("type")) {
                    "BUY" -> "خرید"
                    "SELL" -> "فروش"
                    else -> "انتظار"
                }

                val savedAt = item.optLong("timestamp", 0L)
                val legacyDate = item.optString("date")
                val signalDate = when {
                    savedAt > 0L -> IranDateFormatter.format(this@MainActivity, savedAt)
                    legacyDate.isNotBlank() -> {
                        val legacyTime = try {
                            SimpleDateFormat("yyyy/MM/dd - HH:mm:ss", Locale.getDefault())
                                .parse(legacyDate)?.time ?: 0L
                        } catch (_: Exception) { 0L }
                        if (legacyTime > 0L) IranDateFormatter.format(this@MainActivity, legacyTime)
                        else legacyDate
                    }
                    else -> "نامشخص"
                }
                val message =
                    "نوع: $type\n" +
                    "امتیاز: ${item.optInt("score")}\n" +
                    "قیمت ورود: ${formatPrice(item.optDouble("entry"))}\n" +
                    "تاریخ: $signalDate"

                addCard("سیگنال ${i + 1}", message)
            }
        }

        addActionButton("پاک کردن تاریخچه") {
            confirmClearHistory()
        }
    }

    private fun confirmClearHistory() {

        AlertDialog.Builder(this)
            .setTitle("پاک کردن تاریخچه")
            .setMessage(
                "آیا از پاک کردن تمام تاریخچه مطمئن هستید؟"
            )
            .setPositiveButton("بله") { _, _ ->

                getSharedPreferences(
                    prefsName,
                    MODE_PRIVATE
                ).edit()
                    .putString(historyKey, "[]")
                    .apply()

                showHistory()
            }
            .setNegativeButton("خیر", null)
            .show()
    }

    private fun showRisk() {

        setupScreen("مدیریت ریسک")

        addCard(
            "ماشین‌حساب هوشمند مدیریت ریسک",
            "حجم معامله، مبلغ ریسک، ارزش موقعیت و نسبت سود به زیان را محاسبه کنید."
        )

        val capitalInput = addNumberInput(
            "سرمایه کل حساب",
            "10000"
        )

        val riskInput = addNumberInput(
            "درصد ریسک هر معامله",
            "1"
        )

        val entryInput = addNumberInput(
            "قیمت ورود",
            "100"
        )

        val stopInput = addNumberInput(
            "قیمت حد ضرر",
            "95"
        )

        val targetInput = addNumberInput(
            "قیمت حد سود",
            "110"
        )

        val resultView = TextView(this).apply {
            textSize = 15f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
            setPadding(12.dp(), 16.dp(), 12.dp(), 16.dp())
        }

        content.addView(resultView)

        addActionButton("محاسبه مدیریت ریسک") {

            val capital = capitalInput.text.toString().toDoubleOrNull()
            val riskPercent = riskInput.text.toString().toDoubleOrNull()
            val entry = entryInput.text.toString().toDoubleOrNull()
            val stop = stopInput.text.toString().toDoubleOrNull()
            val target = targetInput.text.toString().toDoubleOrNull()

            if (capital == null || riskPercent == null ||
                entry == null || stop == null || target == null) {
                resultView.text = "لطفاً همه مقادیر را به‌درستی وارد کنید."
                return@addActionButton
            }

            val calculation = RiskManager.calculate(
                capital = capital,
                riskPercent = riskPercent,
                entryPrice = entry,
                stopLoss = stop,
                takeProfit = target
            )

            if (calculation == null) {
                resultView.text =
                    "مقادیر معتبر نیستند. حد ضرر و حد سود باید در جهت درست معامله قرار بگیرند؛ " +
                    "برای خرید: حد ضرر پایین‌تر و حد سود بالاتر از ورود، و برای فروش برعکس."
                return@addActionButton
            }

            val direction = if (calculation.type == TradeType.BUY) "خرید" else "فروش"
            val warnings = mutableListOf<String>()

            if (calculation.positionValue > capital) {
                warnings.add("ارزش موقعیت از سرمایه حساب بیشتر است؛ استفاده از اهرم یا معامله اسپات را بررسی کنید.")
            }
            if (calculation.rewardRiskRatio < 1.5) {
                warnings.add("نسبت سود به زیان کمتر از ۱٫۵ است؛ کیفیت این موقعیت را دوباره بررسی کنید.")
            }

            resultView.text =
                "جهت معامله: $direction\n\n" +
                "مبلغ ریسک مجاز: ${formatNumber(calculation.riskAmount)}\n\n" +
                "ریسک هر واحد: ${formatNumber(calculation.riskPerUnit)}\n\n" +
                "حجم پیشنهادی: ${formatQuantity(calculation.quantity)}\n\n" +
                "ارزش کل موقعیت: ${formatNumber(calculation.positionValue)}\n\n" +
                "درصد سرمایه درگیر: ${formatNumber(calculation.capitalUsagePercent)}٪\n\n" +
                "سود احتمالی تا حد سود: ${formatNumber(calculation.potentialProfit)}\n\n" +
                "نسبت سود به زیان: ۱ به ${formatNumber(calculation.rewardRiskRatio)}" +
                if (warnings.isNotEmpty()) "\n\nهشدارها:\n• " + warnings.joinToString("\n• ") else ""
        }

        addActionButton("پاک کردن ورودی‌ها") {
            capitalInput.setText("")
            riskInput.setText("")
            entryInput.setText("")
            stopInput.setText("")
            targetInput.setText("")
            resultView.text = ""
        }

        TradeMasterHelp.add(
            this, content,
            "محاسبه بر اساس فاصله قیمت ورود تا حد ضرر انجام می‌شود و کارمزد، لغزش قیمت، ارزش قرارداد و محدودیت صرافی را لحاظ نمی‌کند. این ابزار سفارش واقعی ثبت نمی‌کند.",
            "محدودیت‌های محاسبه ریسک"
        )
    }

    private fun addNumberInput(
        title: String,
        defaultValue: String
    ): EditText {

        val label = TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
        }

        content.addView(label)

        val input = EditText(this).apply {
            setSingleLine(true)

            inputType =
                InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL or
                    InputType.TYPE_NUMBER_FLAG_SIGNED

            setText(defaultValue)
            textSize = 16f
            TradeMasterTheme.styleInput(this@MainActivity, this)
        }

        content.addView(input)

        return input
    }

    private fun addCardTo(
        parent: LinearLayout,
        title: String,
        message: String
    ) {

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 15.dp(), 16.dp(), 15.dp())
            background = roundedSurface(
                surfaceColor(),
                if (isDarkTheme()) Color.rgb(48, 67, 88) else Color.rgb(228, 235, 243)
            )
            elevation = 2.dp().toFloat()
        }

        val titleView = TextView(this).apply {
            text = title
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(primaryTextColor())
        }

        val messageView = TextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(secondaryTextColor())
            setPadding(0, 8.dp(), 0, 0)
        }

        card.addView(titleView)
        card.addView(messageView)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 5.dp(), 0, 8.dp())

        parent.addView(card, params)
    }

    private fun addCard(
        title: String,
        message: String
    ) {
        addCardTo(content, title, message)
    }

    private fun addWarning(message: String) {

        val warning = TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(if (isDarkTheme()) Color.rgb(255, 218, 150) else Color.rgb(130, 75, 10))
            setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
            background = roundedSurface(
                if (isDarkTheme()) Color.rgb(67, 49, 29) else Color.rgb(255, 242, 215)
            )
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 8.dp(), 0, 12.dp())

        content.addView(warning, params)
    }

    private fun addActionButton(
        text: String,
        action: () -> Unit
    ) {

        val button = Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            TradeMasterTheme.styleButton(this@MainActivity, this)
            setOnClickListener { action() }
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.setMargins(0, 4.dp(), 0, 8.dp())

        content.addView(button, params)
    }

    private fun formatQuantity(value: Double): String {
        return String.format(Locale.US, "%.6f", value)
    }

    private fun formatNumber(value: Double): String {
        return String.format(Locale.US, "%.2f", value)
    }

    private fun formatPrice(value: Double?): String {
        return if (value == null || !value.isFinite()) {
            "-"
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    private fun showTechnical() {

        setupScreen("اندیکاتورهای تکنیکال")

        val rsiData =
            TechnicalIndicators.calculateRsi(prices)

        val macdData =
            TechnicalIndicators.calculateMacd(prices)

        addCard(
            "RSI",
            if (rsiData.isNotEmpty()) {
                formatPrice(rsiData.last())
            } else {
                "اطلاعات کافی نیست"
            }
        )

        addCard(
            "MACD",
            if (macdData.first.isNotEmpty()) {
                formatPrice(macdData.first.last())
            } else {
                "اطلاعات کافی نیست"
            }
        )

        addCard(
            "Signal Line",
            if (macdData.second.isNotEmpty()) {
                formatPrice(macdData.second.last())
            } else {
                "اطلاعات کافی نیست"
            }
        )

        if (rsiData.isNotEmpty()) {
            content.addView(
                IndicatorChartView(rsiData, "نمودار RSI")
            )
        }

        if (macdData.first.isNotEmpty()) {
            content.addView(
                IndicatorChartView(macdData.first, "نمودار MACD")
            )
        }
    } // پایان تابع نمایش اندیکاتورها

    // دریافت کندل‌های بازار از Binance
    private fun fetchMarketData(
        symbol: String,
        callback: (List<MarketCandle>?, String?) -> Unit
    ) {
        fetchMarketData(
            symbol = symbol,
            interval = "1h",
            limit = 100,
            callback = callback
        )
    }

    // دریافت داده در تایم‌فریم و تعداد کندل دلخواه
    private fun fetchMarketData(
        symbol: String,
        interval: String,
        limit: Int,
        callback: (List<MarketCandle>?, String?) -> Unit
    ) {
        val supportedIntervals = setOf("15m", "1h", "4h", "1d", "1w", "1M")

        if (interval !in supportedIntervals) {
            mainHandler.post {
                callback(null, "تایم‌فریم انتخاب‌شده پشتیبانی نمی‌شود.")
            }
            return
        }

        Thread {
            val safeSymbol = symbol.trim().uppercase(Locale.ROOT)
            if (!safeSymbol.matches(Regex("[A-Z0-9]{5,20}")) ||
                limit !in 2..1000
            ) {
                mainHandler.post {
                    callback(null, "نماد یا تعداد کندل درخواستی معتبر نیست.")
                }
                return@Thread
            }

            val servers = listOf(
                "https://data-api.binance.vision",
                "https://api-gcp.binance.com",
                "https://api1.binance.com",
                "https://api2.binance.com",
                "https://api3.binance.com"
            )

            var result: List<MarketCandle>? = null
            var lastError = "اتصال به سرورهای بازار ناموفق بود."

            for (server in servers) {
                var connection: HttpURLConnection? = null

                try {
                    val requestUrl =
                        "$server/api/v3/klines" +
                            "?symbol=$safeSymbol" +
                            "&interval=$interval" +
                            "&limit=${limit.coerceIn(1, 1000)}"

                    connection =
                        URL(requestUrl).openConnection() as HttpURLConnection

                    connection.requestMethod = "GET"
                    connection.connectTimeout = 15000
                    connection.readTimeout = 15000
                    connection.instanceFollowRedirects = true
                    connection.setRequestProperty("Accept", "application/json")
                    connection.setRequestProperty(
                        "User-Agent",
                        "TradeMaster-AI/1.6 Android"
                    )
                    connection.setRequestProperty("Cache-Control", "no-cache")

                    val responseCode = connection.responseCode

                    if (responseCode != HttpURLConnection.HTTP_OK) {
                        val errorBody = connection.errorStream
                            ?.bufferedReader()
                            ?.use { it.readText() }
                            ?: ""

                        lastError = "HTTP $responseCode از سرور $server"
                        if (errorBody.isNotBlank()) {
                            lastError += " : $errorBody"
                        }
                        continue
                    }

                    val response = connection.inputStream
                        .bufferedReader()
                        .use { it.readText() }

                    val json = JSONArray(response)
                    val candles = mutableListOf<MarketCandle>()

                    for (i in 0 until json.length()) {
                        val item = json.getJSONArray(i)
                        if (item.length() < 7) {
                            throw IllegalStateException("ساختار کندل دریافتی ناقص است.")
                        }
                        val candle = MarketCandle(
                            openTime = item.getLong(0),
                            open = item.getString(1).toDouble(),
                            high = item.getString(2).toDouble(),
                            low = item.getString(3).toDouble(),
                            close = item.getString(4).toDouble(),
                            volume = item.getString(5).toDouble(),
                            closeTime = item.getLong(6)
                        )
                        val valid = listOf(
                            candle.open, candle.high, candle.low,
                            candle.close, candle.volume
                        ).all { it.isFinite() } &&
                            candle.open > 0.0 && candle.high > 0.0 &&
                            candle.low > 0.0 && candle.close > 0.0 &&
                            candle.volume >= 0.0 &&
                            candle.high >= maxOf(candle.open, candle.close, candle.low) &&
                            candle.low <= minOf(candle.open, candle.close, candle.high) &&
                            candle.closeTime >= candle.openTime
                        if (!valid) {
                            throw IllegalStateException("کندل نامعتبر در پاسخ سرور.")
                        }
                        candles.add(candle)
                    }

                    val ordered = candles.sortedBy { it.openTime }
                    if (ordered.isEmpty()) {
                        lastError = "اطلاعات دریافتی از سرور خالی است."
                        continue
                    }
                    if (ordered.zipWithNext().any { (first, second) ->
                        second.openTime <= first.openTime ||
                            second.closeTime <= first.closeTime
                    }) {
                        throw IllegalStateException("ترتیب زمانی کندل‌های دریافتی نامعتبر است.")
                    }

                    result = ordered
                    break
                } catch (e: Exception) {
                    lastError = e.message ?: "خطای نامشخص در دریافت اطلاعات"
                } finally {
                    connection?.disconnect()
                }
            }

            mainHandler.post {
                callback(
                    result,
                    if (result == null) lastError else null
                )
            }
        }.start()
    }

    // اسکن و پایش دوره‌ای رمزارزها - نسخه ۲٫۰
    private fun showOpportunities(automatic: Boolean = false) {
        setupScreen("فرصت‌های معاملاتی")
        autoMonitorEnabled = automatic
        opportunityScanId++
        val thisScan = opportunityScanId

        TradeMasterHelp.add(
            this, content,
            "برنامه رمزارزهای منتخب را در شش تایم‌فریم بررسی می‌کند. با فعال‌کردن پایش خودکار، اسکن بعدی ۵ دقیقه پس از پایان اسکن جاری آغاز می‌شود. پایش فقط تا زمانی فعال است که برنامه در پیش‌زمینه و همین صفحه باز باشد؛ با خروج از برنامه متوقف می‌شود. این نسخه اعلان پس‌زمینه ارسال نمی‌کند. نتایج فرصت‌های احتمالی هستند و سفارش واقعی ثبت نمی‌شود.",
            "راهنمای پایش فرصت‌های معاملاتی"
        )

        val statusView = TextView(this).apply {
            text = "آماده‌سازی اسکن بازار..."
            textSize = 15f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
            setPadding(16.dp(), 18.dp(), 16.dp(), 18.dp())
            setBackgroundColor(TradeMasterTheme.surface(this@MainActivity))
        }
        content.addView(statusView)
        autoMonitorStatusView = statusView

        val symbols = listOf(
            "بیت‌کوین (BTC)" to "BTCUSDT",
            "اتریوم (ETH)" to "ETHUSDT",
            "بایننس‌کوین (BNB)" to "BNBUSDT",
            "سولانا (SOL)" to "SOLUSDT",
            "ریپل (XRP)" to "XRPUSDT",
            "کاردانو (ADA)" to "ADAUSDT",
            "دوج‌کوین (DOGE)" to "DOGEUSDT",
            "چین‌لینک (LINK)" to "LINKUSDT",
            "آوالانچ (AVAX)" to "AVAXUSDT",
            "لایت‌کوین (LTC)" to "LTCUSDT"
        )
        val intervals = listOf("15m", "1h", "4h", "1d", "1w", "1M")
        data class OpportunityCandidate(
            val confirmed: Boolean,
            val direction: TimeframeDirection,
            val score: Int,
            val text: String,
            val snapshot: AiMarketSnapshot?
        )
        val candidates = mutableListOf<OpportunityCandidate>()
        val skipped = mutableListOf<String>()

        fun finishScan() {
            if (thisScan != opportunityScanId) return
            val ranked = candidates.sortedWith(
                compareByDescending<OpportunityCandidate> { it.confirmed }
                    .thenByDescending { it.score }
            )
            val reviews = mutableMapOf<String, String>()
            val reviewColors = mutableMapOf<String, Int>()
            val aiUrl = getSharedPreferences(aiPrefsName, MODE_PRIVATE)
                .getString(aiGatewayUrlKey, "")?.trim().orEmpty()

            fun renderResults() {
                if (thisScan != opportunityScanId) return
                val heading = "نتیجه اسکن ${symbols.size} رمزارز | سبک: معاملات روزانه\n\n"
                val body: CharSequence = if (ranked.isEmpty()) {
                    "در این اسکن فرصت تأییدشده‌ای پیدا نشد.\n" +
                        "موارد بررسی‌نشده: ${skipped.size}\n" +
                        "می‌توانید بعداً دوباره اسکن کنید."
                } else {
                    val formatted = SpannableStringBuilder()
                    ranked.forEachIndexed { index, candidate ->
                        if (index > 0) formatted.append("\n\n────────────────────\n\n")
                        val candidateColor = when {
                            candidate.confirmed &&
                                candidate.direction == TimeframeDirection.BULLISH &&
                                candidate.score >= 85 -> TradeMasterTheme.success(this@MainActivity)
                            candidate.confirmed &&
                                candidate.direction == TimeframeDirection.BEARISH -> TradeMasterTheme.danger(this@MainActivity)
                            candidate.direction == TimeframeDirection.NEUTRAL ||
                                !candidate.confirmed -> TradeMasterTheme.caution(this@MainActivity)
                            else -> TradeMasterTheme.muted(this@MainActivity)
                        }
                        val markerStart = formatted.length
                        formatted.append("● ")
                        formatted.setSpan(
                            ForegroundColorSpan(candidateColor),
                            markerStart,
                            formatted.length - 1,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        formatted.append(candidate.text)

                        val symbol = candidate.snapshot?.symbol.orEmpty()
                        val review = reviews[symbol]
                        if (review != null) {
                            formatted.append("\n\n")
                            val reviewMarkerStart = formatted.length
                            formatted.append("● ")
                            formatted.setSpan(
                                ForegroundColorSpan(reviewColors[symbol] ?: TradeMasterTheme.muted(this@MainActivity)),
                                reviewMarkerStart,
                                formatted.length - 1,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            formatted.append("========== بررسی هوش مصنوعی ==========\n")
                            formatted.append(review)
                        }
                    }
                    formatted
                }
                statusView.text = SpannableStringBuilder(heading).append(body).append(
                    if (skipped.isNotEmpty()) "\n\nداده ناکافی/خطا برای: ${skipped.joinToString("، ")}" else ""
                )
            }

            // AI is a secondary reviewer. Automatic scans remain algorithm-only to avoid repeated API usage.
            if (!automatic && aiUrl.startsWith("https://")) {
                val eligible = ranked.filter {
                    it.confirmed && it.score >= 65 && it.snapshot != null
                }.take(2)

                fun reviewNext(index: Int) {
                    if (thisScan != opportunityScanId || index >= eligible.size) {
                        renderResults()
                        return
                    }
                    val candidate = eligible[index]
                    val snapshot = candidate.snapshot ?: return reviewNext(index + 1)
                    statusView.text = statusView.text.toString() +
                        "\n\nدر حال دریافت بازبینی هوش مصنوعی برای ${snapshot.symbol}..."
                    AiOpportunityService.analyze(
                        aiUrl,
                        snapshot,
                        TradeMasterFirebase.tokenProvider
                    ) { review, error ->
                        if (thisScan != opportunityScanId) return@analyze
                        if (review != null) {
                            reviewColors[snapshot.symbol] = when (review.direction) {
                                "bullish" -> if (review.priority == "high") TradeMasterTheme.success(this@MainActivity) else TradeMasterTheme.caution(this@MainActivity)
                                "bearish" -> TradeMasterTheme.danger(this@MainActivity)
                                else -> TradeMasterTheme.caution(this@MainActivity)
                            }
                        } else {
                            reviewColors[snapshot.symbol] = TradeMasterTheme.muted(this@MainActivity)
                        }
                        val reviewText = if (review != null) {
                            val direction = when (review.direction) {
                                "bullish" -> "صعودی"
                                "bearish" -> "نزولی"
                                else -> "خنثی"
                            }
                            val priority = when (review.priority) {
                                "high" -> "بالا"
                                "medium" -> "متوسط"
                                else -> "پایین"
                            }
                            buildString {
                                append("جهت ارزیابی: $direction\n")
                                append("امتیاز کیفی AI: ${review.strengthScore} از ۱۰۰\n")
                                append("اولویت: $priority\n")
                                append("جمع‌بندی: ${review.summary}")
                                if (review.bullishFactors.isNotEmpty()) {
                                    append("\nعوامل مثبت: ${review.bullishFactors.joinToString("؛ ")}")
                                }
                                if (review.bearishFactors.isNotEmpty()) {
                                    append("\nعوامل منفی: ${review.bearishFactors.joinToString("؛ ")}")
                                }
                                if (review.riskFactors.isNotEmpty()) {
                                    append("\nریسک‌ها: ${review.riskFactors.joinToString("؛ ")}")
                                }
                                if (review.invalidationConditions.isNotEmpty()) {
                                    append("\nشرایط بی‌اعتبارشدن تحلیل: ${review.invalidationConditions.joinToString("؛ ")}")
                                }
                                append("\n\nاین امتیاز احتمال سود نیست و AI اجازه ارتقای سیگنال الگوریتمی ضعیف را ندارد.")
                            }
                        } else {
                            "بازبینی AI در دسترس نیست: ${error ?: "خطای نامشخص"}\nتحلیل الگوریتمی بدون تغییر باقی مانده است."
                        }
                        reviews[snapshot.symbol] = reviewText
                        renderResults()
                        reviewNext(index + 1)
                    }
                }
                reviewNext(0)
            } else {
                // Always show algorithmic scan results when AI review is not configured
                // or when the scan is automatic.
                renderResults()
            }

            if (autoMonitorEnabled) {
                statusView.text = statusView.text.toString() +
                    "\n\nپایش خودکار فعال است؛ اسکن بعدی ۵ دقیقه پس از پایان این اسکن انجام می‌شود."
                mainHandler.removeCallbacks(autoMonitorRunnable)
                mainHandler.postDelayed(autoMonitorRunnable, autoMonitorIntervalMs)
            }
        }

        fun scanSymbol(symbolIndex: Int) {
            if (thisScan != opportunityScanId) return
            if (symbolIndex >= symbols.size) {
                finishScan()
                return
            }

            val (displayName, symbol) = symbols[symbolIndex]
            val marketData = mutableMapOf<String, List<MarketCandle>>()

            fun fetchInterval(intervalIndex: Int) {
                if (thisScan != opportunityScanId) return
                if (intervalIndex >= intervals.size) {
                    val analysis = MultiTimeframeAnalyzer.analyze(
                        marketData,
                        TradingStyle.DAY_TRADING
                    )
                    if (analysis == null) {
                        skipped.add(displayName)
                    } else {
                        // تأیید دوم: موتور سیگنال مستقل روی کندل‌های بسته‌شده یک‌ساعته
                        val hourlyAnalysis = CryptoSignalAnalyzer.analyze(
                            symbol,
                            marketData["1h"] ?: emptyList()
                        )
                        val hourlyType = hourlyAnalysis?.result?.type
                        val directionMatches = when (analysis.direction) {
                            TimeframeDirection.BULLISH -> hourlyType == SignalType.BUY
                            TimeframeDirection.BEARISH -> hourlyType == SignalType.SELL
                            TimeframeDirection.NEUTRAL -> false
                        }
                        val confirmed = analysis.signalAllowed && directionMatches
                        val signal = when {
                            confirmed && analysis.direction == TimeframeDirection.BULLISH ->
                                "خرید؛ تأییدشده در چند تایم‌فریم و تحلیل یک‌ساعته"
                            confirmed && analysis.direction == TimeframeDirection.BEARISH ->
                                "فروش؛ تأییدشده در چند تایم‌فریم و تحلیل یک‌ساعته"
                            analysis.signalAllowed ->
                                "در انتظار تأیید دوم؛ فعلاً ورود پیشنهاد نمی‌شود"
                            else -> "انتظار؛ شرایط ورود کامل نیست"
                        }
                        val entryReference = hourlyAnalysis?.latestPrice
                            ?: marketData["1h"]
                                ?.filter { it.closeTime < System.currentTimeMillis() }
                                ?.maxByOrNull { it.closeTime }?.close
                            ?: 0.0
                        val hourlyScore = hourlyAnalysis?.result?.score ?: 0
                        val combinedScore = if (hourlyAnalysis != null) {
                            (analysis.score + hourlyScore) / 2
                        } else {
                            analysis.score
                        }
                        val reasons = (
                            analysis.reasons +
                                (hourlyAnalysis?.result?.reasons?.take(2) ?: emptyList())
                            ).distinct().take(4).joinToString("؛ ")
                            .ifBlank { "تأیید کافی در دلایل تحلیل ثبت نشده است." }
                        val baseSignal = when {
                            confirmed && analysis.direction == TimeframeDirection.BULLISH -> "BUY"
                            confirmed && analysis.direction == TimeframeDirection.BEARISH -> "SELL"
                            else -> "HOLD"
                        }
                        val aiSnapshot = if (confirmed && combinedScore >= 65) {
                            AiMarketSnapshot(
                                marketType = "crypto",
                                symbol = symbol,
                                timeframe = "multi",
                                baseSignal = baseSignal,
                                baseScore = combinedScore,
                                indicators = mapOf(
                                    "multi_score" to analysis.score.toDouble(),
                                    "hourly_score" to hourlyScore.toDouble(),
                                    "agreement" to analysis.agreement.toDouble(),
                                    "buy_score" to analysis.buyScore.toDouble(),
                                    "sell_score" to analysis.sellScore.toDouble(),
                                    "reference_price" to entryReference
                                )
                            )
                        } else null
                        candidates.add(
                            OpportunityCandidate(
                                confirmed = confirmed,
                                direction = analysis.direction,
                                score = combinedScore,
                                text = "$displayName\n" +
                                    "وضعیت: $signal\n" +
                                    "امتیاز ترکیبی: $combinedScore از ۱۰۰\n" +
                                    "امتیاز چندتایم‌فریمی: ${analysis.score} | امتیاز یک‌ساعته: $hourlyScore\n" +
                                    "توافق تایم‌فریم‌ها: ${analysis.agreement}٪\n" +
                                    "امتیاز خرید: ${analysis.buyScore} | امتیاز فروش: ${analysis.sellScore}\n" +
                                    "قیمت مرجع آخرین کندل بسته‌شده یک‌ساعته: ${formatPrice(entryReference)} USDT\n" +
                                    "دلایل: $reasons",
                                snapshot = aiSnapshot
                            )
                        )
                    }
                    statusView.text = "اسکن در حال انجام است... ${symbolIndex + 1} از ${symbols.size} رمزارز بررسی شد."
                    scanSymbol(symbolIndex + 1)
                    return
                }

                val interval = intervals[intervalIndex]
                fetchMarketData(symbol, interval, 100) { candles, error ->
                    if (thisScan != opportunityScanId) return@fetchMarketData
                    if (error != null || candles == null) {
                        // Keep scanning other intervals; analyzer enforces minimum data coverage.
                        statusView.text = "در حال بررسی $displayName؛ داده $interval در دسترس نیست."
                    } else {
                        marketData[interval] = candles
                    }
                    fetchInterval(intervalIndex + 1)
                }
            }

            statusView.text = "در حال بررسی $displayName (${symbolIndex + 1} از ${symbols.size})..."
            fetchInterval(0)
        }

        addActionButton("شروع اسکن مجدد") { showOpportunities(automatic = autoMonitorEnabled) }
        if (autoMonitorEnabled) {
            addActionButton("توقف پایش خودکار") {
                autoMonitorEnabled = false
                mainHandler.removeCallbacks(autoMonitorRunnable)
                statusView.text = statusView.text.toString() +
                    "\n\nپایش خودکار متوقف شد."
            }
        } else {
            addActionButton("شروع پایش خودکار هر ۵ دقیقه") {
                showOpportunities(automatic = true)
            }
        }
        addActionButton("بازگشت به بازار رمزارزها") { showCryptoMarket() }
        scanSymbol(0)
    }

    // تحلیل بازار با انتخاب یک نماد - نسخه ۲٫۰
    private fun showCryptoMarket() {
        setupScreen("بازار رمزارزها")

        TradeMasterHelp.add(
            this, content,
            "در هر لحظه فقط نماد انتخاب‌شده نمایش داده می‌شود. برای تغییر رمزارز از دکمه انتخاب نماد استفاده کنید. سیگنال‌ها آزمایشی هستند و سفارش واقعی ثبت نمی‌شود.",
            "راهنمای بازار رمزارزها"
        )

        val symbols = listOf(
            "بیت‌کوین (BTC)" to "BTCUSDT",
            "اتریوم (ETH)" to "ETHUSDT",
            "بایننس‌کوین (BNB)" to "BNBUSDT",
            "سولانا (SOL)" to "SOLUSDT",
            "ریپل (XRP)" to "XRPUSDT",
            "کاردانو (ADA)" to "ADAUSDT",
            "دوج‌کوین (DOGE)" to "DOGEUSDT",
            "چین‌لینک (LINK)" to "LINKUSDT",
            "آوالانچ (AVAX)" to "AVAXUSDT",
            "لایت‌کوین (LTC)" to "LTCUSDT"
        )

        var selectedSymbolIndex = 0
        var selectedStyle = TradingStyle.DAY_TRADING
        var requestId = 0

        fun styleName(style: TradingStyle): String = when (style) {
            TradingStyle.SCALPING -> "اسکالپ"
            TradingStyle.DAY_TRADING -> "معاملات روزانه"
            TradingStyle.SWING -> "سوئینگ"
        }

        fun directionName(direction: TimeframeDirection): String = when (direction) {
            TimeframeDirection.BULLISH -> "صعودی"
            TimeframeDirection.BEARISH -> "نزولی"
            TimeframeDirection.NEUTRAL -> "خنثی"
        }

        fun directionMark(direction: TimeframeDirection): String = when (direction) {
            TimeframeDirection.BULLISH -> "▲"
            TimeframeDirection.BEARISH -> "▼"
            TimeframeDirection.NEUTRAL -> "●"
        }

        val marketView = TextView(this).apply {
            text = "در حال آماده‌سازی بازار..."
            textSize = 15f
            setTextColor(TradeMasterTheme.text(this@MainActivity))
            setPadding(16.dp(), 18.dp(), 16.dp(), 18.dp())
            setBackgroundColor(TradeMasterTheme.surface(this@MainActivity))
        }
        val marketParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        marketParams.setMargins(0, 6.dp(), 0, 10.dp())
        content.addView(marketView, marketParams)
        ReportCopy.addCopyButton(this, content, { marketView.text?.toString().orEmpty() })

        fun loadMarket() {
            requestId++
            val thisRequest = requestId
            val selected = symbols[selectedSymbolIndex]
            val title = selected.first
            val symbol = selected.second
            val intervals = listOf("15m", "1h", "4h", "1d", "1w", "1M")
            val currentStyle = selectedStyle

            marketView.text = "$title\nدر حال دریافت اطلاعات شش تایم‌فریم..."

            val marketData = mutableMapOf<String, List<MarketCandle>>()
            val errors = mutableListOf<String>()
            var completed = 0
            var tickerSummary = "در حال دریافت آمار ۲۴ ساعته..."

            fun displayResult() {
                if (thisRequest != requestId) return

                val analysis = MultiTimeframeAnalyzer.analyze(marketData, currentStyle)
                if (analysis == null) {
                    marketView.text = "$title\n\n$tickerSummary\n\nداده معتبر کافی دریافت نشد؛ حداقل چهار تایم‌فریم معتبر لازم است.\n" +
                        errors.joinToString("\n")
                    return
                }
                val signalText = when {
                    !analysis.signalAllowed -> "انتظار"
                    analysis.direction == TimeframeDirection.BULLISH -> "خرید آزمایشی"
                    analysis.direction == TimeframeDirection.BEARISH -> "فروش آزمایشی"
                    else -> "انتظار"
                }

                val bullishCount = analysis.timeframeResults.count {
                    it.direction == TimeframeDirection.BULLISH
                }
                val bearishCount = analysis.timeframeResults.count {
                    it.direction == TimeframeDirection.BEARISH
                }
                val neutralCount = analysis.timeframeResults.count {
                    it.direction == TimeframeDirection.NEUTRAL
                }

                val details = analysis.timeframeResults.joinToString("\n\n") { item ->
                    val timeName = when (item.interval) {
                        "15m" -> "۱۵ دقیقه"
                        "1h" -> "یک ساعت"
                        "4h" -> "چهار ساعت"
                        "1d" -> "روزانه"
                        "1w" -> "هفتگی"
                        "1M" -> "ماهانه"
                        else -> item.interval
                    }
                    "${directionMark(item.direction)} $timeName\n" +
                        "روند: ${directionName(item.direction)} | امتیاز: ${item.score} از ۱۰۰\n" +
                        "قیمت: ${formatPrice(item.latestPrice)} USDT\n" +
                        "میانگین SMA20: ${formatPrice(item.sma20)} | SMA50: ${formatPrice(item.sma50)}\n" +
                        "RSI: ${String.format(Locale.US, "%.2f", item.rsi)} | " +
                        "MACD: ${String.format(Locale.US, "%.6f", item.macd)}\n" +
                        "ADX: ${String.format(Locale.US, "%.2f", item.adx)} | " +
                        "ATR: ${String.format(Locale.US, "%.2f", item.atrPercent)}٪\n" +
                        "EMA20/EMA50: ${formatPrice(item.ema20)} / ${formatPrice(item.ema50)}\n" +
                        "بولینگر بالا/پایین: ${formatPrice(item.bollingerUpper)} / ${formatPrice(item.bollingerLower)}\n" +
                        "حمایت/مقاومت: ${formatPrice(item.support)} / ${formatPrice(item.resistance)}"
                }

                val reasonsText = if (analysis.reasons.isEmpty()) {
                    "دلیل مشخصی برای تأیید جهت بازار ثبت نشده است."
                } else {
                    analysis.reasons.joinToString("\n") { "• $it" }
                }

                val latestPrice = marketData["1h"]?.lastOrNull()?.close ?: 0.0
                val agreementStatus = when {
                    analysis.agreement >= 80 -> "قوی"
                    analysis.agreement >= 60 -> "متوسط"
                    else -> "ضعیف"
                }
                val signalPermission = if (analysis.signalAllowed) {
                    "مجاز طبق شروط تحلیل آزمایشی"
                } else {
                    "غیرمجاز؛ هم‌جهتی یا قدرت روند کافی نیست"
                }

                marketView.text =
                    "$title\n\n$tickerSummary\n\n" +
                    "قیمت آخرین کندل یک‌ساعته: ${formatPrice(latestPrice)} USDT\n\n" +
                    "========== جمع‌بندی تحلیل چندتایم‌فریمی ==========\n" +
                    "سبک معاملاتی: ${styleName(currentStyle)}\n" +
                    "جهت غالب بازار: ${directionName(analysis.direction)}\n" +
                    "نتیجه: $signalText\n" +
                    "امتیاز خرید: ${analysis.buyScore} از ۱۰۰\n" +
                    "امتیاز فروش: ${analysis.sellScore} از ۱۰۰\n" +
                    "امتیاز نهایی: ${analysis.score} از ۱۰۰\n" +
                    "میزان توافق: ${analysis.agreement}٪ ($agreementStatus)\n\n" +
                    "========== پراکندگی روندها ==========\n" +
                    "داده معتبر: ${analysis.timeframeResults.size} از ۶ تایم‌فریم\n" +
                    "صعودی: $bullishCount | نزولی: $bearishCount | خنثی: $neutralCount\n\n" +
                    "اجازه صدور سیگنال: $signalPermission\n\n" +
                    "========== جزئیات تایم‌فریم‌های معتبر ==========\n" +
                    details + "\n\n" +
                    "========== دلایل تحلیل ==========\n" +
                    reasonsText + "\n\n" +
                    "هشدار: این تحلیل آموزشی و آزمایشی است؛ سفارش واقعی ثبت نمی‌شود."
            }

            CryptoMarketData.fetch24hTicker(symbol) { ticker, tickerError ->
                if (thisRequest != requestId) return@fetch24hTicker
                tickerSummary = if (ticker != null) {
                    val change = String.format(Locale.US, "%.2f", ticker.priceChangePercent)
                    "تغییر ۲۴ ساعته: $change٪ | بیشترین: ${formatPrice(ticker.highPrice)} USDT | " +
                        "کمترین: ${formatPrice(ticker.lowPrice)} USDT | حجم: ${formatPrice(ticker.quoteVolume)} USDT"
                } else {
                    "آمار ۲۴ ساعته در دسترس نیست: ${tickerError ?: "خطای نامشخص"}"
                }
                completed++
                if (completed == intervals.size + 1) displayResult()
            }

            for (interval in intervals) {
                fetchMarketData(symbol, interval, 100) { candles, error ->
                    if (thisRequest != requestId) return@fetchMarketData
                    if (error != null || candles == null) {
                        errors.add("$interval: ${error ?: "داده دریافت نشد"}")
                    } else {
                        marketData[interval] = candles
                    }
                    completed++
                    if (completed == intervals.size + 1) displayResult()
                }
            }
        }

        addActionButton("یافتن فرصت‌های معاملاتی") {
            showOpportunities()
        }

        addActionButton("انتخاب نماد رمزارز") {
            val names = symbols.map { it.first }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("رمزارز موردنظر را انتخاب کنید")
                .setSingleChoiceItems(names, selectedSymbolIndex) { dialog, which ->
                    selectedSymbolIndex = which
                    dialog.dismiss()
                    loadMarket()
                }
                .setNegativeButton("انصراف", null)
                .show()
        }

        addActionButton("تغییر سبک معاملاتی") {
            selectedStyle = when (selectedStyle) {
                TradingStyle.SCALPING -> TradingStyle.DAY_TRADING
                TradingStyle.DAY_TRADING -> TradingStyle.SWING
                TradingStyle.SWING -> TradingStyle.SCALPING
            }
            loadMarket()
        }

        addActionButton("به‌روزرسانی اطلاعات و تحلیل") { loadMarket() }
        loadMarket()
    }
    private inner class PriceChartView(
        private val values: List<Double>
    ) : View(this@MainActivity) {

        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                220.dp()
            )
        }

        override fun onDraw(canvas: Canvas) {

            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            canvas.drawColor(TradeMasterTheme.surface(this@MainActivity))

            if (values.size < 2) return

            val minValue = values.minOrNull() ?: return
            val maxValue = values.maxOrNull() ?: return

            val range = max(maxValue - minValue, 0.0001)

            val left = 35f
            val right = w - 20f
            val top = 25f
            val bottom = h - 30f

            paint.color = TradeMasterTheme.border(this@MainActivity)
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE

            for (i in 0..4) {

                val y =
                    top + (bottom - top) * i / 4f

                canvas.drawLine(
                    left,
                    y,
                    right,
                    y,
                    paint
                )
            }

            val path = Path()

            values.forEachIndexed { index, value ->

                val x =
                    left +
                        (right - left) * index /
                        (values.size - 1).toFloat()

                val y =
                    bottom -
                        ((value - minValue) / range).toFloat() *
                        (bottom - top)

                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            paint.color = TradeMasterTheme.accent(this@MainActivity)
            paint.strokeWidth = 4f
            paint.style = Paint.Style.STROKE

            canvas.drawPath(path, paint)

            paint.style = Paint.Style.FILL
            paint.color = TradeMasterTheme.text(this@MainActivity)
            paint.textSize = 11.dp().toFloat()

            canvas.drawText(
                "قیمت: ${formatPrice(maxValue)}",
                left,
                18f,
                paint
            )

            canvas.drawText(
                formatPrice(minValue),
                left,
                h - 5f,
                paint
            )
        }
    }

    private inner class IndicatorChartView(
        private val values: List<Double>,
        private val chartTitle: String
    ) : View(this@MainActivity) {

        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                190.dp()
            )
        }

        override fun onDraw(canvas: Canvas) {

            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()

            canvas.drawColor(TradeMasterTheme.surface(this@MainActivity))

            if (values.size < 2) return

            val minValue = values.minOrNull() ?: return
            val maxValue = values.maxOrNull() ?: return

            val range = max(maxValue - minValue, 0.0001)

            val left = 35f
            val right = w - 15f
            val top = 35f
            val bottom = h - 25f

            paint.color = TradeMasterTheme.border(this@MainActivity)
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE

            for (i in 0..3) {

                val y =
                    top + (bottom - top) * i / 3f

                canvas.drawLine(
                    left,
                    y,
                    right,
                    y,
                    paint
                )
            }

            val path = Path()

            values.forEachIndexed { index, value ->

                val x =
                    left +
                        (right - left) * index /
                        (values.size - 1).toFloat()

                val y =
                    bottom -
                        ((value - minValue) / range).toFloat() *
                        (bottom - top)

                if (index == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }

            paint.color = TradeMasterTheme.caution(this@MainActivity)
            paint.strokeWidth = 3f
            paint.style = Paint.Style.STROKE

            canvas.drawPath(path, paint)

            paint.style = Paint.Style.FILL
            paint.color = TradeMasterTheme.text(this@MainActivity)
            paint.textSize = 13.dp().toFloat()

            canvas.drawText(
                chartTitle,
                left,
                22f,
                paint
            )

            paint.textSize = 10.dp().toFloat()

            canvas.drawText(
                String.format(Locale.US, "%.2f", maxValue),
                left,
                bottom - (bottom - top) * 0.9f,
                paint
            )

            canvas.drawText(
                String.format(Locale.US, "%.2f", minValue),
                left,
                bottom,
                paint
            )
        }
    }
}
