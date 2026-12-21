package com.trademaster.demo

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class OrderDraftSide { BUY, SELL }
enum class OrderDraftStatus { USER_CONFIRMED_MANUAL_ONLY, CANCELLED }

data class OrderDraft(
    val id: String,
    val symbol: String,
    val side: OrderDraftSide,
    val quantity: Double,
    val limitPrice: Double,
    val status: OrderDraftStatus,
    val createdAt: Long
) {
    val notional: Double get() = quantity * limitPrice
}

/**
 * Local pre-trade review only. This store never contacts a broker and never submits orders.
 * USER_CONFIRMED_MANUAL_ONLY means the user reviewed the draft; it is NOT an executed order.
 */
object OrderApprovalStore {
    private const val PREFS = "trademaster_order_drafts_v1"
    private const val KEY = "orders"

    private fun read(context: Activity): MutableList<OrderDraft> {
        val raw = context.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                try {
                    OrderDraft(
                        id = item.getString("id"),
                        symbol = item.getString("symbol"),
                        side = OrderDraftSide.valueOf(item.getString("side")),
                        quantity = item.getDouble("quantity"),
                        limitPrice = item.getDouble("limitPrice"),
                        status = OrderDraftStatus.valueOf(item.getString("status")),
                        createdAt = item.getLong("createdAt")
                    )
                } catch (_: Exception) { null }
            }.toMutableList()
        } catch (_: Exception) { mutableListOf() }
    }

    private fun write(context: Activity, items: List<OrderDraft>) {
        val array = JSONArray()
        items.forEach { order ->
            array.put(JSONObject().apply {
                put("id", order.id)
                put("symbol", order.symbol)
                put("side", order.side.name)
                put("quantity", order.quantity)
                put("limitPrice", order.limitPrice)
                put("status", order.status.name)
                put("createdAt", order.createdAt)
            })
        }
        context.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .edit().putString(KEY, array.toString()).apply()
    }

    fun all(context: Activity): List<OrderDraft> = read(context).sortedByDescending { it.createdAt }

    fun addConfirmed(
        context: Activity,
        symbol: String,
        side: OrderDraftSide,
        quantity: Double,
        limitPrice: Double
    ): String? {
        val cleanSymbol = symbol.trim().uppercase(Locale.ROOT)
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
        val items = read(context)
        items.add(
            OrderDraft(
                id = UUID.randomUUID().toString(),
                symbol = cleanSymbol,
                side = side,
                quantity = quantity,
                limitPrice = limitPrice,
                status = OrderDraftStatus.USER_CONFIRMED_MANUAL_ONLY,
                createdAt = System.currentTimeMillis()
            )
        )
        write(context, items)
        return null
    }

    fun cancel(context: Activity, id: String) {
        val updated = read(context).map {
            if (it.id == id) it.copy(status = OrderDraftStatus.CANCELLED) else it
        }
        write(context, updated)
    }
}

