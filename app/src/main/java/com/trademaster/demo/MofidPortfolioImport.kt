package com.trademaster.demo

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.util.Xml
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.util.zip.ZipInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale

data class MofidImportedPosition(
    val symbol: String,
    val description: String,
    val assetType: IranAssetType,
    val quantity: Double,
    val lastPrice: Double,
    val marketValue: Double,
    val currentPnl: Double,
    val pnlPercent: Double,
    val averageBuyPrice: Double
)

data class MofidImportResult(
    val positions: List<MofidImportedPosition>,
    val totalMarketValue: Double,
    val totalPnl: Double,
    val stockCount: Int,
    val fundCount: Int
)

internal fun sumMofidValues(values: Iterable<Double>): Double? {
    var total = 0.0
    for (value in values) {
        if (!value.isFinite()) return null
        total += value
        if (!total.isFinite()) return null
    }
    return total
}

internal fun parseMofidNumber(raw: String): Double? {
    if (raw.isBlank()) return null
    val normalized = raw
        .replace('۰', '0').replace('۱', '1').replace('۲', '2')
        .replace('۳', '3').replace('۴', '4').replace('۵', '5')
        .replace('۶', '6').replace('۷', '7').replace('۸', '8')
        .replace('۹', '9')
        .replace('٠', '0').replace('١', '1').replace('٢', '2')
        .replace('٣', '3').replace('٤', '4').replace('٥', '5')
        .replace('٦', '6').replace('٧', '7').replace('٨', '8').replace('٩', '9')
        .replace('٬', ',').replace(",", "")
        .replace('٫', '.').trim()
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

object MofidPortfolioImport {
    const val REQUEST_CODE = 4821
    private const val PREFS = "mofid_imported_snapshot_v1"
    private const val SNAPSHOT = "positions"
    private const val IMPORTED_AT = "imported_at"
    private const val MAX_XLSX_ENTRIES = 512
    private const val MAX_XLSX_UNCOMPRESSED_BYTES = 32L * 1024L * 1024L
    private const val MAX_SHEET_ROWS = 20_000
    private const val MAX_SHEET_COLUMNS = 256
    private const val MAX_CELL_CHARS = 8_192
    private const val MAX_SHARED_STRINGS = 100_000

    fun openPicker(activity: Activity) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/octet-stream"
            ))
        }
        activity.startActivityForResult(intent, REQUEST_CODE)
    }

    fun handleActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_CODE || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val parsed = parse(activity, uri)
            showPreview(activity, parsed)
        } catch (e: Exception) {
            AlertDialog.Builder(activity)
                .setTitle("خطا در خواندن فایل مفید")
                .setMessage("فایل با قالب مورد انتظار سازگار نیست یا خواندن آن ممکن نشد.\n\nجزئیات: ${e.message ?: "خطای نامشخص"}")
                .setPositiveButton("باشه", null)
                .show()
        }
    }

    private fun showPreview(activity: Activity, result: MofidImportResult) {
        val lines = result.positions.take(12).joinToString("\n") {
            "${it.symbol} | ${if (it.assetType == IranAssetType.FUND) "صندوق" else "سهام"} | تعداد: ${fmt(it.quantity)} | ارزش: ${fmt(it.marketValue)} ریال"
        }
        val message = "ردیف‌های معتبر: ${result.positions.size}\nسهام: ${result.stockCount} | صندوق: ${result.fundCount}\nارزش فعلی مجموع: ${fmt(result.totalMarketValue)} ریال\nسود/زیان فعلی مجموع: ${fmt(result.totalPnl)} ریال\n\n$lines\n\nاین اطلاعات به‌صورت «تصویر پرتفوی واردشده» جدا از دفتر تراکنش‌ها ذخیره می‌شود؛ هیچ خرید یا واریز ساختگی ثبت نمی‌شود و موجودی نقدی از این فایل استخراج نشده است.\n\nبا تأیید شما، تصویر قبلی واردشده جایگزین می‌شود."
        AlertDialog.Builder(activity)
            .setTitle("پیش‌نمایش واردسازی مفید")
            .setMessage(message)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("تأیید و ذخیره") { _, _ ->
                val saved = save(activity, result)
                AlertDialog.Builder(activity)
                    .setMessage(
                        if (saved) "پرتفوی خروجی مفید ذخیره شد. برای مشاهده، صفحه مدیریت پرتفوی را دوباره باز کنید."
                        else "ذخیره‌سازی پرتفوی انجام نشد. فضای ذخیره‌سازی دستگاه را بررسی و دوباره تلاش کنید."
                    )
                    .setPositiveButton("باشه", null)
                    .show()
            }
            .show()
    }

    fun savedPositions(activity: Activity): List<MofidImportedPosition> {
        val raw = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .getString(SNAPSHOT, "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val out = mutableListOf<MofidImportedPosition>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            try {
                out.add(MofidImportedPosition(
                    o.getString("symbol"), o.optString("description"),
                    IranAssetType.valueOf(o.getString("assetType")),
                    o.getDouble("quantity"), o.getDouble("lastPrice"),
                    o.getDouble("marketValue"), o.getDouble("currentPnl"),
                    o.getDouble("pnlPercent"), o.getDouble("averageBuyPrice")
                ))
            } catch (_: Exception) { }
        }
        return out
    }

    fun importedAt(activity: Activity): Long =
        activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getLong(IMPORTED_AT, 0L)

    private fun save(activity: Activity, result: MofidImportResult): Boolean {
        val arr = JSONArray()
        result.positions.forEach { p ->
            arr.put(JSONObject().apply {
                put("symbol", p.symbol); put("description", p.description)
                put("assetType", p.assetType.name); put("quantity", p.quantity)
                put("lastPrice", p.lastPrice); put("marketValue", p.marketValue)
                put("currentPnl", p.currentPnl); put("pnlPercent", p.pnlPercent)
                put("averageBuyPrice", p.averageBuyPrice)
            })
        }
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
            .putString(SNAPSHOT, arr.toString())
            .putLong(IMPORTED_AT, System.currentTimeMillis())
            .commit()
    }

    private fun parse(activity: Activity, uri: Uri): MofidImportResult {
        val entries = linkedMapOf<String, ByteArray>()
        val input = activity.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("فایل انتخاب‌شده قابل خواندن نیست.")
        ZipInputStream(input).use { zip ->
            var entryCount = 0
            var totalUncompressed = 0L
            val buffer = ByteArray(8_192)
            while (true) {
                val item = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_XLSX_ENTRIES) { "فایل اکسل تعداد ورودی غیرعادی دارد." }
                val capture = !item.isDirectory && (
                    item.name == "xl/sharedStrings.xml" ||
                    item.name == "xl/worksheets/sheet1.xml"
                )
                val out = if (capture) ByteArrayOutputStream() else null
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    totalUncompressed += read
                    require(totalUncompressed <= MAX_XLSX_UNCOMPRESSED_BYTES) {
                        "حجم بازشده فایل اکسل بیش از حد مجاز است."
                    }
                    out?.write(buffer, 0, read)
                }
                if (out != null) entries[item.name] = out.toByteArray()
                zip.closeEntry()
            }
        }
        val sheet = entries["xl/worksheets/sheet1.xml"]
            ?: throw IllegalArgumentException("برگه اول اکسل پیدا نشد.")
        val strings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val rows = parseSheet(sheet, strings)
        require(rows.size >= 2) { "فایل باید شامل عنوان ستون‌ها و حداقل یک ردیف دارایی باشد." }
        val header = rows.first().map { it.trim() }
        fun col(name: String): Int = header.indexOfFirst { it.replace(" ", "") == name.replace(" ", "") }
        val symbolCol = col("نام نماد")
        val qtyCol = col("تعداد دارایی")
        val valueCol = col("ارزش فعلی")
        val priceCol = col("آخرین قیمت")
        val pnlCol = col("سود و زیان فعلی")
        val pctCol = col("درصد سود و زیان فعلی")
        val descCol = col("توضیح نماد")
        val avgCol = col("قیمت میانگین کل خرید با لحاظ کارمزد")
        require(listOf(symbolCol, qtyCol, valueCol, priceCol, pnlCol, descCol).all { it >= 0 }) {
            "ستون‌های اصلی نماد، تعداد، ارزش، قیمت یا سود و زیان پیدا نشد."
        }
        fun value(row: List<String>, index: Int): String = row.getOrNull(index)?.trim().orEmpty()
        val positions = rows.drop(1).mapNotNull { row ->
            val symbol = value(row, symbolCol)
            if (symbol.isBlank()) return@mapNotNull null
            val qty = parseMofidNumber(value(row, qtyCol))
                ?: throw IllegalArgumentException("تعداد دارایی برای نماد $symbol خالی یا نامعتبر است.")
            val lastPrice = parseMofidNumber(value(row, priceCol))
                ?: throw IllegalArgumentException("آخرین قیمت برای نماد $symbol خالی یا نامعتبر است.")
            val marketValue = parseMofidNumber(value(row, valueCol))
                ?: throw IllegalArgumentException("ارزش فعلی برای نماد $symbol خالی یا نامعتبر است.")
            val currentPnl = parseMofidNumber(value(row, pnlCol))
                ?: throw IllegalArgumentException("سود و زیان فعلی برای نماد $symbol خالی یا نامعتبر است.")
            require(qty > 0.0 && lastPrice > 0.0 && marketValue > 0.0) {
                "تعداد، قیمت و ارزش فعلی برای نماد $symbol باید مثبت باشند."
            }
            val desc = value(row, descCol)
            val pnlPercentRaw = if (pctCol >= 0) value(row, pctCol) else ""
            val avgPriceRaw = if (avgCol >= 0) value(row, avgCol) else ""
            val pnlPercent = if (pnlPercentRaw.isBlank()) 0.0 else
                parseMofidNumber(pnlPercentRaw)
                    ?: throw IllegalArgumentException("درصد سود و زیان برای نماد $symbol نامعتبر است.")
            val averageBuyPrice = if (avgPriceRaw.isBlank()) 0.0 else
                parseMofidNumber(avgPriceRaw)
                    ?: throw IllegalArgumentException("قیمت میانگین خرید برای نماد $symbol نامعتبر است.")
            MofidImportedPosition(
                symbol = symbol,
                description = desc,
                assetType = if (desc.contains("صندوق")) IranAssetType.FUND else IranAssetType.STOCK,
                quantity = qty,
                lastPrice = lastPrice,
                marketValue = marketValue,
                currentPnl = currentPnl,
                pnlPercent = pnlPercent,
                averageBuyPrice = averageBuyPrice
            )
        }
        require(positions.isNotEmpty()) { "هیچ ردیف دارایی معتبری در فایل پیدا نشد." }
        val totalMarketValue = sumMofidValues(positions.map { it.marketValue })
            ?: throw IllegalArgumentException("مجموع ارزش دارایی‌ها خارج از محدوده معتبر است.")
        val totalPnl = sumMofidValues(positions.map { it.currentPnl })
            ?: throw IllegalArgumentException("مجموع سود و زیان خارج از محدوده معتبر است.")
        return MofidImportResult(
            positions,
            totalMarketValue,
            totalPnl,
            positions.count { it.assetType == IranAssetType.STOCK },
            positions.count { it.assetType == IranAssetType.FUND }
        )
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        val values = mutableListOf<String>()
        var inItem = false
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name == "si") {
                    inItem = true; current.setLength(0)
                } else if (parser.name == "t" && inItem) current.append(parser.nextText())
                XmlPullParser.END_TAG -> if (parser.name == "si") {
                    require(values.size < MAX_SHARED_STRINGS) { "تعداد رشته‌های اکسل بیش از حد مجاز است." }
                    require(current.length <= MAX_CELL_CHARS) { "یکی از متن‌های اکسل بیش از حد مجاز طولانی است." }
                    values.add(current.toString()); inItem = false
                }
            }
            event = parser.next()
        }
        return values
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        val rows = mutableListOf<List<String>>()
        var row: MutableMap<Int, String>? = null
        var cellIndex = -1
        var cellType = ""
        var cellValue = ""
        var inValue = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> row = mutableMapOf()
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r") ?: ""
                        cellIndex = columnIndex(ref)
                        require(cellIndex in 0 until MAX_SHEET_COLUMNS) {
                            "فایل اکسل تعداد ستون غیرعادی دارد."
                        }
                        cellType = parser.getAttributeValue(null, "t") ?: ""
                        cellValue = ""
                    }
                    "v" -> if (cellIndex >= 0) {
                        inValue = true
                        cellValue = parser.nextText()
                        require(cellValue.length <= MAX_CELL_CHARS) { "مقدار یکی از خانه‌های اکسل بیش از حد مجاز طولانی است." }
                        inValue = false
                    }
                    "t" -> if (cellIndex >= 0 && cellType == "inlineStr") {
                        cellValue += parser.nextText()
                        require(cellValue.length <= MAX_CELL_CHARS) { "مقدار یکی از خانه‌های اکسل بیش از حد مجاز طولانی است." }
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "c" -> {
                        val decoded = if (cellType == "s") {
                            shared.getOrNull(cellValue.toIntOrNull() ?: -1).orEmpty()
                        } else cellValue
                        if (cellIndex >= 0) row?.set(cellIndex, decoded)
                        cellIndex = -1
                    }
                    "row" -> {
                        require(rows.size < MAX_SHEET_ROWS) { "تعداد ردیف‌های اکسل بیش از حد مجاز است." }
                        val r = row ?: mutableMapOf()
                        val max = (r.keys.maxOrNull() ?: -1)
                        rows.add((0..max).map { r[it].orEmpty() })
                        row = null
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnIndex(reference: String): Int {
        val letters = reference.takeWhile { it.isLetter() }.uppercase(Locale.ROOT)
        var value = 0
        letters.forEach { value = value * 26 + (it - 'A' + 1) }
        return value - 1
    }

    private fun fmt(value: Double): String =
        String.format(Locale.US, "%,.2f", value)
}
