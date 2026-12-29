package com.bankscope.debug

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import com.bankscope.widget.AccountsListWidgetReceiver
import com.bankscope.widget.BalanceStripWidgetReceiver
import com.bankscope.widget.BalanceWidgets
import com.bankscope.widget.TotalBalanceWidgetReceiver
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Debug-only: hosts all three home-screen widgets exactly as a launcher would (real
 * AppWidgetHost, real RemoteViews), so they can be verified and screenshotted on a device.
 * Requires `adb shell appwidget grantbind --package com.bankscope` once.
 */
class WidgetGalleryActivity : Activity() {
    private lateinit var host: AppWidgetHost

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = intent.getBooleanExtra("dark", false)
        host = AppWidgetHost(this, 4242)
        val manager = AppWidgetManager.getInstance(this)
        host.deleteHost()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (dark) Color.parseColor("#0B1220") else Color.parseColor("#DCE6F2"))
            setPadding(dp(16), dp(40), dp(16), dp(16))
        }
        listOf(
            Triple(TotalBalanceWidgetReceiver::class.java, "Total balance · 2×2", dp(170) to dp(170)),
            Triple(AccountsListWidgetReceiver::class.java, "Accounts · 4×3", dp(360) to dp(250)),
            Triple(BalanceStripWidgetReceiver::class.java, "Balance strip · 4×1", dp(360) to dp(76))
        ).forEach { (receiver, label, size) ->
            val provider = ComponentName(this, receiver)
            val id = host.allocateAppWidgetId()
            if (!manager.bindAppWidgetIdIfAllowed(id, provider)) {
                column.addView(TextView(this).apply { text = "Not allowed to bind $label; run appwidget grantbind" })
                return@forEach
            }
            column.addView(TextView(this).apply {
                text = label
                setTextColor(if (dark) Color.WHITE else Color.parseColor("#1C1C1E"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(4), dp(10), 0, dp(6))
            })
            val view = host.createView(this, id, manager.getAppWidgetInfo(id))
            // Launchers report the size like this; the Accounts widget uses it to choose its rows.
            size.let { (w, h) -> (w / density()).toInt() to (h / density()).toInt() }.let { (w, h) -> view.updateAppWidgetSize(null, w, h, w, h) }
            column.addView(view, LinearLayout.LayoutParams(size.first, size.second))
        }
        setContentView(column)
        host.startListening()
        MainScope().launch { BalanceWidgets.updateAll(this@WidgetGalleryActivity) }
    }

    override fun onDestroy() {
        host.stopListening()
        super.onDestroy()
    }

    private fun density() = resources.displayMetrics.density
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