class OrderApprovalScreen(
    private val activity: Activity,
    private val container: LinearLayout,
    private val onBack: () -> Unit
) {
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun addText(text: String, size: Float = 14f, bold: Boolean = false, color: Int = Color.rgb(35, 50, 70)) {
        container.addView(TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.RIGHT
            setPadding(dp(8), dp(8), dp(8), dp(8))
        })
    }

    private fun addButton(label: String, action: () -> Unit) {
        container.addView(Button(activity).apply {
            text = label
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
    }

    fun show() {
        container.removeAllViews()
        addText("پیش‌نویس و تأیید سفارش", 20f, true)
        addText(
            "این بخش فقط برای آماده‌سازی و بازبینی سفارش است. تأیید شما صرفاً پیش‌نویس را در گوشی ثبت می‌کند؛ هیچ سفارش واقعی به کارگزاری ارسال نمی‌شود و هیچ معامله‌ای اجرا نمی‌شود.",
            14f
        )
        addButton("ایجاد پیش‌نویس سفارش محدود") { showDraftDialog() }
        addText("سفارش‌های ثبت‌شده", 17f, true)
        renderOrders()
        addButton("بازگشت به مدیریت معاملات") { onBack() }
    }

    private fun renderOrders() {
        val orders = OrderApprovalStore.all(activity)
        if (orders.isEmpty()) {
            addText("هنوز پیش‌نویسی ثبت نشده است.")
            return
        }
        orders.forEach { order ->
            val side = if (order.side == OrderDraftSide.BUY) "خرید" else "فروش"
            val status = when (order.status) {
                OrderDraftStatus.USER_CONFIRMED_MANUAL_ONLY -> "تأیید کاربر؛ فقط ثبت محلی، ارسال نشده"
                OrderDraftStatus.CANCELLED -> "لغوشده"
            }
            addText(
                "$side | ${order.symbol}\nتعداد: ${order.quantity}\nقیمت محدود: ${order.limitPrice}\nارزش اسمی: ${String.format(Locale.US, "%.2f", order.notional)}\nوضعیت: $status",
                14f,
                true
            )
            if (order.status != OrderDraftStatus.CANCELLED) {
                addButton("لغو پیش‌نویس ${order.symbol}") {
                    AlertDialog.Builder(activity)
                        .setTitle("لغو پیش‌نویس")
                        .setMessage("این پیش‌نویس از فهرست فعال خارج شود؟")
                        .setNegativeButton("بازگشت", null)
                        .setPositiveButton("لغو پیش‌نویس") { _, _ ->
                            OrderApprovalStore.cancel(activity, order.id)
                            show()
                        }
                        .show()
                }
            }
        }
    }

    private fun showDraftDialog() {
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val symbol = EditText(activity).apply {
            hint = "نماد؛ مثال BTCUSDT یا فولاد"
            setSingleLine(true)
            textSize = 15f
        }
        val quantity = numberInput("تعداد / مقدار")
        val price = numberInput("قیمت محدود")
        val sideGroup = RadioGroup(activity).apply { orientation = RadioGroup.HORIZONTAL }
        val buy = RadioButton(activity).apply { text = "خرید"; id = 1001; isChecked = true }
        val sell = RadioButton(activity).apply { text = "فروش"; id = 1002 }
        sideGroup.addView(buy)
        sideGroup.addView(sell)
        layout.addView(symbol)
        layout.addView(sideGroup)
        layout.addView(quantity)
        layout.addView(price)
        val scroll = ScrollView(activity).apply { addView(layout) }

        AlertDialog.Builder(activity)
            .setTitle("مشخصات پیش‌نویس سفارش")
            .setView(scroll)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("بازبینی سفارش", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val q = quantity.text.toString().trim().replace(',', '.').toDoubleOrNull()
                        val p = price.text.toString().trim().replace(',', '.').toDoubleOrNull()
                        val symbolValue = symbol.text.toString().trim().uppercase(Locale.ROOT)
                        if (!symbolValue.matches(Regex("[\\p{L}\\p{N}._-]{1,24}")) ||
                            q == null || p == null || !q.isFinite() || !p.isFinite() ||
                            q <= 0.0 || p <= 0.0 || !(q * p).isFinite()) {
                            Toast.makeText(activity, "نماد، تعداد یا قیمت معتبر نیست.", Toast.LENGTH_LONG).show()
                            return@setOnClickListener
                        }
                        val side = if (buy.isChecked) OrderDraftSide.BUY else OrderDraftSide.SELL
                        val notional = q * p
                        val sideText = if (side == OrderDraftSide.BUY) "خرید" else "فروش"
                        AlertDialog.Builder(activity)
                            .setTitle("تأیید نهایی پیش‌نویس")
                            .setMessage(
                                "نوع: $sideText\nنماد: $symbolValue\nتعداد: $q\nقیمت محدود: $p\nارزش اسمی: ${String.format(Locale.US, "%.2f", notional)}\n\nبا تأیید، فقط پیش‌نویس در گوشی ذخیره می‌شود. هیچ سفارشی ارسال یا اجرا نخواهد شد."
                            )
                            .setNegativeButton("اصلاح", null)
                            .setPositiveButton("تأیید پیش‌نویس") { _, _ ->
                                val error = OrderApprovalStore.addConfirmed(activity, symbolValue, side, q!!, p!!)
                                if (error == null) {
                                    Toast.makeText(activity, "پیش‌نویس محلی ثبت شد؛ سفارشی ارسال نشده است.", Toast.LENGTH_LONG).show()
                                    show()
                                } else {
                                    Toast.makeText(activity, error, Toast.LENGTH_LONG).show()
                                }
                            }
                            .show()
                        dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun numberInput(hintText: String) = EditText(activity).apply {
        hint = hintText
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setSingleLine(true)
        textSize = 15f
    }
}
