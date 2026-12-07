package com.bankscope.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountMatcherTest {
    @Test fun `masked number matches last digits typed by the user`() {
        assertTrue(AccountMatcher.identifiersMatch("071", "226****071"))
        assertTrue(AccountMatcher.identifiersMatch("2953", "XXXXXX2953"))
    }

    @Test fun `masked number matches the full NUBAN`() {
        assertTrue(AccountMatcher.identifiersMatch("3120000901", "312XXXX901"))
        assertTrue(AccountMatcher.identifiersMatch("0236123466", "0236****66"))
    }

    @Test fun `contradicting digits do not match`() {
        assertFalse(AccountMatcher.identifiersMatch("3120000901", "312XXXX902"))
        assertFalse(AccountMatcher.identifiersMatch("2260000071", "331****071"))
        assertFalse(AccountMatcher.identifiersMatch("0488758461", "0122334455"))
    }

    @Test fun `too little evidence does not match`() {
        assertFalse(AccountMatcher.identifiersMatch("66", "0236****66"))
        assertFalse(AccountMatcher.identifiersMatch("", "0236****66"))
    }

    @Test fun `bank names compare by canonical form`() {
        assertTrue(AccountMatcher.sameInstitution("stanbic", "Stanbic IBTC"))
        assertTrue(AccountMatcher.sameInstitution("GT Bank", "GTBank"))
        assertFalse(AccountMatcher.sameInstitution("Zenith Bank", "GTBank"))
    }

    @Test fun `display suffix shows visible trailing digits`() {
        assertEquals("071", AccountMatcher.displaySuffix("226****071"))
        assertEquals("8461", AccountMatcher.displaySuffix("0488758461"))
        assertEquals("", AccountMatcher.displaySuffix(""))
    }

    @Test fun `display keeps leading digits so same-ending accounts differ`() {
        org.junit.Assert.assertEquals("301••901", AccountMatcher.displayMasked("301**901"))
        org.junit.Assert.assertEquals("312••901", AccountMatcher.displayMasked("312XXXX901"))
        org.junit.Assert.assertEquals("••0071", AccountMatcher.displayMasked("2260000071"))
        org.junit.Assert.assertEquals("••2953", AccountMatcher.displayMasked("XXXXXX2953"))
        org.junit.Assert.assertEquals("", AccountMatcher.displayMasked(""))
    }
}
