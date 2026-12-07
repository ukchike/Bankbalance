package com.bankscope.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BankBrandTest {
    @Test fun initials() {
        assertEquals("ZB", BankBrand.initials("Zenith Bank"))
        assertEquals("SI", BankBrand.initials("Stanbic IBTC"))
        assertEquals("UBA", BankBrand.initials("UBA"))
        assertEquals("FB", BankBrand.initials("FirstBank"))
        assertEquals("PP", BankBrand.initials("PalmPay"))
        assertEquals("KU", BankBrand.initials("Kuda"))
        assertEquals("?", BankBrand.initials(""))
    }

    @Test fun `known banks have their own colour and unknown ones get a stable fallback`() {
        assertNotEquals(BankBrand.color("Zenith Bank"), BankBrand.color("Stanbic IBTC"))
        assertEquals(BankBrand.color("Some New Bank"), BankBrand.color("Some New Bank"))
    }
}
