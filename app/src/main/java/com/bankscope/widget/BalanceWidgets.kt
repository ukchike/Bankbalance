package com.bankscope.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.SizeMode
import com.bankscope.MainActivity
import com.bankscope.R
import com.bankscope.ui.components.plural
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.notifications.SmsInboxImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Day/night colours matching the app's Apple-style palette. */
private object WColors {
    val text = DayNight(day = Color(0xFF1C1C1E), night = Color(0xFFF2F2F7))
    val secondary = DayNight(day = Color(0xFF6C6C70), night = Color(0xFF9B9BA1))
    val accent = DayNight(day = Color(0xFF0062CC), night = Color(0xFF0A84FF))
    val warning = DayNight(day = Color(0xFFA84300), night = Color(0xFFFF9F0A))
    val onBrand = DayNight(day = Color.White, night = Color.White)
    val onBrandSoft = DayNight(day = Color(0xE6FFFFFF), night = Color(0xE6FFFFFF))
}

private suspend fun loadSnapshot(context: Context): WidgetSnapshot =
    runCatching {
        WidgetSnapshot.from(
            BankBalanceDatabase.getInstance(context).bankAccountDao().getAllAccountsOnce(),
            masked = com.bankscope.settings.AppSettings(context).hideAmounts
        )
    }
        .getOrDefault(WidgetSnapshot(emptyList(), emptyList(), null))

private fun totalText(snapshot: WidgetSnapshot): String =
    snapshot.primaryTotal?.let { (code, amount) -> snapshot.amount(code, amount) } ?: "—"

private fun otherTotalsText(snapshot: WidgetSnapshot): String? =
    snapshot.totals.drop(1).takeIf { it.isNotEmpty() }
        ?.joinToString("  ·  ") { (code, amount) -> snapshot.amount(code, amount) }

/**
 * How many account rows fit in a widget this tall. When some don't, one line is kept for "+2 more",
 * so an account is never cut off without saying so.
 */
internal fun rowsThatFit(heightDp: Float, accounts: Int, fontScale: Float = 1f): Int {
    val room = heightDp - 16f - 48f * maxOf(1f, fontScale)
    val row = 10f + 33f * fontScale
    if (accounts * row <= room) return accounts
    return ((room - 20f * fontScale) / row).toInt().coerceIn(1, accounts)
}

private fun wholeTotalText(snapshot: WidgetSnapshot): String =
    snapshot.primaryTotal?.let { (code, amount) -> snapshot.amountWhole(code, amount) } ?: "—"

/** Widgets can't auto-shrink text, so pick a size that fits a 2x2 cell for the amount's length. */
internal fun fittingSize(text: String): TextUnit = when {
    text.length <= 9 -> 24.sp
    text.length <= 11 -> 21.sp
    text.length <= 13 -> 18.sp
    else -> 15.sp
}

@Composable
private fun RefreshButton(tint: ColorProvider) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_refresh),
        contentDescription = "Refresh balances",
        colorFilter = ColorFilter.tint(tint),
        modifier = GlanceModifier.size(40.dp).padding(10.dp).clickable(actionRunCallback<RefreshBalancesAction>())
    )
}

// ---------------------------------------------------------------------------------------------
// 1. Total balance (2x2): the headline number on the brand gradient.
// ---------------------------------------------------------------------------------------------

class TotalBalanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        provideContent { TotalBalanceContent(snapshot) }
    }
}

@Composable
private fun TotalBalanceContent(snapshot: WidgetSnapshot) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_brand))
            .padding(start = 14.dp, top = 6.dp, end = 6.dp, bottom = 14.dp)
            .clickable(actionStartActivity<MainActivity>())
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("BankBalance", style = TextStyle(color = WColors.onBrandSoft, fontSize = 12.sp, fontWeight = FontWeight.Medium))
            Spacer(GlanceModifier.defaultWeight())
            RefreshButton(WColors.onBrand)
        }
        Spacer(GlanceModifier.defaultWeight())
        Text("Total balance", style = TextStyle(color = WColors.onBrandSoft, fontSize = 12.sp))
        val total = totalText(snapshot)
        Text(total, maxLines = 1, style = TextStyle(color = WColors.onBrand, fontSize = fittingSize(total), fontWeight = FontWeight.Bold))
        otherTotalsText(snapshot)?.let {
            Text(it, maxLines = 1, style = TextStyle(color = WColors.onBrand, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            when {
                snapshot.latestAt != null -> "${plural(snapshot.accounts.size, "account")} · ${WidgetSnapshot.asAtLabel(snapshot.latestAt)}"
                else -> "Open BankBalance to scan your bank SMS"
            },
            maxLines = 2,
            style = TextStyle(color = WColors.onBrandSoft, fontSize = 11.sp)
        )
    }
}

class TotalBalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TotalBalanceWidget()
}

