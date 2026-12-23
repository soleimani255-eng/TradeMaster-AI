package com.trademaster.demo

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Read-only broker integration foundation.
 * Stores account labels only; never stores passwords, API keys, session cookies,
 * or performs trading operations.
 */
enum class BrokerConnectionState {
    PROFILE_ONLY, IMPORT_PENDING, READ_ONLY_CONNECTED, ERROR
}

data class BrokerCapabilities(
    val readBalances: Boolean,
    val readPositions: Boolean,
    val readTransactions: Boolean,
    val importPortfolioSnapshot: Boolean,
    val placeOrders: Boolean = false
)

data class BrokerAccountProfile(
    val id: String,
    val providerId: String,
    val providerName: String,
    val displayName: String,
    val state: BrokerConnectionState,
    val createdAt: Long
)

interface BrokerAdapter {
    val providerId: String
    val displayName: String
    val capabilities: BrokerCapabilities
    fun availabilityDescription(): String
}

object BrokerRegistry {
    private val providers: List<BrokerAdapter> = listOf(
        object : BrokerAdapter {
            override val providerId = "mofid"
            override val displayName = "کارگزاری مفید"
            override val capabilities = BrokerCapabilities(false, false, false, true)
            override fun availabilityDescription() =
                "واردسازی تصویر پرتفوی از فایل خروجی XLSX مفید پشتیبانی می‌شود؛ اتصال مستقیم API تا دریافت مستندات رسمی و مجوز دسترسی فعال نیست."
        },
        object : BrokerAdapter {
            override val providerId = "other"
            override val displayName = "سایر کارگزاری‌ها"
            override val capabilities = BrokerCapabilities(false, false, false, false)
            override fun availabilityDescription() =
                "افزودن هر کارگزاری نیازمند API رسمی یا فایل خروجی معتبر همان کارگزاری است."
        }
    )

    fun all(): List<BrokerAdapter> = providers
    fun find(providerId: String): BrokerAdapter? =
        providers.firstOrNull { it.providerId == providerId }
}

