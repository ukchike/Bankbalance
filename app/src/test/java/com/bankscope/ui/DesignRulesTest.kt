package com.bankscope.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.bankscope.data.TransactionCategory
import com.bankscope.parser.Institutions
import com.bankscope.ui.components.plural
import com.bankscope.ui.theme.AppleColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignRulesTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun `bank initials are readable on every brand colour`() {
        Institutions.names.forEach { bank ->
            val ratio = contrast(BankBrand.onColor(bank), BankBrand.color(bank))
            assertTrue("$bank is $ratio", ratio >= 3f)
        }
    }

    @Test fun `control edges and text colours meet WCAG AA`() {
        assertTrue(contrast(AppleColors.LightControl, AppleColors.LightSurface) >= 3f)
        assertTrue(contrast(AppleColors.DarkControl, AppleColors.DarkSurface) >= 3f)
        listOf(AppleColors.AccessibleBlue, AppleColors.AccessibleGreen, AppleColors.AccessibleRed, AppleColors.AccessibleOrange, AppleColors.LightOnSurfaceVariant)
            .forEach { assertTrue(contrast(it, AppleColors.LightBackground) >= 4.5f) }
        listOf(AppleColors.SystemBlue, AppleColors.SystemGreen, AppleColors.SystemRed, AppleColors.SystemOrange, AppleColors.DarkOnSurfaceVariant)
            .forEach { assertTrue(contrast(it, AppleColors.DarkSurface) >= 4.5f) }
    }

    @Test fun `stored categories get readable names and unknown ones fall back`() {
        assertEquals("Airtime & data", TransactionCategory.from("AIRTIME_DATA").label)
        assertEquals(TransactionCategory.OTHER, TransactionCategory.from("GONE"))
    }

    @Test fun `counts read naturally`() {
        assertEquals("1 account", plural(1, "account"))
        assertEquals("4 accounts", plural(4, "account"))
    }
}