// ---------------------------------------------------------------------------------------------
// 2. Accounts list (4x3): every account with its balance and when it was reported.
// ---------------------------------------------------------------------------------------------

class AccountsListWidget : GlanceAppWidget() {
    /** Draw for the real size on the home screen, so the number of rows is right. */
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        provideContent { AccountsListContent(snapshot) }
    }
}

@Composable
private fun AccountsListContent(snapshot: WidgetSnapshot) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_surface))
            .padding(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 8.dp)
    ) {
        Row(
            GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(ImageProvider(R.drawable.ic_logo), contentDescription = null, modifier = GlanceModifier.size(24.dp))
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text("Balances", style = TextStyle(color = WColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text(totalText(snapshot), maxLines = 1, style = TextStyle(color = WColors.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium))
            }
            RefreshButton(WColors.secondary)
        }
        Spacer(GlanceModifier.height(8.dp))
        if (snapshot.accounts.isEmpty()) {
            Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.Center) {
                Text("No accounts yet. Open BankBalance to scan your bank SMS.", style = TextStyle(color = WColors.secondary, fontSize = 12.sp))
            }
        } else {
            // A plain column, not a scrolling list: on Android 8-11 widget lists need a separate
            // adapter service that some launchers never populate (rows stay "Loading...").
            Column(GlanceModifier.fillMaxWidth()) {
                val rows = rowsThatFit(LocalSize.current.height.value, snapshot.accounts.size, LocalContext.current.resources.configuration.fontScale)
                snapshot.accounts.take(rows).forEach { AccountRow(it, snapshot) }
                val more = snapshot.accounts.size - rows
                if (more > 0) {
                    Text(
                        "+$more more · open BankBalance",
                        modifier = GlanceModifier.padding(top = 4.dp).clickable(actionStartActivity<MainActivity>()),
                        style = TextStyle(color = WColors.accent, fontSize = 12.sp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountRow(account: WidgetAccount, snapshot: WidgetSnapshot) {
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 5.dp).clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(GlanceModifier.defaultWeight()) {
            Text(account.bank, maxLines = 1, style = TextStyle(color = WColors.text, fontSize = 13.sp, fontWeight = FontWeight.Medium))
            val detail = listOfNotNull(
                account.suffix.takeIf { it.isNotEmpty() },
                account.asAt?.let { WidgetSnapshot.asAtLabel(it) }
            ).joinToString(" · ")
            Text(detail, maxLines = 1, style = TextStyle(color = if (account.manual) WColors.warning else WColors.secondary, fontSize = 11.sp))
        }
        Text(
            account.balance?.let { snapshot.amount(account.currency, it) } ?: "—",
            maxLines = 1,
            style = TextStyle(color = WColors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        )
    }
}

class AccountsListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AccountsListWidget()
}

// ---------------------------------------------------------------------------------------------
// 3. Strip (4x1): total plus the two largest accounts, in one row.
// ---------------------------------------------------------------------------------------------

class BalanceStripWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        provideContent { BalanceStripContent(snapshot) }
    }
}

@Composable
private fun BalanceStripContent(snapshot: WidgetSnapshot) {
    Row(
        modifier = GlanceModifier.fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_surface))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(ImageProvider(R.drawable.ic_logo), contentDescription = null, modifier = GlanceModifier.size(34.dp))
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text("Total", style = TextStyle(color = WColors.secondary, fontSize = 11.sp))
            Text(wholeTotalText(snapshot), maxLines = 1, style = TextStyle(color = WColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
        }
        snapshot.accounts.filter { it.balance != null }.take(2).forEach { account ->
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(account.bank, maxLines = 1, style = TextStyle(color = WColors.secondary, fontSize = 11.sp))
                Text(
                    snapshot.amountWhole(account.currency, account.balance!!),
                    maxLines = 1,
                    style = TextStyle(color = WColors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                )
            }
        }
        RefreshButton(WColors.secondary)
    }
}

class BalanceStripWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceStripWidget()
}

// ---------------------------------------------------------------------------------------------
// Refreshing
// ---------------------------------------------------------------------------------------------

/** The widget refresh button: read any new bank SMS, then redraw every widget. */
class RefreshBalancesAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val dao = BankBalanceDatabase.getInstance(context).bankAccountDao()
        runCatching { SmsInboxImporter(context, dao).scan() }
        BalanceWidgets.updateAll(context)
    }
}

object BalanceWidgets {
    /** Called whenever balances may have changed: refreshes widgets and checks low-balance alerts. */
    suspend fun updateAll(context: Context) {
        runCatching { com.bankscope.alerts.LowBalanceAlerts.check(context) }
        runCatching { TotalBalanceWidget().updateAll(context) }
        runCatching { AccountsListWidget().updateAll(context) }
        runCatching { BalanceStripWidget().updateAll(context) }
    }

    /** Fire-and-forget refresh for callers that aren't in a coroutine (receivers, services). */
    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        scope.launch { updateAll(appContext) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
