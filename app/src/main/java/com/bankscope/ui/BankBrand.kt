package com.bankscope.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bankscope.data.BalanceObservationEntity
import java.math.BigDecimal
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Each bank's signature colour, so accounts are recognisable at a glance (as in Revolut/Fold). */
object BankBrand {
    private val colors = mapOf(
        "Access Bank" to 0xFFF58220, "Citibank" to 0xFF056DAE, "Ecobank" to 0xFF005F83,
        "Fidelity Bank" to 0xFF1A1464, "FirstBank" to 0xFF003B65, "FCMB" to 0xFF5C2D91,
        "GTBank" to 0xFFDD4F05, "Heritage Bank" to 0xFF6DA544, "Jaiz Bank" to 0xFF006838,
        "Keystone Bank" to 0xFF004A98, "Kuda" to 0xFF40196D, "Moniepoint" to 0xFF0357EE,
        "OPay" to 0xFF1DB386, "PalmPay" to 0xFF6E30F0, "Polaris Bank" to 0xFF6B2C91,
        "Providus Bank" to 0xFFD4911E, "Source MFB" to 0xFF0B6E4F, "Stanbic IBTC" to 0xFF0033A1, "Standard Chartered" to 0xFF0473EA,
        "Sterling Bank" to 0xFFDB353A, "UBA" to 0xFFD42E12, "Union Bank" to 0xFF0093C9,
        "Unity Bank" to 0xFF5E9A00, "Wema Bank" to 0xFF8B1F6A, "Zenith Bank" to 0xFFE30613
    )
    private val fallback = listOf(0xFF0A84FF, 0xFF5E5CE6, 0xFF30B0C7, 0xFFFF9F0A, 0xFF34C759, 0xFFAF52DE)

    fun color(bank: String): Color =
        Color(colors[bank] ?: fallback[Math.floorMod(bank.hashCode(), fallback.size)])

    /** White on dark brand colours, near-black on light ones (Access orange, OPay green), so initials stay readable. */
    fun onColor(bank: String): Color =
        if (1.05f / (color(bank).luminance() + 0.05f) >= 3f) Color.White else Color(0xFF1C1C1E)

    fun initials(bank: String): String {
        val words = bank.split(" ").filter { it.isNotBlank() && it.first().isLetter() }
        return when {
            words.isEmpty() -> "?"
            bank.length <= 4 && bank.all { it.isUpperCase() } -> bank.take(3)
            // "FirstBank" -> "FB", "PalmPay" -> "PP"; plain words -> first two letters.
            words.size == 1 -> words[0].filter(Char::isUpperCase).takeIf { it.length >= 2 }?.take(2)
                ?: words[0].take(2).uppercase()
            else -> (words[0].take(1) + words[1].take(1)).uppercase()
        }
    }
}

@Composable
fun BankBadge(bank: String, size: Dp = 44.dp) {
    val color = BankBrand.color(bank)
    Surface(shape = RoundedCornerShape(size * 0.3f), color = color, modifier = Modifier.size(size).clearAndSetSemantics { }) {
        Box(contentAlignment = Alignment.Center) {
            Text(BankBrand.initials(bank), color = BankBrand.onColor(bank), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.32f).sp)
        }
    }
}

/** A small trend line of the account's reported balances (no axes — shape only). */
@Composable
fun Sparkline(points: List<BalanceObservationEntity>, color: Color, modifier: Modifier = Modifier) {
    val values = points.takeLast(30).mapNotNull { it.amount.toBigDecimalOrNull()?.toFloat() }
    if (values.size < 2) return
    val min = values.min()
    val max = values.max()
    val range = (max - min).takeIf { it > 0f } ?: 1f
    Canvas(modifier) {
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - (v - min) / range * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        val lastY = size.height - (values.last() - min) / range * size.height
        drawCircle(color, radius = 3.dp.toPx(), center = Offset(size.width, lastY))
    }
}

object Format {
    fun money(amount: BigDecimal): String =
        NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }.format(amount)

    fun symbol(code: String): String = com.bankscope.widget.WidgetSnapshot.currencySymbol(code)

    fun amount(code: String, value: BigDecimal, hidden: Boolean): String =
        symbol(code) + if (hidden) com.bankscope.settings.AppSettings.MASK else money(value)

    fun time(millis: Long): String = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(millis))

    /** "Today, 8:30 AM"; full dates stay in the account details. */
    fun shortTime(millis: Long): String = com.bankscope.widget.WidgetSnapshot.asAtLabel(millis)

    /** "Today", "Yesterday" or "Fri, 25 Dec 2026", for headings in the transactions list. */
    fun day(millis: Long): String {
        val label = shortTime(millis).substringBefore(",")
        return if (label == "Today" || label == "Yesterday") label else SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(millis))
    }

    fun clock(millis: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))

    fun sourceLabel(source: String?, balanceType: String): String = when (source) {
        "SMS" -> "from SMS"
        "NOTIFICATION" -> "from app notification"
        "MANUAL", "MANUAL_ADJUSTMENT" -> "entered by you"
        else -> if (balanceType == "MANUAL") "entered by you" else "reported"
    }
}