object BrokerAccountStore {
    private const val PREFS = "trademaster_broker_profiles_v1"
    private const val KEY_ACCOUNTS = "accounts"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(context: Context): List<BrokerAccountProfile> {
        val raw = prefs(context).getString(KEY_ACCOUNTS, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                try {
                    BrokerAccountProfile(
                        id = item.getString("id"),
                        providerId = item.getString("providerId"),
                        providerName = item.getString("providerName"),
                        displayName = item.getString("displayName"),
                        state = BrokerConnectionState.valueOf(item.getString("state")),
                        createdAt = item.optLong("createdAt", 0L)
                    )
                } catch (_: Exception) {
                    null
                }
            }.sortedBy { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(context: Context, providerId: String, displayName: String): String? {
        val provider = BrokerRegistry.find(providerId)
            ?: return "کارگزاری انتخاب‌شده معتبر نیست."
        val cleanName = displayName.trim()
        if (cleanName.length !in 2..40) {
            return "عنوان حساب باید بین ۲ تا ۴۰ نویسه باشد."
        }
        val current = all(context)
        if (current.any {
                it.providerId == providerId &&
                    it.displayName.equals(cleanName, ignoreCase = true)
            }) {
            return "این حساب قبلاً ثبت شده است."
        }
        val updated = current + BrokerAccountProfile(
            id = java.util.UUID.randomUUID().toString(),
            providerId = provider.providerId,
            providerName = provider.displayName,
            displayName = cleanName,
            state = BrokerConnectionState.PROFILE_ONLY,
            createdAt = System.currentTimeMillis()
        )
        save(context, updated)
        return null
    }

    fun remove(context: Context, id: String) {
        save(context, all(context).filterNot { it.id == id })
    }

    private fun save(context: Context, accounts: List<BrokerAccountProfile>) {
        val array = JSONArray()
        accounts.forEach { account ->
            array.put(JSONObject().apply {
                put("id", account.id)
                put("providerId", account.providerId)
                put("providerName", account.providerName)
                put("displayName", account.displayName)
                put("state", account.state.name)
                put("createdAt", account.createdAt)
            })
        }
        prefs(context).edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }
}

class BrokerIntegrationScreen(
    private val context: Context,
    private val root: LinearLayout,
    private val onBack: () -> Unit
) {
    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun addText(
        text: String,
        size: Float = 14f,
        bold: Boolean = false,
        color: Int = Color.rgb(35, 50, 70)
    ) {
        root.addView(TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.RIGHT
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }, matchWrap())
    }

    private fun addButton(label: String, action: () -> Unit) {
        root.addView(Button(context).apply {
            text = label
            TradeMasterTheme.styleButton(context, this)
            setOnClickListener { action() }
        }, matchWrap())
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(5) }

    fun show() {
        root.removeAllViews()
        addText("مدیریت کارگزاری‌ها", 21f, true)
        TradeMasterHelp.add(
            context, root,
            "در این بخش می‌توانید مشخصات حساب‌های کارگزاری خود را به‌صورت محلی معرفی کنید. ثبت حساب به معنی اتصال واقعی یا دریافت خودکار موجودی نیست.",
            "راهنمای اتصال کارگزاری‌ها"
        )
        addText("زیرساخت اتصال", 17f, true)
        BrokerRegistry.all().forEach { broker ->
            val caps = broker.capabilities
            val supported = mutableListOf<String>()
            if (caps.readBalances) supported.add("موجودی")
            if (caps.readPositions) supported.add("دارایی‌ها")
            if (caps.readTransactions) supported.add("سوابق")
            if (caps.importPortfolioSnapshot) supported.add("ورود پرتفوی از فایل")
            val capabilityText = if (supported.isEmpty()) "هنوز فعال نیست"
                else supported.joinToString("، ")
            addText(
                "${broker.displayName}\nوضعیت: در حال آماده‌سازی\nقابلیت‌های تأییدشده: $capabilityText\n${broker.availabilityDescription()}",
                13f
            )
        }

        addButton("افزودن حساب کارگزاری") { showAddDialog() }
        addText("حساب‌های ثبت‌شده", 17f, true)
        renderAccounts()
        addText(
            "امنیت: در این نسخه هیچ رمز عبور، کد ملی، نام کاربری، کلید API یا کوکی ورود دریافت یا ذخیره نمی‌شود. هیچ سفارش خرید یا فروشی از این بخش ارسال نمی‌شود.",
            12f,
            color = Color.rgb(145, 75, 20)
        )
    }

    private fun renderAccounts() {
        val accounts = BrokerAccountStore.all(context)
        if (accounts.isEmpty()) {
            addText("هنوز حساب کارگزاری ثبت نشده است.")
            return
        }
        accounts.forEach { account ->
            addText(
                "${account.providerName} | ${account.displayName}\nوضعیت: فقط مشخصات حساب ثبت شده؛ اتصال برقرار نیست.",
                14f,
                true
            )
            addButton("حذف این حساب") {
                AlertDialog.Builder(context)
                    .setTitle("حذف حساب")
                    .setMessage("«${account.displayName}» از فهرست محلی حذف شود؟")
                    .setNegativeButton("انصراف", null)
                    .setPositiveButton("حذف") { _, _ ->
                        BrokerAccountStore.remove(context, account.id)
                        show()
                    }
                    .show()
            }
        }
    }

    private fun showAddDialog() {
        val providers = BrokerRegistry.all()
        val spinner = Spinner(context).apply {
            adapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_dropdown_item,
                providers.map { it.displayName }
            )
        }
        val name = EditText(context).apply {
            hint = "عنوان دلخواه حساب؛ مثال: حساب اصلی"
            setSingleLine(true)
            textSize = 16f
        }
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(spinner, matchWrap())
            addView(name, matchWrap())
        }
        AlertDialog.Builder(context)
            .setTitle("ثبت مشخصات کارگزاری")
            .setView(layout)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ثبت") { _, _ ->
                val provider = providers.getOrNull(spinner.selectedItemPosition)
                val error = if (provider == null) {
                    "کارگزاری انتخاب نشده است."
                } else {
                    BrokerAccountStore.add(context, provider.providerId, name.text.toString())
                }
                if (error == null) {
                    show()
                } else {
                    AlertDialog.Builder(context)
                        .setMessage(error)
                        .setPositiveButton("باشه", null)
                        .show()
                }
            }
            .show()
    }
}
