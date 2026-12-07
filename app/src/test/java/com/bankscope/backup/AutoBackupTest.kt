package com.bankscope.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {
    @Test fun `keeps the newest four and never touches other files`() {
        val names = listOf(
            "bankbalance-auto-2026-11-02-0900.bbk", "bankbalance-auto-2026-11-09-0900.bbk",
            "bankbalance-auto-2026-11-16-0900.bbk", "bankbalance-auto-2026-11-23-0900.bbk",
            "bankbalance-auto-2026-11-30-0900.bbk", "bankbalance-auto-2026-12-07-0900.bbk",
            "bankbalance-backup.bbk", "holiday.jpg"
        )
        assertEquals(
            listOf("bankbalance-auto-2026-11-09-0900.bbk", "bankbalance-auto-2026-11-02-0900.bbk"),
            AutoBackup.toDelete(names)
        )
    }

    @Test fun `file names sort by date`() {
        val a = AutoBackup.fileName(1_796_212_800_000L)
        val b = AutoBackup.fileName(1_796_212_800_000L + 7L * 24 * 3_600_000)
        assertTrue(a < b)
        assertTrue(a.startsWith("bankbalance-auto-") && a.endsWith(".bbk"))
    }

    @Test fun `folder names are readable`() {
        assertEquals("Downloads", AutoBackup.folderLabel("content://com.android.providers.downloads.documents/tree/downloads"))
        assertEquals("Bank", AutoBackup.folderLabel("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FBank"))
        assertEquals("Phone storage", AutoBackup.folderLabel("content://com.android.externalstorage.documents/tree/primary%3A"))
    }
}
