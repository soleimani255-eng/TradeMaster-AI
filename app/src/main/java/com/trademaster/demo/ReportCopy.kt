package com.trademaster.demo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

object ReportCopy {
    fun addCopyButton(
        context: Context,
        parent: LinearLayout,
        report: () -> String,
        label: String = "کپی گزارش"
    ) {
        parent.addView(Button(context).apply {
            text = label
            setOnClickListener {
                val text = report().trim()
                if (text.isEmpty()) {
                    Toast.makeText(context, "گزارشی برای کپی وجود ندارد.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("TradeMaster AI report", text))
                Toast.makeText(context, "گزارش کپی شد؛ می‌توانید آن را جای‌گذاری کنید.", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }
}
