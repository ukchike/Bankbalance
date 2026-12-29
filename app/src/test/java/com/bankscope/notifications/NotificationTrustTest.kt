package com.bankscope.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationTrustTest {
    @Test fun bankAppsAndEmailSendersAreRecognised() {
        assertEquals("Kuda", NotificationSources.resolve("com.kudabank.app", "Money out", "Kuda"))
        assertEquals("Zenith Bank", NotificationSources.resolve("com.google.android.gm", "Zenith Bank", "Gmail"))
    }

    @Test fun chatContactsNamedAfterABankAreNot() {
        assertNull(NotificationSources.resolve("com.whatsapp", "Zenith Bank", "WhatsApp"))
        assertNull(NotificationSources.resolve("com.example.notes", "Reminder", "Notes"))
    }
}
